package com.openggf.graphics;

import com.openggf.util.FboHelper;

import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

/**
 * Framebuffer object for rendering tile priority information.
 *
 * This FBO captures high-priority foreground tiles to a texture that can be
 * sampled by the sprite priority shader. The shader uses this texture to
 * determine if low-priority sprites should be hidden behind high-priority tiles.
 *
 * The FBO stores priority in the red channel:
 * - R = 0.0: No high-priority tile at this pixel
 * - R = 1.0: High-priority tile present at this pixel
 */
@com.openggf.game.ModApi
public class TilePriorityFBO {

    private static final Logger LOGGER = Logger.getLogger(TilePriorityFBO.class.getName());

    private FboHelper.FboHandle fboHandle;
    private int fboId = -1;
    private int textureId = -1;
    private int width;
    private int height;
    private boolean initialized = false;
    private final int[] savedViewport = new int[4];
    private boolean passOpen;
    private boolean ownedDefaultTarget;
    private static final java.nio.FloatBuffer EMPTY_MASK = com.openggf.platform.memory.BufferUtils.createFloatBuffer(4);
    private int savedDrawFramebuffer, savedReadFramebuffer;
    private final float[] savedClearColor = new float[4];

    /**
     * Initialize the tile priority FBO.
     *
     * @param width  FBO width in pixels (should match screen width)
     * @param height FBO height in pixels (should match screen height)
     */
    public void init(int width, int height) {
        if (initialized) {
            cleanup();
        }

        this.width = width;
        this.height = height;

        // Create colour-only FBO via shared helper
        fboHandle = FboHelper.createColorOnly(width, height, GL_CLAMP_TO_EDGE);
        if (fboHandle == null) {
            fboId = -1;
            textureId = -1;
            initialized = false;
            LOGGER.warning("TilePriorityFBO initialization failed; priority rendering disabled");
            return;
        }
        fboId = fboHandle.fboId();
        textureId = fboHandle.textureId();

        LOGGER.info("TilePriorityFBO FBO is complete. FBO ID=" + fboId + ", Texture ID=" + textureId);

        // Preserve the desktop macOS workaround without draining the GLES queue.
        if (!isEmbedded()) glFinish();

        initialized = true;

        LOGGER.info("TilePriorityFBO initialized: " + width + "x" + height);
    }

    /**
     * Begin rendering to the tile priority FBO.
     * Call this before rendering high-priority foreground tiles.
     */
    public void begin() {
        if (!initialized) {
            return;
        }

        requireClosedPass();
        savedDrawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        savedReadFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, savedClearColor);
        glGetIntegerv(GL_VIEWPORT, savedViewport);
        bindTarget();

        // Clear to 0 (no high-priority tiles)
        glClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    /** The scene owns the default target. Clear the mask without changing the GL clear color. */
    void beginOnDefaultTarget(int[] viewport) {
        beginHosted(viewport, true);
    }

    void beginHosted(int[] viewport, boolean clear) {
        if (!initialized) return;
        requireClosedPass();
        System.arraycopy(viewport, 0, savedViewport, 0, 4);
        ownedDefaultTarget = true;
        bindTarget();
        if (clear) glClearBufferfv(GL_COLOR, 0, EMPTY_MASK);
    }

    /** The next pass takes over the same obligation to restore the window. */
    void handOffToMask(TilePriorityFBO mask) {
        if (!passOpen || !ownedDefaultTarget || !mask.initialized) {
            throw new IllegalStateException("Expected a hosted terrain pass and an initialized mask");
        }
        mask.beginOnDefaultTarget(savedViewport);
        passOpen = false;
        ownedDefaultTarget = false;
    }

    private void requireClosedPass() {
        if (passOpen) throw new IllegalStateException("Tile priority pass already open");
    }

    private void bindTarget() {
        passOpen = true;
        glBindFramebuffer(GL_FRAMEBUFFER, fboId);
        glViewport(0, 0, width, height);
    }

    /**
     * End rendering to the tile priority FBO.
     * Call this after rendering high-priority foreground tiles.
     */
    public void end() {
        if (!passOpen) return;
        if (ownedDefaultTarget) {
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
        } else {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, savedDrawFramebuffer);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, savedReadFramebuffer);
            glClearColor(savedClearColor[0], savedClearColor[1], savedClearColor[2], savedClearColor[3]);
        }
        FboHelper.restoreViewport(savedViewport);
        passOpen = false;
        ownedDefaultTarget = false;
    }

    /**
     * Get the texture ID for sampling the priority buffer.
     */
    public int getTextureId() {
        return textureId;
    }

    /**
     * Check if the FBO is initialized and ready for use.
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Get the FBO width in pixels.
     */
    public int getWidth() {
        return width;
    }

    /**
     * Get the FBO height in pixels.
     */
    public int getHeight() {
        return height;
    }

    /**
     * Resize the FBO if screen dimensions change.
     */
    public void resize(int width, int height) {
        if (this.width == width && this.height == height) {
            return;
        }

        // Re-initialize with new dimensions
        init(width, height);
    }

    /**
     * Clean up OpenGL resources.
     */
    public void cleanup() {
        FboHelper.destroy(fboHandle);
        fboHandle = null;
        fboId = -1;
        textureId = -1;
        initialized = false;
    }
}
