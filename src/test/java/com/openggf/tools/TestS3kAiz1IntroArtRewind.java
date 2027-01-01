package com.openggf.tools;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.AbstractDataSelectProvider;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.objects.AizIntroArtLoader;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesAiz1Instance;
import com.openggf.level.Pattern;
import com.openggf.level.resources.PlcParser;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAiz1IntroArtRewind {
    @Test
    void planeIntroOwnsTheTransformationUntilKnucklesReturnsControl() throws Exception {
        AizIntroArtLoader.reset();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var player = session.player();
            for (int i = 0; i < 120; i++) session.step(null);
            assertTrue(player.isControlLocked());
            var saved = player.captureRewindState();
            player.setControlLocked(false);
            player.restoreRewindState(saved);
            var form = player.getSuperStateController();
            form.debugActivate();
            assertFalse(form.isSuper());
            assertFalse(form.activateFromMonitor());
            assertTrue(player.isObjectControlled());
            // After the punch the pad stays locked even though normal movement has resumed.
            for (int i = 0; i < 1000 && player.isObjectControlled(); i++) session.step(null);
            assertTrue(player.isControlLocked());
            assertFalse(player.isObjectControlled());
            form.debugActivate();
            assertFalse(form.isSuper());
            for (int i = 0; i < 1500 && player.isControlLocked(); i++) session.step(null);
            assertFalse(player.isControlLocked());
            form.debugActivate();
            assertTrue(form.isSuper());
        } finally {
            AizIntroArtLoader.reset();
        }
    }

    private static final Bk2FrameInput RIGHT =
            new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @Test
    void knucklesRunsThroughTheNativeMarginAfterHisSlotIsFreed() throws Exception {
        // A previous headless intro may still own renderers from a different atlas.
        AizIntroArtLoader.reset();
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "tails", "off", null, null, null,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var camera = GameServices.camera();
            for (int i = 0; i < 3000 && !camera.isLevelStarted(); i++) session.step(null);
            var objects = GameServices.level().getObjectManager();
            var knuckles = objects.getActiveObjects().stream()
                    .filter(CutsceneKnucklesAiz1Instance.class::isInstance).findFirst().orElseThrow();
            int x = knuckles.getX() - CameraPresentationAccess.leftWithShake(camera);
            int y = knuckles.getY() - camera.getYWithShake();
            assertTrue(x >= 320 && x < 360, "control must return at the native edge");
            // The first picture after slot retirement, then two points along the run.
            int elapsed = 0;
            for (int tick : new int[] {1, 8, 72}) {
                while (elapsed < tick) {
                    session.step(null);
                    elapsed++;
                }
                assertFalse(objects.getActiveObjects().contains(knuckles));
                var picture = session.render();
                var terrain = session.render(false);
                int centre = x + tick * (CutsceneKnucklesAiz1Instance.PACE_VELOCITY >> 8);
                int pixels = 0;
                for (int py = y - 16; py < y + 16; py++) {
                    for (int px = centre - 16; px < centre + 8; px++) {
                        if (picture.argb(px, py) != terrain.argb(px, py)) pixels++;
                    }
                }
                assertTrue(pixels > 0, "missing running sprite at x=" + centre);
            }
        } finally {
            AizIntroArtLoader.reset();
        }
    }

    @Test
    void runningRightAfterRewindReloadsMainTerrain() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_VHS_EFFECT, false);
            config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS, "unlimited");
            session.enableLiveRewind();
            session.declareNativeLevelStart();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            assertTrue(session.usesNullAudioBackend());

            var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getAizEvents();
            var camera = GameServices.camera();
            assertTrue(events.isIntroSpawned());
            assertFalse(camera.isLevelStarted());
            for (int i = 0; i < 3000 && !camera.isLevelStarted(); i++) session.step(null);
            assertTrue(camera.isLevelStarted(), "Sonic must finish the plane intro");

            // loc_1C4D0 (sonic3k.asm:38951-38968) queues both loads at camera X $1400.
            for (int i = 0; i < 300 && camera.getX() < 0x13E0; i++) session.step(RIGHT);
            assertTrue(camera.getX() >= 0x13E0 && camera.getX() < 0x1400);
            var intro = Picture.capture(session);

            // Capture the first forward picture after releasing rewind at each load boundary.
            for (int i = 0; i < 30 && !events.isIntroNormalRefreshPending(); i++) session.step(RIGHT);
            assertTrue(events.isIntroNormalRefreshPending());
            assertTrue(camera.getX() >= 0x1400);
            session.step(RIGHT);
            var queued = Picture.capture(session);

            for (int i = 0; i < 60 && !events.isBoundariesUnlocked(); i++) session.step(RIGHT);
            assertTrue(events.isBoundariesUnlocked());
            assertFalse(events.isIntroNormalRefreshPending());
            session.step(RIGHT);
            var blocks = Picture.capture(session);
            assertArrayEquals(intro.firstTerrainTile(), blocks.firstTerrainTile(), "art still in flight");

            for (int i = 0; i < 60; i++) session.step(RIGHT);
            var main = Picture.capture(session);
            assertFalse(Arrays.equals(intro.firstTerrainTile(), main.firstTerrainTile()), "main art must land");

            // PLC_SpikesSprings (sonic3k.asm:176377-176379) is already resident
            // before the swap. Replaying a blank range consistently would still be wrong.
            var spikes = new PlcParser.PlcEntry(Sonic3kConstants.ART_NEM_SPIKES_SPRINGS_ADDR,
                    Sonic3kConstants.ARTTILE_SPIKES_SPRINGS);
            var tiles = PlcParser.decompressEntry(GameServices.rom().getRom(), spikes);
            byte[] expected = new byte[tiles.length * Pattern.PATTERN_SIZE_IN_MEM];
            for (int i = 0; i < tiles.length; i++) {
                tiles[i].copyInto(expected, i * Pattern.PATTERN_SIZE_IN_MEM);
            }
            int start = spikes.tileIndex() * Pattern.PATTERN_SIZE_IN_MEM;
            var route = List.of(intro, queued, blocks, main);
            for (var picture : route) {
                assertArrayEquals(expected, Arrays.copyOfRange(picture.patterns(), start, start + expected.length),
                        "spike and spring art at frame " + picture.frame());
            }
            for (var restart : List.of(intro, queued, blocks, intro)) {
                replayFrom(session, restart.frame() - 1, route);
            }
        }
    }

    @Test
    void ringsDrawAndCollectAfterReturningFromBlueSpheres(@TempDir Path saves) throws Exception {
        // Data Select leaves a full bank of title art. The return load has a
        // smaller bank and reuses the space above it for the ring renderer.
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "tails", "off", null, null, null,
                null, true, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        var run = Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds");
        var inputs = new Bk2MovieLoader().load(run.resolve("s3k-sonic-tails-complete-emeralds.bk2")).getFrames();
        int start = TraceMetadata.load(run.resolve("aiz/metadata.json")).bk2FrameOffset();
        int resume = TraceMetadata.load(run.resolve("aiz_2/metadata.json")).bk2FrameOffset();
        String oldRoot = System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        try (var session = new GameplayCaptureSession(settings)) {
            startFromDataSelect(session, settings);
            var loop = session.loop();
            for (int i = start; i < resume && loop.getCurrentGameMode() != GameMode.SPECIAL_STAGE; i++) {
                session.step(inputs.get(i));
            }
            assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode(), "first giant ring");
            for (int i = 0; i < 2400 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) session.step(null);
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());

            var camera = GameServices.camera();
            assertEquals(320, camera.getWidth());
            assertTrue(CameraPresentationAccess.hasMargin(camera));
            // Stop before either player overlaps the first ring on the slope.
            int next = resume;
            while (camera.getX() < 0x1DA0 && next < resume + 240) session.step(inputs.get(next++));
            assertTrue(camera.getX() >= 0x1DA0, "did not reach the slope after the giant ring");
            var rings = GameServices.level().getRingManager();
            var ring = rings.getActiveSpawns().stream()
                    .filter(r -> r.x() == 0x1E90 && r.y() == 0x4D4).findFirst().orElseThrow();
            assertFalse(rings.isCollected(ring));
            int x = ring.x() - CameraPresentationAccess.leftWithShake(camera);
            int y = ring.y() - camera.getYWithShake();
            var frame = session.render();
            var terrain = session.render(false);
            int visible = 0;
            for (int py = y - 8; py < y + 8; py++) {
                for (int px = x - 8; px < x + 8; px++) {
                    if (frame.argb(px, py) != terrain.argb(px, py)) visible++;
                }
            }
            int before = session.player().getRingCount();
            while (!rings.isCollected(ring) && next < resume + 300) session.step(inputs.get(next++));
            assertTrue(rings.isCollected(ring));
            assertTrue(session.player().getRingCount() > before);
            assertTrue(visible > 0, "collectible ring was invisible on the slope after Blue Spheres");
        } finally {
            SessionSaveRequests.flushPendingSaves();
            if (oldRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, oldRoot);
        }
    }

    private static void startFromDataSelect(GameplayCaptureSession session,
                                            GameplayCaptureSession.Settings settings) throws Exception {
        GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
        session.startAtTitle();
        session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
        var loop = session.loop();
        assertInstanceOf(AbstractDataSelectProvider.class, loop.getDataSelectProvider()).initialize();
        loop.setGameMode(GameMode.DATA_SELECT);
        try (var input = MutatorGameplayCaptureTool.PresentationInput.install(loop)) {
            for (int i = 0; i < 60; i++) session.stepPresentation(null, input);
            session.stepPresentation(new Bk2FrameInput(0, 0, InputActionMasks.ACTION_A, false, "no save"), input);
            for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) {
                session.stepPresentation(null, input);
            }
        }
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
    }

    private static void replayFrom(GameplayCaptureSession session, int from, List<Picture> route) {
        var level = GameServices.level();
        session.holdLiveRewind(true);
        for (int i = 0; i < 180 && level.getFrameCounter() > from; i++) session.step(RIGHT);
        session.holdLiveRewind(false);
        assertEquals(from, level.getFrameCounter(), "held rewind must reach the target");
        for (var expected : route) {
            if (expected.frame() <= from) continue;
            for (int i = 0; i < 180 && level.getFrameCounter() < expected.frame(); i++) session.step(RIGHT);
            expected.assertReplay(session, from);
        }
    }

    private record Picture(int frame, CompositeSnapshot world, byte[] patterns, int[] pixels) {
        static Picture capture(GameplayCaptureSession session) {
            var manager = GameServices.level();
            var level = manager.getCurrentLevel();
            byte[] patterns = new byte[level.getPatternCount() * Pattern.PATTERN_SIZE_IN_MEM];
            for (int i = 0; i < level.getPatternCount(); i++) {
                level.getPattern(i).copyInto(patterns, i * Pattern.PATTERN_SIZE_IN_MEM);
            }
            int[] pixels = session.render(false).pixels();
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            return new Picture(manager.getFrameCounter(), registry.capture(), patterns, pixels);
        }

        byte[] firstTerrainTile() {
            int offset = 0xBE * Pattern.PATTERN_SIZE_IN_MEM;
            return Arrays.copyOfRange(patterns, offset, offset + Pattern.PATTERN_SIZE_IN_MEM);
        }

        void assertReplay(GameplayCaptureSession session, int from) {
            var actual = capture(session);
            assertEquals(frame, actual.frame);
            assertArrayEquals(patterns, actual.patterns, "resident tiles at frame " + frame);
            assertArrayEquals(pixels, actual.pixels, "terrain picture at frame " + frame);
            new RewindDeterminismAuditor(message -> fail(message)).report(from, frame, world, actual.world);
        }
    }
}
