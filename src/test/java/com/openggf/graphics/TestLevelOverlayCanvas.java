package com.openggf.graphics;

import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.memory.MemoryUtil;
import com.openggf.tools.PresentationOffscreenTestContext;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class TestLevelOverlayCanvas {
    private static final int WIDTH = 96, HEIGHT = 32;

    @Test
    void onlyVisibleAdjacentRectanglesShareAQueueEntry() {
        var graphics = new GraphicsManager();
        var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
        canvas.fill(0, 0, 1, 1, 0x00112233);
        canvas.fill(Integer.MAX_VALUE, 0, Integer.MAX_VALUE, 10, -1);
        canvas.fill(0, -5, 3, 5, -1);
        canvas.fill(1, 1, 0, 1, -1);
        assertTrue(graphics.commands.isEmpty());

        CompactFont.outlined(canvas, "SCORE 012345", 2, 2, 1, -1, 0xFF000000);
        assertEquals(1, graphics.commands.size());
        var first = graphics.commands.getFirst();
        GLCommandable barrier = (x, y, w, h) -> { };
        graphics.registerCommand(barrier);
        canvas.fill(1, 1, 2, 2, -1);
        new LevelOverlayCanvas(graphics, WIDTH, HEIGHT).fill(2, 2, 2, 2, -1);
        assertEquals(3, graphics.commands.size());
        assertSame(barrier, graphics.commands.get(1));
        graphics.discardQueuedCommands();
        first.discard();
        canvas.fill(0, 0, 1, 1, -1);
        assertEquals(1, graphics.commands.size());
        assertNotSame(first, graphics.commands.getFirst());
        graphics.discardQueuedCommands();
    }

    @Test
    void invalidProjectionFailsInsideTheOverlayCallbackEvenWhenAppending() {
        var graphics = new GraphicsManager();
        var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
        var projection = mock(RenderProjection.class);
        graphics.setProjectionSource(projection);
        when(projection.getCurrentDisplayHeight()).thenReturn(0, HEIGHT, 0);
        assertThrows(IllegalStateException.class, () -> canvas.fill(0, 0, 1, 1, -1));
        assertTrue(graphics.commands.isEmpty());
        canvas.fill(0, 0, 1, 1, -1);
        assertThrows(IllegalStateException.class, () -> canvas.fill(1, 0, 1, 1, -1));
        graphics.discardQueuedCommands();
    }

    @Test
    void pendingBatchCannotSwallowPreparedGeometryOrBypassTheLevelBuildGuard() {
        var graphics = new GraphicsManager();
        var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
        canvas.fill(1, 2, 3, 4, -1);
        var frame = SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            canvas.fill(5, 6, 7, 8, -1);
            canvas.fill(7, 8, 9, 10, -1);
        });
        assertEquals(2, frame.primitives().size());
        var shape = assertInstanceOf(GLCommand.PresentationPrimitive.class,
                frame.primitives().getFirst().primitive());
        assertEquals(5, shape.x1());
        assertEquals(6, shape.y1());
        assertEquals(HEIGHT, shape.screenSpaceHeight());
        var reservation = new PreparedLevelGraphics.Reservation(graphics);
        assertThrows(IllegalStateException.class, () -> reservation.prepare(() -> canvas.fill(0, 0, 1, 1, -1)));
        assertEquals(1, graphics.commands.size());
        graphics.discardQueuedCommands();
    }

    @Test
    void batchedGlyphsAndClippedTranslucentFillsMatchTheStandaloneDraws() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, ENGINE_CORE)) {
            ShaderProgram shader = new ShaderProgram("shaders/shader_debug_color.vert", "shaders/shader_debug_color.glsl");
            var graphics = graphics(shader);
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                graphics.registerCommand(GLCommand.screenSpaceRect(graphics, HEIGHT, 0, 0, 18, 11, 0xFF122436));
                graphics.registerCommand(GLCommand.screenSpaceRect(graphics, HEIGHT, 3, 2, 93, 30, 0x8033AACC));
                CompactFont.glyphs("Score 012345", 5, 4, 1, (x, y, w, h) ->
                        graphics.registerCommand(GLCommand.screenSpaceRect(graphics, HEIGHT, x, y, w, h, 0xCCDE3421)));
                int rectangles = graphics.commands.size();
                flush(graphics);
                ByteBuffer expected = pixels();
                assertEquals(0x12, expected.get((HEIGHT - 1) * WIDTH * 4) & 255);

                GL.install(calls);
                var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
                Runnable overlay = () -> {
                    canvas.fill(-4, -3, 22, 14, 0xFF122436);
                    canvas.fill(3, 2, Integer.MAX_VALUE, Integer.MAX_VALUE, 0x8033AACC);
                    canvas.fill(0, 0, WIDTH, HEIGHT, 0x00FF0000);
                    CompactFont.draw(canvas, "Score 012345", 5, 4, 1, 0xCCDE3421);
                };
                var prepared = SpritePresentationRenderer.prepare(graphics, 17, 42, overlay);
                assertEquals(rectangles, prepared.primitives().size());
                // Compare the direct path and two replays of the same immutable picture.
                for (int frame = 0; frame < 3; frame++) {
                    glClear(GL_COLOR_BUFFER_BIT);
                    if (frame == 0) {
                        overlay.run();
                        assertEquals(1, graphics.commands.size());
                    } else {
                        SpritePresentationRenderer.draw(graphics, prepared, 300, -99, layer -> true);
                    }
                    flush(graphics);
                    assertEquals(expected, pixels());
                }
                // Only the initial picture uploads. Replaying the same geometry
                // still draws it, with the live projection and painter order.
                verify(calls).glBufferData(eq(GL_ARRAY_BUFFER), any(FloatBuffer.class), eq(GL_DYNAMIC_DRAW));
                verify(calls, never()).glBufferSubData(eq(GL_ARRAY_BUFFER), anyLong(), any(FloatBuffer.class));
                verify(calls, times(3)).glDrawArrays(GL_TRIANGLES, 0, rectangles * 6);
                verify(calls, times(3)).glDrawArrays(anyInt(), anyInt(), anyInt());

                clearInvocations(calls);
                glClear(GL_COLOR_BUFFER_BIT);
                canvas.fill(0, 0, 18, 11, 0xFF122436);
                canvas.fill(3, 2, 93, 30, 0xFF00FF00);
                CompactFont.draw(canvas, "Score 012345", 5, 4, 1, 0xCCDE3421);
                flush(graphics);
                // Even a single changed fill replaces the entire store.
                verify(calls).glBufferData(eq(GL_ARRAY_BUFFER),
                        argThat((FloatBuffer data) -> data.remaining() == rectangles * 6 * 6), eq(GL_DYNAMIC_DRAW));
                verify(calls, never()).glBufferSubData(eq(GL_ARRAY_BUFFER), anyLong(), any(FloatBuffer.class));
                ByteBuffer changed = pixels();
                assertEquals(255, changed.get(((HEIGHT - 3) * WIDTH + 3) * 4 + 1) & 255);
                glClear(GL_COLOR_BUFFER_BIT);
                overlay.run();
                flush(graphics);
                assertEquals(expected, pixels(), "restoring an older picture must restore the edited fill");

                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
                shader.cleanup();
            }
        }
    }

    @Test
    void twoSeparateBatchesKeepTheirPixelsOnRepeatedFrames() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, ENGINE_CORE)) {
            var shader = new ShaderProgram("shaders/shader_debug_color.vert", "shaders/shader_debug_color.glsl");
            var graphics = graphics(shader);
            try {
                var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
                glClearColor(0, 0, 0, 1);
                for (int frame = 0; frame < 2; frame++) {
                    glClear(GL_COLOR_BUFFER_BIT);
                    canvas.fill(0, 0, WIDTH, HEIGHT, 0xFFFF0000);
                    graphics.registerCommand((x, y, w, h) -> { });
                    canvas.fill(1, 0, WIDTH - 1, HEIGHT, 0xFF0000FF);
                    assertEquals(3, graphics.commands.size());
                    flush(graphics);
                    var picture = pixels();
                    assertEquals(255, picture.get(0) & 255, "red from the first batch");
                    assertEquals(255, picture.get(6) & 255, "blue from the second batch");
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                graphics.cleanup();
                shader.cleanup();
            }
        }
    }

    @Test
    void nestedCaptureAndDirectCommandsKeepTheirOwnPainterOrder() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, ENGINE_CORE)) {
            ShaderProgram shader = new ShaderProgram("shaders/shader_debug_color.vert", "shaders/shader_debug_color.glsl");
            var graphics = graphics(shader);
            try {
                var canvas = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
                canvas.fill(0, 0, WIDTH, HEIGHT, 0xFFFF0000);
                graphics.executeCapturedCommands(() -> {
                    canvas.fill(0, 0, WIDTH, HEIGHT, 0xFF00FF00);
                    graphics.executeCapturedCommands(() -> canvas.fill(0, 0, WIDTH, HEIGHT, 0xFF0000FF),
                            0, 0, WIDTH, HEIGHT);
                    assertEquals(255, pixels().get(2) & 255, "inner capture draws immediately");
                    canvas.fill(0, 0, 1, HEIGHT, -1);
                }, 0, 0, WIDTH, HEIGHT);
                assertEquals(255, pixels().get(5) & 255, "the outer capture is independent of the pending queue");
                graphics.registerCommand(GLCommand.screenSpaceRect(graphics, HEIGHT, 1, 0, 2, HEIGHT, 0xFF0000FF));
                canvas.fill(2, 0, 1, HEIGHT, 0xFF00FF00);
                flush(graphics);
                ByteBuffer result = pixels();
                assertEquals(255, result.get(0) & 255, "queued red");
                assertEquals(255, result.get(6) & 255, "interleaved blue");
                assertEquals(255, result.get(9) & 255, "last green covers blue");
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                graphics.cleanup();
                shader.cleanup();
            }
        }
    }

    private static GraphicsManager graphics(ShaderProgram shader) {
        var graphics = new GraphicsManager() {
            @Override public ShaderProgram getDebugShaderProgram() { return shader; }
        };
        graphics.setGlInitialized(true);
        graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, WIDTH, 0, HEIGHT));
        glViewport(0, 0, WIDTH, HEIGHT);
        return graphics;
    }

    private static void flush(GraphicsManager graphics) {
        graphics.flushWithCamera((short) 300, (short) -99, (short) WIDTH, (short) HEIGHT);
    }

    private static ByteBuffer pixels() {
        ByteBuffer result = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
        glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, result);
        return result;
    }
}
