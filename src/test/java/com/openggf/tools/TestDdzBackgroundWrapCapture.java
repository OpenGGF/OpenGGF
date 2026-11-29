package com.openggf.tools;

import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Checks DDZ pixels through the gameplay renderer and its retained GL state. */
@RequiresRom(SonicGame.SONIC_3K)
class TestDdzBackgroundWrapCapture {
    @Test void restoringThePatternJournalReplaysTheSameDdzPixels() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null,
                "1111111", false, false, null, null);
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of(
                "src/test/resources/routes/s3k/ddz-super-fresh-320.bk2"));
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 12, 0, settings);
            assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
            session.restoreInputHistory(movie.getFrame(0));
            var context = SessionManager.getCurrentGameplayMode();
            var registry = context.getRewindRegistry();
            var queue = context.getKosinskiModuleQueue();
            int frame = 1;
            KosinskiModuleQueue.Snapshot journal = queue.capture();
            while (journal.appliedWrites().isEmpty() && frame < 600) {
                session.step(movie.getFrame(frame++));
                journal = queue.capture();
            }
            assertFalse(journal.appliedWrites().isEmpty(), "DDZ must have published real pattern art");
            var checkpoint = registry.capture();
            var host = session.captureHostState();
            var checkpointPixels = session.render();
            int end = frame + 45;
            for (int i = frame; i < end; i++) session.step(movie.getFrame(i));
            var expectedJournal = queue.capture();
            var expectedPixels = session.render();
            assertFalse(Arrays.equals(checkpointPixels.pixels(), expectedPixels.pixels()),
                    "the continuation must reach a different rendered picture");

            registry.restore(checkpoint);
            session.restoreHostState(host);
            assertEquals(journal, queue.capture());
            assertArrayEquals(checkpointPixels.pixels(), session.render().pixels());
            for (int i = frame; i < end; i++) session.step(movie.getFrame(i));
            assertEquals(expectedJournal, queue.capture());
            assertArrayEquals(expectedPixels.pixels(), session.render().pixels());
        }
    }

    @Test void chaseCloudsRepeatWithoutAnUnrenderedFboColumn() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, null, null,
                "1111111", false, false, null, null);
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of(
                "src/test/resources/routes/s3k/ddz-super-fresh-800.bk2"));
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 12, 0, settings);
            for (int frame = 0; frame <= 8400; frame++) session.step(movie.getFrame(frame));
            session.render();
            // No sprites intersect this cloud strip; repeat rendering must preserve its pixels.
            for (int pass = 0; pass < 3; pass++) {
                var image = session.render(false);
                for (int y = 160; y < 200; y++) for (int x = 128; x < 160; x++)
                    assertEquals(image.argb(x, y), image.argb(x + 512, y),
                            "512px plane period at x=" + x + " y=" + y + " pass=" + pass);
            }
        }
    }
}
