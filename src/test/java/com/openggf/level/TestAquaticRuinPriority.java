package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestAquaticRuinPriority {
    @Test
    void skipsTheOverlayBetweenTheTwoBandsOfBushes() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, 0xc5b, 0x310);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 2, 0, settings);
            session.step(null);
            session.render();
            assertFalse(LevelArtInternalAccess.mayShowHighBackgroundTiles(GameServices.level()));
        }
    }

    @Test
    void theFirstWaterfallHasBrickworkToItsLeftInsteadOfTheOpeningBushes() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x3c0, 0x3bc);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 2, 0, settings);
            for (int i = 0; i < 10; i++) session.step(null);
            var tiles = session.render(false);
            // REV01: the pillar stands on a clear ledge above the water.
            int green = greenPixels(tiles, 8, 136, 72, 168);
            assertTrue(green < 100, "unexpected foliage pixels: " + green);
        }
    }

    @Test
    void highLeavesCoverTheLowBrickWallAtTheFirstSpring() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x8e0, 0x3d0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 2, 0, settings);
            for (int i = 0; i < 10; i++) session.step(null);
            var tiles = session.render(false);
            // The bush in front of the wall is also the mask that hides Sonic.
            int green = greenPixels(tiles, 142, 80, 178, 116);
            assertTrue(green > 100, "visible foliage pixels: " + green);
        }
    }

    @Test
    void ultrawideShowsTheBushesBeyondTheFirstPlaneWidth() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, 0x7fe, 0x3d0,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 2, 0, settings);
            for (int i = 0; i < 10; i++) session.step(null);
            var tiles = session.render(false);
            // In front of this wall the two clumps have different silhouettes.
            int left = greenPixels(tiles, 176, 80, 272, 144);
            int right = greenPixels(tiles, 688, 80, 784, 144);
            assertTrue(Math.abs(left - right) > 100, "repeated foliage: " + left + ", " + right);
        }
    }

    private static int greenPixels(RgbaImage image, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int rgb = image.argb(x, y);
                if ((rgb >> 8 & 255) > (rgb >> 16 & 255)) count++;
            }
        }
        return count;
    }
}
