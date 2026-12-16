package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.badniks.BlastoidBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The native HCZ1 pilot takes over the recorded opening at the first fan.
 * This controller reads live actors and ROM placements and only emits pad input.
 */
final class Hcz1Route extends Act1Route {
    private final ObjectSpawn entryFan;
    private final ObjectSpawn firstShield;
    final ObjectSpawn firstBridge;
    final ObjectSpawn secondBridge;
    private final ObjectSpawn lowerLoop;
    private final ObjectSpawn upperRings;
    private final ObjectSpawn upperBridge;
    private final ObjectSpawn lowerBridge;
    private final ObjectSpawn lowerShield;
    private final ObjectSpawn exitSpring;
    private final ObjectSpawn upperBeltEnd;
    private final ObjectSpawn liftFan;
    private final ObjectSpawn liftButton;
    private final ObjectSpawn finalCurve;
    private final ObjectSpawn runupStart;
    private final boolean runBetweenWaterHazards;
    private boolean recovery = false;
    private boolean jumpHeld = false;
    private boolean shakeLeft = false;
    Stage stage = Stage.FIRST_FAN;
    private int charge = 0;
    private int dashPhase = 0;
    private boolean lowerTrack = false;
    private boolean bossJumpHeld = false;
    private boolean bossDefeated;

    Hcz1Route(HeadlessTestFixture fixture, int[] recording) {
        super(fixture, recording);
        runBetweenWaterHazards = fixture.camera().getWidth() == 400;
        // Route addresses select ROM-loaded placements, never trace physics rows. Offsets below
        // are authored approach/clearance distances; they steer pads and do not alter gameplay.
        var spawns = GameServices.level().getObjectManager().getAllSpawns();
        entryFan = landmark(spawns, Sonic3kObjectIds.HCZ_CGZ_FAN, 0x44, 0);
        firstShield = landmark(spawns, Sonic3kObjectIds.MONITOR, 7, 1);
        firstBridge = landmark(spawns, Sonic3kObjectIds.COLLAPSING_BRIDGE, 0x82, 0);
        secondBridge = landmark(spawns, Sonic3kObjectIds.COLLAPSING_BRIDGE, 0x81, 0);
        lowerLoop = landmark(spawns, Sonic3kObjectIds.PATH_SWAP, 1, 2);
        upperRings = landmark(spawns, Sonic3kObjectIds.MONITOR, 3, 10);
        upperBridge = landmark(spawns, Sonic3kObjectIds.COLLAPSING_BRIDGE, 0x83, 0);
        lowerBridge = landmark(spawns, Sonic3kObjectIds.COLLAPSING_BRIDGE, 0x84, 0);
        lowerShield = landmark(spawns, Sonic3kObjectIds.MONITOR, 7, 2);
        exitSpring = landmark(spawns, Sonic3kObjectIds.SPRING, 2, 3);
        upperBeltEnd = landmark(spawns, Sonic3kObjectIds.HCZ_CONVEYOR_BELT, 0x0E, 1);
        liftFan = landmark(spawns, Sonic3kObjectIds.HCZ_CGZ_FAN, 0x69, 0);
        liftButton = landmark(spawns, Sonic3kObjectIds.BUTTON, 0x20, 1);
        finalCurve = landmark(spawns, Sonic3kObjectIds.PATH_SWAP, 5, 2);
        runupStart = landmark(spawns, Sonic3kObjectIds.PATH_SWAP, 0x11, 8);
    }

    @Override int frameLimit() { return 20_000; }

    @Override String diagnostic() { return "HCZ1 " + stage + " " + super.diagnostic(); }

    @Override int nextMask() {
        int mask = recovery ? 0 : recordedMask();
        var live = fixture.sprite();
        recovery |= live.getCentreX() >= (entryFan.x() - 160);
        if (recovery) {
            mask = 8;
            if ((!live.getAir() && !jumpHeld) || (jumpHeld && live.getAir() && live.getYSpeed() < 0)) {
                mask |= 16;
            }
            if (stage == Stage.FIRST_FAN && live.getCentreX() >= firstShield.x() && live.hasShield()) {
                stage = Stage.FIRST_BRIDGE;
            }
            if (stage == Stage.FIRST_BRIDGE && live.getCentreY() >= (firstBridge.y() + 16)) {
                stage = Stage.SECOND_BRIDGE;
            }
            if (stage == Stage.SECOND_BRIDGE && live.getCentreY() >= (secondBridge.y() + 240)) {
                stage = Stage.LOWER_TUNNEL;
            }
            if (runBetweenWaterHazards && stage == Stage.FIRST_FAN && live.isInWater()
                    && live.getCentreX() > entryFan.x() + 64
                    && live.getCentreX() < firstShield.x() - 64
                    && Math.abs(live.getXSpeed()) >= 128
                    && !(jumpHeld && live.getAir() && live.getYSpeed() < 0)) mask = 8;
            // Descend through the two Blastoid-triggered bridges after collecting air protection.
            if (stage == Stage.FIRST_BRIDGE) {
                int jump = live.getCentreX() > (firstBridge.x() + 40) ? (mask & 16) : 0;
                mask = steer(live.getCentreX(), firstBridge.x() - 28, 4) | jump;
            }
            if (stage == Stage.SECOND_BRIDGE) {
                mask = steer(live.getCentreX(), secondBridge.x(), 8);
            }
            if (stage == Stage.LOWER_TUNNEL && live.getCentreX() >= (upperRings.x() - 16) && live.getRingCount() >= 10) {
                stage = Stage.UPPER_BRIDGE;
            }
            if (stage == Stage.UPPER_BRIDGE && live.getCentreY() >= (upperBridge.y() + 64)) {
                stage = Stage.LOWER_BRIDGE;
            }
            if (stage == Stage.LOWER_BRIDGE && live.getCentreY() >= (lowerBridge.y() + 80)) {
                stage = Stage.BUBBLE_MONITOR;
            }
            if (stage == Stage.BUBBLE_MONITOR && live.hasShield()) {
                stage = Stage.LOWER_SPIKES;
            }
            if (stage == Stage.BUBBLE_MONITOR) {
                mask = steer(live.getCentreX(), lowerShield.x(), 8)
                        | (live.getCentreX() < lowerShield.x() + 33 ? (mask & 16) : 0);
            }
            if (stage == Stage.UPPER_BRIDGE) {
                mask = steer(live.getCentreX() + live.getXSpeed() / 16, upperBridge.x(), 8)
                        | (live.getCentreX() > upperBridge.x() + 64 ? (mask & 16) : 0);
            }
            if (stage == Stage.LOWER_BRIDGE) {
                mask = steer(live.getCentreX(), lowerBridge.x(), 8);
            }
            if (stage == Stage.LOWER_SPIKES && live.getCentreX() >= (exitSpring.x() - 65)) {
                stage = Stage.FAN_BUTTON;
            }
            if (stage == Stage.FAN_BUTTON && live.getCentreX() >= (liftButton.x() - 8)) {
                stage = Stage.FAN_LIFT;
            }
            if (stage == Stage.FAN_LIFT && live.getCentreY() < (lowerBridge.y() - 16)) {
                stage = Stage.CONVEYOR_EXIT;
            }
            // Obj_HCZCGZFan lifts into the conveyor span. Release the belt with a fresh
            // jump before drowning starts; the spring must be approached from above.
            if (stage == Stage.FAN_LIFT) {
                mask = steer(live.getCentreX() + live.getXSpeed() / 16, liftFan.x(), 8);
                if (live.isObjectControlled() && !jumpHeld || jumpHeld && live.getYSpeed() < 0) {
                    mask |= 16;
                }
            }
            if (stage == Stage.CONVEYOR_EXIT && !live.isJumping() && live.getYSpeed() < -1024) {
                stage = Stage.SPRING_ASCENT;
            }
            if (stage == Stage.CONVEYOR_EXIT) {
                mask = steer(live.getCentreX() + live.getXSpeed() / 16, exitSpring.x(), 8);
                if (live.isObjectControlled() && live.getCentreX() < (exitSpring.x() + 47)
                        && !jumpHeld || jumpHeld && live.getYSpeed() < 0) {
                    mask |= 16;
                }
            }
            if (stage == Stage.SPRING_ASCENT && live.getCentreX() >= (finalCurve.x() + 32)
                    && live.getCentreY() < (finalCurve.y() - 16)) {
                stage = Stage.CURVE_RUNUP;
            }
            if (stage == Stage.CURVE_RUNUP && live.getCentreX() < runupStart.x()) {
                stage = Stage.CURVE_BRAKE;
            }
            // Start the final curve from flat ground and charge a full spindash.
            if (stage == Stage.CURVE_RUNUP) {
                mask = 4;
            }
            if (stage == Stage.CURVE_BRAKE) {
                mask = 8;
                if (!live.getAir() && live.getGSpeed() >= 0 && live.getGSpeed() < 256
                        && ((live.getAngle() & 255) < 16 || (live.getAngle() & 255) >= 240)) {
                    stage = Stage.FINAL_CURVE;
                    dashPhase = 2;
                }
            }
            if (stage == Stage.LOWER_TUNNEL || stage == Stage.LOWER_SPIKES || stage == Stage.FAN_BUTTON || stage == Stage.SPRING_ASCENT || stage == Stage.FINAL_CURVE) {
                mask = 8 | (live.isInWater() || lowerTrack && dashPhase == 0 && (jumpHeld || Math.abs(live.getGSpeed()) < 128) ? (mask & 16) : 0);
                var capability = live.getGameRules().playerCapability();
                int angle = live.getAngle() & 255;
                if (dashPhase == 0 && !live.isInWater() && !live.getAir() && angle >= 192 && angle <= 224
                        && live.getGSpeed() < 0) {
                    dashPhase = 1;
                    lowerTrack = false;
                }
                if (dashPhase == 1 && !lowerTrack) {
                    mask = 2;
                    if (live.getCentreY() >= lowerLoop.y()) lowerTrack = true;
                }
                if (dashPhase == 1 && lowerTrack && !live.getAir() && (angle == 0 || angle >= 240)
                        && live.getGSpeed() >= 0 && live.getGSpeed() < 256 && live.getDirection().name().equals("RIGHT")) {
                    dashPhase = 2;
                }
                if (dashPhase == 2) {
                    if (live.getSpindash() && (live.getSpindashCounter() & 65535)
                            >= (capability.spindashSpeedTable().length - 1) * 256) {
                        dashPhase = 0;
                        mask = 8;
                    } else if (!live.getCrouching() && !live.getSpindash()) {
                        mask = 2;
                        charge = 0;
                    } else {
                        charge++;
                        mask = 2 | (charge % 2 == 0 ? 16 : 0);
                    }
                }
                if (live.isObjectControlled() && live.getXSpeed() == 0 && live.getYSpeed() == 0 && !jumpHeld) {
                    mask |= 16;
                }
            }
            if (stage == Stage.FIRST_BRIDGE || stage == Stage.SECOND_BRIDGE
                    || stage == Stage.UPPER_BRIDGE || stage == Stage.LOWER_BRIDGE) {
                int enemyX = switch (stage) {
                    case FIRST_BRIDGE -> firstBridge.x();
                    case SECOND_BRIDGE -> secondBridge.x();
                    case UPPER_BRIDGE -> upperBridge.x();
                    default -> lowerBridge.x();
                };
                boolean enemyPresent = GameServices.level().getObjectManager().getActiveObjects().stream()
                        .anyMatch(o -> o instanceof BlastoidBadnikInstance && Math.abs(o.getX() - enemyX) < 8);
                if (stage == Stage.LOWER_BRIDGE && enemyPresent && !live.getAir()
                        && live.getCentreX() < enemyX && enemyX - live.getCentreX() < 96
                        && live.getGSpeed() >= 448) {
                    mask = 2;
                }
                // On ultrawide and super-wide approaches the Blastoid wakes
                // early. With no rings, hop over its shot. On narrower views
                // stay low and roll through the enemy as it starts to fire.
                boolean defendLower = fixture.camera().getWidth() >= 528
                        && stage == Stage.LOWER_BRIDGE && live.getRingCount() == 0
                        && mask != 2 && Math.abs(enemyX - live.getCentreX()) < 120
                        && ((!live.getAir() && !live.getRolling() && live.getCentreY() > lowerBridge.y() - 64)
                            || jumpHeld && live.getYSpeed() < -0x300);
                if (enemyPresent && (stage != Stage.LOWER_BRIDGE || defendLower) && ((!live.getAir()
                                && !jumpHeld) || jumpHeld && live.getYSpeed() < 0)) {
                    mask |= 16;
                }
            }
            if (stage == Stage.SPRING_ASCENT) {
                // Holding Right rides the upper belt to its last tile. A fresh jump
                // there clears the gap to the spring ledge. Jumping on contact falls short.
                // HCZConveyorBelt_ApplyMovement (sonic3k.asm:66455-66470).
                if (live.isObjectControlled() && live.getCentreX() < upperBeltEnd.x() - 16) {
                    mask = 8;
                } else {
                    mask = steer(live.getCentreX() + live.getXSpeed() / 16, finalCurve.x() + 32, 8)
                            | (mask & 16);
                }
            }
            if (stage == Stage.FAN_BUTTON) {
                mask = 8;
            }
            // A Mega Chopper capture of P1 sets Ctrl_1_locked, and the carry writes
            // Ctrl_1&$8C8C to Ctrl_1_logical, so A/B/C cannot jump free
            // (MegaChopper_CheckCapture (sonic3k.asm:184505-184529),
            // MegaChopper_CarryFollowPlayer (sonic3k.asm:184439-184454)). Escape the way the ROM
            // allows: Check_LRControllerShake (sonic3k.asm:179972-179993) counts each newly
            // pressed Left/Right that differs from the last.
            if (live.isControlLocked() && megaChopperCarrying(live)) {
                shakeLeft = !shakeLeft;
                mask = shakeLeft ? 4 : 8;
            }
            // Keep the route latch separate from the boss override below.
            jumpHeld = (mask & 16) != 0;
        }
        var boss = boss();
        if (boss != null) {
            bossDefeated |= boss.getState().defeated && boss.getState().hitCount == 0;
        }
        if (stage == Stage.FINAL_CURVE && boss != null && boss.getState().routine >= 4) {
            // Keep clear of the lower engine until Sonic is above the core.
            int target = live.getCentreY() < boss.getY() ? boss.getX()
                    : boss.getX() + (live.getCentreX() < boss.getX() ? -48 : 48);
            int projected = live.getCentreX() + live.getXSpeed() / 16;
            mask = steer(projected, target, 6);
            if ((!live.getAir() && !bossJumpHeld && boss.getY() > live.getCentreY() - 144)
                    || bossJumpHeld && live.getYSpeed() < 0) {
                mask |= 16;
            }
            bossJumpHeld = (mask & 16) != 0;
        }
        return mask;
    }

    @Override void complete() {
        super.complete();
        assertTrue(bossDefeated, "HCZ1 must defeat the six-hit miniboss through gameplay");
        assertTrue(waterSeen, "HCZ1 must exercise water gameplay");
    }

    HczMinibossInstance boss() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(HczMinibossInstance.class::isInstance).map(HczMinibossInstance.class::cast)
                .findFirst().orElse(null);
    }

    /** A live Mega Chopper held at its capture offset: CheckCapture admits |dy| < $10 and child_dx is a byte. */
    private static boolean megaChopperCarrying(com.openggf.sprites.playable.AbstractPlayableSprite live) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .anyMatch(o -> o instanceof MegaChopperBadnikInstance && !o.isDestroyed()
                        && Math.abs(o.getX() - live.getCentreX()) < 0x20
                        && Math.abs(o.getY() - live.getCentreY()) < 0x20);
    }

    private static int steer(int projectedX, int targetX, int tolerance) {
        return projectedX < targetX - tolerance ? 8 : projectedX > targetX + tolerance ? 4 : 0;
    }

    enum Stage {
        FIRST_FAN, FIRST_BRIDGE, SECOND_BRIDGE, LOWER_TUNNEL, UPPER_BRIDGE, LOWER_BRIDGE,
        BUBBLE_MONITOR, LOWER_SPIKES, FAN_BUTTON, FAN_LIFT, CONVEYOR_EXIT, SPRING_ASCENT,
        CURVE_RUNUP, CURVE_BRAKE, FINAL_CURVE
    }

    private static ObjectSpawn landmark(List<ObjectSpawn> spawns, int objectId, int subtype, int ordinal) {
        return spawns.stream().filter(spawn -> spawn.objectId() == objectId && spawn.subtype() == subtype)
                .skip(ordinal).findFirst().orElseThrow(() -> new AssertionError(
                        "HCZ1 route landmark absent: object=" + objectId + " subtype=" + subtype + " ordinal=" + ordinal));
    }
}
