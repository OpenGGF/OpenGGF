package com.openggf.game.specialstage.look;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternRenderCommand;
import com.openggf.platform.gl.GL;
import com.openggf.platform.memory.MemoryStack;

import java.util.ArrayDeque;

import static com.openggf.platform.gl.GL.*;

/** Brackets a special stage draw with the caller's GL bindings, viewport and render state. */
public final class LookState implements AutoCloseable {
    /** How many texture units a look may use. */
    public static final int UNITS = 7;

    private final ArrayDeque<Runnable> pending;

    private LookState(GraphicsManager graphics) {
        pending = capture(graphics);
    }

    public static void guarded(GraphicsManager graphics, Runnable work) {
        try (var before = new LookState(graphics)) {
            for (int capability : new int[] {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_DITHER,
                    GL_RASTERIZER_DISCARD}) {
                glDisable(capability);
            }
            glColorMask(true, true, true, true);
            glDepthMask(true);
            for (int unit = 0; unit < UNITS; unit++) glBindSampler(unit, 0);
            work.run();
        } finally {
            PatternRenderCommand.resetFrameState();
        }
    }

    /** The terrain pass can retain failed writes for a later cleanup attempt. */
    public static ArrayDeque<Runnable> capture(GraphicsManager graphics) {
        var pending = new ArrayDeque<Runnable>();
        boolean water = graphics.isWaterEnabled();
        boolean underwaterBackground = graphics.isUseUnderwaterPaletteForBackground();
        pending.add(() -> graphics.setWaterEnabled(water));
        pending.add(() -> graphics.setUseUnderwaterPaletteForBackground(underwaterBackground));
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4], scissor = new int[4];
        float[] clear = new float[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissor);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
        boolean[] mask = new boolean[4];
        try (var stack = MemoryStack.stackPush()) {
            var maskBytes = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, maskBytes);
            for (int i = 0; i < 4; i++) mask[i] = maskBytes.get(i) != 0;
        }
        boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        int equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB), equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        int program = glGetInteger(GL_CURRENT_PROGRAM), vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING), renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
        pending.add(() -> glBindFramebuffer(GL_READ_FRAMEBUFFER, read));
        pending.add(() -> glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw));
        pending.add(() -> glViewport(viewport[0], viewport[1], viewport[2], viewport[3]));
        pending.add(() -> glScissor(scissor[0], scissor[1], scissor[2], scissor[3]));
        pending.add(() -> glClearColor(clear[0], clear[1], clear[2], clear[3]));
        pending.add(() -> glColorMask(mask[0], mask[1], mask[2], mask[3]));
        pending.add(() -> glDepthMask(depthMask));
        for (int capability : new int[] {GL_SCISSOR_TEST, GL_DEPTH_TEST, GL_STENCIL_TEST, GL_BLEND,
                GL_DITHER, GL_CULL_FACE, GL_RASTERIZER_DISCARD}) {
            captureCapability(pending, capability);
        }
        if (!GL.isEmbedded()) {
            captureCapability(pending, GL_COLOR_LOGIC_OP);
            captureCapability(pending, GL_FRAMEBUFFER_SRGB);
        }
        pending.add(() -> glBlendEquationSeparate(equationRgb, equationAlpha));
        pending.add(() -> glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha));
        pending.add(() -> glUseProgram(program));
        pending.add(() -> glBindVertexArray(vao));
        pending.add(() -> glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer));
        pending.add(() -> glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer));
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        try {
            for (int unit = 0; unit < UNITS; unit++) {
                int textureUnit = unit;
                glActiveTexture(GL_TEXTURE0 + unit);
                int texture2d = glGetInteger(GL_TEXTURE_BINDING_2D);
                // The unit is already active. Indexed sampler queries require direct state access.
                int sampler = glGetInteger(GL_SAMPLER_BINDING);
                pending.add(() -> {
                    try {
                        glActiveTexture(GL_TEXTURE0 + textureUnit);
                        glBindTexture(GL_TEXTURE_2D, texture2d);
                        glBindSampler(textureUnit, sampler);
                    } finally { glActiveTexture(active); }
                });
            }
        } finally { glActiveTexture(active); }
        pending.add(() -> glActiveTexture(active));
        return pending;
    }

    private static void captureCapability(ArrayDeque<Runnable> pending, int capability) {
        boolean enabled = glIsEnabled(capability);
        pending.add(() -> { if (enabled) glEnable(capability); else glDisable(capability); });
    }

    @Override public void close() {
        // Each restoration must run, including after a failed write. Try-with-resources
        // keeps the first failure and attaches any later ones to it.
        if (pending.isEmpty()) return;
        try (LookState rest = this) {
            while (!pending.isEmpty()) pending.removeFirst().run();
        }
    }
}
