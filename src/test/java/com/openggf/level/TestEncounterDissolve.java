package com.openggf.level;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;
import static org.mockito.Mockito.mock;

class TestEncounterDissolve {
    @Test
    void retainedTerrainBlendsLinearlyWithTheLiveTerrainBelowTheHud() {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 24, CORE_41)) {
            var graphics = new GraphicsManager();
            var pass = new ScenePresentationPass();
            try {
                glViewport(0, 0, 32, 24);
                graphics.setViewport(0, 0, 32, 24);
                glDisable(GL_DITHER);
                clear(1, 0, 0);
                pass.retainTerrain();
                drawHud(0, 1, 1, 0);
                var level = mock(LevelManager.class);
                var runway = new LevelRunway(level);
                int installFrame = 100;
                var phase = new LevelRunway.State(null, 0, false, installFrame);
                runway.restore(new LevelRunway.Snapshot(phase, null, -1, -1));
                int lastRed = 256;
                assertEquals(22, LevelRunway.DISSOLVE_FRAMES);
                for (int frame = 0; frame <= LevelRunway.DISSOLVE_FRAMES; frame++) {
                    level.frameCounter = installFrame + frame;
                    clear(0, 0, 1);
                    pass.blendRetainedTerrain(graphics, runway.opacity());
                    drawHud(6, 0, 1, 0);
                    var image = ScreenshotCapture.captureFramebuffer(32, 24);
                    int colour = image.argb(16, 12);
                    assertTerrainColour(frame, colour);
                    int red = (colour >>> 16) & 255;
                    assertTrue(red < lastRed, "outgoing contribution decreases every frame");
                    lastRed = red;
                    assertTerrainColour(frame, image.argb(2, 2));
                    assertEquals(0xff00ff00, image.argb(8, 2), "current HUD uses its original colour");
                    if (frame == 11) {
                        assertThrows(AssertionFailedError.class, () -> assertTerrainColour(11, 0xffff0000));
                    }
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                pass.cleanup();
            }
        }
    }

    private static void assertTerrainColour(int frame, int colour) {
        int red = (colour >>> 16) & 255;
        int blue = colour & 255;
        float incoming = frame / (float) LevelRunway.DISSOLVE_FRAMES;
        int tolerance = frame == 0 || frame == LevelRunway.DISSOLVE_FRAMES ? 0 : 1;
        assertEquals(Math.round(255 * (1 - incoming)), red, tolerance);
        assertEquals(Math.round(255 * incoming), blue, tolerance);
    }

    private static void drawHud(int x, float r, float g, float b) {
        glEnable(GL_SCISSOR_TEST);
        glScissor(x, 20, 4, 4);
        clear(r, g, b);
        glDisable(GL_SCISSOR_TEST);
    }

    private static void clear(float r, float g, float b) {
        glClearColor(r, g, b, 1);
        glClear(GL_COLOR_BUFFER_BIT);
    }
}
