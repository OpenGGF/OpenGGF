package com.openggf.game.soniccd.objects.ssz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSszDynamicObjectRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();


    @Test
    void jumpSpikeBallRewindRestoresExecutionOrderTrajectoryAndHazard() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            bootR71A(boot, disc);
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            waitForControl(runner, level);

            ObjectSpawn launcherSpawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x26)
                    .findFirst()
                    .orElseThrow();

            // Keep the real R71A launcher on screen with Sonic safely out of its ball's path.
            sonic.setCentreX((short) (launcherSpawn.x() - 0x48));
            sonic.setCentreY((short) launcherSpawn.y());
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            runner.stepIdleFrames(1);
            int launcherCount = placedJumpSpikeLaunchers(objects).size();
            assertTrue(launcherCount >= 1, "at least one real R71A jump spike ball launcher is active");
            // Step to 2 frames before the launchers' $96-frame spawn period expires.
            for (int i = 0; i < 0x96 - 3; i++) {
                sonic.setCentreX((short) (launcherSpawn.x() - 0x48));
                sonic.setCentreY((short) launcherSpawn.y());
                sonic.setXSpeed((short) 0);
                sonic.setYSpeed((short) 0);
                runner.stepIdleFrames(1);
                assertTrue(activeJumpSpikeBalls(objects).isEmpty(), "no early ball before $96 frames");
            }
            var beforeSpawn = rewind.capture();

            // Wait for the active real launchers to spawn their dynamic balls.
            int framesUntilSpawn = 0;
            while (activeJumpSpikeBalls(objects).isEmpty() && framesUntilSpawn < 10) {
                runner.stepIdleFrames(1);
                framesUntilSpawn++;
            }
            List<ObjJumpSpikeBall> ballsAtSpawn = activeJumpSpikeBalls(objects);
            assertEquals(launcherCount, ballsAtSpawn.size(), "each active launcher spawns one dynamic ball");
            List<Integer> spawnedSlots = ballsAtSpawn.stream().map(AbstractObjectInstance::getSlotIndex).toList();

            // Advance into routine 6 (sweep) while keeping the camera framed on the launcher.
            for (int i = 0; i < 80 && activeJumpSpikeBalls(objects).stream().noneMatch(b -> b.routine() == 6); i++) {
                sonic.setCentreX((short) (launcherSpawn.x() - 0x48));
                sonic.setCentreY((short) launcherSpawn.y());
                sonic.setXSpeed((short) 0);
                sonic.setYSpeed((short) 0);
                runner.stepIdleFrames(1);
            }
            // Step two more frames into sweep for active acceleration and displacement.
            runner.stepIdleFrames(2);
            List<ObjJumpSpikeBall> sweepBalls = activeJumpSpikeBalls(objects);
            assertEquals(launcherCount, sweepBalls.size(), "all active dynamic balls reach sweep");
            for (ObjJumpSpikeBall ball : sweepBalls) {
                assertEquals(6, ball.routine());
                assertEquals(0xB5, ball.getCollisionFlags());
                assertTrue(ball.isOnScreenForTouch(), "ball is on screen for touch before capture");
            }

            var midSweep = rewind.capture();
            List<String> expectedOrder = executionOrderSignature(objects);
            List<BallSample> expectedAtCapture = sweepBalls.stream().map(BallSample::of).toList();

            // Record forward-only trajectory through natural self-deletion.
            List<List<BallSample>> forwardTrajectory = new ArrayList<>();
            for (int i = 0; i < 80; i++) {
                runner.stepIdleFrames(1);
                List<ObjJumpSpikeBall> live = activeJumpSpikeBalls(objects);
                if (live.isEmpty()) {
                    break;
                }
                assertTrue(live.size() <= launcherCount, "no duplicate balls during forward sweep");
                forwardTrajectory.add(live.stream().map(BallSample::of).toList());
            }
            assertFalse(forwardTrajectory.isEmpty(), "balls must continue sweeping after capture");
            assertTrue(activeJumpSpikeBalls(objects).isEmpty(), "balls must delete naturally after crossing start");
            // Verify velocity/acceleration actually moved the balls during forward sweep.
            assertTrue(forwardTrajectory.stream().anyMatch(frame -> !frame.equals(expectedAtCapture)),
                    "balls must move along their axis during sweep");

            // Full registry restore at midSweep: verify execution order, slots, positions, velocities/trajectories, and cleanup.
            rewind.restore(midSweep);
            assertEquals(expectedOrder, executionOrderSignature(objects), "execution order after midSweep restore");
            List<ObjJumpSpikeBall> restoredBalls = activeJumpSpikeBalls(objects);
            assertEquals(launcherCount, restoredBalls.size(),
                    "restored active dynamic jump spike balls must not be lost or duplicated");
            assertEquals(expectedAtCapture, restoredBalls.stream().map(BallSample::of).toList());

            for (int i = 0; i < forwardTrajectory.size(); i++) {
                runner.stepIdleFrames(1);
                List<ObjJumpSpikeBall> live = activeJumpSpikeBalls(objects);
                assertEquals(forwardTrajectory.get(i), live.stream().map(BallSample::of).toList(),
                        "ball state on replayed frame " + i);
            }
            runner.stepIdleFrames(1);
            assertTrue(activeJumpSpikeBalls(objects).isEmpty(),
                    "restored balls delete on the exact same frame with no orphan");

            // Verify a restored ball's hazard actually hurts Sonic through live touch response.
            rewind.restore(midSweep);
            ObjJumpSpikeBall hazardBall = activeJumpSpikeBalls(objects).getFirst();
            assertEquals(0xB5, hazardBall.getCollisionFlags());
            assertTrue(hazardBall.isOnScreenForTouch(), "restored ball retains on-screen touch flag");
            sonic.setRingCount(5);
            sonic.setInvulnerableFrames(0);
            sonic.setHurt(false);
            sonic.setCentreX((short) hazardBall.getX());
            sonic.setCentreY((short) hazardBall.getY());
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            boolean hurt = false;
            for (int i = 0; i < 3 && !hurt; i++) {
                runner.stepIdleFrames(1);
                hurt = sonic.isHurt() || sonic.getRingCount() < 5;
            }
            assertTrue(hurt, "restored dynamic jump spike ball must remain an active hurt hazard");

            // Rewind to before the balls spawned: no orphaned ball, and normal respawn repeats identically.
            rewind.restore(beforeSpawn);
            assertTrue(activeJumpSpikeBalls(objects).isEmpty(), "no orphaned ball after rewinding before spawn");
            for (int i = 0; i < framesUntilSpawn; i++) {
                runner.stepIdleFrames(1);
            }
            List<ObjJumpSpikeBall> respawned = activeJumpSpikeBalls(objects);
            assertEquals(launcherCount, respawned.size(), "launchers respawn once each after pre-spawn rewind");
            assertEquals(spawnedSlots, respawned.stream().map(AbstractObjectInstance::getSlotIndex).toList(),
                    "respawned balls reuse the same slots");
        }
    }

    @Test
    void boosterFallingPieceRewindRestoresExecutionOrderPositionVelocityAndCleanup() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            bootR71A(boot, disc);
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            waitForControl(runner, level);

            ObjectSpawn boosterSpawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x08 && o.subtype() == 0)
                    .findFirst()
                    .orElseThrow();

            // Place grounded Sonic near the real R71A booster without overlapping it yet.
            sonic.setCentreX((short) (boosterSpawn.x() - 0x40));
            sonic.setCentreY((short) boosterSpawn.y());
            sonic.setAir(false);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            sonic.setDirection(Direction.RIGHT);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(1);

            ObjBooster placedBefore = placedBoosters(objects).stream()
                    .filter(b -> b.getSpawn().equals(boosterSpawn))
                    .findFirst()
                    .orElseThrow();
            assertEquals(2, placedBefore.routine());
            assertEquals(0, placedBefore.slideFramesLeft());
            assertTrue(fallingBoosterPieces(objects).isEmpty());

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var beforeTrigger = rewind.capture();

            // Overlap grounded Sonic with the booster to trigger real slide + falling piece + sparks.
            sonic.setCentreX((short) (boosterSpawn.x() - 8));
            sonic.setCentreY((short) boosterSpawn.y());
            sonic.setAir(false);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            var placement = com.openggf.game.LevelDebugPlacement.of(sonic.currentGameState());
            var before = placement.capture();
            var bounds = new com.openggf.game.LevelDebugPlacement.Bounds(camera.getMinY(), camera.getMaxYTarget());
            placement.restore(new com.openggf.game.LevelDebugPlacement.Snapshot(true, true, 0, 0, 1, bounds));
            try {
                assertTrue(!sonic.isDebugMode(), "native cursor leaves engine debug off");
                placedBefore.update(0, sonic);
                assertEquals(2, placedBefore.routine(), "cursor movement bypasses the launch");
                assertEquals(0, sonic.getXSpeed());
                assertTrue(fallingBoosterPieces(objects).isEmpty());
            } finally {
                placement.restore(before);
            }
            runner.stepIdleFrames(1);

            assertEquals(4, placedBefore.routine(), "booster enters slide routine on grounded overlap");
            assertEquals(0x1000, sonic.getXSpeed(), "booster throws Sonic right at $1000");

            // Step two more frames so the falling piece is in routine 6 with live horizontal drift and gravity.
            runner.stepIdleFrames(2);
            List<ObjBooster> piecesAtCapture = fallingBoosterPieces(objects);
            assertEquals(1, piecesAtCapture.size(), "booster spawns one falling piece");
            ObjBooster piece = piecesAtCapture.getFirst();
            assertEquals(6, piece.routine());
            assertEquals(-0x200, piece.xVel);
            assertTrue(piece.yVel < 0, "falling piece launches upward before gravity pulls it down");

            var duringFall = rewind.capture();
            List<String> expectedOrder = executionOrderSignature(objects);
            BoosterPieceSample expectedPieceAtCapture = BoosterPieceSample.of(piece);
            int expectedSlideAtCapture = placedBefore.slideFramesLeft();
            int expectedBoosterXAtCapture = placedBefore.getX();

            // Record forward-only trajectory until the falling piece falls below cameraY + $E8 and deletes.
            List<BoosterPieceSample> forwardPieces = new ArrayList<>();
            List<Integer> forwardSlides = new ArrayList<>();
            List<Integer> forwardBoosterXs = new ArrayList<>();
            for (int i = 0; i < 80; i++) {
                runner.stepIdleFrames(1);
                ObjBooster livePlaced = placedBoosters(objects).stream()
                        .filter(b -> b.getSpawn().equals(boosterSpawn))
                        .findFirst()
                        .orElseThrow();
                List<ObjBooster> livePieces = fallingBoosterPieces(objects);
                if (livePieces.isEmpty()) {
                    break;
                }
                assertEquals(1, livePieces.size(), "no duplicate booster falling piece during forward run");
                forwardPieces.add(BoosterPieceSample.of(livePieces.getFirst()));
                forwardSlides.add(livePlaced.slideFramesLeft());
                forwardBoosterXs.add(livePlaced.getX());
            }
            assertFalse(forwardPieces.isEmpty(), "falling piece must travel across multiple frames");
            assertTrue(fallingBoosterPieces(objects).isEmpty(), "falling piece deletes below camera bottom");

            // Full registry restore mid-fall: verify execution order, slot, position, velocity, and cleanup.
            rewind.restore(duringFall);
            assertEquals(expectedOrder, executionOrderSignature(objects), "execution order after booster mid-fall restore");
            List<ObjBooster> restoredPieces = fallingBoosterPieces(objects);
            assertEquals(1, restoredPieces.size(), "restored dynamic booster falling piece must not be lost or duplicated");
            assertEquals(expectedPieceAtCapture, BoosterPieceSample.of(restoredPieces.getFirst()));
            ObjBooster restoredPlaced = placedBoosters(objects).stream()
                    .filter(b -> b.getSpawn().equals(boosterSpawn))
                    .findFirst()
                    .orElseThrow();
            assertEquals(expectedSlideAtCapture, restoredPlaced.slideFramesLeft());
            assertEquals(expectedBoosterXAtCapture, restoredPlaced.getX());

            for (int i = 0; i < forwardPieces.size(); i++) {
                runner.stepIdleFrames(1);
                List<ObjBooster> livePieces = fallingBoosterPieces(objects);
                assertEquals(1, livePieces.size(), "single falling piece on replayed frame " + i);
                assertEquals(forwardPieces.get(i), BoosterPieceSample.of(livePieces.getFirst()),
                        "falling piece state on replayed frame " + i);
                ObjBooster livePlaced = placedBoosters(objects).stream()
                        .filter(b -> b.getSpawn().equals(boosterSpawn))
                        .findFirst()
                        .orElseThrow();
                assertEquals(forwardSlides.get(i), livePlaced.slideFramesLeft(), "booster slide on replayed frame " + i);
                assertEquals(forwardBoosterXs.get(i), livePlaced.getX(), "booster X on replayed frame " + i);
            }
            runner.stepIdleFrames(1);
            assertTrue(fallingBoosterPieces(objects).isEmpty(), "restored falling piece deletes on exact same frame");

            // Rewind to before trigger: no orphaned falling piece or sparks, booster back at rest.
            rewind.restore(beforeTrigger);
            assertTrue(fallingBoosterPieces(objects).isEmpty(), "no orphaned falling piece after pre-trigger rewind");
            assertTrue(objects.getActiveObjects().stream().noneMatch(o -> o instanceof ObjSparks && !o.isDestroyed()),
                    "no orphaned sparks after pre-trigger rewind");
            ObjBooster resetPlaced = placedBoosters(objects).stream()
                    .filter(b -> b.getSpawn().equals(boosterSpawn))
                    .findFirst()
                    .orElseThrow();
            assertEquals(2, resetPlaced.routine());
            assertEquals(0, resetPlaced.slideFramesLeft());
        }
    }

    private static void bootR71A(HeadlessGameBoot boot, CdDiscDataSource disc) throws Exception {
        var payload = CdStagePayload.R71A;
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
    }

    private static void waitForControl(HeadlessTestRunner runner, CdLevel level) {
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
            runner.stepIdleFrames(1);
        }
        assertFalse(level.flags().ctrlLocked, "R71A control should unlock after title card");
    }

    private static List<ObjJumpSpikeBall> placedJumpSpikeLaunchers(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof ObjJumpSpikeBall obj && !obj.isDestroyed() && obj.getCollisionFlags() == 0)
                .map(ObjJumpSpikeBall.class::cast)
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
    }

    private static List<ObjJumpSpikeBall> activeJumpSpikeBalls(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof ObjJumpSpikeBall ball && !ball.isDestroyed() && ball.getCollisionFlags() == 0xB5)
                .map(ObjJumpSpikeBall.class::cast)
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
    }

    private static List<ObjBooster> placedBoosters(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof ObjBooster b && !b.isDestroyed() && b.getSpawn().subtype() == 0)
                .map(ObjBooster.class::cast)
                .toList();
    }

    private static List<ObjBooster> fallingBoosterPieces(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof ObjBooster b && !b.isDestroyed() && b.getSpawn().subtype() != 0)
                .map(ObjBooster.class::cast)
                .toList();
    }

    private static List<String> executionOrderSignature(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof AbstractObjectInstance aoi && !aoi.isDestroyed())
                .map(AbstractObjectInstance.class::cast)
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .map(o -> o.getSlotIndex() + ":" + o.getLiveObjectId() + ":" + o.getClass().getSimpleName()
                        + ":" + o.getSpawn().subtype())
                .toList();
    }

    private record BallSample(int slot, int x, int y, int routine, int collisionFlags, boolean onScreenForTouch) {
        static BallSample of(ObjJumpSpikeBall ball) {
            return new BallSample(ball.getSlotIndex(), ball.getX(), ball.getY(),
                    ball.routine(), ball.getCollisionFlags(), ball.isOnScreenForTouch());
        }
    }

    private record BoosterPieceSample(int slot, int x, int y, int xSub, int ySub, int xVel, int yVel, int routine) {
        static BoosterPieceSample of(ObjBooster piece) {
            return new BoosterPieceSample(piece.getSlotIndex(), piece.getX(), piece.getY(),
                    piece.xSub, piece.ySub, piece.xVel, piece.yVel, piece.routine());
        }
    }
}
