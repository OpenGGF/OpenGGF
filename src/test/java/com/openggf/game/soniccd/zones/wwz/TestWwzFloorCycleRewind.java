package com.openggf.game.soniccd.zones.wwz;

import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.wwz.ObjBouncePlatform;
import com.openggf.game.soniccd.player.SonicCdPhysicsProvider;
import com.openggf.level.LevelManager;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral rewind checks for Wacky Workbench's palette-cycle clock ({@code palCycleTimers} /
 * {@code palCycleSteps}, {@code Level/_Definitions.inc:319-320}) driving {@link ObjBouncePlatform},
 * {@link WwzPlayerProfile}'s bouncy floor check, and stage palette cycling.
 */
class TestWwzFloorCycleRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();


    private static final int BOUNCE_PLATFORM_ID = 0x23;
    private static final int PAST_OFF_STEP = 0x3C;
    private static final int PRESENT_OFF_STEP = 0x5A;
    private static final int BOUNCE_BLOCK_ID = 0x21F;
    private static final int FLOOR_BOUNCE_Y_SPEED = -0x1600;
    private static final int DISCARDED_UPDATES = 120;

    @Test
    void r61bRowZeroAndBouncePlatformRestoreIdenticallyAfterDiscardedFrames() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R61B),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R61B));
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();

            // Row-0 capture immediately after boot, before afterMovementMode has run once.
            var rowZeroSnapshot = rewind.capture();
            var cycle = (WwzPaletteCycle) levels.getAnimatedPaletteManager();
            var startingState = cycle.captureState();
            assertEquals(startingState, cycle.captureState(), "unchanged clocks yield equivalent snapshots");
            ClockSample rowZeroClock = ClockSample.of(levels, level);
            // FixBugs=0: timers/steps start at 0, so the boot frame's first CycleColor steps to 1 and reloads timer 1.
            assertEquals(1, rowZeroClock.floorFlashStep(), "palCycleSteps+3 steps to 1 on the boot update");
            assertEquals(1, rowZeroClock.t3(), "palCycleTimers+3 reloads to 1 on the boot update");

            List<ClockSample> expectedFromRowZero = new ArrayList<>(DISCARDED_UPDATES);
            for (int i = 0; i < DISCARDED_UPDATES; i++) {
                runner.stepIdleFrames(1);
                expectedFromRowZero.add(ClockSample.of(levels, level));
            }
            assertNotEquals(rowZeroClock, expectedFromRowZero.getLast(),
                    "clock must advance during 120 discarded updates from row 0");

            assertNotEquals(startingState, cycle.captureState(), "the earlier capture stays independent");
            rewind.restore(rowZeroSnapshot);
            assertEquals(startingState, cycle.captureState(), "all seven timers and steps restore");
            assertEquals(rowZeroClock, ClockSample.of(levels, level),
                    "restoring to row 0 after 120 discarded frames restores the initial timers and steps");
            for (int i = 0; i < expectedFromRowZero.size(); i++) {
                runner.stepIdleFrames(1);
                assertEquals(expectedFromRowZero.get(i), ClockSample.of(levels, level),
                        "row-0 replay clock mismatch on frame " + i);
            }

            // Finish title card and place Sonic near a real R61B bounce platform (0x23).
            waitForControl(runner, level, CdStagePayload.R61B);
            var objects = levels.getObjectManager();
            ObjectSpawn platformSpawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == BOUNCE_PLATFORM_ID)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected a bounce platform (0x23) in R61B"));

            parkSonic(sonic, platformSpawn.x() - 0x60, platformSpawn.y() - 0x40);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(2);

            ObjBouncePlatform initialPlatform = findPlatform(objects, platformSpawn);
            assertNotNull(initialPlatform, "R61B bounce platform must be active");

            var snapshot = rewind.capture();
            ClockSample capturedClock = ClockSample.of(levels, level);
            PlatformSample capturedPlatform = PlatformSample.of(initialPlatform);

            // Advance until the platform is waiting in MAIN (routine 2) during the $3C off-step,
            // or capture right after spawn when the off-step holds it on the floor.
            int frames = 190;
            List<FrameSample> expected = new ArrayList<>(frames);
            boolean sawWaitingOnOffStep = false;
            boolean sawBounced = false;
            boolean sawPaletteOwner = false;

            for (int i = 0; i < frames; i++) {
                parkSonic(sonic, platformSpawn.x() - 0x60, platformSpawn.y() - 0x40);
                runner.stepIdleFrames(1);
                ObjBouncePlatform live = findPlatform(objects, platformSpawn);
                assertNotNull(live, "platform must remain active on forward frame " + i);
                ClockSample clock = ClockSample.of(levels, level);
                PlatformSample platform = PlatformSample.of(live);
                expected.add(new FrameSample(clock, platform));
                if (clock.floorFlashStep() == PAST_OFF_STEP && platform.routine() == 2) sawWaitingOnOffStep = true;
                if (platform.routine() == 4) sawBounced = true;
                if ("scd.wwz.paletteCycle".equals(
                        GameServices.paletteOwnershipRegistry().ownerAt(PaletteSurface.NORMAL, 3, 1))) {
                    sawPaletteOwner = true;
                }
            }
            assertTrue(sawWaitingOnOffStep, "platform must wait in MAIN (routine 2) while R61B is on off-step $3C");
            assertTrue(sawBounced, "platform must launch into BOUNCED (routine 4) once off-step $3C ends");
            assertTrue(sawPaletteOwner, "WwzPaletteCycle must keep writing through PaletteOwnershipRegistry");
            assertNotEquals(capturedClock, expected.getLast().clock(), "clock must advance across forward frames");

            // Mutate an unrelated palette color and fill boss timers before restore to verify both
            // PaletteColorStateAdapter ownership and full palCycleTimers[0..5] restoration.
            Palette line0 = level.getPalette(0);
            int savedLine0Color1 = rgb(line0, 1);
            line0.colors[1].r = (byte) 0xEE;
            line0.colors[1].g = (byte) 0x22;
            line0.colors[1].b = (byte) 0xCC;
            WwzStageState.fillPaletteCycleTimers(levels, 0x80);
            assertEquals(0x80, WwzStageState.paletteCycleTimer(levels, 5));

            rewind.restore(snapshot);

            assertEquals(capturedClock, ClockSample.of(levels, level),
                    "clock timers, floorFlashStep and palette color $31 must match snapshot immediately on restore");
            assertEquals(savedLine0Color1, rgb(line0, 1),
                    "unrelated palette color must stay restored by PaletteColorStateAdapter");
            assertEquals(0, WwzStageState.paletteCycleTimer(levels, 5),
                    "boss-written timer slot 5 must restore to snapshot value");
            ObjBouncePlatform restoredPlatform = findPlatform(objects, platformSpawn);
            assertNotNull(restoredPlatform);
            assertEquals(capturedPlatform, PlatformSample.of(restoredPlatform),
                    "platform state must match snapshot immediately on restore");

            for (int i = 0; i < expected.size(); i++) {
                parkSonic(sonic, platformSpawn.x() - 0x60, platformSpawn.y() - 0x40);
                runner.stepIdleFrames(1);
                ObjBouncePlatform live = findPlatform(objects, platformSpawn);
                assertNotNull(live, "platform must remain active on replayed frame " + i);
                FrameSample actual = new FrameSample(ClockSample.of(levels, level), PlatformSample.of(live));
                assertEquals(expected.get(i), actual, "R61B bounce platform / floor cycle mismatch on frame " + i);
            }
        }
    }

    @Test
    void r62bAndR61aBouncyFloorOffStepAndLaunchRestoreAfter120DiscardedFrames() throws Exception {
        var disc = DISC.borrow();
        verifyFloorBounceRestore(disc, CdStagePayload.R62B, PAST_OFF_STEP);
        verifyFloorBounceRestore(disc, CdStagePayload.R61A, PRESENT_OFF_STEP);
    }

    private static void verifyFloorBounceRestore(CdDiscDataSource disc, CdStagePayload stage, int offStep)
            throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, stage);
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();

            var provider = (SonicCdPhysicsProvider) GameServices.module().getPhysicsProvider();
            var profile = (WwzPlayerProfile) provider.stage().profile(level);
            int[] bounceSpot = findBouncyFloorPosition(level, profile, sonic);
            assertNotNull(bounceSpot, "Expected a reachable bouncy floor block (0x21F) in " + stage);
            int spotX = bounceSpot[0];
            int spotY = bounceSpot[1];

            // Advance until 2 frames remain in the off-step so the post-restore window observes
            // both a suppressed off-step frame and an active -$1600 launch.
            for (int i = 0; i < 240 && WwzStageState.floorFlashStep(levels) != offStep; i++) {
                parkSonic(sonic, spotX, spotY - 0x40);
                runner.stepIdleFrames(1);
            }
            assertEquals(offStep, WwzStageState.floorFlashStep(levels),
                    stage + " must reach floor flash off-step 0x" + Integer.toHexString(offStep));
            for (int i = 0; i < 80 && WwzStageState.paletteCycleTimer(levels, 3) > 2; i++) {
                parkSonic(sonic, spotX, spotY - 0x40);
                runner.stepIdleFrames(1);
            }

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = rewind.capture();

            List<FloorBounceSample> expected = runFloorBounceProbe(runner, levels, sonic, spotX, spotY, 8);
            assertTrue(expected.stream().anyMatch(s -> s.floorFlashStep() == offStep && s.ySpeed() != FLOOR_BOUNCE_Y_SPEED),
                    stage + " must suppress floor bounce during off-step 0x" + Integer.toHexString(offStep));
            assertTrue(expected.stream().anyMatch(s -> s.floorFlashStep() != offStep && s.ySpeed() == FLOOR_BOUNCE_Y_SPEED),
                    stage + " must launch player at -$1600 once off-step ends");

            for (int i = 0; i < DISCARDED_UPDATES; i++) {
                parkSonic(sonic, spotX, spotY - 0x40);
                runner.stepIdleFrames(1);
            }

            rewind.restore(snapshot);

            List<FloorBounceSample> replayed = runFloorBounceProbe(runner, levels, sonic, spotX, spotY, 8);
            assertEquals(expected, replayed,
                    stage + " floor bounce off-step and -$1600 launch must replay identically after 120 discarded frames");
        }
    }

    private static List<FloorBounceSample> runFloorBounceProbe(
            HeadlessTestRunner runner, LevelManager levels, AbstractPlayableSprite sonic,
            int spotX, int spotY, int frames) {
        List<FloorBounceSample> out = new ArrayList<>(frames);
        for (int i = 0; i < frames; i++) {
            parkSonic(sonic, spotX, spotY);
            runner.stepIdleFrames(1);
            out.add(new FloorBounceSample(WwzStageState.floorFlashStep(levels),
                    WwzStageState.paletteCycleTimer(levels, 3), sonic.getYSpeed(), sonic.getAir()));
        }
        return out;
    }

    private static int[] findBouncyFloorPosition(CdLevel level, WwzPlayerProfile profile, AbstractPlayableSprite sonic) {
        int maxX = Math.min(level.getMap().getWidth() * 256, 0x4000);
        int maxY = level.getMap().getHeight() * 256;
        int footOffset = sonic.getYRadius() + 2;
        for (int y = 0x80; y < maxY - 0x20; y += 16) {
            for (int x = 0x80; x < maxX - 0x20; x += 16) {
                int centreX = x + 8;
                int centreY = y - footOffset + 8;
                if (centreY < 0x60) continue;
                int left = profile.blockAt(level, centreX - sonic.getXRadius(), centreY + footOffset);
                int right = profile.blockAt(level, centreX + sonic.getXRadius(), centreY + footOffset);
                int above = profile.blockAt(level, centreX, centreY);
                if (left == BOUNCE_BLOCK_ID && right == BOUNCE_BLOCK_ID && above != BOUNCE_BLOCK_ID) {
                    return new int[] {centreX, centreY};
                }
            }
        }
        return null;
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload stage)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                SonicCdZoneRegistry.actIndex(stage));
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(GameServices.camera().getFocusedSprite());
        waitForControl(runner, level, stage);
        return runner;
    }

    private static void waitForControl(HeadlessTestRunner runner, CdLevel level, CdStagePayload stage) {
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
            runner.stepIdleFrames(1);
        }
        assertFalse(level.flags().ctrlLocked, stage + " control must unlock after title card");
    }

    private static ObjBouncePlatform findPlatform(ObjectManager objects, ObjectSpawn spawn) {
        for (var obj : objects.getActiveObjects()) {
            if (obj instanceof ObjBouncePlatform p && !p.isDestroyed() && spawn.equals(p.getSpawn())) {
                return p;
            }
        }
        return null;
    }

    private static void parkSonic(AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setAir(false);
        sonic.setRolling(false);
        sonic.setHurt(false);
        sonic.setDead(false);
    }

    private static int rgb(Palette palette, int index) {
        Palette.Color c = palette.colors[index];
        return ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
    }

    private record ClockSample(int floorFlashStep, int t0, int t1, int t2, int t3, int floorColorRgb) {
        static ClockSample of(LevelManager levels, CdLevel level) {
            return new ClockSample(
                    WwzStageState.floorFlashStep(levels),
                    WwzStageState.paletteCycleTimer(levels, 0),
                    WwzStageState.paletteCycleTimer(levels, 1),
                    WwzStageState.paletteCycleTimer(levels, 2),
                    WwzStageState.paletteCycleTimer(levels, 3),
                    rgb(level.getPalette(3), 1));
        }
    }

    private record PlatformSample(int y, int ySub, int yVel, int routine) {
        static PlatformSample of(ObjBouncePlatform p) {
            return new PlatformSample(p.objectY(), p.ySubpixel(), p.yVelocity(), p.routine());
        }
    }

    private record FrameSample(ClockSample clock, PlatformSample platform) { }

    private record FloorBounceSample(int floorFlashStep, int floorTimer, int ySpeed, boolean air) { }
}
