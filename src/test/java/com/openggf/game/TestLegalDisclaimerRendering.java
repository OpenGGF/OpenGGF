package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.opengl.GL11.glViewport;

class TestLegalDisclaimerRendering {
    @Test
    void onlyContinueDimsAndItsMeterFillsUntilTheFirstReadyFrame(@TempDir Path settings) {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var fades = new FadeManager();
            var screen = new LegalDisclaimerScreen(fades, SonicConfigurationService.createStandalone(settings));
            try {
                screen.initialize();
                glViewport(0, 0, 320, 224);
                screen.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                for (int i = 0; i < 60 && fades.isActive(); i++) fades.update();
                assertFalse(fades.isActive());

                var hints = List.of(MenuChrome.hint("F1", "LANGUAGE"), MenuChrome.hint("Enter", "CONTINUE"));
                var targets = MenuChrome.footerLayout(320, null, hints, 0).targets();
                var language = targets.getFirst();
                var action = targets.getLast();
                var input = new InputHandler();
                RgbaImage start = draw(screen);
                for (int i = 0; i < LegalDisclaimerState.READING_FRAMES / 2; i++) screen.update(input);
                RgbaImage halfway = draw(screen);
                for (int i = LegalDisclaimerState.READING_FRAMES / 2; i < LegalDisclaimerState.READING_FRAMES; i++) {
                    screen.update(input);
                }
                RgbaImage ready = draw(screen);

                int meterY = start.height() - 3;
                int middle = action.x() + action.width() / 2;
                assertNotEquals(MenuTheme.GOLD, start.argb(action.x(), meterY));
                assertEquals(MenuTheme.GOLD, halfway.argb(action.x(), meterY));
                assertEquals(MenuTheme.GOLD, halfway.argb(middle - 1, meterY));
                assertEquals(start.argb(middle, meterY), halfway.argb(middle, meterY));
                assertEquals(MenuTheme.INK, ready.argb(action.x(), meterY));

                // The key cap edge must be visible from the start and fully lit at unlock.
                int dim = start.argb(action.x(), action.y()) >> 16 & 255;
                assertTrue(dim > 60 && dim < (MenuTheme.CAP_EDGE >> 16 & 255));
                assertEquals(MenuTheme.CAP_EDGE, ready.argb(action.x(), action.y()));
                assertEquals(MenuTheme.CAP_EDGE, halfway.argb(language.x(), language.y()));
            } finally {
                screen.cleanup();
            }
        }
    }

    private static RgbaImage draw(LegalDisclaimerScreen screen) {
        screen.draw();
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }
}
