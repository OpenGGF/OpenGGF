package com.openggf.graphics;

import com.openggf.Engine;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TestInstancedPatternRenderer {
    @Test
    void embeddedDriverUsesCoreInstancingWithoutQueryingVersion() {
        try (var gl = mockStatic(GL.class)) {
            gl.when(GL::isEmbedded).thenReturn(true);
            assertTrue(InstancedPatternRenderer.isInstancingSupported());
            gl.verify(() -> GL.glGetString(GL.GL_VERSION), never());
        }
    }

    @Test
    void consecutiveBatchesKeepFixedOffsetsOnEsAndStreamOnDesktop() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 32,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var renderer = new InstancedPatternRenderer(new GraphicsManager(),
                    SonicConfigurationService.createStandalone());
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                GL.install(calls);
                doReturn("Mobile GPU").when(calls).glGetString(GL.GL_RENDERER);
                renderer.init("shaders/shader_instanced.vert", Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL,
                        "shaders/shader_water.glsl");
                clearInvocations(calls);
                var tile = new PatternAtlas.Entry(0, 0, 0, 0, 0, 0, 0, 1, 1);
                for (int x : new int[]{0, 8}) {
                    renderer.beginBatch();
                    assertTrue(renderer.admitPattern(tile));
                    renderer.appendAdmittedPattern(tile, 0, false, false, false, x, 0);
                    renderer.endBatch().execute(0, 0, 32, 32);
                }
                verify(calls, times(2)).glDrawArraysInstanced(GL.GL_TRIANGLE_STRIP, 0, 4, 1);
                if (driver.isEmbedded()) {
                    verify(calls, times(2)).glBufferData(
                            eq(GL.GL_ARRAY_BUFFER), any(FloatBuffer.class), eq(GL.GL_DYNAMIC_DRAW));
                    verify(calls, never()).glBufferSubData(anyInt(), anyLong(), any(FloatBuffer.class));
                    verify(calls, never()).glVertexAttribPointer(
                            anyInt(), anyInt(), anyInt(), anyBoolean(), anyInt(), anyLong());
                } else {
                    verify(calls).glBufferSubData(eq(GL.GL_ARRAY_BUFFER), eq(0L), any(FloatBuffer.class));
                    verify(calls).glBufferSubData(eq(GL.GL_ARRAY_BUFFER),
                            eq(10L * Float.BYTES), any(FloatBuffer.class));
                }
                assertEquals(GL.GL_NO_ERROR, GL.glGetError());
            } finally {
                GL.install(driver);
                renderer.cleanup();
            }
        }
    }

    @Test
    void softwareBatchesKeepTheSamePixelsAcrossAnUploadBoundary() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(713, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                GL.install(calls);
                doReturn("Mobile GPU").when(calls).glGetString(GL.GL_RENDERER);
                byte[] expected = drawLayer();
                doReturn("Android Emulator OpenGL ES Translator (Google SwiftShader)")
                        .when(calls).glGetString(GL.GL_RENDERER);
                assertArrayEquals(expected, drawLayer());
                verify(calls, times(driver.isEmbedded() ? 1 : 2))
                        .glDrawArraysInstanced(GL.GL_TRIANGLE_STRIP, 0, 4, 514);
                if (driver.isEmbedded()) {
                    verify(calls).glDrawArrays(GL.GL_TRIANGLES, 0, 512 * 6);
                    verify(calls).glDrawArrays(GL.GL_TRIANGLES, 0, 2 * 6);
                }
            } finally {
                GL.install(driver);
            }
        }
    }

    private static byte[] drawLayer() throws Exception {
        var graphics = new GraphicsManager();
        try {
            graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            graphics.setViewport(0, 0, 713, 224);
            graphics.setProjectionWidth(400);
            graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 400, 0, 224));
            var palette = new Palette();
            palette.setColor(1, new Palette.Color((byte) 32, (byte) 0, (byte) 0));
            palette.setColor(2, new Palette.Color((byte) 64, (byte) 0, (byte) 0));
            graphics.cachePaletteTexture(palette, 2);
            var art = new Pattern();
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) art.setPixel(x, y, (byte) (x < 4 && y < 4 ? 2 : 1));
            }
            graphics.cachePatternTexture(art, 0);
            GL.glViewport(0, 0, 713, 224);
            GL.glClearColor(0, 0, 0, 1);
            GL.glClear(GL.GL_COLOR_BUFFER_BIT);
            graphics.executeCapturedCommands(() -> {
                graphics.beginPatternBatch();
                for (int i = 0; i < 512; i++) {
                    var desc = new PatternDesc(0x4000 | (i & 3) << 11);
                    graphics.renderPatternWithId(0, desc, (i % 32) * 8, (i / 32) * 8);
                }
                // Cover the last tile, then draw a short strip on top of the first.
                graphics.renderPatternWithId(0, new PatternDesc(0x4000), 248, 120);
                graphics.renderStripPatternWithId(0, new PatternDesc(0x4800), 0, 0, 3);
                graphics.flushPatternBatch();
            }, 0, 0, 400, 224);
            var pixels = ByteBuffer.allocateDirect(713 * 224 * 4);
            GL.glReadPixels(0, 0, 713, 224, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, pixels);
            assertEquals(GL.GL_NO_ERROR, GL.glGetError());
            assertEquals(32, pixels.get(223 * 713 * 4));
            assertEquals(64, pixels.get((223 * 713 + 12) * 4));
            assertEquals(64, pixels.get((103 * 713 + 445) * 4));
            byte[] result = new byte[pixels.remaining()];
            pixels.get(result);
            return result;
        } finally {
            graphics.cleanup();
            RenderContext.reset();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "4.6 Mesa 25.0, true",
            "3.3.0 NVIDIA, true",
            "3.2 Intel, false",
            "OpenGL ES 3.0 vendor 4.6, false",
            "OpenGL ES 3.x, true"
    })
    void desktopGateParsesFirstNumericVersionOrKeepsTheExistingFallback(String version, boolean supported) {
        assertEquals(supported, InstancedPatternRenderer.atLeastGl33(version));
    }
}
