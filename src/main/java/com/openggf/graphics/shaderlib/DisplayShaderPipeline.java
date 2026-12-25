package com.openggf.graphics.shaderlib;

import com.openggf.graphics.ShaderLoader;
import com.openggf.graphics.ShaderProgram;
import com.openggf.platform.memory.BufferUtils;
import com.openggf.util.FboHelper;
import com.openggf.util.FboHelper.FboHandle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

@com.openggf.game.ModApi
public class DisplayShaderPipeline {
    private static final Logger LOG = Logger.getLogger(DisplayShaderPipeline.class.getName());
    private static final float[] IDENTITY_MATRIX = {
            1.0f, 0.0f, 0.0f, 0.0f,
            0.0f, 1.0f, 0.0f, 0.0f,
            0.0f, 0.0f, 1.0f, 0.0f,
            0.0f, 0.0f, 0.0f, 1.0f
    };
    private static final List<String> COMMON_UNIFORMS = List.of(
            "s_p", "SceneTexture", "Texture", "IN.video_size", "IN.texture_size", "IN.output_size",
            "InputSize", "TextureSize", "OutputSize", "FrameCount", "FrameDirection", "MVPMatrix");
    private final List<CompiledPass> passes = new ArrayList<>();
    private final List<PassTarget> passTargets = new ArrayList<>();
    private FboHandle captureFbo;
    private int fragmentOnlyVao;
    private int combinedVao;
    private int combinedVbo;
    private int sourceWidth = 1;
    private int sourceHeight = 1;
    private int viewportWidth = 1;
    private int viewportHeight = 1;
    private ShaderPhase phase = ShaderPhase.FINAL;
    private boolean active;
    private String lastActivationFailure = "";
    private final FrameStatePool frameStatePool = new FrameStatePool();

    public boolean activate(DisplayShaderPreset preset) {
        return activate(preset, false, null);
    }

    boolean activateEngineEffect(DisplayShaderPreset preset, FloatUniform[] uniforms) {
        return activate(preset, true, uniforms);
    }

    private boolean activate(DisplayShaderPreset preset, boolean engineEffect, FloatUniform[] uniforms) {
        ShaderPhase requestedPhase = preset == null || preset.phase() == null ? ShaderPhase.FINAL : preset.phase();
        if (preset == null || preset.passes().isEmpty()) {
            dispose();
            phase = requestedPhase;
            lastActivationFailure = "";
            return true;
        }

        List<CompiledPass> compiled = new ArrayList<>(preset.passes().size());
        String presetLabel = preset.label() == null || preset.label().isBlank() ? "<unnamed>" : preset.label();
        FboSet fbos = null;
        int newFragmentOnlyVao = 0;
        int newCombinedVao = 0;
        int newCombinedVbo = 0;
        try {
            if (isEmbedded() && !engineEffect)
                throw new DisplayShaderLoadException("Display shader presets require desktop OpenGL");
            int textureUnits = glGetInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
            for (DisplayShaderPass pass : preset.passes()) {
                int historyCount = Math.min(compiled.size(), Math.max(0, textureUnits - 1));
                compiled.add(compilePass(pass, engineEffect, uniforms, historyCount));
            }
            newFragmentOnlyVao = glGenVertexArrays();
            CombinedQuadResources quad = createCombinedQuadResources();
            newCombinedVao = quad.vaoId();
            newCombinedVbo = quad.vboId();
            fbos = createFbos(compiled);
            if (fbos == null) {
                throw new DisplayShaderLoadException("Display shader FBO allocation failed");
            }

            dispose();
            passes.addAll(compiled);
            captureFbo = fbos.captureFbo();
            passTargets.addAll(fbos.targets());
            fragmentOnlyVao = newFragmentOnlyVao;
            combinedVao = newCombinedVao;
            combinedVbo = newCombinedVbo;
            phase = requestedPhase;
            active = true;
            lastActivationFailure = "";
            compiled = null;
            fbos = null;
            newFragmentOnlyVao = 0;
            newCombinedVao = 0;
            newCombinedVbo = 0;
            return true;
        } catch (Exception e) {
            lastActivationFailure = e.getMessage() == null ? e.toString() : e.getMessage();
            LOG.log(Level.WARNING, "Display shader activation failed: " + presetLabel, e);
            if (compiled != null) {
                deletePrograms(compiled);
            }
            destroyFbos(fbos);
            deleteVertexResources(newFragmentOnlyVao, newCombinedVao, newCombinedVbo);
            return false;
        }
    }

    public String lastActivationFailure() {
        return lastActivationFailure;
    }

    public boolean isActive() {
        return active;
    }

    public ShaderPhase phase() {
        return phase;
    }

    public void resize(int sourceW, int sourceH, int viewportW, int viewportH) {
        int nextSourceW = Math.max(1, sourceW);
        int nextSourceH = Math.max(1, sourceH);
        int nextViewportW = Math.max(1, viewportW);
        int nextViewportH = Math.max(1, viewportH);
        boolean changed = nextSourceW != sourceWidth
                || nextSourceH != sourceHeight
                || nextViewportW != viewportWidth
                || nextViewportH != viewportHeight;

        sourceWidth = nextSourceW;
        sourceHeight = nextSourceH;
        viewportWidth = nextViewportW;
        viewportHeight = nextViewportH;

        if (active && changed && !rebuildFbos()) {
            LOG.severe("Display shader FBO rebuild failed after resize; disabling pipeline");
            dispose();
        }
    }

    public void apply(int vpX, int vpY, int vpW, int vpH, int frameCount) {
        apply(vpX, vpY, vpW, vpH, frameCount, null, null);
    }

    /**
     * Apply the pass chain with additional per-frame float uniforms, set after
     * the preset's static parameter values (so dynamic values win on collision).
     */
    public void apply(int vpX, int vpY, int vpW, int vpH, int frameCount, Map<String, Float> dynamicUniforms) {
        apply(vpX, vpY, vpW, vpH, frameCount, dynamicUniforms, null);
    }

    void applyWithUniforms(int vpX, int vpY, int vpW, int vpH, int frameCount, FloatUniform[] uniforms) {
        apply(vpX, vpY, vpW, vpH, frameCount, null, uniforms);
    }

    private void apply(int vpX, int vpY, int vpW, int vpH, int frameCount,
                       Map<String, Float> dynamicUniforms, FloatUniform[] uniforms) {
        if (!active || vpW <= 0 || vpH <= 0) {
            return;
        }

        FrameState state = frameStatePool.obtain();
        state.capture();
        boolean disableAfterRestore = false;
        try {
            if (vpW != viewportWidth || vpH != viewportHeight) {
                resize(sourceWidth, sourceHeight, vpW, vpH);
                if (!active) {
                    return;
                }
            }

            clearGlErrors();
            glDisable(GL_SCISSOR_TEST);
            captureViewport(vpX, vpY, vpW, vpH);

            int inputTexture = captureFbo.textureId();
            int inputWidth = sourceWidth;
            int inputHeight = sourceHeight;
            int lastFilter = GL_NEAREST;
            for (int i = 0; i < passes.size(); i++) {
                CompiledPass pass = passes.get(i);
                PassTarget target = passTargets.get(i);
                renderPass(i, pass, target, inputTexture, inputWidth, inputHeight, frameCount,
                        dynamicUniforms, uniforms);
                inputTexture = target.fbo().textureId();
                inputWidth = target.width();
                inputHeight = target.height();
                lastFilter = pass.filterLinear() ? GL_LINEAR : GL_NEAREST;
            }

            blitToDefaultViewport(passTargets.get(passTargets.size() - 1), vpX, vpY, vpW, vpH, lastFilter);
            checkGlError("display shader apply");
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Display shader apply failed; disabling pipeline", e);
            disableAfterRestore = true;
        } finally {
            state.restore();
            if (disableAfterRestore) {
                dispose();
            }
        }
    }

    public void dispose() {
        active = false;
        deletePrograms(passes);
        passes.clear();
        destroyCurrentFbos();
        deleteVertexResources(fragmentOnlyVao, combinedVao, combinedVbo);
        fragmentOnlyVao = 0;
        combinedVao = 0;
        combinedVbo = 0;
    }

    private boolean rebuildFbos() {
        FboSet rebuilt = createFbos(passes);
        if (rebuilt == null) {
            return false;
        }
        destroyCurrentFbos();
        captureFbo = rebuilt.captureFbo();
        passTargets.addAll(rebuilt.targets());
        return true;
    }

    private void captureViewport(int vpX, int vpY, int vpW, int vpH) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, captureFbo.fboId());
        glBlitFramebuffer(vpX, vpY, vpX + vpW, vpY + vpH,
                0, 0, viewportWidth, viewportHeight,
                GL_COLOR_BUFFER_BIT, GL_NEAREST);
    }

    private void renderPass(int passIndex, CompiledPass pass, PassTarget target, int inputTexture,
                            int inputWidth, int inputHeight, int frameCount,
                            Map<String, Float> dynamicUniforms, FloatUniform[] uniforms) {
        glBindFramebuffer(GL_FRAMEBUFFER, target.fbo().fboId());
        glViewport(0, 0, target.width(), target.height());
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        glUseProgram(pass.programId());

        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, inputTexture);
        configureSampler(pass);
        setUniforms(pass, inputWidth, inputHeight, target.width(), target.height(), frameCount,
                dynamicUniforms, uniforms);
        bindPassHistoryTextures(passIndex, pass);

        if (pass.shape() == GlslShape.FRAGMENT_ONLY) {
            glBindVertexArray(fragmentOnlyVao);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        } else {
            glBindVertexArray(combinedVao);
            glDrawArrays(GL_TRIANGLES, 0, 6);
        }
    }

    private void bindPassHistoryTextures(int passIndex, CompiledPass pass) {
        for (int historyIndex = 1; historyIndex <= pass.history().length; historyIndex++) {
            PassTarget previous = passTargets.get(passIndex - historyIndex);
            glActiveTexture(GL_TEXTURE0 + historyIndex);
            glBindTexture(GL_TEXTURE_2D, previous.fbo().textureId());
            configureSampler(pass);
            pass.history()[historyIndex - 1].set(historyIndex, previous);
        }

        if (pass.previous() != null) {
            pass.previous().set(1, passTargets.get(passIndex - 1));
        }
        glActiveTexture(GL_TEXTURE0);
    }

    private void blitToDefaultViewport(PassTarget target, int vpX, int vpY, int vpW, int vpH, int filter) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, target.fbo().fboId());
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glBlitFramebuffer(0, 0, target.width(), target.height(),
                vpX, vpY, vpX + vpW, vpY + vpH,
                GL_COLOR_BUFFER_BIT, filter);
    }

    private void setUniforms(CompiledPass pass, int inputWidth, int inputHeight, int outputWidth,
                             int outputHeight, int frameCount, Map<String, Float> dynamicUniforms,
                             FloatUniform[] uniforms) {
        UniformLocations locations = pass.locations();
        setInt(locations.get("s_p"), 0);
        setInt(locations.get("SceneTexture"), 0);
        setInt(locations.get("Texture"), 0);

        setVec2(locations.get("IN.video_size"), sourceWidth, sourceHeight);
        setVec2(locations.get("IN.texture_size"), inputWidth, inputHeight);
        setVec2(locations.get("IN.output_size"), outputWidth, outputHeight);
        setVec2(locations.get("InputSize"), inputWidth, inputHeight);
        setVec2(locations.get("TextureSize"), inputWidth, inputHeight);
        setVec2(locations.get("OutputSize"), outputWidth, outputHeight);

        setInt(locations.get("FrameCount"), frameCount);
        setInt(locations.get("FrameDirection"), 1);
        for (Map.Entry<String, Float> entry : pass.parameterValues().entrySet()) {
            setFloat(locations.get(entry.getKey()), entry.getValue());
        }
        if (dynamicUniforms != null && !dynamicUniforms.isEmpty()) {
            for (Map.Entry<String, Float> entry : dynamicUniforms.entrySet()) {
                setFloat(locations.get(entry.getKey()), entry.getValue());
            }
        }
        if (uniforms != null) {
            for (FloatUniform uniform : uniforms) {
                setFloat(locations.get(uniform.name), uniform.value);
            }
        }
        int mvpLocation = locations.get("MVPMatrix");
        if (mvpLocation >= 0) {
            glUniformMatrix4fv(mvpLocation, false, IDENTITY_MATRIX);
        }
    }

    private static void setVec2(int location, int x, int y) {
        if (location >= 0) {
            glUniform2f(location, x, y);
        }
    }

    private static void setInt(int location, int value) {
        if (location >= 0) {
            glUniform1i(location, value);
        }
    }

    private static void setFloat(int location, float value) {
        if (location >= 0) {
            glUniform1f(location, value);
        }
    }

    private void configureSampler(CompiledPass pass) {
        int filter = pass.filterLinear() ? GL_LINEAR : GL_NEAREST;
        int wrap = toGlWrapMode(pass.wrapMode());
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap);
    }

    private FboSet createFbos(List<CompiledPass> compiledPasses) {
        FboHandle capture = null;
        List<PassTarget> targets = new ArrayList<>(compiledPasses.size());
        try {
            capture = FboHelper.createColorOnly(viewportWidth, viewportHeight, GL_CLAMP_TO_EDGE);
            if (capture == null) {
                return null;
            }

            for (CompiledPass pass : compiledPasses) {
                int previousWidth = targets.isEmpty() ? sourceWidth : targets.get(targets.size() - 1).width();
                int previousHeight = targets.isEmpty() ? sourceHeight : targets.get(targets.size() - 1).height();
                int baseWidth = pass.scaleTypeX() == ScaleType.VIEWPORT ? viewportWidth : previousWidth;
                int baseHeight = pass.scaleTypeY() == ScaleType.VIEWPORT ? viewportHeight : previousHeight;
                int width = scaledDimension(baseWidth, pass.scaleX());
                int height = scaledDimension(baseHeight, pass.scaleY());
                FboHandle fbo = FboHelper.createColorOnly(width, height, toGlWrapMode(pass.wrapMode()));
                if (fbo == null) {
                    return null;
                }
                targets.add(new PassTarget(fbo, width, height));
            }

            return new FboSet(capture, List.copyOf(targets));
        } finally {
            if (targets.size() != compiledPasses.size()) {
                FboHelper.destroy(capture);
                for (PassTarget target : targets) {
                    FboHelper.destroy(target.fbo());
                }
            }
        }
    }

    private CompiledPass compilePass(DisplayShaderPass pass, boolean engineEffect,
                                     FloatUniform[] uniforms, int historyCount)
            throws DisplayShaderLoadException, IOException {
        if (pass == null || pass.fragmentSource() == null || pass.fragmentSource().isBlank()) {
            throw new DisplayShaderLoadException("Display shader pass requires fragment source");
        }

        int glslVersion = desktopGlslVersion();
        GlslShape shape = pass.shape() == null ? GlslShape.FRAGMENT_ONLY : pass.shape();
        boolean enableParameterUniforms = !pass.parameterValues().isEmpty();
        String vertexSource = shape == GlslShape.FRAGMENT_ONLY
                ? null
                : RetroArchGlslCompat.stageSource(firstPresent(pass.vertexSource(), pass.fragmentSource()),
                        "VERTEX", enableParameterUniforms, glslVersion);
        String fragmentSource = engineEffect
                ? ShaderLoader.versionHeader() + pass.fragmentSource()
                : RetroArchGlslCompat.stageSource(pass.fragmentSource(), "FRAGMENT", enableParameterUniforms, glslVersion);
        int programId = compileProgram(vertexSource, fragmentSource, shape);
        try {
            UniformLocations locations = new UniformLocations(programId);
            COMMON_UNIFORMS.forEach(locations::get);
            pass.parameterValues().keySet().forEach(locations::get);
            if (uniforms != null) {
                for (FloatUniform uniform : uniforms) locations.get(uniform.name);
            }
            HistoryUniforms[] history = new HistoryUniforms[historyCount];
            for (int i = 0; i < history.length; i++) {
                history[i] = HistoryUniforms.resolve(locations, "PassPrev" + (i + 1));
            }
            HistoryUniforms previous = historyCount > 0 ? HistoryUniforms.resolve(locations, "PassPrev") : null;
            return new CompiledPass(programId, shape, sanitizeScale(pass.scaleX()), sanitizeScale(pass.scaleY()),
                    pass.scaleTypeX() == null ? ScaleType.SOURCE : pass.scaleTypeX(),
                    pass.scaleTypeY() == null ? ScaleType.SOURCE : pass.scaleTypeY(),
                    pass.filterLinear(),
                    pass.wrapMode() == null ? WrapMode.CLAMP_TO_EDGE : pass.wrapMode(),
                    pass.parameterValues(), locations, history, previous);
        } catch (RuntimeException | Error e) {
            glDeleteProgram(programId);
            throw e;
        }
    }

    private static double sanitizeScale(double scale) {
        return Double.isFinite(scale) && scale > 0.0 ? scale : 1.0;
    }

    private static int scaledDimension(int baseDimension, double scale) {
        return Math.max(1, (int) Math.round(baseDimension * sanitizeScale(scale)));
    }

    private int compileProgram(String vertexSource, String fragmentSource, GlslShape shape)
            throws DisplayShaderLoadException, IOException {
        int vertexShader = 0;
        int fragmentShader = 0;
        int programId = 0;
        try {
            vertexShader = shape == GlslShape.FRAGMENT_ONLY
                    ? ShaderLoader.loadShader(ShaderProgram.FULLSCREEN_VERTEX_SHADER, GL_VERTEX_SHADER)
                    : compileShader(GL_VERTEX_SHADER, vertexSource);
            fragmentShader = compileShader(GL_FRAGMENT_SHADER, fragmentSource);
            programId = glCreateProgram();
            glAttachShader(programId, vertexShader);
            glAttachShader(programId, fragmentShader);
            if (shape == GlslShape.COMBINED) {
                glBindAttribLocation(programId, 0, "VertexCoord");
                glBindAttribLocation(programId, 1, "TexCoord");
                glBindAttribLocation(programId, 2, "COLOR");
            }
            glLinkProgram(programId);
            if (glGetProgrami(programId, GL_LINK_STATUS) == 0) {
                throw new DisplayShaderLoadException("Display shader link failed: " + glGetProgramInfoLog(programId));
            }
            return programId;
        } catch (DisplayShaderLoadException e) {
            if (programId != 0) {
                glDeleteProgram(programId);
                programId = 0;
            }
            throw e;
        } finally {
            if (programId != 0 && vertexShader != 0) {
                glDetachShader(programId, vertexShader);
            }
            if (programId != 0 && fragmentShader != 0) {
                glDetachShader(programId, fragmentShader);
            }
            if (vertexShader != 0) {
                glDeleteShader(vertexShader);
            }
            if (fragmentShader != 0) {
                glDeleteShader(fragmentShader);
            }
        }
    }

    private int compileShader(int shaderType, String source) throws DisplayShaderLoadException {
        int shaderId = glCreateShader(shaderType);
        try {
            glShaderSource(shaderId, source);
            glCompileShader(shaderId);
            if (glGetShaderi(shaderId, GL_COMPILE_STATUS) == 0) {
                throw new DisplayShaderLoadException("Display shader compile failed: " + glGetShaderInfoLog(shaderId));
            }
            return shaderId;
        } catch (DisplayShaderLoadException e) {
            glDeleteShader(shaderId);
            throw e;
        }
    }

    private CombinedQuadResources createCombinedQuadResources() {
        int previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousArrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int vaoId = 0;
        int vboId = 0;
        try {
            vaoId = glGenVertexArrays();
            vboId = glGenBuffers();
            glBindVertexArray(vaoId);
            glBindBuffer(GL_ARRAY_BUFFER, vboId);
            float[] quad = combinedQuadVertices();
            glBufferData(GL_ARRAY_BUFFER, BufferUtils.createFloatBuffer(quad.length).put(quad).flip(), GL_STATIC_DRAW);

            int stride = 12 * Float.BYTES;
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 4, GL_FLOAT, false, stride, 0);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 4, GL_FLOAT, false, stride, 4L * Float.BYTES);
            glEnableVertexAttribArray(2);
            glVertexAttribPointer(2, 4, GL_FLOAT, false, stride, 8L * Float.BYTES);

            return new CombinedQuadResources(vaoId, vboId);
        } catch (RuntimeException | Error e) {
            if (vaoId != 0) {
                glDeleteVertexArrays(vaoId);
            }
            if (vboId != 0) {
                glDeleteBuffers(vboId);
            }
            throw e;
        } finally {
            glBindBuffer(GL_ARRAY_BUFFER, previousArrayBuffer);
            glBindVertexArray(previousVao);
        }
    }

    private static float[] combinedQuadVertices() {
        return new float[] {
                -1.0f, -1.0f, 0.0f, 1.0f,   0.0f, 0.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f,
                 1.0f, -1.0f, 0.0f, 1.0f,   1.0f, 0.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f,
                -1.0f,  1.0f, 0.0f, 1.0f,   0.0f, 1.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f,
                -1.0f,  1.0f, 0.0f, 1.0f,   0.0f, 1.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f,
                 1.0f, -1.0f, 0.0f, 1.0f,   1.0f, 0.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f,
                 1.0f,  1.0f, 0.0f, 1.0f,   1.0f, 1.0f, 0.0f, 1.0f,   1.0f, 1.0f, 1.0f, 1.0f
        };
    }

    private String firstPresent(String primary, String fallback) {
        return primary == null || primary.isBlank() ? fallback : primary;
    }

    private int toGlWrapMode(WrapMode wrapMode) {
        return switch (wrapMode == null ? WrapMode.CLAMP_TO_EDGE : wrapMode) {
            case CLAMP_TO_EDGE -> GL_CLAMP_TO_EDGE;
            case CLAMP_TO_BORDER -> GL_CLAMP_TO_BORDER;
            case REPEAT -> GL_REPEAT;
            case MIRRORED_REPEAT -> GL_MIRRORED_REPEAT;
        };
    }

    private void destroyCurrentFbos() {
        FboHelper.destroy(captureFbo);
        captureFbo = null;
        for (PassTarget target : passTargets) {
            FboHelper.destroy(target.fbo());
        }
        passTargets.clear();
    }

    private void destroyFbos(FboSet fboSet) {
        if (fboSet == null) {
            return;
        }
        FboHelper.destroy(fboSet.captureFbo());
        for (PassTarget target : fboSet.targets()) {
            FboHelper.destroy(target.fbo());
        }
    }

    private void deletePrograms(List<CompiledPass> compiledPasses) {
        for (CompiledPass pass : compiledPasses) {
            if (pass.programId() != 0) {
                glDeleteProgram(pass.programId());
            }
        }
    }

    private void deleteVertexResources(int fragmentVao, int quadVao, int quadVbo) {
        if (fragmentVao != 0) {
            glDeleteVertexArrays(fragmentVao);
        }
        if (quadVao != 0) {
            glDeleteVertexArrays(quadVao);
        }
        if (quadVbo != 0) {
            glDeleteBuffers(quadVbo);
        }
    }

    private void clearGlErrors() {
        while (glGetError() != GL_NO_ERROR) {
            // Drain stale errors so apply failure reflects this pipeline run.
        }
    }

    private void checkGlError(String label) {
        int error = glGetError();
        if (error != GL_NO_ERROR) {
            throw new IllegalStateException(label + " GL error: 0x" + Integer.toHexString(error));
        }
    }

    private record CompiledPass(int programId, GlslShape shape, double scaleX, double scaleY,
                                ScaleType scaleTypeX, ScaleType scaleTypeY,
                                boolean filterLinear, WrapMode wrapMode, Map<String, Float> parameterValues,
                                UniformLocations locations, HistoryUniforms[] history, HistoryUniforms previous) {
    }

    private static final class UniformLocations {
        private final int programId;
        private final Map<String, Integer> locations = new HashMap<>();

        private UniformLocations(int programId) {
            this.programId = programId;
        }

        private int get(String name) {
            Integer location = locations.get(name);
            if (location == null) {
                // The public dynamic-uniform API also permits names supplied after link.
                location = glGetUniformLocation(programId, name);
                locations.put(name, location);
            }
            return location;
        }
    }

    private record HistoryUniforms(int texture, int inputSize, int textureSize, int outputSize) {
        private static HistoryUniforms resolve(UniformLocations locations, String prefix) {
            return new HistoryUniforms(locations.get(prefix + "Texture"), locations.get(prefix + "InputSize"),
                    locations.get(prefix + "TextureSize"), locations.get(prefix + "OutputSize"));
        }

        private void set(int textureUnit, PassTarget target) {
            setInt(texture, textureUnit);
            setVec2(inputSize, target.width(), target.height());
            setVec2(textureSize, target.width(), target.height());
            setVec2(outputSize, target.width(), target.height());
        }
    }

    static final class FloatUniform {
        private final String name;
        float value;

        FloatUniform(String name) {
            this.name = name;
        }
    }

    private record PassTarget(FboHandle fbo, int width, int height) {
    }

    private record FboSet(FboHandle captureFbo, List<PassTarget> targets) {
    }

    private record CombinedQuadResources(int vaoId, int vboId) {
    }

    static final class FrameStatePool {
        private final FrameState[] states = {new FrameState(), new FrameState()};
        private int next;

        FrameState obtain() {
            FrameState state = states[next];
            next ^= 1;
            return state;
        }

        FrameState obtainForTesting(int x, int y, int width, int height) {
            FrameState state = obtain();
            state.setViewport(x, y, width, height);
            return state;
        }
    }

    static final class FrameState {
        private final int[] viewport = new int[4];
        private int readFramebuffer;
        private int drawFramebuffer;
        private int program;
        private int vertexArray;
        private int activeTexture;
        private int activeTextureBinding;
        private int texture0Binding;
        private boolean blendEnabled;
        private boolean depthEnabled;
        private boolean scissorEnabled;

        private void capture() {
            int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
            int activeTextureBinding = glGetInteger(GL_TEXTURE_BINDING_2D);
            int texture0Binding = activeTextureBinding;
            if (activeTexture != GL_TEXTURE0) {
                glActiveTexture(GL_TEXTURE0);
                texture0Binding = glGetInteger(GL_TEXTURE_BINDING_2D);
                glActiveTexture(activeTexture);
            }

            glGetIntegerv(GL_VIEWPORT, viewport);
            readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            program = glGetInteger(GL_CURRENT_PROGRAM);
            vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            this.activeTexture = activeTexture;
            this.activeTextureBinding = activeTextureBinding;
            this.texture0Binding = texture0Binding;
            blendEnabled = glIsEnabled(GL_BLEND);
            depthEnabled = glIsEnabled(GL_DEPTH_TEST);
            scissorEnabled = glIsEnabled(GL_SCISSOR_TEST);
        }

        private void restore() {
            FboHelper.restoreViewport(viewport);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            glUseProgram(program);
            glBindVertexArray(vertexArray);

            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture0Binding);
            if (activeTexture != GL_TEXTURE0) {
                glActiveTexture(activeTexture);
                glBindTexture(GL_TEXTURE_2D, activeTextureBinding);
            }

            setCapability(GL_BLEND, blendEnabled);
            setCapability(GL_DEPTH_TEST, depthEnabled);
            setCapability(GL_SCISSOR_TEST, scissorEnabled);
        }

        private static void setCapability(int capability, boolean enabled) {
            if (enabled) {
                glEnable(capability);
            } else {
                glDisable(capability);
            }
        }

        private void setViewport(int x, int y, int width, int height) {
            viewport[0] = x;
            viewport[1] = y;
            viewport[2] = width;
            viewport[3] = height;
        }

        int viewportAt(int index) {
            return viewport[index];
        }

        Object viewportBackingIdentity() {
            return viewport;
        }
    }
}
