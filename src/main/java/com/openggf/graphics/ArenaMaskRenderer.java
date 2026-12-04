package com.openggf.graphics;

import java.io.IOException;
import java.io.UncheckedIOException;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

/** Shared shader overlay, after world composition and before HUD. Draws into the
 * currently bound framebuffer (including capture FBOs); never captures framebuffer 0.
 * Owned and disposed by GraphicsManager. Drawing does not advance presentation state.
 */
public final class ArenaMaskRenderer {
    /** Internal bridge; does not add an experimental method to the published GraphicsManager API. */
    public static void enqueue(GraphicsManager graphics, ArenaMaskState state) {
        graphics.drawArenaMask(state);
    }

    private ShaderProgram shader;
    private int vao, opacityTexture;
    private int viewportLocation, logicalSizeLocation, noiseFrameLocation, opacityLocation;
    // Reused upload staging: a direct buffer per frame was allocated and left for the cleaner.
    private java.nio.FloatBuffer opacityUpload;
    // Texture storage is allocated once per width; the opacity texels change only when a
    // mask fades or its interval moves, so unchanged frames skip the upload entirely.
    private int allocatedWidth;
    private float[] stagedOpacity = new float[0];
    private float[] uploadedOpacity = new float[0];
    private boolean uploadedValid;
    private final int[] viewport = new int[4];
    void draw(int width, int height, int left, int right, int noiseFrame) {
        draw(width, height, new ArenaMaskState(left, right, noiseFrame));
    }
    void draw(int width, int height, ArenaMaskState state) {
        draw(width, height, state, null);
    }

    void draw(int width, int height, ArenaMaskState state, int[] hostViewport) {
        if (!state.visible(width)) return;
        if (hostViewport != null) {
            glActiveTexture(GL_TEXTURE0);
            try {
                drawMask(width, height, state, hostViewport);
            } finally {
                glBindTexture(GL_TEXTURE_1D, 0);
                glBindVertexArray(0);
                glUseProgram(0);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                glDisable(GL_BLEND);
            }
            return;
        }
        int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_1D);
        int program = glGetInteger(GL_CURRENT_PROGRAM), oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        boolean blend = glIsEnabled(GL_BLEND), depth = glIsEnabled(GL_DEPTH_TEST);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        int eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB), eqAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        try {
            glGetIntegerv(GL_VIEWPORT, viewport);
            drawMask(width, height, state, viewport);
        } finally {
            glBindTexture(GL_TEXTURE_1D, oldTexture);
            glActiveTexture(activeTexture);
            glBindVertexArray(oldVao); glUseProgram(program);
            glBlendEquationSeparate(eqRgb, eqAlpha);
            glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (!blend) glDisable(GL_BLEND);
            if (depth) glEnable(GL_DEPTH_TEST);
            if (scissor) glEnable(GL_SCISSOR_TEST);
        }
    }
    private void drawMask(int width, int height, ArenaMaskState state, int[] viewport) {
        try {
            if (shader == null) {
                shader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_arena_mask.frag");
                vao = glGenVertexArrays();
                opacityTexture = glGenTextures();
                int program = shader.getProgramId();
                viewportLocation = glGetUniformLocation(program, "Viewport");
                logicalSizeLocation = glGetUniformLocation(program, "LogicalSize");
                noiseFrameLocation = glGetUniformLocation(program, "NoiseFrame");
                opacityLocation = glGetUniformLocation(program, "Opacity");
                glBindTexture(GL_TEXTURE_1D, opacityTexture);
                glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_1D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                allocatedWidth = 0;
                uploadedValid = false;
            }
            shader.use();
            glUniform4f(viewportLocation, viewport[0], viewport[1], viewport[2], viewport[3]);
            glUniform2f(logicalSizeLocation, width, height);
            glUniform1ui(noiseFrameLocation, state.noiseFrame());
            glBindTexture(GL_TEXTURE_1D, opacityTexture);
            uploadOpacity(width, state);
            glUniform1i(opacityLocation, 0);
            glDisable(GL_DEPTH_TEST); glDisable(GL_SCISSOR_TEST); glEnable(GL_BLEND);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            glBindVertexArray(vao); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        } catch (IOException e) {
            cleanup(); throw new UncheckedIOException(e);
        }
    }

    private void uploadOpacity(int width, ArenaMaskState state) {
        if (stagedOpacity.length != width) stagedOpacity = new float[width];
        for (int x = 0; x < width; x++) stagedOpacity[x] = state.opacityAt(x);
        if (allocatedWidth != width) {
            glTexImage1D(GL_TEXTURE_1D, 0, GL_R32F, width, 0, GL_RED, GL_FLOAT, (java.nio.FloatBuffer) null);
            allocatedWidth = width;
            uploadedValid = false;
        }
        if (uploadedValid && java.util.Arrays.equals(uploadedOpacity, stagedOpacity)) return;
        if (opacityUpload == null || opacityUpload.capacity() < width)
            opacityUpload = org.lwjgl.BufferUtils.createFloatBuffer(width);
        var opacity = opacityUpload.clear();
        opacity.put(stagedOpacity, 0, width);
        opacity.flip();
        glTexSubImage1D(GL_TEXTURE_1D, 0, 0, width, GL_RED, GL_FLOAT, opacity);
        if (uploadedOpacity.length != width) uploadedOpacity = new float[width];
        System.arraycopy(stagedOpacity, 0, uploadedOpacity, 0, width);
        uploadedValid = true;
    }

    /** A closed context's names: dropped without GL calls, recreated on the next draw. */
    void forgetObjectsOfPreviousContext() {
        shader = null;
        opacityTexture = 0;
        vao = 0;
        allocatedWidth = 0;
        uploadedValid = false;
    }
    void cleanup() {
        if (shader != null) { shader.cleanup(); shader = null; }
        if (opacityTexture != 0) { glDeleteTextures(opacityTexture); opacityTexture = 0; }
        allocatedWidth = 0;
        uploadedValid = false;
        if (vao != 0) { glDeleteVertexArrays(vao); vao = 0; }
    }
}
