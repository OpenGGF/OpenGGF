package com.openggf.graphics;

import java.io.IOException;
import java.io.UncheckedIOException;
import static com.openggf.platform.gl.GL.*;

/** Shared shader overlay, after world composition and before HUD. Draws into the
 * currently bound framebuffer (including capture FBOs); never captures framebuffer 0.
 * Owned and disposed by GraphicsManager. Drawing does not advance presentation state.
 */
public final class ArenaMaskRenderer {
    /** Internal bridge; does not add an experimental method to the published GraphicsManager API. */
    public static void enqueue(GraphicsManager graphics, ArenaMaskState state) {
        graphics.drawArenaMask(state);
    }

    /** Replay screen-space art only over the non-transparent runs of the frozen mask.
     * During a fade these can differ from the target left and right edges. */
    public static void drawOverCover(GraphicsManager graphics, ArenaMaskState mask, int width, Runnable draw) {
        for (int x = 0; x < width; ) {
            if (mask.opacityAt(x) <= 0) {
                x++;
                continue;
            }
            int start = x++;
            while (x < width && mask.opacityAt(x) > 0) x++;
            var clip = new CoverClip(start, x, width);
            graphics.registerCommand(clip::begin);
            try {
                draw.run();
            } finally {
                graphics.flushPatternBatch();
                graphics.registerCommand(clip);
            }
        }
    }

    private static final class CoverClip implements GLCommandable {
        private final int start, end, width;
        private final int[] viewport = new int[4], previous = new int[4];
        private boolean enabled, active;

        CoverClip(int start, int end, int width) {
            this.start = start;
            this.end = end;
            this.width = width;
        }

        private int edge(int x) {
            // Inverse of shader_arena_mask.frag at physical pixel centres.
            return viewport[0] + (int) Math.ceil((double) x * viewport[2] / width - 0.5);
        }

        void begin(int cameraX, int cameraY, int w, int h) {
            glGetIntegerv(GL_VIEWPORT, viewport);
            enabled = glIsEnabled(GL_SCISSOR_TEST);
            glGetIntegerv(GL_SCISSOR_BOX, previous);
            int left = edge(start), right = edge(end);
            int bottom = viewport[1], top = bottom + viewport[3];
            if (enabled) {
                left = Math.max(left, previous[0]);
                right = Math.min(right, previous[0] + previous[2]);
                bottom = Math.max(bottom, previous[1]);
                top = Math.min(top, previous[1] + previous[3]);
            }
            active = true;
            glEnable(GL_SCISSOR_TEST);
            glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
        }

        @Override public void execute(int cameraX, int cameraY, int w, int h) {
            if (!active) return;
            glScissor(previous[0], previous[1], previous[2], previous[3]);
            if (!enabled) glDisable(GL_SCISSOR_TEST);
            active = false;
        }

        @Override public void unwindAfterFailure(int cameraX, int cameraY, int w, int h) {
            execute(cameraX, cameraY, w, h);
        }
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
                glBindTexture(GL_TEXTURE_2D, 0);
                glBindVertexArray(0);
                glUseProgram(0);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                glDisable(GL_BLEND);
            }
            return;
        }
        int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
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
            glBindTexture(GL_TEXTURE_2D, oldTexture);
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
                glBindTexture(GL_TEXTURE_2D, opacityTexture);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                allocatedWidth = 0;
                uploadedValid = false;
            }
            shader.use();
            glUniform4f(viewportLocation, viewport[0], viewport[1], viewport[2], viewport[3]);
            glUniform2f(logicalSizeLocation, width, height);
            glUniform1ui(noiseFrameLocation, state.noiseFrame());
            glBindTexture(GL_TEXTURE_2D, opacityTexture);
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
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, width, 1, 0, GL_RED, GL_FLOAT, (java.nio.FloatBuffer) null);
            allocatedWidth = width;
            uploadedValid = false;
        }
        if (uploadedValid && java.util.Arrays.equals(uploadedOpacity, stagedOpacity)) return;
        if (opacityUpload == null || opacityUpload.capacity() < width)
            opacityUpload = com.openggf.platform.memory.BufferUtils.createFloatBuffer(width);
        var opacity = opacityUpload.clear();
        opacity.put(stagedOpacity, 0, width);
        opacity.flip();
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, 1, GL_RED, GL_FLOAT, opacity);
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
