package com.openggf.game.sonic2.credits;

import com.openggf.game.GameServices;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.opengl.GL11.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestS2CreditsRendering {
    @Test
    void everyCreditPageAndTheFinalLogoDrawOnBlack() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_DEZ, 0, settings);
            GameServices.camera().setX((short) 0);
            GameServices.camera().setY((short) 0);
            glViewport(0, 0, 320, 224);
            GameServices.graphics().setViewport(0, 0, 320, 224);
            glClearColor(0, 0, 0, 1);
            var blank = new ArrayList<String>();
            var credits = new Sonic2CreditsTextRenderer();
            credits.initialize();
            for (int page = 0; page < Sonic2CreditsData.TOTAL_CREDITS; page++) {
                glClear(GL_COLOR_BUFFER_BIT);
                credits.draw(page);
                if (isBlack()) blank.add("page " + (page + 1));
            }
            var logo = new Sonic2LogoFlashManager();
            logo.initialize();
            for (int i = 0; i <= Sonic2CreditsData.LOGO_INITIAL_PAUSE + Sonic2CreditsData.LOGO_FLASH_FRAMES; i++) {
                logo.update(null);
            }
            glClear(GL_COLOR_BUFFER_BIT);
            logo.draw();
            if (isBlack()) blank.add("logo");
            assertTrue(blank.isEmpty(), "Missing credits on " + blank);
        }
    }

    private static boolean isBlack() {
        GameServices.graphics().flushScreenSpace();
        return Arrays.stream(ScreenshotCapture.captureFramebuffer(320, 224).pixels())
                .allMatch(pixel -> (pixel & 0xffffff) == 0);
    }
}
