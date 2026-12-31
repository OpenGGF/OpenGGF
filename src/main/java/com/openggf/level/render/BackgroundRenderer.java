package com.openggf.level.render;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.HScrollBuffer;
import com.openggf.graphics.ParallaxShaderProgram;
import com.openggf.graphics.QuadRenderer;
import com.openggf.graphics.ShaderProgram;
import com.openggf.graphics.TilePriorityFBO;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.graphics.TilemapGpuRendererInternalAccess;
import com.openggf.graphics.VScrollBuffer;
import com.openggf.util.FboHelper;
import com.openggf.util.IntIndexedView;
import com.openggf.util.ShortIndexedView;

import java.io.IOException;
import java.util.Objects;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

/**
 * Two-pass background renderer implementing GPU-based per-scanline scrolling.
 *
 * Emulates Mega Drive VDP horizontal interrupt behavior by:
 * 1. Rendering the background tilemap to an offscreen framebuffer (FBO)
 * 2. Drawing a fullscreen quad with a shader that samples per-line scroll
 * values
 *
 * This allows true per-scanline horizontal scrolling rather than the per-tile
 * approximation used in the CPU-based approach.
 */
@com.openggf.game.ModApi
public class BackgroundRenderer {

    private static final Logger LOGGER = Logger.getLogger(BackgroundRenderer.class.getName());

    // Default FBO size - can be adjusted per zone
    private static final int DEFAULT_FBO_WIDTH = 1024;
    private static final int DEFAULT_FBO_HEIGHT = 256;

    // Visible screen dimensions (Mega Drive resolution)
    public static final int SCREEN_WIDTH = 320;
    public static final int SCREEN_HEIGHT = 224;

    private FboHelper.FboHandle fboHandle;
    private int fboId = -1;
    private int fboTextureId = -1;
    private int fboDepthId = -1;

    // GPU allocation dimensions (grow-only, may be larger than current render area)
    private int fboAllocWidth = DEFAULT_FBO_WIDTH;
    private int fboAllocHeight = DEFAULT_FBO_HEIGHT;

    // Current render viewport dimensions (set per-frame via beginTilePass)
    private int renderWidth = DEFAULT_FBO_WIDTH;
    private int renderHeight = DEFAULT_FBO_HEIGHT;

    private HScrollBuffer hScrollBuffer;
    private HScrollBuffer overlayHScrollBuffer;
    private VScrollBuffer vScrollBuffer;
    private VScrollBuffer vScrollColumnBuffer;
    private VScrollBuffer remapXBuffer;
    private VScrollBuffer remapYBuffer;
    private com.openggf.game.internal.BackgroundColumnRemap.Columns uploadedColumns;
    private com.openggf.game.internal.BackgroundColumnRemap.Columns preparedColumns;
    private int remapEnabledLocation, remapXLocation, remapYLocation, remapEndYLocation;
    private int priorityMetadataLocation, priorityMaskLocation, allocationHeightLocation;
    private ParallaxShaderProgram parallaxShader;
    private ShaderProgram terrainShader;
    private int terrainViewport, terrainPacked;
    private ShaderProgram terrainRowShader;
    private int terrainRowViewport, terrainRowStepLocation;
    private ShaderProgram terrainMaskShader;
    private TilePriorityFBO terrainTarget;
    private boolean logicalColour;
    private final QuadRenderer quadRenderer = new QuadRenderer();
    private final GraphicsManager graphicsManager;

    private boolean initialized = false;
    private final int[] savedViewport = new int[4];
    private final int[] savedClearScissor = new int[4];
    private int savedTilePassDrawFbo;
    private int savedTilePassReadFbo;
    private boolean savedTilePassBlending;
    private float backdropR = 0.0f;
    private float backdropG = 0.0f;
    private float backdropB = 0.0f;

    // Shimmer state for parallax compositing pass
    private int shimmerFrameCounter = 0;
    private int shimmerStyle = 0;
    private float shimmerWaterlineScreenY = 9999.0f;
    // Values shared with shader_parallax_bg.glsl. Only the packed pass keeps
    // the rear plane's coverage codes for the foreground alpha maximum.
    private static final int OPAQUE_COLOUR = 1;
    private static final int KEEP_PRIORITY = 2;
    private int priorityMetadata;
    private static final int FULL_COLOUR = 0;
    private static final int PRIORITY_MASK = 1;
    private static final int HIGH_COLOUR = 2;
    private int priorityOutput;
    private boolean priorityReplayReady;
    private int[] priorityHScroll = new int[224];
    private short[] priorityLineVScroll = new short[224];
    private short[] priorityColumnVScroll = new short[0];
    private int priorityHScrollLength, priorityLineVScrollLength, priorityColumnVScrollLength;
    private int priorityMidpoint, priorityExtraBuffer, priorityVScroll;
    private int cinematicColumnPhaseX, cinematicNativeColumnCount, priorityColumnPhaseX;
    private int cinematicColumnPhaseLocation = -1;

    void setCinematicColumnPhase(int phase) {
        phase = Math.floorMod(phase, 16);
        if (cinematicColumnPhaseX == phase) return;
        if (initialized && phase != 0 && cinematicColumnPhaseX == 0)
            cinematicNativeColumnCount = vScrollColumnBuffer.getEntryCount();
        cinematicColumnPhaseX = phase;
        if (initialized) resizeScrollColumns((cinematicNativeColumnCount + (phase == 0 ? 0 : 1)) * 16);
    }

    private int priorityShimmerFrame, priorityShimmerStyle;
    private float priorityShimmerWaterline;
    private boolean priorityNoHScroll;
    private final int[] priorityViewport = new int[4];
    private com.openggf.game.internal.BackgroundColumnRemap.Columns priorityColumns;
    private final IntIndexedView priorityHScrollView = new IntIndexedView() {
        @Override public int size() { return priorityHScrollLength; }
        @Override public int get(int index) { return priorityHScroll[index]; }
    };
    private final ShortIndexedView priorityLineVScrollView = new ShortIndexedView() {
        @Override public int size() { return priorityLineVScrollLength; }
        @Override public short get(int index) { return priorityLineVScroll[index]; }
    };
    private final ShortIndexedView priorityColumnVScrollView = new ShortIndexedView() {
        @Override public int size() { return priorityColumnVScrollLength; }
        @Override public short get(int index) { return priorityColumnVScroll[index]; }
    };

    public BackgroundRenderer() {
        this(GameServices.graphics());
    }

    public BackgroundRenderer(GraphicsManager graphicsManager) {
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
    }

    /**
     * Initialize the background renderer with FBO and shader.
     *
     * @param shaderPath Path to the parallax fragment shader
     */
    public void init(String shaderPath) throws IOException {
        if (initialized) {
            return;
        }

        // Initialize HScroll buffer
        hScrollBuffer = new HScrollBuffer();
        hScrollBuffer.init();
        vScrollBuffer = new VScrollBuffer();
        vScrollBuffer.init();
        int screenWidth = GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        vScrollColumnBuffer = new VScrollBuffer(columnCount(screenWidth));
        vScrollColumnBuffer.init();

        // Load parallax shader
        parallaxShader = new ParallaxShaderProgram(shaderPath);
        parallaxShader.cacheUniformLocations();
        remapEnabledLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "UseColumnRemap");
        cinematicColumnPhaseLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "ColumnPhaseX");
        remapXLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "ColumnRemapX");
        remapYLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "ColumnRemapY");
        remapEndYLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "ColumnRemapEndY");
        priorityMetadataLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "PriorityMetadata");
        priorityMaskLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "PriorityMaskOutput");
        allocationHeightLocation = com.openggf.platform.gl.GL.glGetUniformLocation(parallaxShader.getProgramId(), "FBOAllocationHeight");
        if (isEmbedded()) {
            terrainShader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_terrain_present.frag");
            terrainViewport = glGetUniformLocation(terrainShader.getProgramId(), "Viewport");
            terrainPacked = glGetUniformLocation(terrainShader.getProgramId(), "PackedPriority");
            terrainRowShader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_terrain_rows.frag");
            terrainRowViewport = glGetUniformLocation(terrainRowShader.getProgramId(), "Viewport");
            terrainRowStepLocation = glGetUniformLocation(terrainRowShader.getProgramId(), "RowStep");
            terrainMaskShader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_terrain_mask.frag");
            terrainTarget = new TilePriorityFBO();
            terrainTarget.init(screenWidth, hScrollBuffer.lineCount());
        }
        quadRenderer.init();

        // Create FBO for background tile rendering.
        // Size the initial allocation to the configured viewport width so that at
        // native (320) the FBO starts at 320px and at widescreen presets it starts
        // at the wider configured width. ensureCapacity() (called every frame) will
        // grow the FBO further if a zone's BG period exceeds this initial size.
        fboAllocWidth = screenWidth;
        createFBO(fboAllocWidth, fboAllocHeight);

        initialized = true;
        LOGGER.info("BackgroundRenderer initialized with FBO " + fboAllocWidth + "x" + fboAllocHeight);
    }

    /**
     * Set shimmer state for the parallax compositing pass.
     * Called once per frame before renderWithScroll/renderWithScrollWide.
     */
    public void setShimmerState(int frameCounter, int shimmerStyle, float waterlineScreenY) {
        this.shimmerFrameCounter = frameCounter;
        this.shimmerStyle = shimmerStyle;
        this.shimmerWaterlineScreenY = waterlineScreenY;
    }

    public ParallaxShaderProgram getParallaxShader() {
        return parallaxShader;
    }

    /**
     * Sets the backdrop color used when transparent background pixels are resolved.
     */
    public void setBackdropColor(float r, float g, float b) {
        this.backdropR = r;
        this.backdropG = g;
        this.backdropB = b;
    }

    /**
     * Create the framebuffer object and its attachments.
     */
    private void createFBO(int width, int height) {
        fboHandle = FboHelper.createWithDepth(width, height, GL_REPEAT);
        fboId = fboHandle.fboId();
        fboTextureId = fboHandle.textureId();
        fboDepthId = fboHandle.depthId();
    }

    /**
     * Begin the tile rendering pass - binds FBO, clears it, and disables blending
     * so descriptor alpha is retained exactly.
     * After calling this, render background tiles using GPU tilemap.
     *
     * @param width      The rendering viewport width (may be smaller than FBO allocation)
     * @param height     The rendering viewport height
     * @param gpuTilemap True (always, GPU tilemap is the only supported path)
     */
    public void beginTilePass(int width, int height, boolean gpuTilemap) {
        bindTileTarget(width, height, false, null);
    }

    int beginProjectedTilePass(int width, int screenHeight) {
        bindTileTarget(width, screenHeight, true, null);
        return fboAllocHeight - screenHeight;
    }

    /** The level queue may own its default framebuffer for this pass. */
    int beginSceneTilePass(int width, int height, boolean projected) {
        int[] hostViewport = GraphicsSceneInternalAccess.ownedSceneViewport(graphicsManager);
        if (hostViewport != null) {
            bindTileTarget(width, height, projected, hostViewport);
        } else if (projected) {
            return beginProjectedTilePass(width, height);
        } else {
            beginTilePass(width, height, true);
        }
        return projected ? fboAllocHeight - height : 0;
    }

    private void bindTileTarget(int width, int height, boolean projected, int[] hostViewport) {
        if (!initialized)
            return;

        this.renderWidth = width;
        this.renderHeight = projected ? fboAllocHeight : height;

        if (hostViewport == null) {
            // Private pictures may have distinct draw/read bindings and their own viewport.
            savedTilePassDrawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            savedTilePassReadFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            glGetIntegerv(GL_VIEWPORT, savedViewport);
        } else {
            savedTilePassDrawFbo = 0;
            savedTilePassReadFbo = 0;
            System.arraycopy(hostViewport, 0, savedViewport, 0, 4);
        }

        // Tile alpha stores descriptor metadata, so preserve its bytes without
        // blending. Keep GL state in this initialized pass owner; recording
        // renderers can override begin/end without requiring a native context.
        savedTilePassBlending = glIsEnabled(GL_BLEND);
        glDisable(GL_BLEND);

        glBindFramebuffer(GL_FRAMEBUFFER, fboId);
        int topAlignedY = projected ? fboAllocHeight - height : 0;
        glViewport(0, topAlignedY, width, height);

        // Note: The tilemap shader uses gl_FragCoord for positioning,
        // so no projection matrix uniform is needed. The viewport setup above
        // is sufficient for gl_FragCoord to work correctly.

        glClearColor(0, 0, 0, 0);
        if (projected && (hostViewport != null || !glIsEnabled(GL_SCISSOR_TEST))) {
            // The allocation can still be wide after loading a scene that uses
            // the period pass. Clear only the rectangle this pass will sample.
            if (hostViewport == null) glGetIntegerv(GL_SCISSOR_BOX, savedClearScissor);
            else System.arraycopy(hostViewport, 0, savedClearScissor, 0, 4);
            glEnable(GL_SCISSOR_TEST);
            glScissor(0, topAlignedY, width, height);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            glScissor(savedClearScissor[0], savedClearScissor[1], savedClearScissor[2], savedClearScissor[3]);
            glDisable(GL_SCISSOR_TEST);
        } else {
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        }
    }

    /**
     * End the tile rendering pass - restores the caller's FBOs, viewport and blend state.
     */
    public void endTilePass() {
        if (!initialized)
            return;

        restoreFramebufferBindings(savedTilePassDrawFbo, savedTilePassReadFbo);

        // Restore viewport
        glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
        if (savedTilePassBlending) {
            glEnable(GL_BLEND);
        } else {
            glDisable(GL_BLEND);
        }
    }

    /**
     * Upload HScroll data to GPU early (before the tile pass), so the tilemap
     * shader can sample per-scanline scroll values when PerLineScroll is active.
     */
    public void uploadHScroll(int[] hScroll) {
        if (initialized && hScrollBuffer != null) {
            hScrollBuffer.upload(hScroll);
        }
    }

    public void uploadHScroll(IntIndexedView hScroll) {
        if (initialized && hScrollBuffer != null) {
            hScrollBuffer.upload(hScroll);
        }
    }

    /**
     * Get the HScroll texture ID for binding in the tilemap shader.
     */
    public int getHScrollTextureId() {
        return hScrollBuffer != null ? hScrollBuffer.getTextureId() : 0;
    }

    /** Window-relative overlay scroll must not replace the compositing pass's lines. */
    int uploadOverlayHScroll(int[] hScroll) {
        if (!initialized) return 0;
        if (overlayHScrollBuffer == null) {
            overlayHScrollBuffer = new HScrollBuffer();
            overlayHScrollBuffer.init();
        }
        overlayHScrollBuffer.upload(hScroll);
        return overlayHScrollBuffer.getTextureId();
    }

    /**
     * Execute the scroll pass with wider FBO for per-scanline scrolling.
     *
     * @param hScroll          Packed horizontal scroll array from ParallaxManager
     * @param scrollMidpoint   The midpoint of the scroll range (hScroll values are
     *                         relative to this)
     * @param extraBuffer      Extra pixels on each side of the FBO
     * @param fboVScroll       Vertical scroll offset for background
     */
    public void renderWithScrollWide(int[] hScroll, int scrollMidpoint, int extraBuffer,
            int fboVScroll) {
        renderWithScrollWide(hScroll, null, null, scrollMidpoint, extraBuffer, fboVScroll, false);
    }

    public void renderWithScrollWide(int[] hScroll, short[] vScrollPerLine, int scrollMidpoint, int extraBuffer,
            int fboVScroll) {
        renderWithScrollWide(hScroll, vScrollPerLine, null, scrollMidpoint, extraBuffer, fboVScroll, false);
    }

    public void renderWithScrollWide(int[] hScroll, short[] vScrollPerLine, short[] vScrollPerColumn,
            int scrollMidpoint, int extraBuffer, int fboVScroll) {
        renderWithScrollWide(hScroll, vScrollPerLine, vScrollPerColumn, scrollMidpoint, extraBuffer, fboVScroll, false);
    }

    /**
     * Execute the scroll pass, optionally skipping per-line HScroll sampling.
     *
     * @param noHScroll When true, the parallax shader skips HScroll sampling
     *                  (used when per-line scroll was already applied in the tile pass)
     */
    public void renderWithScrollWide(int[] hScroll, int scrollMidpoint, int extraBuffer,
            int fboVScroll, boolean noHScroll) {
        renderWithScrollWide(hScroll, null, null, scrollMidpoint, extraBuffer, fboVScroll, noHScroll);
    }

    public void renderWithScrollWide(int[] hScroll, short[] vScrollPerLine, int scrollMidpoint, int extraBuffer,
            int fboVScroll, boolean noHScroll) {
        renderWithScrollWide(hScroll, vScrollPerLine, null, scrollMidpoint, extraBuffer, fboVScroll, noHScroll);
    }

    public void renderWithScrollWide(int[] hScroll, short[] vScrollPerLine, short[] vScrollPerColumn,
            int scrollMidpoint, int extraBuffer, int fboVScroll, boolean noHScroll) {
        if (!initialized)
            return;

        // Upload scroll data to GPU
        hScrollBuffer.upload(hScroll);
        if (vScrollPerLine != null && vScrollBuffer != null) {
            vScrollBuffer.upload(vScrollPerLine);
        }
        if (vScrollPerColumn != null && vScrollColumnBuffer != null) {
            vScrollColumnBuffer.upload(vScrollPerColumn);
        }

        renderUploadedScroll(scrollMidpoint, extraBuffer, fboVScroll, noHScroll,
                vScrollPerLine != null, vScrollPerColumn != null);
    }

    public void renderWithScrollWide(IntIndexedView hScroll, ShortIndexedView vScrollPerLine,
            ShortIndexedView vScrollPerColumn, int scrollMidpoint, int extraBuffer,
            int fboVScroll, boolean noHScroll) {
        if (!initialized) {
            return;
        }
        hScrollBuffer.upload(hScroll);
        if (vScrollPerLine != null && vScrollBuffer != null) {
            vScrollBuffer.upload(vScrollPerLine);
        }
        if (vScrollPerColumn != null && vScrollColumnBuffer != null) {
            vScrollColumnBuffer.upload(vScrollPerColumn);
        }
        renderUploadedScroll(scrollMidpoint, extraBuffer, fboVScroll, noHScroll,
                vScrollPerLine != null, vScrollPerColumn != null);
    }

    void prepareTileProjection(TilemapGpuRenderer tilemap,
            IntIndexedView hScroll, ShortIndexedView lineVScroll, ShortIndexedView columnVScroll,
            int period, int sourceHeight, int sourceX, int fineY, int style, float waterline) {
        hScrollBuffer.upload(hScroll);
        if (lineVScroll != null) vScrollBuffer.upload(lineVScroll);
        if (columnVScroll != null) vScrollColumnBuffer.upload(columnVScroll);
        tilemap.enablePerLineScroll(hScrollBuffer.getTextureId(), hScrollBuffer.lineCount(), 0, 0, 0);
        TilemapGpuRendererInternalAccess.setBackgroundProjection(tilemap,
                new TilemapGpuRendererInternalAccess.BackgroundProjection(
                        period, sourceHeight, sourceX, fineY,
                        lineVScroll == null ? 0 : vScrollBuffer.getTextureId(),
                        columnVScroll == null ? 0 : vScrollColumnBuffer.getTextureId(),
                        style, waterline));
    }

    boolean canComposeTerrain(int width, int height) {
        return initialized && terrainShader != null
                && height == hScrollBuffer.lineCount() && pinnedDisplayWidth == 0
                && width == GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
    }

    TilePriorityFBO terrainWithPriority(int width, int height) {
        if (terrainTarget == null || !terrainTarget.isInitialized()) return null;
        // The first draw after a double-height visit still finds its 448-row target.
        terrainTarget.resize(width, height);
        return terrainTarget.isInitialized() ? terrainTarget : null;
    }

    void unpackTerrainPriority(int texture) {
        terrainMaskShader.use();
        try {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            drawFullscreenQuad();
        } finally {
            glBindTexture(GL_TEXTURE_2D, 0);
            terrainMaskShader.stop();
        }
    }

    // Use 22 fractional bits. For even game heights, a non-tie is at least
    // 2^22 / viewportHeight units from a boundary. Rounding the step down
    // loses less than one unit per row, so it cannot cross that boundary
    // through 2048 rows. The last sample must also fit a signed shader int.
    private static int terrainRowStep(int height, int viewportHeight) {
        if (height <= 0 || height > 512 || (height & 1) != 0
                || viewportHeight < 2 * height || viewportHeight > 2048) return 0;
        return (int) (((long) height << 22) / viewportHeight);
    }

    /** The host target and viewport have already been restored by the scratch pass. */
    void presentTerrain(int texture, int[] viewport) {
        // SwiftShader pays for the alternate calculation even behind a
        // uniform branch. Select the program once for the whole viewport.
        boolean packed = terrainTarget != null && texture == terrainTarget.getTextureId();
        int step = packed ? terrainRowStep(terrainTarget.getHeight(), viewport[3]) : 0;
        ShaderProgram program = step > 0 ? terrainRowShader : terrainShader;
        program.use();
        try {
            if (savedTilePassBlending) glDisable(GL_BLEND);
            if (step > 0) {
                glUniform2i(terrainRowStepLocation, step, (step - 1) / 2);
            } else {
                // An intervening overlay retains its own alpha.
                glUniform1i(terrainPacked, packed ? 1 : 0);
            }
            glUniform4f(step > 0 ? terrainRowViewport : terrainViewport,
                    viewport[0], viewport[1], viewport[2], viewport[3]);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            drawFullscreenQuad();
        } finally {
            glBindTexture(GL_TEXTURE_2D, 0);
            program.stop();
            if (savedTilePassBlending) glEnable(GL_BLEND);
        }
    }

    void renderWithPriorityMetadata(IntIndexedView hScroll, ShortIndexedView lineVScroll,
            ShortIndexedView columnVScroll, int midpoint, int extraBuffer, int vScroll, boolean noHScroll, boolean logical, boolean keepPriority) {
        if (!initialized) return;
        priorityHScrollLength = hScroll.size();
        if (priorityHScroll.length < priorityHScrollLength) priorityHScroll = new int[priorityHScrollLength];
        for (int i = 0; i < priorityHScrollLength; i++) priorityHScroll[i] = hScroll.get(i);
        priorityLineVScrollLength = lineVScroll == null ? 0 : lineVScroll.size();
        if (priorityLineVScroll.length < priorityLineVScrollLength) priorityLineVScroll = new short[priorityLineVScrollLength];
        for (int i = 0; i < priorityLineVScrollLength; i++) priorityLineVScroll[i] = lineVScroll.get(i);
        priorityColumnVScrollLength = columnVScroll == null ? 0 : columnVScroll.size();
        if (priorityColumnVScroll.length < priorityColumnVScrollLength) priorityColumnVScroll = new short[priorityColumnVScrollLength];
        for (int i = 0; i < priorityColumnVScrollLength; i++) priorityColumnVScroll[i] = columnVScroll.get(i);
        priorityMidpoint = midpoint;
        priorityExtraBuffer = extraBuffer;
        priorityVScroll = vScroll;
        priorityNoHScroll = noHScroll;
        priorityColumns = preparedColumns;
        priorityColumnPhaseX = cinematicColumnPhaseX;
        priorityShimmerFrame = shimmerFrameCounter;
        priorityShimmerStyle = shimmerStyle;
        priorityShimmerWaterline = shimmerWaterlineScreenY;
        priorityReplayReady = false;
        priorityMetadata = keepPriority ? KEEP_PRIORITY : OPAQUE_COLOUR;
        logicalColour = logical;
        try {
            renderWithScrollWide(hScroll, lineVScroll, columnVScroll, midpoint, extraBuffer, vScroll, noHScroll);
            priorityReplayReady = true;
        } finally {
            logicalColour = false;
            priorityMetadata = 0;
        }
    }

    void renderPriorityMask() { replayBackground(PRIORITY_MASK); }

    void renderHighPriorityColour(boolean logical) {
        logicalColour = logical;
        try {
            replayBackground(HIGH_COLOUR);
        } finally {
            logicalColour = false;
        }
    }

    /** Reuse the last complete scroll inputs to cover the right of the
     * outgoing picture. The caller owns the offscreen viewport and target. */
    void renderRunwayExtension(int width) {
        if (!initialized || !priorityReplayReady) throw new IllegalStateException("Runway requires a completed background");
        int previous = pinnedDisplayWidth;
        try {
            pinDisplayWidth(width);
            replayBackground(FULL_COLOUR);
        } finally {
            pinDisplayWidth(previous);
        }
    }

    private void replayBackground(int output) {
        if (!initialized || !priorityReplayReady) return;
        var savedColumns = preparedColumns;
        int savedColumnPhase = cinematicColumnPhaseX;
        cinematicColumnPhaseX = priorityColumnPhaseX;
        int savedShimmerFrame = shimmerFrameCounter;
        int savedShimmerStyle = shimmerStyle;
        float savedShimmerWaterline = shimmerWaterlineScreenY;
        preparedColumns = priorityColumns;
        shimmerFrameCounter = priorityShimmerFrame;
        shimmerStyle = priorityShimmerStyle;
        shimmerWaterlineScreenY = priorityShimmerWaterline;
        priorityMetadata = OPAQUE_COLOUR;
        priorityOutput = output;
        try {
            renderWithScrollWide(priorityHScrollView,
                    priorityLineVScrollLength == 0 ? null : priorityLineVScrollView,
                    priorityColumnVScrollLength == 0 ? null : priorityColumnVScrollView,
                    priorityMidpoint, priorityExtraBuffer, priorityVScroll, priorityNoHScroll);
        } finally {
            priorityMetadata = 0;
            priorityOutput = FULL_COLOUR;
            preparedColumns = savedColumns;
            cinematicColumnPhaseX = savedColumnPhase;
            shimmerFrameCounter = savedShimmerFrame;
            shimmerStyle = savedShimmerStyle;
            shimmerWaterlineScreenY = savedShimmerWaterline;
        }
    }

    private void renderUploadedScroll(int scrollMidpoint, int extraBuffer, int fboVScroll,
            boolean noHScroll, boolean usePerLineVScroll, boolean usePerColumnVScroll) {

        // ES 3 has at least 16 fragment units. Preserve the tilemap on 0..8
        // across both colour and priority draws, with parallax on 9..14.
        int base = driver() instanceof com.openggf.platform.gl.GlesState ? 9 : 0;
        // Bind the scanline textures before shader use; macOS may validate samplers
        // at program-use time.
        hScrollBuffer.bind(base + 1);
        if (vScrollBuffer != null) {
            vScrollBuffer.bind(base + 2);
        }
        if (vScrollColumnBuffer != null) {
            vScrollColumnBuffer.bind(base + 3);
        }

        var columns = preparedColumns;
        if (columns != null) {
            glActiveTexture(GL_TEXTURE4 + base);
            if (remapXBuffer == null || remapXBuffer.getEntryCount() != columns.sourceX().size()) {
                if (remapXBuffer != null) { remapXBuffer.cleanup(); remapYBuffer.cleanup(); }
                remapXBuffer = new VScrollBuffer(columns.sourceX().size());
                remapYBuffer = new VScrollBuffer(columns.yOffsets().size());
                remapXBuffer.init(); remapYBuffer.init();
                uploadedColumns = null;
            }
            if (uploadedColumns != columns) {
                remapXBuffer.upload(columns.sourceX()); remapYBuffer.upload(columns.yOffsets());
                uploadedColumns = columns;
            }
            remapXBuffer.bind(base + 4); remapYBuffer.bind(base + 5);
        } else {
            // Valid sampler bindings are required even when the branch is disabled.
            hScrollBuffer.bind(base + 4); hScrollBuffer.bind(base + 5);
        }

        // Bind shader and set uniforms
        parallaxShader.use();
        com.openggf.platform.gl.GL.glUniform1f(cinematicColumnPhaseLocation, cinematicColumnPhaseX);
        com.openggf.platform.gl.GL.glUniform1i(priorityMetadataLocation, priorityMetadata);
        com.openggf.platform.gl.GL.glUniform1i(priorityMaskLocation, priorityOutput);
        com.openggf.platform.gl.GL.glUniform1i(remapEnabledLocation, columns != null ? 1 : 0);
        com.openggf.platform.gl.GL.glUniform1i(remapXLocation, base + 4);
        com.openggf.platform.gl.GL.glUniform1i(remapYLocation, base + 5);
        com.openggf.platform.gl.GL.glUniform1f(remapEndYLocation,
                columns != null ? columns.sourceYEndExclusive() : 0);
        parallaxShader.cacheUniformLocations();

        // Set texture units
        parallaxShader.setBackgroundTexture(base);
        parallaxShader.setHScrollTexture(base + 1);
        parallaxShader.setVScrollTexture(base + 2);
        parallaxShader.setVScrollColumnTexture(base + 3);

        // Get viewport for resolution independence
        GraphicsManager gm = this.graphicsManager;
        float viewportX = gm.getViewportX();
        float viewportY = gm.getViewportY();
        float realWidth = gm.getViewportWidth();
        float realHeight = gm.getViewportHeight();
        if (priorityOutput == PRIORITY_MASK || logicalColour) {
            // Colour and mask both use the logical target's viewport, even
            // when the host window is scaled or letterboxed.
            if (GraphicsSceneInternalAccess.ownedSceneViewport(gm) != null) {
                var tilePriority = gm.getTilePriorityFBO();
                viewportX = 0;
                viewportY = 0;
                realWidth = tilePriority.getWidth();
                realHeight = tilePriority.getHeight();
            } else {
                glGetIntegerv(GL_VIEWPORT, priorityViewport);
                viewportX = priorityViewport[0];
                viewportY = priorityViewport[1];
                realWidth = priorityViewport[2];
                realHeight = priorityViewport[3];
            }
        }

        // Set dimensions and scroll
        // BGTextureWidth = renderWidth (wrap period), FBOAllocationWidth = fboAllocWidth (UV mapping)
        parallaxShader.setScreenDimensions(realWidth, realHeight);
        com.openggf.graphics.ParallaxShaderInternalAccess.setLogicalHeight(parallaxShader, hScrollBuffer.lineCount());
        parallaxShader.setActiveDisplayWidth(pinnedDisplayWidth > 0 ? pinnedDisplayWidth
                : (float) GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        parallaxShader.setBGTextureDimensions(renderWidth, renderHeight);
        parallaxShader.setFBOAllocationWidth(fboAllocWidth);
        // The allocation only grows: a split-screen visit or a taller plane can leave it taller than this raster.
        com.openggf.platform.gl.GL.glUniform1f(allocationHeightLocation, fboAllocHeight);

        // Pass scroll midpoint and extra buffer to shader
        parallaxShader.setScrollMidpoint(scrollMidpoint);
        parallaxShader.setExtraBuffer(extraBuffer);
        parallaxShader.setVScroll((float) fboVScroll);
        parallaxShader.setViewportOffset(viewportX, viewportY);
        parallaxShader.setBackdropColor(backdropR, backdropG, backdropB);
        parallaxShader.setFillTransparentWithBackdrop(true);
        parallaxShader.setNoHScroll(noHScroll);
        parallaxShader.setUsePerLineVScroll(usePerLineVScroll);
        parallaxShader.setUsePerColumnVScroll(usePerColumnVScroll);
        parallaxShader.setShimmerParams(base == 0 || shimmerStyle != 0 ? shimmerFrameCounter : 0,
                shimmerStyle, shimmerWaterlineScreenY);

        // Bind textures
        glActiveTexture(GL_TEXTURE0 + base);
        glBindTexture(GL_TEXTURE_2D, fboTextureId);

        // Draw fullscreen quad
        drawFullscreenQuad();

        parallaxShader.stop();
        if (base == 0) {
            hScrollBuffer.unbind(4);
            hScrollBuffer.unbind(5);
            hScrollBuffer.unbind(1);
            if (vScrollBuffer != null) vScrollBuffer.unbind(2);
            if (vScrollColumnBuffer != null) vScrollColumnBuffer.unbind(3);
        }
        glActiveTexture(GL_TEXTURE0);
    }

    private int pinnedDisplayWidth;

    /**
     * A positive width composes for a picture of that many logical columns instead of the
     * configured display; zero returns to the display. For passes that own a fixed-width target.
     */
    void pinDisplayWidth(int width) {
        pinnedDisplayWidth = Math.max(0, width);
    }

    void setColumns(com.openggf.game.internal.BackgroundColumnRemap.Columns columns) {
        preparedColumns = columns;
    }

    private static int columnCount(int width) {
        return (width + 15) / 16;
    }

    /**
     * The renderer outlives game sessions. A launch or resume at a new aspect
     * needs a matching terrain target and every visible scroll column. The
     * background period target grows separately in {@link #ensureCapacity}.
     */
    void applyResolvedDisplayWidth(int screenWidth) {
        if (terrainTarget != null && screenWidth > 0) terrainTarget.resize(screenWidth, hScrollBuffer.lineCount());
        resizeScrollColumns(screenWidth);
    }

    private void resizeScrollColumns(int screenWidth) {
        int columns = columnCount(Math.max(1, screenWidth));
        if (vScrollColumnBuffer == null || vScrollColumnBuffer.getEntryCount() == columns) return;
        vScrollColumnBuffer.cleanup();
        vScrollColumnBuffer = new VScrollBuffer(columns);
        vScrollColumnBuffer.init();
    }

    /**
     * Draw a fullscreen quad for the parallax pass.
     * Note: The parallax shader uses gl_FragCoord for positioning,
     * so no projection matrix is needed. The quad coordinates are
     * arbitrary since the shader only cares about fragment screen position.
     */
    private void drawFullscreenQuad() {
        quadRenderer.draw(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
    }

    /**
     * Ensure the FBO is at least the given size. Grow-only — never shrinks.
     * Level loading reserves the ordinary raster size. Tile passes request a
     * larger allocation only when their raster actually needs it.
     */
    public void ensureCapacity(int width, int height) {
        if (!initialized || width <= fboAllocWidth && height <= fboAllocHeight) {
            return;
        }

        int newWidth = Math.max(width, fboAllocWidth);
        int newHeight = Math.max(height, fboAllocHeight);
        int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);

        try {
            // Delete old FBO resources
            FboHelper.destroy(fboHandle);
            fboAllocWidth = newWidth;
            fboAllocHeight = newHeight;
            createFBO(newWidth, newHeight);
            LOGGER.info("BackgroundRenderer FBO grown to " + newWidth + "x" + newHeight);
        } finally {
            restoreFramebufferBindings(drawFbo, readFbo);
        }
    }

    private static void restoreFramebufferBindings(int drawFbo, int readFbo) {
        if (drawFbo == readFbo) {
            glBindFramebuffer(GL_FRAMEBUFFER, drawFbo);
            return;
        }
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
    }

    /**
     * Get the FBO texture ID (for debugging or external use).
     */
    public int getFBOTextureId() {
        return fboTextureId;
    }

    /**
     * Get the FBO allocation width (for callers that need the actual GPU texture size).
     */
    public int getFBOAllocWidth() {
        return fboAllocWidth;
    }

    /**
     * Check if renderer is initialized.
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Clean up all OpenGL resources.
     */
    public void cleanup() {
        preparedColumns = null;
        priorityColumns = null;
        priorityReplayReady = false;
        if (remapXBuffer != null) {
            remapXBuffer.cleanup(); remapYBuffer.cleanup();
            remapXBuffer = null; remapYBuffer = null; uploadedColumns = null;
        }
        if (hScrollBuffer != null) {
            hScrollBuffer.cleanup();
        }
        if (overlayHScrollBuffer != null) {
            overlayHScrollBuffer.cleanup();
            overlayHScrollBuffer = null;
        }
        if (vScrollBuffer != null) {
            vScrollBuffer.cleanup();
        }
        if (vScrollColumnBuffer != null) {
            vScrollColumnBuffer.cleanup();
        }
        if (parallaxShader != null) {
            parallaxShader.cleanup();
        }
        if (terrainTarget != null) {
            terrainTarget.cleanup();
            terrainTarget = null;
        }
        if (terrainMaskShader != null) {
            terrainMaskShader.cleanup();
            terrainMaskShader = null;
        }
        if (terrainRowShader != null) {
            terrainRowShader.cleanup();
            terrainRowShader = null;
        }
        if (terrainShader != null) {
            terrainShader.cleanup();
            terrainShader = null;
        }
        quadRenderer.cleanup();
        FboHelper.destroy(fboHandle);
        fboHandle = null;
        fboId = -1;
        fboTextureId = -1;
        fboDepthId = -1;
        initialized = false;
    }
}
