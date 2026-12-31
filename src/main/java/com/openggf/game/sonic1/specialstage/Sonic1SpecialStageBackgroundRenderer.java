package com.openggf.game.sonic1.specialstage;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsProjectionAccess;
import com.openggf.graphics.HScrollBuffer;
import com.openggf.graphics.ParallaxShaderProgram;
import com.openggf.graphics.QuadRenderer;
import com.openggf.graphics.RenderProjection;
import com.openggf.level.PatternDesc;
import com.openggf.game.SpecialStageViewport;
import com.openggf.util.FboHelper;

import java.io.IOException;
import java.util.logging.Logger;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.game.sonic1.constants.Sonic1Constants.ARTTILE_SS_BG_FISH;

/**
 * GPU-based background renderer for Sonic 1 Special Stage.
 *
 * Renders the active SS namespace tilemap to an FBO (512x512, matching a 64x64 tile
 * VDP plane), then draws a fullscreen quad with the SS background shader
 * applying per-scanline H-scroll across the active game viewport.
 *
 * Modeled on the S2 {@code SpecialStageBackgroundRenderer} but with:
 * <ul>
 *   <li>512x512 FBO (64x64 tiles) instead of 256x256 (32x32 tiles)</li>
 *   <li>Split tile remapping for dual art sets (clouds + fish) in one atlas</li>
 *   <li>FBO caching - tiles only re-rendered when tilemap changes</li>
 * </ul>
 */
public class Sonic1SpecialStageBackgroundRenderer {

    private static final Logger LOGGER = Logger.getLogger(Sonic1SpecialStageBackgroundRenderer.class.getName());

    // FBO dimensions - 64x64 tiles = 512x512 pixels
    private static final int FBO_WIDTH = 512;
    private static final int FBO_HEIGHT = 512;

    // Tile map dimensions
    private static final int MAP_WIDTH = 64;
    private static final int MAP_HEIGHT = 64;
    private static final int TILE_SIZE = 8;

    // Screen dimensions
    public static final int SCREEN_WIDTH = 320;
    public static final int SCREEN_HEIGHT = 224;

    // OpenGL resources
    private FboHelper.FboHandle fboHandle;
    private int fboId = -1;
    private int fboTextureId = -1;
    private int fboDepthId = -1;

    // Shader and scroll buffer
    private ParallaxShaderProgram shader;
    private HScrollBuffer hScrollBuffer;
    private final QuadRenderer quadRenderer = new QuadRenderer();

    // Per-scanline scroll data (224 entries)
    private final int[] hScrollData = new int[SCREEN_HEIGHT];

    // Tile remapping bases
    private int bgCloudPatternBase;
    private int bgFishPatternBase;

    // Tilemap data and caching
    private byte[] tilemapData;
    private boolean fboNeedsRedraw = true;

    // Reusable PatternDesc to avoid allocation in render loop
    private final PatternDesc reusableDesc = new PatternDesc();

    // State
    private boolean initialized = false;
    private final float[] fboProjection = new float[16];
    private final RenderProjection tileProjection = new RenderProjection() {
        @Override public float[] getProjectionMatrixBuffer() { return fboProjectionBuffer(); }
        @Override public boolean isFBOProjectionActive() { return true; }
        @Override public int getCurrentDisplayHeight() { return FBO_HEIGHT; }
    };
    private final GraphicsProjectionAccess.Engine projection;
    private BackgroundPass backgroundPass;
    private float backdropR;
    private float backdropG;
    private float backdropB;
    private boolean fillTransparentWithBackdrop;
    private final GraphicsManager graphicsManager;
    private SpecialStageViewport specialStageViewport = SpecialStageViewport.nativeViewport();
    private final Deque<TilePassState> tilePassStates = new ArrayDeque<>();
    private final Deque<GraphicsProjectionAccess.Scope> fboProjectionStates = new ArrayDeque<>();
    private boolean quadRendererOwned;

    public Sonic1SpecialStageBackgroundRenderer(GraphicsManager graphicsManager) {
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
        this.projection = GraphicsProjectionAccess.engine(graphicsManager);
    }

    public void setSpecialStageViewport(SpecialStageViewport viewport) {
        this.specialStageViewport = Objects.requireNonNull(viewport, "viewport");
    }

    /**
     * Initialize the renderer with FBO and shader.
     */
    public void init() throws IOException {
        if (initialized) {
            return;
        }

        createFBO();

        hScrollBuffer = new HScrollBuffer();
        hScrollBuffer.init();

        shader = new ParallaxShaderProgram("shaders/shader_ss_background.glsl");
        shader.cacheUniformLocations();
        quadRenderer.init();
        quadRendererOwned = true;

        for (int i = 0; i < SCREEN_HEIGHT; i++) {
            hScrollData[i] = 0;
        }

        initialized = true;
        LOGGER.info("Sonic1SpecialStageBackgroundRenderer initialized");
    }

    private void createFBO() {
        fboHandle = FboHelper.createWithDepth(FBO_WIDTH, FBO_HEIGHT, GL_REPEAT);
        fboId = fboHandle.fboId();
        fboTextureId = fboHandle.textureId();
        fboDepthId = fboHandle.depthId();
        LOGGER.fine("Created FBO " + FBO_WIDTH + "x" + FBO_HEIGHT + " for S1 SS namespace renderer");
    }

    /**
     * Store atlas offsets for tile remapping.
     */
    public void setPatternBases(int cloudBase, int fishBase) {
        this.bgCloudPatternBase = cloudBase;
        this.bgFishPatternBase = fishBase;
    }

    /**
     * Set active Enigma-decoded tilemap and mark FBO for redraw.
     */
    public void setTilemap(byte[] data) {
        this.tilemapData = data;
        this.fboNeedsRedraw = true;
    }

    public void setBackdropColor(float r, float g, float b) {
        this.backdropR = r;
        this.backdropG = g;
        this.backdropB = b;
    }

    public void setFillTransparentWithBackdrop(boolean fill) {
        this.fillTransparentWithBackdrop = fill;
    }

    /**
     * Returns true if the FBO needs to be redrawn (tilemap changed).
     */
    public boolean needsRedraw() {
        return fboNeedsRedraw;
    }

    /**
     * Sets up FBO projection mode for coordinate calculations.
     * Call BEFORE creating the pattern batch.
     */
    public void beginFBOProjection() {
        // Pattern batches bake the Y flip when they begin. A matrix alone still
        // flips against 224, clipping the top 288 rows of the 512-pixel plane.
        graphicsManager.flushPatternBatch();
        fboProjectionStates.push(GraphicsProjectionAccess.openProjection(graphicsManager, tileProjection));
    }

    /**
     * Restores normal screen projection after FBO pattern batch creation.
     * Call AFTER flushing the pattern batch.
     */
    public void endFBOProjection() {
        if (!fboProjectionStates.isEmpty()) {
            fboProjectionStates.peek().close();
            fboProjectionStates.pop();
        }
    }

    /**
     * Begin the tile rendering pass - bind FBO and set up viewport.
     *
     * @param displayHeight The display height used by pattern renderer for Y-flip
     */
    public void beginTilePass(int displayHeight) {
        if (!initialized) return;

        TilePassState state = backgroundPass == null
                ? TilePassState.capture(TargetState.capture(null), projection) : backgroundPass.tileState(projection);
        tilePassStates.push(state);
        try {
            graphicsManager.setProjectionMatrixBuffer(fboProjectionBuffer());
            glBindFramebuffer(GL_FRAMEBUFFER, fboId);
            glViewport(0, 0, FBO_WIDTH, FBO_HEIGHT);
            glDisable(GL_SCISSOR_TEST);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        } catch (RuntimeException | Error failure) {
            Throwable cleanupFailure = finishTilePassState(state, failure);
            throwFailure(cleanupFailure);
        }
    }

    /**
     * Render background tiles to the FBO.
     * Iterates up to 64x64 tiles, remaps VDP tile indices to atlas IDs, renders each.
     */
    public void renderTilesToFBO(GraphicsManager gm) {
        if (tilemapData == null || tilemapData.length < 2) {
            return;
        }

        int wordCount = tilemapData.length / 2;
        int mapHeight = Math.min(wordCount / MAP_WIDTH, MAP_HEIGHT);

        for (int ty = 0; ty < mapHeight; ty++) {
            for (int tx = 0; tx < MAP_WIDTH; tx++) {
                int wordIndex = ty * MAP_WIDTH + tx;
                int idx = wordIndex * 2;
                if (idx + 1 >= tilemapData.length) continue;

                int word = ((tilemapData[idx] & 0xFF) << 8) | (tilemapData[idx + 1] & 0xFF);
                if (word == 0) continue;

                reusableDesc.set(word);
                int vdpTile = reusableDesc.getPatternIndex();

                // Split remap: fish art starts at ARTTILE_SS_BG_FISH (0x051)
                int atlasId;
                if (vdpTile >= ARTTILE_SS_BG_FISH) {
                    atlasId = bgFishPatternBase + (vdpTile - ARTTILE_SS_BG_FISH);
                } else {
                    atlasId = bgCloudPatternBase + vdpTile;
                }

                int screenX = tx * TILE_SIZE;
                int screenY = ty * TILE_SIZE;

                gm.renderPatternWithId(atlasId, reusableDesc, screenX, screenY);
            }
        }

        fboNeedsRedraw = false;
    }

    /**
     * End the tile rendering pass - unbind FBO and restore viewport.
     */
    public void endTilePass() {
        if (tilePassStates.isEmpty()) return;
        TilePassState state = tilePassStates.peek();
        Throwable failure = restoreTilePassState(state, null);
        if (failure == null) {
            tilePassStates.pop();
        }
        throwFailure(failure);
    }

    private float[] fboProjectionBuffer() {
        return OrthoMatrix.ortho2D(fboProjection, 0, FBO_WIDTH, 0, FBO_HEIGHT);
    }

    private Throwable finishTilePassState(TilePassState state, Throwable failure) {
        failure = restoreTilePassState(state, failure);
        if (failure == null && tilePassStates.peek() == state) {
            tilePassStates.pop();
        }
        return failure;
    }

    private Throwable restoreTilePassState(TilePassState state, Throwable failure) {
        failure = attempt(failure, () -> glBindFramebuffer(GL_FRAMEBUFFER, state.drawFramebuffer()));
        if (state.readFramebuffer() != state.drawFramebuffer()) {
            failure = attempt(failure, () -> glBindFramebuffer(GL_READ_FRAMEBUFFER, state.readFramebuffer()));
        }
        int[] viewport = state.target().viewport();
        failure = attempt(failure, () -> glViewport(viewport[0], viewport[1], viewport[2], viewport[3]));
        failure = state.target().restoreScissor(failure);
        failure = attempt(failure, () -> glBlendEquationSeparate(
                state.blendEquationRgb(), state.blendEquationAlpha()));
        failure = attempt(failure, () -> glBlendFuncSeparate(state.blendSrcRgb(), state.blendDstRgb(),
                state.blendSrcAlpha(), state.blendDstAlpha()));
        failure = attempt(failure, () -> {
            if (state.blendEnabled()) glEnable(GL_BLEND);
            else glDisable(GL_BLEND);
        });
        failure = attempt(failure, () -> glClearColor(state.clearColor()[0], state.clearColor()[1],
                state.clearColor()[2], state.clearColor()[3]));
        if (failure == null) {
            graphicsManager.setProjectionMatrixBuffer(state.projectionBuffer());
        }
        return failure;
    }

    private static Throwable attempt(Throwable failure, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | Error nextFailure) {
            if (failure == null) {
                failure = nextFailure;
            } else {
                failure.addSuppressed(nextFailure);
            }
        }
        return failure;
    }

    private static void throwFailure(Throwable failure) {
        if (failure instanceof RuntimeException runtimeFailure) throw runtimeFailure;
        if (failure instanceof Error errorFailure) throw errorFailure;
    }

    /**
     * Both layers restore the same target between consecutive passes. Share their snapshots
     * only inside the manager's deferred native clip. Standalone draws always capture fresh
     * state. The pattern batch can change bindings, so capture shader state after both FBOs.
     */
    static final class BackgroundPass {
        private final Sonic1SpecialStageBackgroundRenderer rear;
        private final Sonic1SpecialStageBackgroundRenderer front;
        private TargetState target;
        private TilePassState tileState;
        private ShaderState shaderState;

        BackgroundPass(Sonic1SpecialStageBackgroundRenderer rear, Sonic1SpecialStageBackgroundRenderer front) {
            this.rear = rear;
            this.front = front;
        }

        void open(int x, int y, int width, int height) {
            target = TargetState.capture(new int[] {x, y, width, height});
            tileState = null;
            shaderState = null;
            rear.backgroundPass = front.backgroundPass = this;
        }

        void close() {
            rear.backgroundPass = front.backgroundPass = null;
        }

        private TilePassState tileState(GraphicsProjectionAccess.Engine projection) {
            if (tileState == null) tileState = TilePassState.capture(target, projection);
            return tileState;
        }

        private ShaderState shaderState() {
            if (shaderState == null) shaderState = ShaderState.capture(target);
            return shaderState;
        }
    }

    private record TargetState(int[] viewport, int[] scissor, boolean scissorEnabled) {
        private static TargetState capture(int[] nativeClip) {
            // A foreign framebuffer can have a different viewport from GraphicsManager's.
            int[] viewport = new int[4];
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (nativeClip != null) return new TargetState(viewport, nativeClip, true);
            int[] scissor = new int[4];
            glGetIntegerv(GL_SCISSOR_BOX, scissor);
            return new TargetState(viewport, scissor, glIsEnabled(GL_SCISSOR_TEST));
        }

        private Throwable restoreScissor(Throwable failure) {
            failure = attempt(failure, () -> glScissor(scissor[0], scissor[1], scissor[2], scissor[3]));
            return attempt(failure, () -> {
                if (scissorEnabled) glEnable(GL_SCISSOR_TEST);
                else glDisable(GL_SCISSOR_TEST);
            });
        }
    }

    private record TilePassState(int drawFramebuffer, int readFramebuffer, TargetState target, float[] clearColor,
            boolean blendEnabled,
            int blendSrcRgb, int blendDstRgb, int blendSrcAlpha, int blendDstAlpha,
            int blendEquationRgb, int blendEquationAlpha, float[] projectionBuffer) {
        private static TilePassState capture(TargetState target, GraphicsProjectionAccess.Engine projection) {
            float[] clearColor = new float[4];
            glGetFloatv(GL_COLOR_CLEAR_VALUE, clearColor);
            return new TilePassState(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), glGetInteger(GL_READ_FRAMEBUFFER_BINDING),
                    target, clearColor, glIsEnabled(GL_BLEND),
                    glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB),
                    glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA),
                    glGetInteger(GL_BLEND_EQUATION_RGB), glGetInteger(GL_BLEND_EQUATION_ALPHA),
                    projection.matrixOverride());
        }
    }

    /**
     * Render the background with per-scanline scrolling using the shader.
     *
     * @param vScroll Vertical scroll offset for parallax
     */
    public void renderWithShader(float vScroll) {
        if (!initialized) return;

        ShaderState prior = backgroundPass == null
                ? ShaderState.capture(TargetState.capture(null)) : backgroundPass.shaderState();
        boolean hScrollBound = false;
        boolean shaderInUse = false;
        Throwable primaryFailure = null;
        try {
            // Upload also binds a texture. Never clobber a foreign caller's active unit.
            glActiveTexture(GL_TEXTURE1);
            hScrollBuffer.upload(hScrollData);

            // Bind the scanline texture before shader use; macOS may validate samplers
            // at program-use time.
            hScrollBuffer.bind(1);
            hScrollBound = true;

            shader.use();
            shaderInUse = true;

            shader.setBackgroundTexture(0);
            shader.setHScrollTexture(1);

            int fullViewportX = prior.target().viewport()[0];
            int fullViewportY = prior.target().viewport()[1];
            int fullViewportWidth = prior.target().viewport()[2];
            int fullViewportHeight = prior.target().viewport()[3];
            int logicalWidth = Math.max(SpecialStageViewport.NATIVE_WIDTH,
                    specialStageViewport.logicalWidth());
            int outerPhysicalX = Math.round(
                    specialStageViewport.outerOriginX() * fullViewportWidth / (float) logicalWidth);
            int outerPhysicalWidth = Math.round(
                    SpecialStageViewport.NATIVE_WIDTH * fullViewportWidth / (float) logicalWidth);

            glEnable(GL_SCISSOR_TEST);
            glScissor(fullViewportX + outerPhysicalX, fullViewportY,
                    outerPhysicalWidth, fullViewportHeight);
            shader.setScreenDimensions((float) outerPhysicalWidth, (float) fullViewportHeight);
            shader.setActiveDisplayWidth((float) SCREEN_WIDTH);
            shader.setBGTextureDimensions(FBO_WIDTH, FBO_HEIGHT);
            shader.setVScrollBG(vScroll);
            shader.setViewportOffset((float) (fullViewportX + outerPhysicalX), (float) fullViewportY);
            shader.setBackdropColor(backdropR, backdropG, backdropB);
            shader.setFillTransparentWithBackdrop(fillTransparentWithBackdrop);

            glDisable(GL_BLEND);

            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, fboTextureId);

            quadRenderer.draw(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
        } catch (RuntimeException | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            Throwable cleanupFailure = null;
            if (shaderInUse) {
                cleanupFailure = attempt(cleanupFailure, shader::stop);
            }
            if (hScrollBound) {
                cleanupFailure = attempt(cleanupFailure, () -> hScrollBuffer.unbind(1));
            }
            cleanupFailure = appendFailure(cleanupFailure, prior.restore());
            if (cleanupFailure != null) {
                if (primaryFailure != null) {
                    primaryFailure.addSuppressed(cleanupFailure);
                } else {
                    throwFailure(cleanupFailure);
                }
            }
        }
    }

    private static Throwable appendFailure(Throwable failure, Throwable nextFailure) {
        if (nextFailure == null) return failure;
        if (failure == null) return nextFailure;
        failure.addSuppressed(nextFailure);
        return failure;
    }

    // The quad disables blending, leaving the blend function, equation, clear colour
    // and viewport intact. Only save state the draw actually writes.
    private record ShaderState(TargetState target, boolean blendEnabled, int activeTexture,
            int texture0, int texture1, int program, int vertexArray) {
        private static ShaderState capture(TargetState target) {
            int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
            try {
                glActiveTexture(GL_TEXTURE0);
                int texture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
                glActiveTexture(GL_TEXTURE1);
                int texture1 = glGetInteger(GL_TEXTURE_BINDING_2D);
                return new ShaderState(target, glIsEnabled(GL_BLEND), activeTexture, texture0, texture1,
                        glGetInteger(GL_CURRENT_PROGRAM), glGetInteger(GL_VERTEX_ARRAY_BINDING));
            } finally {
                glActiveTexture(activeTexture);
            }
        }

        private Throwable restore() {
            Throwable failure = target.restoreScissor(null);
            failure = attempt(failure, () -> {
                if (blendEnabled) glEnable(GL_BLEND);
                else glDisable(GL_BLEND);
            });
            failure = attempt(failure, () -> {
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, texture0);
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D, texture1);
                glActiveTexture(activeTexture);
            });
            failure = attempt(failure, () -> glUseProgram(program));
            failure = attempt(failure, () -> glBindVertexArray(vertexArray));
            return failure;
        }
    }

    /**
     * Set all 224 scanlines to the same horizontal scroll value.
     */
    public void setUniformHScroll(int scroll) {
        for (int i = 0; i < SCREEN_HEIGHT; i++) {
            hScrollData[i] = scroll;
        }
    }

    /**
     * Set per-scanline H-scroll data from an external array.
     * The source array should have at least SCREEN_HEIGHT (224) entries.
     */
    public void setHScrollData(int[] scrollData) {
        System.arraycopy(scrollData, 0, hScrollData, 0, Math.min(scrollData.length, SCREEN_HEIGHT));
    }

    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Marks the cached FBO as stale. Useful when palette colors change.
     */
    public void markDirty() {
        fboNeedsRedraw = true;
    }

    /**
     * Release GL resources.
     */
    public void cleanup() {
        Throwable failure = null;
        while (!fboProjectionStates.isEmpty()) {
            endFBOProjection();
        }
        while (!tilePassStates.isEmpty()) {
            TilePassState state = tilePassStates.peek();
            try {
                endTilePass();
            } catch (RuntimeException | Error tilePassFailure) {
                failure = attempt(failure, () -> { throw tilePassFailure; });
                if (tilePassStates.peek() == state) break;
            }
        }
        if (hScrollBuffer != null) {
            HScrollBuffer resource = hScrollBuffer;
            CleanupAttempt cleanup = attemptCleanup(failure, resource::cleanup);
            failure = cleanup.failure();
            if (cleanup.succeeded()) hScrollBuffer = null;
        }
        if (shader != null) {
            ParallaxShaderProgram resource = shader;
            CleanupAttempt cleanup = attemptCleanup(failure, resource::cleanup);
            failure = cleanup.failure();
            if (cleanup.succeeded()) shader = null;
        }
        if (quadRendererOwned) {
            CleanupAttempt quadCleanup = attemptCleanup(failure, quadRenderer::cleanup);
            failure = quadCleanup.failure();
            if (quadCleanup.succeeded()) quadRendererOwned = false;
        }
        if (fboHandle != null) {
            FboHelper.FboHandle resource = fboHandle;
            CleanupAttempt cleanup = attemptCleanup(failure, () -> FboHelper.destroy(resource));
            failure = cleanup.failure();
            if (cleanup.succeeded()) {
                fboHandle = null;
                fboId = -1;
                fboTextureId = -1;
                fboDepthId = -1;
            }
        }
        initialized = false;
        throwFailure(failure);
    }

    public boolean hasCleanupPendingOwnership() {
        return !tilePassStates.isEmpty() || hScrollBuffer != null || shader != null
                || quadRendererOwned || fboHandle != null || !fboProjectionStates.isEmpty();
    }

    private record CleanupAttempt(Throwable failure, boolean succeeded) {
    }

    private static CleanupAttempt attemptCleanup(Throwable failure, Runnable action) {
        try {
            action.run();
            return new CleanupAttempt(failure, true);
        } catch (RuntimeException | Error nextFailure) {
            return new CleanupAttempt(attempt(failure, () -> { throw nextFailure; }), false);
        }
    }
}
