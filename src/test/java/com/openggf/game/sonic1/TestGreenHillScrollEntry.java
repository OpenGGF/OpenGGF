package com.openggf.game.sonic1;

import com.openggf.game.GameServices;
import com.openggf.game.dataselect.DataSelectPreviewCapture;
import com.openggf.game.internal.RetainedPlaneDescriptorSource;
import com.openggf.game.sonic1.credits.Sonic1CreditsManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A demo entry and a relocated thumbnail need a real scroll pass, even before gameplay runs. */
@RequiresRom(SonicGame.SONIC_1)
class TestGreenHillScrollEntry {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);

    @Test
    void firstReleaseKeepsWaterBelowTheLastGreenHillBackgroundRow() throws Exception {
        String rom = System.getProperty("sonic1.rev00.rom.path");
        assumeTrue(rom != null, "Sonic 1 REV00 cartridge");
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, 0x380, 0x60);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(Path.of(rom), 0, 1, settings);
            for (int i = 0; i < 30; i++) session.step(null);
            var picture = session.render();
            int boundary = 256 - GameServices.parallax().getVscrollFactorBG();
            assertTrue(boundary < picture.height(), "camera must expose the second layout row");
            // The centre column is clear of foreground scenery here.
            int x = picture.width() / 2;
            int water = picture.argb(x, boundary - 1);
            for (int y = boundary; y < picture.height(); y++) {
                assertEquals(water, picture.argb(x, y), "water at screen line " + y);
            }
        }
    }

    @Test
    void snappingTheCameraToTheBossLoadsBothGreenHillSceneryBands() throws Exception {
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 2, SETTINGS);
            session.step(null);
            var player = session.player();
            NativePositionOps.writeXPosPreserveSubpixel(player, 0x2A00);
            NativePositionOps.writeYPosPreserveSubpixel(player, 0x3AC);
            player.currentCamera().updatePosition(true);
            session.step(null);

            assertEquals(0x2960, player.currentCamera().getX());
            var level = GameServices.level();
            var plane = ((RetainedPlaneDescriptorSource) level.getZoneFeatureProvider()).backgroundPlane();
            var scroll = GameServices.parallax();
            // The mountains and hills use different parts of the layout at this camera position.
            for (int y : new int[]{64, 112}) {
                int left = -(short) scroll.getHScroll()[y - scroll.getVscrollFactorBG()];
                for (int x = left & ~7; x < left + 320; x += 8) {
                    assertEquals(level.getBackgroundTileDescriptorAtWorld(x, y), plane.descriptorAt(x, y),
                            "Green Hill background at " + x + ", " + y);
                }
            }
        }
    }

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
