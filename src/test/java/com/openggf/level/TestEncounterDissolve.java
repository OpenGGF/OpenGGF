package com.openggf.level;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.level.render.ZonePictureSource;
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
                drawBand(0, 1, 1, 0);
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
                    drawBand(6, 0, 1, 0);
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

    @Test
    void runwayRetainsTheBlendedBackgroundAndForegroundBeforeSprites() {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 24, CORE_41)) {
            var graphics = new GraphicsManager();
            var preview = new ScenePresentationPass();
            var terrain = new ScenePresentationPass();
            try {
                glViewport(0, 0, 32, 24);
                graphics.setViewport(0, 0, 32, 24);
                glDisable(GL_DITHER);
                clear(1, 0, 0);
                preview.blendPicture(graphics, new ZonePictureSource.Picture(1, 1, new int[]{0xff0000ff}), 0.5f);
                drawBand(6, 0, 1, 0);
                terrain.retainTerrain();
                var mixed = ScreenshotCapture.captureFramebuffer(32, 24);
                assertTerrainColour(11, mixed.argb(16, 12));
                assertEquals(0xff00ff00, mixed.argb(8, 2));

                drawBand(12, 1, 0, 1);
                clear(1, 1, 0);
                terrain.blendRetainedTerrain(graphics, 1f);
                var installed = ScreenshotCapture.captureFramebuffer(32, 24);
                assertArrayEquals(mixed.pixels(), installed.pixels(),
                        "frame zero retains the blended background and foreground, before the sprite draw");
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                terrain.cleanup();
                preview.cleanup();
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {320, 426})
    void stockRowsTravelWithTheDisplayedEdgeIncludingBacktracking(int width) {
        int height = 224;
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height, CORE_41)) {
            var graphics = new GraphicsManager();
            var source = new ScenePresentationPass();
            var destination = new ScenePresentationPass();
            try {
                glViewport(0, 0, width, height);
                graphics.setViewport(0, 0, width, height);
                glDisable(GL_DITHER);
                clear(0, 0, 1);
                source.prepareRunway(graphics, width, height);
                source.retainTerrain();
                var old = source.runwayHud(graphics, width, height, null);
                old.beginCommand().execute(0, 0, width, height);
                drawHudRow(width, 8, 1, 0);
                old.endCommand().execute(0, 0, width, height);
                var first = ScreenshotCapture.captureFramebuffer(width, height);
                assertEquals(0xffff0000, first.argb(18, 9));
                assertEquals(0xff0000ff, first.argb(18, 15));

                destination.takeTerrainFrom(source);
                source.cleanup();
                var cancelled = destination.runwayHud(graphics, width, height, 100);
                var begin = cancelled.beginCommand();
                begin.execute(0, 0, width, height);
                begin.unwindAfterFailure(0, 0, width, height);
                assertArrayEquals(first.pixels(), ScreenshotCapture.captureFramebuffer(width, height).pixels());
                for (int edge : new int[]{width + 4, width - 1, width / 2, 99, 78, 79, 80, 1, 0, -4}) {
                    clear(0, 0, 1);
                    var next = destination.runwayHud(graphics, width, height, edge);
                    next.beginCommand().execute(0, 0, width, height);
                    drawHudRow(width, 10, 0, 1);
                    next.endCommand().execute(0, 0, width, height);
                    var image = ScreenshotCapture.captureFramebuffer(width, height);
                    for (int x = 0; x < width; x++) {
                        boolean outgoing = x < edge;
                        assertEquals(outgoing ? 0xffff0000 : 0xff0000ff, image.argb(x, 8));
                        assertEquals(outgoing ? 0xffff0000 : 0xff00ff00, image.argb(x, 11));
                        assertEquals(outgoing ? 0xff0000ff : 0xff00ff00, image.argb(x, 13));
                        assertEquals(0xff0000ff, image.argb(x, 15));
                    }
                }
                destination.releaseRetainedTerrain();
                assertFalse(destination.hasRetainedTerrain());
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                source.cleanup();
                destination.cleanup();
            }
        }
    }

    private static void drawHudRow(int width, int top, float red, float green) {
        glEnable(GL_SCISSOR_TEST);
        glScissor(0, 224 - top - 4, width, 4);
        clear(red, green, 0);
        glDisable(GL_SCISSOR_TEST);
    }

    private static void assertTerrainColour(int frame, int colour) {
        int red = (colour >>> 16) & 255;
        int blue = colour & 255;
        float incoming = frame / (float) LevelRunway.DISSOLVE_FRAMES;
        int tolerance = frame == 0 || frame == LevelRunway.DISSOLVE_FRAMES ? 0 : 1;
        assertEquals(Math.round(255 * (1 - incoming)), red, tolerance);
        assertEquals(Math.round(255 * incoming), blue, tolerance);
    }

    private static void drawBand(int x, float r, float g, float b) {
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
