package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.level.Pattern;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAiz1IntroArtRewind {
    private static final Bk2FrameInput RIGHT =
            new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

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

            var route = List.of(intro, queued, blocks, main);
            for (var restart : List.of(intro, queued, blocks, intro)) {
                replayFrom(session, restart.frame() - 1, route);
            }
        }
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
