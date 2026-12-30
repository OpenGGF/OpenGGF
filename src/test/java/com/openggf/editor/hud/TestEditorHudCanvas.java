package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.route.RouteTapeOverlay;
import com.openggf.editor.route.RouteTapeOverlay.Point;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class TestEditorHudCanvas {
    private static final int WIDTH = 128, HEIGHT = 96;

    @Test
    void clippedRouteMatchesScissoringTheWholePicture() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, ENGINE_CORE);
             var canvas = new EditorHudCanvas()) {
            canvas.init();
            var expected = picture(canvas, false);
            var actual = picture(canvas, true);
            assertEquals(-1, expected.mismatch(actual), "first differing RGBA byte");
            assertEquals(RouteTapeOverlay.SIDEKICK, rgb(actual, 44, 22), "vertical crossing");
            assertEquals(RouteTapeOverlay.AIR, rgb(actual, 44, 32), "P1 over P2");
            assertEquals(RouteTapeOverlay.WHITE, rgb(actual, 60, 32), "cursor over failure marker");
            assertEquals(0xff0000, rgb(actual, 28, 32), "glyph over route");
            assertEquals(0x0000ff, rgb(actual, 32, 32), "line over glyph");
            assertEquals(0xff0000, rgb(actual, 77, 28), "last clipped column");
            assertEquals(0x00ff00, rgb(actual, 50, 47), "last clipped row");
            assertEquals(0xffffff, rgb(actual, 8, 6), "unclipped line");
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private static ByteBuffer picture(EditorHudCanvas canvas, boolean useCanvasClip) {
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        canvas.begin(WIDTH, HEIGHT, 2);
        if (useCanvasClip) {
            canvas.clip(new Rect(10.3f, 8.3f, 28.3f, 15.3f));
        } else {
            // Round the origin and size independently. Only GL clips the reference picture.
            glEnable(GL_SCISSOR_TEST);
            glScissor(21, HEIGHT - 48, 57, 31);
        }
        var route = new RouteTapeOverlay(
                List.of(new Point(0, 0, 56, 56, false), new Point(1, 0, -20, 64, true),
                        new Point(2, 0, 200, 64, false), new Point(3, 0, 120, 64, false)),
                List.of(new Point(0, 0, 88, -40, false), new Point(1, 0, 88, 128, false)), 1, 4);
        route.paint(canvas::line, new RouteTapeOverlay.Camera(0, 0, 0, 0, .25f), 3);
        canvas.mask(EditorHudGlyphs.MENU, 12, 16, 0xff0000, 1);
        canvas.line(16, 16, 16, 20, 0x0000ff, 1);
        // Only the edges of these strokes touch pixels inside the rounded scissor.
        canvas.line(39.7f, 9, 39.7f, 23, 0xff0000, 2);
        canvas.line(11, 24.7f, 38, 24.7f, 0x00ff00, 2);
        canvas.unclip();
        canvas.line(1, 3, 9, 3, 0xffffff, 2);
        canvas.end();
        ByteBuffer pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4).order(ByteOrder.nativeOrder());
        glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        return pixels.order(ByteOrder.BIG_ENDIAN);
    }

    @Test
    void offscreenStrokesSubmitNothingAndVisibleBatchesStayBounded() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, ENGINE_CORE);
             var canvas = new EditorHudCanvas()) {
            canvas.init();
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            GL.install(calls);
            try {
                canvas.begin(WIDTH, HEIGHT, 1);
                var clip = new Rect(10, 10, 60, 60);
                canvas.clip(clip);
                canvas.line(5, 0, 5, 80, 0, 4);
                canvas.line(75, 0, 75, 80, 0, 4);
                canvas.line(0, 5, 80, 5, 0, 4);
                canvas.line(0, 75, 80, 75, 0, 4);
                canvas.clip(new Rect(10, 10, 0, 60));
                canvas.line(0, 20, 80, 20, 0, 4);
                canvas.unclip();
                verify(calls, never()).glDrawArrays(anyInt(), anyInt(), anyInt());

                canvas.clip(clip);
                for (int i = 0; i < 8192; i++) canvas.line(20, 20, 24, 22, i, 2);
                // The rectangle uses the same white texture and must flush a full batch too.
                canvas.rect(20, 20, 4, 2, 0xffffff, 1);
                canvas.end();
                // A new frame starts unclipped even if the previous one ended inside a clip.
                canvas.begin(WIDTH, HEIGHT, 1);
                canvas.line(1, 3, 9, 3, 0xffffff, 2);
                canvas.end();
                var counts = ArgumentCaptor.forClass(Integer.class);
                verify(calls, atLeastOnce()).glDrawArrays(eq(GL_TRIANGLES), eq(0), counts.capture());
                var sizes = counts.getAllValues();
                assertEquals((8192 + 2) * 6, sizes.stream().mapToInt(Integer::intValue).sum());
                assertTrue(sizes.stream().allMatch(size -> size <= 512 * 6), sizes::toString);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
            }
        }
    }

    private static int rgb(ByteBuffer pixels, int x, int y) {
        return pixels.getInt(((HEIGHT - 1 - y) * WIDTH + x) * 4) >>> 8;
    }
}
