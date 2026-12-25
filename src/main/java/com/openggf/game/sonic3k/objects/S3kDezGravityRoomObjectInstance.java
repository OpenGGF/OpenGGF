package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.managers.PlayableMovementInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.List;

/**
 * SKL {@code $5F}, {@code Obj_DEZGravityRoom} (sonic3k.asm:95860-95998).
 *
 * <p>One act 1 placement: the turbine corridor, a {@code $500} px long room the player is
 * blown rightwards through while steering up and down. {@code sub_4964A} runs once per player
 * over a single state byte — {@code $30(a0)} for Player 1 and {@code $31(a0)} for Player 2.
 *
 * <p><b>The corridor only catches a player to its right.</b> {@code sub.w x_pos(a0),d0 /
 * cmpi.w #$500,d0 / bhs} (:95893-95895) is an <em>unsigned</em> compare on the raw difference,
 * so a player left of the object wraps to a huge value and is skipped; the window is
 * {@code [x, x+$500)} in X and {@code ±$140} in Y. The same compare is the release test
 * (:95917-95921), which is why leaving the far end and backing out of the near end both simply
 * hand control back.
 *
 * <p><b>The blow is an uncapped accumulation and the steering is clamped.</b>
 * {@code addi.w #$38,x_vel(a1)} (:95918) has no ceiling of its own — the corridor's length is
 * the limit. Up and down each move {@code y_vel} by {@code $18} toward {@code ∓$600}
 * (:95920-95954), and the clamp is written so that a player already past {@code ±$600} keeps
 * the speed they arrived with rather than being pulled back to the limit. Then
 * {@code asr.w #5} of {@code y_vel} is subtracted from it as drag, with the borrow deciding
 * whether the result crosses zero and is flattened (:95956-95978).
 *
 * <p>The object moves and collides the player itself ({@code MoveSprite2},
 * {@code Player_JumpAngle}, {@code SonicKnux_DoLevelCollision}, :95779-95782) because
 * {@code object_control = 1} has stopped the player's own movement, and then sets
 * {@code Status_InAir} again (:95783) so a landing inside the corridor never sticks.
 *
 * <p>It reads {@code Reverse_gravity_flag} nowhere, and act 1 has no gravity flip in it.
 */
public final class S3kDezGravityRoomObjectInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {

    // Native invisible field/path logic controls separately owned players; it has no facing body or visual children.

    /** {@code cmpi.w #$500,d0 / bhs} (:95895, :95921): the corridor's length. */
    private static final int CORRIDOR_LENGTH = 0x500;
    /** {@code addi.w #$140,d0 / cmpi.w #$280,d0 / bhs} (:95898-95900). */
    private static final int HALF_HEIGHT = 0x140;
    /** {@code addi.w #$38,x_vel(a1)} (:95918). */
    private static final int BLOW_ACCELERATION = 0x38;
    /** {@code move.w #$18,d5} (:95920): the steering step. */
    private static final int STEER_STEP = 0x18;
    /** {@code move.w #$600,d6} (:95919): the steering limit. */
    private static final int STEER_LIMIT = 0x600;
    /** {@code asr.w #5,d1} (:95965): the drag divisor. */
    private static final int DRAG_SHIFT = 5;
    /** {@code move.b (Level_frame_counter+1).w,d0 / andi.b #$F,d0} (:95784-95786). */
    private static final int SFX_PERIOD_MASK = 0x0F;

    private final RoomState playerOneState = new RoomState();
    private final RoomState playerTwoState = new RoomState();

    public S3kDezGravityRoomObjectInstance(ObjectSpawn spawn) {
        super(spawn, "DEZGravityRoom");
    }

    @Override
    public void releasePlayersForVisualDirection() {
        var query = services().playerQuery();
        if (query.mainPlayerOrNull() instanceof AbstractPlayableSprite player) releaseControl(player, playerOneState);
        if (query.nativeP2OrNull() instanceof AbstractPlayableSprite player) releaseControl(player, playerTwoState);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        ObjectServices objectServices = tryServices();
        AbstractPlayableSprite playerOne = asSprite(objectServices == null
                ? playerEntity : objectServices.playerQuery().mainPlayerOrNull());
        if (playerOne == null) {
            playerOne = asSprite(playerEntity);
        }
        AbstractPlayableSprite playerTwo = objectServices == null ? null
                : asSprite(objectServices.playerQuery().nativeP2OrNull());
        if (playerTwo == playerOne) {
            playerTwo = null;
        }
        if (playerOne != null) {
            runFor(playerOne, playerOneState);
        }
        if (playerTwo != null) {
            runFor(playerTwo, playerTwoState);
        }
        // The manager runs this object's extended range tail after both player slots.
        // Its normal unload path clears the placement's live respawn bit.
    }

    @Override
    public boolean checksOutOfRangeAfterRoutine() {
        return true;
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        // Obj_DEZGravityRoom (:95869-95874): unlike RememberState's normal range,
        // the anchor is shifted $400 right and the native unsigned limit is $680.
        // The viewport term follows the engine's existing widescreen window policy.
        // Keeping the owner alive is essential while object_control suppresses movement.
        int coarseBack = (cameraX - 0x80) & 0xFF80;
        int shiftedAnchor = (getX() + 0x400) & 0xFF80;
        return ((shiftedAnchor - coarseBack) & 0xFFFF) > 0x400 + coarseXCullRange();
    }

    private void releaseControl(AbstractPlayableSprite player, RoomState state) {
        if (!state.captured) return;
        ObjectControlState.none().applyTo(player);
        state.captured = false;
    }

    /** {@code sub_4964A} :95889-95998. */
    private void runFor(AbstractPlayableSprite player, RoomState state) {
        if (!state.captured) {
            tryCapture(player, state);
            return;
        }
        // loc_496A8 :95915-95922.
        if (player.isDebugMode() || !insideCorridor(player)) {
            releaseControl(player, state);
            return;
        }
        blow(player);
        moveAndCollide(player);
        playTurbineSfx();
    }

    /** {@code sub_4964A}'s capture, :95891-95913. */
    private void tryCapture(AbstractPlayableSprite player, RoomState state) {
        if (!insideCorridor(player)) {
            return;
        }
        int dy = (player.getCentreY() - getY() + HALF_HEIGHT) & 0xFFFF;
        if (dy >= HALF_HEIGHT * 2) {
            return;
        }
        if (player.isDebugMode()) {
            return;
        }
        // move.b #1,flip_angle / move.b #-1,flips_remaining / move.b #4,flip_speed
        // (:95904-95907): a non-zero flips_remaining is the endless tumble through the room.
        player.setFlipAngle(1);
        player.setAnimationId(Sonic3kAnimationIds.WALK);
        player.setFlipsRemaining(-1);
        player.setFlipSpeed(4);
        player.setRollingJump(false);
        player.setJumping(false);
        player.setAir(true);
        // move.b #1,object_control(a1) (:95912): bits 0-6 with bit 7 clear, so the player can
        // still jump out while their own movement is the object's to run.
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(player);
        state.captured = true;
    }

    /** {@code loc_496C8} :95918-95978. */
    private void blow(AbstractPlayableSprite player) {
        player.setXSpeed((short) (player.getXSpeed() + BLOW_ACCELERATION));
        int yVel = player.getYSpeed();
        if (player.isUpPressed()) {
            yVel = steer(yVel, -STEER_STEP, -STEER_LIMIT);
        }
        if (player.isDownPressed()) {
            yVel = steer(yVel, STEER_STEP, STEER_LIMIT);
        }
        player.setYSpeed((short) yVel);
        player.setYSpeed((short) applyDrag(yVel));
    }

    /**
     * {@code loc_496DA} / {@code loc_496F2} (:95922-95954). The step is applied, and only
     * taken back when it would carry the player past the limit; a player already beyond the
     * limit is left where they are rather than pulled back to it.
     */
    private static int steer(int yVel, int step, int limit) {
        int stepped = (short) (yVel + step);
        boolean pastLimit = step < 0 ? stepped <= limit : stepped >= limit;
        if (!pastLimit) {
            return stepped;
        }
        boolean alreadyPastLimit = step < 0 ? yVel <= limit : yVel >= limit;
        return alreadyPastLimit ? yVel : limit;
    }

    /**
     * {@code loc_49706} :95956-95978. {@code d1 = y_vel asr 5}, then {@code y_vel -= d1} with
     * the 68000 borrow deciding whether the subtraction crossed zero, in which case the
     * result is flattened to zero.
     */
    private static int applyDrag(int yVel) {
        int drag = (short) yVel >> DRAG_SHIFT;
        if (drag == 0) {
            return yVel;
        }
        int minuend = yVel & 0xFFFF;
        int subtrahend = drag & 0xFFFF;
        boolean borrow = minuend < subtrahend;
        int result = (short) (minuend - subtrahend);
        if (drag > 0) {
            // bcc keeps the result; a borrow means it went past zero.
            return borrow ? 0 : result;
        }
        // bcs keeps the result; no borrow means it went past zero.
        return borrow ? result : 0;
    }

    /** {@code loc_49730} (sonic3k.asm:95984-95998). */
    private void moveAndCollide(AbstractPlayableSprite player) {
        short originalX = player.getX();
        short originalY = player.getY();
        player.move(player.getXSpeed(), player.getYSpeed());
        player.returnAngleToZero();
        // Player_JumpAngle continues into Player_JumpFlip (sonic3k.asm:24000-24061).
        // A negative flip_type follows Player_JumpRightFlip even with negative inertia.
        PlayableMovementInternalAccess.advanceAirborneFlipAngle(player, (byte) player.getFlipType() < 0);
        ObjectServices objectServices = tryServices();
        CollisionSystem collisionSystem =
                objectServices == null ? null : objectServices.collisionSystem();
        if (collisionSystem != null) {
            // This object owns movement while object_control skips the normal player
            // routine. Prepare probes from its new velocity before the native terrain
            // dispatch; a previous grounded/quadrant activation cannot suppress it.
            // The regular player slot may have landed just before loc_49730.
            // Its grounded sensor selection would omit CheckRightWallDist
            // even though SonicKnux_DoLevelCollision checks it on descent
            // (sonic3k.asm:24095-24112). Prepare the airborne probes here.
            player.setAir(true);
            player.updateSensors(originalX, originalY);
            // SonicKnux_DoLevelCollision dispatches horizontal-motion quadrants to
            // the direct floor tails, loc_12084 (sonic3k.asm:24259-24264) and
            // loc_12158 (sonic3k.asm:24352-24357). The terrain owner supplies
            // separation/angle; this caller must supply their velocity/TouchFloor tail.
            int quadrant = TrigLookupTable.calcMovementQuadrant(player.getXSpeed(), player.getYSpeed());
            collisionSystem.resolveAirCollision(player, landed -> landOnFloor(landed, quadrant));
        }
        // bset #Status_InAir,status(a1) (:95783): a landing inside the corridor is undone on
        // the same frame it happens, which is what keeps the blow going over floor terrain.
        player.setAir(true);
    }

    private void landOnFloor(AbstractPlayableSprite player, int quadrant) {
        // loc_11F7A (sonic3k.asm:24126-24159) uses the floor angle only
        // on descent. Flat ground shares the direct velocity tail of
        // loc_12158 (sonic3k.asm:24352-24357). Slopes project the remaining
        // Y speed into ground speed after the room's TouchFloor call.
        int angle = player.getAngle();
        boolean steep = quadrant == 0 && ((angle + 0x20) & 0x40) != 0;
        boolean gentle = quadrant == 0 && !steep && ((angle + 0x10) & 0x20) != 0;
        if (steep) {
            player.setXSpeed((short) 0);
            player.setYSpeed((short) Math.min(0xFC0, player.getYSpeed()));
        } else if (gentle) {
            player.setYSpeed((short) (player.getYSpeed() >> 1));
        } else {
            player.setYSpeed((short) 0);
            player.setGSpeed(player.getXSpeed());
        }
        int savedDoubleJumpFlag = player.getDoubleJumpFlag();
        if (!SpinDashState.isCharging(player)) {
            int centreX = player.getCentreX();
            int centreY = player.getCentreY();
            int radiusDelta = player.getRolling()
                    ? (byte) (player.getYRadius() - player.getStandYRadius()) : 0;
            if (services().gameState().isReverseGravityActive()) radiusDelta = -radiusDelta;
            if (((player.getAngle() + 0x40) & 0x80) != 0) radiusDelta = -radiusDelta;
            player.setRolling(false);
            player.restoreDefaultRadii();
            NativePositionOps.writeXPosPreserveSubpixel(player, centreX);
            NativePositionOps.writeYPosPreserveSubpixel(player, centreY + radiusDelta);
            player.setLookingUp(false);
            player.setCrouching(false);
            player.setAnimationId(Sonic3kAnimationIds.WALK);
        }
        // Tails' loc_1565E (sonic3k.asm:29198-29210) shares Player_TouchFloor's
        // tumble reset even under object_control.
        // No FixBugs branch occurs here; retain the shipped FixBugs=0 behavior.
        // The room calls TouchFloor directly; only the separate HurtStop
        // player dispatch may finish hurt recovery and release object control.
        if (player.isHurt()) player.setAirAfterObjectHurtLanding();
        else player.setAir(false);
        player.setPushing(false);
        player.setRollingJump(false);
        player.setJumping(false);
        player.setFlipAngle(0);
        player.setFlipType(0);
        player.setFlipTurned(false);
        player.setFlipsRemaining(0);
        player.setLookDelayCounter((short) 0);
        services().gameState().resetItemBonus();
        player.applyPostObjectLandingAbilities(savedDoubleJumpFlag);
        if (steep || gentle) {
            player.setGSpeed((short) ((byte) angle < 0 ? -player.getYSpeed() : player.getYSpeed()));
        }
    }

    /** {@code addi.w #$38} only runs inside the same window the capture used. */
    private boolean insideCorridor(AbstractPlayableSprite player) {
        return ((player.getCentreX() - getX()) & 0xFFFF) < CORRIDOR_LENGTH;
    }

    private void playTurbineSfx() {
        ObjectServices objectServices = tryServices();
        if (objectServices == null) {
            return;
        }
        int frameCounter = objectServices.levelManager() == null
                ? 0 : objectServices.levelManager().getFrameCounter();
        if ((frameCounter & SFX_PERIOD_MASK) == 0) {
            objectServices.playSfx(Sonic3kSfx.TURBINE_HUM.id);
        }
    }

    private static AbstractPlayableSprite asSprite(PlayableEntity entity) {
        return entity instanceof AbstractPlayableSprite sprite ? sprite : null;
    }

    /** Test accessors. */
    public boolean isCapturedForTest(boolean playerOne) {
        return (playerOne ? playerOneState : playerTwoState).captured;
    }

    /** Exposed for the drag and steering assertions, which are pure ROM arithmetic. */
    public static int steerForTest(int yVel, int step, int limit) {
        return steer(yVel, step, limit);
    }

    public static int dragForTest(int yVel) {
        return applyDrag(yVel);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Obj_DEZGravityRoom loads no mappings and never draws: the corridor is level art.
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        return super.captureRewindState(context)
                .withObjectSubclassExtra(
                        new RewindExtra(playerOneState.captured, playerTwoState.captured));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot,
                                   RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof RewindExtra extra) {
            playerOneState.captured = extra.playerOne();
            playerTwoState.captured = extra.playerTwo();
        }
    }

    private record RewindExtra(boolean playerOne, boolean playerTwo)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    /** The ROM's single byte at {@code $30(a0)} / {@code $31(a0)}. */
    private static final class RoomState {
        private boolean captured;
    }
}
