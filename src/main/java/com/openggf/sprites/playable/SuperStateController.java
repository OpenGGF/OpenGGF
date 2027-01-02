package com.openggf.sprites.playable;

import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.LevelState;
import com.openggf.game.ModApi;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.internal.NativeSuperReversionPolicy;
import com.openggf.game.internal.NativeSuperStateBeforeAnimation;
import com.openggf.game.internal.OrdinarySuperControl;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationProfile;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

import java.util.logging.Logger;

@ModApi
public abstract class SuperStateController {
    private static final Logger LOGGER = Logger.getLogger(SuperStateController.class.getName());

    protected final AbstractPlayableSprite player;
    private SuperState state = SuperState.NORMAL;
    private int ringDrainCounter;
    private SpriteAnimationProfile normalAnimProfile;
    private boolean romDataPreLoaded;
    @com.openggf.game.rewind.RewindTransient(reason = "Heroes mode team drain owner; re-derived at every level frame boundary from the team's forms")
    private boolean teamDrainSuppressed;
    @com.openggf.game.rewind.RewindTransient(reason = "Heroes mode team membership; re-derived at every level frame boundary before movement")
    private boolean teamFormMember;
    @com.openggf.game.rewind.RewindTransient(reason = "level-load art binding; the art initializer rebinds it at every level load and art refresh")
    private RenderContext ownPaletteContext;
    @com.openggf.game.rewind.RewindTransient(reason = "stage binding only; PaletteColorStateAdapter captures and restores its live colours")
    SuperStateInternalAccess.TeamWater teamWater;

    protected SuperStateController(AbstractPlayableSprite player) {
        this.player = player;
        reset();
    }

    public void reset() {
        state = SuperState.NORMAL;
        ringDrainCounter = 0;
    }

    /**
     * The ROM's {@code Sonic_JumpHeight} test, which reaches
     * {@code Sonic_CheckGoSuper} (docs/s2disasm/s2.asm:37432, :37456).
     *
     * <p>It is called from {@code Obj01_MdJump}, which the {@code Obj01_Modes}
     * dispatch enters BEFORE the frame's {@code Sonic_ChgJumpDir} and
     * {@code ObjectMoveAndFall} (:36241). So the {@code y_vel} the gate reads is
     * the one left at the end of the PREVIOUS frame, not the one this frame's
     * move is about to produce. Running the gate from {@link #update()} instead
     * -- which the playable drives at the end of its tick, after movement,
     * animation and touch -- read the same predicate against the same value one
     * frame sooner, and transformed on the complete-emerald run's ARZ1 frame
     * 4018 where the recording transforms at 4019.
     */
    public void checkTransformationBeforeMove() {
        if (state == SuperState.NORMAL) {
            checkTransformationTrigger();
        }
    }

    public void update() {
        updateStatusAfterMovement(false);
    }

    void updateStatusAfterMovement(boolean controlAlreadyRan) {
        if (state == SuperState.TRANSFORMING) {
            updateTransformation();
        }
        // The powered flag is already live through the transformation sequence.
        if (state == SuperState.SUPER || state == SuperState.TRANSFORMING) {
            if (controlAlreadyRan) {
                updateSuperPalette();
            } else {
                runSuperFrameWork(true, false);
            }
        }
        updatePostRevertEffects();
    }

    /** Runs ordinary ring/reversion control while leaving presentation on its existing clock. */
    OrdinarySuperControl advanceOrdinaryControlBeforeAnimation() {
        if (!isSuper() || !(this instanceof OrdinarySuperControl ordinary) || !ordinary.runsBeforeAnimation()) {
            return null;
        }
        player.tickInvincibilityDisplayTimer();
        runSuperFrameWork(false, false);
        return ordinary;
    }

    public SuperState getState() { return state; }

    public boolean isSuper() {
        return state == SuperState.SUPER || state == SuperState.TRANSFORMING;
    }

    /** Semantic capability query; game-specific controllers override when active. */
    public boolean isHyperFormActive() {
        return false;
    }

    /** Semantic query for a live Super-Tails form and its auxiliary flock. */
    public boolean isSuperTailsFormActive() {
        return false;
    }

    /** Semantic powered-form hook evaluated only after a successful wall latch. */
    public boolean triggerPoweredWallImpact(int preZeroGroundSpeed) {
        return false;
    }

    /** Semantic powered-form hook invoked after a successful airborne dash. */
    public void triggerPoweredAirDashEffects(ObjectManager objectManager) {
    }

    /** Draws any game-owned powered-form trail before the live player frame. */
    public void renderPoweredTrail() {
    }

    // Engine-only event entry: script owners perform their own Ring_count write.
    boolean activateFromScript() {
        if (state != SuperState.NORMAL || !transformationSupported()) return false;
        startTransformation();
        return true;
    }

    public void debugActivate() {
        if (state != SuperState.NORMAL || !transformationSupported()) return;
        if (com.openggf.game.mutators.LevelMutatorPolicyAccess.mainLevelRingRestore(
                player.currentLevelManagerIfAvailable(), 50) != 0) {
            player.addRings(50);
        }
        startTransformation();
        lockGroundedDebugPose();
        if (teamFormMember) {
            // Start eligible partners on the same shortcut, before their ground movement.
            // They still use their own form rules and share the leader's ring award.
            for (var member : SpriteManagerInternalAccess.teamOrder(player.currentSpriteManagerOrNull())) {
                var form = member.getSuperStateController();
                if (form != null && form != this && form.startTeamTransformation()) {
                    form.lockGroundedDebugPose();
                }
            }
        }
        LOGGER.info("Debug: Super Sonic transformation started");
    }

    private void lockGroundedDebugPose() {
        // The shortcut runs before movement. Ground movement can clear the forced
        // pose or write Wait over the native animation byte before the usual lock.
        // An airborne transformation still finishes its first movement pass.
        if (!player.getAir()) applyTransformationMovementLock();
    }

    /**
     * Starts a monitor-triggered transformation after the monitor has already
     * awarded its rings. S3K subtype 9 monitors bypass the normal jump and
     * emerald checks; this entry point deliberately does not add rings.
     */
    public boolean activateFromMonitor() {
        if (!transformationSupported() || state != SuperState.NORMAL || player.isSuperSonic()
                || player.getDead() || player.isHurt() || player.isDebugMode() || player.isCpuControlled()) {
            return false;
        }
        startTransformation();
        return true;
    }

    /**
     * Starts the S3K air-ability transformation path. Unlike the normal S2 jump
     * trigger, S3K tests Super/Hyper eligibility inside Sonic_ShieldMoves before
     * dispatching insta-shield.
     */
    public boolean activateFromAirAbility() {
        if (!usesExplicitAirAbilityTrigger()) {
            return false;
        }
        if (!canTransform()) {
            return false;
        }
        startTransformation();
        return true;
    }

    public void debugDeactivate() {
        if (state == SuperState.NORMAL) return;
        revertToNormal();
        LOGGER.info("Debug: Super Sonic deactivated");
    }

    /**
     * Loads game-specific ROM data (palette cycling, etc.).
     * Called once during level initialization. Default is no-op.
     *
     * @param reader ROM byte reader for data access
     */
    public void loadRomData(RomByteReader reader) {
        // Default: no ROM data needed
    }

    public void setRomDataPreLoaded(boolean preLoaded) {
        this.romDataPreLoaded = preLoaded;
    }

    public boolean isRomDataPreLoaded() {
        return romDataPreLoaded;
    }

    /** Complete controller snapshot. Unsupported controllers return {@code null}. */
    public RewindState captureRewindState() {
        return null;
    }

    /** Restores a complete controller snapshot without replaying activation effects. */
    public void restoreRewindState(RewindState rewindState) {
        // Controllers without a complete RAM contract deliberately remain unsupported.
    }

    protected final RewindState createRewindState(int paletteState, int paletteFrame,
                                                   int paletteTimer, int transformFramesRemaining) {
        return new RewindState(state, ringDrainCounter, paletteState, paletteFrame,
                paletteTimer, transformFramesRemaining, -1, -1L, -1L);
    }

    /**
     * Creates a snapshot with a game-owned presentation tier.
     *
     * <p>The generic controller treats the value as opaque. S3K uses it to keep
     * Super/Hyper/Super-Tails presentation stable across rewind.
     */
    protected final RewindState createRewindState(int paletteState, int paletteFrame,
                                                   int paletteTimer, int transformFramesRemaining,
                                                   int presentationTier) {
        return new RewindState(state, ringDrainCounter, paletteState, paletteFrame,
                paletteTimer, transformFramesRemaining, presentationTier, -1L, -1L);
    }

    protected final RewindState createRewindState(int paletteState, int paletteFrame,
                                                   int paletteTimer, int transformFramesRemaining,
                                                   int presentationTier, long savedNormalPalette,
                                                   long savedNormalUnderwaterPalette) {
        return new RewindState(state, ringDrainCounter, paletteState, paletteFrame,
                paletteTimer, transformFramesRemaining, presentationTier,
                savedNormalPalette, savedNormalUnderwaterPalette);
    }

    protected final void restoreCoreRewindState(RewindState rewindState) {
        state = rewindState.state();
        ringDrainCounter = rewindState.ringDrainCounter();
    }

    /** The ordinary art owner supplies this before a scene can borrow another profile. */
    void bindNormalAnimationProfile(SpriteAnimationProfile profile) {
        normalAnimProfile = profile instanceof ScriptedVelocityAnimationProfile ? profile : null;
    }

    protected final void reconcileRewindPhysicsAndAnimationProfile(boolean activeSuper) {
        PlayableSpriteInternalAccess.installSuperPhysicsProfile(player, this, activeSuper ? getSuperProfile() : getNormalProfile());
        SpriteAnimationProfile current = player.getAnimationProfile();
        if (normalAnimProfile == null && current instanceof ScriptedVelocityAnimationProfile) {
            normalAnimProfile = current;
        }
        if (normalAnimProfile instanceof ScriptedVelocityAnimationProfile normalVelocityProfile) {
            player.setAnimationProfile(activeSuper
                    ? normalVelocityProfile.withRunSpeedThreshold(getSuperRunSpeedThreshold())
                    : normalAnimProfile);
        }
    }

    // --- Palette target resolution for cross-game support ---

    @com.openggf.game.ModApi
    protected record PaletteTarget(Palette palette, int gpuLine) {}

    /**
     * Resolves the correct palette and GPU line for Super Sonic palette cycling.
     * In cross-game mode, uses the donor render context's palette so cycling
     * affects the palette the sprite actually renders from (GPU line 4+).
     * In normal mode, uses the level's palette at the given logical line.
     *
     * <p>A sidekick body that renders through its own palette context (the art initializer
     * binds it) writes that context instead: line 0 belongs to the main character, as in the
     * ROM, and a sidekick's form must recolour the sidekick. A sidekick that shares line 0
     * (a duplicate of the main character) has no context of its own and shares the cycle.
     *
     * @param logicalLine logical palette line (e.g., 0 for Sonic's palette)
     * @return the palette and GPU line to write to, or null if unavailable
     */
    protected PaletteTarget resolvePaletteTarget(int logicalLine) {
        if (ownPaletteContext != null) {
            Palette own = ownPaletteContext.getPalette(logicalLine);
            if (own != null) {
                return new PaletteTarget(own, ownPaletteContext.getEffectivePaletteLine(logicalLine));
            }
        }
        if (CrossGameFeatureProvider.isActive()) {
            CrossGameFeatureProvider crossGame = player.currentCrossGameFeatures();
            RenderContext donor = crossGame.getDonorRenderContext();
            if (donor != null) {
                Palette p = donor.getPalette(logicalLine);
                if (p != null) {
                    return new PaletteTarget(p, donor.getEffectivePaletteLine(logicalLine));
                }
            }
        }
        var levelManager = player.currentLevelManager();
        if (levelManager == null) return null;
        Level level = levelManager.getCurrentLevel();
        if (level == null) return null;
        Palette p = level.getPalette(logicalLine);
        return p != null ? new PaletteTarget(p, logicalLine) : null;
    }

    // --- Template methods for subclasses ---
    protected abstract int getRingDrainInterval();
    protected abstract int getMinRingsToTransform();
    protected abstract PhysicsProfile getSuperProfile();
    protected abstract PhysicsProfile getNormalProfile();
    protected abstract void onTransformationStarted();
    protected abstract boolean updateTransformationAnimation();
    protected abstract void onSuperActivated();
    protected abstract void updateSuperPalette();
    protected abstract void onRevertStarted();

    private boolean preservesActiveObjectControlOnRevert() {
        return this instanceof NativeSuperReversionPolicy policy && policy.preservesActiveObjectControl();
    }

    /** S2 transforms automatically during a jump; S3K overrides for explicit re-press activation. */
    protected boolean usesAutomaticJumpTrigger() {
        return true;
    }

    protected boolean usesExplicitAirAbilityTrigger() {
        return false;
    }

    protected boolean hasTransformationEmeralds() {
        var eligibility = com.openggf.game.internal.HostedSuperForm.forPlayer(player);
        return eligibility != null ? eligibility.canTransform(player) : player.currentGameState().hasAllEmeralds();
    }

    protected boolean passesGameSpecificTransformGates() {
        return true;
    }

    /**
     * Called every frame regardless of state. Override to run post-revert effects
     * (e.g. palette fade-out animation that continues after state returns to NORMAL).
     */
    protected void updatePostRevertEffects() {
        // Default: no-op
    }

    /**
     * Returns the run speed threshold to use in the Super animation profile.
     * Default is 0x800 (ROM: cmpi.w #$800,d2 in SAnim_Super). Subclasses can
     * override for Hyper or other characters if needed.
     */
    protected int getSuperRunSpeedThreshold() {
        return 0x800;
    }

    /**
     * Initial value of the ROM-owned ring-drain counter when transformation starts.
     * S2 leaves its counter untouched, so the reset value of zero is authoritative.
     */
    protected int getInitialRingDrainCounter() {
        return 0;
    }

    /**
     * Returns the animation ID to play during the transformation.
     * Default is 0x1F (AniIDSupSonAni_Transform), used by both S2 and S3K.
     * ROM: move.b #$1F,anim(a0) in Sonic_Transform_Super.
     */
    protected int getTransformationAnimationId() {
        return 0x1F;
    }

    /** Character-roster eligibility gate shared by every transformation entry point. */
    protected boolean isTransformationEnabled() { return true; }

    private boolean transformationSupported() {
        if (!isTransformationEnabled() || CutsceneControl.active(player) || CrossingMoves.apply(player)) return false;
        com.openggf.game.CharacterKey key = player.boundCharacterKey;
        if (key == null) return false;
        if (key.isBuiltin()) return true;
        com.openggf.game.session.WorldSession world =
                com.openggf.game.session.SessionManager.getCurrentWorldSession();
        return world != null && world.getPlayableCharacterRegistry().find(key)
                .map(com.openggf.game.CharacterDefinition::supportsSuperForm)
                .orElse(false);
    }

    // --- Core logic ---
    private void checkTransformationTrigger() {
        if (!usesAutomaticJumpTrigger()) return;
        if (!canTransform()) return;
        // ROM Sonic_JumpHeight ends `tst.b y_vel(a0) / beq.s Sonic_CheckGoSuper`
        // (docs/s2disasm/s2.asm:37432-37434). On a big-endian word `tst.b` reads
        // the HIGH byte, so the gate is "y_vel's high byte is zero" -- the
        // $0000..$00FF window just PAST the apex, already falling slowly. It is
        // not a window around the apex: the whole of the rise, where y_vel is
        // negative, has a high byte of $FF and never passes.
        //
        // The engine tested -$100 <= y_vel <= 0 instead, which fires on the way
        // up. Across the complete-emerald run's ARZ1 segment that transformed
        // Sonic on the recording's frame 4014 with y_vel = $FF10, five frames
        // before the ROM's own transform at 4019 with y_vel = $0028 -- the
        // first frame whose high byte is zero, gravity being +$38 per frame.
        //
        // FixBugs = 0: the `if fixBugs` block at s2.asm:37468-37475 that clears
        // Status_Roll/RollJump and restores the standing radii is NOT assembled
        // into the shipped ROM, so a roll-jump transform keeps its rolling state
        // and its ball radii. Nothing here clears them, which is the accurate
        // path; the fixed branch would reset both.
        if (player.getAir() && player.isJumping()
                && (player.getYSpeed() & 0xFF00) == 0) {
            startTransformation();
        }
    }

    private boolean canTransform() {
        if (!transformationSupported()) return false;
        // Super forms belong to the main character: Sonic_CheckGoSuper (s2.asm:37456-37462) and
        // Knux_Test_For_Glide (sonic3k.asm:32579-32596) are Player 1 code reading Player 1 input.
        // A CPU partner copies the leader's jump, so without this a Sonic or Knuckles partner
        // would transform by itself and drain the shared rings. A Heroes mode partner joins its
        // leader through startTeamTransformation instead.
        if (player.isCpuControlled()) return false;
        if (player.isSuperSonic()) return false;
        if (!hasTransformationEmeralds()) return false;
        if (player.getRingCount() < getMinRingsToTransform()) return false;
        if (player.getDead() || player.isHurt() || player.isDebugMode()) return false;
        if (player.isObjectControlled()) return false;
        LevelState levelState = player.currentLevelState();
        if (levelState != null && levelState.isTimerPaused()) {
            if (teamFormMember || !(this instanceof NativeSuperStateBeforeAnimation nativeSuper)
                    || !nativeSuper.allowsTransformationWhileHudTimerStopped()) return false;
        }
        if (!passesGameSpecificTransformGates()) return false;
        return true;
    }

    private void startTransformation() {
        state = SuperState.TRANSFORMING;
        player.setSuperSonic(true);
        // ROM: move.b #$1F,anim(a0) - play transformation sparkle animation
        player.setForcedAnimationId(getTransformationAnimationId());
        onTransformationStarted();
        // ROM writes obj_control = $81 here (s2.asm:37479) but Obj01 reads that
        // byte at the TOP of its routine dispatch, so the write does not stop
        // the rest of this frame. Sonic_CheckGoSuper is reached from
        // Sonic_JumpHeight, the first call in Obj01_MdJump (s2.asm:37432), and
        // Sonic_ChgJumpDir and ObjectMoveAndFall still run behind it on the
        // same frame -- with the Super speeds this routine just installed. On
        // the complete-emerald run's ARZ1 transform that frame carries x_vel
        // $181 -> $121, a full doubled Super acceleration step of $60
        // (s2.asm:37483 sets acceleration $30), and y_vel $28 -> $60 of
        // gravity. The freeze is applied at the next tick, below.
        //
        // Sonic_CheckGoSuper installs the Super constants itself --
        // Sonic_top_speed $A00, Sonic_acceleration $30, Sonic_deceleration $100
        // (s2.asm:37481-37483) -- so the move that runs behind it on this same
        // frame uses them. Installing the profile at animation completion
        // instead left the transform frame on the normal constants, an ordinary
        // $18 step rather than the ROM's $60.
        PlayableSpriteInternalAccess.installSuperPhysicsProfile(player, this, getSuperProfile());
        // S2 Sonic_CheckGoSuper does NOT write Super_Sonic_frame_count, so the
        // first Sonic_Super pass decrements whatever it already held -- zero --
        // and drains a ring on the transformation frame itself before reloading
        // 60 (:37510-37512). Other games override the ROM-owned seed when their
        // transform routine explicitly writes the counter.
        // Heroes starts a full shared interval even for a character with a zero native seed.
        ringDrainCounter = teamFormMember ? getRingDrainInterval() : getInitialRingDrainCounter();
    }

    private boolean usesPlayerSlotTransformationLock() {
        return this instanceof OrdinarySuperControl ordinary
                && ordinary.usesPlayerSlotTransformationLock();
    }

    void publishTransformationLockBeforeAnimation() {
        if (state == SuperState.TRANSFORMING && usesPlayerSlotTransformationLock()) {
            applyTransformationMovementLock();
        }
    }

    private void applyTransformationMovementLock() {
        if (!usesPlayerSlotTransformationLock()
                || !player.isTouchResponseSuppressedByObjectControl()
                || !player.isObjectControlSuppressesMovement()) {
            ObjectControlState.nativeBit7FullControl().applyTo(player);
        }
    }

    private void updateTransformation() {
        applyTransformationMovementLock();
        if (updateTransformationAnimation()) {
            finishTransformation();
        }
    }

    /** Engine-only split for native control routines whose palette has a global owner. */
    void updateNativeControlFrame() {
        if (state == SuperState.TRANSFORMING) {
            ObjectControlState.nativeBit7FullControl().applyTo(player);
        }
        if (state == SuperState.TRANSFORMING || state == SuperState.SUPER) {
            // A team transformation can be cancelled before the native animation
            // releases its freeze. Keep the ROM's pose on revert outside Heroes.
            runSuperFrameWork(false, !teamFormMember && state == SuperState.TRANSFORMING);
        }
    }

    /** Called only after the native global palette routine releases its fade. */
    void finishNativeTransformationAfterPalette() {
        if (state == SuperState.TRANSFORMING) finishTransformation();
    }

    private void finishTransformation() {
        state = SuperState.SUPER;
        swapToSuperAnimProfile();
        onSuperActivated();
        // The freeze is released HERE and nowhere else: one mechanism for
        // one event. What ends the transformation is whatever
        // updateTransformationAnimation reports, and for S2 that is the
        // Super palette fade reaching Palette_frame $30, which is the pass
        // on which the ROM executes
        //   move.b #0,(MainCharacter+obj_control).w
        // (docs/s2disasm/s2.asm:3139). There is no `clr.b obj_control(a0)`
        // in s2.asm to cite -- an earlier comment here cited exactly that,
        // and the instruction does not exist.
        ObjectControlState.none().applyTo(player);
        player.setForcedAnimationId(-1);
    }

    /**
     * The ROM's {@code Sonic_Super} (s2.asm:37505-37525), which runs on every
     * frame {@code Super_Sonic_flag} is set.
     */
    private void runSuperFrameWork(boolean advancePalette, boolean retainTransformationPoseOnRevert) {
        // ROM: Sonic_Super checks Update_HUD_timer == 0 every frame.
        // When the signpost/egg prison clears the timer, Super Sonic reverts.
        // Do NOT use player.isObjectControlled() - many objects (CPZ pipes, grabbers)
        // set that flag temporarily, causing false detransformation.
        LevelState levelState = player.currentLevelState();
        if (levelState != null && levelState.isTimerPaused()) {
            // The clock can stop between a legal jump and the end of the fade.
            // In that case the guest must release its own transformation lock now.
            revertToNormal(retainTransformationPoseOnRevert
                    && this instanceof NativeSuperStateBeforeAnimation nativeSuper
                    && !nativeSuper.cancelTransformationOnTimerStop());
            return;
        }
        if (advancePalette) updateSuperPalette();
        // ROM: subq.w #1,(Super_Sonic_frame_count).w / bpl.w return
        // (s2.asm:37510-37511). The branch is taken while the DECREMENTED value
        // is still non-negative, so the drain fires only when the counter was
        // already zero -- a reload of 60 therefore yields 61 frames between
        // drains, which is the cadence the complete-emerald recording shows
        // (ARZ1 drains at rows 4019, 4080, 4141).
        // Heroes mode advances the shared countdown at the team frame boundary.
        if (teamDrainSuppressed) return;
        ringDrainCounter--;
        if (ringDrainCounter < 0) {
            ringDrainCounter = getRingDrainInterval();
            player.addRings(-1);
            if (player.getRingCount() <= 0) {
                revertToNormal(retainTransformationPoseOnRevert);
                return;
            }
        }
    }

    /**
     * Heroes mode: joins the team's Super form. The body's own emerald and form rules apply
     * (a body the game would not let transform returns false); the jump/ring trigger does not.
     */
    boolean startTeamTransformation() {
        if (state != SuperState.NORMAL || !hasTeamForm()
                || !passesGameSpecificTransformGates() || player.getDead() || player.isDebugMode()) {
            return false;
        }
        startTransformation();
        return true;
    }

    // Scripted admission checks the character and emeralds before there is a jump trigger.
    boolean hasTeamForm() {
        return transformationSupported() && hasTransformationEmeralds();
    }

    /** Heroes mode: the team leaves its Super form together. */
    void revertWithTeam() {
        if (state != SuperState.NORMAL) revertToNormal();
    }

    /** Heroes mode: whether the team owns the countdown. */
    boolean isTeamDrainSuppressed() {
        return teamDrainSuppressed;
    }

    /** Heroes mode: reads the ring-drain frame countdown so the team shares one cadence across handovers. */
    int getTeamRingDrainCounter() {
        return ringDrainCounter;
    }

    /** Heroes mode: synchronizes the ring-drain frame countdown across transformed team members. */
    void setTeamRingDrainCounter(int counter) {
        this.ringDrainCounter = counter;
    }

    void setTeamDrainSuppressed(boolean suppressed) {
        teamDrainSuppressed = suppressed;
    }

    void setTeamFormMember(boolean member) {
        teamFormMember = member;
    }

    boolean isTeamFormMember() {
        return teamFormMember;
    }

    void bindOwnPaletteContext(RenderContext context) {
        ownPaletteContext = context;
    }

    boolean hasOwnPaletteContext() {
        return ownPaletteContext != null;
    }

    private void revertToNormal() {
        revertToNormal(false);
    }

    private void revertToNormal(boolean retainTransformationPose) {
        player.setSuperSonic(false);
        if (retainTransformationPose) {
            // Sonic_RevertToNormal (s2.asm:37529-37545) leaves obj_control and anim
            // live. Let the native script run from that byte and reach its $FD
            // transition (SupSonAni_Transform, s2.asm:38819).
            int animationId = player.getForcedAnimationId();
            if (animationId >= 0) player.setAnimationId(animationId);
        } else if (state != SuperState.SUPER || !preservesActiveObjectControlOnRevert()) {
            ObjectControlState.none().applyTo(player);
        }
        if (state != SuperState.SUPER || !(this instanceof NativeSuperReversionPolicy policy)
                || !policy.preservesCurrentAnimation()) {
            player.setForcedAnimationId(-1);
        }
        PlayableSpriteInternalAccess.installSuperPhysicsProfile(player, this, getNormalProfile());
        restoreNormalAnimProfile();
        onRevertStarted();
        state = SuperState.NORMAL;
        var host = com.openggf.game.internal.HostedSuperForm.forPlayer(player);
        if (host != null) host.afterRevert(player);
    }

    private void swapToSuperAnimProfile() {
        SpriteAnimationProfile current = player.getAnimationProfile();
        if (current instanceof ScriptedVelocityAnimationProfile velocityProfile) {
            if (normalAnimProfile == null) {
                normalAnimProfile = current;
            }
            ScriptedVelocityAnimationProfile normalVelocityProfile =
                    (ScriptedVelocityAnimationProfile) normalAnimProfile;
            player.setAnimationProfile(normalVelocityProfile.withRunSpeedThreshold(getSuperRunSpeedThreshold()));
        }
    }

    private void restoreNormalAnimProfile() {
        if (normalAnimProfile != null) {
            player.setAnimationProfile(normalAnimProfile);
        }
    }

    @com.openggf.game.ModApi
    public record RewindState(
            SuperState state,
            int ringDrainCounter,
            int paletteState,
            int paletteFrame,
            int paletteTimer,
            int transformFramesRemaining,
            int presentationTier,
            long savedNormalPalette,
            long savedNormalUnderwaterPalette
    ) {}
}
