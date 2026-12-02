package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestGhzBackgroundPeriodPixels {
    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void movingCloudsOutgrowTheInitialPeriodWithoutGrowingTheFramebuffer(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            for (int frame = 0; frame < 20; frame++) session.step(null);
            RgbaImage first = session.render(false);
            int initialCameraX = GameServices.camera().getX();
            var parallax = GameServices.parallax();
            var background = GameServices.graphics().getBackgroundRenderer();
            int initialAllocation = background.getFBOAllocWidth();
            int initialPeriod = parallax.getBgPeriodWidth();
            for (int frame = 20; frame < 1200; frame++) {
                session.step(null);
            }
            assertEquals(initialCameraX, GameServices.camera().getX());
            assertTrue(parallax.getBgPeriodWidth() >= 2048);
            assertTrue(parallax.getBgPeriodWidth() > initialPeriod);
            RgbaImage last = session.render(false);
            assertEquals(width, last.width());
            int changedCloudPixels = 0;
            for (int y = 0; y < 48; y++) {
                for (int x = 0; x < width; x++) {
                    if (first.argb(x, y) != last.argb(x, y)) changedCloudPixels++;
                }
            }
            assertTrue(changedCloudPixels > width, "clouds must visibly scroll with the stationary camera");
            assertEquals(initialAllocation, background.getFBOAllocWidth(),
                    "cloud scroll distance must not grow the raster target");
        }
    }
}
