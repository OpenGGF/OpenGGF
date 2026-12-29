package com.openggf.sprites.playable;

import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GroundMode;
import com.openggf.level.LevelManager;
import com.openggf.physics.Direction;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;

/**
 * Sonic-specific respawn strategy: walks or spindashes in from the nearest floor
 * at the screen edge, opposite to the leader's movement direction.
 * <p>
 * If the leader is moving fast (above {@link #SPINDASH_SPEED_THRESHOLD}), Sonic
 * enters in a rolling state at spindash speed. Otherwise, he walks in at a moderate pace.
 * <p>
 * Engine extension with no ROM counterpart (the originals have no walking CPU
 * partner): when the walk-in finds no clear terrain floor on
 * {@link #JUMP_IN_AFTER_FAILED_FLOOR_PROBES} consecutive attempts, the sidekick
 * jumps in instead. It rises from below the screen in its rolling animation,
 * with the jump sound, on an arc that peaks above the leader, then falls under
 * normal physics and takes up following when it lands on terrain or on a solid
 * object. It takes no damage until then. If it falls out again it returns to
 * the spawn wait and the probe count starts over, which also rate-limits the
 * jump sound. See "Multi-Sidekick Daisy Chain" in
 * {@code docs/status/known-discrepancies.md}.
 */
public class SonicRespawnStrategy implements SidekickRespawnStrategy {

    /** Maximum floor search in either direction from the leader. */
    private static final int FLOOR_SEARCH_DEPTH = 128;

    // Player_AnglePos (sonic3k.asm:18840-18866) accepts up to 14 pixels of
    // upward correction. Use that limit on each side of the centre sample.
    private static final int MAX_FOOT_OFFSET = 14;

    /** Horizontal distance to scan inward when the first edge floor is embedded in terrain. */
    private static final int SPAWN_CLEARANCE_SEARCH_WIDTH = 96;

    /** Step size for horizontal clearance search. */
    private static final int SPAWN_CLEARANCE_STEP = 8;

    /** Leader ground speed threshold for spindash vs walk entry (subpixels). */
    private static final int SPINDASH_SPEED_THRESHOLD = 0x600;

    /** Initial rolling ground speed when entering via spindash (subpixels). */
    private static final int SPINDASH_RELEASE_SPEED = 0x800;

    /** Initial walking ground speed (subpixels). */
    private static final int WALK_ENTRY_SPEED = 0x200;

    /** Extra ground speed used to close distance on a moving leader. */
    private static final int CATCH_UP_SPEED_MARGIN = 0x200;

    /** Distance in pixels at which the sidekick is considered close enough to the leader. */
    private static final int APPROACH_COMPLETE_THRESHOLD = 32;

    /**
     * Consecutive walk-in attempts without a clear terrain floor before the
     * jump-in fallback. The spawn wait retries every 64 frames, so the third
     * failure comes at least 128 frames after the first.
     */
    static final int JUMP_IN_AFTER_FAILED_FLOOR_PROBES = 3;

    /** Horizontal distance behind the leader at which the jump-in starts. */
    private static final int JUMP_IN_START_X_OFFSET = 96;

    /** Distance below the bottom of the screen at which the jump-in starts. */
    private static final int JUMP_IN_START_BELOW_SCREEN = 32;

    /** Height of the arc's peak above the leader's centre. */
    private static final int JUMP_IN_APEX_CLEARANCE = 48;

    /** Smallest rise, so a leader at the bottom of the screen still gets an arc. */
    private static final int JUMP_IN_MIN_RISE = 64;

    /** Gravity for the scripted rise (subpixels per frame); the players' normal air gravity. */
    private static final int JUMP_IN_GRAVITY = 0x38;

    /** Horizontal speed limit while rising (subpixels). */
    private static final int JUMP_IN_MAX_RISE_X_SPEED = 0x600;

    /** Horizontal speed limit while falling toward the leader (subpixels). */
    private static final int JUMP_IN_MAX_FALL_X_SPEED = 0x300;

    /** Distance below the bottom of the screen at which a falling jump-in gives up. */
    private static final int JUMP_IN_FALL_OUT_MARGIN = 32;

    private enum JumpInPhase { NONE, RISING, FALLING }

    private final SidekickCpuController controller;
    private final int rollAnimId;

    private int failedFloorProbes;
    private JumpInPhase jumpInPhase = JumpInPhase.NONE;
    /** 8.8 fixed-point centre position and speed for the scripted rise. */
    private int jumpInX;
    private int jumpInY;
    private int jumpInYSpeed;
    private int jumpInRiseFramesLeft;

    public SonicRespawnStrategy(SidekickCpuController controller) {
        this.controller = controller;
        this.rollAnimId = controller != null
                ? controller.resolveAnimationId(CanonicalAnimation.ROLL)
                : -1;
    }

    @Override
    public boolean beginApproach(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
        jumpInPhase = JumpInPhase.NONE;
        Camera camera = sidekick.currentCamera();
        if (camera == null) {
            return false;
        }
        LevelManager levelManager = sidekick.currentLevelManager();
        if (levelManager == null || levelManager.getCurrentLevel() == null) {
            return false;
        }

        // Probe where movement can actually put us. A locked arena can be much
        // narrower than the viewport. Clamping X after probing can put the
        // partner on a different step with the old step's Y.
        // Use the shared strict play area even when run-off is permitted
        // Sonic_LevelBound (s2.asm:37233-37251), Player_LevelBound (sonic3k.asm:23207-23221).
        int left = controller.getMinXBound(camera.getMinX()) + 0x10;
        int right = controller.getMaxXBound(camera.getMaxX()) + 0x128;
        boolean fromRight = leader.getXSpeed() < 0;
        int edgeX = fromRight ? camera.getX() + camera.getWidth() + 32 : camera.getX() - 32;
        SpawnPlacement placement = left > right ? null : findClearFloorPlacement(sidekick,
                Math.clamp(edgeX, left, right), leader.getCentreY(), fromRight ? -1 : 1, left, right);
        if (placement == null) {
            // No clear ground found. Stay in SPAWNING until the walk-in has had
            // its chances, then jump in instead.
            failedFloorProbes++;
            if (failedFloorProbes < JUMP_IN_AFTER_FAILED_FLOOR_PROBES) {
                return false;
            }
            failedFloorProbes = 0;
            beginJumpIn(sidekick, leader, camera);
            return true;
        }
        failedFloorProbes = 0;

        // Place sidekick on the floor at the screen edge, or the nearest inward
        // floor position whose body probes are clear of all-sides terrain.
        int speedReference = entrySpeedReference(leader);
        sidekick.setGroundMode(GroundMode.GROUND);
        sidekick.setAngle((byte) 0);
        sidekick.setRolling(speedReference > SPINDASH_SPEED_THRESHOLD);
        sidekick.setCentreX((short) placement.centreX());
        sidekick.setCentreY((short) (placement.floorY() - sidekick.getYRadius()));
        sidekick.setOnObject(false);
        sidekick.setPushing(false);

        // Reset state flags
        sidekick.setAir(false);
        sidekick.setDead(false);
        sidekick.setHurt(false);
        sidekick.clearDrowningDeathState();
        sidekick.setSpindash(false);
        sidekick.setSpindashCounter((short) 0);
        sidekick.setObjectMappingFrameControl(false);

        // Let normal physics drive movement
        sidekick.setControlLocked(false);
        ObjectControlState.none().applyTo(sidekick);
        sidekick.setForcedAnimationId(-1);

        // Face toward the leader
        boolean leaderIsRight = leader.getCentreX() >= placement.centreX();
        sidekick.setDirection(leaderIsRight ? Direction.RIGHT : Direction.LEFT);

        int minimumSpeed = sidekick.getRolling() ? SPINDASH_RELEASE_SPEED : WALK_ENTRY_SPEED;
        sidekick.setGSpeed(entrySpeedTowardLeader(speedReference, leaderIsRight, minimumSpeed));

        // gSpeed drives ground movement; clear axis speeds
        sidekick.setXSpeed((short) 0);
        sidekick.setYSpeed((short) 0);

        return true;
    }

    private void beginJumpIn(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader, Camera camera) {
        // Enter from behind the leader, as the walk-in does.
        int side = leader.getXSpeed() < 0 ? 1 : -1;
        int startX = leader.getCentreX() + side * JUMP_IN_START_X_OFFSET;
        int startY = camera.getY() + camera.getHeight() + JUMP_IN_START_BELOW_SCREEN;
        int rise = Math.max(JUMP_IN_MIN_RISE, startY - (leader.getCentreY() - JUMP_IN_APEX_CLEARANCE));
        // v^2 = 2gh, with h converted to subpixels.
        int launchSpeed = (int) Math.ceil(Math.sqrt(2.0 * JUMP_IN_GRAVITY * rise * 256));

        jumpInPhase = JumpInPhase.RISING;
        jumpInX = startX << 8;
        jumpInY = startY << 8;
        jumpInYSpeed = -launchSpeed;
        jumpInRiseFramesLeft = (launchSpeed + JUMP_IN_GRAVITY - 1) / JUMP_IN_GRAVITY;

        sidekick.setDead(false);
        sidekick.setHurt(false);
        sidekick.clearDrowningDeathState();
        sidekick.setSpindash(false);
        sidekick.setSpindashCounter((short) 0);
        sidekick.setObjectMappingFrameControl(false);
        sidekick.setOnObject(false);
        sidekick.setPushing(false);
        sidekick.setAir(true);
        sidekick.setRolling(true);
        sidekick.setDirection(side < 0 ? Direction.RIGHT : Direction.LEFT);
        sidekick.setCentreX((short) startX);
        sidekick.setCentreY((short) startY);
        sidekick.setXSpeed((short) 0);
        sidekick.setYSpeed((short) jumpInYSpeed);
        sidekick.setGSpeed((short) 0);
        holdScriptedRise(sidekick);

        PlayerAbilityAudio.play(sidekick, GameSound.JUMP);
    }

    /** The rise is positioned by this strategy: no physics, no collision, no touch responses. */
    private void holdScriptedRise(AbstractPlayableSprite sidekick) {
        sidekick.setControlLocked(true);
        ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
        sidekick.setForcedAnimationId(rollAnimId);
    }

    private boolean updateJumpIn(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
        controller.setApproachInput(0, false, false);
        if (jumpInPhase == JumpInPhase.RISING) {
            holdScriptedRise(sidekick);
            // Steer to be over the leader at the top of the arc.
            int dx = leader.getCentreX() - (jumpInX >> 8);
            int xSpeed = clamp((dx << 8) / Math.max(1, jumpInRiseFramesLeft), JUMP_IN_MAX_RISE_X_SPEED);
            jumpInX += xSpeed;
            jumpInY += jumpInYSpeed;
            jumpInYSpeed += JUMP_IN_GRAVITY;
            jumpInRiseFramesLeft--;
            sidekick.setCentreX((short) (jumpInX >> 8));
            sidekick.setCentreY((short) (jumpInY >> 8));
            sidekick.setXSpeed((short) xSpeed);
            sidekick.setYSpeed((short) Math.min(jumpInYSpeed, 0));
            if (dx != 0) {
                sidekick.setDirection(dx > 0 ? Direction.RIGHT : Direction.LEFT);
            }
            if (jumpInYSpeed >= 0) {
                // Top of the arc: hand over to normal physics so the fall can
                // land on terrain or on a solid object.
                jumpInPhase = JumpInPhase.FALLING;
                SidekickCpuController.inheritRespawnPlane(sidekick, leader);
                sidekick.setControlLocked(false);
                ObjectControlState.none().applyTo(sidekick);
                sidekick.setForcedAnimationId(-1);
                sidekick.setAir(true);
            }
            return false;
        }

        if (!sidekick.getAir()) {
            jumpInPhase = JumpInPhase.NONE;
            return true;
        }
        Camera camera = sidekick.currentCamera();
        if (camera != null
                && sidekick.getCentreY() > camera.getY() + camera.getHeight() + JUMP_IN_FALL_OUT_MARGIN) {
            // Nothing to land on. Wait off screen and try again later.
            jumpInPhase = JumpInPhase.NONE;
            controller.returnFailedJumpInToSpawning();
            return false;
        }
        int dx = leader.getCentreX() - sidekick.getCentreX();
        sidekick.setXSpeed((short) clamp(dx << 5, JUMP_IN_MAX_FALL_X_SPEED));
        return false;
    }

    private static int clamp(int value, int limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    /** True from the jump sound until the sidekick lands or falls out. */
    boolean isJumpingIn() {
        return jumpInPhase != JumpInPhase.NONE;
    }

    /** The controller has taken the sidekick out of the approach (for example at the level's bottom edge). */
    void cancelJumpIn() {
        jumpInPhase = JumpInPhase.NONE;
    }

    /**
     * Mutable entry state for rewind. The strategy object is structural
     * controller wiring, so its attempt count and scripted arc travel in the
     * sidekick's engine rewind payload.
     */
    record RewindState(int failedFloorProbes, JumpInPhase jumpInPhase, int jumpInX, int jumpInY,
                       int jumpInYSpeed, int jumpInRiseFramesLeft)
            implements PlayableEngineRewindExtra.RespawnEntryState {}

    /** Null while the strategy holds its initial state. */
    RewindState captureEntryRewindState() {
        if (failedFloorProbes == 0 && jumpInPhase == JumpInPhase.NONE) {
            return null;
        }
        return new RewindState(failedFloorProbes, jumpInPhase, jumpInX, jumpInY,
                jumpInYSpeed, jumpInRiseFramesLeft);
    }

    /** Null restores the initial state. */
    void restoreEntryRewindState(RewindState state) {
        failedFloorProbes = state != null ? state.failedFloorProbes() : 0;
        jumpInPhase = state != null ? state.jumpInPhase() : JumpInPhase.NONE;
        jumpInX = state != null ? state.jumpInX() : 0;
        jumpInY = state != null ? state.jumpInY() : 0;
        jumpInYSpeed = state != null ? state.jumpInYSpeed() : 0;
        jumpInRiseFramesLeft = state != null ? state.jumpInRiseFramesLeft() : 0;
    }

    private SpawnPlacement findClearFloorPlacement(AbstractPlayableSprite sidekick, int edgeX,
                                                   int probeY, int direction, int left, int right) {
        for (int offset = 0; offset <= SPAWN_CLEARANCE_SEARCH_WIDTH; offset += SPAWN_CLEARANCE_STEP) {
            int x = edgeX + offset * direction;
            if (x < left || x > right) {
                break;
            }
            Integer floorY = findFloorY(sidekick, x, probeY);
            if (floorY != null && isWallClearForSpawn(sidekick, x, floorY - sidekick.getStandYRadius())) {
                return new SpawnPlacement(x, floorY);
            }
        }
        return null;
    }

    private static Integer findFloorY(AbstractPlayableSprite sidekick, int x, int probeY) {
        // FindFloor only sees neighbouring tiles. A hit from inside a stack
        // can describe an internal seam. Look above as well as below and
        // require an exposed surface with space for the standing partner.
        for (int offset = 0; offset <= FLOOR_SEARCH_DEPTH; offset += 16) {
            Integer floor = exposedFloor(sidekick, x, probeY + offset);
            if (floor == null && offset != 0) {
                floor = exposedFloor(sidekick, x, probeY - offset);
            }
            if (floor != null) {
                return floor;
            }
        }
        return null;
    }

    private static Integer exposedFloor(AbstractPlayableSprite sidekick, int x, int y) {
        TerrainCheckResult hit = floorAt(sidekick, x, y);
        if (!hit.foundSurface() || hit.distance() < 0) {
            return null;
        }
        int floorY = y + hit.distance();
        int radius = sidekick.getStandXRadius();
        int left = floorAt(sidekick, x - radius, floorY).distance();
        int right = floorAt(sidekick, x + radius, floorY).distance();
        if (Math.abs(left) > MAX_FOOT_OFFSET || Math.abs(right) > MAX_FOOT_OFFSET) {
            return null;
        }

        // Ground attachment takes the higher foot. Keep the centre clear
        // too, and check each column against its own exposed surface.
        int feetY = floorY + Math.min(0, Math.min(left, right));
        int headY = feetY - 2 * sidekick.getStandYRadius();
        if (!clearColumn(sidekick, x, headY, floorY)
                || !clearColumn(sidekick, x - radius, headY, floorY + left)
                || !clearColumn(sidekick, x + radius, headY, floorY + right)) {
            return null;
        }
        return feetY;
    }

    private static boolean clearColumn(AbstractPlayableSprite sidekick, int x, int headY, int floorY) {
        // A floor hit alone does not exclude an overhang solid only from below.
        if (floorAt(sidekick, x, floorY).distance() != 0
                || ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(x, headY, 0,
                        sidekick.getLrbSolidBit(), sidekick.getTopSolidBit() != 0x0C).hasCollision()) {
            return false;
        }
        // Check the bottom of every tile row crossed by the body.
        for (int y = (floorY & ~15) - 1; y >= headY; y -= 16) {
            if (floorAt(sidekick, x, y).hasCollision()) {
                return false;
            }
        }
        return true;
    }

    private static TerrainCheckResult floorAt(AbstractPlayableSprite sidekick, int x, int y) {
        int bit = sidekick.getTopSolidBit();
        return ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(x, y, bit, bit != 0x0C);
    }

    private static boolean isWallClearForSpawn(AbstractPlayableSprite sidekick, int centreX, int centreY) {
        int xRadius = sidekick.getStandXRadius();
        int yRadius = sidekick.getStandYRadius();
        int leftX = centreX - xRadius;
        int rightX = centreX + xRadius;
        int lowerBodyY = centreY + yRadius - 1;

        return !ObjectTerrainUtils.checkLeftWallDist(leftX, centreY).hasCollision()
                && !ObjectTerrainUtils.checkLeftWallDist(leftX, lowerBodyY).hasCollision()
                && !ObjectTerrainUtils.checkRightWallDist(rightX, centreY).hasCollision()
                && !ObjectTerrainUtils.checkRightWallDist(rightX, lowerBodyY).hasCollision();
    }

    private record SpawnPlacement(int centreX, int floorY) {}

    // A staggered entry may follow a slow CPU partner but must still catch the main player.
    private int entrySpeedReference(AbstractPlayableSprite leader) {
        int speed = Math.abs(leader.getGSpeed());
        AbstractPlayableSprite rootLeader = controller.getRootLeader();
        if (rootLeader != null) {
            speed = Math.max(speed, Math.abs(rootLeader.getGSpeed()));
        }
        return speed;
    }

    private static short entrySpeedTowardLeader(int speedReference, boolean leaderIsRight, int minimumSpeed) {
        int speed = Math.max(minimumSpeed, speedReference + CATCH_UP_SPEED_MARGIN);
        speed = Math.min(Short.MAX_VALUE, speed);
        return (short) (leaderIsRight ? speed : -speed);
    }

    @Override
    public boolean updateApproaching(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader,
                                     int frameCounter) {
        if (jumpInPhase != JumpInPhase.NONE) {
            return updateJumpIn(sidekick, leader);
        }
        // Keep pressing toward the leader so friction doesn't stop the sidekick.
        int dx = leader.getCentreX() - sidekick.getCentreX();
        boolean reached = Math.abs(dx) <= APPROACH_COMPLETE_THRESHOLD;
        boolean jump = !reached && !sidekick.getAir()
                && (sidekick.getPushing() || approachingDrop(sidekick, Integer.signum(dx)));
        controller.setApproachInput(dx, jump || sidekick.isJumping(), jump);
        return reached;
    }

    private static boolean approachingDrop(AbstractPlayableSprite sidekick, int direction) {
        if (sidekick.isOnObject() || sidekick.getGroundMode() != GroundMode.GROUND) {
            return false;
        }
        // Look just beyond the leading foot. Jump before walking off a
        // ledge, while there is still support to launch from.
        int x = sidekick.getCentreX() + direction * (sidekick.getXRadius() + 8);
        int feet = sidekick.getCentreY() + sidekick.getYRadius();
        return floorAt(sidekick, x, feet).distance() > 16;
    }

    @Override
    public boolean requiresPhysics() {
        return jumpInPhase != JumpInPhase.RISING;
    }

    /**
     * The jump-in homes on its target and completes on landing, so the shared
     * controller must not complete it early when it crosses the main player.
     */
    @Override
    public boolean approachMovementUsesPhysics() {
        return jumpInPhase == JumpInPhase.NONE;
    }
}
