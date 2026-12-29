package com.openggf.game.soniccd.objects.ccz;

import com.openggf.camera.Camera;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.schema.RewindSchemaRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live Collision Chaos behavioural rewind regression tests for the fire shooter ({@code $27},
 * {@link CczFireShooter}): reproduces and guards the real R31B {@code (6880, 868)} active-flame
 * {@code DefaultSolidExecutionRegistry} restore crash, and verifies dynamic {@link CczFireShooter.Flame}
 * and {@link CczFireShooter.Fireball} movement, animation, direction, launch, and burnout across
 * forced destructive restore without retaining stale object or animator references.
 */
class TestCczFireShooterRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int FIRE_SHOOTER_OBJECT_ID = 0x27;
    private static final int R31B_EMITTER_X = 6880;
    private static final int R31B_EMITTER_Y = 860;
    private static final int R31B_FLAME_Y = 868;

    private record FlameFrame(int routine, int timer, int height, int x, int y, int mapFrame,
                              boolean sonicOnObject, boolean sonicAir, int sonicY, short sonicYSpeed,
                              int sonicAnimId, int fireballCount) { }

    private record FireballFrame(int routine, int x, int xSub, int y, int xVel, int mapFrame,
                                 int colFlags, int burnout) { }

    @Test
    void flameAndFireballUseCompactSchemaWithAnimationAndDirectionCaptured() {
        var flameSelection = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(CczFireShooter.Flame.class)
                .orElseThrow();
        assertTrue(flameSelection.compact(), "Flame must stay on compact rewind schema");
        assertTrue(flameSelection.capturedFields().contains(
                        new FieldKey(CczObject.class.getName(), "rewindAnimation")),
                "Flame must capture rewindAnimation");

        var fireballSelection = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(CczFireShooter.Fireball.class)
                .orElseThrow();
        assertTrue(fireballSelection.compact(), "Fireball must stay on compact rewind schema");
        assertTrue(fireballSelection.capturedFields().contains(
                        new FieldKey(CczObject.class.getName(), "rewindAnimation")),
                "Fireball must capture rewindAnimation");
        assertTrue(fireballSelection.capturedFields().contains(
                        new FieldKey(CczFireShooter.Fireball.class.getName(), "direction")),
                "Fireball must capture direction so spawn-frame restore preserves travel side");
    }

    @Test
    void destructiveRewindAroundR31bActiveFlamePreservesSolidRegistryMovementAndLaunch() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var level = scene.level;
            var objects = scene.objects;
            var runner = scene.runner;

            ObjectSpawn emitterSpawn = findEmitterSpawn(level, R31B_EMITTER_X, R31B_EMITTER_Y);
            CczFireShooter.Flame originalFlame = activateAndStandOnFlame(sonic, camera, objects, runner, emitterSpawn);
            CczFireShooter originalEmitter = requireSingleEmitterNear(objects, R31B_EMITTER_X);
            assertEquals(R31B_EMITTER_X, originalFlame.xPosition());
            assertEquals(R31B_FLAME_Y, originalFlame.yPosition());
            assertSame(originalFlame, objects.getRidingObject(sonic), "Sonic should stand on the active R31B flame");

            for (int i = 0; i < 12; i++) {
                runner.stepIdleFrames(1);
            }
            assertEquals(2, originalFlame.routine());
            assertTrue(originalFlame.timer() > 10 && originalFlame.timer() < 0x3C,
                    "Flame should be mid-countdown: timer=" + originalFlame.timer());
            assertNull(originalFlame.animator, "Past-zone R31B flame does not animate");
            assertSame(originalFlame, objects.getRidingObject(sonic));

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot countdownSnapshot = rewind.capture();

            List<FlameFrame> countdownBaseline = new ArrayList<>();
            CompositeSnapshot midRaiseSnapshot = null;
            int midRaiseIndex = -1;
            CompositeSnapshot midLowerSnapshot = null;
            int midLowerIndex = -1;
            CompositeSnapshot waitSnapshot = null;
            int waitIndex = -1;
            boolean sawLaunch = false;
            boolean sawSecondCycle = false;

            for (int i = 0; i < 140; i++) {
                runner.stepIdleFrames(1);
                CczFireShooter.Flame live = requireSingleFlameNear(objects, R31B_EMITTER_X);
                FlameFrame frame = captureFlameFrame(live, sonic, objects);
                countdownBaseline.add(frame);

                if (midRaiseSnapshot == null && live.routine() == 4 && live.height() == 16) {
                    midRaiseSnapshot = rewind.capture();
                    midRaiseIndex = i;
                }
                if (frame.sonicYSpeed == (short) -0x700 && frame.sonicAnimId == CdSonicAnimation.SPRING.id()) {
                    sawLaunch = true;
                }
                if (midLowerSnapshot == null && live.routine() == 6 && live.timer() == 0
                        && live.height() > 0 && live.height() < 0x20) {
                    midLowerSnapshot = rewind.capture();
                    midLowerIndex = i;
                }
                if (waitSnapshot == null && live.routine() == 8 && live.timer() == 30) {
                    waitSnapshot = rewind.capture();
                    waitIndex = i;
                }
                if (waitSnapshot != null && live.routine() == 2) {
                    sawSecondCycle = true;
                }
            }

            assertTrue(sawLaunch, "R31B flame should launch standing Sonic at -$700");
            assertNotNull(midRaiseSnapshot, "Should have captured mid-raise snapshot");
            assertNotNull(midLowerSnapshot, "Should have captured mid-lower snapshot");
            assertNotNull(waitSnapshot, "Should have captured wait-at-base snapshot");
            assertTrue(sawSecondCycle, "Flame should complete full cycle and return to routine 2");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            record Point(CompositeSnapshot state, int start, boolean riding) { }
            for (var point : List.of(
                    new Point(countdownSnapshot, 0, true),
                    new Point(midRaiseSnapshot, midRaiseIndex + 1, true),
                    new Point(midLowerSnapshot, midLowerIndex + 1, false),
                    new Point(waitSnapshot, waitIndex + 1, false))) {
                rewind.restore(point.state());
                var emitter = requireSingleEmitterNear(objects, R31B_EMITTER_X);
                var flame = requireSingleFlameNear(objects, R31B_EMITTER_X);
                assertNotSame(originalEmitter, emitter);
                assertNotSame(originalFlame, flame);
                originalEmitter = emitter;
                originalFlame = flame;
                if (point.riding()) assertSame(flame, objects.getRidingObject(sonic));
                for (int i = point.start(); i < countdownBaseline.size(); i++) {
                    runner.stepIdleFrames(1);
                    var live = requireSingleFlameNear(objects, R31B_EMITTER_X);
                    assertEquals(countdownBaseline.get(i), captureFlameFrame(live, sonic, objects),
                            "Flame restored at step " + point.start() + ", checking step " + i);
                }
            }
        }
    }

    @Test
    void destructiveRewindInR31aPreservesFlameAnimationAndDynamicFireballState() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31A);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var level = scene.level;
            var objects = scene.objects;
            var runner = scene.runner;

            ObjectSpawn emitterSpawn = findFirstEmitterSpawn(level);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();

            // First capture the idle flame BEFORE Sonic enters $78 range (animator == null).
            positionOutsideTriggerRange(sonic, camera, objects, emitterSpawn);
            CczFireShooter.Flame idleFlame = null;
            for (int i = 0; i < 6; i++) {
                runner.stepIdleFrames(1);
                idleFlame = findSingleFlameNearOrNull(objects, emitterSpawn.x());
                if (idleFlame != null && idleFlame.routine() == 2) {
                    break;
                }
            }
            assertNotNull(idleFlame, "R31A emitter must spawn its dynamic Flame");
            assertEquals(2, idleFlame.routine());
            assertEquals(0, idleFlame.timer());
            assertNull(idleFlame.animator, "Flame before player enters range must not have an animator");
            CompositeSnapshot preAnimSnapshot = rewind.capture();

            // Move Sonic into $78 trigger range (above fireball path) and step into mid-countdown animation.
            sonic.setCentreX((short) (emitterSpawn.x() - 0x40));
            sonic.setCentreY((short) (emitterSpawn.y() - 0x50));
            for (int i = 0; i < 12; i++) {
                runner.stepIdleFrames(1);
            }
            CczFireShooter.Flame originalFlame = requireSingleFlameNear(objects, emitterSpawn.x());
            assertEquals(2, originalFlame.routine());
            assertTrue(originalFlame.timer() > 10 && originalFlame.timer() < 0x3C);
            CdAnimator originalFlameAnimator = originalFlame.animator;
            assertNotNull(originalFlameAnimator, "Present-zone R31A flame must have a live animator mid-countdown");

            CompositeSnapshot flameCountdownSnapshot = rewind.capture();

            // Record full forward baseline for the animating flame and the pair of spawned fireballs.
            List<FlameFrame> flameBaseline = new ArrayList<>();
            List<List<FireballFrame>> fireballBaseline = new ArrayList<>();
            CompositeSnapshot spawnFrameSnapshot = null;
            int spawnFrameIndex = -1;
            CczFireShooter.Fireball origLeftAtSpawn = null;
            CczFireShooter.Fireball origRightAtSpawn = null;

            CompositeSnapshot midFlightSnapshot = null;
            int midFlightIndex = -1;
            CczFireShooter.Fireball origLeftMidFlight = null;
            CczFireShooter.Fireball origRightMidFlight = null;
            CdAnimator origLeftAnim = null;
            CdAnimator origRightAnim = null;

            CompositeSnapshot burnoutEntrySnapshot = null;
            int burnoutEntryIndex = -1;
            CompositeSnapshot midBurnoutSnapshot = null;
            int midBurnoutIndex = -1;

            Set<Integer> flameCountdownFrames = new HashSet<>();
            Set<Integer> leftFlightFrames = new HashSet<>();
            Set<Integer> rightFlightFrames = new HashSet<>();
            Set<Integer> leftBurnoutFrames = new HashSet<>();
            Set<Integer> rightBurnoutFrames = new HashSet<>();

            for (int i = 0; i < 160; i++) {
                runner.stepIdleFrames(1);
                CczFireShooter.Flame liveFlame = requireSingleFlameNear(objects, emitterSpawn.x());
                FlameFrame flameFrame = captureFlameFrame(liveFlame, sonic, objects);
                flameBaseline.add(flameFrame);
                if (liveFlame.routine() == 2 && liveFlame.timer() > 0) {
                    flameCountdownFrames.add(liveFlame.mapFrame());
                }

                List<CczFireShooter.Fireball> liveBalls = activeFireballsSortedByX(objects);
                fireballBaseline.add(liveBalls.stream().map(TestCczFireShooterRewind::captureFireballFrame).toList());

                if (liveBalls.size() == 2 && liveBalls.get(0).routine() == 2) {
                    if (liveBalls.get(0).burnout() == 0) {
                        leftFlightFrames.add(liveBalls.get(0).mapFrame());
                        rightFlightFrames.add(liveBalls.get(1).mapFrame());
                    } else {
                        leftBurnoutFrames.add(liveBalls.get(0).mapFrame());
                        rightBurnoutFrames.add(liveBalls.get(1).mapFrame());
                    }
                }

                if (spawnFrameSnapshot == null && liveBalls.size() == 2) {
                    assertEquals(0, liveBalls.get(0).routine(), "Live left fireball starts at routine 0 on spawn frame");
                    assertEquals(0, liveBalls.get(1).routine(), "Live right fireball starts at routine 0 on spawn frame");
                    assertNull(liveBalls.get(0).animator);
                    assertNull(liveBalls.get(1).animator);
                    spawnFrameSnapshot = rewind.capture();
                    spawnFrameIndex = i;
                    origLeftAtSpawn = liveBalls.get(0);
                    origRightAtSpawn = liveBalls.get(1);
                }
                if (spawnFrameSnapshot != null && midFlightSnapshot == null
                        && i == spawnFrameIndex + 5 && liveBalls.size() == 2) {
                    origLeftMidFlight = liveBalls.get(0);
                    origRightMidFlight = liveBalls.get(1);
                    origLeftAnim = origLeftMidFlight.animator;
                    origRightAnim = origRightMidFlight.animator;
                    assertTrue(origLeftMidFlight.xVelocity() < 0, "Left fireball must accelerate left");
                    assertTrue(origRightMidFlight.xVelocity() > 0, "Right fireball must accelerate right");
                    assertEquals(0x98, origLeftMidFlight.getCollisionFlags());
                    assertEquals(0x98, origRightMidFlight.getCollisionFlags());
                    assertNotNull(origLeftAnim);
                    assertNotNull(origRightAnim);
                    midFlightSnapshot = rewind.capture();
                    midFlightIndex = i;
                }
                if (burnoutEntrySnapshot == null && liveBalls.size() == 2 && liveBalls.get(0).burnout() == 0x1E) {
                    assertEquals(0, liveBalls.get(0).getCollisionFlags(), "Left fireball clears colType at burnout");
                    assertEquals(0, liveBalls.get(1).getCollisionFlags(), "Right fireball clears colType at burnout");
                    burnoutEntrySnapshot = rewind.capture();
                    burnoutEntryIndex = i;
                }
                if (midBurnoutSnapshot == null && liveBalls.size() == 2 && liveBalls.get(0).burnout() == 15) {
                    midBurnoutSnapshot = rewind.capture();
                    midBurnoutIndex = i;
                }
                if (midBurnoutSnapshot != null && liveBalls.isEmpty() && liveFlame.routine() == 2) {
                    break;
                }
            }

            assertEquals(Set.of(1, 2), flameCountdownFrames, "Flame countdown must cycle frames 1 and 2");
            assertEquals(Set.of(3, 5), leftFlightFrames, "Left fireball flight must cycle frames 3 and 5");
            assertEquals(Set.of(4, 5), rightFlightFrames, "Right fireball flight must cycle frames 4 and 5");
            assertTrue(leftBurnoutFrames.contains(6), "Left fireball burnout must play frame 6: " + leftBurnoutFrames);
            assertTrue(rightBurnoutFrames.contains(6), "Right fireball burnout must play frame 6: " + rightBurnoutFrames);
            assertNotNull(spawnFrameSnapshot, "Flame peak in R31A must spawn two fireballs");
            assertNotNull(midFlightSnapshot, "Should have captured mid-flight fireball snapshot");
            assertNotNull(burnoutEntrySnapshot, "Should have captured burnout-entry fireball snapshot");
            assertNotNull(midBurnoutSnapshot, "Should have captured mid-burnout fireball snapshot");
            assertTrue(activeFireballsSortedByX(objects).isEmpty(),
                    "Both fireballs should finish burnout and destroy before rewind");

            // Force destructive restore across pre-animation, countdown, and all fireball phases.
            objects.setRewindInPlaceRestoreEnabledForTest(false);

            // 0) Restore back to pre-animation snapshot: animator must revert to null, no stale animator retained.
            rewind.restore(preAnimSnapshot);
            CczFireShooter.Flame restoredPreAnim = requireSingleFlameNear(objects, emitterSpawn.x());
            assertNotSame(originalFlame, restoredPreAnim);
            assertEquals(0, restoredPreAnim.timer());
            assertNull(restoredPreAnim.animator, "Restoring to pre-animation state must leave animator null");

            // 1) Flame mid-countdown restore: recreates Flame and its CdAnimator without retaining old refs.
            rewind.restore(flameCountdownSnapshot);
            CczFireShooter.Flame restoredFlame = requireSingleFlameNear(objects, emitterSpawn.x());
            assertNotSame(originalFlame, restoredFlame, "Destructive restore must recreate R31A Flame");
            CdAnimator restoredFlameAnimator = restoredFlame.animator;
            assertNotNull(restoredFlameAnimator, "Recreated R31A Flame must restore its live CdAnimator");
            assertNotSame(originalFlameAnimator, restoredFlameAnimator,
                    "Recreated R31A Flame must not retain old CdAnimator reference");
            for (int i = 0; i < flameBaseline.size(); i++) {
                runner.stepIdleFrames(1);
                CczFireShooter.Flame live = requireSingleFlameNear(objects, emitterSpawn.x());
                assertEquals(flameBaseline.get(i), captureFlameFrame(live, sonic, objects),
                        "R31A flame countdown destructive restore mismatch at step " + i);
                List<FireballFrame> actualBalls = activeFireballsSortedByX(objects).stream()
                        .map(TestCczFireShooterRewind::captureFireballFrame).toList();
                assertEquals(fireballBaseline.get(i), actualBalls,
                        "R31A fireball sequence from flame countdown mismatch at step " + i);
            }

            // 2) Fireball spawn-frame restore (routine == 0: guards captured direction for left vs right travel).
            rewind.restore(spawnFrameSnapshot);
            List<CczFireShooter.Fireball> restoredAtSpawn = activeFireballsSortedByX(objects);
            assertEquals(2, restoredAtSpawn.size());
            assertNotSame(origLeftAtSpawn, restoredAtSpawn.get(0));
            assertNotSame(origRightAtSpawn, restoredAtSpawn.get(1));
            assertEquals(0, restoredAtSpawn.get(0).routine());
            assertEquals(0, restoredAtSpawn.get(1).routine());
            assertNull(restoredAtSpawn.get(0).animator);
            assertNull(restoredAtSpawn.get(1).animator);
            checkFireballReplay(objects, runner, fireballBaseline, spawnFrameIndex);

            // 3) Fireball mid-flight restore from post-destruction state (fresh instances + fresh CdAnimators).
            rewind.restore(midFlightSnapshot);
            List<CczFireShooter.Fireball> restoredMidFlight = activeFireballsSortedByX(objects);
            assertEquals(2, restoredMidFlight.size());
            assertNotSame(origLeftMidFlight, restoredMidFlight.get(0));
            assertNotSame(origRightMidFlight, restoredMidFlight.get(1));
            CdAnimator restoredLeftAnim = restoredMidFlight.get(0).animator;
            CdAnimator restoredRightAnim = restoredMidFlight.get(1).animator;
            assertNotNull(restoredLeftAnim);
            assertNotNull(restoredRightAnim);
            assertNotSame(origLeftAnim, restoredLeftAnim, "Left fireball must not retain old CdAnimator");
            assertNotSame(origRightAnim, restoredRightAnim, "Right fireball must not retain old CdAnimator");
            checkFireballReplay(objects, runner, fireballBaseline, midFlightIndex);

            // 4) Fireball burnout-entry restore (exact frame animator.anim incremented +2 before prevAnim catches up).
            rewind.restore(burnoutEntrySnapshot);
            List<CczFireShooter.Fireball> restoredBurnoutEntry = activeFireballsSortedByX(objects);
            assertEquals(2, restoredBurnoutEntry.size());
            assertEquals(0, restoredBurnoutEntry.get(0).getCollisionFlags());
            assertEquals(0, restoredBurnoutEntry.get(1).getCollisionFlags());
            checkFireballReplay(objects, runner, fireballBaseline, burnoutEntryIndex);

            // 5) Fireball mid-burnout restore (burnout frames 3/4, 6, 5, 6 and exact destruction frame).
            rewind.restore(midBurnoutSnapshot);
            assertEquals(2, activeFireballsSortedByX(objects).size());
            checkFireballReplay(objects, runner, fireballBaseline, midBurnoutIndex);
        }
    }

    private static void checkFireballReplay(ObjectManager objects, HeadlessTestRunner runner,
                                            List<List<FireballFrame>> baseline, int restoredAt) {
        for (int i = restoredAt + 1; i < baseline.size(); i++) {
            runner.stepIdleFrames(1);
            List<FireballFrame> actual = activeFireballsSortedByX(objects).stream()
                    .map(TestCczFireShooterRewind::captureFireballFrame).toList();
            assertEquals(baseline.get(i), actual, "Fireballs restored at step " + restoredAt + ", checking step " + i);
        }
    }

    private static ObjectSpawn findEmitterSpawn(CdLevel level, int x, int y) {
        return level.getObjects().stream()
                .filter(o -> (o.objectId() & 0xFF) == FIRE_SHOOTER_OBJECT_ID
                        && (o.subtype() & 0xFF) == 0
                        && o.x() == x
                        && o.y() == y)
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "Expected fire shooter emitter at (" + x + "," + y + ")"));
    }

    private static ObjectSpawn findFirstEmitterSpawn(CdLevel level) {
        return level.getObjects().stream()
                .filter(o -> (o.objectId() & 0xFF) == FIRE_SHOOTER_OBJECT_ID
                        && (o.subtype() & 0xFF) == 0)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected a fire shooter emitter in stage"));
    }

    private static CczFireShooter.Flame activateAndStandOnFlame(AbstractPlayableSprite sonic,
                                                                Camera camera,
                                                                ObjectManager objects,
                                                                HeadlessTestRunner runner,
                                                                ObjectSpawn emitterSpawn) {
        sonic.setAir(true);
        sonic.setOnObject(false);
        sonic.setJumping(false);
        sonic.setRolling(false);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setDirection(Direction.RIGHT);
        sonic.setCentreX((short) emitterSpawn.x());
        sonic.setCentreY((short) (emitterSpawn.y() + 8 - 0x14 - sonic.getYRadius() - 2));
        camera.updatePosition(true);
        objects.reset(camera.getX());

        for (int i = 0; i < 20; i++) {
            runner.stepIdleFrames(1);
            CczFireShooter.Flame flame = findSingleFlameNearOrNull(objects, emitterSpawn.x());
            if (flame != null && objects.getRidingObject(sonic) == flame) {
                return flame;
            }
        }
        throw new AssertionError("Sonic did not land on the flame at (" + emitterSpawn.x() + "," + (emitterSpawn.y() + 8) + ")");
    }

    private static void positionOutsideTriggerRange(AbstractPlayableSprite sonic,
                                                    Camera camera,
                                                    ObjectManager objects,
                                                    ObjectSpawn emitterSpawn) {
        sonic.setAir(false);
        sonic.setOnObject(false);
        sonic.setJumping(false);
        sonic.setRolling(false);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setDirection(Direction.RIGHT);
        // Outside $78 horizontal trigger range so Flame spawns and stays idle, still well within spawn window.
        sonic.setCentreX((short) (emitterSpawn.x() - 0x90));
        sonic.setCentreY((short) (emitterSpawn.y() - 0x50));
        camera.updatePosition(true);
        objects.reset(camera.getX());
    }

    private static CczFireShooter requireSingleEmitterNear(ObjectManager objects, int emitterX) {
        List<CczFireShooter> found = new ArrayList<>();
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczFireShooter emitter && !emitter.isDestroyed()
                    && Math.abs(emitter.xPosition() - emitterX) <= 4) {
                found.add(emitter);
            }
        }
        assertEquals(1, found.size(), "Expected exactly one CczFireShooter emitter near x=" + emitterX);
        return found.getFirst();
    }

    private static CczFireShooter.Flame findSingleFlameNearOrNull(ObjectManager objects, int emitterX) {
        List<CczFireShooter.Flame> found = new ArrayList<>();
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczFireShooter.Flame flame && !flame.isDestroyed()
                    && Math.abs(flame.xPosition() - emitterX) <= 4) {
                found.add(flame);
            }
        }
        assertTrue(found.size() <= 1, "Expected at most one Flame per emitter, found " + found.size());
        return found.isEmpty() ? null : found.getFirst();
    }

    private static CczFireShooter.Flame requireSingleFlameNear(ObjectManager objects, int emitterX) {
        CczFireShooter.Flame flame = findSingleFlameNearOrNull(objects, emitterX);
        assertNotNull(flame, "Expected active Flame near x=" + emitterX);
        return flame;
    }

    private static List<CczFireShooter.Fireball> activeFireballsSortedByX(ObjectManager objects) {
        List<CczFireShooter.Fireball> list = new ArrayList<>();
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczFireShooter.Fireball fb && !fb.isDestroyed()) {
                list.add(fb);
            }
        }
        list.sort(Comparator.comparingInt(CczFireShooter.Fireball::xPosition));
        return list;
    }

    private static FlameFrame captureFlameFrame(CczFireShooter.Flame flame,
                                                AbstractPlayableSprite sonic,
                                                ObjectManager objects) {
        return new FlameFrame(
                flame.routine(),
                flame.timer(),
                flame.height(),
                flame.xPosition(),
                flame.yPosition(),
                flame.mapFrame(),
                sonic.isOnObject(),
                sonic.getAir(),
                sonic.getCentreY(),
                sonic.getYSpeed(),
                sonic.getAnimationId(),
                activeFireballsSortedByX(objects).size());
    }

    private static FireballFrame captureFireballFrame(CczFireShooter.Fireball fb) {
        return new FireballFrame(
                fb.routine(),
                fb.xPosition(),
                fb.xSubpixel(),
                fb.yPosition(),
                fb.xVelocity(),
                fb.mapFrame(),
                fb.getCollisionFlags(),
                fb.burnout());
    }
}
