package com.openggf.game.sonic1.specialstage;

import com.openggf.platform.gl.GL;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.HScrollBuffer;
import com.openggf.graphics.ParallaxShaderProgram;
import com.openggf.graphics.QuadRenderer;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

class Sonic1SpecialStageShaderStateTest {
    @Test
    void renderFailureRestoresCurrentProgramAndVertexArray() throws Exception {
        Sonic1SpecialStageBackgroundRenderer renderer =
                new Sonic1SpecialStageBackgroundRenderer(new GraphicsManager());
        HScrollBuffer hScroll = mock(HScrollBuffer.class);
        ParallaxShaderProgram shader = mock(ParallaxShaderProgram.class);
        QuadRenderer quad = mock(QuadRenderer.class);
        doThrow(new IllegalStateException("draw failure")).when(quad)
                .draw(anyFloat(), anyFloat(), anyFloat(), anyFloat());
        setField(renderer, "initialized", true);
        setField(renderer, "hScrollBuffer", hScroll);
        setField(renderer, "shader", shader);
        setField(renderer, "quadRenderer", quad);
        setField(renderer, "fboTextureId", 71);

        try (MockedStatic<GL> gl = mockStatic(GL.class)) {
            stubGl(gl);
            assertThrows(IllegalStateException.class, () -> renderer.renderWithShader(0));
            gl.verify(() -> GL.glUseProgram(17));
            gl.verify(() -> GL.glBindVertexArray(23));
        }
    }

    private static void stubGl(MockedStatic<GL> gl) {
        gl.when(() -> GL.glGetIntegerv(eq(GL11.GL_VIEWPORT), any(int[].class)))
                .thenAnswer(invocation -> fill(invocation.getArgument(1), 0, 0, 320, 224));
        gl.when(() -> GL.glGetIntegerv(eq(GL11.GL_SCISSOR_BOX), any(int[].class)))
                .thenAnswer(invocation -> fill(invocation.getArgument(1), 1, 2, 3, 4));
        gl.when(() -> GL.glGetFloatv(eq(GL11.GL_COLOR_CLEAR_VALUE), any(float[].class)))
                .thenAnswer(invocation -> fill(invocation.getArgument(1), 0, 0, 0, 0));
        gl.when(() -> GL.glIsEnabled(anyInt())).thenReturn(false);
        gl.when(() -> GL.glGetInteger(anyInt())).thenReturn(1);
        gl.when(() -> GL.glViewport(anyInt(), anyInt(), anyInt(), anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glScissor(anyInt(), anyInt(), anyInt(), anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glEnable(anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glDisable(anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glClearColor(anyFloat(), anyFloat(), anyFloat(), anyFloat()))
                .thenAnswer(i -> null);
        gl.when(() -> GL.glBindTexture(anyInt(), anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glGetInteger(GL13.GL_ACTIVE_TEXTURE)).thenReturn(GL13.GL_TEXTURE0);
        gl.when(() -> GL.glActiveTexture(anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glBlendFuncSeparate(anyInt(), anyInt(), anyInt(), anyInt()))
                .thenAnswer(i -> null);
        gl.when(() -> GL.glGetInteger(GL20.GL_CURRENT_PROGRAM)).thenReturn(17);
        gl.when(() -> GL.glUseProgram(anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glBlendEquationSeparate(anyInt(), anyInt())).thenAnswer(i -> null);
        gl.when(() -> GL.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING)).thenReturn(23);
        gl.when(() -> GL.glBindVertexArray(anyInt())).thenAnswer(i -> null);
    }

    private static <T> T fill(T array, int a, int b, int c, int d) {
        if (array instanceof int[] values) {
            values[0] = a;
            values[1] = b;
            values[2] = c;
            values[3] = d;
        } else if (array instanceof float[] values) {
            values[0] = a;
            values[1] = b;
            values[2] = c;
            values[3] = d;
        }
        return array;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
