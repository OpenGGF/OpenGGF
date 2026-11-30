package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.mutators.PlayerFluidContextAccess;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.EnemyDefeatBounce;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * S3K Obj $97 - MegaChopper (HCZ).
 *
 * <p>ROM reference: {@code Obj_MegaChopper} in {@code sonic3k.asm}
 * (loc_87F88..sub_881FE).
 */
public final class MegaChopperBadnikInstance extends AbstractS3kBadnikInstance
        implements TouchResponseListener, SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final int COLLISION_SIZE_INDEX = 0x17;   // ObjDat_MegaChopper flags $D7
    // Engine-special category equivalent of the ROM's $D7 Touch_Special route.
    private static final int SPECIAL_COLLISION_FLAGS = 0x40 | COLLISION_SIZE_INDEX;
    private static final int PRIORITY_BUCKET = 5;           // ObjDat_MegaChopper priority $280
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = continuousStandardEnemyProfile();

    private static final int CHASE_SPEED = 0x200;
    private static final int CHASE_ACCEL = 0x08;
    private static final int LEAP_SPEED_X = 0x200;
    private static final int LEAP_SPEED_Y = -0x400;
    private static final int RELEASE_SPEED_Y = -0x200;
    private static final int LIGHT_GRAVITY = 0x20;          // MoveSprite_LightGravity
    private static final int NORMAL_GRAVITY = 0x38;         // MoveSprite / MoveChkDel

    private static final int TOUCH_Y_RANGE = 0x10;
    private static final int WATER_SURFACE_MARGIN = 8;
    private static final int BOB_INTERVAL_MASK = 0x07;
    private static final int PLAYER_MAIN = 1;
    private static final int PLAYER_SIDEKICK = 2;

    private static final int ANIM_DELAY = 2;
    private static final int FRAME_SWIM_A = 0;
    private static final int FRAME_SWIM_B = 1;
    private static final int FRAME_CARRY_ALT = 2;

    // Obj_WaitOffscreen installs a $20-by-$20 Map_Offscreen placeholder
    // (sonic3k.asm:180362-180393 move.b #$20,width_pixels / height_pixels).
    private static final int WAIT_OFFSCREEN_HALF_SIZE = 0x20;

    private static final int DRAIN_TIMER_START = 60;
    private static final int DRAIN_TIMER_RESET = 59;
    private static final int SHAKE_WINDOW_START = 60;
    private static final int SHAKE_CHANGES_START = 5;

    private enum State {
        SWIM,
        LEAP,
        CARRY,
        RELEASED
    }

    private State state = State.SWIM;
    private boolean waitingForOnscreen = true;
    private boolean placeholderRenderedOnscreen;
    // routine 0. Obj_WaitOffscreen resumes at $34(a0) with routine still 0, so the
    // first dispatch after the gate releases runs MegaChopper_Init, not the swim.
    private boolean initPending = true;
    private int animationTimer;

    private int pendingCollisionProperty;
    private AbstractPlayableSprite pendingMainPlayer;
    private AbstractPlayableSprite pendingSidekickPlayer;
    private AbstractPlayableSprite capturedPlayer;
    private boolean capturedUsingControllerTwo;
    private int childDx;
    private int childDy;
    private int carryFacingBit;
    private int ringDrainTimer;
    private int shakeWindowTimer;
    private int remainingShakeChanges;
    private int lastDirectionBits;
    /** ROM {@code $38(a0)} bit 2: this capture owns {@code Ctrl_1_locked}. */
    private boolean mainControlsLocked;
    private final PlayerControlOwners controlLockOwners = new PlayerControlOwners();
    private final PlayerControlOwners forcedInputOwners = new PlayerControlOwners();

    private static TouchResponseProfile continuousStandardEnemyProfile() {
        TouchResponseProfile standard = TouchResponseProfile.standardEnemy();
        return new TouchResponseProfile(
                standard.categoryDecodeMode(),
                true,
                standard.requiresRenderFlagForTouch(),
                standard.multiRegionSource(),
                standard.shieldDeflectCapability(),
                standard.shieldReactionFlags(),
                standard.attackBouncePolicy(),
                standard.actorContextPolicy(),
                standard.stopAfterFirstOverlapPolicy());
    }

    public MegaChopperBadnikInstance(ObjectSpawn spawn) {
        super(spawn, "MegaChopper",
                Sonic3kObjectArtKeys.HCZ_MEGA_CHOPPER, COLLISION_SIZE_INDEX, PRIORITY_BUCKET);
        this.mappingFrame = FRAME_SWIM_A;
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }

        // Obj_MegaChopper's FIRST instruction is jsr (Obj_WaitOffscreen).l
        // (sonic3k.asm:184326), so no routine runs — not even MegaChopper_Init —
        // until Render_Sprites has set render_flags bit 7 on the $20x$20
        // Map_Offscreen placeholder. Render_Sprites publishes the on-screen bit
        // after the object pass, so the restore (loc_85B02 move.l $34(a0),(a0);
        // rts) consumes one further dispatch before the routine resumes.
        if (waitingForOnscreen) {
            if (isDeleteSpriteIfNotInRange()) {
                // loc_85AF0: the placeholder still owns the ordinary coarse-X
                // deletion path while it waits (sonic3k.asm:180379-180387). Without
                // it a MegaChopper the camera has passed leaks its SST slot for the
                // rest of the act, which shifts every later allocation.
                setDestroyedByOffscreen();
                return;
            }
            if (!placeholderRenderedOnscreen) {
                return;
            }
            waitingForOnscreen = false;
            placeholderRenderedOnscreen = false;
            return;
        }

        if (initPending) {
            // MegaChopper_Init (sonic3k.asm:184346-184356) calls
            // SetUp_ObjAttributes, whose tail is addq.b #2,routine(a0) then rts
            // (sonic3k.asm:176992-177010), sets the animation script pointer and
            // clears child_dx/child_dy. It does NOT fall through to
            // MegaChopper_Swim: it returns, so this dispatch moves the badnik
            // zero pixels and never reaches MegaChopper_CheckCapture, which is
            // reachable only from MegaChopper_Swim (sonic3k.asm:184360). The swim
            // begins on the following dispatch.
            initPending = false;
            childDx = 0;
            childDy = 0;
            return;
        }

        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;

        switch (state) {
            case SWIM -> updateSwim(vIntRunCount, player);
            case LEAP -> updateLeap(player);
            case CARRY -> updateCarry(vIntRunCount);
            case RELEASED -> updateReleased();
        }
    }

    /**
     * {@code loc_85AD2}'s deletion arm: {@code x_pos & $FF80} minus
     * {@code Camera_X_pos_coarse_back}, compared {@code bhi #$280}
     * ({@code sonic3k.asm:180372-180387}). The compare is unsigned, so a
     * placeholder behind the camera wraps high and deletes too.
     */
    private boolean isDeleteSpriteIfNotInRange() {
        ObjectServices svc = tryServices();
        if (svc == null || svc.camera() == null) {
            return false;
        }
        int objectCoarse = currentX & 0xFF80;
        int cameraCoarseBack = (svc.camera().getX() - 0x80) & 0xFF80;
        return ((objectCoarse - cameraCoarseBack) & 0xFFFF) > 0x280;
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (waitingForOnscreen) {
            placeholderRenderedOnscreen = isWithinRenderSpriteBounds(
                    WAIT_OFFSCREEN_HALF_SIZE, WAIT_OFFSCREEN_HALF_SIZE);
        }
    }

    @Override
    public int getCollisionFlags() {
        if (isDestroyed()) {
            return 0;
        }
        if (waitingForOnscreen || initPending) {
            // collision_flags is only written by SetUp_ObjAttributes in
            // MegaChopper_Init (sonic3k.asm:184346-184348), which Obj_WaitOffscreen
            // suppresses; the freshly allocated SST slot holds zero until then.
            // It stays zero through the Init dispatch too, because the frame's
            // touch scan runs at the player slot before this object's routine.
            return 0;
        }
        return SPECIAL_COLLISION_FLAGS;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public void onTouchResponse(PlayableEntity playerEntity, TouchResponseResult result, int frameCounter) {
        if (!(playerEntity instanceof AbstractPlayableSprite player) || isDestroyed()) {
            return;
        }
        if (isMainPlayer(player)) {
            pendingMainPlayer = player;
            pendingCollisionProperty = (pendingCollisionProperty + PLAYER_MAIN) & 0xFF;
        } else {
            pendingSidekickPlayer = player;
            pendingCollisionProperty = (pendingCollisionProperty + PLAYER_SIDEKICK) & 0xFF;
        }
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (var player : forcedInputOwners.players()) {
            player.setForcedInputMask(0);
        }
        for (var player : controlLockOwners.players()) {
            player.setControlLocked(false);
        }
        forcedInputOwners.clear();
        controlLockOwners.clear();
    }

    @Override
    public void onUnload() {
        // A carried chopper stays in range; an engine-side unload must not leave
        // the captured player locked after this object no longer exists.
        releaseMainControls();
        capturedPlayer = null;
    }

    private void updateSwim(int vIntRunCount, AbstractPlayableSprite player) {
        processPendingCollisionProperty();
        if (isDestroyed() || state != State.SWIM) {
            return;
        }

        AbstractPlayableSprite target = findNearestTarget(player);
        tickSwimAnimation();
        applyVerticalBob(vIntRunCount, target);

        if (shouldLeapAtPlayer(target)) {
            enterLeap(target);
            return;
        }

        chaseHorizontally(target);
        moveWithVelocity();
    }

    private void updateLeap(AbstractPlayableSprite player) {
        processPendingCollisionProperty();
        if (isDestroyed() || state != State.LEAP) {
            return;
        }

        tickSwimAnimation();

        int waterLevel = resolveWaterLevel();
        if (yVelocity < 0 || currentY < waterLevel) {
            moveWithGravity(LIGHT_GRAVITY);
            return;
        }

        yVelocity -= LIGHT_GRAVITY;
        if (yVelocity <= 0) {
            // ROM loc_88056: only clears y_vel, x_vel is preserved so the
            // MegaChopper continues chasing at speed after re-entering the water.
            state = State.SWIM;
            yVelocity = 0;
            return;
        }

        moveWithVelocity();
    }

    private void updateCarry(int vIntRunCount) {
        mappingFrame = ((vIntRunCount >> 2) & 1) == 0 ? FRAME_SWIM_A : FRAME_CARRY_ALT;
        if (capturedPlayer == null) {
            startReleasedFlight();
            return;
        }

        if (mainControlsLocked) {
            // This object's previous pass wrote the masked Ctrl_1_logical word
            // through the forced-input mask; drop it so the checks below read
            // this frame's Ctrl_1 rather than last frame's logical bits.
            forcedInputOwners.relinquish(capturedPlayer).setForcedInputMask(0);
        }
        if (capturedPlayer.isDebugMode()
                || capturedPlayer.getDead()
                || capturedPlayer.isHurt()
                || capturedPlayer.getAnimationId() == Sonic3kAnimationIds.ROLL.id()
                || capturedPlayer.getAnimationId() == Sonic3kAnimationIds.SPINDASH.id()
                || processShakeEscape()) {
            startReleasedFlight();
            return;
        }
        if (mainControlsLocked) {
            publishCarriedLogicalInput(capturedPlayer);
        }

        syncCarryFacing(capturedPlayer);
        currentX = capturedPlayer.getCentreX() + childDx;

        int followDy = childDy;
        if (childDy < 0 && capturedPlayer.getAnimationId() == Sonic3kAnimationIds.DUCK.id()) {
            followDy += 0x10;
        }
        currentY = capturedPlayer.getCentreY() + followDy;

        ringDrainTimer--;
        if (ringDrainTimer >= 0) {
            return;
        }

        ringDrainTimer = DRAIN_TIMER_RESET;
        int ringCount = capturedPlayer.getRingCount();
        if (ringCount <= 0) {
            capturedPlayer.applyCrushDeath();
            startReleasedFlight();
            return;
        }

        capturedPlayer.addRings(-1);
        ObjectServices svc = tryServices();
        if (svc != null) {
            svc.playSfx(Sonic3kSfx.RING_RIGHT.id);
        }
    }

    private void updateReleased() {
        moveWithGravity(NORMAL_GRAVITY);
    }

    private void processPendingCollisionProperty() {
        if (pendingCollisionProperty == 0) {
            return;
        }

        int selector = pendingCollisionProperty & 0x03;
        pendingCollisionProperty = 0;

        AbstractPlayableSprite player = resolveCollisionPlayer(selector);
        if (player == null || player.getDead()) {
            return;
        }

        int deltaY = currentY - player.getCentreY();
        if (deltaY < -TOUCH_Y_RANGE || deltaY >= TOUCH_Y_RANGE) {
            return;
        }

        if (isPlayerAttackingRom(player)) {
            // MegaChopper_CheckCapture's Check_PlayerAttack arm sets bset #7,status(a0),
            // so Obj_MegaChopper falls through to MegaChopper_Defeated (sonic3k.asm:
            // 184242-184244), which calls EnemyDefeated itself. The touch controller
            // cannot supply this bounce: ObjDat_MegaChopper's flags are $D7, the ROM's
            // Touch_Special route, so the engine's ENEMY-category bounce never runs.
            // y_pos(a0) is read after EnemyDefeat_Score, but that routine does not move
            // the badnik, so the pre-destroy centre Y is the ROM's value.
            int enemyY = currentY;
            defeat(player);
            EnemyDefeatBounce.apply(player, enemyY, services().worldSession());
            return;
        }

        enterCarry(player, selector);
    }

    private void enterLeap(AbstractPlayableSprite player) {
        state = State.LEAP;
        xVelocity = LEAP_SPEED_X;
        if (player != null && player.getCentreX() < currentX) {
            xVelocity = -xVelocity;
        }
        facingLeft = xVelocity < 0;
        yVelocity = LEAP_SPEED_Y;
    }

    private void enterCarry(AbstractPlayableSprite player, int selector) {
        state = State.CARRY;
        capturedPlayer = player;
        capturedUsingControllerTwo = selector == PLAYER_SIDEKICK;
        if (selector == PLAYER_MAIN) {
            // MegaChopper_CheckCapture: only collision_property == 1 clears
            // Ctrl_1_logical, sets Ctrl_1_locked and bit 2 of $38(a0). A P2
            // capture (2) or a same-pass P1+P2 touch (3, which still selects
            // Player_1) leaves the controls alone (sonic3k.asm:184436-184440).
            player.clearLogicalInputState();
            controlLockOwners.acquire(player).setControlLocked(true);
            mainControlsLocked = true;
        }
        childDx = clampSignedByte(currentX - player.getCentreX());
        childDy = clampSignedByte(currentY - player.getCentreY());
        carryFacingBit = isPlayerFacingRight(player) ? 1 : 0;
        xVelocity = 0;
        yVelocity = 0;
        ringDrainTimer = DRAIN_TIMER_START;
        shakeWindowTimer = 0;
        remainingShakeChanges = 0;
        lastDirectionBits = 0;
        // ROM: bclr #0 then bset if child_dx < 0 — face TOWARD the player.
        facingLeft = childDx >= 0;
    }

    /**
     * MegaChopper_CarryFollowPlayer writes {@code Ctrl_1 & $8C8C} to
     * {@code Ctrl_1_logical} after its release checks (sonic3k.asm:184361-184365).
     * Sonic_Control keeps that word while {@code Ctrl_1_locked} is set, so the next
     * player pass moves on this frame's left/right only; up, down and A/B/C drop out.
     */
    private void publishCarriedLogicalInput(AbstractPlayableSprite player) {
        int leftRight = 0;
        if (player.isLeftPressed()) {
            leftRight |= AbstractPlayableSprite.INPUT_LEFT;
        }
        if (player.isRightPressed()) {
            leftRight |= AbstractPlayableSprite.INPUT_RIGHT;
        }
        // Acquire only a nonempty forced channel; a zero word relinquishes it.
        // Publication changes the live logical word without rewriting the player
        // history already recorded earlier in this pass.
        var inputOwner = leftRight != 0 ? forcedInputOwners.acquire(player)
                : forcedInputOwners.relinquish(player);
        com.openggf.sprites.playable.PlayableSpriteInternalAccess.writeScriptedLogicalInput(
                inputOwner, leftRight, false);
    }

    private void releaseMainControls() {
        if (!mainControlsLocked) {
            return;
        }
        // MegaChopper_ReleasePlayer: bclr #2,$38(a0) / clr.b (Ctrl_1_locked).w
        // (sonic3k.asm:184398-184401).
        mainControlsLocked = false;
        if (capturedPlayer != null) {
            forcedInputOwners.relinquish(capturedPlayer).setForcedInputMask(0);
            controlLockOwners.relinquish(capturedPlayer).setControlLocked(false);
        }
    }

    private void startReleasedFlight() {
        releaseMainControls();
        state = State.RELEASED;
        mappingFrame = FRAME_CARRY_ALT;
        xVelocity = facingLeft ? -LEAP_SPEED_X : LEAP_SPEED_X;
        yVelocity = RELEASE_SPEED_Y;
        capturedPlayer = null;
    }

    private boolean processShakeEscape() {
        shakeWindowTimer--;
        if (shakeWindowTimer < 0) {
            remainingShakeChanges = SHAKE_CHANGES_START;
            shakeWindowTimer = SHAKE_WINDOW_START;
        }

        // Check_LRControllerShake (sonic3k.asm:179972-179993) masks the low
        // press byte of Ctrl_1/Ctrl_2, selected by MegaChopper_PlayerCtrlTable
        // (sonic3k.asm:184557-184560), independently of the player's logical input.
        ObjectServices svc = tryServices();
        var sprites = svc == null ? null : svc.spriteManager();
        int directionBits = sprites == null ? 0
                : SpriteManagerInternalAccess.objectControllerPressed(sprites, capturedUsingControllerTwo) & 0x0C;
        if (directionBits == 0) {
            return false;
        }

        int previousBits = lastDirectionBits;
        lastDirectionBits = directionBits;
        if (((previousBits & 0x0C) ^ directionBits) == 0) {
            return false;
        }

        remainingShakeChanges--;
        return remainingShakeChanges < 0;
    }

    private void tickSwimAnimation() {
        animationTimer++;
        if (animationTimer <= ANIM_DELAY) {
            return;
        }
        animationTimer = 0;
        mappingFrame = (mappingFrame == FRAME_SWIM_A) ? FRAME_SWIM_B : FRAME_SWIM_A;
    }

    private void applyVerticalBob(int vIntRunCount, AbstractPlayableSprite player) {
        if ((vIntRunCount & BOB_INTERVAL_MASK) != 0 || player == null) {
            return;
        }
        // ROM Find_SonicTails: d1=0 when object at or below player → bob UP (-1),
        // d1=2 when object above player → bob DOWN (+1).  Never returns 0.
        currentY += player.getCentreY() > currentY ? 1 : -1;
    }

    private void chaseHorizontally(AbstractPlayableSprite player) {
        if (player == null) {
            xVelocity = 0;
            return;
        }
        int accel = player.getCentreX() < currentX ? -CHASE_ACCEL : CHASE_ACCEL;
        int nextVelocity = xVelocity + accel;
        if (nextVelocity >= -CHASE_SPEED && nextVelocity <= CHASE_SPEED) {
            xVelocity = nextVelocity;
        }
        facingLeft = xVelocity < 0;
    }

    private boolean shouldLeapAtPlayer(AbstractPlayableSprite player) {
        if (player == null) {
            return false;
        }
        int waterLevel = resolveWaterLevel();
        if (waterLevel == Integer.MAX_VALUE) {
            return false;
        }
        return currentY <= waterLevel + WATER_SURFACE_MARGIN && !player.isInWater();
    }

    private int resolveWaterLevel() {
        ObjectServices svc = tryServices();
        if (svc == null) {
            return Integer.MAX_VALUE;
        }
        WaterSystem waterSystem = svc.waterSystem();
        if (waterSystem == null) {
            return Integer.MAX_VALUE;
        }
        return waterSystem.getWaterLevelY(svc.featureZoneId(), svc.featureActId());
    }

    private AbstractPlayableSprite findNearestTarget(AbstractPlayableSprite mainPlayer) {
        AbstractPlayableSprite nearest = mainPlayer;
        int nearestDistance = mainPlayer != null ? Math.abs(currentX - mainPlayer.getCentreX()) : Integer.MAX_VALUE;

        ObjectServices svc = tryServices();
        if (svc == null) {
            return nearest;
        }

        ObjectPlayerQuery query = svc.playerQuery();
        for (PlayableEntity candidateEntity :
                query.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (!(candidateEntity instanceof AbstractPlayableSprite sidekick)
                    || sidekick == mainPlayer
                    || sidekick.getDead()) {
                continue;
            }
            int distance = Math.abs(currentX - sidekick.getCentreX());
            if (distance < nearestDistance) {
                nearest = sidekick;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private AbstractPlayableSprite resolveCollisionPlayer(int selector) {
        AbstractPlayableSprite main = pendingMainPlayer;
        ObjectServices svc = tryServices();
        if (main == null && svc != null && svc.camera() != null) {
            main = svc.camera().getFocusedSprite();
        }

        AbstractPlayableSprite sidekick = pendingSidekickPlayer;
        if (sidekick == null && svc != null) {
            PlayableEntity nativeP2 = svc.playerQuery().nativeP2OrNull();
            if (nativeP2 instanceof AbstractPlayableSprite candidate) {
                sidekick = candidate;
            }
        }

        pendingMainPlayer = null;
        pendingSidekickPlayer = null;

        return switch (selector) {
            case PLAYER_MAIN, 3 -> main;
            case PLAYER_SIDEKICK -> sidekick != null ? sidekick : main;
            default -> null;
        };
    }

    private boolean isMainPlayer(AbstractPlayableSprite player) {
        ObjectServices svc = tryServices();
        return svc == null
                || svc.camera() == null
                || svc.camera().getFocusedSprite() == player;
    }

    private boolean isPlayerFacingRight(AbstractPlayableSprite player) {
        return (player.getStatusHistory(0) & 0x01) != 0;
    }

    private void syncCarryFacing(AbstractPlayableSprite player) {
        int playerFacingBit = isPlayerFacingRight(player) ? 1 : 0;
        if ((playerFacingBit ^ carryFacingBit) == 0) {
            return;
        }
        facingLeft = !facingLeft;
        carryFacingBit ^= 0x01;
        childDx = -childDx;
    }

    private boolean isPlayerAttackingRom(AbstractPlayableSprite player) {
        if (player.getInvincibleFrames() > 0
                || player.getAnimationId() == Sonic3kAnimationIds.SPINDASH.id()
                || player.getAnimationId() == Sonic3kAnimationIds.ROLL.id()) {
            return true;
        }

        String code = player.getCode();
        if ("tails".equals(code)) {
            return player.getDoubleJumpFlag() != 0 && !PlayerFluidContextAccess.movementUnderwater(player);
        }
        if ("knuckles".equals(code)) {
            int flag = player.getDoubleJumpFlag();
            return flag == 1 || flag == 3;
        }
        return false;
    }

    private int clampSignedByte(int value) {
        return Math.max(-128, Math.min(127, value));
    }

    private void moveWithGravity(int gravity) {
        int oldYVelocity = yVelocity;
        yVelocity += gravity;

        int xPos24 = (currentX << 8) | (xSubpixel & 0xFF);
        int yPos24 = (currentY << 8) | (ySubpixel & 0xFF);
        xPos24 += xVelocity;
        yPos24 += oldYVelocity;
        currentX = xPos24 >> 8;
        currentY = yPos24 >> 8;
        xSubpixel = xPos24 & 0xFF;
        ySubpixel = yPos24 & 0xFF;
    }

    /**
     * Test-only: release the Obj_WaitOffscreen gate, as Render_Sprites setting
     * render_flags bit 7 does in production. Mirrors
     * {@code ClamerObjectInstance.testRunProductionInitializationAfterOffscreenWait}.
     */
    void testReleaseOffscreenWait() {
        waitingForOnscreen = false;
        placeholderRenderedOnscreen = false;
        // Also consume the routine-0 Init dispatch, so the badnik is in its
        // running state exactly as these tests assume. Setup only.
        initPending = false;
    }
}
