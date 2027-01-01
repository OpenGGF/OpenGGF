package com.openggf.graphics;

import com.openggf.Engine;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class TestWaterSurfaceDrawing {
    @Test void flippedOverlappingTilesKeepTheImmediateWaterPictureAndExecutionState() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(61, 27, ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                var pattern = new Pattern();
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) (x < y ? 1 : x == y ? 0 : 2));
                }
                var dry = new Palette();
                var wet = new Palette();
                dry.setColor(1, new Palette.Color((byte) 255, (byte) 0, (byte) 0));
                wet.setColor(1, new Palette.Color((byte) 0, (byte) 0, (byte) 255));
                graphics.cachePatternTexture(pattern, 0);
                graphics.cachePaletteTexture(dry, 0);
                graphics.cacheUnderwaterPaletteTexture(new Palette[]{wet}, null);
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 26, 0, 12));
                graphics.setViewport(2, 2, 57, 23);
                glViewport(2, 2, 57, 23);
                var water = graphics.getWaterShaderProgram();
                water.use();
                water.setIndexedTextureWidth(graphics.getPatternAtlasWidth());
                water.setScreenDimensions(26, 12);
                water.setWindowHeight(27);
                water.setWaterlineScreenY(6);
                water.stop();

                GL.install(calls);
                graphics.setBatchingEnabled(false);
                int[] reference = draw(graphics, true);
                verify(calls, times(4)).glDrawArrays(GL_TRIANGLE_FAN, 0, 4);
                assertTrue(Arrays.stream(reference).anyMatch(pixel -> pixel == 0xFFFF0000));
                assertTrue(Arrays.stream(reference).anyMatch(pixel -> pixel == 0xFF0000FF));

                clearInvocations(calls);
                graphics.setBatchingEnabled(true);
                doAnswer(invocation -> {
                    assertEquals(water.getProgramId(), driver.glGetInteger(GL_CURRENT_PROGRAM));
                    assertTrue(driver.glIsEnabled(GL_SCISSOR_TEST));
                    assertTrue(driver.glIsEnabled(GL_STENCIL_TEST));
                    driver.glDrawArrays(GL_TRIANGLES, 0, 24);
                    return null;
                }).when(calls).glDrawArrays(GL_TRIANGLES, 0, 24);
                assertArrayEquals(reference, draw(graphics, true));
                verify(calls).glDrawArrays(GL_TRIANGLES, 0, 24);
                verify(calls, times(3)).glBufferData(eq(GL_ARRAY_BUFFER), any(FloatBuffer.class), eq(GL_DYNAMIC_DRAW));

                clearInvocations(calls);
                draw(graphics, false);
                verify(calls, times(4)).glDrawArrays(GL_TRIANGLE_FAN, 0, 4);

                var failure = new IllegalStateException("aborted water draw");
                int pooled = PatternRenderCommand.pooledCommandCount();
                doThrow(failure).when(calls).glDrawArrays(GL_TRIANGLES, 0, 24);
                assertSame(failure, assertThrows(IllegalStateException.class, () -> draw(graphics, true)));
                assertEquals(pooled, PatternRenderCommand.pooledCommandCount());
                assertTrue(graphics.commands.isEmpty());
                GL.install(driver);
                assertArrayEquals(reference, draw(graphics, true));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
            }
        }
    }

    private static int[] draw(GraphicsManager graphics, boolean water) {
        glDisable(GL_SCISSOR_TEST);
        glClearColor(0, 1, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_SCISSOR_TEST);
        glScissor(5, 3, 50, 21);
        glEnable(GL_STENCIL_TEST);
        graphics.setUseWaterShader(!water);
        graphics.registerCommand((x, y, w, h) -> graphics.setUseWaterShader(water));
        GraphicsSceneInternalAccess.drawWaterSurface(graphics, () -> {
            for (int i = 0; i < 4; i++) {
                graphics.renderPatternWithId(0, new PatternDesc(i << 11),
                        i * 6, graphics.getConfiguredScreenHeightPx() - 10);
            }
        });
        graphics.flushWithCamera((short) 0, (short) 0, (short) 26, (short) 12);
        return ScreenshotCapture.captureFramebuffer(61, 27).pixels();
    }
}
