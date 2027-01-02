package com.openggf.sprites.managers;

import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.resources.DynamicArtDecisionOwner;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PlayerAnimationRules;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableRuntimeContext;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.render.PlayerResidentBanks.Pose;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationScript;

/**
 * Updates a playable sprite's mapping frame based on its animation profile.
 */
@com.openggf.game.ModApi
public class PlayableSpriteAnimation {
    private static final int DEFAULT_RUN_SPEED_THRESHOLD = 0x600;
    private final AbstractPlayableSprite sprite;
    private int lastAnimationId = -1;
    // ROM prev_anim equivalent for the Status_Push frame-end clear: the grounded
    // movement-selected anim byte (WAIT/WALK/BALANCE/...), tracked separately from
    // lastAnimationId because lastAnimationId also carries the engine's push render
    // animation substitution, which the ROM anim byte does not. See
    // ScriptedVelocityAnimationProfile.resolveGroundMovementAnimId.
    private int lastGroundMovementAnimId = -1;
    private int groundMovementAnimSpeedSnapshot = Integer.MIN_VALUE;
    private boolean groundMovementAnimationSuppressed;
    private boolean nextUpdateSuppressed;
    private boolean animationUpdateSuppressedThisFrame;
    private DynamicArtDecisionOwner dynamicArtDecisionOwner;
    private boolean bootstrapDynamicArtPrime;
    private boolean mappingPublishedThisUpdate;

    /**
     * Holds one animation dispatch while the rest of the playable tick runs.
     * Used when a native VBlank sample bisects a CPU sidekick slot after its
     * movement path but before {@code Animate_Tails}.
     */
    public void suppressNextUpdate() {
        nextUpdateSuppressed = true;
    }

    /**
     * Resets the tracked animation ID so the next update sees a mismatch
     * and restarts the current animation script.
     * ROM equivalent: clearing prev_anim to 0 when anim stays the same.
     */
    public void resetLastAnimationId() {
        lastAnimationId = -1;
    }

    /**
     * Publishes a native {@code prev_anim} value without changing the selected
     * animation or its current script state. The next update restarts only when
     * the selected animation differs from this exact ROM-visible value.
     */
    public void publishPreviousAnimationId(int nativePrevAnimId) {
        lastAnimationId = nativePrevAnimId;
    }

    void initializePreviousAnimationIdIfUnset() {
        if (lastAnimationId < 0) {
            lastAnimationId = 0;
        }
    }

    public PlayableSpriteAnimation(AbstractPlayableSprite sprite) {
        this.sprite = sprite;
    }

    public void setDynamicArtDecisionOwner(
            DynamicArtDecisionOwner dynamicArtDecisionOwner) {
        this.dynamicArtDecisionOwner = dynamicArtDecisionOwner;
    }

    DynamicArtDecisionOwner dynamicArtDecisionOwner() { return dynamicArtDecisionOwner; }

    public boolean hasDynamicArtDecisionOwner() {
        return dynamicArtDecisionOwner != null;
    }

    public void setBootstrapDynamicArtPrime(boolean bootstrapDynamicArtPrime) {
        this.bootstrapDynamicArtPrime = bootstrapDynamicArtPrime;
    }

    private PlayerAnimationRules playerAnimationRulesOrNull() {
        GameRules rules = sprite.getGameRules();
        if (rules != null && rules.playerAnimation() != null) {
            return rules.playerAnimation();
        }
        return null;
    }

    /**
     * Captures the previous-animation tracker. {@link #lastAnimationId} gates
     * {@link #resetScriptState()} on every {@link #update(int)} call: when the
     * sprite's {@code animationId} differs from {@code lastAnimationId}, the
     * script's frame index/tick are reset to 0. Without snapshotting it,
     * a rewound run can have the same {@code animationId} in the sprite
     * snapshot but a stale {@code lastAnimationId} from the live forward run,
     * causing a spurious script reset (or skipping a real one) on the first
     * replay tick. That drift propagates into {@code mappingFrame},
     * {@code animationFrameIndex}, and {@code animationTick} after long
     * forward+rewind cycles (surfaced by TestRewindTorture).
     */
    public RewindState captureRewindState() {
        return new RewindState(lastAnimationId, lastGroundMovementAnimId);
    }

    public void restoreRewindState(RewindState state) {
        if (state == null) {
            lastAnimationId = -1;
            lastGroundMovementAnimId = -1;
            return;
        }
        lastAnimationId = state.lastAnimationId();
        lastGroundMovementAnimId = state.lastGroundMovementAnimId();
    }

    @com.openggf.game.ModApi
    public record RewindState(int lastAnimationId, int lastGroundMovementAnimId) {}

    PlayableAnimationInternalAccess.PresentationState capturePresentationState() {
        return new PlayableAnimationInternalAccess.PresentationState(lastAnimationId, lastGroundMovementAnimId,
                groundMovementAnimSpeedSnapshot, groundMovementAnimationSuppressed,
                nextUpdateSuppressed, animationUpdateSuppressedThisFrame,
                bootstrapDynamicArtPrime, mappingPublishedThisUpdate, levelFrameCounterThisTick);
    }

    void restorePresentationState(PlayableAnimationInternalAccess.PresentationState state) {
        lastAnimationId = state.lastAnimationId();
        lastGroundMovementAnimId = state.lastGroundMovementAnimId();
        groundMovementAnimSpeedSnapshot = state.groundMovementAnimSpeedSnapshot();
        groundMovementAnimationSuppressed = state.groundMovementAnimationSuppressed();
        nextUpdateSuppressed = state.nextUpdateSuppressed();
        animationUpdateSuppressedThisFrame = state.animationUpdateSuppressedThisFrame();
        bootstrapDynamicArtPrime = state.bootstrapDynamicArtPrime();
        mappingPublishedThisUpdate = state.mappingPublishedThisUpdate();
        levelFrameCounterThisTick = state.levelFrameCounterThisTick();
    }

    /** Publish an admitted Move/Roll pose before terrain contact can change dispatch state. */
    void publishGroundPoseAnimation(int frameCounter) {
        // The existing forced-byte owner must also govern this earlier publication entry.
        if (sprite.getForcedAnimationId() >= 0) return;
        if (sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile) {
            int scriptCount = sprite.getAnimationSet() != null ? sprite.getAnimationSet().getScriptCount() : 0;
            Integer selected = profile.resolveAnimationId(sprite, frameCounter, scriptCount, false);
            if (selected != null) sprite.setAnimationId(selected);
        }
    }

    public void captureGroundMovementAnimSpeed(short speed) {
        groundMovementAnimSpeedSnapshot = speed;
    }

    public void clearGroundMovementAnimSpeed() {
        groundMovementAnimSpeedSnapshot = Integer.MIN_VALUE;
        groundMovementAnimationSuppressed = false;
    }

    public boolean hasGroundMovementAnimSpeed() {
        return groundMovementAnimSpeedSnapshot != Integer.MIN_VALUE;
    }

    public short getGroundMovementAnimSpeed() {
        return hasGroundMovementAnimSpeed() ? (short) groundMovementAnimSpeedSnapshot : sprite.getGSpeed();
    }

    public void suppressGroundMovementAnimationForFrame() {
        groundMovementAnimationSuppressed = true;
    }

    public boolean isGroundMovementAnimationSuppressed() {
        return groundMovementAnimationSuppressed;
    }

    /**
     * The {@code Level_frame_counter} value this tick is running on, latched so
     * the walk/run publish path can evaluate a ROM gate that reads it -- S2's
     * {@code SAnim_SuperWalk} tests {@code (Level_frame_counter+1) & 3}
     * (docs/s2disasm/s2.asm:38534-38536). This is the level main-loop counter
     * the animation update is already handed, NOT the object-visible
     * {@code V_int_run_count}; {@code SpriteManager.setFrameCounter} exists to
     * keep it aligned with the ROM's for exactly this class of gate.
     */
    private int levelFrameCounterThisTick;

    private java.util.function.Consumer<Runnable> initialDplcPreparation;

    /** Run the real player pass, retaining only its prepared DPLC submission. */
    Runnable prepareInitialNativeDplc(Runnable playerPass) {
        if (initialDplcPreparation != null) throw new IllegalStateException("Initial DPLC preparation cannot nest");
        Runnable[] pending = {null};
        initialDplcPreparation = command -> {
            if (pending[0] != null) throw new IllegalStateException("Player prepared DPLC twice in one initial pass");
            pending[0] = command;
        };
        try {
            playerPass.run();
        } finally {
            initialDplcPreparation = null;
        }
        return pending[0];
    }

    public void update(int frameCounter) {
        levelFrameCounterThisTick = frameCounter;
        if (sprite != null && !sprite.isNativeSlotPresent()) {
            return;
        }
        mappingPublishedThisUpdate = false;
        updateAnimation(frameCounter);
        if (mappingPublishedThisUpdate && !sprite.isObjectMappingFrameControl()) {
            var manager = sprite.currentSpriteManagerOrNull();
            if (manager != null) manager.nativePlayerArtBindings.ordinaryMappingPublished(sprite);
        }
        if (dynamicArtDecisionOwner != null) {
            var pose = new Pose(PlayableSpriteInternalAccess.drawnMappingFrame(sprite), sprite.getRenderHFlip(), sprite.getRenderVFlip());
            if (bootstrapDynamicArtPrime) {
                dynamicArtDecisionOwner.prime(pose);
            } else if (initialDplcPreparation != null) {
                initialDplcPreparation.accept(dynamicArtDecisionOwner.prepareInitialSubmission(pose));
            } else {
                dynamicArtDecisionOwner.observe(pose);
            }
        }
        submitBodyLoadPlc();
        // Obj05 (Tails' tails) is NOT dispatched here. Its SST lives in
        // LevelOnly_Object_RAM, which starts after Object_RAM_End /
        // Dynamic_Object_RAM_End (docs/s2disasm/s2.constants.asm:1144-1152), so
        // ROM executes it after EVERY dynamic level object, not immediately after
        // Obj02. S3K places Tails_tails identically in Level_object_RAM after
        // Dynamic_object_RAM_end (docs/skdisasm/sonic3k.constants.asm:314-322).
        // SpriteManager.advanceTailsTailsAfterObjectExecution() owns that slot.
    }

    /**
     * S3K Obj_Sonic/Obj_Tails/Obj_Knuckles call their {@code *_Load_PLC} right after {@code Animate_*}
     * (sonic3k.asm loc_10C7A, and the Tails/Knuckles equivalents). The control routine skips both while
     * {@code object_control} bit 1 hands the mapping frame to an object; a player ability's own raw frames (Knuckles'
     * glide, slide and climb) still load. The hurt and death routines call them through sub_125E0/sub_15842/sub_17D1E
     * without that test. A game that records V-int DMA work receives the routine's inputs, or learns that an object
     * owned the frame; rendering keeps its own upload path.
     */
    private void submitBodyLoadPlc() {
        if (sprite == null) {
            return;
        }
        // Only the session's own playables run Obj_Sonic/Tails/Knuckles; ghost and preview copies never queue DMA.
        var sprites = sprite.currentSpriteManagerOrNull();
        if (sprites == null || !sprites.getAllSprites().contains(sprite)) {
            return;
        }
        var level = sprite.currentLevelManagerIfAvailable();
        var objects = level != null ? level.getObjectManager() : null;
        var renderer = sprite.getSpriteRenderer();
        if (objects != null && renderer != null && objects.getObjectServices().runtimeArtCoordinator()
                instanceof com.openggf.game.internal.PlayerDplcDmaSink sink) {
            boolean bypassesObjectControlTest = sprite.isHurt() || sprite.getDead() || sprite.isDrowningDeath();
            if (PlayableSpriteInternalAccess.objectOwnsMappingFrame(sprite)
                    && !bypassesObjectControlTest) {
                sink.playerLoadPlcOwnedByObject(sprite);
                return;
            }
            int frame = sprite.getMappingFrame();
            sink.playerLoadPlc(sprite, frame, renderer.dplcFrame(frame));
        }
    }

    private void clearSineCosineInputFraction() {
        var level = sprite.currentLevelManagerIfAvailable();
        var objects = level != null ? level.getObjectManager() : null;
        if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, sprite, 0);
    }

    private void publishMappingFrame(int frame) {
        sprite.setMappingFrame(frame);
        mappingPublishedThisUpdate = true;
    }

    private void updateAnimation(int frameCounter) {
        animationUpdateSuppressedThisFrame = false;
        if (sprite == null) {
            return;
        }
        if (nextUpdateSuppressed) {
            nextUpdateSuppressed = false;
            animationUpdateSuppressedThisFrame = true;
            return;
        }
        var dust = sprite.getSpindashDustController();
        if (dust != null && !NativeDustDisplayInternalAccess.owns(sprite) && (dust.fixedSlotIndex() < 0
                || !NativeCompetitionTitlePlayableScope.suppressFixedDustFor(sprite))) {
            dust.update();
        }

        // Knuckles_Climbing_Onto_Ledge / Knuckles_Climb_Ledge owns the
        // mapping but still reaches Animate's anim_frame_duration decrement
        // after movement (KiS2 SAnim_Do; S3K Animate_Knuckles). The next
        // movement pass polls zero before consuming another table entry.
        if (sprite.isObjectMappingFrameControl()
                && sprite.getSecondaryAbility() == com.openggf.sprites.playable.SecondaryAbility.GLIDE
                && sprite.getDoubleJumpFlag() == 5 && sprite.getAnimationTick() > 0) {
            sprite.setAnimationTick(sprite.getAnimationTick() - 1);
        }

        SpriteAnimationProfile profile = sprite.getAnimationProfile();
        boolean scripted = sprite.getAnimationSet() != null && !sprite.getAnimationSet().getAllScripts().isEmpty();
        if (scripted) {
            int forced = sprite.getForcedAnimationId();
            if (forced < 0 && profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
                clearPushForAnimationChange(velocityProfile, frameCounter,
                        sprite.getAnimationSet().getScriptCount());
            }
            // Both branches must be Integer (not int) so null from resolveAnimationId
            // doesn't trigger auto-unboxing NPE via JLS ternary type inference.
            Integer desiredAnimId = forced >= 0
                    ? Integer.valueOf(forced)
                    : resolveDesiredAnimationId(profile, frameCounter);
            if (desiredAnimId != null && desiredAnimId != sprite.getAnimationId()) {
                sprite.setAnimationId(desiredAnimId);
            }
            restoreWaterTunnelPreviousAnimation(profile);
        }

        if (sprite.isObjectMappingFrameControl() && !selectedNonWalkScriptOverridesTumbleMapping()) {
            // Only object_control bit 1 skips Animate and owns both flips
            // (loc_16614, sonic3k.asm:30489-30498). Knuckles' glide supplies
            // the mapping, but Animate_Knuckles (sonic3k.asm:33080-33090)
            // and KiS2 SAnim_Do (docs/kis2disasm/s2.asm:41259-41269) still
            // copy facing before checking the animation timer.
            if (PlayableSpriteInternalAccess.objectOwnsMappingFrame(sprite)) {
                return;
            }
            applyDefaultFacingRenderFlips();
        } else if (scripted) {
            int nativeAnimation = sprite.getAnimationId();
            int strikeId = HomingStrikePose.select(sprite.getAnimationSet(), sprite.getXSpeed(), sprite.getYSpeed());
            var homing = PlayableSpriteInternalAccess.homingAttack(sprite);
            boolean strikePose = homing != null && homing.isStriking(sprite)
                    && strikeId >= 0;
            // Only script execution sees the creator pose. Touch/solids still see
            // the native attacking Roll byte, including after rewind restores.
            if (strikePose) sprite.setAnimationId(strikeId);
            try {
                updateScriptedAnimation(frameCounter);
            } finally {
                if (strikePose) sprite.setAnimationId(nativeAnimation);
            }
        } else {
            applyDefaultFacingRenderFlips();
            if (profile != null) {
                int frameCount = sprite.getAnimationFrameCount();
                if (frameCount > 0) {
                    int frame = profile.resolveFrame(sprite, frameCounter, frameCount);
                    publishMappingFrame(frame);
                }
            }
        }
        applyReverseGravityRenderFlipAfterAnimation();
    }

    /**
     * S1's player slot repairs the wind-tunnel animation immediately before
     * Animate: while {@code f_wtunnelmode} is set, a movement-written Walk byte
     * is replaced with {@code prev_anim}. This matters while Obj64 temporarily
     * disables the tunnel push but leaves the mode flag active. The provider
     * predicate keeps the shared animation code driven by native runtime state,
     * without a game or zone branch.
     */
    private void restoreWaterTunnelPreviousAnimation(SpriteAnimationProfile profile) {
        if (!(profile instanceof ScriptedVelocityAnimationProfile velocityProfile)
                || sprite.getAnimationId() != velocityProfile.getWalkAnimId()
                || lastAnimationId < 0) {
            return;
        }
        var levelManager = sprite.currentLevelManagerIfAvailable();
        ZoneFeatureProvider zoneFeatures = levelManager != null
                ? levelManager.getZoneFeatureProvider()
                : null;
        if (zoneFeatures instanceof com.openggf.game.internal.PlayerWaterCurrent current
                ? current.holdsPose(sprite) : zoneFeatures != null && zoneFeatures.isWaterTunnelActive()) {
            sprite.setAnimationId(lastAnimationId);
        }
    }

    private void updateScriptedAnimation(int frameCounter) {
        var animationSet = sprite.getAnimationSet();
        if (animationSet == null) {
            return;
        }
        if (sprite.getAnimationId() != lastAnimationId
                && HomingStrikePose.isStrike(sprite.getAnimationId()) && HomingStrikePose.isStrike(lastAnimationId)) {
            // Direction changes retain the next-frame cursor and duration, including
            // generic fallback transitions. Republish the current phase immediately
            // even on timer-held ticks; shorter authored cycles wrap naturally.
            var redirected = animationSet.getScript(sprite.getAnimationId());
            if (redirected != null && !redirected.frames().isEmpty()) {
                int current = Math.max(0, sprite.getAnimationFrameIndex() - 1) % redirected.frames().size();
                publishMappingFrame(redirected.frames().get(current));
            }
            lastAnimationId = sprite.getAnimationId();
        }
        if (sprite.getAnimationId() != lastAnimationId) {
            SpriteAnimationProfile profile = sprite.getAnimationProfile();
            if (pushUsesWalkSpecialHandler()
                    && profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
                // Animate_Sonic/Tails stores the raw anim byte into prev_anim
                // even when the movement resolver is intentionally null (for
                // example an object-landing Walk write on an airborne-start
                // frame). Keep the walk-special tracker in step with the
                // native comparison without collapsing the raw state.
                PlayerAnimationRules rules = playerAnimationRulesOrNull();
                if (lastAnimationId >= 0
                        && rules != null
                        && rules.animationChangeClearsPush()) {
                    // The raw anim/prev_anim comparison is still authoritative
                    // when the movement resolver intentionally returns null.
                    // A post-player object landing can publish Walk after the
                    // previous Animate pass; on the next player tick, a fresh
                    // wall push must be cleared before Walk selects mappings.
                    sprite.setPushing(false);
                }
                lastGroundMovementAnimId = groundMoveAnimByte(
                        velocityProfile, sprite.getAnimationId());
            }
            resetScriptState();
        }
        var script = animationSet.getScript(scriptIdFor(sprite.getAnimationId()));
        if (script == null || script.frames().isEmpty()) {
            applyDefaultFacingRenderFlips();
            return;
        }

        if (!scriptDelayLatchesRenderOrientation(script)) {
            // Movement keeps the facing in state 3, but turns before state 4
            // (Sonic_Balance, s2.asm:36653-36705). Mirror only the substituted picture.
            if (sprite.getBalanceState() == 3 && sprite.getForcedAnimationId() < 0
                    && sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile
                    && profile.mirrorsBalance(sprite.getAnimationId())) {
                sprite.setRenderFlips(sprite.getDirection() == Direction.RIGHT, false);
            } else {
                applyDefaultFacingRenderFlips();
            }
        }

        // Native walk/run handlers do not all put their timer gate in the same
        // place. S1 Sonic and S2 Tails return before selecting a new mapping;
        // S2 Sonic and the S3K characters publish the current mapping first.
        // Keep that ordering on the per-character animation profile.
        int remaining = sprite.getAnimationTick() - 1;
        int delayOrFlag = script.delay() & 0xFF;
        if (remaining >= 0 && !walkRunPublishesFrameBeforeTimerAdvance(delayOrFlag)) {
            sprite.setAnimationTick(remaining);
            return;
        }

        if (delayOrFlag >= 0x80) {
            updateSpecialScript(delayOrFlag, script, remaining);
            return;
        }

        updateScriptWithDelay(script, delayOrFlag, 0);
    }

    private boolean selectedNonWalkScriptOverridesTumbleMapping() {
        if ((sprite.getFlipType() & 0x80) == 0 || sprite.getAnimationSet() == null) {
            return false;
        }
        SpriteAnimationScript script = sprite.getAnimationSet().getScript(sprite.getAnimationId());
        // S1/S2/S3K dispatch tumble from the $FF walk/run control path. A
        // movement-selected $FE Roll script remains authoritative even while
        // an object continues publishing negative flip_type/flip_angle.
        return script != null && (script.delay() & 0xFF) != 0xFF;
    }

    private boolean scriptDelayLatchesRenderOrientation(SpriteAnimationScript script) {
        PlayerAnimationRules rules = playerAnimationRulesOrNull();
        SpriteAnimationProfile profile = sprite.getAnimationProfile();
        // TAnim_WalkRunZoom decrements anim_frame_duration and returns before
        // reading angle or writing render_flags (s2.asm:41330-41355). Keep the
        // selected slope mapping and its flips as one latched presentation on
        // those timer-held frames. The publication-order profile distinguishes
        // S2 Tails from S2 Sonic without a character/game-name carve-out.
        boolean timerGatePrecedesOrientation =
                profile instanceof ScriptedVelocityAnimationProfile velocityProfile
                        && !velocityProfile.isWalkRunPublishesFrameBeforeTimerAdvance();
        int flag = script.delay() & 0xFF;
        // S1 Sonic_Animate's .walkrunroll (2254-2259) gates all three velocity
        // scripts before they copy logical facing to the render flags.
        boolean specialScriptDelay = rules != null && rules.walkRunDelayLatchesRenderOrientation()
                && (flag == 0xFF || flag == 0xFE || flag == 0xFD);
        return sprite.getAnimationTick() > 0
                && ((flag == 0xFF && timerGatePrecedesOrientation) || specialScriptDelay);
    }

    private boolean walkRunPublishesFrameBeforeTimerAdvance(int delayOrFlag) {
        SpriteAnimationProfile profile = sprite.getAnimationProfile();
        return delayOrFlag == 0xFF
                && profile instanceof ScriptedVelocityAnimationProfile velocityProfile
                && velocityProfile.isWalkRunPublishesFrameBeforeTimerAdvance();
    }

    private void applyDefaultFacingRenderFlips() {
        boolean facingLeft = Direction.LEFT.equals(sprite.getDirection());
        sprite.setRenderFlips(facingLeft, false);
    }

    private void applyReverseGravityRenderFlipAfterAnimation() {
        if (PlayableSpriteInternalAccess.objectOwnsMappingFrame(sprite)) {
            return;
        }
        var gameState = sprite.currentGameStateOrNull();
        if (gameState != null && gameState.isReverseGravityActive()) {
            // S3K runs Animate_Sonic/Tails/Knuckles, then eori.b #2,render_flags
            // under Reverse_gravity_flag (sonic3k.asm:22046-22049, 26294-26298,
            // 30492-30495). object_control bit 1 skips both operations.
            // This is the final orientation consumed by player drawing and trails.
            // Do not XOR gravity again at draw time: two mirrors cancel, leaving
            // the player upright while its movement correctly follows the ceiling.
            sprite.setRenderFlips(sprite.getRenderHFlip(), !sprite.getRenderVFlip());
        }
    }

    private void updateSpecialScript(int startFlag, SpriteAnimationScript script, int remaining) {
        switch (startFlag & 0xFF) {
            case 0xFF -> updateWalkRun(script, remaining);
            case 0xFE -> updateRoll(script, remaining);
            case 0xFD -> updatePush(script, remaining);
            default -> {
                ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
                if (profile != null && profile.isStaticFrameScriptFlags()) {
                    updateStaticFrame(script);
                } else {
                    updateScriptWithDelay(script, 0, 0);
                }
            }
        }
    }

    /**
     * A static-frame script (see {@link ScriptedVelocityAnimationProfile#setStaticFrameScriptFlags}):
     * {@code move.b 1(a1,d1.w),obj.sprite_frame(a0); move.b #0,obj.anim_timer(a0)}, the
     * index left where the owning routine put it.
     */
    private void updateStaticFrame(SpriteAnimationScript script) {
        int frameIndex = Math.max(0, sprite.getAnimationFrameIndex());
        int frame = script.flatByteAt(frameIndex);
        if (frame >= 0) publishMappingFrame(frame);
        sprite.setAnimationTick(0);
    }

    /** The script an animation ID reads: itself, or the active mini form's mapping. */
    private int scriptIdFor(int animId) {
        ScriptedVelocityAnimationProfile.MiniForm form = activeMiniForm();
        return form == null ? animId : form.scriptMap().applyAsInt(animId);
    }

    private ScriptedVelocityAnimationProfile.MiniForm activeMiniForm() {
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        ScriptedVelocityAnimationProfile.MiniForm form = profile != null ? profile.getMiniForm() : null;
        return form != null && form.active().test(sprite) ? form : null;
    }

    /**
     * The mini form's walk/run handler ({@code PlayerAnimateShrunkDynamic}, scddisasm src/objects/player.asm:2740-2789):
     * the flips follow the facing only; an angle outside the walkable range (facing-adjusted angle + $40 at $60 or
     * more) sets the rolling flag with the standing radii and runs the roll handler; otherwise the walk or, from
     * $600, the run script with the speed timer and no slope frame offset.
     */
    private void updateMiniWalk(ScriptedVelocityAnimationProfile.MiniForm form, int remaining) {
        clearSineCosineInputFraction();
        boolean facingLeft = Direction.LEFT.equals(sprite.getDirection());
        int d0 = sprite.getAngle() & 0xFF;
        if (!facingLeft) d0 = ~d0 & 0xFF;                                  // not.b d0
        sprite.setRenderFlips(facingLeft, false);                          // andi.b #$FC; or.b d2
        d0 = (d0 + 0x10 + 0x30) & 0xFF;                                    // addi.b #$10 / addi.b #$30
        if (d0 >= 0x60) {                                                  // cmpi.b #$60,d0; bcs
            sprite.setRollingFlagPreserveRadii(true);                      // bset #2,obj.flags(a0)
            sprite.applyStandingRadii(false);                              // height $A, width 5
            updateRoll(sprite.getAnimationSet().getScript(form.rollAnimId()), remaining);
            return;
        }
        int speed = Math.abs(sprite.getGSpeed());
        SpriteAnimationScript active = sprite.getAnimationSet().getScript(speed >= 0x600 ? form.runAnimId() : form.walkAnimId());
        updateScriptWithDelay(active, computeSpeedDelay(speed, 0x800, 8), 0);
    }

    private void updateWalkRun(SpriteAnimationScript baseScript, int remaining) {
        ScriptedVelocityAnimationProfile.MiniForm miniForm = activeMiniForm();
        if (miniForm != null) {
            updateMiniWalk(miniForm, remaining);
            return;
        }
        clearSineCosineInputFraction(); // loc_126C8/loc_12724 (sonic3k.asm:24852-24904)

        int flipAngle = sprite.getFlipAngle();
        // S3K tests signed flip_type before flip_angle. Obj31 deliberately
        // captures a rider with flip_type=$80 and flip_angle=0 after the
        // player's animation slot; the following Animate dispatch must enter
        // Anim_Tumble even before the drum publishes its first non-zero angle.
        // sonic3k.asm:24844-24852,60697-60710.
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        // A profile without tumble frames (S1 Sonic as a donor) keeps walk/run.
        if (((sprite.getFlipType() & 0x80) != 0 || flipAngle != 0)
                && (profile == null || profile.hasTumbleFrames())) {
            updateTumble(flipAngle);
            return;
        }
        int speed = Math.abs(sprite.getGSpeed());
        if (profile != null
                && profile.isDoubleWalkRunAnimationSpeedWhenSliding()
                && sprite.isSliding()) {
            speed = Math.min(0xFFFF, speed << 1);
        }
        int runThreshold = resolveRunThreshold(profile);

        SpriteAnimationScript walkScript = resolveScript(profile != null ? profile.getWalkAnimId() : -1, baseScript);
        SpriteAnimationScript runScript = resolveScript(profile != null ? profile.getRunAnimId() : -1, baseScript);
        boolean highSpeedTier = profile != null
                && profile.getHighSpeedWalkRunAnimId() >= 0
                && profile.getHighSpeedWalkRunThreshold() > 0
                && speed >= profile.getHighSpeedWalkRunThreshold();
        boolean runTier = !highSpeedTier && speed >= runThreshold;
        // Sonic CD .CheckSpeed: on a 3D ramp SonAni_Run3D replaces every speed tier
        // (scddisasm src/Level/_Objects/Sonic/Main.asm:2761-2770).
        boolean rampTier = profile != null && profile.getPseudo3dRampRunAnimId() >= 0 && onPseudo3dRamp();
        SpriteAnimationScript active;
        int slopeStride;
        if (rampTier) {
            active = resolveScript(profile.getPseudo3dRampRunAnimId(), baseScript);
            slopeStride = 0;
        } else if (highSpeedTier) {
            active = resolveScript(profile.getHighSpeedWalkRunAnimId(), baseScript);
            slopeStride = profile.getHighSpeedSlopeFrameStride();
        } else if (runTier) {
            active = runScript;
            slopeStride = profile != null ? profile.getRunSlopeFrameStride() : 0;
        } else {
            active = walkScript;
            slopeStride = profile != null ? profile.getWalkSlopeFrameStride() : 0;
        }
        if (active == null) {
            active = baseScript;
        }

        // S1 Sonic_Animate keeps obAnim at id_Walk while Status_Push selects
        // SonAni_Push inside the $FF walk/run special handler. Crucially, the
        // handler decrements obTimeFrame and returns while it is non-negative;
        // the push bit is only tested when the animation step expires
        // (01 Sonic.asm:2253-2282,2353-2376). Do not replace the raw animation
        // id or reset the shared special-animation frame index when push begins.
        int slopeOffset = rampTier ? resolvePseudo3dRampSlopeOffset() : resolveSlopeOffset(active, slopeStride);
        int delay = computeSpeedDelay(speed, 0x800, 8);
        if (pushUsesWalkSpecialHandler() && sprite.getPushing()) {
            // S2 Sonic publishes the already-selected walk/run mapping before
            // its timer gate. A push that begins while that timer is live does
            // not select SAnim_Push until the step expires (s2.asm:38614-38639,
            // 38627-38649). Tails and S1 return at the earlier outer timer gate.
            if (walkRunPublishesFrameBeforeTimerAdvance(baseScript.delay() & 0xFF)
                    && remaining >= 0) {
                sprite.setAnimationTick(remaining);
                return;
            }
            SpriteAnimationScript pushScript = resolveScript(
                    profile != null ? profile.getPushAnimId() : -1, baseScript);
            int pushDelay = computeSpeedDelay(speed, 0x800,
                    profile != null ? profile.getPushDelayShift() : 6);
            updateScriptWithDelay(pushScript, pushDelay, 0);
            return;
        }

        if (walkRunPublishesFrameBeforeTimerAdvance(baseScript.delay() & 0xFF)) {
            updateWalkRunBeforeTimerAdvance(active, delay, slopeOffset, remaining);
            return;
        }
        updateScriptWithDelay(active, delay, slopeOffset, true);
    }

    /**
     * S2 Sonic and the S3K character walk/run handlers publish
     * {@code mapping_frame} from the current
     * {@code anim_frame} before decrementing the timer. Only an expired timer
     * advances {@code anim_frame}, so the newly selected mapping becomes
     * visible on the following object tick. S1 gates the mapping write before
     * this point and therefore keeps the already displayed frame latched.
     *
     * <p>ROM: S2 Sonic's {@code SAnim_WalkRun} writes the mapping at
     * s2.asm:38494-38495, then decrements/advances at 38496-38505. S2 Tails
     * instead gates the whole special handler first at 41330-41336, then
     * publishes at 41386-41396. S3K's {@code Animate_Sonic} publishes at
     * sonic3k.asm:24899-24908 before its 24869-24879 timer/advance. S1 returns
     * on the timer gate before selecting a walk/run mapping
     * ({@code _incObj/01 Sonic.asm:2145-2149,2198-2209}).
     */
    private void updateWalkRunBeforeTimerAdvance(
            SpriteAnimationScript script,
            int delay,
            int frameOffset,
            int remaining
    ) {
        if (script == null || script.frames().isEmpty()) {
            return;
        }

        int frameIndex = sprite.getAnimationFrameIndex();
        if (frameIndex < 0) {
            frameIndex = 0;
            sprite.setAnimationFrameIndex(0);
        }
        if (frameIndex > script.frames().size()) {
            // The walk/run special handler reads its frame byte with an
            // unchecked `move.b 1(a1,d1.w),d0` and tests only `cmpi.b #-1,d0`
            // (sonic3k.asm:24899-24904). An anim_frame stranded past this
            // script's own frames by a longer table therefore reads on into the
            // following script's bytes rather than restarting. That is exactly
            // what happens when Tails puts the player down: sub_1459E writes
            // `move.w #$22<<8,anim(a1)`, so prev_anim is zeroed alongside the
            // carried anim byte (sonic3k.asm:27431) and the anim==prev_anim
            // test at 24743 does not reset anim_frame, while
            // Tails_Carry_Sonic has been advancing that same anim_frame across
            // AniRaw_Tails_Carry's 17 entries (27417-27419).
            int flatByte = script.flatByteAt(frameIndex);
            if (flatByte >= 0 && flatByte != 0xFF) {
                publishMappingFrame(
                        applySuperAlternateFrame(flatByte + frameOffset));
                if (remaining >= 0) {
                    sprite.setAnimationTick(remaining);
                    return;
                }
                sprite.setAnimationTick(delay);
                sprite.setAnimationFrameIndex(frameIndex + 1);
                return;
            }
            frameIndex = 0;
            sprite.setAnimationFrameIndex(0);
        }
        if (frameIndex >= script.frames().size()) {
            if (!processEndAction(script)) {
                return;
            }
            frameIndex = sprite.getAnimationFrameIndex();
            if (frameIndex < 0 || frameIndex >= script.frames().size()) {
                frameIndex = 0;
                sprite.setAnimationFrameIndex(0);
            }
        }

        publishMappingFrame(applySuperAlternateFrame(
                script.frames().get(frameIndex) + frameOffset));
        if (remaining >= 0) {
            sprite.setAnimationTick(remaining);
            return;
        }

        sprite.setAnimationTick(delay);
        sprite.setAnimationFrameIndex(frameIndex + 1);
    }

    private void updateTumble(int flipAngle) {
        // ROM: Anim_Tumble — S2 uses base 0x5F (s2.asm:38216), S3K uses 0x31 (sonic3k.asm:24995)
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        int base = profile != null ? profile.getTumbleFrameBase() : 0x5F;

        int d0 = flipAngle & 0xFF;
        boolean facingLeft = Direction.LEFT.equals(sprite.getDirection());
        int flipType = sprite.getFlipType() & 0x7F;
        boolean negativeFlipType = (sprite.getFlipType() & 0x80) != 0;
        int typedBase = profile != null ? profile.getTumbleTypeFrameBase(flipType) : -1;
        if (typedBase >= 0 && flipType >= 1 && flipType <= 3) {
            boolean hFlip = facingLeft;
            boolean vFlip = false;
            int adjusted;
            if (flipType == 1) {
                adjusted = (d0 - 8) & 0xFF;
            } else if ((flipType == 2 && !facingLeft) || (flipType == 3 && facingLeft)) {
                adjusted = (d0 + 0x0B) & 0xFF;
                vFlip = facingLeft;
            } else {
                adjusted = (-d0 + 0x8F) & 0xFF;
                vFlip = !facingLeft;
            }
            sprite.setRenderFlips(hFlip, vFlip);
            publishMappingFrame((adjusted / 0x16) + typedBase);
            sprite.setAnimationTick(0);
            return;
        }
        if (flipType >= 4 && profile != null && profile.getTumbleTypeFrameBase(1) >= 0) {
            // S3K loc_1297C (sonic3k.asm:25124-25170): type 4 reflects the
            // left-facing angle and sets both flips, regardless of the type sign.
            // loc_129F6 (sonic3k.asm:25173-25188) uses +$B and horizontal flip
            // only for higher types. Type 4 facing right uses +$B with no flips.
            boolean reflect = flipType == 4 && facingLeft;
            int adjusted = (reflect ? 0x8F - d0 : d0 + 0x0B) & 0xFF;
            sprite.setRenderFlips(facingLeft, reflect);
            publishMappingFrame(adjusted / 0x16 + base);
            sprite.setAnimationTick(0);
            return;
        }
        var levelManager = sprite.currentLevelManagerIfAvailable();
        var zoneFeatures = levelManager != null ? levelManager.getZoneFeatureProvider() : null;
        boolean unreflectedNegative = negativeFlipType
                && zoneFeatures instanceof com.openggf.game.internal.ZoneTumbleAnimationPolicy policy
                && policy.negativeTumbleUsesUnreflectedAngle(facingLeft);
        if (!facingLeft) {
            sprite.setRenderFlips(false, negativeFlipType && !unreflectedNegative);
            int adjusted = unreflectedNegative ? d0 : negativeFlipType
                    ? ((-d0 + 0x8F) & 0xFF)
                    : ((d0 + 0x0B) & 0xFF);
            int frame = adjusted / 0x16;
            publishMappingFrame(frame + base);
            sprite.setAnimationTick(0);
            return;
        }

        boolean flipTurned = sprite.isFlipTurned();
        int adjusted;
        boolean hFlip = true;
        boolean vFlip;
        if (flipTurned || unreflectedNegative) {
            vFlip = false;
            adjusted = (d0 + 0x0B) & 0xFF;
        } else {
            vFlip = true;
            adjusted = (0x100 - d0) & 0xFF;
            adjusted = (adjusted + 0x8F) & 0xFF;
        }
        int frame = (adjusted / 0x16) + base;
        sprite.setRenderFlips(hFlip, vFlip);
        publishMappingFrame(frame);
        sprite.setAnimationTick(0);
    }

    private void updateRoll(SpriteAnimationScript baseScript, int remaining) {
        // S3K's walk/run handler publishes the current mapping before its timer
        // gate, but loc_12A2A gates Roll before selecting a script frame. The
        // profile flag therefore cannot be applied to every negative-delay
        // script merely because they share the same outer dispatcher.
        if (remaining >= 0) {
            sprite.setAnimationTick(remaining);
            return;
        }
        int speed = Math.abs(sprite.getGSpeed());
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        int runThreshold = resolveRunThreshold(profile);

        int rollId = profile != null ? profile.getRollAnimId() : -1;
        int roll2Id = profile != null ? profile.getRoll2AnimId() : -1;
        int activeId = (speed >= runThreshold && roll2Id >= 0) ? roll2Id : rollId;
        if (profile != null && profile.getPseudo3dRampRollAnimId() >= 0 && onPseudo3dRamp()) {
            // Sonic CD .CheckSpeed2: on a 3D ramp SonAni_RollFast at any speed, or
            // SonAni_Roll3D while (angle + $10) & $C0 is non-zero (Main.asm:2819-2830).
            activeId = ((sprite.getAngle() + 0x10) & 0xC0) == 0 ? roll2Id : profile.getPseudo3dRampRollAnimId();
        }
        // The mini form's test comes first natively (tst.b player_shrunk_state; bne, src/objects/player.asm:2663-2666).
        ScriptedVelocityAnimationProfile.MiniForm miniForm = activeMiniForm();
        if (miniForm != null) activeId = miniForm.rollAnimId();           // lea PlayerRollShrunkAnim,a1
        SpriteAnimationScript active = resolveScript(activeId, baseScript);
        if (active == null) {
            active = baseScript;
        }

        int delay = computeSpeedDelay(speed, 0x400, 8);
        updateScriptWithDelay(active, delay, 0);
    }

    private void updatePush(SpriteAnimationScript baseScript, int remaining) {
        // Native loc_12A72 uses the same timer-first ordering for Push.
        if (remaining >= 0) {
            sprite.setAnimationTick(remaining);
            return;
        }
        int speed = Math.abs(sprite.getGSpeed());
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();

        int pushId = profile != null ? profile.getPushAnimId() : -1;
        ScriptedVelocityAnimationProfile.MiniForm miniForm = activeMiniForm();
        if (miniForm != null) pushId = miniForm.pushAnimId();              // lea PlayerPushShrunkAnim,a1
        SpriteAnimationScript active = resolveScript(pushId, baseScript);
        if (active == null) {
            active = baseScript;
        }

        int delay = computeSpeedDelay(speed, 0x800,
                profile != null ? profile.getPushDelayShift() : 6);
        updateScriptWithDelay(active, delay, 0);
    }

    private void updateScriptWithDelay(
            SpriteAnimationScript script,
            int delay,
            int frameOffset
    ) {
        updateScriptWithDelay(script, delay, frameOffset, false);
    }

    private void updateScriptWithDelay(
            SpriteAnimationScript script,
            int delay,
            int frameOffset,
            boolean walkRunPath
    ) {
        if (script == null || script.frames().isEmpty()) {
            return;
        }

        // loc_1265A (sonic3k.asm:24802-24804): reading an animation index
        // replaces the whole arithmetic input; a timer-only return preserves it.
        clearSineCosineInputFraction();
        sprite.setAnimationTick(delay);

        int frameIndex = sprite.getAnimationFrameIndex();
        if (frameIndex < 0) {
            frameIndex = 0;
            sprite.setAnimationFrameIndex(0);
        }
        if (frameIndex >= script.frames().size()) {
            if (!processEndAction(script)) {
                return;
            }
            frameIndex = sprite.getAnimationFrameIndex();
            if (frameIndex < 0 || frameIndex >= script.frames().size()) {
                frameIndex = 0;
                sprite.setAnimationFrameIndex(0);
            }
        }
        int mappingFrame = script.frames().get(frameIndex) + frameOffset;
        publishMappingFrame(walkRunPath
                ? applySuperAlternateFrame(mappingFrame) : mappingFrame);
        sprite.setAnimationFrameIndex(frameIndex + 1);
    }

    /**
     * Applies whatever alternate-frame step the active velocity profile
     * declares for the Super state. Off unless a game installs one; S2 installs
     * SAnim_SuperWalk's (s2.asm:38534-38539). Only the walk/run publish path
     * calls this, because that is the only handler the ROM's block sits in --
     * the roll, push and plain script paths reach mapping_frame without it.
     */
    private int applySuperAlternateFrame(int mappingFrame) {
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        if (profile == null) {
            return mappingFrame;
        }
        return profile.applySuperAlternateFrame(
                mappingFrame, PlayableRuntimeContext.usesSuperAnimation(sprite), levelFrameCounterThisTick);
    }

    private boolean processEndAction(SpriteAnimationScript script) {
        switch (script.endAction()) {
            case HOLD -> {
                sprite.setAnimationFrameIndex(script.frames().size() - 1);
                return true;
            }
            case LOOP_BACK -> {
                sprite.setAnimationFrameIndex(resolveLoopBackIndex(script));
                return true;
            }
            case SWITCH -> {
                int nextAnimId = script.endParam();
                if (nextAnimId == sprite.getAnimationId()) {
                    sprite.setAnimationFrameIndex(0);
                    return true;
                }
                // $FD executes after the movement routine in the same player
                // slot, so it always publishes the target raw anim byte even
                // if braking refreshed Stop earlier in that slot. Native code
                // does not update prev_anim, anim_frame, or the skid condition
                // here: a continuing brake writes Stop again next frame and
                // resumes at this same $FD command instead of restarting it.
                //
                // Do NOT snapshot lastAnimationId (prev_anim) here either.
                // Animate_Sonic's $FD handler (loc_12698, sonic3k.asm:24835-
                // 24801) writes only the live anim byte -- it never touches
                // prev_anim or anim_frame. When nothing else changes anim
                // this frame, the next update() call's own anim!=lastAnimationId
                // check (this method's caller) reproduces that deferred
                // reset with identical timing. But when an external write
                // republishes the SAME pre-switch anim id later in this same
                // frame -- e.g. a second Gumball triangle bumper bounce
                // (Obj_GumballTriangleBumper sub_60F94, sonic3k.asm:127720-
                // 127709: `move.b #$10,anim(a1)`) landing on the exact frame
                // Spring's own script (AniSonic10, `$2F,$8E,$FD,0`) auto-
                // switches to Walk -- ROM's prev_anim is still the old id,
                // so the following frame sees no change and the script
                // silently resumes its already-past-the-end position for
                // another full delay cycle instead of restarting. Eagerly
                // syncing lastAnimationId here (as resetScriptState() would)
                // desyncs from that stale-prev_anim behavior and makes the
                // engine treat the reapplied old id as a fresh change,
                // firing an extra spurious reset (S3K gumball bonus trace
                // f1227: Spring->Walk switch delayed a frame after bumper
                // slot 0x87's second mid-air bounce re-latches Spring on
                // trace frame 1179).
                SpriteAnimationProfile profile = sprite.getAnimationProfile();
                boolean switchingFromSkid = profile instanceof ScriptedVelocityAnimationProfile velocityProfile
                            && velocityProfile.getSkidAnimId() == sprite.getAnimationId();
                boolean skidRefreshed = switchingFromSkid
                        && sprite.getMovementManager() instanceof PlayableSpriteMovement movement
                            && movement.isSkidAnimationRefreshedThisFrame();
                sprite.setAnimationId(nextAnimId);
                if (skidRefreshed) {
                    return false;
                    }
                if (switchingFromSkid) {
                    // Engine-only latch: once braking no longer selects Stop,
                    // the native raw-animation switch ends the skid state.
                    sprite.setSkidding(false);
                }
                return false;
            }
            case LOOP -> {
                sprite.setAnimationFrameIndex(0);
                return true;
            }
            default -> {
                sprite.setAnimationFrameIndex(0);
                return true;
            }
        }
    }

    private int computeSpeedDelay(int speedSubpixels, int base, int shift) {
        int value = base - speedSubpixels;
        if (value < 0) {
            value = 0;
        }
        return value >> shift;
    }

    private ScriptedVelocityAnimationProfile resolveVelocityProfile() {
        SpriteAnimationProfile profile = sprite.getAnimationProfile();
        if (profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
            return velocityProfile;
        }
        return null;
    }

    private Integer resolveDesiredAnimationId(SpriteAnimationProfile profile, int frameCounter) {

        if (profile == null) {
            return null;
        }
        int scriptCount = sprite.getAnimationSet().getScriptCount();
        if (pushUsesWalkSpecialHandler()
                && profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
            return velocityProfile.resolveAnimationId(sprite, frameCounter, scriptCount, false);
        }
        return profile.resolveAnimationId(sprite, frameCounter, scriptCount);
    }

    private boolean pushUsesWalkSpecialHandler() {
        ScriptedVelocityAnimationProfile profile = resolveVelocityProfile();
        return profile != null && profile.isPushUsesWalkSpecialHandler();
    }

    private int resolveRunThreshold(ScriptedVelocityAnimationProfile profile) {
        if (profile == null) {
            return DEFAULT_RUN_SPEED_THRESHOLD;
        }
        int threshold = profile.getRunSpeedThreshold();
        return threshold > 0 ? threshold : DEFAULT_RUN_SPEED_THRESHOLD;
    }

    private SpriteAnimationScript resolveScript(int scriptId, SpriteAnimationScript fallback) {
        if (scriptId < 0 || sprite.getAnimationSet() == null) {
            return fallback;
        }
        SpriteAnimationScript script = sprite.getAnimationSet().getScript(scriptId);
        return script != null ? script : fallback;
    }

    /**
     * Computes the slope-based frame offset for walk/run animations.
     *
     * <p>ROM reference (S2: s2.asm:38077-38111, S1: 01 Sonic.asm:1699-1734):
     * <ul>
     *   <li>S2: angle pre-adjusted by -1 for positive values, walk offset = d0*4, run = d0*2</li>
     *   <li>S1: no angle pre-adjust, walk offset = d0*3 (d0+d0/2 then *2), run = d0*2</li>
     * </ul>
     * <p>Rather than hardcoding the multiplier, we derive it from the animation script's
     * frame count: {@code offset = d0 * (framesPerSet / 2)} where framesPerSet is the
     * number of frames in the base angle set (the script's frame list size).
     */
    private boolean onPseudo3dRamp() {
        return sprite.getMovementManager() instanceof PlayableSpriteMovement movement
                && movement.isOnPseudo3dRamp();
    }

    /**
     * Sonic CD's 3D-ramp angle step: the angle (NOT'd facing right) is centred by +8,
     * not +$10, the same sign test picks the flips, and {@code lsr.b #4 / lsl.b #1 /
     * andi.b #$E} then {@code add.b d0,d0} give eight steps of four frames
     * (scddisasm src/Level/_Objects/Sonic/Main.asm:2730-2770, 2787).
     */
    private int resolvePseudo3dRampSlopeOffset() {
        int d0 = sprite.getAngle() & 0xFF;
        boolean facingLeft = Direction.LEFT.equals(sprite.getDirection());
        if (!facingLeft) {
            d0 = (~d0) & 0xFF;
        }
        d0 = (d0 + 8) & 0xFF;
        if ((d0 & 0x80) != 0) {
            sprite.setRenderFlips(!facingLeft, true);
        } else {
            sprite.setRenderFlips(facingLeft, false);
        }
        return (((d0 >> 4) << 1) & 0xE) * 2;
    }

    private int resolveSlopeOffset(SpriteAnimationScript activeScript, int configuredStride) {
        int d0 = sprite.getAngle() & 0xFF;

        // FLAG: FixBugs (docs/s1disasm/sonic.asm:20 -- 0 in the shipped S1 ROM).
        // ENGINE IMPLEMENTS (for S1): the shipped (FixBugs = 0) branch -- no
        // off-by-one-radian adjustment, so a descending slope picks the walk/run
        // sub-frame one radian late (docs/s1disasm/_incObj/01 Sonic.asm:2261-2267
        // SAnim_WalkRun). OTHER BRANCH (FixBugs = 1) subtracts 1 from positive
        // angles, matching S2/S3K. S2/S3K ship that subtraction unconditionally, so
        // it is selected by ScriptedVelocityAnimationProfile.isAnglePreAdjust()
        // rather than by a game-name branch.
        // S2 only: subtract 1 from positive non-zero angles (s2.asm:38078-38080)
        ScriptedVelocityAnimationProfile velocityProfile = resolveVelocityProfile();
        if (velocityProfile != null && velocityProfile.isAnglePreAdjust()) {
            if (d0 > 0 && d0 < 0x80) {
                d0 -= 1;
            }
        }

        boolean facingLeft = Direction.LEFT.equals(sprite.getDirection());
        if (!facingLeft) {
            d0 = (~d0) & 0xFF;
        }
        d0 = (d0 + 0x10) & 0xFF;
        if ((d0 & 0x80) != 0) {
            sprite.setRenderFlips(!facingLeft, true);
        } else {
            sprite.setRenderFlips(facingLeft, false);
        }
        d0 = (d0 >> 4) & 0x6;

        // A synthesized fallback or fixed-pose sheet has no adjacent slope
        // mappings. Negative explicitly disables offsets; zero retains native
        // script-length-derived stride behavior.
        if (configuredStride < 0) return 0;
        if (configuredStride > 0) {
            return d0 * configuredStride;
        }

        // Derive the offset multiplier from the animation script's frame count.
        // Walk: S2 has 8 frames/set → d0*(8/2)=d0*4, S1 has 6 frames/set → d0*(6/2)=d0*3
        // Run:  Both have 4 frames/set → d0*(4/2)=d0*2
        // Super Run (2 frames/set):
        //   S2: lsr.b #1,d0 = d0/2 (compact mapping layout, s2.asm:38159)
        //   S3K: add.b d0,d0 = d0*2 (standard run spacing, s3.asm:22378)
        int framesPerSet = (activeScript != null && !activeScript.frames().isEmpty())
                ? activeScript.frames().size()
                : 4;
        if (framesPerSet < 4) {
            if (velocityProfile != null && velocityProfile.isCompactSuperRunSlope()) {
                return d0 >> 1;
            }
            return d0 * 2;
        }
        return d0 * (framesPerSet / 2);
    }

    private int resolveLoopBackIndex(SpriteAnimationScript script) {
        int loopBack = script.endParam();
        if (loopBack <= 0) {
            return 0;
        }
        int target = script.frames().size() - loopBack;
        if (target < 0) {
            return 0;
        }
        return target;
    }

    private void resetScriptState() {
        sprite.setAnimationFrameIndex(0);
        sprite.setAnimationTick(0);
        lastAnimationId = sprite.getAnimationId();
    }

    private void clearPushForAnimationChange(ScriptedVelocityAnimationProfile profile,
                                             int frameCounter, int scriptCount) {
        // ROM Animate_Sonic/Animate_Tails clear Status_Push whenever the anim byte
        // differs from prev_anim, then store anim into prev_anim
        // (s2.asm:38033-38038,40879-40884; sonic3k.asm:29399-29404,29721-29726).
        // The byte that drives this is the real ROM anim byte the movement/state
        // code writes (roll/air/walk/wait/balance/...), NOT the engine's push
        // render substitution: ROM shows the push frames inside the walk script's
        // special handler while the anim byte stays at the movement value
        // (Animate_Sonic loc_12A72, sonic3k.asm:24872). Resolve the anim id with
        // the push render substitution disabled and compare against the previous
        // frame's. Track every grounded scripted frame so prev_anim stays current
        // even when no push is set (push-clear is then a no-op, as in ROM).
        // S1 leaves the clear behind FixBugs.
        Integer resolved = profile.resolveAnimationId(sprite, frameCounter, scriptCount, false);
        if (resolved == null) {
            // Object-controlled / move-locked: ROM movement routine does not run,
            // so prev_anim is not updated here. Leave the tracker untouched.
            return;
        }
        int animByteId = groundMoveAnimByte(profile, resolved.intValue());
        int prevAnimByteId = lastGroundMovementAnimId;
        lastGroundMovementAnimId = animByteId;

        if (!sprite.getPushing()) {
            return;
        }
        PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
        if (animationRules == null || !animationRules.animationChangeClearsPush()) {
            return;
        }
        if (prevAnimByteId < 0 || animByteId == prevAnimByteId) {
            return;
        }

        sprite.setPushing(false);
    }

    /**
     * Collapses the engine's distinct Run animation id onto the Walk id for the
     * purpose of the ROM {@code anim != prev_anim} push-clear comparison.
     *
     * <p>In both S2 and S3K the ground directional-movement routines write the
     * Walk animation id into the {@code anim} byte regardless of speed — S2
     * {@code Sonic_MoveRight}/{@code Sonic_MoveLeft} (s2.asm:36956,36891
     * {@code move.b #AniIDSonAni_Walk,anim(a0)}), S3K {@code sub_14CAC}/
     * {@code sub_14C20} and {@code SonicKnux_Move} (sonic3k.asm:28162,28096,
     * 22811,22877 {@code move.b #0,anim(a0)}). The Run frames are a render-time
     * selection inside that same {@code AniXXX00} script (S2 SonAni_Walk vs
     * SonAni_Run pointers are dispatched by speed in the animation routine; S3K
     * {@code Animate_Sonic}/{@code Animate_Tails} loc_15A14 selects Run frames
     * by {@code ground_vel} within the Walk script). The engine instead models
     * Run as its own animation id, so a Run->Walk transition that ROM never
     * records as an {@code anim}-byte change would otherwise trip
     * {@code Animate}'s {@code anim != prev_anim} push-clear. Treating Run as the
     * Walk byte here matches the ROM comparison: a CPU sidekick decelerating
     * from a run into a wall keeps Status_Push across the speed step
     * (sonic3k.asm:29400-29404,28162 — {@code anim} stays Walk so push is not
     * cleared).
     */
    private static int groundMoveAnimByte(ScriptedVelocityAnimationProfile profile, int animId) {
        return animId == profile.getRunAnimId() ? profile.getWalkAnimId() : animId;
    }

}
