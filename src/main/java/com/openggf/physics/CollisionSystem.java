package com.openggf.physics;

import com.openggf.game.EngineOnly;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.GroundMode;
import com.openggf.game.internal.PlayerStageRoutines;
import com.openggf.game.internal.LeftwardAirCeilingPolicy;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.CollisionSystemSnapshot;
import com.openggf.game.rules.CollisionRules;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PlayerAnimationRules;
import com.openggf.game.rules.PlayerMovementRules;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Unified collision pipeline that orchestrates terrain probes and solid object
 * collision in a defined order. This is the consolidation point for:
 * - TerrainCollisionManager (terrain sensor probes)
 * - ObjectManager.SolidContacts (solid object collision resolution)
 *
 * Full-frame callers should use {@link #run(FrameCollisionPlan,
 * AbstractPlayableSprite, Sensor[], Sensor[])} with an explicit plan instead
 * of relying on a method name to imply which collision systems run.
 *
 * The legacy playable-frame plan executes these phases:
 * 1. Terrain probes (ground/ceiling/wall sensors against level collision)
 * 2. Compatibility solid-object resolution when the active frame path still uses a
 *    batched solid pass
 */
@com.openggf.game.ModApi
public class CollisionSystem implements RewindSnapshottable<CollisionSystemSnapshot> {
    private static final Logger LOGGER = Logger.getLogger(CollisionSystem.class.getName());

    private final TerrainCollisionManager terrainCollisionManager;
    private final GroundSensor calcRoomProbe = new GroundSensor(null, Direction.DOWN, (byte) 0, (byte) 0, true);
    private ObjectManager objectManager;

    // Trace for debugging/testing - defaults to no-op
    private CollisionTrace trace = NoOpCollisionTrace.INSTANCE;
    private int primaryAngleOutput;
    private int secondaryAngleOutput;


    public CollisionSystem() {
        this(GameServices.terrainCollision());
    }

    public CollisionSystem(TerrainCollisionManager terrainCollisionManager) {
        this.terrainCollisionManager = terrainCollisionManager;
    }

    /**
     * Resets mutable state without destroying the singleton instance.
     * Cached references held by other classes remain valid.
     */
    public void resetState() {
        terrainCollisionManager.resetState();
        objectManager = null;
        trace = NoOpCollisionTrace.INSTANCE;
        resetAngleOutputs();
    }

    public void setObjectManager(ObjectManager objectManager) {
        this.objectManager = objectManager;
    }

    public void setTrace(CollisionTrace trace) {
        this.trace = trace != null ? trace : NoOpCollisionTrace.INSTANCE;
    }

    public CollisionTrace getTrace() {
        return trace;
    }

    public int getPrimaryAngleOutput() {
        return primaryAngleOutput;
    }

    public int getSecondaryAngleOutput() {
        return secondaryAngleOutput;
    }

    /**
     * Publish the shared outputs left by a grounded Player_AnglePos dispatch.
     * Native AnglePos seeds both bytes to {@code 3}; its Status_OnObj fast path
     * instead clears both to {@code 0}. Real FindFloor writes then overwrite
     * only their respective byte.
     */
    public void publishGroundAngleOutputs(boolean onObject,
                                          SensorResult left,
                                          SensorResult right) {
        int seed = onObject ? 0 : 3;
        primaryAngleOutput = seed;
        secondaryAngleOutput = seed;
        if (!onObject) {
            applyPrimaryAngleWrites(right);
            applySecondaryAngleWrites(left);
        }
    }

    private void resetAngleOutputs() {
        primaryAngleOutput = 0;
        secondaryAngleOutput = 0;
    }

    /**
     * Compatibility wrapper for older callers that expect the full
     * playable-frame terrain pass. New callers should choose a named
     * {@link FrameCollisionPlan} and invoke {@link #run(FrameCollisionPlan,
     * AbstractPlayableSprite, Sensor[], Sensor[])}. Solid objects resolve in
     * their own object slots, never from a player collision pass.
     */
    @EngineOnly
    @Deprecated(since = "0.6.prerelease", forRemoval = false)
    public void step(AbstractPlayableSprite sprite, Sensor[] groundSensors, Sensor[] ceilingSensors) {
        run(FrameCollisionPlan.playableFrame(), sprite, groundSensors, ceilingSensors);
    }

    /**
     * Execute the collision phases requested by {@code plan} for a playable
     * sprite. The plan documents whether this frame is doing terrain probes,
     * trace recording, or a future post-resolution ground-mode phase.
     *
     * @param plan explicit phase plan for this frame
     * @param sprite playable sprite to process
     * @param groundSensors ground sensor array, used only when the plan runs terrain probes
     * @param ceilingSensors ceiling sensor array, used only when the plan runs terrain probes
     */
    public void run(FrameCollisionPlan plan, AbstractPlayableSprite sprite,
                    Sensor[] groundSensors, Sensor[] ceilingSensors) {
        FrameCollisionPlan effectivePlan = Objects.requireNonNull(plan, "plan");
        if (sprite == null || sprite.getDead()) {
            return;
        }

        if (sprite.isDebugMode()) {
            return;
        }

        if (effectivePlan.runsTerrainProbes()) {
            if (effectivePlan.recordsTrace()) {
                trace.onTerrainProbesStart(sprite.getCentreX(), sprite.getCentreY(), sprite.getAir());
            }

            terrainProbes(sprite, groundSensors, "ground", effectivePlan.recordsTrace());
            terrainProbes(sprite, ceilingSensors, "ceiling", effectivePlan.recordsTrace());

            if (effectivePlan.recordsTrace()) {
                trace.onTerrainProbesComplete(sprite.getCentreX(), sprite.getCentreY(), sprite.getAngle());
            }
        }
    }

    /**
     * Phase 1: Execute terrain sensor probes.
     * Currently delegates to TerrainCollisionManager.
     */
    public SensorResult[] terrainProbes(AbstractPlayableSprite sprite, Sensor[] sensors, String sensorType) {
        return terrainProbes(sprite, sensors, sensorType, true);
    }

    private SensorResult[] terrainProbes(AbstractPlayableSprite sprite, Sensor[] sensors,
                                         String sensorType, boolean recordTrace) {
        SensorResult[] results = terrainCollisionManager.getSensorResult(sensors);

        if (recordTrace && trace != NoOpCollisionTrace.INSTANCE) {
            for (int i = 0; i < results.length; i++) {
                trace.onTerrainProbeResult(sensorType + "_" + i, results[i]);
            }
        }

        return results;
    }

    /**
     * Publishes the angle bytes left by a grounded player AnglePos dispatch.
     * Native AnglePos seeds both shared registers with the empty-floor sentinel
     * before its probes, so a missing side writes {@code 3} rather than retaining
     * an earlier collision routine's value.
     */
    public void publishGroundAngleRegisters(SensorResult left, SensorResult right) {
        publishGroundAngleOutputs(false, left, right);
    }

    public int getPrimaryAngleRegister() {
        return primaryAngleOutput;
    }

    public int getSecondaryAngleRegister() {
        return secondaryAngleOutput;
    }

    private void publishPrimaryAngleIfBackedByTile(SensorResult result) {
        if (result != null && result.tileId() != 0) {
            applyPrimaryAngleWrites(result);
        }
    }

    private void publishAirFloorAngleRegisters(SensorResult[] results) {
        if (results == null) {
            return;
        }
        SensorResult left = results.length > 0 ? results[0] : null;
        SensorResult right = results.length > 1 ? results[1] : null;
        publishPrimaryAngleIfBackedByTile(right);
        if (left != null && left.tileId() != 0) {
            applySecondaryAngleWrites(left);
        }
    }

    /**
     * Check if player is currently riding an object.
     */
    public boolean isRidingObject(AbstractPlayableSprite player) {
        if (objectManager == null) {
            return false;
        }
        return objectManager.isRidingObject(player);
    }

    /**
     * Clear riding state (e.g., when player jumps off).
     */
    public void clearRidingObject(AbstractPlayableSprite player) {
        if (objectManager != null) {
            objectManager.clearRidingObject(player);
        }
    }

    /**
     * Sonic_Jump clears the player's on-object status bit before objects run.
     * Some object routines still consume their standing routine once later in
     * the same frame, so the engine riding record may need to survive until
     * that object's inline solid checkpoint.
     */
    public void clearRidingObjectForJump(AbstractPlayableSprite player) {
        if (objectManager != null) {
            objectManager.clearRidingObjectForJump(player);
        }
    }

    public boolean hasEnoughHeadroom(AbstractPlayableSprite player, int hexAngle) {
        // ROM jump routines only call terrain headroom probes before applying
        // jump velocity: S1 Sonic_CalcHeadroom, S2/S3K CalcRoomOverHead
        // (S1 01 Sonic.asm:1123-1128; S2 s2.asm:37031-37037,40010-40016;
        // S3K sonic3k.asm:23335-23342,28571-28578). Solid-object headroom is
        // handled by object collision/crush logic, not by Sonic_Jump/Tails_Jump.
        return getTerrainHeadroomDistance(player, hexAngle) >= 6;
    }

    public void resolveGroundWallCollision(AbstractPlayableSprite sprite) {
        resolveGroundWallCollision(FrameCollisionPlan.terrainOnly(), sprite);
    }

    public void resolveGroundWallCollision(FrameCollisionPlan plan, AbstractPlayableSprite sprite) {
        requireTerrainOnlyPlan(plan, "resolveGroundWallCollision");
        if (sprite == null || sprite.isTunnelMode()
                || sprite.isStickToConvex()
                || sprite.isSuppressGroundWallCollision()) {
            return;
        }
        var levelManager = sprite.currentLevelManager();
        if (levelManager == null || levelManager.getCurrentLevel() == null) {
            return;
        }

        int angle = sprite.getAngle() & 0xFF;
        short gSpeed = sprite.getGSpeed();
        // ROM Sonic_Move/loc_11350 only applies the (angle + $40) sign skip
        // when the angle is not on an exact cardinal quadrant. Exact ceiling
        // angle $80 must still run CalcRoomInFront (sonic3k.asm:22743-22751).
        // A host whose gate is the sign alone never checks on a ceiling.
        boolean cardinalChecks = com.openggf.game.internal.GroundWallCheckAngleGate.forHost(
                levelManager.getGameModule())
                == com.openggf.game.internal.GroundWallCheckAngleGate.SIGN_EXCEPT_CARDINAL;
        boolean ceilingSkip = ((angle + 0x40) & 0x80) != 0 && (!cardinalChecks || (angle & 0x3F) != 0);
        if (ceilingSkip || gSpeed == 0) {
            return;
        }

        // ROM-accurate 32-bit prediction (Sonic_WalkSpeed / CalcRoomInFront):
        // ROM loads full 32-bit position (pixel:16 | sub:16) and adds velocity*256.
        // Uses full 16-bit subpixel to prevent carry errors vs ROM's arithmetic.
        int xPos32 = (sprite.getX() << 16) | (sprite.getXSubpixelRaw());
        int yPos32 = (sprite.getY() << 16) | (sprite.getYSubpixelRaw());
        int predictedX = (xPos32 + ((int) sprite.getXSpeed() << 8)) >> 16;
        // CalcRoomInFront loc_F638 (sonic3k.asm:19724-19736): the projected Y uses
        // `neg.w d1` on y_vel while Reverse_gravity_flag ($FFFFF7C6) is set, exactly
        // as MoveSprite_TestGravity does, so the wall probe looks where the player
        // will actually be. x_vel is never negated.
        var gameState = sprite.currentGameStateOrNull();
        short integrationYSpeed = ReverseGravity.integrationYSpeed(
                gameState != null && gameState.isReverseGravityActive(), sprite.getYSpeed());
        int predictedY = (yPos32 + ((int) integrationYSpeed << 8)) >> 16;
        short predictedDx = (short) (predictedX - sprite.getX());
        short predictedDy = (short) (predictedY - sprite.getY());
        CalcRoomInFrontProbe probe = describeCalcRoomInFrontProbe(angle, gSpeed);
        SensorResult result = scanCalcRoomInFront(sprite, probe, predictedDx, predictedDy);

        if (result == null) {
            return;
        }

        int rotation = (gSpeed < 0) ? 0x40 : 0xC0;
        int rotatedAngle = (angle + rotation) & 0xFF;
        int mode = (rotatedAngle + 0x20) & 0xC0;
        // ROM CalcRoomInFront (sub_F61C, sonic3k.asm:19715-19779) pushes only when
        // the predicted-position wall distance is negative (the caller's tst.w d1 /
        // bpl, e.g. Tails_InputAcceleration_Path loc_14BA8..loc_14C00,
        // sonic3k.asm:28014-28058). The engine's predicted-position scan already
        // reproduces FindWall's per-cell penetration (sub_F584 loc_F60C not.w d1,
        // sonic3k.asm:19702-19708): a flush empty-cell edge yields distance 0 (no
        // push) and a predicted pixel inside a solid cell yields a negative
        // distance (push). The S3K CPU sidekick reaches the penetrating pixel via
        // the per-frame follow nudge (loc_13E34 addq.w #1,x_pos,
        // sonic3k.asm:26774-26781), so no zero-distance seam override is required.
        int distance = result.distance();
        if (distance == 0 && shouldDeferFlushWallResponseForRiddenDropOnFloor(sprite, mode, gSpeed)) {
            sprite.deferGroundWallVelocityResponse(mode, -1);
            return;
        }
        if (distance >= 0) {
            return;
        }

        if (levelManager.getZoneFeatureProvider()
                instanceof com.openggf.game.internal.GroundWallResponsePolicy policy) {
            mode = (policy.groundWallResponseAngle(rotatedAngle) + 0x20) & 0xC0;
        }

        // Tails_Move/Sonic_Move applies CalcRoomInFront once. The later S2
        // SolidObject_Always/DropOnFloor object pass does not repeat a negative
        // terrain response; only the exactly-flush handoff above is deferred.
        // Replaying this distance after ObjectMove doubles the stored velocity
        // when the current probe already reports the full penetration.
        applyGroundWallVelocityResponse(sprite, mode, distance);
    }

    private boolean shouldDeferFlushWallResponseForRiddenDropOnFloor(
            AbstractPlayableSprite sprite, int mode, short gSpeed) {
        CollisionRules rules = collisionRulesOrNull(sprite);
        if (rules == null
                || !rules.repeatedObjectRideGroundWallResponseDeferred()
                || objectManager == null
                || !sprite.isOnObject()
                || !sprite.getPushing()) {
            return false;
        }
        ObjectInstance ridingObject = objectManager.getRidingObject(sprite);
        if (!(ridingObject instanceof SolidObjectProvider provider)
                || !com.openggf.level.objects.ObjectCallbackDispatch.call(
                        objectManager, ridingObject, provider::dropOnFloor)) {
            return false;
        }
        // S2 Obj30 routes its SolidObject_Always/SlopedSolid helper through
        // DropOnFloor (s2.asm:49560-49604,49674-49676). While riding that support,
        // the ROM stores a repeated push correction only when the rider is on the
        // probed wall side of the object. HTZ2 f3317 (Obj30 x=$1760, Tails left
        // of centre) reaches d1=-1 in CalcRoomInFront; f4422 (Obj30 x=$1920,
        // Tails right of centre) returns d1=0 and must not synthesize the push.
        return isRiderOnGroundWallProbeSideBounded(sprite, ridingObject, mode)
                && ((mode == 0x40 && gSpeed <= -0x18)
                || (mode == 0xC0 && gSpeed >= 0x18));
    }

    static boolean isRiderOnGroundWallProbeSide(
            AbstractPlayableSprite sprite, ObjectInstance ridingObject, int mode) {
        if (sprite == null || ridingObject == null) {
            return false;
        }
        int dx = (short) (sprite.getCentreX() - ridingObject.getX());
        return switch (mode) {
            case 0x40 -> dx <= 0;
            case 0xC0 -> dx >= 0;
            default -> false;
        };
    }

    private boolean isRiderOnGroundWallProbeSideBounded(
            AbstractPlayableSprite sprite, ObjectInstance ridingObject, int mode) {
        return com.openggf.level.objects.ObjectCallbackDispatch.call(objectManager, ridingObject,
                () -> isRiderOnGroundWallProbeSide(sprite, ridingObject, mode));
    }

    public void applyDeferredGroundWallVelocityResponse(AbstractPlayableSprite sprite) {
        if (sprite == null || !sprite.hasDeferredGroundWallVelocityResponse()) {
            return;
        }
        int mode = sprite.getDeferredGroundWallVelocityMode();
        int distance = sprite.getDeferredGroundWallVelocityDistance();
        sprite.clearDeferredGroundWallVelocityResponse();
        applyGroundWallVelocityResponse(sprite, mode, distance);
    }

    /**
     * Apply S3K's post-AnglePos background-collision wall clamps.
     *
     * <p>When {@code Background_collision_flag} is set, the grounded stand and
     * roll paths call {@code CheckLeftWallDist} and {@code CheckRightWallDist}
     * after movement, AnglePos, and SlopeRepel. These checks adjust native
     * {@code x_pos} only; unlike CalcRoomInFront they do not alter velocity or
     * Status_Push (sonic3k.asm:27569-27588,27781-27800).
     */
    public boolean hasFatalPostMovementBackgroundFloorOverlap(
            FrameCollisionPlan plan, AbstractPlayableSprite sprite) {
        requireTerrainOnlyPlan(plan, "hasFatalPostMovementBackgroundFloorOverlap");
        var background = com.openggf.sprites.playable.PlayableRuntimeContext.background(sprite);
        // Sonic_MdNormal / Tails_Stand_Path test the same native flag that
        // FindFloor/FindWall consume. A zone runtime may own that state instead
        // of the legacy GameStateManager mirror, so both paths use its provider.
        if (sprite == null || background == null || !background.state().active()) {
            return false;
        }

        // ROM sub_F846 probes FindFloor at (x_pos, y_pos-4) with a3=$10 and
        // the player's live lrb_solid_bit. A negative result is an embedded
        // dual-plane floor and the grounded stand/roll path jumps directly to
        // Kill_Character before running the following wall clamps.
        calcRoomProbe.sprite = sprite;
        SensorResult floor = calcRoomProbe.scanWorld(
                Direction.DOWN, (short) 0, (short) -4,
                (short) 0, (short) 0, sprite.getLrbSolidBit());
        return floor != null && floor.distance() < 0;
    }

    public void resolvePostMovementBackgroundWallClamp(
            FrameCollisionPlan plan, AbstractPlayableSprite sprite) {
        requireTerrainOnlyPlan(plan, "resolvePostMovementBackgroundWallClamp");
        var background = com.openggf.sprites.playable.PlayableRuntimeContext.background(sprite);
        // Sonic_MdNormal / Tails_Stand_Path test the same native flag that
        // FindFloor/FindWall consume. A zone runtime may own that state instead
        // of the legacy GameStateManager mirror, so both paths use its provider.
        if (sprite == null || background == null || !background.state().active()) {
            return;
        }

        calcRoomProbe.sprite = sprite;
        int solidityBit = sprite.getLrbSolidBit();
        SensorResult left = calcRoomProbe.scanWorld(
                Direction.LEFT, (short) -10, (short) 0,
                (short) 0, (short) 0, solidityBit);
        if (left != null && left.distance() < 0) {
            NativePositionOps.addXPosPreserveSubpixel(sprite, -left.distance());
        }

        SensorResult right = calcRoomProbe.scanWorld(
                Direction.RIGHT, (short) 10, (short) 0,
                (short) 0, (short) 0, solidityBit);
        if (right != null && right.distance() < 0) {
            NativePositionOps.addXPosPreserveSubpixel(sprite, right.distance());
        }
    }

    private static void applyGroundWallVelocityResponse(AbstractPlayableSprite sprite, int mode, int distance) {
        int velocityAdjustment = distance << 8;
        switch (mode) {
            case 0x00 -> sprite.setYSpeed((short) (sprite.getYSpeed() + velocityAdjustment));
            case 0x40 -> {
                sprite.setXSpeed((short) (sprite.getXSpeed() - velocityAdjustment));
                sprite.setGSpeed((short) 0);
                if (shouldSetGroundWallPush(sprite, mode)) {
                    sprite.setPushing(true);
                }
            }
            case 0x80 -> sprite.setYSpeed((short) (sprite.getYSpeed() - velocityAdjustment));
            case 0xC0 -> {
                sprite.setXSpeed((short) (sprite.getXSpeed() + velocityAdjustment));
                sprite.setGSpeed((short) 0);
                if (shouldSetGroundWallPush(sprite, mode)) {
                    sprite.setPushing(true);
                }
            }
            default -> {
            }
        }
    }

    private static boolean shouldSetGroundWallPush(AbstractPlayableSprite sprite, int mode) {
        CollisionRules rules = collisionRulesOrNull(sprite);
        if (rules == null || !rules.groundWallPushRequiresFacingIntoWall()) {
            return true;
        }
        boolean facingLeft = sprite.getDirection() == com.openggf.physics.Direction.LEFT;
        // S3K Sonic_Move/Tails_InputAcceleration_Path only sets Status_Push
        // when Status_Facing matches the wall side:
        //   mode $40: btst Status_Facing; beq return; bset Status_Push
        //   mode $C0: btst Status_Facing; bne return; bset Status_Push
        return mode == 0x40 ? facingLeft : !facingLeft;
    }

    /**
     * The projected wall distance {@code CalcRoomInFront} returns for a probe angle the
     * caller chooses, without the ground-speed rotation or any response: the player's
     * 16.16 position plus its velocity times 256 is probed in the angle's quadrant,
     * 8px lower on a flat wall quadrant (Sonic 1 {@code Sonic_WalkSpeed}; Sonic CD
     * {@code PlayerCheckBlockFront}, scddisasm src/common/object_block_collide.asm:3-46).
     * Negative is the overlap; {@link Integer#MAX_VALUE} when there is no level.
     *
     * <p>Like the routine it models, the probe leaves the shared angle registers behind:
     * {@code move.b d0,collide_angle_1} and {@code collide_angle_2} store the probe angle
     * ({@code PlayerCheckBlockFront}, scddisasm src/common/object_block_collide.asm:16-17), then
     * the wall search writes the angle of the block it finds into {@code collide_angle_1}
     * ({@code lea collide_angle_1,a4}: {@code PlayerCheckBlockRight2}, :211-219;
     * {@code PlayerCheckBlockLeft2}, :371-380). The player's tail copies the pair to its tilt
     * bytes (src/objects/player.asm:318-319), which the next frame's ledge-balance test reads.
     */
    int projectedWallDistance(AbstractPlayableSprite sprite, int probeAngle) {
        if (sprite == null) {
            return Integer.MAX_VALUE;
        }
        var levelManager = sprite.currentLevelManager();
        if (levelManager == null || levelManager.getCurrentLevel() == null) {
            return Integer.MAX_VALUE;
        }
        int xPos32 = (sprite.getX() << 16) | (sprite.getXSubpixelRaw());
        int yPos32 = (sprite.getY() << 16) | (sprite.getYSubpixelRaw());
        short predictedDx = (short) (((xPos32 + ((int) sprite.getXSpeed() << 8)) >> 16) - sprite.getX());
        short predictedDy = (short) (((yPos32 + ((int) sprite.getYSpeed() << 8)) >> 16) - sprite.getY());
        SensorResult result = scanCalcRoomInFront(sprite, describeRotatedRoomInFrontProbe(probeAngle & 0xFF),
                predictedDx, predictedDy);
        primaryAngleOutput = probeAngle & 0xFF;
        secondaryAngleOutput = probeAngle & 0xFF;
        applyPrimaryAngleWrites(result);
        return result == null ? Integer.MAX_VALUE : result.distance();
    }

    static CalcRoomInFrontProbe describeCalcRoomInFrontProbe(int angle, short gSpeed) {
        int rotation = (gSpeed < 0) ? 0x40 : 0xC0;
        return describeRotatedRoomInFrontProbe((angle + rotation) & 0xFF);
    }

    private static CalcRoomInFrontProbe describeRotatedRoomInFrontProbe(int rotatedAngle) {
        // ROM probe direction: Sonic_WalkSpeed (S1) and CalcRoomInFront (S2) both use
        // the asymmetric quadrant rounding from AnglePos for dispatching the sensor probe.
        // This differs from the simple (angle+0x20)&0xC0 used for velocity adjustment
        // at the call site (loc_1300C / s2.asm).
        // Key difference: at rotated angle 0xA0, simple gives 0xC0 (RIGHT) but ROM gives
        // 0x80 (UP). Using simple causes false wall detections on steep slopes.
        int probeMode = anglePosQuadrant(rotatedAngle);
        short dynamicYOffset = (short) (((probeMode == 0x40 || probeMode == 0xC0) && (rotatedAngle & 0x38) == 0) ? 8 : 0);

        return switch (probeMode) {
            case 0x00 -> new CalcRoomInFrontProbe(probeMode, rotatedAngle, Direction.DOWN, (short) 0, (short) 10, dynamicYOffset);
            case 0x40 -> new CalcRoomInFrontProbe(probeMode, rotatedAngle, Direction.LEFT, (short) -10, (short) 0, dynamicYOffset);
            case 0x80 -> new CalcRoomInFrontProbe(probeMode, rotatedAngle, Direction.UP, (short) 0, (short) -10, dynamicYOffset);
            default -> new CalcRoomInFrontProbe(probeMode, rotatedAngle, Direction.RIGHT, (short) 10, (short) 0, dynamicYOffset);
        };
    }

    private SensorResult scanCalcRoomInFront(AbstractPlayableSprite sprite,
                                             CalcRoomInFrontProbe probe,
                                             short predictedDx,
                                             short predictedDy) {
        calcRoomProbe.sprite = sprite;
        int solidityBit = sprite.getLrbSolidBit();
        return calcRoomProbe.scanWorld(
                probe.globalDirection(),
                probe.offsetX(),
                probe.offsetY(),
                predictedDx,
                (short) (predictedDy + probe.dynamicYOffset()),
                solidityBit);
    }

    private static void publishTerrainAddressFraction(AbstractPlayableSprite sprite) {
        // Find_Tile_FG (sonic3k.asm:19177-19200) and
        // Find_Tile_BG (sonic3k.asm:19151-19175) construct the
        // signed chunk address from a full -1 before returning a word distance.
        // Publish only from executing collision owners, never read-only probes.
        var level = sprite.currentLevelManagerIfAvailable();
        var objects = level != null ? level.getObjectManager() : null;
        if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, sprite, 0xFFFF);
    }

    public void resolveGroundAttachment(AbstractPlayableSprite sprite, int positiveThreshold) {
        resolveGroundAttachment(FrameCollisionPlan.terrainOnly(), sprite, positiveThreshold);
    }

    /** Returns the velocity axis of the upcoming AnglePos probe. */
    static boolean groundAttachmentUsesYSpeed(AbstractPlayableSprite sprite) {
        int angle = sprite.getAngle() & 0xFF;
        int quadrant = anglePosQuadrant(isReverseGravity(sprite) ? ReverseGravity.mirrorAngle(angle) : angle);
        return quadrant == 0x40 || quadrant == 0xC0;
    }

    /**
     * Tool placement (trace bootstrap, Stageplay, puppets): attach the sprite to
     * terrain regardless of any object support it was seeded with. Not a gameplay
     * path: during play only object routines clear Status_OnObj.
     */
    public void placeOnTerrain(AbstractPlayableSprite sprite, int positiveThreshold) {
        if (sprite == null) {
            return;
        }
        if (!sprite.isObjectControlled()) {
            sprite.setOnObject(false);
        }
        resolveGroundAttachment(FrameCollisionPlan.terrainOnly(), sprite, positiveThreshold);
    }

    /**
     * {@code Call_Player_AnglePos} (sonic3k.asm:22364-22378). With
     * {@code Reverse_gravity_flag} set the ROM mirrors {@code angle(a0)} with
     * {@code addi.b #$40 / neg.b / subi.b #$40}, runs {@code Player_AnglePos}, and mirrors
     * the result back. {@code Player_AnglePos} then dispatches on the <em>raw</em> terrain
     * angle, so a player standing on a flat ceiling (raw $80, stored mirrored as $00) runs
     * {@code Player_WalkCeiling} and probes upward, and {@code angle(a0)} is left holding
     * the mirrored value the rest of the character code expects.
     *
     * <p>All ten main-game callers of {@code Player_AnglePos} go through this wrapper. The
     * four that do not ({@code Sonic2P_Index} :21665-21882 and {@code Tails2P_Index}
     * :25788-26090) are competition mode, where the flag is never set — and the engine
     * gates on the flag, so they are unaffected either way.
     */
    public void resolveGroundAttachment(FrameCollisionPlan plan,
                                        AbstractPlayableSprite sprite,
                                        int positiveThreshold) {
        if (!isReverseGravity(sprite)) {
            resolveGroundAttachmentAtRawAngle(plan, sprite, positiveThreshold);
            return;
        }
        mirrorSpriteAngle(sprite);
        try {
            resolveGroundAttachmentAtRawAngle(plan, sprite, positiveThreshold);
        } finally {
            mirrorSpriteAngle(sprite);
        }
    }

    private static void mirrorSpriteAngle(AbstractPlayableSprite sprite) {
        sprite.setAngle((byte) ReverseGravity.mirrorAngle(sprite.getAngle() & 0xFF));
    }

    private void resolveGroundAttachmentAtRawAngle(FrameCollisionPlan plan,
                                                   AbstractPlayableSprite sprite,
                                                   int positiveThreshold) {
        requireTerrainOnlyPlan(plan, "resolveGroundAttachment");
        // ROM: btst #0,object_control(a0) at sonic3k.asm:21591-21597 skips the
        // entire status-based dispatch (which includes terrain probes and
        // air-state transitions) when object_control bit 0 is set. Mirror that
        // here so an object-controlling sprite (e.g. AIZ1 intro plane gripping
        // Sonic via {@code move.b #$53,object_control(a1)} at
        // sonic3k.asm:135572) never gets {@code setAir(true)} from a manual
        // ground probe — its position is owned by the controlling object.
        if (sprite.isObjectControlSuppressesMovement()) {
            return;
        }
        // ROM: S1 Sonic_AnglePos, S2 AnglePos, and S3K Player_AnglePos all
        // return early when the player's Status_OnObj bit is set
        // (S3K: docs/skdisasm/sonic3k.asm:18771-18777). Player code never
        // clears the bit: only object routines and their solid helpers do.
        if (sprite.isOnObject()) {
            return;
        }

        updateGroundMode(sprite);
        GroundMode probeMode = sprite.getGroundMode();
        publishTerrainAddressFraction(sprite);

        SensorResult[] groundResult = terrainProbes(sprite, sprite.getGroundSensors(), "ground");
        SensorResult leftSensor = groundResult[0];
        SensorResult rightSensor = groundResult[1];

        SensorResult selectedResult = selectSensorWithAngle(sprite, rightSensor, leftSensor);

        if (selectedResult == null) {
            // FindFloor initializes both angle outputs to the flagged empty-tile
            // value 3. Player_Angle sees that odd result and rounds the current
            // angle to its cardinal quadrant before AnglePos detaches the player
            // (sonic3k.asm:18785-18788,18840-18851,18875-18878; the S2 AnglePos
            // routine uses the same sequence). Engine probes represent an empty
            // tile as null, so preserve the ROM's angle normalization explicitly.
            // This is observable when a grounded player crosses the death plane:
            // Kill_Character sets Status_InAir, but its caller still completes
            // MoveSprite_TestGravity2 + AnglePos in the same frame.
            sprite.setAngle((byte) (((sprite.getAngle() & 0xFF) + 0x20) & 0xC0));
            if (sprite.isStickToConvex()) {
                return;
            }
            detachFromTerrain(sprite);
            return;
        }

        byte distance = selectedResult.distance();
        // Player_WalkVertR (sonic3k.asm:18920-18975) keeps its original dispatch
        // after Player_Angle writes the selected angle. Original Sonic 3's
        // Player_WalkVertR (s3.asm:16982-17037) does the same.
        if (distance < 0 && probeMode == GroundMode.RIGHTWALL) {
            if (distance < -14) {
                if (preservesRightWallPenetrationOnDeepProbe(sprite)) {
                    sprite.setAngle((byte) 0xC0);
                    sprite.setRightWallPenetrationTimer(3);
                    return;
                }
            } else if (sprite.getRightWallPenetrationTimer() > 0) {
                sprite.setRightWallPenetrationTimer(sprite.getRightWallPenetrationTimer() - 1);
                sprite.setAngle((byte) 0xC0);
                return;
            }
        }

        // Publish the selected mode only once the counter can no longer override it.
        updateGroundMode(sprite);
        if (distance == 0) {
            return;
        }

        if (distance < 0) {
            if (distance >= -14) {
                moveForSensorResult(sprite, selectedResult);
            }
            return;
        }

        if (distance > positiveThreshold) {
            if (sprite.isStickToConvex()) {
                moveForSensorResult(sprite, selectedResult);
                return;
            }
            detachFromTerrain(sprite);
            return;
        }

        moveForSensorResult(sprite, selectedResult);
    }

    private void detachFromTerrain(AbstractPlayableSprite sprite) {
        sprite.setAir(true);
        sprite.setPushing(false);
        // AnglePos writes Run to prev_anim when terrain support is lost. If the
        // selected animation stays Roll, that deliberate mismatch still restarts
        // its script on this frame; an unchanged raw Run correctly keeps its
        // cadence. This is shared by S1 (_incObj/Sonic AnglePos.asm:113-115,
        // 276-278,349-351,422-424), S2 (s2.asm:43108-43110,
        // 43216-43218, 43283-43285, 43350-43352), and S3K
        // (sonic3k.asm:18876-18878, 19001-19003, 19073-19075, 19145-19147).
        sprite.publishRunAsPreviousAnimation();
    }

    private boolean preservesRightWallPenetrationOnDeepProbe(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return false;
        }
        CollisionRules rules = collisionRulesOrNull(sprite);
        if (rules != null && rules.rightWallDeepProbePreservesPenetration()) {
            return true;
        }
        var registry = com.openggf.sprites.playable.PlayableRuntimeContext.zoneRuntime(sprite);
        return registry != null && registry.current().rightWallDeepProbePreservesPenetration();
    }

    private int getTerrainHeadroomDistance(AbstractPlayableSprite sprite, int hexAngle) {
        int overheadAngle = (hexAngle + 0x80) & 0xFF;
        int quadrant = (overheadAngle + 0x20) & 0xC0;
        var levelManager = sprite.currentLevelManager();
        if (levelManager != null && levelManager.getCurrentLevel() != null) {
            return scanCalcRoomOverHead(sprite, overheadAngle, quadrant);
        }

        return fallbackSensorHeadroomDistance(sprite, quadrant);
    }

    private int scanCalcRoomOverHead(AbstractPlayableSprite sprite, int overheadAngle, int quadrant) {
        // CalcRoomOverHead / Sonic_CalcHeadroom preload both angle registers with the
        // overhead angle before probing (S3K sonic3k.asm:19847-19855, S2 s2.asm:44016-44017,
        // S1 Sonic Collision.asm:87-88). An empty probe leaves that byte, which the
        // player tail then copies to next_tilt/tilt, so a jump from a ledge does not keep
        // the grounded edge sentinel 3.
        primaryAngleOutput = overheadAngle & 0xFF;
        secondaryAngleOutput = overheadAngle & 0xFF;
        CalcRoomOverHeadProbe[] probes = describeCalcRoomOverHeadProbes(sprite, quadrant);
        if (probes.length == 0) {
            return Integer.MAX_VALUE;
        }

        // Floor/ceiling helpers write the +x_radius probe to Primary_Angle and the
        // -x_radius probe to Secondary_Angle; the wall helpers use Primary_Angle for
        // both (sonic3k.asm:20278-20310, CheckLeftCeilingDist/CheckRightCeilingDist).
        boolean pairedRegisters = quadrant == 0x00 || quadrant == 0x80;
        int minDistance = Integer.MAX_VALUE;
        for (int i = 0; i < probes.length; i++) {
            SensorResult result = scanHeadroomProbeResult(sprite, probes[i]);
            if (pairedRegisters && i == 1) {
                applySecondaryAngleWrites(result);
            } else {
                applyPrimaryAngleWrites(result);
            }
            int distance = result != null ? result.distance() : Integer.MAX_VALUE;
            minDistance = Math.min(minDistance, distance);
        }
        return minDistance;
    }

    static CalcRoomOverHeadProbe[] describeCalcRoomOverHeadProbes(AbstractPlayableSprite sprite, int quadrant) {
        int xRadius = sprite.getXRadius();
        int yRadius = sprite.getYRadius();

        return switch (quadrant) {
            case 0x00 -> new CalcRoomOverHeadProbe[] {
                    new CalcRoomOverHeadProbe(Direction.DOWN, xRadius, yRadius, 0, 0, sprite.getTopSolidBit()),
                    new CalcRoomOverHeadProbe(Direction.DOWN, -xRadius, yRadius, 0, 0, sprite.getTopSolidBit())
            };
            // The left probes apply eori.w #$F,d3 to the X before FindWall (S1 Sonic_FindWallLeft,
            // _incObj/Sonic Collision.asm:496, 516; S2 CheckLeftCeilingDist, s2.asm:44478; Sonic CD
            // PlayerCheckBlockLeftWide, scddisasm src/common/object_block_collide.asm:338, 354), as the
            // wall-in-front probe does. The LEFT wall scan already models that flip for the raw X
            // (GroundSensor.evaluateWallTile; CalcRoomInFront passes the raw X too), so the probe passes
            // x_pos - y_radius unflipped: flipping it here as well measured from the mirrored column of
            // the 16px block (Sonic CD R71A row 3035: 12px where the ROM reads 3, a jump the ROM refuses).
            case 0x40 -> new CalcRoomOverHeadProbe[] {
                    new CalcRoomOverHeadProbe(Direction.LEFT, -yRadius, -xRadius, 0, 0, sprite.getLrbSolidBit()),
                    new CalcRoomOverHeadProbe(Direction.LEFT, -yRadius, xRadius, 0, 0, sprite.getLrbSolidBit())
            };
            case 0x80 -> {
                // ROM S1 Sonic_FindCeiling (sub FindNearestTile & FindFloor & FindWall.asm:
                // 361-403) probes x_pos +/- obWidth at the top edge (obY-obHeight) and applies
                // eori.w #$F to the Y before FindFloor upward. The engine's UP-direction
                // GroundSensor.scanVertical/verticalTileLookupY ALREADY models that flip (the
                // UP distance formula is the post-flip form, and verticalTileLookupY re-flips
                // wrapped negative rows). Passing the eori #$F as a Y pre-offset here would
                // DOUBLE-apply it, corrupting the ceiling distance: S1 SYZ2 f1088 ceiling tile
                // 0x0093 col 6 (height -2) gave dist 3 with the pre-flip, blocking a jump,
                // whereas ROM's Sonic_FindCeiling returns 8 there (BizHawk hook at 0x156CE on
                // bk2 frame 72595 = trace f1088: leftDist=8, obX=074F obW=9 col=6 — same probe
                // X/column as the engine), which is exactly what the UP path computes WITHOUT
                // the pre-flip. So the probe passes the plain top-edge Y (dy=0) and lets
                // scanVertical own the ceiling flip, matching the ordinary ceiling sensor path.
                yield new CalcRoomOverHeadProbe[] {
                        new CalcRoomOverHeadProbe(Direction.UP, xRadius, -yRadius, 0, 0, sprite.getLrbSolidBit()),
                        new CalcRoomOverHeadProbe(Direction.UP, -xRadius, -yRadius, 0, 0, sprite.getLrbSolidBit())
                };
            }
            case 0xC0 -> new CalcRoomOverHeadProbe[] {
                    new CalcRoomOverHeadProbe(Direction.RIGHT, yRadius, -xRadius, 0, 0, sprite.getLrbSolidBit()),
                    new CalcRoomOverHeadProbe(Direction.RIGHT, yRadius, xRadius, 0, 0, sprite.getLrbSolidBit())
            };
            default -> new CalcRoomOverHeadProbe[0];
        };
    }

    private SensorResult scanHeadroomProbeResult(AbstractPlayableSprite sprite, CalcRoomOverHeadProbe probe) {
        calcRoomProbe.sprite = sprite;
        return calcRoomProbe.scanWorld(
                probe.globalDirection(),
                (short) probe.worldOffsetX(),
                (short) probe.worldOffsetY(),
                (short) probe.dx(),
                (short) probe.dy(),
                probe.solidityBit());
    }

    private int fallbackSensorHeadroomDistance(AbstractPlayableSprite sprite, int quadrant) {

        Sensor[] pushSensors = sprite.getPushSensors();
        Sensor[] sensors = switch (quadrant) {
            case 0x00 -> sprite.getCeilingSensors();
            case 0x40 -> pushSensors != null ? new Sensor[]{pushSensors[0]} : sprite.getCeilingSensors();
            case 0x80 -> sprite.getCeilingSensors();
            case 0xC0 -> pushSensors != null ? new Sensor[]{pushSensors[1]} : sprite.getCeilingSensors();
            default -> null;
        };

        if (sensors == null) {
            return Integer.MAX_VALUE;
        }

        int minDistance = Integer.MAX_VALUE;
        for (Sensor sensor : sensors) {
            boolean wasActive = sensor.isActive();
            sensor.setActive(true);
            SensorResult result = sensor.scan();
            sensor.setActive(wasActive);
            if (result != null) {
                int clearance = Math.max(result.distance(), 0);
                minDistance = Math.min(minDistance, clearance);
            }
        }
        return minDistance;
    }

    public void resolveAirCollision(AbstractPlayableSprite sprite,
                                    Consumer<AbstractPlayableSprite> landingHandler) {
        resolveAirCollision(FrameCollisionPlan.terrainOnly(), sprite, landingHandler, false);
    }

    public void resolveAirCollision(FrameCollisionPlan plan,
                                    AbstractPlayableSprite sprite,
                                    Consumer<AbstractPlayableSprite> landingHandler) {
        resolveAirCollision(plan, sprite, landingHandler, false);
    }

    /**
     * @param forceFloorCheck when true, floor collision in quadrants 0x40 and
     *     0xC0 runs even when ySpeed &lt; 0.  ROM equivalent: the
     *     {@code WindTunnel_flag} check at sonic3k.asm:24244/24299 bypasses
     *     the {@code tst.w y_vel} early return so floor terrain always
     *     constrains the player inside HCZ water tunnels.
     */
    public void resolveAirCollision(AbstractPlayableSprite sprite,
                                    Consumer<AbstractPlayableSprite> landingHandler,
                                    boolean forceFloorCheck) {
        resolveAirCollision(FrameCollisionPlan.terrainOnly(), sprite, landingHandler, forceFloorCheck);
    }

    public void resolveAirCollision(FrameCollisionPlan plan,
                                    AbstractPlayableSprite sprite,
                                    Consumer<AbstractPlayableSprite> landingHandler,
                                    boolean forceFloorCheck) {
        resolveAirCollision(plan, sprite, landingHandler, null, forceFloorCheck);
    }

    /**
     * Resolves airborne terrain collision and publishes the exact pair of floor
     * probes when that pair produces a landing.
     *
     * <p>S3K copies the shared {@code Primary_Angle}/{@code Secondary_Angle}
     * bytes into the player's {@code next_tilt}/{@code tilt} fields after the
     * movement dispatch. Callers that model those bytes can consume the probe
     * pair here; callers without that player-tail behavior use the legacy
     * overload.
     */
    public void resolveAirCollision(FrameCollisionPlan plan,
                                    AbstractPlayableSprite sprite,
                                    Consumer<AbstractPlayableSprite> landingHandler,
                                    Consumer<SensorResult[]> landingProbeHandler,
                                    boolean forceFloorCheck) {
        requireTerrainOnlyPlan(plan, "resolveAirCollision");
        publishTerrainAddressFraction(sprite);
        // SonicKnux_DoLevelCollision uses explicit world-space floor, ceiling,
        // and wall checks. The engine's sensor offsets otherwise rotate from a
        // stale grounded mode retained after leaving a loop or wall, causing an
        // airborne floor check to scan sideways.
        CollisionRules collisionRules = collisionRulesOrNull(sprite);
        if (collisionRules != null
                && collisionRules.air() != null
                && collisionRules.air().probesResetStaleGroundMode()) {
            sprite.setGroundMode(GroundMode.GROUND);
        }
        int quadrant = TrigLookupTable.calcMovementQuadrant(sprite.getXSpeed(), sprite.getYSpeed());
        switch (quadrant) {
            case 0x00 -> {
                doWallCheckBoth(sprite);
                SensorResult[] groundResult = floorProbes(sprite);
                publishAirFloorAngleRegisters(groundResult);
                doTerrainCollisionAir(sprite, groundResult, landingHandler, landingProbeHandler);
            }
            case 0x40 -> {
                boolean wallHit = doWallCheck(sprite, 0, true);
                if (wallHit) {
                    if (!airLeftWallHitContinuesIntoCeilingSeparation(sprite)) {
                        return;
                    }
                }
                SensorResult[] ceilingResult = ceilingProbes(sprite);
                applyPairedAngleWrites(ceilingResult);
                if (hasLeftwardAirRightWallFallback(sprite, ceilingResult)) {
                    // loc_12054/loc_154EE check the right wall and leave inertia unchanged.
                    checkOppositeWallAfterDeepCeiling(sprite);
                    return;
                }
                boolean ceilingHit = doCeilingCollisionInternal(sprite, ceilingResult);
                if (!ceilingHit && (forceFloorCheck || sprite.getYSpeed() >= 0)) {
                    // S3K Tails_DoLevelCollision skips sub_11FD6 entirely while
                    // rising unless WindTunnel_flag_P2 forces the floor check
                    // (sonic3k.asm:29040-29048). Do not publish angles from a
                    // helper the native dispatch never invoked.
                    SensorResult[] groundResult = floorProbes(sprite);
                    publishAirFloorAngleRegisters(groundResult);
                    doTerrainCollisionAirDirect(sprite, groundResult, landingHandler,
                            landingProbeHandler, forceFloorCheck);
                }
            }
            case 0x80 -> {
                doWallCheckBoth(sprite);
                SensorResult[] ceilingResult = ceilingProbes(sprite);
                applyPairedAngleWrites(ceilingResult);
                doCeilingCollision(sprite, ceilingResult);
            }
            case 0xC0 -> {
                if (doWallCheck(sprite, 1, true)) {
                    if (!airRightWallHitContinuesIntoCeilingSeparation(sprite)) {
                        return;
                    }
                }
                SensorResult[] ceilingResult = ceilingProbes(sprite);
                applyPairedAngleWrites(ceilingResult);
                boolean ceilingHit = doCeilingCollisionInternal(sprite, ceilingResult);
                if (!ceilingHit && (forceFloorCheck || sprite.getYSpeed() >= 0)) {
                    // Mirrored right-moving branch (sonic3k.asm:29135-29143).
                    SensorResult[] groundResult = floorProbes(sprite);
                    publishAirFloorAngleRegisters(groundResult);
                    doTerrainCollisionAirDirect(sprite, groundResult, landingHandler,
                            landingProbeHandler, forceFloorCheck);
                }
            }
            default -> {
            }
        }
    }

    private void applyPairedAngleWrites(SensorResult[] results) {
        if (results == null || results.length < 2) {
            return;
        }
        // Sonic_CheckFloor/Ceiling probes right into Primary_Angle first, then
        // left into Secondary_Angle (S3K sonic3k.asm:19875-19917).
        applyPrimaryAngleWrites(results[1]);
        applySecondaryAngleWrites(results[0]);
    }

    private void applyPrimaryAngleWrites(SensorResult result) {
        primaryAngleOutput = applyNativeAngleWrites(primaryAngleOutput, result);
    }

    private void applySecondaryAngleWrites(SensorResult result) {
        secondaryAngleOutput = applyNativeAngleWrites(secondaryAngleOutput, result);
    }

    private static int applyNativeAngleWrites(int incomingAngle, SensorResult result) {
        if (result == null) {
            return incomingAngle;
        }
        int postForeground = incomingAngle & 0xFF;
        if (result.foregroundAngleWritten()) {
            postForeground = result.foregroundAngle() & 0xFF;
        }
        int output = postForeground;
        if (result.backgroundScanExecuted()) {
            if (result.backgroundAngleWritten()) {
                output = result.backgroundAngle() & 0xFF;
            }
            if (result.restoreForegroundAngleState()) {
                output = postForeground;
            }
        }
        return output;
    }

    private static void requireTerrainOnlyPlan(FrameCollisionPlan plan, String operation) {
        FrameCollisionPlan effectivePlan = Objects.requireNonNull(plan, "plan");
        if (!effectivePlan.runsTerrainProbes()
                || effectivePlan.runsPostResolutionGroundMode()) {
            throw new IllegalArgumentException(operation + " requires a terrain-only FrameCollisionPlan");
        }
    }

    private boolean airRightWallHitContinuesIntoCeilingSeparation(AbstractPlayableSprite sprite) {
        CollisionRules rules = collisionRulesOrNull(sprite);
        return rules != null
                && rules.air() != null
                && rules.air().rightWallHitContinuesIntoCeilingSeparation();
    }

    private boolean airLeftWallHitContinuesIntoCeilingSeparation(AbstractPlayableSprite sprite) {
        CollisionRules rules = collisionRulesOrNull(sprite);
        return rules != null
                && rules.air() != null
                && rules.air().leftWallHitContinuesIntoCeilingSeparation();
    }

    /**
     * Air terrain landing with the speed-dependent threshold check.
     * ROM: only quadrant 0x00 applies this threshold (sonic.asm / s2.asm).
     * Quadrants 0x40 and 0xC0 use {@link #doTerrainCollisionAirDirect} instead.
     */
    private void doTerrainCollisionAir(AbstractPlayableSprite sprite,
                                       SensorResult[] results,
                                       Consumer<AbstractPlayableSprite> landingHandler) {
        doTerrainCollisionAir(sprite, results, landingHandler, null);
    }

    private void doTerrainCollisionAir(AbstractPlayableSprite sprite,
                                       SensorResult[] results,
                                       Consumer<AbstractPlayableSprite> landingHandler,
                                       Consumer<SensorResult[]> landingProbeHandler) {
        if (sprite.getYSpeed() < 0) {
            return;
        }

        SensorResult lowestResult = findLowestSensorResult(results);
        if (lowestResult == null) {
            return;
        }
        boolean zeroDistanceLanding = shouldTreatZeroDistanceAsGround(sprite, lowestResult);
        if (lowestResult.distance() > 0 || (lowestResult.distance() == 0 && !zeroDistanceLanding)) {
            return;
        }

        short ySpeedPixels = (short) (sprite.getYSpeed() >> 8);
        short threshold = (short) (-(ySpeedPixels + 8));
        boolean canLand = (results[0] != null && results[0].distance() >= threshold)
                || (results[1] != null && results[1].distance() >= threshold);

        if (canLand) {
            publishLandingProbes(results, landingProbeHandler);
            landOnFloor(sprite, lowestResult, landingHandler);
        }
    }

    /**
     * Air terrain landing WITHOUT the speed-dependent threshold check.
     * ROM: quadrants 0x40 and 0xC0 skip the threshold — they land whenever
     * d1 < 0 (floor detected above Sonic's foot sensors).
     *
     * @param forceFloorCheck when true, bypasses the {@code ySpeed < 0} early
     *     return.  ROM: {@code WindTunnel_flag} at sonic3k.asm:24244/24299
     *     gates this — when set, the floor check runs regardless of y velocity
     *     direction, keeping the player constrained inside HCZ water tunnels.
     */
    private void doTerrainCollisionAirDirect(AbstractPlayableSprite sprite,
                                              SensorResult[] results,
                                              Consumer<AbstractPlayableSprite> landingHandler,
                                              boolean forceFloorCheck) {
        doTerrainCollisionAirDirect(sprite, results, landingHandler, null, forceFloorCheck);
    }

    private void doTerrainCollisionAirDirect(AbstractPlayableSprite sprite,
                                              SensorResult[] results,
                                              Consumer<AbstractPlayableSprite> landingHandler,
                                              Consumer<SensorResult[]> landingProbeHandler,
                                              boolean forceFloorCheck) {
        // ROM: tst.b (WindTunnel_flag).w / bne.s loc_12148
        //      tst.w y_vel(a0) / bmi.s locret_12170
        if (!forceFloorCheck && sprite.getYSpeed() < 0) {
            return;
        }

        SensorResult lowestResult = findLowestSensorResult(results);
        if (lowestResult == null) {
            return;
        }
        boolean zeroDistanceLanding = shouldTreatZeroDistanceAsGround(sprite, lowestResult);
        if (lowestResult.distance() > 0 || (lowestResult.distance() == 0 && !zeroDistanceLanding)) {
            return;
        }

        // No threshold check — land immediately if any floor found (d1 < 0).
        publishLandingProbes(results, landingProbeHandler);
        landOnFloor(sprite, lowestResult, landingHandler);
    }

    private static void publishLandingProbes(SensorResult[] results,
                                             Consumer<SensorResult[]> landingProbeHandler) {
        if (landingProbeHandler != null) {
            landingProbeHandler.accept(results);
        }
    }

    private boolean shouldTreatZeroDistanceAsGround(AbstractPlayableSprite sprite, SensorResult support) {
        if (support == null || support.distance() != 0) {
            return false;
        }
        com.openggf.level.LevelManager levelManager = sprite.currentLevelManagerIfAvailable();
        if (levelManager == null) {
            return false;
        }
        com.openggf.game.ZoneFeatureProvider zoneFeatures = levelManager.getZoneFeatureProvider();
        return zoneFeatures != null
                && zoneFeatures.shouldTreatZeroDistanceAirLandingAsGround(sprite, support);
    }

    /** Shared landing logic: snap to floor surface, set angle, invoke landing handler. */
    private void landOnFloor(AbstractPlayableSprite sprite, SensorResult result,
                             Consumer<AbstractPlayableSprite> landingHandler) {
        moveForSensorResult(sprite, result);
        // loc_11F6E: move.b d3,angle(a0), where d3 is sub_11FD6's mirrored angle.
        // A flagged angle resolves to flat either way: flat is $00 upright, and the
        // mirror of a flat ceiling is also $00.
        if ((result.angle() & 0x01) != 0) {
            sprite.setAngle((byte) 0x00);
        } else {
            sprite.setAngle((byte) surfaceAngle(sprite, result));
        }
        com.openggf.game.mutators.PlayableAudioEvents.landed(sprite);
        landingHandler.accept(sprite);
        updateGroundMode(sprite);
    }

    private void doCeilingCollision(AbstractPlayableSprite sprite, SensorResult[] results) {
        SensorResult lowestResult = findLowestSensorResult(results);
        if (lowestResult == null || lowestResult.distance() >= 0) {
            return;
        }
        moveForSensorResult(sprite, lowestResult);

        // loc_120C2 (sonic3k.asm:24286-24298) takes sub_11FEE's mirrored d3 for the
        // landing test, the angle write and the ground_vel sign test below, so all
        // three read the mirrored value while the flag is set.
        int ceilingAngle = surfaceAngle(sprite, lowestResult);
        boolean canLandOnCeiling = ((ceilingAngle + 0x20) & 0x40) != 0;

        if (canLandOnCeiling) {
            // ROM Sonic_FloorUp.angledceiling (s1disasm/_incObj/01 Sonic.asm:1720-1731;
            // S2 loc_1B02C s2.asm:38048-38057; S3K loc_120EA sonic3k.asm:24298-24304):
            // when an in-air player lands on an angled ceiling, the in-air status bit
            // is cleared (Sonic_ResetOnFloor) and inertia is set from y_vel (negated
            // for ascending slopes). resetWallCeilingLandingState() clears the in-air
            // flag below — which, for a hurt player, also clears the hurt routine
            // (AbstractPlayableSprite.setAir).
            boolean wasHurt = sprite.isHurt();
            int savedDoubleJumpFlag = sprite.getDoubleJumpFlag();
            if ((lowestResult.angle() & 0x01) != 0) {
                sprite.setAngle((byte) 0x80);
            } else {
                sprite.setAngle((byte) ceilingAngle);
            }
            updateGroundMode(sprite);
            resetWallCeilingLandingState(sprite, ceilingAngle);
            com.openggf.game.mutators.PlayableAudioEvents.landed(sprite);
            if (wasHurt) {
                // ROM Sonic_HurtStop (s1disasm/_incObj/01 Sonic.asm:1918-1923; S2
                // s2.asm:38216-38221; S3K sub_12318 sonic3k.asm:24532-24536): after
                // Sonic_Floor/DoLevelCollision returns, the hurt routine re-checks
                // Status_InAir; since this angled-ceiling land cleared it, the routine
                // zeroes y_vel/x_vel/inertia (ground_vel) before reverting to control.
                // The angledceiling inertia=y_vel assignment is therefore overwritten
                // with 0. Identical in all three games — core hurt recovery, not a
                // per-game divergence. Without this the engine left ground_vel = the
                // converted hurt knockback velocity (SYZ1 f4430: inertia +0x370).
                sprite.setYSpeed((short) 0);
                sprite.setXSpeed((short) 0);
                sprite.setGSpeed((short) 0);
            } else {
                // Player_HitCeilingAndWalls reaches the same
                // Player_TouchFloor_Check_Spindash tail as an ordinary floor
                // landing. In S3K that tail can immediately re-launch Sonic
                // through BubbleShield_Bounce before ground_vel samples the
                // resulting y_vel (sonic3k.asm:24288-24304,24365-24466).
                sprite.applyPostObjectLandingAbilities(savedDoubleJumpFlag);
                short gSpeed = sprite.getYSpeed();
                if ((ceilingAngle & 0x80) != 0) {
                    gSpeed = (short) -gSpeed;
                }
                sprite.setGSpeed(gSpeed);
            }
            updateGroundMode(sprite);
        } else {
            sprite.setYSpeed((short) 0);
        }
    }

    private void resetWallCeilingLandingState(AbstractPlayableSprite sprite, int angle) {
        // Sonic_HitCeilingAndWalls branches to loc_1B02C (s2.asm:38039-38057);
        // Tails_HitCeilingAndWalls to loc_1CADC (s2.asm:40935-40953). Both
        // accepted angled-ceiling branches call their native ResetOnFloor.
        com.openggf.sprites.playable.PlayableNativeFloorReset.resetChain(sprite);
        PlayerAnimationRules animationRules = playerAnimationRulesOrNull(sprite);
        if (sprite.isObjectControlled()) {
            publishWalkOnAcceptedLanding(sprite, animationRules);
            sprite.setAir(false);
            return;
        }

        PlayerMovementRules rules = playerMovementRulesOrNull(sprite);
        boolean preservePinballRoll = rules != null && rules.landing().pinballLandingPreservesRoll();
        boolean preservePinballMode = rules != null && rules.landing().pinballLandingPreservesPinballMode();
        // Sonic CD Player_ResetOnSteepSlope leaves roll, radii, y and anim untouched
        // (scddisasm src/Level/_Objects/Sonic/Main.asm:2339-2345).
        boolean keepRollState = rules != null && rules.landing().ceilingSteepLandingKeepsRollState();
        if (!keepRollState && sprite.getRolling() && (!sprite.getPinballMode() || !preservePinballRoll)) {
            var module = sprite.currentGameModule();
            if (module != null && module.getPhysicsProvider() instanceof PlayerStageRoutines routines
                    && routines.clearRollingOnTerrainLanding(sprite)) {
                publishWalkOnRollClearedLanding(sprite);
            } else if (rules != null && rules.landing().landingRollClearUsesCurrentYRadiusDelta()) {
                int oldYRadius = sprite.getYRadius();
                int centreX = sprite.getCentreX();
                int centreY = sprite.getCentreY();
                boolean wallLanding = sprite.getGroundMode() == GroundMode.LEFTWALL
                        || sprite.getGroundMode() == GroundMode.RIGHTWALL;
                sprite.setRolling(false);
                if (wallLanding) {
                    // S3K Player_TouchFloor restores radii and adjusts y_pos only
                    // (docs/skdisasm/sonic3k.asm:24375-24403). Preserve engine centre X when
                    // leaving the narrower roll shape after updateGroundMode has selected a wall.
                    sprite.setCentreXPreserveSubpixel((short) centreX);
                }

                int delta = oldYRadius - sprite.getStandYRadius();
                if (((angle + 0x40) & 0x80) != 0) {
                    delta = -delta;
                }
                sprite.setCentreYPreserveSubpixel((short) (centreY + delta));
            } else {
                // S1/S2 Sonic_ResetOnFloor always clears rolling with a fixed
                // y_pos lift after restoring standing radii (s1 Obj01.asm
                // Sonic_ResetOnFloor, s2.asm:37781-37787), independent of the
                // wall/ceiling angle that led into the reset.
                int centreX = sprite.getCentreX();
                boolean wallLanding = sprite.getGroundMode() == GroundMode.LEFTWALL
                        || sprite.getGroundMode() == GroundMode.RIGHTWALL;
                sprite.setRolling(false);
                if (wallLanding) {
                    sprite.setCentreXPreserveSubpixel((short) centreX);
                }
                sprite.setY((short) (sprite.getY() - sprite.getRollHeightAdjustment()));
                // Sonic_ResetOnFloor's ball branch writes id_Walk before the y_pos
                // lift (s1disasm/_incObj/01 Sonic.asm:1858-1866). The assembled
                // FixBugs = 0 branch (sonic.asm:20) is the one modelled here: the
                // Walk store sits INSIDE `btst #2,obStatus`, so it fires exactly
                // when the ball flag was set and is skipped otherwise — which is
                // why a non-rolling S1 landing keeps its Spring/other animation.
                // (FixBugs = 1 hoists the same store above the btst, making it
                // unconditional; that is the S2/S3K Player_TouchFloor shape already
                // covered by publishWalkOnAcceptedLanding.) Without this the
                // angled ceiling/wall landing left the raw anim byte on Roll for
                // every game whose angledLandingPublishesWalk is false, so the
                // player DPLC kept requesting roll mapping frames after the
                // rolling flag had already been cleared.
                publishWalkOnRollClearedLanding(sprite);
            }
        }

        if (!(sprite.getRolling() && sprite.getPinballMode() && preservePinballMode)) {
            sprite.setPinballMode(false);
        }
        if (!keepRollState && !sprite.getPinballMode()) {
            publishWalkOnAcceptedLanding(sprite, animationRules);
        }
        sprite.setAir(false);
        sprite.setPushing(false);
        sprite.setRollingJump(false);
        sprite.setJumping(false);
        sprite.setFlipAngle(0);
        sprite.setFlipType(0);
        sprite.setFlipTurned(false);
        sprite.setFlipsRemaining(0);
        sprite.setLookDelayCounter((short) 0);
    }

    private void publishWalkOnAcceptedLanding(
            AbstractPlayableSprite sprite,
            PlayerAnimationRules animationRules) {
        if (!sprite.getSpindash()
                && animationRules != null
                && animationRules.angledLandingPublishesWalk()) {
            // Player_TouchFloor_Check_Spindash publishes Walk before clearing
            // the airborne state on every accepted S2/S3K terrain landing,
            // including the angled ceiling/wall path (s2.asm:38049-38052,
            // 38123-38127; sonic3k.asm:24298-24365). S1 can retain Spring.
            int walkAnimationId = sprite.resolveAnimationId(CanonicalAnimation.WALK);
            if (walkAnimationId >= 0) {
                sprite.setAnimationId(walkAnimationId);
            }
        }
    }

    /**
     * The Walk store inside {@code Sonic_ResetOnFloor}'s ball branch
     * (s1disasm/_incObj/01 Sonic.asm:1863-1865 under {@code FixBugs = 0};
     * s2.asm's {@code Sonic_ResetOnFloor_Part2} carries the same store). It runs
     * only where the rolling flag was actually cleared, which is the condition the
     * caller has already established, and it is independent of the
     * {@code angledLandingPublishesWalk} rule — that rule describes the FixBugs = 1 /
     * S3K shape where Walk is published on every accepted landing, rolling or not.
     */
    private void publishWalkOnRollClearedLanding(AbstractPlayableSprite sprite) {
        if (sprite.getSpindash()) {
            return;
        }
        int walkAnimationId = sprite.resolveAnimationId(CanonicalAnimation.WALK);
        if (walkAnimationId >= 0) {
            // Looking/crouching are engine-side projections of native anim writes,
            // not independent ROM status bits, so the explicit Walk store replaces
            // them here exactly as it does on the floor-landing owner.
            sprite.setLookingUp(false);
            sprite.setCrouching(false);
            sprite.setAnimationId(walkAnimationId);
        }
    }

    private void checkOppositeWallAfterDeepCeiling(AbstractPlayableSprite sprite) {
        Sensor[] pushSensors = sprite.getPushSensors();
        if (pushSensors == null) {
            return;
        }
        Sensor right = pushSensors[1];
        boolean wasActive = right.isActive();
        // The leftward dispatch leaves the right sensor inactive.
        // loc_12054 (sonic3k.asm:24232-24240) explicitly checks that wall.
        right.setActive(true);
        try {
            doWallCheck(sprite, 1, false);
        } finally {
            right.setActive(wasActive);
        }
    }

    private boolean hasLeftwardAirRightWallFallback(AbstractPlayableSprite sprite, SensorResult[] results) {
        SensorResult ceiling = findLowestSensorResult(results);
        if (ceiling == null || ceiling.distance() >= 0) {
            return false;
        }
        var host = sprite.currentGameModule();
        LeftwardAirCeilingPolicy policy = host == null ? null : host.getGameService(LeftwardAirCeilingPolicy.class);
        return policy != null && -ceiling.distance() >= policy.rightWallFallbackDepth();
    }

    private boolean doCeilingCollisionInternal(AbstractPlayableSprite sprite, SensorResult[] results) {
        SensorResult lowestResult = findLowestSensorResult(results);
        if (lowestResult == null || lowestResult.distance() >= 0) {
            return false;
        }

        moveForSensorResult(sprite, lowestResult);
        if (sprite.getYSpeed() < 0) {
            sprite.setYSpeed((short) 0);
        }
        return true;
    }

    private void doWallCheckBoth(AbstractPlayableSprite sprite) {
        Sensor[] pushSensors = sprite.getPushSensors();
        if (pushSensors == null) {
            return;
        }

        for (int i = 0; i < 2; i++) {
            SensorResult result = pushSensors[i].scan((short) 0, (short) 0);
            // CheckLeft/RightWallDist both target Primary_Angle. Publish before
            // collision response because one-sided air branches can return
            // immediately after this helper.
            applyPrimaryAngleWrites(result);

            if (result != null && result.distance() < 0) {
                moveForSensorResult(sprite, result);
                sprite.setXSpeed((short) 0);
            }
        }
    }

    private boolean doWallCheck(AbstractPlayableSprite sprite, int sensorIndex, boolean copyYSpeedToInertia) {
        Sensor[] pushSensors = sprite.getPushSensors();
        if (pushSensors == null) {
            return false;
        }

        SensorResult result = pushSensors[sensorIndex].scan((short) 0, (short) 0);
        applyPrimaryAngleWrites(result);
        if (result != null && result.distance() < 0) {
            moveForSensorResult(sprite, result);
            sprite.setXSpeed((short) 0);
            if (copyYSpeedToInertia) {
                sprite.setGSpeed(sprite.getYSpeed());
            }
            return true;
        }
        return false;
    }

    @Override
    public String key() {
        return "collision-system";
    }

    @Override
    public CollisionSystemSnapshot capture() {
        return new CollisionSystemSnapshot(primaryAngleOutput, secondaryAngleOutput);
    }

    @Override
    public void restore(CollisionSystemSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        primaryAngleOutput = snapshot.primaryAngleOutput() & 0xFF;
        secondaryAngleOutput = snapshot.secondaryAngleOutput() & 0xFF;
    }

    @Override
    public void resetForMissingSnapshot() {
        resetAngleOutputs();
    }

    private SensorResult selectSensorWithAngle(AbstractPlayableSprite sprite,
                                               SensorResult rightSensor,
                                               SensorResult leftSensor) {
        if (rightSensor == null && leftSensor == null) return null;
        if (rightSensor == null) {
            applyAngleFromSensor(sprite, leftSensor.angle());
            return leftSensor;
        }
        if (leftSensor == null) {
            applyAngleFromSensor(sprite, rightSensor.angle());
            return rightSensor;
        }
        SensorResult selected = NativeGroundSelection.select(sprite.getGroundMode(), rightSensor, leftSensor);
        if (selected != null) applyAngleFromSensor(sprite, selected.angle());
        return selected;
    }

    private void applyAngleFromSensor(AbstractPlayableSprite sprite, byte sensorAngle) {
        if ((sensorAngle & 0x01) != 0) {
            sprite.setAngle((byte) ((sprite.getAngle() + 0x20) & 0xC0));
            return;
        }

        PlayerMovementRules rules = playerMovementRulesOrNull(sprite);
        if (rules == null || rules.angleDiffCardinalSnap()) {
            int currentAngle = sprite.getAngle() & 0xFF;
            int newAngle = sensorAngle & 0xFF;
            int diff = Math.abs(newAngle - currentAngle);
            if (diff > 0x80) {
                diff = 0x100 - diff;
            }
            if (diff >= 0x20) {
                sprite.setAngle((byte) ((currentAngle + 0x20) & 0xC0));
                return;
            }
        }

        sprite.setAngle(sensorAngle);
    }

    private static CollisionRules collisionRulesOrNull(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return null;
        }
        GameRules rules = sprite.getGameRules();
        if (rules != null && rules.collision() != null) {
            return rules.collision();
        }
        return null;
    }

    private static PlayerMovementRules playerMovementRulesOrNull(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return null;
        }
        GameRules rules = sprite.getGameRules();
        if (rules != null && rules.playerMovement() != null) {
            return rules.playerMovement();
        }
        return null;
    }

    private static PlayerAnimationRules playerAnimationRulesOrNull(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return null;
        }
        GameRules rules = sprite.getGameRules();
        if (rules != null && rules.playerAnimation() != null) {
            return rules.playerAnimation();
        }
        return null;
    }

    private void updateGroundMode(AbstractPlayableSprite sprite) {
        // ROM dispatch (both S1 and S2):
        //   0x40 → WalkVertL (probes LEFT)  → LEFTWALL
        //   0x80 → WalkCeiling              → CEILING
        //   0xC0 → WalkVertR (probes RIGHT) → RIGHTWALL
        //   else → WalkSpeed (floor)         → GROUND
        int angle = sprite.getAngle() & 0xFF;
        int modeBits = anglePosQuadrant(angle);

        GroundMode newMode = switch (modeBits) {
            case 0x00 -> GroundMode.GROUND;
            case 0x40 -> GroundMode.LEFTWALL;
            case 0x80 -> GroundMode.CEILING;
            default -> GroundMode.RIGHTWALL;
        };

        if (newMode != sprite.getGroundMode()) {
            sprite.setGroundMode(newMode);
        }
    }

    /**
     * ROM-accurate ground mode quadrant from Sonic_AnglePos.
     *
     * <p>Both S1 (Sonic AnglePos.asm:8-42) and S2 (s2.asm:42572-42591) use identical logic
     * with asymmetric rounding at exact boundary angles 0x20 and 0xA0, where the simplified
     * {@code (angle + 0x20) & 0xC0} gives wrong results:
     * <ul>
     *   <li>Angle 0x20: simplified → 0x40 (LEFTWALL), ROM → 0x00 (GROUND)</li>
     *   <li>Angle 0xA0: simplified → 0xC0 (RIGHTWALL), ROM → 0x80 (CEILING)</li>
     * </ul>
     *
     * <p>The ROM reloads the raw angle and branches on the sign of (angle + 0x20):
     * <ul>
     *   <li>Positive path (bit 7 clear): adds 0x1F (rounds boundary toward previous quadrant)</li>
     *   <li>Negative path (bit 7 set): subtracts 1 for angles ≥ 0x80, then adds 0x20</li>
     * </ul>
     *
     * <p><b>Note:</b> Used for both Sonic_AnglePos ground mode dispatch AND the probe
     * direction in Sonic_WalkSpeed / CalcRoomInFront. The velocity adjustment direction
     * at the call site (loc_1300C) uses the simple {@code (angle + 0x20) & 0xC0} separately.
     *
     * @param angle raw sprite angle (0x00-0xFF)
     * @return quadrant bits: 0x00 (GROUND), 0x40 (LEFTWALL), 0x80 (CEILING), 0xC0 (RIGHTWALL)
     */
    static int anglePosQuadrant(int angle) {
        angle &= 0xFF;
        int check = (angle + 0x20) & 0xFF;
        if ((check & 0x80) != 0) {
            // Negative path: (angle + 0x20) has bit 7 set
            int d0 = angle;
            if ((angle & 0x80) != 0) {
                d0 = (d0 - 1) & 0xFF;
            }
            return (d0 + 0x20) & 0xC0;
        } else {
            // Positive path: (angle + 0x20) has bit 7 clear
            int d0 = angle;
            if ((angle & 0x80) != 0) {
                d0 = (d0 + 1) & 0xFF;
            }
            return (d0 + 0x1F) & 0xC0;
        }
    }

    /** ROM: {@code tst.b (Reverse_gravity_flag).w} ($FFFFF7C6). */
    private static boolean isReverseGravity(AbstractPlayableSprite sprite) {
        var gameState = sprite == null ? null : sprite.currentGameStateOrNull();
        return gameState != null && gameState.isReverseGravityActive();
    }

    /**
     * {@code sub_11FD6} (sonic3k.asm:24167-24177): the wrapper every "check the floor"
     * site in the airborne collision routine calls. With {@code Reverse_gravity_flag}
     * set it runs {@code Sonic_CheckCeiling} instead — ten callers across the three
     * characters' {@code DoLevelCollision} routines.
     *
     * <p>The push-out sign needs no separate negation here. The ROM carries it as a
     * {@code neg.w d1} at each of the five call sites ({@code loc_11F6E},
     * {@code Player_HitCeiling}, {@code loc_120C2}, {@code loc_1211A},
     * {@code loc_12148}); the engine carries it in the probe's {@link Direction}, which
     * {@code moveForSensorResult} turns into the matching {@code shiftY}. Swapping the
     * sensor arrays therefore reproduces all five, in both gravities.
     */
    private SensorResult[] floorProbes(AbstractPlayableSprite sprite) {
        return isReverseGravity(sprite)
                ? terrainProbes(sprite, floorProbeSensors(sprite), "ceiling")
                : terrainProbes(sprite, floorProbeSensors(sprite), "ground");
    }

    /** {@code sub_11FEE} (sonic3k.asm:24181-24191): the opposite wrapper, nine callers. */
    private SensorResult[] ceilingProbes(AbstractPlayableSprite sprite) {
        return isReverseGravity(sprite)
                ? terrainProbes(sprite, ceilingProbeSensors(sprite), "ground")
                : terrainProbes(sprite, ceilingProbeSensors(sprite), "ceiling");
    }

    /**
     * Which sensor array {@code sub_11FD6} scans. Package-private rather than private
     * so the reverse-gravity seam test can assert the selection itself; it is the
     * production selector, not a test-only copy.
     */
    Sensor[] floorProbeSensors(AbstractPlayableSprite sprite) {
        return isReverseGravity(sprite) ? sprite.getCeilingSensors() : sprite.getGroundSensors();
    }

    /** Which sensor array {@code sub_11FEE} scans. */
    Sensor[] ceilingProbeSensors(AbstractPlayableSprite sprite) {
        return isReverseGravity(sprite) ? sprite.getGroundSensors() : sprite.getCeilingSensors();
    }

    /**
     * The angle {@code sub_11FD6}/{@code sub_11FEE} hand back in {@code d3}, mirrored
     * about the vertical when the flag is set.
     *
     * <p>Only {@code d3} is mirrored. {@code FindFloor} has already written the raw
     * angle to the shared {@code Primary_Angle}/{@code Secondary_Angle} bytes before the
     * wrapper's {@code addi.b #$40 / neg.b / subi.b #$40} runs, and it is those raw
     * registers that the character control tail copies into {@code next_tilt}/{@code tilt}.
     * So the published angle registers stay unmirrored and only {@code angle(a0)} gets
     * this value.
     */
    private static int surfaceAngle(AbstractPlayableSprite sprite, SensorResult result) {
        int angle = result.angle() & 0xFF;
        return isReverseGravity(sprite) ? ReverseGravity.mirrorAngle(angle) : angle;
    }

    private SensorResult findLowestSensorResult(SensorResult[] results) {
        SensorResult lowest = null;
        for (SensorResult result : results) {
            if (result != null && (lowest == null || result.distance() < lowest.distance())) {
                lowest = result;
            }
        }
        return lowest;
    }

    private void moveForSensorResult(AbstractPlayableSprite sprite, SensorResult result) {
        // ROM-accurate: collision adjustment uses add.w/sub.w on pixel position,
        // preserving subpixel fraction. Using shiftX/shiftY instead of setX/setY
        // to avoid zeroing accumulated subpixels.
        byte distance = result.distance();
        switch (result.direction()) {
            case UP -> sprite.shiftY(-distance);
            case DOWN -> sprite.shiftY(distance);
            case LEFT -> sprite.shiftX(-distance);
            case RIGHT -> sprite.shiftX(distance);
        }
    }

    static record CalcRoomInFrontProbe(int mode,
                                       int rotatedAngle,
                                       Direction globalDirection,
                                       short offsetX,
                                       short offsetY,
                                       short dynamicYOffset) {
    }

    static record CalcRoomOverHeadProbe(Direction globalDirection,
                                        int worldOffsetX,
                                        int worldOffsetY,
                                        int dx,
                                        int dy,
                                        int solidityBit) {
    }

}
