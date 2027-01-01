package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.credits.TryAgainEndManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1TryAgain {
    @Test
    void missingEmeraldsAndTryAgainUseTheEndingPalette() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var picture = drawPostCredits();
            for (int i = 0; i < 4; i++) GameServices.gameState().markEmeraldCollected(i);
            var lastTwo = drawPostCredits();
            GameServices.gameState().markEmeraldCollected(4);
            GameServices.gameState().markEmeraldCollected(5);
            var end = drawPostCredits();
            // Map_ECha frames 1-6. With four won, red and grey lead the throw.
            assertAll(
                    () -> assertEquals(0x9292ff, picture.argb(180, 90) & 0xffffff, "blue"),
                    () -> assertEquals(0xffdb00, picture.argb(170, 83) & 0xffffff, "yellow"),
                    () -> assertEquals(0xdb49b6, picture.argb(157, 81) & 0xffffff, "pink"),
                    () -> assertEquals(0x49b600, picture.argb(144, 85) & 0xffffff, "green"),
                    () -> assertEquals(0xff0000, lastTwo.argb(180, 91) & 0xffffff, "red"),
                    () -> assertEquals(0xb6b6b6, lastTwo.argb(170, 83) & 0xffffff, "grey"),
                    () -> assertTrue(hasInk(lastTwo, 96, 160, 48), "TRY"),
                    () -> assertTrue(hasInk(lastTwo, 152, 160, 72), "AGAIN"),
                    () -> assertFalse(hasInk(end, 96, 160, 128), "no TRY AGAIN on END"),
                    () -> assertTrue(hasInk(end, 136, 132, 48), "END"));
        }
    }

    private static boolean hasInk(RgbaImage image, int x, int y, int width) {
        for (int row = y; row < y + 16; row++) {
            for (int col = x; col < x + width; col++) {
                if ((image.argb(col, row) & 0xffffff) != 0) return true;
            }
        }
        return false;
    }

    private static RgbaImage drawPostCredits() {
        var screen = new TryAgainEndManager();
        screen.initialize();
        // Partway through the first throw, when the emeralds are spread out.
        for (int i = 0; i <= 45; i++) screen.update(null);
        var graphics = GameServices.graphics();
        glViewport(0, 0, 320, 224);
        graphics.setViewport(0, 0, 320, 224);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        graphics.resetForFixedFunction();
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        screen.draw();
        graphics.flushScreenSpace();
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }
}
