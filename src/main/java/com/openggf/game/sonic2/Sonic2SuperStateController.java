package com.openggf.game.sonic2;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.audio.GameMusic;
import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.internal.DonorSuperSonicArt;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PowerUpRules;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.game.sonic2.constants.Sonic2AudioConstants;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.objects.SuperSonicStarsObjectInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.SuperState;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.playable.SuperStateInternalAccess;

import java.util.logging.Logger;
import com.openggf.game.GameServices;

/**
 * Sonic 2 implementation of Super Sonic state management.
 *
 * <p>Handles transformation SFX, Super Sonic music, palette fade/cycling,
 * and ring drain at the S2-specific rate of 1 ring per second (60 frames).
 *
 * <p>Palette cycling uses ROM data from {@code CyclingPal_SSTransformation} (0x2246).
 * The 128-byte table contains 16 frames of 8 bytes each (4 Mega Drive colors per frame).
 * Colors are written to palette line 1 (index 0), color indices 2-5 (Sonic's blue shades).
 *
 * <p>ROM reference: {@code PalCycle_SuperSonic} in s2.asm (lines 3115-3229).
 *
 * <p>Palette states:
 * <ul>
 *   <li>0 = off (normal palette)</li>
 *   <li>1 = fading in (transformation) - frames 0x00-0x28, timer 3</li>
 *   <li>-1 = cycling (active Super Sonic) - frames 0x30-0x78, timer 7</li>
 *   <li>2 = fading out (reverting to normal) - frames decrement, timer 3</li>
 * </ul>
 */
public class Sonic2SuperStateController extends SuperStateController
        implements com.openggf.game.internal.NativeSuperStateBeforeAnimation {
    private static final Logger LOGGER = Logger.getLogger(Sonic2SuperStateController.class.getName());

    /** Palette fade state: 0=off, 1=fading in, -1=cycling, 2=fading out. */
    private int paletteState;
    /** Current palette frame byte offset into the transformation data (increments by 8). */
    private int paletteFrame;
    /** Countdown timer between palette frame advances. */
    private int paletteTimer;

    /**
     * Raw ROM palette data from CyclingPal_SSTransformation.
     * 128 bytes: 16 frames x 8 bytes (4 MD colors x 2 bytes each).
     * Frames 0-5 (offsets 0x00-0x28): fade from normal to super.
     * Frames 6-15 (offsets 0x30-0x78): cycling animation loop.
     */
    private byte[] paletteData;
    private long savedNormalPalette = -1L;
    private RomByteReader paletteReader;

    /** Super Sonic animation set (loaded from ROM). */
    private SpriteAnimationSet superAnimSet;
    /** Immutable normal scripts retained through revert for bidirectional rewind. */
    private SpriteAnimationSet normalAnimSet;

    /** Palette line index where Sonic's colors reside (line 1 = index 0). */
    private static final int SONIC_PALETTE_INDEX = 0;
    /** First color index to write (Normal_palette+4 = 2 words from start). */
    private static final int FIRST_COLOR_INDEX = 2;
    /** Number of colors written per frame. */
    private static final int COLORS_PER_FRAME = 4;
    /** Byte offset at which fade-in is complete (frame 6). */
    private static final int FADE_COMPLETE_OFFSET = 0x30;
    // PalCycle_SuperSonic.normal (s2.asm:3199-3221). fixBugs=0 skips $78, the fixed branch includes it.
    private static final int CYCLE_WRAP_OFFSET = 0x78;
    private static final int CYCLE_TIMER = 7;

    public Sonic2SuperStateController(AbstractPlayableSprite player) {
        super(player);
    }

    /** Existing direct consumers represent one complete control-plus-global frame. */
    @Override
    public void update() {
        updateNativeControlBeforeAnimation();
        updateNativeGlobalPaletteAfterObjects();
    }

    @Override
    public void updateNativeControlBeforeAnimation() {
        SuperStateInternalAccess.updateNativeControlFrame(this);
    }

    @Override
    public boolean allowsTransformationWhileHudTimerStopped() {
        // Sonic_CheckGoSuper (s2.asm:37456-37466): REV00/01 omit the timer
        // check added in REV02. Keep that bug in its own game and in published
        // runs. The host supplies the revision profile even with borrowed moves.
        var host = player.currentGameModule();
        return (host != null && host.getGameService(Sonic2RevisionProfile.class) != null)
                || GameplayRunRouting.usesPublishedAttemptOrMovieRules();
    }

    @Override
    protected boolean isTransformationEnabled() {
        // Monitors and scripted grants bypass the ordinary jump checks.
        var level = player.currentLevelState();
        return level == null || !level.isTimerPaused() || allowsTransformationWhileHudTimerStopped();
    }

    @Override
    public boolean cancelTransformationOnTimerStop() {
        return !allowsTransformationWhileHudTimerStopped();
    }

    @Override
    public boolean preserveExistingInvincibilityStars() {
        // Obj35_Layer0Update (s2.asm:42494-42503), FixBugs=0: only the
        // secondary invincibility bit gates deletion. The fixed branch would
        // delete on Super_Sonic_flag; the shipped ROM keeps existing stars.
        Boolean raw = PlayableSpriteInternalAccess.nativeSecondaryInvincibility(player);
        return raw != null ? raw : player.isSuperSonic();
    }

    @Override
    public void updateNativeGlobalPaletteAfterObjects() {
        // Level_MainLoop (s2.asm:5088-5106) calls PalCycle_Load after RunObjects.
        // Hurt/death omit Sonic_Super, but neither suppresses this global owner.
        // The final fade therefore leaves this tick's Sonic_Animate transformed
        // and releases obj_control only after every object has executed.
        if (paletteState == -1) updateSuperPalette();
        else if (paletteState != 0) updatePaletteFade();
        if (paletteState == -1) {
            SuperStateInternalAccess.finishNativeTransformationAfterPalette(this);
        }
    }

    @Override
    public void reset() {
        super.reset();
        paletteState = 0;
        paletteFrame = 0;
        paletteTimer = 0;
        normalAnimSet = null;
        savedNormalPalette = -1L;
    }

    @Override
    public RewindState captureRewindState() {
        return createRewindState(paletteState, paletteFrame, paletteTimer, 0, -1, savedNormalPalette, -1L);
    }

    @Override
    public void restoreRewindState(RewindState snapshot) {
        // This controller's snapshots keep the opaque presentation tier unset.
        // A scene binding restores its explicitly tiered owner's RAM after rebinding;
        // interpreting that foreign state here would replace captured player physics.
        if (snapshot == null || snapshot.presentationTier() != -1) return;
        restoreCoreRewindState(snapshot);
        paletteState = snapshot.paletteState();
        paletteFrame = snapshot.paletteFrame();
        paletteTimer = snapshot.paletteTimer();
        savedNormalPalette = snapshot.savedNormalPalette();
        boolean active = snapshot.state() == SuperState.SUPER;
        reconcileRewindPhysicsAndAnimationProfile(active);
        if (snapshot.state() == SuperState.TRANSFORMING) {
            // Sonic_CheckGoSuper installs Super physics before the palette ends;
            // the run threshold and animation scripts switch only on activation.
            PlayableSpriteInternalAccess.installSuperPhysicsProfile(player, this, getSuperProfile());
        }
        SpriteAnimationSet scripts = active ? effectiveSuperAnimSet() : normalAnimSet;
        if (scripts != null) player.setAnimationSet(scripts);
        // Palette cells and Obj7E are restored by their registered world owners.
        // Never replay music, ring writes or object allocation during restore.
    }

    @Override
    public void loadRomData(RomByteReader reader) {
        var presentation = loadPresentation(reader);
        if (presentation == null) return;
        paletteData = presentation.cycle();
        paletteReader = reader;
        superAnimSet = presentation.scripts();
    }

    static DonorSuperSonicArt.Presentation loadPresentation(RomByteReader reader) {
        int addr = address(reader, Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_ADDR);
        int len = Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_LEN;
        if (addr == 0 || addr + len > reader.size()) {
            LOGGER.warning("Super Sonic palette data not available at ROM address 0x"
                    + Integer.toHexString(addr));
            return null;
        }
        LOGGER.fine("Loaded Super Sonic palette data: " + len + " bytes from ROM 0x"
                + Integer.toHexString(addr));

        // Obj01 shares mappings and DPLCs. SuperSonicAniData (s2.asm:38773-38819)
        // keeps the roll scripts and places SupSonAni_Transform at $1F.
        var scripts = new Sonic2PlayerArt(reader).loadSuperSonicAnimationSet();
        // PalCycle_SuperSonic (s2.asm:3131-3143) writes four words from Normal_palette+4.
        return new DonorSuperSonicArt.Presentation(scripts, reader.slice(addr, len),
                CYCLE_WRAP_OFFSET / (COLORS_PER_FRAME * Short.BYTES), CYCLE_TIMER);
    }

    @Override
    protected int getRingDrainInterval() {
        return Sonic2Constants.SUPER_SONIC_RING_DRAIN_INTERVAL;
    }

    @Override
    protected int getMinRingsToTransform() {
        return Sonic2Constants.SUPER_SONIC_MIN_RINGS;
    }

    @Override
    protected PhysicsProfile getSuperProfile() {
        return PhysicsProfile.SONIC_2_SUPER_SONIC;
    }

    @Override
    protected PhysicsProfile getNormalProfile() {
        // Obj02_Init (loc_1B8D8) retains Tails' $0F standing radius;
        // normal-state rewind must not install Sonic's $13 body/balance profile.
        return com.openggf.sprites.playable.PlayableArchetype.isTails(player)
                ? PhysicsProfile.SONIC_2_TAILS : PhysicsProfile.SONIC_2_SONIC;
    }

    @Override
    protected void onTransformationStarted() {
        normalAnimSet = player.getAnimationSet();
        // Frame zero of the S2 fade restores S2 blues. With another sheet, retain
        // the selected character's four colours (also across a rewind mid-fade).
        if (paletteState == 0 && CrossGameFeatureInternalAccess.separateMoveArt(player)) {
            var target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
            if (target != null) {
                savedNormalPalette = 0;
                for (int i = 0; i < COLORS_PER_FRAME; i++) {
                    var colour = target.palette().getColor(FIRST_COLOR_INDEX + i);
                    int word = com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(colour);
                    savedNormalPalette |= (long) word << (16 * i);
                }
            }
        }
        paletteState = 1;
        // ROM Sonic_CheckGoSuper (s2.asm:37476-37477) writes Super_Sonic_palette and
        // Palette_timer but deliberately does NOT write Palette_frame; the same holds
        // for the second entry point at s2.asm:26204-26205. Palette_frame therefore
        // carries over from whatever the previous cycle left - $0000 on a fresh level
        // (RAM clear), $00F8 after a revert on the shipped ROM (see updatePaletteFade).
        // Zeroing it here would be the fixBugs = 1 behaviour by proxy.
        // ROM Sonic_CheckGoSuper: move.b #$F,(Palette_timer).w (s2.asm:37477).
        // $F is the transformation's own first interval; 3 is only the value
        // PalCycle_SuperSonic reloads on every step AFTER the first
        // (s2.asm:3129). Seeding 3 here shortened the fade's opening step from
        // 16 frames to 4.
        paletteTimer = 0xF;
        // Sonic_CheckGoSuper writes only Obj7E's ID at $FFD040, before the
        // timer/status and audio writes (REV01 $1AB6C: 11FC 007E D040).
        ensureStarsObject();
        // Sonic_CheckGoSuper unconditionally writes $A00/$30/$100, including
        // when Status_Underwater is already set. Sonic_Water's existing-water
        // branch retains that bank (s2.asm:37481-37483,36379-36382).
        PlayableSpriteInternalAccess.publishNativeSpeedConstantsWaterState(player, false);
        PlayableSpriteInternalAccess.publishNativeSpeedWords(player, 0xA00, 0x30, 0x100);
        // Sonic_CheckGoSuper (s2.asm:37480-37487): timer zero and raw bit one are independent.
        player.setInvincibleFrames(0);
        PlayableSpriteInternalAccess.writeNativeSecondaryInvincibility(player, true);
        var moves = CrossGameFeatureInternalAccess.movesFor(player);
        if (moves != null) {
            startDonatedTransformationAudio(moves);
            return;
        }
        CrossGameFeatureInternalAccess.playTransformationSound(player, null, Sonic2AudioConstants.SFX_SUPER_TRANSFORM);
        // This request follows PlaySound on the SAME Sonic_CheckGoSuper call,
        // not PalCycle_SuperSonic's later control release ($1AB90-$1ABA3).
        // Native $96 and the engine playlist ID are different namespaces:
        // GameMusic.SUPER resolves the loader's legacy Super key, not raw $96.
        GameServices.audio().playMusic(GameMusic.SUPER);
    }

    /**
     * Donated form of Sonic_CheckGoSuper's two requests, in the order the Sonic 2
     * driver services them rather than the order the 68K writes them.
     *
     * <p>Natively PlaySound (s2.asm:1535-1539) writes $DF to SFX0 and PlayMusic
     * (s2.asm:1520-1528) then fills Music0. sndDriverInput (s2.asm:1270-1332)
     * hands the music to QueueToPlay and the sound to the Z80 queue; zCycleQueue
     * (s2.sounddriver.asm:1496-1550) leaves that queue alone while QueueToPlay is
     * occupied, so the song loads first and the sound is admitted on the
     * following driver pass, after the music load. The sound therefore survives
     * and plays over the song.
     *
     * <p>A donor has no mailbox on the host: both requests reach the presentation
     * at once, in call order, and the donor's ordinary music load stops all SFX
     * (GameAudioProfile.OrdinaryMusicSfxPolicy.STOP_ALL). Requesting the sound
     * first, as the 68K does, silenced it on the same frame. The driver's
     * one-pass delay of the sound is not reproduced.
     */
    private void startDonatedTransformationAudio(CrossGameFeatureProvider moves) {
        if (com.openggf.game.internal.HostedSuperForm.prepareMusic(player)) {
            GameServices.audio().playDonorMusic(moves.getDonorGameId(), GameMusic.SUPER);
        }
        CrossGameFeatureInternalAccess.playTransformationSound(player, moves, Sonic2AudioConstants.SFX_SUPER_TRANSFORM);
    }

    @Override
    protected boolean updateTransformationAnimation() {
        // The transformation ends when the PALETTE FADE ends, not when an
        // animation or a counter does. Nothing in Sonic's own code clears
        // obj_control after Sonic_CheckGoSuper sets it to $81 (s2.asm:37479):
        // there is no `clr.b obj_control(a0)` anywhere in s2.asm, and
        // SupSonAni_Transform terminates `$FD, 0` (:38819), which SAnim_End_FD
        // handles by writing anim(a0) and nothing else (:38439). The one clear
        // that runs on this path is PalCycle_SuperSonic's, on the pass that
        // takes Palette_frame to $30:
        //   move.b #0,(MainCharacter+obj_control).w  ; restore Sonic's movement
        // (s2.asm:3139). So the freeze's length is a consequence of $F, the
        // reloads of 3 and the six steps to $30 -- derived, never chosen. This
        // used to count down an invented 30-frame timer instead.
        updatePaletteFade();
        return paletteState != 1;
    }

    @Override
    protected void onSuperActivated() {
        paletteState = -1;
        // PalCycle_SuperSonic reloads 3 before the final fade step, then writes
        // state=-1/obj_control=0 (s2.asm:3129-3139). Keep that timer: the first
        // normal-cycle entry follows four ticks later; only that entry reloads 7.
        // Swap to Super Sonic animation set
        SpriteAnimationSet effectiveSuper = effectiveSuperAnimSet();
        if (effectiveSuper != null) {
            player.setAnimationSet(effectiveSuper);
        }
        // Hide shield - Super Sonic doesn't display shields
        player.setShieldVisible(false);
        LOGGER.info("Super Sonic activated (S2)");
    }

    /**
     * Places the super-form stars in the SST the game's ROM owns for it.
     *
     * <p>{@code ObjID_SuperSonicStars} is written straight into the fixed
     * {@code SuperSonicStars} SST and never runs {@code FindFreeObj}, so
     * allocating one from the dynamic pool would consume a level-object slot the
     * ROM never consumes and displace every later object -- and SST order is
     * execution order. See {@link PowerUpRules#superStarsFixedSlotIndex()}.
     * A negative index keeps ordinary dynamic allocation.
     */
    private void ensureStarsObject() {
        ObjectManager objects = GameServices.level().getObjectManager();
        GameRules rules = player != null ? player.getGameRules() : null;
        PowerUpRules powerUp = rules != null ? rules.powerUp() : null;
        int fixedSlot = powerUp != null ? powerUp.superStarsFixedSlotIndex() : -1;
        for (var object : objects.getActiveObjects()) {
            if (object.isDestroyed()) continue;
            if (object instanceof SuperSonicStarsObjectInstance stars && stars.isOwnedBy(player)
                    && (fixedSlot < 0 || stars.getSlotIndex() == fixedSlot)) {
                // An ID-only write cannot reset routine, mapping_frame,
                // anim_frame_duration or objoff_30/31 in the existing SST.
                return;
            }
            if (fixedSlot >= 0 && object instanceof AbstractObjectInstance occupant
                    && occupant.getSlotIndex() == fixedSlot) {
                // Cross-kind ID-only SST rewriting needs retained byte state,
                // which this typed object API does not provide. Preserve the
                // foreign occupant rather than registering duplicate owners.
                LOGGER.warning("Cannot rewrite foreign Super stars SST occupant at slot " + fixedSlot);
                return;
            }
        }
        var stars = new SuperSonicStarsObjectInstance(player);
        if (fixedSlot >= 0) {
            ObjectLifetimeOps.addDynamicAtReservedSlot(objects, stars, fixedSlot);
            return;
        }
        objects.addDynamicObject(stars);
    }

    @Override
    protected void updateSuperPalette() {
        // ROM: PalCycle_SuperSonic_normal (loc_21E6)
        if (paletteState != -1) return;

        paletteTimer--;
        if (paletteTimer >= 0) return;

        paletteTimer = CYCLE_TIMER;

        // Read current frame offset, then advance
        int frameOffset = paletteFrame;
        paletteFrame += 8;

        // fixBugs (s2.asm:27 `fixBugs = 0`, block at s2.asm:3210-3216): after
        // `addq.w #8,(Palette_frame)` the shipped branch is `cmpi.w #$78 / blo.s`, so the
        // cycle wraps as soon as the counter REACHES $78 and the $70 entry is the last
        // one ever displayed -- the $78 frame of the Super Sonic cycle is skipped. The
        // fixBugs=1 branch uses `bls.s`, which lets $78 display before wrapping. The
        // engine models the shipped branch.
        if (paletteFrame >= CYCLE_WRAP_OFFSET) {
            paletteFrame = FADE_COMPLETE_OFFSET;
        }

        applyPaletteFrame(frameOffset);
    }

    @Override
    protected int getTransformationAnimationId() {
        // The transformation pose belongs to the S2 sheet. Keep the current pose on a foreign sheet.
        return CrossGameFeatureInternalAccess.separateMoveArt(player)
                ? player.getAnimationId() : super.getTransformationAnimationId();
    }

    private SpriteAnimationSet effectiveSuperAnimSet() {
        // S2 changes scripts in place. The powered scripts index S2 mappings and cannot be
        // installed over another game's art. The palette cycle and powered physics still apply.
        if (CrossGameFeatureInternalAccess.separateMoveArt(player)) return normalAnimSet;
        if (superAnimSet == null) {
            return null;
        }
        if (!CrossGameFeatureInternalAccess.donatedArt(player)) {
            return superAnimSet;
        }
        if (normalAnimSet == null && player != null && getState() != SuperState.SUPER) {
            normalAnimSet = player.getAnimationSet();
        }
        return CrossGameFeatureInternalAccess.adaptSuperAnimationSet(
                player != null ? player.currentCrossGameFeatures() : GameServices.crossGameFeatures(),
                superAnimSet, normalAnimSet);
    }

    @Override
    protected void onRevertStarted() {
        paletteState = 2;
        // ROM: move.w #$28,(Palette_frame).w on revert
        paletteFrame = 0x28;
        // Sonic_RevertToNormal (s2.asm:37529-37535) leaves Palette_timer live.
        // Sonic_RevertToNormal writes prev_anim=Run before Sonic_Animate
        // (s2.asm:37529-37535; REV01 $1AC04: 117C 0001 001D). Preserve the
        // exact sentinel: Roll must restart, while an already selected Run
        // must keep its script phase because anim still equals prev_anim.
        player.publishRunAsPreviousAnimation();
        // Unlike transformation, Sonic_RevertToNormal checks Status_Underwater
        // after installing normal speeds and writes $300/$6/$40 when set
        // (s2.asm:37536-37545). This changes the speed bank without changing
        // water status or applying another entry/exit velocity adjustment.
        PlayableSpriteInternalAccess.publishNativeSpeedConstantsWaterState(player, player.isInWater());
        // ROM: move.w #1,invincibility_time(a0). Besides the one-frame grace
        // period, this is how Sonic_RevertToNormal restores the zone music: it
        // plays none itself and lets Obj01_ChkInvin re-issue Level_Music when
        // the timer expires on the next tick.
        // Sonic_RevertToNormal (s2.asm:37535-37542) never sets status_secondary.invincible.
        // If teleport moved that bit away, this WORD remains one until another native producer sets the bit.
        player.setInvincibleFrames(1);
        // Sonic_RevertToNormal (s2.asm:37535-37542) writes after invincibility_time=1; shoes are ignored.
        PlayableSpriteInternalAccess.publishNativeSpeedWords(player, player.isInWater() ? 0x300 : 0x600,
                player.isInWater() ? 6 : 0xC, player.isInWater() ? 0x40 : 0x80);
        // Restore normal animation set
        if (normalAnimSet != null) {
            player.setAnimationSet(normalAnimSet);
        }
        // Re-show shield
        player.setShieldVisible(true);
        // Destroy Super Sonic stars
        // World restore can recreate Obj7E. Resolve the current owning instance,
        // as KiS2 does, instead of destroying an erased Java object reference.
        var level = GameServices.levelOrNull();
        ObjectManager objects = level == null ? null : level.getObjectManager();
        if (objects != null) {
            for (var object : objects.getActiveObjects()) {
                if (object instanceof SuperSonicStarsObjectInstance stars && stars.isOwnedBy(player)) {
                    stars.destroy();
                }
            }
        }
        LOGGER.info("Super Sonic deactivated (S2)");
    }

    /**
     * Advances the palette fade animation (used during transformation and revert).
     *
     * <p>ROM reference: {@code PalCycle_SuperSonic} fade-in (state 1) and
     * {@code PalCycle_SuperSonic_revert} (state 2).
     *
     * <p>Fade-in (state 1): reads frame, then advances palette frame forward every 3 frames.
     * When frame reaches 0x30, fade-in is complete (state transitions to -1).
     *
     * <p>Fade-out (state 2): reads frame, then retreats palette frame backward every 3 frames.
     * When frame underflows below 0, palette cycling stops (state transitions to 0).
     */
    private void updatePaletteFade() {
        if (paletteState == 0) return;

        paletteTimer--;
        if (paletteTimer >= 0) return;

        paletteTimer = 3;

        if (paletteState == 1) {
            // ROM: move.w (Palette_frame).w,d0 / addq.w #8,(Palette_frame).w
            // Read current frame before incrementing
            int frameOffset = paletteFrame;
            paletteFrame += 8;

            // ROM: cmpi.w #$30,(Palette_frame).w / blo.s +
            // When paletteFrame reaches 0x30, fade-in is complete
            if (paletteFrame >= FADE_COMPLETE_OFFSET) {
                paletteState = -1;
            }

            applyPaletteFrame(frameOffset);

        } else if (paletteState == 2) {
            // ROM: move.w (Palette_frame).w,d0 / subq.w #8,(Palette_frame).w
            // Read current frame before decrementing
            int frameOffset = paletteFrame;
            paletteFrame -= 8;

            // ASSEMBLY FLAG: fixBugs (docs/s2disasm/s2.asm:27), 0 in the shipped ROM.
            // THE ENGINE IMPLEMENTS THE SHIPPED (UN-FIXED) BRANCH. `subq.w #8` from 0
            // borrows, and PalCycle_SuperSonic_revert then does
            //   move.b #0,(Palette_frame).w        (s2.asm:3180)
            // a BYTE write to a WORD variable, i.e. to the HIGH byte only, so the
            // underflowed $FFF8 becomes $00F8 and Palette_frame is left at $F8 rather
            // than 0 -- the disassembly's own note, "This does not clear the full
            // variable, causing this palette cycle to behave incorrectly the next time
            // it is activated." With fixBugs = 1 the instruction is
            // move.w #0,(Palette_frame).w (s2.asm:3176) and the variable is fully
            // cleared.
            //
            // The residual IS observable: Sonic_CheckGoSuper writes Super_Sonic_palette
            // and Palette_timer but NOT Palette_frame (s2.asm:37476-37481), so a second
            // transformation resumes PalCycle_SuperSonic_normal from $F8. Only
            // Sonic_RevertToNormal (s2.asm:37530, $28) and the title-card/Super seed at
            // s2.asm:13036 ($30) re-seed it, and neither runs on that path.
            //
            // Engine divergence noted, not modelled: at $F8 the ROM indexes 8 bytes past
            // the end of CyclingPal_SSTransformation for one frame; applyPaletteFrame
            // bounds-checks and leaves the palette untouched instead of reading whatever
            // follows the table in ROM.
            //
            // ROM: bcc.s + (branch if no borrow) -- the clear runs only on underflow.
            if (paletteFrame < 0) {
                paletteFrame = paletteFrame & 0x00FF;
                paletteState = 0;
            }

            applyPaletteFrame(frameOffset);
        }
    }

    /**
     * Applies a single palette frame from the ROM data to Sonic's palette.
     *
     * <p>ROM: Writes 8 bytes (4 MD colors) from {@code CyclingPal_SSTransformation + frameOffset}
     * to {@code Normal_palette+4} (palette line 1, colors 2-5).
     *
     * @param frameOffset byte offset into paletteData (must be 8-aligned, 0x00-0x78)
     */
    private void applyPaletteFrame(int frameOffset) {
        if (paletteData == null || paletteData.length == 0) return;
        if (frameOffset < 0 || frameOffset + 8 > paletteData.length) return;

        PaletteTarget target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
        if (target == null) return;

        Palette palette = target.palette();

        // Write 4 colors at indices 2, 3, 4, 5 from ROM data
        // ROM: move.l (a0,d0.w),(a1)+ / move.l 4(a0,d0.w),(a1)
        // Each color is 2 bytes in Mega Drive format (0BBB0GGG0RRR0)
        for (int i = 0; i < COLORS_PER_FRAME; i++) {
            var colour = palette.getColor(FIRST_COLOR_INDEX + i);
            if (paletteState == 0 && savedNormalPalette != -1L) {
                colour.fromSegaFormat((int) (savedNormalPalette >>> (16 * i)));
            } else {
                colour.fromSegaFormat(paletteData, frameOffset + i * 2);
            }
        }
        applyTeamWaterFrame(frameOffset);

        // Mark palette dirty for GPU re-upload
        GraphicsManager gfx = GameServices.graphics();
        if (gfx.isGlInitialized()) {
            gfx.cachePaletteTexture(palette, target.gpuLine());
        }
    }

    private void applyTeamWaterFrame(int frameOffset) {
        var row = SuperStateInternalAccess.teamWater(this);
        if (row == null) return;
        if (paletteState == 0) {
            for (int i = 0; i < COLORS_PER_FRAME; i++) row.restore(FIRST_COLOR_INDEX + i);
            return;
        }
        int base = 0;
        if (CrossGameFeatureInternalAccess.movesFor(player) == null) {
            // PalCycle_SuperSonic (s2.asm:3119-3232), fixBugs = 0 omits the
            // underwater fade-in. The fixed version mirrors it as well.
            if (getState() == SuperState.TRANSFORMING) return;
            base = switch (GameServices.level().getFeatureZoneId()) {
                case Sonic2ZoneConstants.ROM_ZONE_CPZ -> Sonic2Constants.CYCLING_PAL_CPZ_UW_SS_TRANSFORMATION_ADDR;
                case Sonic2ZoneConstants.ROM_ZONE_ARZ -> Sonic2Constants.CYCLING_PAL_ARZ_UW_SS_TRANSFORMATION_ADDR;
                default -> 0;
            };
            if (base != 0) base = address(paletteReader, base);
        }
        for (int i = 0; i < COLORS_PER_FRAME; i++) {
            var colour = row.current().getColor(FIRST_COLOR_INDEX + i);
            int offset = frameOffset + i * 2;
            if (base == 0) colour.fromSegaFormat(paletteData, offset);
            else colour.fromSegaFormat(paletteReader.readU16BE(base + offset));
        }
    }

    @Override
    protected void updatePostRevertEffects() {
        // Continue palette fade-out after state returns to NORMAL.
        // Only handle state 2 (fading out) - states 1 and -1 are handled
        // by updateTransformationAnimation() and updateSuperPalette() respectively.
        if (paletteState == 2) {
            updatePaletteFade();
        }
    }

    /** Returns the current palette frame byte offset. */
    public int getPaletteFrame() {
        return paletteFrame;
    }
}
