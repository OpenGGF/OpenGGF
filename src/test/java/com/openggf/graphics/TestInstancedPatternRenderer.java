package com.openggf.graphics;

import com.openggf.Engine;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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
                PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            var renderer = new InstancedPatternRenderer(new GraphicsManager(),
                    SonicConfigurationService.createStandalone());
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                renderer.init("shaders/shader_instanced.vert", Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL,
                        "shaders/shader_water.glsl");
                GL.install(calls);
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
