package com.openggf.sprites.playable;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameStateManager;
import com.openggf.audio.GameSound;
import com.openggf.sprites.NativePositionOps;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.FrameCollisionPlan;
import com.openggf.game.rules.GameRules;

import java.util.Objects;

/** ROM-accurate shared owner for manual and scripted Tails carry state. */
@com.openggf.game.ModApi
public final class TailsCarryController {
    private static final int CARRIED_FRAME_DELAY = 0x0B;
    private static final int[] CARRIED_MAPPING_FRAMES = {
            0x91, 0x91, 0x90, 0x90, 0x90, 0x90, 0x90, 0x90,
            0x92, 0x92, 0x92, 0x92, 0x92, 0x92, 0x91, 0x91
    };

    @com.openggf.game.ModApi
    public enum CarryContext { NONE, MANUAL, CNZ, MGZ_BOSS, ENCOUNTER }

    @com.openggf.game.ModApi
    public record Snapshot(short latchX, short latchY, boolean carrying,
                           boolean parentagePending, int cooldown, CarryContext context) { }

    private final AbstractPlayableSprite carrier;
    private short latchX;
    private short latchY;
    private boolean carrying;
    private boolean parentagePending;
    private int cooldown;
    private CarryContext context = CarryContext.NONE;

    public TailsCarryController(AbstractPlayableSprite carrier) {
        this.carrier = Objects.requireNonNull(carrier, "carrier");
    }

    public boolean isCarryingMainCharacter() { return carrying; }
    /** The native carry owner resolves its target through the carrier's bound world roster. */
    public boolean isCarrying(AbstractPlayableSprite target) { return carrying && target != null && resolveMain() == target; }
    public CarryContext getContext() { return carrying ? context : CarryContext.NONE; }

    public boolean tryGrabMainCharacter() {
        AbstractPlayableSprite main = resolveMain();
        GameRules rules = carrier.getGameRules();
        SidekickCpuController cpu = carrier.getCpuController();
        boolean playerTwoOwnsCarrier = carrier.isCpuControlled()
                && cpu != null && cpu.isUnderManualControl();
        if (carrier.getSecondaryAbility() != SecondaryAbility.FLY
                || rules == null || rules.playerCapability() == null
                || !rules.playerCapability().tailsFlightEnabled()
                || carrier.getTailsFlightController() == null
                || !carrier.getTailsFlightController().isActive()
                || !playerTwoOwnsCarrier
                || main == null || main == carrier || carrying || cooldown != 0 || !isInContactWindow(main)
                || main.isObjectControlled() || main.isHurt() || main.getDead()
                || main.isDebugMode() || main.getSpindash()) {
            return false;
        }
        attach(main, CarryContext.MANUAL, true);
        return true;
    }

    boolean isInContactWindow(AbstractPlayableSprite main) {
        int xWindow = (main.getCentreX() - carrier.getCentreX() + 0x10) & 0xFFFF;
        int yWindow = main.getCentreY() - carrier.getCentreY() - 0x20;
        if (isReverseGravity()) yWindow += 0x50;
        return xWindow < 0x20 && (yWindow & 0xFFFF) < 0x10;
    }

    private boolean isReverseGravity() {
        GameStateManager gameState = carrier.currentGameStateOrNull();
        return gameState != null && gameState.isReverseGravityActive();
    }

    void attach(AbstractPlayableSprite main, CarryContext newContext, boolean playSfx) {
        main.setXSpeed((short) 0);
        main.setYSpeed((short) 0);
        main.setGSpeed((short) 0);
        main.setAngle((byte) 0);
        NativePositionOps.writeXPosPreserveSubpixel(main, carrier.getCentreX());
        int yOffset = isReverseGravity() ? -0x1C : 0x1C;
        NativePositionOps.writeYPosPreserveSubpixel(main, carrier.getCentreY() + yOffset);
        publishCarriedOrientation(main);
        var sprites = carrier.currentSpriteManagerOrNull();
        // A human's own sheet stays bound throughout a local pickup.
        if ((newContext != CarryContext.MANUAL || party() == null)
                && main.characterKey().isBuiltin() && sprites != null && main.currentLevelManagerIfAvailable() != null
                && main.getSpriteRenderer() != null && hostOwnsCarriedFrames(main))
            com.openggf.sprites.managers.SpriteManagerInternalAccess.borrowNativePlayerArt(sprites, main);
        int carriedAnimationId = main.resolveAnimationId(CanonicalAnimation.TAILS_CARRIED);
        // Tails_Carry_Sonic writes the carried id to both anim and prev_anim,
        // then clears anim_frame_timer and anim_frame in the carrier's slot.
        // That happens after Sonic's Animate call, so publish the native fields
        // immediately rather than waiting for the next player update.
        main.setAnimationId(carriedAnimationId);
        main.getAnimationManager().publishPreviousAnimationId(carriedAnimationId);
        main.setAnimationTick(0);
        main.setAnimationFrameIndex(0);
        main.setForcedAnimationId(carriedAnimationId);
        // Native object_control=$03 skips Sonic's ordinary Animate_Sonic call;
        // both shared animation-byte ticks instead come from the CPU and
        // post-flight Tails_Carry_Sonic passes.
        main.setObjectMappingFrameControl(true);
        // sub_1459E writes object_control=$03: bits 0-6 suppress normal
        // movement but do not take the bit-7 TouchResponse bypass.
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(main);
        main.setAir(true);
        main.setRollingJump(false);
        main.setSpindash(false);
        main.setSpindashCounter((short) 0);
        main.setJumping(false);
        main.setXSpeed(carrier.getXSpeed());
        main.setYSpeed(carrier.getYSpeed());
        latchX = main.getXSpeed();
        latchY = main.getYSpeed();
        carrying = true;
        parentagePending = true;
        cooldown = 0;
        context = newContext;
        if (playSfx && carrier.currentAudioManager() != null) {
            carrier.currentAudioManager().playSfx(GameSound.GRAB);
        }
    }

    public void updateAfterTailsCollision(int mainHeldInput) {
        // All human seats must finish movement before resolving contact or a jump.
        if ((!carrying || context == CarryContext.MANUAL) && party() != null) return;
        AbstractPlayableSprite main = resolveMain();
        if (!carrying) {
            if (context == CarryContext.CNZ && (!carrier.getAir() || carrier.getDoubleJumpFlag() == 0)) {
                context = CarryContext.NONE;
            }
            if (cooldown > 0) cooldown--;
            if (cooldown == 0) tryGrabMainCharacter();
            return;
        }
        continueCarry(main, mainHeldInput);
    }

    void continueCarry(AbstractPlayableSprite main, int mainHeldInput) {
        if (main == null) {
            if (parentagePending) {
                return;
            }
            release(0x3C);
            return;
        }
        if (carrier.isHurt()) {
            releaseAfterCarrierHurt();
            return;
        }
        if (carrier.getDead() || carrier.isObjectControlled()
                || main.isHurt() || main.getDead()
                || !main.isObjectControlled()) {
            release(0x3C);
            return;
        }
        if (!main.getAir()) {
            carrier.getTailsFlightController().clear();
            main.setYSpeed((short) -0x0100);
            release(0);
            return;
        }
        if (main.getXSpeed() != latchX || main.getYSpeed() != latchY) {
            release(0x3C);
            return;
        }
        if ((mainHeldInput & AbstractPlayableSprite.INPUT_JUMP) != 0) {
            performJumpRelease(main, mainHeldInput);
            return;
        }
        followAndCollide(main);
    }

    /**
     * AniRaw_Tails_Carry indexes the mappings of the game that owns the carry. A host without Tails'
     * flight receives the routine with its donor, and the carried player already wears that donor's
     * mappings: the host's own art has no such frames to lend.
     */
    private static boolean hostOwnsCarriedFrames(AbstractPlayableSprite main) {
        var module = main.currentGameModule();
        var host = module == null ? null : module.getDonorCapabilities();
        return host == null || host.hasTailsFlight();
    }

    /**
     * sub_1459E (sonic3k.asm:27422-27453) attaches after the rider animated.
     * Until loc_144BA writes the first carry frame, the saved mapping still
     * indexes the donor sheet. Draw the first grip without ticking the script.
     */
    static int mappingOnPickup(AbstractPlayableSprite rider, int mapping) {
        if (!rider.isObjectMappingFrameControl() || rider.getAnimationFrameIndex() != 0
                || rider.getAnimationTick() != 0) return mapping;
        for (var partner : rider.currentSpriteManagerOrNull().getSidekicks()) {
            var carry = partner.getTailsCarryController();
            if (carry != null && carry.parentagePending && carry.isCarrying(rider)) {
                return CARRIED_MAPPING_FRAMES[0];
            }
        }
        return mapping;
    }

    private void publishCarriedOrientation(AbstractPlayableSprite main) {
        // S3K loc_14492 / sub_1459E rebuild render_flags from Tails' facing,
        // then XOR bit 1 for reverse gravity. The carried player's ordinary
        // animator is skipped by object_control=$03, so the carry owner must
        // publish the complete orientation, rather than relying on a draw XOR.
        main.setDirection(carrier.getDirection());
        main.setRenderFlips(carrier.getDirection() == com.openggf.physics.Direction.LEFT,
                isReverseGravity());
    }

    private void followAndCollide(AbstractPlayableSprite main) {
        NativePositionOps.writeXPosPreserveSubpixel(main, carrier.getCentreX());
        int yOffset = isReverseGravity() ? -0x1C : 0x1C;
        NativePositionOps.writeYPosPreserveSubpixel(main, carrier.getCentreY() + yOffset);
        publishCarriedOrientation(main);
        updateCarriedMapping(main);
        main.setXSpeed(carrier.getXSpeed());
        main.setYSpeed(carrier.getYSpeed());
        CollisionSystem collision = main.currentCollisionSystemOrNull();
        if (collision != null) {
            collision.resolveAirCollision(FrameCollisionPlan.terrainOnly(), main, sprite -> {
                if (sprite.getRolling()) {
                    int radiusDelta = sprite.getYRadius() - sprite.getStandYRadius();
                    sprite.setRollingFlagPreserveRadii(false);
                    NativePositionOps.writeYPosPreserveSubpixel(sprite, sprite.getCentreY() + radiusDelta);
                }
                sprite.applyStandingRadii(false);
                sprite.setYSpeed((short) 0);
                sprite.setGSpeed(sprite.getXSpeed());
                sprite.setAir(false);
                sprite.setPushing(false);
                sprite.setRollingJump(false);
                sprite.setJumping(false);
            });
        }
        latchX = main.getXSpeed();
        latchY = main.getYSpeed();
        parentagePending = false;
    }

    /**
     * Advances {@code AniRaw_Tails_Carry}, which runs from
     * {@code Tails_Carry_Sonic} after the main player's normal Animate pass.
     * Both routines share the native animation timer and frame bytes.
     */
    private void updateCarriedMapping(AbstractPlayableSprite main) {
        int remaining = main.getAnimationTick() - 1;
        if (remaining >= 0) {
            main.setAnimationTick(remaining);
            return;
        }

        // Native loc_144BA / AniRaw_Tails_Carry (sonic3k.asm:27342-27375)
        // owns Sonic's literal mapping bytes. Creator sheets own their bound
        // TAILS_CARRIED family instead; those indices belong to their renderer.
        // Other passengers use the hang family of their own sheet.
        if (!main.characterKey().isBuiltin() || (context == CarryContext.MANUAL && party() != null
                && (PlayableArchetype.isTails(main) || PlayableArchetype.isKnuckles(main)))) {
            var script = main.getAnimationSet().getScript(main.resolveAnimationId(CanonicalAnimation.TAILS_CARRIED));
            if (script == null || script.frames().isEmpty()) return;
            int index = main.getAnimationFrameIndex();
            if (index < 0 || index >= script.frames().size()) index = 0;
            main.setAnimationTick(script.delay());
            main.setMappingFrame(script.frames().get(index));
            main.setAnimationFrameIndex((index + 1) % script.frames().size());
            return;
        }
        main.setAnimationTick(CARRIED_FRAME_DELAY);
        int frameIndex = main.getAnimationFrameIndex();
        if (frameIndex < 0 || frameIndex >= CARRIED_MAPPING_FRAMES.length) {
            // Native reads the terminal $FF after incrementing anim_frame,
            // then resets anim_frame to zero and displays the first entry.
            main.setAnimationFrameIndex(0);
            main.setMappingFrame(CARRIED_MAPPING_FRAMES[0]);
            return;
        }
        main.setMappingFrame(CARRIED_MAPPING_FRAMES[frameIndex]);
        main.setAnimationFrameIndex(frameIndex + 1);
    }

    private void performJumpRelease(AbstractPlayableSprite main, int input) {
        boolean left = (input & AbstractPlayableSprite.INPUT_LEFT) != 0;
        boolean right = (input & AbstractPlayableSprite.INPUT_RIGHT) != 0;
        if (left) main.setXSpeed((short) -0x0200);
        if (right) main.setXSpeed((short) 0x0200);
        main.setYSpeed((short) -0x0380);
        main.setAir(true);
        CollisionSystem collision = main.currentCollisionSystemOrNull();
        if (collision != null) {
            collision.clearRidingObjectForJump(main);
        }
        main.setJumping(true);
        main.applyRollingRadii(false);
        main.setRollingFlagPreserveRadii(true);
        main.setRollingJump(false);
        main.setAnimationId(2);
        release(left || right || (input & (AbstractPlayableSprite.INPUT_UP | AbstractPlayableSprite.INPUT_DOWN)) != 0
                ? 0x3C : 0x12);
    }
    /** Bounded encounter admission uses the native attach/follow/release owner and its captured context. */
    public boolean tryEncounterCarry() {
        var main = resolveMain();
        if (main == null || carrying || main.getDead() || main.isHurt() || main.isObjectControlled()
                || main.getSpindash() || main.isDebugMode() || !isInContactWindow(main)
                || carrier.getDead() || carrier.isHurt() || carrier.getTailsFlightController() == null) return false;
        carrier.getTailsFlightController().activate();
        attach(main, CarryContext.ENCOUNTER, true);
        return true;
    }

    public void forceScriptedCarry(CarryContext context) {
        Objects.requireNonNull(context, "context");
        if (context != CarryContext.CNZ && context != CarryContext.MGZ_BOSS) {
            throw new IllegalArgumentException("Scripted carry requires CNZ or MGZ_BOSS context");
        }
        AbstractPlayableSprite main = resolveMain();
        // The story's temporary CPU actor still carries the protagonist.
        // A human Tails slot must never become the scripted carrier.
        if (party() != null || main == null) return;
        attach(main, context, false);
    }
    public void clearAndReleaseMain() {
        release(0x3C);
    }

    /**
     * Releases the main player when damage enters the carrier's hurt routine.
     * <p>
     * S3K clears Player_1 {@code object_control} and then clears the full
     * {@code Flying_carrying_Sonic_flag} word, including its cooldown byte
     * (sonic3k.asm:29227-29232). This must happen with the hurt transition,
     * before the main player's next touch-response pass.
     */
    public void releaseAfterCarrierHurt() {
        if (carrying) {
            AbstractPlayableSprite main = resolveMain();
            if (main != null && main != carrier) main.setAir(true);
            release(0);
        }
    }

    void releaseWithCooldown(int releaseCooldown) {
        release(releaseCooldown);
    }

    void retainIntroFlightAfterRelease() {
        // Retain the scripted flight owner in the captured carry state until
        // Tails lands. The regrab cooldown runs on its own clock.
        context = CarryContext.CNZ;
    }

    boolean isFlyingAfterIntroRelease() {
        return !carrying && context == CarryContext.CNZ;
    }

    private void release(int releaseCooldown) {
        var team = party();
        if (team != null && !carrying) return;
        if (team != null && context == CarryContext.MANUAL) {
            team.release(carrier, releaseCooldown);
            clearState();
            return;
        }
        AbstractPlayableSprite main = resolveMain();
        if (main != null && main != carrier) {
            ObjectControlState.none().applyTo(main);
            main.setControlLocked(false);
            main.setForcedAnimationId(-1);
            main.setObjectMappingFrameControl(false);
            var sprites = carrier.currentSpriteManagerOrNull();
            if (sprites != null) com.openggf.sprites.managers.SpriteManagerInternalAccess.releaseNativePlayerArt(sprites, main);
            // The engine updates Player 1's animation before the later CPU
            // Tails slot releases a grounded carry. That earlier pass can
            // temporarily re-apply the forced carried id over the Walk byte
            // written by Player_TouchFloor. Native object-slot order leaves
            // the landing write intact, so restore it as the carry owner exits.
            if (!main.getAir() && carrying && context == CarryContext.CNZ) {
                int walkAnimationId = main.resolveAnimationId(CanonicalAnimation.WALK);
                if (walkAnimationId >= 0) {
                    main.setAnimationId(walkAnimationId);
                }
            }
        }
        carrying = false;
        parentagePending = false;
        cooldown = releaseCooldown;
        context = CarryContext.NONE;
    }

    private CoopCarry party() {
        return CoopCarry.forActor(carrier);
    }

    private AbstractPlayableSprite resolveMain() {
        if (context == CarryContext.MANUAL) {
            var team = party();
            if (team != null) return team.passenger(carrier);
        }
        var sprites = carrier.currentSpriteManagerOrNull();
        AbstractPlayableSprite main = sprites != null ? sprites.getMainPlayable() : null;
        return main == carrier ? null : main;
    }

    public Snapshot capture() {
        return new Snapshot(latchX, latchY, carrying, parentagePending, cooldown, context);
    }

    public void restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        latchX = snapshot.latchX();
        latchY = snapshot.latchY();
        carrying = snapshot.carrying();
        parentagePending = snapshot.parentagePending();
        cooldown = snapshot.cooldown();
        context = snapshot.context();
    }

    void setParentagePending(boolean value) { parentagePending = value; }
    void setCarrying(boolean value) { carrying = value; }
    void setCooldown(int value) { cooldown = value; }
    int cooldown() { return cooldown; }
    int decrementCooldown() { if (cooldown > 0) cooldown--; return cooldown; }
    boolean parentagePending() { return parentagePending; }
    boolean velocityLatchMatches(AbstractPlayableSprite main) {
        return main != null && main.getXSpeed() == latchX && main.getYSpeed() == latchY;
    }
    void latchVelocity(AbstractPlayableSprite main) {
        latchX = main.getXSpeed();
        latchY = main.getYSpeed();
    }
    void clearState() {
        latchX = 0;
        latchY = 0;
        carrying = false;
        parentagePending = false;
        cooldown = 0;
        context = CarryContext.NONE;
    }
}
