package com.openggf.sprites.playable;

import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;

/** Engine-only cross-package access to playable controller internals. */
public final class PlayableSpriteInternalAccess {
    /** The invisible animation has the same number in all three Genesis games. */
    private static final int BLANK_ANIMATION = 0x1C;

    /** The frame whose tiles this player needs: a borrowed charge or host-object pose, otherwise its mapping frame. */
    public static int drawnMappingFrame(AbstractPlayableSprite player) {
        int charge = ChargePose.frame(player);
        return charge >= 0 ? charge
                : PlayableSpriteRuntimeServices.resolveDrawnMappingFrame(player, player.getMappingFrame());
    }

    /** A raw frame a host object writes, or the same pose on the sheet a donor supplies for this player. */
    public static int hostPoseFrame(AbstractPlayableSprite player, int hostFrame) {
        return PlayableSpriteRuntimeServices.hostPoseFrame(player, hostFrame);
    }

    /** Original team position, independent of the current Heroes leader. Scripted bodies have no slot. */
    public static int launchTeamSlot(AbstractPlayableSprite player) {
        return player.launchTeamSlot;
    }

    /** The CPU releases its pad on the leader's death without taking over the sprite's object control. */
    public static boolean waitsForDeadLeader(AbstractPlayableSprite player) {
        var cpu = player.getCpuController();
        return player.isCpuControlled() && cpu != null && cpu.waitsForDeadLeader();
    }

    /** A display-only object pass cannot carry a rider or release one at the edge of its solid. */
    public static boolean standsOnPausedSupport(AbstractPlayableSprite player) {
        var cpu = player.getCpuController();
        if (cpu == null || player.getAir() || !player.isOnObject()
                || player.isObjectControlled() || player.isObjectControlSuppressesMovement()) return false;
        var module = player.currentGameModule();
        var display = module == null ? null : module.getGameService(
                com.openggf.level.objects.ObjectManagerInternalAccess.DynamicDeathDisplay.class);
        var primary = cpu.getRootLeader();
        return display != null && primary != null && display.activeBeforePlayer(primary);
    }

    /** Run an uncounted CPU slot without converting epoch zero to an object ordinal. */
    public static void updateCpuAtLevelEpoch(SidekickCpuController controller, int levelEpoch) {
        controller.updateAtLevelEpoch(levelEpoch);
    }

    /** Arms or clears the transient controller-directed attack row (see CourseControl#directAttack). */
    public static void setDirectedAttack(AbstractPlayableSprite player, boolean armed) {
        player.directedAttack = armed;
    }

    public static boolean isDirectedAttack(AbstractPlayableSprite player) {
        return player.directedAttack;
    }

    /** Freezes the native hardware-to-logical copy while ordinary control reads the logical word. */
    public static void lockControllerCopy(AbstractPlayableSprite player) {
        player.writeControlLocked(true, true);
    }

    public static boolean retainsLockedControllerInput(AbstractPlayableSprite player) {
        return player.controller.retainsLockedControllerInput();
    }

    public static boolean isFlyingAfterIntroRelease(AbstractPlayableSprite player) {
        return player.getTailsCarryController().isFlyingAfterIntroRelease();
    }

    /** Bind ordinary resources before temporary native presentation or rewind reconciliation. */
    public static void bindNormalAnimationProfile(AbstractPlayableSprite player) {
        var controller = player.getSuperStateController();
        if (controller != null) controller.bindNormalAnimationProfile(player.getAnimationProfile());
    }

    /** Structural semantic owner. Null means the ordinary inferred status remains authoritative. */
    public interface SecondaryInvincibility {
        Boolean read();
        void write(boolean value);
        com.openggf.game.PowerUpObject grantShield();
        com.openggf.game.PowerUpObject grantInvincibilityStars();
        void restoreCapturedEffects();
    }

    public static Boolean nativeSecondaryInvincibility(com.openggf.game.PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite actor)) return null;
        var owner = actor.nativeSecondaryInvincibilityOwner();
        return owner != null ? owner.read() : null;
    }

    public static void bindNativeSecondaryInvincibility(AbstractPlayableSprite player, SecondaryInvincibility owner) {
        player.bindNativeSecondaryInvincibility(owner);
    }

    public static void writeNativeSecondaryInvincibility(AbstractPlayableSprite player, boolean value) {
        player.writeNativeSecondaryInvincibility(value);
    }

    /**
     * Continue the outgoing art on a private, unregistered animation body.
     * Callers supply live motion only. They cannot select the write target,
     * feed recorded rows, read the body or restore a gameplay snapshot.
     */
    public static final class DetachedAnimation {
        private final AbstractPlayableSprite copy;
        private int chargeFrame = -1;
        // The outgoing sheet's own flight poses. The next game can number them differently.
        private final java.util.Map<com.openggf.game.CanonicalAnimation, Integer> flight =
                new java.util.EnumMap<>(com.openggf.game.CanonicalAnimation.class);

        public DetachedAnimation(PlayableCharacterRegistry registry, AbstractPlayableSprite source) {
            copy = registry.find(source.characterKey()).orElseThrow()
                    .spriteFactory().create(source.getCode(), 0, 0);
            if (copy == source || copy.getAnimationManager().hasDynamicArtDecisionOwner()) {
                throw new IllegalStateException("The animation needs an unregistered body");
            }
            copy.setAnimationProfile(source.getAnimationProfile());
            copy.setAnimationFrameCount(source.getAnimationFrameCount());
            copy.setAnimationSet(source.getAnimationSet());
            if (source.getSecondaryAbility() == SecondaryAbility.FLY) {
                for (var pose : java.util.EnumSet.allOf(com.openggf.game.CanonicalAnimation.class)) {
                    if (pose.name().startsWith("TAILS_")) flight.put(pose, source.resolveAnimationId(pose));
                }
            }
        }

        /** Sample again at publication, after the last outgoing movement step. */
        public void seedFrom(AbstractPlayableSprite source) {
            copy.restoreGhostPresentation(source.captureGhostPresentation());
            chargeFrame = ChargePose.frame(source);
        }

        public void advanceFrom(AbstractPlayableSprite live, int frame) {
            copy.applyGhostPresentationInput(new GhostPresentationInput(
                    live.getCentreX(), live.getCentreY(), live.getXSubpixelRaw(), live.getYSubpixelRaw(),
                    live.getXSpeed(), live.getYSpeed(), live.getGSpeed(), live.getAngle(), live.getAir(),
                    live.getRolling(), live.getGroundMode(), live.getDirection(), live.isMovementInputActive()));
            // The departure stride's pre-friction speed is valid for that tick only.
            var animation = copy.getAnimationManager();
            animation.clearGroundMovementAnimSpeed();
            var movement = live.getAnimationManager();
            if (movement.hasGroundMovementAnimSpeed()) {
                animation.captureGroundMovementAnimSpeed(movement.getGroundMovementAnimSpeed());
            }
            copy.setCrouching(live.getCrouching());
            copy.setLookingUp(live.getLookingUp());
            copy.setSkidding(live.getSkidding());
            copy.setPushing(live.getPushing());
            copy.setSpindash(live.getSpindash());
            // Movement normally writes the charge animation before Animate. Select
            // it on the outgoing sheet, which may have only the rolling ball.
            if (copy.getSpindash() && !copy.getRolling()
                    && copy.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile
                    && profile.getSpindashAnimId() >= 0) {
                copy.setAnimationId(profile.getSpindashAnimId());
            }
            if (!flight.isEmpty()) {
                copy.setDoubleJumpFlag(live.getDoubleJumpFlag());
                copy.setDoubleJumpProperty(live.getDoubleJumpProperty());
                if (live.getTailsFlightController().isActive()) {
                    copy.setAnimationId(flight.get(live.getTailsFlightController().selectAnimation(false)));
                }
            }
            animation.update(frame);
            chargeFrame = ChargePose.frame(copy);
        }

        public int animationId() { return copy.getAnimationId(); }
        public int mappingFrame() { return chargeFrame >= 0 ? chargeFrame : copy.getMappingFrame(); }
        public int bodyOffsetY() { return chargeFrame >= 0 ? copy.getStandYRadius() - copy.getRollYRadius() : 0; }
        public boolean horizontalFlip() { return copy.getRenderHFlip(); }
        public boolean verticalFlip() { return copy.getRenderVFlip(); }
    }

    /** Fixed-size private ghost state: no gameplay/controller owners or rewind payloads. */
    public record GhostPresentationState(
            short xPixel, short yPixel, short xSubpixel, short ySubpixel,
            com.openggf.physics.Direction direction, com.openggf.game.GroundMode groundMode,
            short xSpeed, short ySpeed, short gSpeed, byte angle,
            boolean air, boolean rolling, boolean movementInputActive,
            boolean nativeSlotPresent, boolean pushing, boolean skidding,
            int mappingFrame, int animationId, int animationFrameIndex, int animationTick,
            boolean renderHFlip, boolean renderVFlip,
            com.openggf.sprites.managers.PlayableAnimationInternalAccess.PresentationState animation) { }

    /** Only the diagnostic renderer's unregistered copies may use these bridges. */
    public static GhostPresentationState captureGhostPresentation(AbstractPlayableSprite ghost) {
        return ghost.captureGhostPresentation();
    }

    public static void restoreGhostPresentation(AbstractPlayableSprite ghost, GhostPresentationState state) {
        ghost.restoreGhostPresentation(state);
    }

    /** Input scalars for private animation, never a player/gameplay restore. */
    public record GhostPresentationInput(short x, short y, int xSub, int ySub,
            short xSpeed, short ySpeed, short gSpeed, byte angle,
            boolean air, boolean rolling, com.openggf.game.GroundMode groundMode,
            com.openggf.physics.Direction direction, boolean movementInputActive) { }

    public static void applyGhostPresentationInput(AbstractPlayableSprite ghost, GhostPresentationInput input) {
        ghost.applyGhostPresentationInput(input);
    }

    /** Unknown is -1, outside the complete unsigned WORD domain (including zero). */
    public static int nativeMaximumSpeedWord(AbstractPlayableSprite player) {
        return player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.maximum() : -1;
    }

    public static int nativeAccelerationWord(AbstractPlayableSprite player) {
        return player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.acceleration() : -1;
    }

    public static int nativeDecelerationWord(AbstractPlayableSprite player) {
        return player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.deceleration() : -1;
    }

    public static void publishNativeSpeedWords(AbstractPlayableSprite player, int maximum, int acceleration, int deceleration) {
        if (player.nativeSpeedPolicy() != null) player.nativeSpeedWords.publish(maximum, acceleration, deceleration);
        else player.nativeSpeedWords.forget();
    }

    public static void invalidateNativeSpeedWords(AbstractPlayableSprite player) {
        player.nativeSpeedWords.forget();
    }

    /**
     * Heroes mode: detaches the CPU controller from a body about to take the controlled-leader
     * role. The body keeps its position and per-body state; only the controller leaves. Returns
     * the detached controller so the caller can park it until the body follows again.
     */
    public static SidekickCpuController detachLeaderController(AbstractPlayableSprite body) {
        SidekickCpuController detached = body.getCpuController();
        body.setCpuController(null);
        body.setCpuControlled(false);
        body.setForcedJumpPress(false);
        return detached;
    }

    /**
     * Heroes mode: gives a former leader a follower controller entering NORMAL follow toward
     * {@code leader}. {@code parked} is the body's own previously detached controller, or
     * {@code null} to build a fresh one.
     */
    public static void attachFollowerController(AbstractPlayableSprite body, SidekickCpuController parked,
            AbstractPlayableSprite leader, int chainLength) {
        SidekickCpuController controller = bindController(body, parked, leader);
        controller.adoptFollowerRole(leader, chainLength);
    }

    /**
     * Rewind: re-attaches a controller without resetting its state; the per-body restore that
     * follows writes the captured CPU state into it.
     */
    public static void reattachController(AbstractPlayableSprite body, SidekickCpuController parked,
            AbstractPlayableSprite leader) {
        bindController(body, parked, leader).setLeader(leader);
    }

    private static SidekickCpuController bindController(AbstractPlayableSprite body,
            SidekickCpuController parked, AbstractPlayableSprite leader) {
        if (parked != null && parked.ownerBody() != body) {
            throw new IllegalArgumentException("parked controller belongs to another body");
        }
        SidekickCpuController controller = parked != null ? parked : new SidekickCpuController(body, leader);
        body.setCpuController(controller);
        body.setCpuControlled(true);
        body.setForcedJumpPress(false);
        return controller;
    }

    /**
     * Heroes mode: exchanges the shields of a member and the new leader (either may have none)
     * without the pickup side effects; a moved bubble shield does not refill air.
     */
    public static void exchangeShields(AbstractPlayableSprite holder, AbstractPlayableSprite newLeader) {
        com.openggf.game.ShieldType heldShield = holder.hasShield() ? holder.getShieldType() : null;
        com.openggf.game.ShieldType newShield = newLeader.hasShield() ? newLeader.getShieldType() : null;
        if (heldShield == newShield) return;
        holder.removeShield();
        newLeader.removeShield();
        if (newShield != null) holder.grantShield(newShield, false);
        if (heldShield != null) newLeader.grantShield(heldShield, false);
    }

    /**
     * Heroes mode: fire and lightning go out on a body that receives them under water.
     * Obj_FireShield_Main (sonic3k.asm:34698-34699) and Obj_LightningShield_Main
     * (sonic3k.asm:34781-34782) test Status_Underwater on every tick; the shared player only
     * tests it when crossing the surface. Both return before that test while the player is
     * invincible or in the blank animation (sonic3k.asm:34690-34694, 34773-34777).
     */
    public static void putOutShieldUnderwater(AbstractPlayableSprite body) {
        if (body == null || !body.isInWater() || body.getAnimationId() == BLANK_ANIMATION
                || body.nativeInvincibilityOr(body.getInvincibleFrames() > 0 || body.isSuperSonic())) return;
        body.putOutShield();
    }

    /**
     * Heroes mode: the drowning countdown music belongs to the leader (S2
     * {@code Obj0A_Countdown} tests the P1 identity; S1 {@code Drown_Countdown} addresses only
     * {@code v_player}). Hands it from the old leader's countdown to the new leader's.
     */
    public static void handOverCountdownAudio(AbstractPlayableSprite oldLeader, AbstractPlayableSprite newLeader) {
        DrowningController from = oldLeader.getDrowningController();
        DrowningController to = newLeader.getDrowningController();
        if (to != null) to.takeCountdownAudio(from, newLeader.isInWater());
    }

    /** Actor-only primitive; the world owner validates routines and performs the rest of the table. */
    public static void swapNativeTeleportActors(AbstractPlayableSprite first, AbstractPlayableSprite second) {
        var a = first.captureNativeTeleportState();
        var b = second.captureNativeTeleportState();
        var am = first.controller.getMovement().captureRewindState();
        var bm = second.controller.getMovement().captureRewindState();
        first.controller.getMovement().restoreRewindState(withTeleportTilt(am, bm));
        second.controller.getMovement().restoreRewindState(withTeleportTilt(bm, am));
        first.applyNativeTeleportState(b);
        second.applyNativeTeleportState(a);
        // super_shoes (s2.asm:25924-25949) writes the effective bank.
        // Obj01_ChkShoes (s2.asm:36307-36329) restores Sonic's bank at expiry.
        // Obj02_ChkShoes (s2.asm:39043-39056) restores Tails' bank at expiry.
        // fixBugs=0: transfer effective WORDs, never recompute them from the receiving character.
        swapNativeSpeedWords(first, second);
        installTransferredShoes(first, b.shoes(), b.shoeTime());
        installTransferredShoes(second, a.shoes(), a.shoeTime());
    }

    private static com.openggf.sprites.managers.PlayableSpriteMovement.RewindState withTeleportTilt(
            com.openggf.sprites.managers.PlayableSpriteMovement.RewindState own,
            com.openggf.sprites.managers.PlayableSpriteMovement.RewindState incoming) {
        return new com.openggf.sprites.managers.PlayableSpriteMovement.RewindState(
                own.jumpPressed(),
                own.jumpPrevious(),
                own.jumpReleasedSinceJump(),
                own.testKeyPressed(),
                own.inputUp(),
                own.inputDown(),
                own.inputLeft(),
                own.inputRight(),
                own.inputJump(),
                own.inputJumpPress(),
                own.inputRawLeft(),
                own.inputRawRight(),
                own.facingFlipForcesPushClearAfterGroundWall(),
                own.wasCrouching(),
                own.preMoveBalanceEvaluated(),
                own.preMoveBalanceState(),
                own.preMoveBalanceDirection(),
                incoming.latchedNextTilt(),
                incoming.latchedTilt(),
                own.deathElapsedFrames(),
                own.chargeTimer(),
                own.lookMode(),
                own.upPrevious(),
                own.downPrevious(),
                own.pseudo3dRamp(),
                own.stageControlState());
    }

    public static void applyNativeTeleportEffects(AbstractPlayableSprite player,
            com.openggf.game.PowerUpObject shield, com.openggf.game.PowerUpObject stars) {
        player.applyNativeTeleportEffects(shield, stars);
    }

    private static void installTransferredShoes(AbstractPlayableSprite player, boolean active, int ticks) {
        String code = "SpeedShoes-" + player.getCode();
        if (!active || ticks == 0) player.currentTimerManager().removeTimerForCode(code);
        else {
            var timer = new com.openggf.timer.timers.SpeedShoesTimer(code, player);
            timer.setTicks(ticks);
            player.currentTimerManager().registerTimer(timer);
        }
    }

    /** Primitive used only within a complete native teleport transaction. */
    public static void swapNativeSpeedWords(AbstractPlayableSprite first, AbstractPlayableSprite second) {
        var firstWords = first.nativeSpeedPolicy() != null ? first.nativeSpeedWords.capture() : null;
        var secondWords = second.nativeSpeedPolicy() != null ? second.nativeSpeedWords.capture() : null;
        first.nativeSpeedWords.restore(first.nativeSpeedPolicy() != null ? secondWords : null);
        second.nativeSpeedWords.restore(second.nativeSpeedPolicy() != null ? firstWords : null);
    }

    /** Structural authority only; binding never publishes effective speed words. */
    public static void bindNativeSpeedOwner(AbstractPlayableSprite player,
                                            com.openggf.game.session.WorldSession world) {
        player.nativeSpeedWords.bindOwner(world);
    }

    public static void initializeNativeSpeedWords(AbstractPlayableSprite player,
                                                  com.openggf.game.session.WorldSession world) {
        bindNativeSpeedOwner(player, world);
        initializeNativeSpeedWords(player);
    }

    public static void initializeNativeSpeedWords(AbstractPlayableSprite player) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null) policy.initialize(player);
        else player.nativeSpeedWords.forget();
    }

    static void nativeSpeedWaterEdge(AbstractPlayableSprite player, boolean underwater) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null) policy.waterEdge(player, underwater);
        else player.nativeSpeedWords.forget();
    }

    static void giveNativeSpeedShoes(AbstractPlayableSprite player) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null) policy.giveSpeedShoes(player);
        else player.nativeSpeedWords.forget();
    }

    /** Native flag clear outside the expiry routine. Discard the inactive countdown without applying expiry effects. */
    public static void clearSpeedShoesFlag(AbstractPlayableSprite player) {
        player.speedShoes = false;
        PlayableSpeedShoesLifecycle.restoreTimer(player, false, 0);
    }

    static void expireNativeSpeedShoes(AbstractPlayableSprite player) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null) policy.expireSpeedShoes(player);
        else player.nativeSpeedWords.forget();
    }

    /** The native controller's profile is descriptive; it must not erase or replay a WORD write. */
    public static void installSuperPhysicsProfile(AbstractPlayableSprite player, SuperStateController controller,
                                                  com.openggf.game.PhysicsProfile profile) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null && policy.ownsProfileInstallation(controller)) player.applyNativePhysicsProfile(profile);
        else player.applyExternalPhysicsProfile(profile);
    }

    /** Select before traction, so the modifier is applied exactly once to the chosen native operand. */
    public static short neutralGroundFrictionBase(AbstractPlayableSprite player) {
        var policy = player.nativeSpeedPolicy();
        if (policy != null) {
            int acceleration = PlayablePhysicsValueResolver.nativeAcceleration(player);
            return policy.neutralGroundFriction(player,
                    acceleration >= 0 ? (short) acceleration : player.getFriction());
        }
        return player.isSuperSonic() ? (short) 0xC : player.getFriction();
    }

    /** Raw native 2/4 dispatch only; leave animation, hurt effects and frame ownership attached. */
    public static void applyCapturedControlRoutineByte(AbstractPlayableSprite player, int raw) {
        if (raw != 2 && raw != 4) throw new IllegalArgumentException("Native control routine " + raw);
        player.hurt = raw == 4;
        player.setObjectRoutineOverride(null);
    }
    /** Native non-recording routines still use the canonical end-of-tick cleanup. */
    public static void markFollowerHistoryHandledWithoutWrite(AbstractPlayableSprite player) {
        player.markFollowerHistoryHandledWithoutWrite();
    }
    private PlayableSpriteInternalAccess() {
    }

    /**
     * Forces the held and pressed bytes of the logical pad word separately
     * (Ctrl_*_held_logical / Ctrl_*_pressed_logical). Only the pressed jump bit
     * is consumed; it supplies the frame's logical jump press.
     */
    public static void setForcedInputMasks(AbstractPlayableSprite sprite, int heldMask, int pressedMask) {
        // The held word goes through the public setter (as restoreForcedInput);
        // the write that follows replaces only the pressed byte.
        sprite.setForcedInputMask(heldMask);
        PlayableForcedInput.write(sprite, heldMask, pressedMask);
    }

    public static int forcedPressedMask(AbstractPlayableSprite sprite) {
        return sprite.forcedPressedMask;
    }

    /**
     * Saves the forced held/pressed bytes, then clears the forced word and its
     * one-shot latches (as {@link AbstractPlayableSprite#clearForcedInputMask}).
     */
    public static int takeForcedInput(AbstractPlayableSprite sprite) {
        int packed = sprite.getForcedInputMask() | (sprite.forcedPressedMask << 8);
        sprite.clearForcedInputMask();
        return packed;
    }

    /** Restores the held word through the public setter, then its separate pressed byte. */
    public static void restoreForcedInput(AbstractPlayableSprite sprite, int packed) {
        int held = packed & 0xFF;
        sprite.setForcedInputMask(held);
        PlayableForcedInput.write(sprite, held, (packed >>> 8) & 0xFF);
    }

    /**
     * Writes a native scripted logical word without rewriting the follower history
     * already recorded by the player slot. Unlike legacy forced-right steering,
     * a logical word can retain both horizontal buttons (Sonic_ChgJumpDir,
     * sonic3k.asm:23129-23158).
     */
    public static void writeScriptedLogicalInput(AbstractPlayableSprite sprite, int heldMask, boolean jumpPress) {
        sprite.setForcedInputMask(heldMask);
        PlayableForcedInput.write(sprite, heldMask, jumpPress ? AbstractPlayableSprite.INPUT_JUMP : 0);
        sprite.forceInputRight = false;
        sprite.logicalInputStateForScript(heldMask, jumpPress);
    }

    /** Publishes a logical word that the next ordinary player pass reads under the copy lock. */
    public static void writeRetainedLogicalInput(AbstractPlayableSprite sprite, int heldMask, boolean jumpPress) {
        lockControllerCopy(sprite);
        sprite.setForcedInputMask(0);
        sprite.logicalInputStateForScript(heldMask, jumpPress);
    }

    /** Writes a level object's signed P2 lock and its separate logical held and press bytes. */
    public static void lockController2WithScriptedLogicalInput(
            AbstractPlayableSprite sidekick, int heldMask, int pressedMask) {
        writeScriptedLogicalInput(sidekick, heldMask, (pressedMask & AbstractPlayableSprite.INPUT_JUMP) != 0);
        SidekickCpuController cpu = sidekick.getCpuController();
        if (cpu != null) {
            cpu.lockController2WithScriptedLogicalInput(heldMask, pressedMask);
        }
    }

    /**
     * Refreshes the physical sample when a primary routine skips ordinary input
     * publication. Do not merge forced/logical input or advance its edge latch:
     * late objects read Ctrl_*, while history still records Ctrl_*_logical.
     */
    public static void refreshRawControllerSample(AbstractPlayableSprite sprite, int heldMask, int pressedMask) {
        sprite.jumpInputPressed = (heldMask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        sprite.jumpInputJustPressed = (pressedMask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        sprite.setDirectionalInputPressed(
                (heldMask & AbstractPlayableSprite.INPUT_UP) != 0,
                (heldMask & AbstractPlayableSprite.INPUT_DOWN) != 0,
                (heldMask & AbstractPlayableSprite.INPUT_LEFT) != 0,
                (heldMask & AbstractPlayableSprite.INPUT_RIGHT) != 0);
    }

    /** Native primary-routine selection precedes input publication and CPU control. */
    public static boolean hasPrimaryDrowningRoutine(AbstractPlayableSprite sprite) {
        var rules = sprite.getGameRules();
        return sprite.isDrowningPreDeath() && !sprite.getDead() && !sprite.isDebugMode()
                && rules != null && rules.drowningBubble() != null
                && rules.drowningBubble().drownInstallsDedicatedPlayerRoutine();
    }

    public static boolean fixedCountdownOwnsDrowning(AbstractPlayableSprite sprite) {
        return PlayerStageHooks.fixedObjectOwnsDrowningCadence(sprite);
    }

    /**
     * Engine-only: the standing and rolling radii (and the box heights derived from them) that
     * the player's later radius writes use, for a stage that changes the player's size (Sonic
     * CD's shrunk player). The current radii are not changed.
     */
    public static void setBodyRadii(AbstractPlayableSprite sprite, int standX, int standY, int rollX, int rollY) {
        sprite.standXRadius = (short) standX;
        sprite.standYRadius = (short) standY;
        sprite.rollXRadius = (short) rollX;
        sprite.rollYRadius = (short) rollY;
        sprite.runHeight = (short) (standY * 2);
        sprite.rollHeight = (short) (rollY * 2);
    }

    /** The fixed countdown is the sole lifetime owner for the native player slots. */
    public static void finishFixedDrowning(AbstractPlayableSprite sprite) {
        sprite.drownPreDeathTimer = 0;
        sprite.setDead(true);
    }

    /** S1/S2 fixed drowning slots move with the old velocity, then add $10. */
    public static void moveFixedDrowning(AbstractPlayableSprite sprite) {
        sprite.move(sprite.getXSpeed(), sprite.getYSpeed());
        sprite.setYSpeed((short) (sprite.getYSpeed() + 0x10));
    }

    public static void spawnFixedDrowningBubble(AbstractPlayableSprite sprite, int angle, boolean skipFirstUpdate) {
        if (sprite.getDrowningController() != null)
            sprite.getDrowningController().spawnFixedDrowningBubble(angle, skipFirstUpdate);
    }

    public static void bindMutatorPolicies(AbstractPlayableSprite sprite, PlayableMutatorPolicySource source) {
        sprite.mutatorPolicySource = source;
    }

    public static void movementTick(AbstractPlayableSprite sprite) {
        sprite.dispatchMovementTick();
    }

    public static com.openggf.game.mutators.HomingAttackRuntime homingAttack(AbstractPlayableSprite sprite) {
        PlayableMutatorPolicySource source = sprite.mutatorPolicySource;
        var level = sprite.currentLevelManagerIfAvailable();
        return level == null ? (source == null ? null : source.homingAttack())
                : com.openggf.game.session.WorldSessionPolicyAccess.getService(level.getWorldSession(),
                        com.openggf.game.mutators.HomingAttackRuntime.class);
    }

    /** The world's beta-flight runtime, or null outside a level world. */
    public static com.openggf.game.mutators.BetaFlightRuntime betaFlight(AbstractPlayableSprite sprite) {
        var level = sprite.currentLevelManagerIfAvailable();
        return level == null ? null : com.openggf.game.session.WorldSessionPolicyAccess.getService(
                level.getWorldSession(), com.openggf.game.mutators.BetaFlightRuntime.class);
    }

    public static PlayableMutatorPolicy mutatorPolicy(AbstractPlayableSprite sprite) {
        PlayableMutatorPolicySource source = sprite.mutatorPolicySource;
        return source == null ? PlayableMutatorPolicy.STOCK
                : java.util.Objects.requireNonNull(source.policyFor(sprite), "effective playable policy");
    }

    public static boolean activateScriptedSuperForm(SuperStateController controller) {
        return controller.activateFromScript();
    }

    /** Runs the native display expiry before Sonic_Super can install a fresh timer. */
    public static void tickNativeDisplayInvincibility(AbstractPlayableSprite sprite) {
        sprite.tickInvincibilityDisplayTimer();
    }

    public static void tickStatus(AbstractPlayableSprite sprite,
            com.openggf.game.internal.OrdinarySuperControl ordinarySuperControl) {
        if (ordinarySuperControl == null) {
            sprite.tickStatus();
        } else {
            sprite.tickStatus(ordinarySuperControl);
        }
    }

    /**
     * Publishes the fluid bank selected by a native speed-constant writer.
     * Status_Underwater, gravity, jump force and water-transition history are
     * independent: a routine can overwrite the speed words while submerged.
     * The existing playable snapshot captures this latch.
     */
    public static void publishNativeSpeedConstantsWaterState(
            AbstractPlayableSprite sprite, boolean underwater) {
        sprite.waterPhysicsActive = underwater;
    }

    /** Internal palette-context construction for native scene controllers. */
    public static SuperStateController.PaletteTarget nativePaletteTarget(com.openggf.level.Palette palette,int line) {
        return new SuperStateController.PaletteTarget(palette,line);
    }

    /** Retires the persistent auxiliary slot when a native owner clears object RAM. */
    public static void retirePersistentInstaShield(AbstractPlayableSprite sprite) {
        var shield = sprite.getInstaShieldObject();
        if (shield != null && !shield.isDestroyed()) shield.destroy();
        sprite.setInstaShieldObject(null);
        sprite.markInstaShieldForReregistration();
    }

    /** Direct clr.b status for script owners; do not synthesize landing or resize collision radii. */
    public static void clearScriptedNativeStatus(AbstractPlayableSprite sprite) {
        sprite.setDirection(com.openggf.physics.Direction.RIGHT);
        sprite.clearAirForNativeControlRestore();
        sprite.setRollingFlagPreserveRadii(false);
        sprite.setOnObject(false);
        sprite.setRollingJump(false);
        sprite.pushing = false;
        sprite.clearUnderwaterStatusPreserveWaterPhysics();
        sprite.setPreventTailsRespawn(false);
    }

    /** Native bset/bclr Status_Roll, without animation, box, radii or skid side effects. */
    public static void writeNativeRollingStatus(AbstractPlayableSprite sprite, boolean rolling) {
        sprite.rolling = rolling;
    }

    /** Native slide get-up floor reset, preserving the turn byte before landing callbacks. */
    public static void landForNativeFloorReset(AbstractPlayableSprite sprite) {
        sprite.landForNativeFloorReset();
    }

    /** {@code object_control} bit 1 alone; a player ability's raw frames are not an object owner. */
    public static boolean objectOwnsMappingFrame(AbstractPlayableSprite sprite) {
        return sprite.objectMappingFrameControl;
    }

    public static Short projectedObjectControlledSolidContactXSpeed(
            AbstractPlayableSprite sprite, ObjectInstance candidate) {
        return sprite.getObjectControlledSolidContactProjectedXSpeed(candidate);
    }
}
