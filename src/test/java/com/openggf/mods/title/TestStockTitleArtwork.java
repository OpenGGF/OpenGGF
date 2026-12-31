package com.openggf.mods.title;

import com.openggf.game.GameServices;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestStockTitleArtwork {
    @Test void onlyTheSceneryScrollsOnePixelPerTickAcrossBothEdges() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var art = StockTitleArtwork.sonic2();
            art.initialize();
            var initial = draw(art, 800, 0);
            assertTrue(Arrays.stream(initial.pixels(), 160 * 800, 224 * 800)
                    .anyMatch(pixel -> pixel != initial.argb(0, 160)), "scenery must contain visible detail");

            // Plane B repeats after 64 tiles. Compare every visible pixel, including
            // a partial last column and the transition back to the first tile.
            for (int width : new int[]{320, 399, 800}) {
                for (int tick : new int[]{1, 7, 8, 511, 512}) {
                    var frame = draw(art, width, tick);
                    int[] expected = new int[width * 224];
                    for (int y = 0; y < 224; y++) {
                        for (int x = 0; x < width; x++) {
                            int source = y < 160 ? x : (x + tick) % 512;
                            expected[y * width + x] = initial.argb(source, y);
                        }
                    }
                    assertArrayEquals(expected, frame.pixels(), "width " + width + ", tick " + tick);
                }
            }
        }
    }

    private static RgbaImage draw(StockTitleArtwork art, int width, long tick) {
        var graphics = GameServices.graphics();
        new LevelOverlayCanvas(graphics, width, 224).fill(0, 0, width, 224, 0xFF000000 | art.prepareAndGetSkyRgb());
        art.drawScrollingBackground(graphics, width, tick);
        graphics.flushScreenSpace();
        return ScreenshotCapture.captureFramebuffer(width, 224);
    }
}
