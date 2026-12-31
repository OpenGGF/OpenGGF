package com.openggf.graphics;

import com.openggf.i18n.UiMessages;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;

/** A window smaller than the native picture must not lose the strokes of its letters. */
class TestMenuTextInSmallWindows {
    @Test
    void aSingleRowStrokeSurvivesAtEveryHeight() throws Exception {
        double full = light(320, 224, 40);
        assertTrue(full > 0);
        for (int y = 40; y < 52; y++)
            assertTrue(light(288, 202, y) > full / 3, "the dashes vanished at row " + y);
    }

    private static double light(int width, int height, int y) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            UiMessages.selectLanguage("en");
            var renderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            try {
                renderer.init();
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                font.init(null, renderer);
                glViewport(0, 0, width, height);
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                font.beginMegaBatch();
                font.drawText("----------", 20, y, .5f, 1, 1, 1, 1);
                font.endMegaBatch();
                var pixels = BufferUtils.createByteBuffer(width * height * 4);
                glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                double sum = 0;
                for (int i = 0; i < pixels.capacity(); i += 4) sum += pixels.get(i) & 255;
                return sum;
            } finally {
                font.cleanup();
                renderer.cleanup();
            }
        } finally {
            UiMessages.selectLanguage("en");
        }
    }
}
