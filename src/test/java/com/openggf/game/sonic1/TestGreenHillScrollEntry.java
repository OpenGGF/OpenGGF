package com.openggf.game.sonic1;

import com.openggf.game.GameServices;
import com.openggf.game.dataselect.DataSelectPreviewCapture;
import com.openggf.game.sonic1.credits.Sonic1CreditsManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** A demo entry and a relocated thumbnail need a real scroll pass, even before gameplay runs. */
@RequiresRom(SonicGame.SONIC_1)
class TestGreenHillScrollEntry {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);

    @Test
    void creditsPublishTheFirstCloudTickAtTheFinalCameraBeforeFadeIn() throws Exception {
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, SETTINGS);
            var camera = GameServices.camera();
            camera.setX((short) 4960);
            camera.setY((short) 576);
            var credits = new Sonic1CreditsManager();
            credits.onDemoZoneLoaded();

            assertFalse(credits.shouldRunDemoGameplay());
            var scroll = GameServices.parallax();
            assertEquals(-4961, (short) scroll.getHScroll()[0], "First cloud tick on the credits entry");
            assertEquals(14, scroll.getVscrollFactorBG(), "Vertical scroll follows the final camera");
            GameServices.level().recomputeParallaxOnlyForCurrentFrame();
            assertEquals(-4961, (short) scroll.getHScroll()[0], "Drawing the same frame twice adds no drift");
        }
    }

    @Test
    void dataSelectPublishesTheMovedCameraBeforeReadingTheThumbnail() throws Exception {
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, SETTINGS);
            // The cache requests the picture off-thread. This test owns the render thread.
            var image = CompletableFuture.supplyAsync(() -> DataSelectPreviewCapture.capture(0, 8232, 798))
                    .orTimeout(15, TimeUnit.SECONDS);
            while (!image.isDone()) {
                GameServices.graphics().runPendingRenderThreadTasks();
                if (!image.isDone()) TimeUnit.MILLISECONDS.sleep(1);
            }
            assertNotNull(image.join());
            var scroll = GameServices.parallax();
            assertEquals(8232, GameServices.camera().getX());
            assertEquals(3087, scroll.getBgCameraX(), "Mountains follow 3/8 of the camera move");
            assertEquals(11, scroll.getVscrollFactorBG());
        }
    }
}
