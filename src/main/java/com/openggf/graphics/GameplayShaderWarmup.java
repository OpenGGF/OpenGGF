package com.openggf.graphics;

import com.openggf.util.FboHelper;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

/** Context-local first draws for llvmpipe's instanced sprite variants. */
public final class GameplayShaderWarmup {
    private static final int SIZE = 8;
    private static final int[] TEXTURE_UNITS = {GL_TEXTURE0, GL_TEXTURE1, GL_TEXTURE2, GL_TEXTURE5};

    private GameplayShaderWarmup() {}

    public static void duringLoad(GraphicsManager graphics) {
        graphics.warmGameplayShaders();
    }

    static void draw(int vao, int instanceBuffer, ShaderProgram plain, WaterShaderProgram water,
                     ShaderProgram priority) {
        try (var stack = MemoryStack.stackPush(); var state = new DrawState()) {
            var target = FboHelper.createColorOnly(SIZE, SIZE, GL_CLAMP_TO_EDGE);
            if (target == null) {
                throw new IllegalStateException("Could not create instanced shader warmup target");
            }
            int stencil = glGenRenderbuffers();
            int palette = glGenTextures();
            int index = glGenTextures();
            try {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.fboId());
                glBindRenderbuffer(GL_RENDERBUFFER, stencil);
                glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, SIZE, SIZE);
                glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, stencil);
                if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Incomplete instanced shader warmup framebuffer");
                }
                glViewport(0, 0, SIZE, SIZE);
                glDisable(GL_SCISSOR_TEST);
                glDisable(GL_DEPTH_TEST);
                glDisable(GL_STENCIL_TEST);
                glEnable(GL_BLEND);
                glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

                var texel = stack.calloc(4);
                texel.put(0, (byte) 1).put(3, (byte) 255);
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, palette);
                texture(GL_RGBA8, GL_RGBA, texel);
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D, index);
                texture(GL_R8, GL_RED, texel);
                glActiveTexture(GL_TEXTURE2);
                glBindTexture(GL_TEXTURE_2D, palette);
                glActiveTexture(GL_TEXTURE5);
                glBindTexture(GL_TEXTURE_2D, palette);

                glBindVertexArray(vao);
                glBindBuffer(GL_ARRAY_BUFFER, instanceBuffer);
                glBufferData(GL_ARRAY_BUFFER, stack.floats(-1, -1, 2, 2, 0, 0, 1, 1, 0, 0), GL_DYNAMIC_DRAW);
                drawPlain(stack, plain);
                drawPlain(stack, water);

                // Priority draws exist both with and without native SAT ownership.
                try (var uniforms = new DrawUniforms(stack, priority)) {
                    uniforms.sampler("TilePriorityTexture", 5);
                    uniforms.sampler("UnderwaterPalette", 2);
                    drawQuad();
                    glEnable(GL_STENCIL_TEST);
                    glStencilMask(0xFF);
                    glClearBufferiv(GL_STENCIL, 0, stack.ints(0));
                    glStencilFunc(GL_EQUAL, 0, 0xFF);
                    glStencilOp(GL_KEEP, GL_KEEP, GL_INCR);
                    drawQuad();
                    glClearBufferiv(GL_STENCIL, 0, stack.ints(255));
                    glStencilFunc(GL_LESS, 0, 0xFF);
                    glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
                    drawQuad();
                    // Layered ghost sprites read ownership without changing it.
                    glStencilMask(0);
                    drawQuad();
                }
                glFinish();
            } finally {
                glDeleteTextures(index);
                glDeleteTextures(palette);
                glDeleteRenderbuffers(stencil);
                FboHelper.destroy(target);
            }
        }
    }

    private static void texture(int internalFormat, int format, java.nio.ByteBuffer data) {
        glTexImage2D(GL_TEXTURE_2D, 0, internalFormat, 1, 1, 0, format, GL_UNSIGNED_BYTE, data);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    private static void drawPlain(MemoryStack stack, ShaderProgram shader) {
        try (var uniforms = new DrawUniforms(stack, shader)) {
            if (shader instanceof WaterShaderProgram) {
                uniforms.sampler("UnderwaterPalette", 2);
            }
            drawQuad();
        }
    }

    private static void drawQuad() {
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, 1);
    }

    private static final class DrawUniforms implements AutoCloseable {
        private final int program;
        private final int projection;
        private final int offset;
        private final java.nio.FloatBuffer previousProjection;
        private final java.nio.FloatBuffer previousOffset;
        private final java.util.Map<Integer, Integer> samplers = new java.util.HashMap<>();

        DrawUniforms(MemoryStack stack, ShaderProgram shader) {
            program = shader.getProgramId();
            projection = glGetUniformLocation(program, "ProjectionMatrix");
            offset = glGetUniformLocation(program, "CameraOffset");
            previousProjection = stack.mallocFloat(16);
            previousOffset = stack.mallocFloat(2);
            glGetUniformfv(program, projection, previousProjection);
            glGetUniformfv(program, offset, previousOffset);
            glUseProgram(program);
            glUniformMatrix4fv(projection, false, stack.floats(1, 0, 0, 0, 0, 1, 0, 0,
                    0, 0, 1, 0, 0, 0, 0, 1));
            glUniform2f(offset, 0, 0);
            sampler("Palette", 0);
            sampler("IndexedColorTexture", 1);
        }

        void sampler(String name, int unit) {
            int location = glGetUniformLocation(program, name);
            if (location >= 0) {
                samplers.put(location, glGetUniformi(program, location));
                glUniform1i(location, unit);
            }
        }

        @Override
        public void close() {
            glUniformMatrix4fv(projection, false, previousProjection);
            glUniform2fv(offset, previousOffset);
            samplers.forEach(org.lwjgl.opengl.GL20::glUniform1i);
        }
    }

    private static final class DrawState implements AutoCloseable {
        private final int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
        private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int[] viewport = FboHelper.saveViewport();
        private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int[] textures = new int[TEXTURE_UNITS.length];
        private final boolean blend = glIsEnabled(GL_BLEND);
        private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        private final boolean depth = glIsEnabled(GL_DEPTH_TEST);
        private final boolean stencil = glIsEnabled(GL_STENCIL_TEST);
        private final int blendSrcRgb = glGetInteger(GL_BLEND_SRC_RGB);
        private final int blendDstRgb = glGetInteger(GL_BLEND_DST_RGB);
        private final int blendSrcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
        private final int blendDstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        private final int blendEquationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
        private final int blendEquationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        private final NativeSpriteOwnership.Face front = NativeSpriteOwnership.Face.capture(false);
        private final NativeSpriteOwnership.Face back = NativeSpriteOwnership.Face.capture(true);

        DrawState() {
            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(TEXTURE_UNITS[i]);
                textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            }
            glActiveTexture(activeTexture);
        }

        @Override
        public void close() {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glUseProgram(program);
            FboHelper.restoreViewport(viewport);
            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(TEXTURE_UNITS[i]);
                glBindTexture(GL_TEXTURE_2D, textures[i]);
            }
            glActiveTexture(activeTexture);
            glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);
            glBlendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
            front.restore(GL_FRONT);
            back.restore(GL_BACK);
            restore(GL_BLEND, blend);
            restore(GL_DEPTH_TEST, depth);
            restore(GL_SCISSOR_TEST, scissor);
            restore(GL_STENCIL_TEST, stencil);
        }

        private static void restore(int capability, boolean enabled) {
            if (enabled) glEnable(capability);
            else glDisable(capability);
        }
    }
}
