package com.openggf.graphics;

import static com.openggf.platform.gl.GL.*;

/** Draws the three reels as a single window in the current logical picture. */
public final class SlotWindowGpuPass {
    public static final String VERTEX_SHADER = "shaders/shader_slot_window.vert";
    public static final int WIDTH = 3 * 32;
    public static final int HEIGHT = 32;

    private ShaderProgram shader;
    private final QuadRenderer quad = new QuadRenderer();
    private int locSlotFaceTexture = -1;
    private int locPalette = -1;
    private int locPortraitAtlas = -1;
    private int locSlotFace0 = -1;
    private int locSlotFace1 = -1;
    private int locSlotFace2 = -1;
    private int locSlotNextFace0 = -1;
    private int locSlotNextFace1 = -1;
    private int locSlotNextFace2 = -1;
    private int locSlotOffset0 = -1;
    private int locSlotOffset1 = -1;
    private int locSlotOffset2 = -1;
    private int locPaletteLine = -1;
    private int locWindowRect = -1;

    public void setShader(ShaderProgram shader) {
        this.shader = shader;
        resetUniformLocations();
    }

    public void init() {
        quad.init();
        cacheUniformLocations();
    }

    public void cleanup() {
        quad.cleanup();
        resetUniformLocations();
    }

    public void draw(int textureId, int paletteTextureId, int screenX, int screenY,
            int pictureWidth, int pictureHeight, float paletteLine,
            int face0, int face1, int face2, int nextFace0, int nextFace1, int nextFace2,
            float offset0, float offset1, float offset2, boolean portraitAtlas) {
        if (screenX >= pictureWidth || screenX <= -WIDTH || screenY >= pictureHeight || screenY <= -HEIGHT) {
            return;
        }

        // Save OpenGL state
        boolean blendWasEnabled = glIsEnabled(GL_BLEND);
        boolean depthWasEnabled = glIsEnabled(GL_DEPTH_TEST);

        // Set up for shader rendering
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_DEPTH_TEST);

        // Use the slot shader
        shader.use();

        // Cache uniform locations if needed
        if (locSlotFaceTexture < 0) {
            cacheUniformLocations();
        }

        // Bind textures
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, textureId);
        glUniform1i(locSlotFaceTexture, 0);
        glUniform1i(locPortraitAtlas, portraitAtlas ? 1 : 0);

        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, paletteTextureId);
        glUniform1i(locPalette, 1);

        // Set slot state uniforms
        glUniform1i(locSlotFace0, face0);
        glUniform1i(locSlotFace1, face1);
        glUniform1i(locSlotFace2, face2);

        // Set next face uniforms (for scroll wrapping - faces are non-sequential in sequence)
        glUniform1i(locSlotNextFace0, nextFace0);
        glUniform1i(locSlotNextFace1, nextFace1);
        glUniform1i(locSlotNextFace2, nextFace2);

        glUniform1f(locSlotOffset0, offset0);
        glUniform1f(locSlotOffset1, offset1);
        glUniform1f(locSlotOffset2, offset2);

        // Top-left game pixels to clip space. The viewport handles scaling and letterboxing.
        glUniform4f(locWindowRect, 2f * screenX / pictureWidth - 1f, 1f - 2f * screenY / pictureHeight,
                2f * WIDTH / pictureWidth, -2f * HEIGHT / pictureHeight);
        glUniform1f(locPaletteLine, paletteLine);

        quad.draw(-1f, -1f, 1f, 1f);
        glBindBuffer(GL_ARRAY_BUFFER, 0);

        // Stop using shader
        shader.stop();

        // Reset active texture
        glActiveTexture(GL_TEXTURE0);

        // Restore OpenGL state
        if (!blendWasEnabled) {
            glDisable(GL_BLEND);
        }
        if (depthWasEnabled) {
            glEnable(GL_DEPTH_TEST);
        }
    }

    private void cacheUniformLocations() {
        if (shader == null) {
            return;
        }

        int programId = shader.getProgramId();
        locSlotFaceTexture = glGetUniformLocation(programId, "SlotFaceTexture");
        locPalette = glGetUniformLocation(programId, "Palette");
        locPortraitAtlas = glGetUniformLocation(programId, "PortraitAtlas");
        locSlotFace0 = glGetUniformLocation(programId, "SlotFace0");
        locSlotFace1 = glGetUniformLocation(programId, "SlotFace1");
        locSlotFace2 = glGetUniformLocation(programId, "SlotFace2");
        locSlotNextFace0 = glGetUniformLocation(programId, "SlotNextFace0");
        locSlotNextFace1 = glGetUniformLocation(programId, "SlotNextFace1");
        locSlotNextFace2 = glGetUniformLocation(programId, "SlotNextFace2");
        locSlotOffset0 = glGetUniformLocation(programId, "SlotOffset0");
        locSlotOffset1 = glGetUniformLocation(programId, "SlotOffset1");
        locSlotOffset2 = glGetUniformLocation(programId, "SlotOffset2");
        locPaletteLine = glGetUniformLocation(programId, "PaletteLine");
        locWindowRect = glGetUniformLocation(programId, "WindowRect");
    }

    /**
     * Reset cached uniform locations.
     */
    private void resetUniformLocations() {
        locSlotFaceTexture = -1;
        locPalette = -1;
        locPortraitAtlas = -1;
        locSlotFace0 = -1;
        locSlotFace1 = -1;
        locSlotFace2 = -1;
        locSlotNextFace0 = -1;
        locSlotNextFace1 = -1;
        locSlotNextFace2 = -1;
        locSlotOffset0 = -1;
        locSlotOffset1 = -1;
        locSlotOffset2 = -1;
        locPaletteLine = -1;
        locWindowRect = -1;
    }

}
