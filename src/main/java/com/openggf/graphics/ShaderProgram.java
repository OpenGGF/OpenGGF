package com.openggf.graphics;

import java.io.IOException;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

@com.openggf.game.ModApi
public class ShaderProgram {
    private static final Logger LOGGER = Logger.getLogger(ShaderProgram.class.getName());
    /** Fullscreen vertex shader path shared by tilemap, parallax and fade shaders. */
    public static final String FULLSCREEN_VERTEX_SHADER = "shaders/shader_fullscreen.vert";

    private int programId;

    // Cached uniform locations for pattern rendering
    private int paletteLocation = -1;
    private int indexedColorTextureLocation = -1;
    private int paletteLineLocation = -1;
    private int totalPaletteLinesLocation = -1;
    private int ghostModeLocation = -1;
    private int ghostAlphaLocation = -1;
    private int presentationHueLocation=-1,presentationOpacityLocation=-1,presentationTintLocation=-1;
    protected boolean uniformsCached = false;

    public int getProgramId() {
        return programId;
    }

    public void setProgramId(int programId) {
        this.programId = programId;
        // Invalidate cached locations when program changes
        uniformsCached = false;
    }

    /**
     * Cache uniform locations for efficient repeated access.
     * Call this once after shader is linked and before rendering.
     */
    public void cacheUniformLocations() {
        if (uniformsCached) {
            return;
        }
        paletteLocation = glGetUniformLocation(programId, "Palette");
        indexedColorTextureLocation = glGetUniformLocation(programId, "IndexedColorTexture");
        paletteLineLocation = glGetUniformLocation(programId, "PaletteLine");
        totalPaletteLinesLocation = glGetUniformLocation(programId, "TotalPaletteLines");
        ghostModeLocation = glGetUniformLocation(programId, "GhostMode");
        ghostAlphaLocation = glGetUniformLocation(programId, "GhostAlpha");
        presentationHueLocation=glGetUniformLocation(programId,"PresentationHue");
        presentationOpacityLocation=glGetUniformLocation(programId,"PresentationOpacity");
        presentationTintLocation=glGetUniformLocation(programId,"PresentationTint");
        uniformsCached = true;
    }

    public int getPaletteLocation() {
        return paletteLocation;
    }

    public int getIndexedColorTextureLocation() {
        return indexedColorTextureLocation;
    }

    public int getPaletteLineLocation() {
        return paletteLineLocation;
    }

    /**
     * Set the palette line uniform (fast path using cached location).
     */
    public void setPaletteLine(float line) {
        if (paletteLineLocation >= 0) {
            glUniform1f(paletteLineLocation, line);
        }
    }

    /**
     * Set the total palette lines uniform for dynamic palette texture height.
     */
    public void setTotalPaletteLines(float n) {
        if (totalPaletteLinesLocation >= 0) {
            glUniform1f(totalPaletteLinesLocation, n);
        }
    }

    public void setGhostEffect(boolean enabled, float alpha) {
        setGhostEffect(enabled, false, alpha);
    }

    /** {@code preserveColour} selects GhostMode 2: alpha only, palette colours kept. */
    void setGhostEffect(boolean enabled, boolean preserveColour, float alpha) {
        if (ghostModeLocation >= 0) {
            glUniform1i(ghostModeLocation, GraphicsManager.ghostShaderMode(enabled, preserveColour));
        }
        if (ghostAlphaLocation >= 0) {
            glUniform1f(ghostAlphaLocation, Math.max(0.0f, Math.min(1.0f, alpha)));
        }
    }

    void setPresentationColor(float hue,float opacity) {
        setPresentationColor(hue,opacity,0);
    }

    /** {@code tint} is 0xAARRGGBB: alpha is the blend weight toward the shaded RGB tint. */
    void setPresentationColor(float hue,float opacity,int tint) {
        if(presentationHueLocation>=0) glUniform1f(presentationHueLocation,hue);
        if(presentationOpacityLocation>=0) glUniform1f(presentationOpacityLocation,opacity);
        if(presentationTintLocation>=0) glUniform4f(presentationTintLocation,(tint>>16&255)/255f,
                (tint>>8&255)/255f,(tint&255)/255f,(tint>>>24)/255f);
    }

    /**
     * Initializes a shader program with a vertex and fragment shader.
     *
     * @param vertexShaderPath   the path to the vertex shader file
     * @param fragmentShaderPath the path to the fragment shader file
     * @throws IOException if a shader file cannot be loaded
     */
    public ShaderProgram(String vertexShaderPath, String fragmentShaderPath) throws IOException {
        int vertexShaderId = ShaderLoader.loadShader(vertexShaderPath, GL_VERTEX_SHADER);
        int fragmentShaderId;
        try {
            fragmentShaderId = ShaderLoader.loadShader(fragmentShaderPath, GL_FRAGMENT_SHADER);
        } catch (ShaderLoader.Rejected | IOException failure) {
            glDeleteShader(vertexShaderId);
            throw failure;
        }

        programId = glCreateProgram();
        glAttachShader(programId, vertexShaderId);
        glAttachShader(programId, fragmentShaderId);
        glLinkProgram(programId);

        int linked = glGetProgrami(programId, GL_LINK_STATUS);
        if (linked == 0) {
            String log = glGetProgramInfoLog(programId);
            glDetachShader(programId, vertexShaderId);
            glDetachShader(programId, fragmentShaderId);
            glDeleteShader(vertexShaderId);
            glDeleteShader(fragmentShaderId);
            glDeleteProgram(programId);
            programId = 0;
            LOGGER.severe("Shader linking failed:\n" + log);
            throw new ShaderLoader.Rejected("Shader linking failed: " + log);
        }

        int opacity = glGetUniformLocation(programId, "PresentationOpacity");
        int logicalHeight = glGetUniformLocation(programId, "LogicalHeight");
        if (opacity >= 0 || logicalHeight >= 0) {
            int previous = glGetInteger(GL_CURRENT_PROGRAM);
            glUseProgram(programId);
            try {
                if (opacity >= 0) glUniform1f(opacity, 1.0f);
                if (logicalHeight >= 0) glUniform1f(logicalHeight, HScrollBuffer.VISIBLE_LINES);
            } finally {
                glUseProgram(previous);
            }
        }

        // Detach and delete shader objects - they're no longer needed after linking.
        // The program retains the compiled code, so keeping the shader objects
        // around wastes GPU memory, especially on level restarts.
        glDetachShader(programId, vertexShaderId);
        glDetachShader(programId, fragmentShaderId);
        glDeleteShader(vertexShaderId);
        glDeleteShader(fragmentShaderId);
    }

    /**
     * Binds the shader program for use.
     */
    public void use() {
        glUseProgram(programId);
    }

    /**
     * Unbinds the shader program.
     */
    public void stop() {
        glUseProgram(0);
    }

    /**
     * Cleans up and deletes the shader program.
     */
    public void cleanup() {
        if (programId != 0) {
            glDeleteProgram(programId);
            programId = 0;
        }
    }
}
