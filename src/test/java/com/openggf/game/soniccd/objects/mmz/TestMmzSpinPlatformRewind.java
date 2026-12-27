package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rewind and forced-reconstruction regression checks for {@link MmzSpinPlatform}
 * covering path-mode dynamic followers (R81A), spin transition/release, parent-slot
 * retirement ({@code loc_20D4BC}), and timed-mode {@code CdAnimator} continuity.
 */
class TestMmzSpinPlatformRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();


    private record PlatformSnapshot(
            int slot,
            boolean child,
            int parentSlot,
            boolean pathMode,
            int routine,
            int timer,
            int pathIndex,
            int frameWord,
            int mapFrame,
            int[] animState,
            int x,
            int y,
            int xSpeed,
            int halfHeight) {
        @Override
        public boolean equals(Object o) {
            return o instanceof PlatformSnapshot other
                    && slot == other.slot
                    && child == other.child
                    && parentSlot == other.parentSlot
                    && pathMode == other.pathMode
                    && routine == other.routine
                    && timer == other.timer
                    && pathIndex == other.pathIndex
                    && frameWord == other.frameWord
                    && mapFrame == other.mapFrame
                    && Arrays.equals(animState, other.animState)
                    && x == other.x
                    && y == other.y
                    && xSpeed == other.xSpeed
                    && halfHeight == other.halfHeight;
        }

        @Override
        public int hashCode() {
            int r = Integer.hashCode(slot);
            r = 31 * r + routine;
            r = 31 * r + pathIndex;
            r = 31 * r + mapFrame;
            r = 31 * r + Arrays.hashCode(animState);
            return r;
        }
    }

    private record StepState(
            List<PlatformSnapshot> platforms,
            int sonicX,
            int sonicY,
            int sonicXSpeed,
            int sonicYSpeed,
            boolean sonicAir,
            boolean sonicOnObject,
            int sonicInteractSlot) {}

    @Test
    void pathModeDynamicFollowersSurviveRepeatedForcedReconstructionWithSolidContactMotionAndSpin() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            CdStagePayload payload = CdStagePayload.R81A;
            boot.boot(disc, new SonicCdGameModule(),
                    SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));

            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);

            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
                runner.stepIdleFrames(1);
            }
            assertFalse(level.flags().ctrlLocked, "R81A intro did not release control");

            ObjectSpawn leaderSpawn = level.getObjects().stream()
                    .filter(s -> s.objectId() == 0x2A && (s.subtype() & 0xFF) != 0 && s.x() >= 6200 && s.x() <= 6400)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No path-mode MmzSpinPlatform near x=6281 in R81A"));

            sonic.setCentreX((short) leaderSpawn.x());
            sonic.setCentreY((short) Math.max(0x40, leaderSpawn.y() - 0x40));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            // Step until the placed leader runs pathRoutine0 and spawns all 4 dynamic followers.
            List<MmzSpinPlatform> group = List.of();
            for (int i = 0; i < 8; i++) {
                runner.stepIdleFrames(1);
                group = platformsForOrigin(objects, leaderSpawn.x());
                if (group.size() == 5) {
                    break;
                }
            }
            assertEquals(5, group.size(), "Expected 1 placed leader + 4 dynamic path followers");

            MmzSpinPlatform leader = group.stream()
                    .filter(p -> !p.isChild())
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing placed leader"));
            List<MmzSpinPlatform> followers = group.stream()
                    .filter(MmzSpinPlatform::isChild)
                    .toList();
            assertEquals(4, followers.size(), "Expected 4 dynamic followers");
            for (MmzSpinPlatform follower : followers) {
                assertEquals(leader.getSlotIndex(), follower.parentSlot(), "Follower must record leader's native slot");
                assertTrue(follower.pathMode(), "Follower must be in path mode");
            }

            // Advance until the follower started at $10B is ~15 frames from spinning at pathIndex == $158.
            MmzSpinPlatform targetChild = followers.stream()
                    .filter(p -> p.pathIndex() >= 0x100 && p.pathIndex() < 0x158)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing follower approaching spin index $158"));
            int targetChildSlot = targetChild.getSlotIndex();

            for (int i = 0; i < 80; i++) {
                targetChild = platformInSlot(objects, targetChildSlot);
                assertNotNull(targetChild);
                if (targetChild.routine() == 4 && targetChild.pathIndex() >= 0x148 && targetChild.pathIndex() < 0x154) {
                    break;
                }
                sonic.setCentreX((short) leaderSpawn.x());
                sonic.setCentreY((short) Math.max(0x40, leaderSpawn.y() - 0x60));
                sonic.setAir(true);
                sonic.setYSpeed((short) 0);
                runner.stepIdleFrames(1);
            }
            targetChild = platformInSlot(objects, targetChildSlot);
            assertNotNull(targetChild);
            assertEquals(4, targetChild.routine(), "Target follower should be in solid routine 4");
            assertTrue(targetChild.pathIndex() >= 0x148 && targetChild.pathIndex() < 0x156,
                    "Unexpected pathIndex before landing: " + targetChild.pathIndex());

            // Land Sonic on top of the dynamic follower so DefaultSolidExecutionRegistry holds a required DYNAMIC ref.
            sonic.setCentreX((short) targetChild.getX());
            sonic.setCentreY((short) (targetChild.getY() - 5 - sonic.getYRadius() - 2));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0x100);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);

            boolean landed = false;
            for (int i = 0; i < 8; i++) {
                runner.stepIdleFrames(1);
                targetChild = platformInSlot(objects, targetChildSlot);
                assertNotNull(targetChild);
                if (objects.hasObjectStandingBit(sonic, targetChild)) {
                    landed = true;
                    break;
                }
            }
            assertTrue(landed, "Sonic did not establish solid standing contact on dynamic MmzSpinPlatform follower");

            // Force fresh reconstruction on every restore.
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            List<MmzSpinPlatform> originalsBeforeSpin = platformsForOrigin(objects, leaderSpawn.x());
            List<Integer> expectedSlots = originalsBeforeSpin.stream().map(MmzSpinPlatform::getSlotIndex).toList();
            var snapRiding = rewind.capture();
            StepState stateAtCapture = sample(objects, leaderSpawn.x(), sonic);

            // Unrewound reference: ride moving follower -> hit pathIndex $158 -> release Sonic -> spin in routine 6.
            List<StepState> reference = new ArrayList<>();
            int startX = targetChild.getX();
            int startY = targetChild.getY();
            boolean sawTrackMotion = false;
            boolean sawSpinAndRelease = false;
            boolean sawSpinFrameAdvance = false;
            for (int step = 0; step < 30; step++) {
                runner.stepIdleFrames(1);
                StepState frame = sample(objects, leaderSpawn.x(), sonic);
                reference.add(frame);
                MmzSpinPlatform liveChild = platformInSlot(objects, targetChildSlot);
                assertNotNull(liveChild);
                if (liveChild.getX() != startX || liveChild.getY() != startY) {
                    sawTrackMotion = true;
                }
                if (liveChild.routine() == 6 && !objects.hasObjectStandingBit(sonic, liveChild)) {
                    sawSpinAndRelease = true;
                }
                if (liveChild.routine() == 6 && liveChild.mapFrame() > 0) {
                    sawSpinFrameAdvance = true;
                }
            }
            assertTrue(sawTrackMotion, "Dynamic follower did not move along SpinPlatform1Data track");
            assertTrue(sawSpinAndRelease, "Dynamic follower did not spin at $158 and release standing Sonic");
            assertTrue(sawSpinFrameAdvance, "Dynamic follower did not step frameWord/mapFrame in routine 6");

            // Repeated forced reconstruction from snapRiding (standing contact -> spin -> release).
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapRiding);
                List<MmzSpinPlatform> restoredGroup = platformsForOrigin(objects, leaderSpawn.x());
                assertEquals(5, restoredGroup.size(), "All 5 platforms must survive restore on pass " + pass);
                assertEquals(expectedSlots, restoredGroup.stream().map(MmzSpinPlatform::getSlotIndex).toList(),
                        "Native slot order changed on pass " + pass);
                for (int i = 0; i < 5; i++) {
                    assertNotSame(originalsBeforeSpin.get(i), restoredGroup.get(i),
                            "Expected forced reconstruction for platform " + i + " on pass " + pass);
                }
                MmzSpinPlatform restoredChild = platformInSlot(objects, targetChildSlot);
                assertNotNull(restoredChild);
                assertTrue(objects.hasObjectStandingBit(sonic, restoredChild),
                        "Standing contact on dynamic follower lost on restore pass " + pass);
                assertEquals(stateAtCapture, sample(objects, leaderSpawn.x(), sonic),
                        "Captured state mismatch on pass " + pass);

                for (int step = 0; step < reference.size(); step++) {
                    runner.stepIdleFrames(1);
                    assertEquals(reference.get(step), sample(objects, leaderSpawn.x(), sonic),
                            "Path/spin divergence at pass " + pass + " step " + step);
                }
            }

            // Capture mid-spin (routine 6) and force-reconstruct repeatedly as well.
            MmzSpinPlatform spinningChild = platformInSlot(objects, targetChildSlot);
            assertNotNull(spinningChild);
            assertEquals(6, spinningChild.routine());
            var snapMidSpin = rewind.capture();
            List<StepState> spinContinuation = new ArrayList<>();
            for (int step = 0; step < 12; step++) {
                runner.stepIdleFrames(1);
                spinContinuation.add(sample(objects, leaderSpawn.x(), sonic));
            }
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapMidSpin);
                MmzSpinPlatform restoredSpinning = platformInSlot(objects, targetChildSlot);
                assertNotNull(restoredSpinning);
                assertNotSame(spinningChild, restoredSpinning);
                assertEquals(6, restoredSpinning.routine());
                for (int step = 0; step < spinContinuation.size(); step++) {
                    runner.stepIdleFrames(1);
                    assertEquals(spinContinuation.get(step), sample(objects, leaderSpawn.x(), sonic),
                            "Mid-spin divergence at pass " + pass + " step " + step);
                }
            }

            // Verify native parent-slot retirement (loc_20D4BC): unloading the leader retires all restored children.
            sonic.setCentreX((short) 0x80);
            sonic.setCentreY((short) 1696);
            camera.updatePosition(true);
            for (int i = 0; i < 4; i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(platformsForOrigin(objects, leaderSpawn.x()).isEmpty(),
                    "Restored dynamic followers must retire once their leader despawns from parentSlot");
        }
    }

    @Test
    void timedModePlatformAndAnimatorSurviveRepeatedForcedReconstructionAcrossSpinRelease() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            CdStagePayload payload = CdStagePayload.R81A;
            boot.boot(disc, new SonicCdGameModule(),
                    SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));

            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);

            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
                runner.stepIdleFrames(1);
            }
            assertFalse(level.flags().ctrlLocked, "R81A intro did not release control");

            // Use a real timed-mode MmzSpinPlatform near R81A start (subtype == 0).
            ObjectSpawn timedSpawn = level.getObjects().stream()
                    .filter(s -> s.objectId() == 0x2A && (s.subtype() & 0xFF) == 0 && s.x() < 600)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No timed MmzSpinPlatform near R81A start"));

            sonic.setCentreX((short) timedSpawn.x());
            sonic.setCentreY((short) (timedSpawn.y() - 5 - sonic.getYRadius() - 2));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0x100);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            MmzSpinPlatform timed = null;
            for (int i = 0; i < 16; i++) {
                runner.stepIdleFrames(1);
                timed = objects.getActiveObjects().stream()
                        .filter(MmzSpinPlatform.class::isInstance)
                        .map(MmzSpinPlatform.class::cast)
                        .filter(p -> p.getSpawn().equals(timedSpawn))
                        .findFirst()
                        .orElse(null);
                if (timed != null && timed.routine() == 4 && objects.hasObjectStandingBit(sonic, timed)) {
                    break;
                }
            }
            assertNotNull(timed, "Timed MmzSpinPlatform did not spawn");
            assertFalse(timed.pathMode(), "Timed platform must not be in path mode");
            assertEquals(4, timed.routine());
            assertTrue(objects.hasObjectStandingBit(sonic, timed), "Sonic did not stand on timed platform");
            int timedSlot = timed.getSlotIndex();

            // Advance until timer is ~6 frames from spinning (timer == 0 -> routine 6 + CdAnimator).
            for (int i = 0; i < 120 && timed.timer() > 6; i++) {
                runner.stepIdleFrames(1);
                timed = platformInSlot(objects, timedSlot);
                assertNotNull(timed);
            }
            assertTrue(timed.timer() > 0 && timed.timer() <= 6, "Unexpected timer before spin: " + timed.timer());
            assertTrue(objects.hasObjectStandingBit(sonic, timed), "Sonic should still be standing before timer expires");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapBeforeSpin = rewind.capture();
            MmzSpinPlatform originalBeforeSpin = timed;

            // Step into routine 6 (CdAnimator active, Sonic released) until mid-spin (mapFrame > 0).
            List<StepState> spinRef = new ArrayList<>();
            int midSpinStep = -1;
            boolean sawRelease = false;
            boolean sawReturnTo2 = false;
            for (int step = 0; step < 60; step++) {
                runner.stepIdleFrames(1);
                MmzSpinPlatform live = platformInSlot(objects, timedSlot);
                assertNotNull(live);
                spinRef.add(sample(objects, timedSpawn.x(), sonic));
                if (live.routine() == 6 && !objects.hasObjectStandingBit(sonic, live)) {
                    sawRelease = true;
                }
                if (midSpinStep < 0 && live.routine() == 6 && live.mapFrame() > 0 && live.animator() != null) {
                    midSpinStep = step;
                }
                if (sawRelease && live.routine() == 2) {
                    sawReturnTo2 = true;
                    break;
                }
            }
            assertTrue(sawRelease, "Timed spin did not release standing Sonic");
            assertTrue(midSpinStep >= 0, "Timed spin did not animate non-zero mapFrame via CdAnimator");
            assertTrue(sawReturnTo2, "Timed spin did not complete and return to routine 2");

            // Repeated forced reconstruction from before spin AND mid-spin (verifying CdAnimator.StageRewind).
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapBeforeSpin);
                MmzSpinPlatform restored = platformInSlot(objects, timedSlot);
                assertNotNull(restored);
                assertNotSame(originalBeforeSpin, restored);
                assertTrue(objects.hasObjectStandingBit(sonic, restored));
                for (int step = 0; step < spinRef.size(); step++) {
                    runner.stepIdleFrames(1);
                    assertEquals(spinRef.get(step), sample(objects, timedSpawn.x(), sonic),
                            "Timed spin divergence at pass " + pass + " step " + step);
                }
            }

            // Capture mid-spin with active CdAnimator and force-reconstruct twice to prove animator cursor fidelity.
            rewind.restore(snapBeforeSpin);
            for (int step = 0; step <= midSpinStep; step++) {
                runner.stepIdleFrames(1);
            }
            MmzSpinPlatform midSpinOriginal = platformInSlot(objects, timedSlot);
            assertNotNull(midSpinOriginal);
            assertEquals(6, midSpinOriginal.routine());
            assertNotNull(midSpinOriginal.animator(), "Expected live CdAnimator mid-spin");
            var snapMidSpin = rewind.capture();
            List<StepState> tailRef = spinRef.subList(midSpinStep + 1, spinRef.size());

            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapMidSpin);
                MmzSpinPlatform restored = platformInSlot(objects, timedSlot);
                assertNotNull(restored);
                assertNotSame(midSpinOriginal, restored);
                assertNotNull(restored.animator(), "CdAnimator.StageRewind must restore animator mid-spin");
                for (int step = 0; step < tailRef.size(); step++) {
                    runner.stepIdleFrames(1);
                    assertEquals(tailRef.get(step), sample(objects, timedSpawn.x(), sonic),
                            "Mid-spin animator divergence at pass " + pass + " step " + step);
                }
            }
        }
    }

    private static List<MmzSpinPlatform> platformsForOrigin(ObjectManager objects, int originX) {
        return objects.getActiveObjects().stream()
                .filter(MmzSpinPlatform.class::isInstance)
                .map(MmzSpinPlatform.class::cast)
                .filter(p -> p.despawnX() == originX)
                .sorted(Comparator.comparingInt(MmzSpinPlatform::getSlotIndex))
                .toList();
    }

    private static MmzSpinPlatform platformInSlot(ObjectManager objects, int slot) {
        return objects.getActiveObjects().stream()
                .filter(MmzSpinPlatform.class::isInstance)
                .map(MmzSpinPlatform.class::cast)
                .filter(p -> p.getSlotIndex() == slot)
                .findFirst()
                .orElse(null);
    }

    private static StepState sample(ObjectManager objects, int originX, AbstractPlayableSprite sonic) {
        List<PlatformSnapshot> platforms = platformsForOrigin(objects, originX).stream()
                .map(p -> new PlatformSnapshot(
                        p.getSlotIndex(),
                        p.isChild(),
                        p.parentSlot(),
                        p.pathMode(),
                        p.routine(),
                        p.timer(),
                        p.pathIndex(),
                        p.frameWord(),
                        p.mapFrame(),
                        p.animator() != null ? p.animator().scriptState() : null,
                        p.getX(),
                        p.getY(),
                        p.solidXVelocity(),
                        p.getOnScreenHalfHeight()))
                .toList();
        return new StepState(
                platforms,
                sonic.getCentreX(),
                sonic.getCentreY(),
                sonic.getXSpeed(),
                sonic.getYSpeed(),
                sonic.getAir(),
                sonic.isOnObject(),
                sonic.getInteractSlotIndex());
    }
}
