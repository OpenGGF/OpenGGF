package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static com.openggf.platform.gl.GL.*;

/**
 * Instanced renderer for batched 8x8 pattern draws.
 * Uses a single quad VBO with per-instance attributes.
 */
public class InstancedPatternRenderer {
    private static final Logger LOGGER = Logger.getLogger(InstancedPatternRenderer.class.getName());
    private static final Pattern GL_VERSION_NUMBER = Pattern.compile("(\\d+)\\.(\\d+)");

    private static final int MAX_PATTERNS_PER_BATCH = 4096;
    static final int FLOATS_PER_INSTANCE = 10; // x,y,w,h,u0,v0,u1,v1,palette,highPriority
    // Flushes per frame roughly track render-priority boundaries, so 8 pooled
    // commands cover typical frames; pooled commands hold native FloatBuffers,
    // hence the hard cap rather than an unbounded pool.
    private static final int COMMAND_POOL_LIMIT = 8;
    /** Bytes of one full batch in the instance stream. */
    private static final long MAX_BATCH_BYTES = (long) MAX_PATTERNS_PER_BATCH * FLOATS_PER_INSTANCE * Float.BYTES;
    /**
     * Desktop GL appends batches into fresh ranges and orphans the store on rollover.
     * OpenGL ES replaces the store for each batch and keeps the attribute offsets fixed.
     */
    static final long INSTANCE_STREAM_BYTES = 4 * MAX_BATCH_BYTES;
    /** Diagnostic opt-in: drain accumulated GL errors before every instanced batch. */
    static final String DRAIN_GL_ERRORS_PROPERTY = "openggf.gl.drainInstancedErrors";
    private static final String PRIORITY_FRAGMENT_SHADER_PATH = "shaders/shader_instanced_priority.glsl";

    private final GraphicsManager graphicsManager;
    private final int screenHeight;
    private final float[] instanceData;
    private SoftwarePatternBatch triangles;
    private ScreenBandBatch screenBands;

    ScreenBandBatch beginScreenBands() {
        if (screenBands == null) return null;
        screenBands.begin();
        return screenBands;
    }
    private final boolean drainGlErrors;

    private int instanceCount;
    private boolean batchActive;
    private boolean supported;
    private boolean initialized;

    private ShaderProgram instancedShader;
    private WaterShaderProgram instancedWaterShader;
    private ShaderProgram instancedPriorityShader;  // Priority-aware instanced shader

    private int vaoId;
    private int quadVboId;
    private int instanceVboId;
    private long instanceStreamCursor;

    private AttribLocations defaultAttribs;
    private AttribLocations waterAttribs;
    private AttribLocations priorityAttribs;

    // Cached uniform locations for projection and camera offset (shared by all shaders)
    private int cachedDefaultProjectionLoc = -1;
    private int cachedDefaultCameraOffsetLoc = -1;
    private int cachedWaterProjectionLoc = -1;
    private int cachedWaterCameraOffsetLoc = -1;
    private int cachedPriorityProjectionLoc = -1;
    private int cachedPriorityCameraOffsetLoc = -1;

    // Cached uniform locations for priority shader to avoid glGetUniformLocation calls
    private int cachedTilePriorityTexLoc = -1;
    private int cachedScreenSizeLoc = -1;
    private int cachedViewportOffsetLoc = -1;

    // Cached uniform locations for underwater palette support in priority shader
    private int cachedUnderwaterPaletteLoc = -1;
    private int cachedWaterlineScreenYLoc = -1;
    private int cachedWindowHeightLoc = -1;
    private int cachedScreenHeightLoc = -1;
    private int cachedWaterEnabledLoc = -1;
    private int cachedNativeSpriteOwnershipLoc = -1;
    private int cachedTilePriorityAvailableLoc = -1;

    private final ArrayDeque<InstancedBatchCommand> commandPool = new ArrayDeque<>();

    public InstancedPatternRenderer(GraphicsManager graphicsManager, SonicConfigurationService configService) {
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
        Objects.requireNonNull(configService, "configService");
        this.screenHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
        this.instanceData = new float[MAX_PATTERNS_PER_BATCH * FLOATS_PER_INSTANCE];
        // glGetError forces a client/driver round trip (a full glthread sync on Mesa),
        // so the per-batch drain is a diagnostic opt-in rather than tied to debug view.
        this.drainGlErrors = Boolean.getBoolean(DRAIN_GL_ERRORS_PROPERTY);
    }

    // Display height resolved once per batch in beginBatch() and reused by every
    // addPattern/addStripPattern call (thousands per frame). Safe because FBO
    // projection state never changes between beginBatch() and endBatch(): call
    // sites (e.g. special-stage background renderers) set up FBO projection
    // BEFORE creating the batch and restore it after the batch is flushed.
    private int batchDisplayHeight;
    private int batchAtlasIndex;
    private boolean batchUsePriorityShader;
    private boolean batchUseWaterShader;
    private boolean batchUnderwaterPalette;
    private boolean batchGhostEffectActive;
    private boolean batchGhostColour;
    private float batchGhostAlpha;

    /**
     * Resolves the current display height for Y coordinate calculations.
     * When rendering to an FBO, this returns the FBO height.
     * Otherwise returns the normal screen height.
     */
    private int resolveDisplayHeight() {
        RenderProjection projection = graphicsManager.getProjectionSource();
        if (projection != null && projection.isFBOProjectionActive()) {
            return projection.getCurrentDisplayHeight();
        }
        return screenHeight;
    }

    public void init(String vertexShaderPath, String fragmentShaderPath, String waterFragmentPath)
            throws IOException {
        if (initialized) {
            return;
        }
        supported = isInstancingSupported();
        if (!supported) {
            LOGGER.info("Instanced rendering not supported; falling back to non-instanced batching.");
            return;
        }
        instancedShader = new ShaderProgram(vertexShaderPath, fragmentShaderPath);
        instancedShader.cacheUniformLocations();
        instancedWaterShader = new WaterShaderProgram(vertexShaderPath, waterFragmentPath);
        instancedWaterShader.cacheUniformLocations();
        instancedPriorityShader = new ShaderProgram(vertexShaderPath, PRIORITY_FRAGMENT_SHADER_PATH);
        instancedPriorityShader.cacheUniformLocations();

        defaultAttribs = queryAttribLocations(instancedShader);
        waterAttribs = queryAttribLocations(instancedWaterShader);
        priorityAttribs = queryAttribLocations(instancedPriorityShader);

        // Cache projection and camera offset uniform locations for all shaders
        int defaultProgramId = instancedShader.getProgramId();
        cachedDefaultProjectionLoc = glGetUniformLocation(defaultProgramId, "ProjectionMatrix");
        cachedDefaultCameraOffsetLoc = glGetUniformLocation(defaultProgramId, "CameraOffset");

        int waterProgramId = instancedWaterShader.getProgramId();
        cachedWaterProjectionLoc = glGetUniformLocation(waterProgramId, "ProjectionMatrix");
        cachedWaterCameraOffsetLoc = glGetUniformLocation(waterProgramId, "CameraOffset");

        int priorityProgramId = instancedPriorityShader.getProgramId();
        cachedPriorityProjectionLoc = glGetUniformLocation(priorityProgramId, "ProjectionMatrix");
        cachedPriorityCameraOffsetLoc = glGetUniformLocation(priorityProgramId, "CameraOffset");

        // Cache uniform locations for priority shader
        cachedTilePriorityTexLoc = glGetUniformLocation(priorityProgramId, "TilePriorityTexture");
        cachedScreenSizeLoc = glGetUniformLocation(priorityProgramId, "ScreenSize");
        cachedViewportOffsetLoc = glGetUniformLocation(priorityProgramId, "ViewportOffset");
        cachedNativeSpriteOwnershipLoc = glGetUniformLocation(priorityProgramId, "NativeSpriteOwnership");
        cachedTilePriorityAvailableLoc = glGetUniformLocation(priorityProgramId, "TilePriorityAvailable");

        // Cache underwater palette uniform locations for priority shader
        cachedUnderwaterPaletteLoc = glGetUniformLocation(priorityProgramId, "UnderwaterPalette");
        cachedWaterlineScreenYLoc = glGetUniformLocation(priorityProgramId, "WaterlineScreenY");
        cachedWindowHeightLoc = glGetUniformLocation(priorityProgramId, "WindowHeight");
        cachedScreenHeightLoc = glGetUniformLocation(priorityProgramId, "ScreenHeight");
        cachedWaterEnabledLoc = glGetUniformLocation(priorityProgramId, "WaterEnabled");

        if (isEmbedded() && SoftwarePatternBatch.supports(glGetString(GL_RENDERER))) {
            triangles = new SoftwarePatternBatch();
        } else {
            try {
                screenBands = new ScreenBandBatch(graphicsManager);
            } catch (ShaderLoader.Rejected rejected) {
                LOGGER.warning("Using scissored tile batches because the screen band shader failed: "
                        + rejected.getMessage());
            }
        }
        initBuffers();
        configureVertexArray();
        initialized = true;
        LOGGER.info("Instanced pattern renderer initialized.");
    }

    public boolean isSupported() {
        return supported;
    }

    /** Submit one zero-area quad. The active coverage scope selects the priority program as usual. */
    void drawEmptyBatch() {
        var batch = obtainCommand();
        batch.load(new float[FLOATS_PER_INSTANCE], 1, 0, false, false, false, false, false, 1f);
        batch.execute(0, 0, 1, 1);
    }

    public ShaderProgram getInstancedShaderProgram() {
        return instancedShader;
    }

    public WaterShaderProgram getInstancedWaterShaderProgram() {
        return instancedWaterShader;
    }

    public void beginBatch() {
        beginBatch(0);
    }

    public void beginBatch(int atlasIndex) {
        instanceCount = 0;
        batchDisplayHeight = resolveDisplayHeight();
        batchAtlasIndex = atlasIndex;
        batchUsePriorityShader = graphicsManager.isUseSpritePriorityShader() && instancedPriorityShader != null;
        batchUseWaterShader = graphicsManager.getShaderProgram() instanceof WaterShaderProgram;
        batchUnderwaterPalette = graphicsManager.isUseUnderwaterPaletteForBackground();
        batchGhostEffectActive = graphicsManager.isGhostRenderEffectActive();
        batchGhostColour = graphicsManager.isGhostRenderColourPreserved();
        batchGhostAlpha = graphicsManager.getGhostRenderAlpha();
        batchActive = true;
    }

    public boolean isBatchActive() {
        return batchActive;
    }

    /** Cancels a partially built batch without creating or executing a draw command. */
    public void cancelBatch() {
        instanceCount = 0;
        batchDisplayHeight = 0;
        batchAtlasIndex = 0;
        batchActive = false;
    }

    /** Admission invokes manager callbacks before the caller samples cached tile attributes. */
    boolean admitPattern(PatternAtlas.Entry entry) {
        if (!batchActive || instanceCount >= MAX_PATTERNS_PER_BATCH
                || entry.atlasIndex() != batchAtlasIndex
                || batchUsePriorityShader != (graphicsManager.isUseSpritePriorityShader() && instancedPriorityShader != null)
                || batchUseWaterShader != (graphicsManager.getShaderProgram() instanceof WaterShaderProgram)
                || batchUnderwaterPalette != graphicsManager.isUseUnderwaterPaletteForBackground()
                || batchGhostEffectActive != graphicsManager.isGhostRenderEffectActive()
                || batchGhostColour != graphicsManager.isGhostRenderColourPreserved()
                || batchGhostAlpha != graphicsManager.getGhostRenderAlpha()) {
            return false;
        }
        return true;
    }

    /** Appends an admitted tile once, without repeating admission callbacks. */
    void appendAdmittedPattern(PatternAtlas.Entry entry, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, int x, int y) {
        appendAdmittedPattern(entry, paletteIndex, hFlip, vFlip, piecePriority, x, y, 8, 8);
    }

    void appendAdmittedPattern(PatternAtlas.Entry entry, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, int x, int y, int width, int height) {
        // Display height resolved once per batch in beginBatch() (FBO-aware)
        int screenY = batchDisplayHeight - y - height;
        float u0 = entry.u0();
        float u1 = entry.u1();
        float v0 = entry.v0();
        float v1 = entry.v1();
        if (hFlip) {
            float tmp = u0;
            u0 = u1;
            u1 = tmp;
        }
        if (!vFlip) {
            float tmp = v0;
            v0 = v1;
            v1 = tmp;
        }

        // High-priority tiles bypass occlusion. The manager mask already includes
        // global overrides (lost rings, hurt state, bonus stage player override).
        GraphicsManager gm = graphicsManager;
        float highPriority = piecePriority
                ? 0.0f : gm.getCurrentSpriteTileOcclusionPaletteMask();

        int offset = instanceCount * FLOATS_PER_INSTANCE;
        instanceData[offset] = x;
        instanceData[offset + 1] = screenY;
        instanceData[offset + 2] = width;
        instanceData[offset + 3] = height;
        instanceData[offset + 4] = u0;
        instanceData[offset + 5] = v0;
        instanceData[offset + 6] = u1;
        instanceData[offset + 7] = v1;
        instanceData[offset + 8] = paletteIndex;
        instanceData[offset + 9] = highPriority;
        instanceCount++;
    }

    /**
     * Adds pixel rows {@code [rowStart, rowEnd)} (screen order, 0 = tile top) of an
     * 8x8 tile whose top is at {@code y}. V is interpolated along the same top/bottom
     * mapping {@link #appendAdmittedPattern} uses, so rows 0-8 reproduce it exactly. Takes the
     * tile attributes as primitives to keep this layer free of level types.
     */
    public boolean addPatternRows(PatternAtlas.Entry entry, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, int x, int y, int rowStart, int rowEnd) {
        return addPatternRegion(entry, paletteIndex, hFlip, vFlip, piecePriority, x, y, 0, 8, rowStart, rowEnd);
    }

    /** Clip in screen order, after applying both flips to the source coordinates. */
    boolean addPatternRegion(PatternAtlas.Entry entry, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, int x, int y, int left, int right, int rowStart, int rowEnd) {
        if (!admitPattern(entry)) return false;
        if (rowStart >= rowEnd || left >= right) return true;
        int screenY = batchDisplayHeight - y - rowEnd;
        float u0 = hFlip ? entry.u1() : entry.u0();
        float u1 = hFlip ? entry.u0() : entry.u1();
        // addPattern puts entry.v0 on the top edge unless the tile is V-flipped.
        float vTop = vFlip ? entry.v1() : entry.v0();
        float vBottom = vFlip ? entry.v0() : entry.v1();

        GraphicsManager gm = graphicsManager;
        float highPriority = piecePriority
                ? 0.0f : gm.getCurrentSpriteTileOcclusionPaletteMask();

        int offset = instanceCount * FLOATS_PER_INSTANCE;
        instanceData[offset] = x + left;
        instanceData[offset + 1] = screenY;
        instanceData[offset + 2] = right - left;
        instanceData[offset + 3] = rowEnd - rowStart;
        instanceData[offset + 4] = left == 0 ? u0 : u0 + (u1 - u0) * (left / 8f);
        instanceData[offset + 5] = vTop + (vBottom - vTop) * (rowEnd / 8.0f);
        instanceData[offset + 6] = right == 8 ? u1 : u0 + (u1 - u0) * (right / 8f);
        instanceData[offset + 7] = vTop + (vBottom - vTop) * (rowStart / 8.0f);
        instanceData[offset + 8] = paletteIndex;
        instanceData[offset + 9] = highPriority;
        instanceCount++;
        return true;
    }

    boolean acceptsStripGrid(int cells) {
        return getClass() == InstancedPatternRenderer.class && batchActive && batchAtlasIndex == 0
                && instanceCount == 0 && cells <= MAX_PATTERNS_PER_BATCH;
    }

    int batchHeight() { return batchDisplayHeight; }

    void copyStripGrid(float[] destination) {
        System.arraycopy(instanceData, 0, destination, 0, instanceCount * FLOATS_PER_INSTANCE);
    }

    void restoreStripGrid(float[] source, int count) {
        System.arraycopy(source, 0, instanceData, 0, count * FLOATS_PER_INSTANCE);
        instanceCount = count;
    }

    void appendAdmittedStripPattern(PatternAtlas.Entry entry, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, int x, int y, int stripIndex) {
        // Display height resolved once per batch in beginBatch() (FBO-aware)
        int screenY = batchDisplayHeight - y - 2;

        int rowTop = stripIndex * 2;
        int rowBottom = stripIndex * 2 + 1;
        float rowStep = (entry.v1() - entry.v0()) / 8.0f;
        float stripTop = entry.v0() + rowStep * ((7 - rowTop) + 0.5f);
        float stripBottom = entry.v0() + rowStep * ((7 - rowBottom) + 0.5f);

        float u0;
        float u1;
        if (hFlip) {
            u0 = entry.u1();
            u1 = entry.u0();
        } else {
            u0 = entry.u0();
            u1 = entry.u1();
        }

        float v0;
        float v1;
        if (vFlip) {
            v0 = stripTop;
            v1 = stripBottom;
        } else {
            v0 = stripBottom;
            v1 = stripTop;
        }

        // High-priority tiles bypass the already mapped global occlusion mask.
        GraphicsManager gm = graphicsManager;
        float highPriority = piecePriority
                ? 0.0f : gm.getCurrentSpriteTileOcclusionPaletteMask();

        int offset = instanceCount * FLOATS_PER_INSTANCE;
        instanceData[offset] = x;
        instanceData[offset + 1] = screenY;
        instanceData[offset + 2] = 8f;
        instanceData[offset + 3] = 2f;
        instanceData[offset + 4] = u0;
        instanceData[offset + 5] = v0;
        instanceData[offset + 6] = u1;
        instanceData[offset + 7] = v1;
        instanceData[offset + 8] = paletteIndex;
        instanceData[offset + 9] = highPriority;
        instanceCount++;
    }

    // Debug counter to limit log spam (enable for debugging sprite rendering issues)
    private static int debugInstancedFrameCounter = 0;
    private static boolean logAfterTitleCard = false;
    public static void enablePostTitleCardLogging() {
        logAfterTitleCard = true;
        debugInstancedFrameCounter = 0;
    }

    public GLCommandable endBatch() {

        if (instanceCount == 0) {
            batchActive = false;
            return null;
        }
        GraphicsManager gm = graphicsManager;
        InstancedBatchCommand command = obtainCommand();
        command.load(instanceData, instanceCount, batchAtlasIndex, batchUsePriorityShader,
                batchUseWaterShader, batchUnderwaterPalette, batchGhostEffectActive, batchGhostColour, batchGhostAlpha);
        instanceCount = 0;
        batchActive = false;
        return command;
    }

    public void cleanup() {
        cancelBatch();
        if (screenBands != null) screenBands.cleanup();
        if (vaoId != 0) {
            glDeleteVertexArrays(vaoId);
        }
        if (quadVboId != 0) {
            glDeleteBuffers(quadVboId);
        }
        if (instanceVboId != 0) {
            glDeleteBuffers(instanceVboId);
        }
        vaoId = 0;
        quadVboId = 0;
        instanceVboId = 0;
        instanceStreamCursor = 0;
        if (instancedShader != null) {
            instancedShader.cleanup();
        }
        if (instancedWaterShader != null) {
            instancedWaterShader.cleanup();
        }
        if (instancedPriorityShader != null) {
            instancedPriorityShader.cleanup();
        }
        instancedShader = null;
        instancedWaterShader = null;
        instancedPriorityShader = null;
        defaultAttribs = null;
        waterAttribs = null;
        priorityAttribs = null;
        initialized = false;
        supported = false;
        releaseBatchStorage();
    }

    /**
     * Cleanup for headless mode (no GL context available).
     * Resets internal state without making GL calls.
     */
    public void cleanupHeadless() {
        cancelBatch();
        vaoId = 0;
        quadVboId = 0;
        instanceVboId = 0;
        instanceStreamCursor = 0;
        instancedShader = null;
        instancedWaterShader = null;
        instancedPriorityShader = null;
        defaultAttribs = null;
        waterAttribs = null;
        priorityAttribs = null;
        initialized = false;
        supported = false;
        releaseBatchStorage();
    }

    /** Release the native staging buffers even when the context has already gone away. */
    private void releaseBatchStorage() {
        if (screenBands != null) {
            screenBands.releaseBuffer();
            screenBands = null;
        }
        if (triangles != null) {
            triangles.close();
            triangles = null;
        }
        InstancedBatchCommand command;
        while ((command = commandPool.pollFirst()) != null) {
            command.release();
        }
    }

    private void initBuffers() {
        if (quadVboId != 0) {
            return;
        }
        // Create VAO (required for OpenGL 3.2+ core profile)
        vaoId = glGenVertexArrays();
        quadVboId = glGenBuffers();
        instanceVboId = glGenBuffers();

        FloatBuffer quadBuffer = MemoryUtil.memAllocFloat(8);
        quadBuffer.put(0f).put(0f);
        quadBuffer.put(1f).put(0f);
        quadBuffer.put(0f).put(1f);
        quadBuffer.put(1f).put(1f);
        quadBuffer.flip();

        glBindBuffer(GL_ARRAY_BUFFER, quadVboId);
        glBufferData(GL_ARRAY_BUFFER, quadBuffer, GL_STATIC_DRAW);
        if (triangles != null) {
            glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
            glBufferData(GL_ARRAY_BUFFER, triangles.capacityBytes(), GL_STREAM_DRAW);
        } else if (!isEmbedded()) {
            glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
            glBufferData(GL_ARRAY_BUFFER, INSTANCE_STREAM_BYTES, GL_STREAM_DRAW);
        }
        instanceStreamCursor = 0;
        glBindBuffer(GL_ARRAY_BUFFER, 0);

        MemoryUtil.memFree(quadBuffer);
    }

    private void configureVertexArray() {
        if (vaoId == 0 || quadVboId == 0 || instanceVboId == 0) {
            return;
        }

        glBindVertexArray(vaoId);

        if (triangles != null) {
            glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
            triangles.configureAttributes();
        } else {
            glBindBuffer(GL_ARRAY_BUFFER, quadVboId);
            configureVertexAttributes(defaultAttribs);
            configureVertexAttributes(waterAttribs);
            configureVertexAttributes(priorityAttribs);

            glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
            configureInstanceAttributes(defaultAttribs);
            configureInstanceAttributes(waterAttribs);
            configureInstanceAttributes(priorityAttribs);
        }
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    private void configureVertexAttributes(AttribLocations attribs) {
        if (attribs == null || attribs.vertexPos < 0) {
            return;
        }
        glEnableVertexAttribArray(attribs.vertexPos);
        glVertexAttribPointer(attribs.vertexPos, 2, GL_FLOAT, false, 0, 0L);
        glVertexAttribDivisor(attribs.vertexPos, 0);
    }

    private void configureInstanceAttributes(AttribLocations attribs) {
        if (attribs == null) {
            return;
        }
        int stride = FLOATS_PER_INSTANCE * Float.BYTES;
        enableInstanceAttrib(attribs.instancePos, 2, stride, 0L);
        enableInstanceAttrib(attribs.instanceSize, 2, stride, 2L * Float.BYTES);
        enableInstanceAttrib(attribs.instanceUv0, 2, stride, 4L * Float.BYTES);
        enableInstanceAttrib(attribs.instanceUv1, 2, stride, 6L * Float.BYTES);
        enableInstanceAttrib(attribs.instancePalette, 1, stride, 8L * Float.BYTES);
        enableInstanceAttrib(attribs.instanceHighPriority, 1, stride, 9L * Float.BYTES);
    }

    /** Re-points the bound VAO's instance attributes at a batch's range of the stream. */
    private static void pointInstanceAttributes(AttribLocations attribs, long base) {
        if (attribs == null) {
            return;
        }
        int stride = FLOATS_PER_INSTANCE * Float.BYTES;
        pointInstanceAttrib(attribs.instancePos, 2, stride, base);
        pointInstanceAttrib(attribs.instanceSize, 2, stride, base + 2L * Float.BYTES);
        pointInstanceAttrib(attribs.instanceUv0, 2, stride, base + 4L * Float.BYTES);
        pointInstanceAttrib(attribs.instanceUv1, 2, stride, base + 6L * Float.BYTES);
        pointInstanceAttrib(attribs.instancePalette, 1, stride, base + 8L * Float.BYTES);
        pointInstanceAttrib(attribs.instanceHighPriority, 1, stride, base + 9L * Float.BYTES);
    }

    private static void pointInstanceAttrib(int location, int size, int stride, long offset) {
        if (location >= 0) {
            glVertexAttribPointer(location, size, GL_FLOAT, false, stride, offset);
        }
    }

    /**
     * Returns the next free offset in the desktop stream, or -1 if this batch needs a new store.
     */
    static long reserveInstanceRange(long cursor, long bytes, long capacity) {
        return cursor + bytes > capacity ? -1 : cursor;
    }

    private void enableInstanceAttrib(int location, int size, int stride, long offset) {
        if (location < 0) {
            return;
        }
        glEnableVertexAttribArray(location);
        glVertexAttribPointer(location, size, GL_FLOAT, false, stride, offset);
        glVertexAttribDivisor(location, 1);
    }

    static boolean isInstancingSupported() {
        // Instanced draws and vertex attribute divisors are core in GLES 3.0.
        if (isEmbedded()) return true;
        return atLeastGl33(glGetString(GL_VERSION));
    }

    static boolean atLeastGl33(String version) {
        if (version == null) return true;
        var number = GL_VERSION_NUMBER.matcher(version);
        if (!number.find()) return true;
        try {
            int major = Integer.parseInt(number.group(1));
            int minor = Integer.parseInt(number.group(2));
            // Desktop GL 3.1 supports instanced draws, and 3.3 adds attribute divisors.
            return major > 3 || (major == 3 && minor >= 3);
        } catch (NumberFormatException ignored) {
            return true;
        }
    }

    private AttribLocations queryAttribLocations(ShaderProgram program) {
        int programId = program.getProgramId();
        return new AttribLocations(
                glGetAttribLocation(programId, "VertexPos"),
                glGetAttribLocation(programId, "InstancePos"),
                glGetAttribLocation(programId, "InstanceSize"),
                glGetAttribLocation(programId, "InstanceUv0"),
                glGetAttribLocation(programId, "InstanceUv1"),
                glGetAttribLocation(programId, "InstancePalette"),
                glGetAttribLocation(programId, "InstanceHighPriority"));
    }

    private InstancedBatchCommand obtainCommand() {
        InstancedBatchCommand command = commandPool.pollFirst();
        if (command == null) {
            command = new InstancedBatchCommand();
        }
        command.leased = true;
        return command;
    }

    private void recycleCommand(InstancedBatchCommand command) {
        if (commandPool.size() < COMMAND_POOL_LIMIT) {
            commandPool.addLast(command);
        } else {
            command.release();
        }
    }

    private static class AttribLocations {
        private final int vertexPos;
        private final int instancePos;
        private final int instanceSize;
        private final int instanceUv0;
        private final int instanceUv1;
        private final int instancePalette;
        private final int instanceHighPriority;

        private AttribLocations(int vertexPos, int instancePos, int instanceSize,
                int instanceUv0, int instanceUv1, int instancePalette, int instanceHighPriority) {
            this.vertexPos = vertexPos;
            this.instancePos = instancePos;
            this.instanceSize = instanceSize;
            this.instanceUv0 = instanceUv0;
            this.instanceUv1 = instanceUv1;
            this.instancePalette = instancePalette;
            this.instanceHighPriority = instanceHighPriority;
        }
    }

    private class InstancedBatchCommand implements GLCommandable {
        private FloatBuffer instanceBuffer;
        private int instanceCount;
        private int floatCount;
        private boolean usePriorityShader;
        private boolean useWaterShader;
        private boolean useUnderwaterPalette;
        private int atlasIndex;
        private boolean capturedGhostEffectActive;
        private boolean capturedGhostColour;
        private float capturedGhostAlpha;
        private boolean leased;

        private void load(float[] data, int instanceCount, int atlasIndex, boolean usePriorityShader,
                          boolean useWaterShader, boolean useUnderwaterPalette,
                          boolean ghostEffectActive, boolean ghostColour, float ghostAlpha) {
            this.instanceCount = instanceCount;
            this.floatCount = instanceCount * FLOATS_PER_INSTANCE;
            this.usePriorityShader = usePriorityShader;
            this.useWaterShader = useWaterShader;
            this.useUnderwaterPalette = useUnderwaterPalette;
            this.atlasIndex = atlasIndex;
            this.capturedGhostEffectActive = ghostEffectActive;
            this.capturedGhostColour = ghostColour;
            this.capturedGhostAlpha = ghostAlpha;
            instanceBuffer = ensureBuffer(instanceBuffer, floatCount);
            instanceBuffer.clear();
            instanceBuffer.put(data, 0, floatCount);
            instanceBuffer.flip();
        }

        /** Frees the native instance buffer. Call only when discarding the command. */
        private void release() {
            if (instanceBuffer != null) {
                MemoryUtil.memFree(instanceBuffer);
                instanceBuffer = null;
            }
        }

        @Override
        public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
            try {
                executeLeased(cameraX, cameraY, cameraWidth, cameraHeight);
            } finally {
                discard();
            }
        }

        private void executeLeased(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
            if (instanceCount == 0 || instancedShader == null) {
                return;
            }

            // Only drain accumulated GL errors in debug view builds.
            if (drainGlErrors) {
                while (glGetError() != GL_NO_ERROR) { /* drain errors */ }
            }
            GraphicsManager gm = graphicsManager;
            boolean useWaterShader = this.useWaterShader;
            // Use captured priority shader state from batch creation time
            boolean usePriorityShader = this.usePriorityShader || gm.nativeSpriteOwnershipActive();

            // Select the appropriate shader based on mode
            ShaderProgram shader;
            if (usePriorityShader) {
                shader = instancedPriorityShader;
            } else if (useWaterShader) {
                shader = instancedWaterShader;
            } else {
                shader = instancedShader;
            }
            if (shader == null) {
                return;
            }

            shader.use();
            shader.cacheUniformLocations();
            // Share tilemap bindings for the atlas and both palettes. Unit 15
            // is outside both the tilemap and the parallax sampler ranges.
            boolean shared = driver() instanceof com.openggf.platform.gl.GlesState;
            int paletteUnit = shared ? 3 : 0;
            int atlasUnit = shared ? 2 : 1;
            int waterUnit = shared ? 4 : 2;
            int priorityUnit = shared ? 15 : 5;
            glUniform1i(shader.getPaletteLocation(), paletteUnit);
            glUniform1i(shader.getIndexedColorTextureLocation(), atlasUnit);
            shader.setPaletteLine(-1.0f);
            shader.setTotalPaletteLines((float) RenderContext.getTotalPaletteLines());
            shader.setGhostEffect(capturedGhostEffectActive, capturedGhostColour, capturedGhostAlpha);

            // Set priority uniforms if using the priority shader
            // Priority is now per-instance via InstanceHighPriority attribute,
            // but we still need to bind the tile priority FBO texture and screen size
            if (usePriorityShader) {
                TilePriorityFBO fbo = gm.getTilePriorityFBO();
                if (cachedNativeSpriteOwnershipLoc != -1) glUniform1i(cachedNativeSpriteOwnershipLoc, gm.nativeSpriteOwnershipActive() ? 1 : 0);
                if (cachedTilePriorityAvailableLoc != -1) glUniform1i(cachedTilePriorityAvailableLoc, fbo != null && fbo.isInitialized() ? 1 : 0);
                if (fbo != null && fbo.isInitialized()) {
                    // Use cached uniform locations instead of glGetUniformLocation every batch
                    if (cachedTilePriorityTexLoc != -1) {
                        int fboTexId = fbo.getTextureId();
                        glActiveTexture(GL_TEXTURE0 + priorityUnit);
                        glBindTexture(GL_TEXTURE_2D, fboTexId);
                        glUniform1i(cachedTilePriorityTexLoc, priorityUnit);

                        // Use cached viewport dimensions from GraphicsManager
                        if (cachedScreenSizeLoc != -1) {
                            glUniform2f(cachedScreenSizeLoc, gm.getViewportWidth(), gm.getViewportHeight());
                        }

                        if (cachedViewportOffsetLoc != -1) {
                            glUniform2f(cachedViewportOffsetLoc, gm.getViewportX(), gm.getViewportY());
                        }
                        glActiveTexture(GL_TEXTURE0);
                    }
                }

                // Bind underwater palette for per-scanline palette switching
                Integer underwaterPaletteId = gm.getUnderwaterPaletteTextureId();
                if (underwaterPaletteId != null && cachedUnderwaterPaletteLoc != -1) {
                    glActiveTexture(GL_TEXTURE0 + waterUnit);
                    glBindTexture(GL_TEXTURE_2D, underwaterPaletteId);
                    glUniform1i(cachedUnderwaterPaletteLoc, waterUnit);
                    glActiveTexture(GL_TEXTURE0);
                }

                // Set water uniforms from cached values in GraphicsManager
                if (cachedWaterEnabledLoc != -1) {
                    glUniform1i(cachedWaterEnabledLoc, gm.isWaterEnabled() ? 1 : 0);
                }
                if (cachedWaterlineScreenYLoc != -1) {
                    glUniform1f(cachedWaterlineScreenYLoc, gm.getWaterlineScreenY());
                }
                if (cachedWindowHeightLoc != -1) {
                    glUniform1f(cachedWindowHeightLoc, gm.getWindowHeight());
                }
                if (cachedScreenHeightLoc != -1) {
                    glUniform1f(cachedScreenHeightLoc, gm.getScreenHeight());
                }
            }

            Integer paletteTextureId;
            if (useUnderwaterPalette) {
                paletteTextureId = gm.getUnderwaterPaletteTextureId();
                if (paletteTextureId == null) {
                    paletteTextureId = gm.getCombinedPaletteTextureId();
                }
            } else {
                paletteTextureId = gm.getCombinedPaletteTextureId();
            }
            if (paletteTextureId != null) {
                glActiveTexture(GL_TEXTURE0 + paletteUnit);
                glBindTexture(GL_TEXTURE_2D, paletteTextureId);
            }

            Integer atlasTextureId = gm.getPatternAtlasTextureId(atlasIndex);
            if (atlasTextureId != null) {
                glActiveTexture(GL_TEXTURE0 + atlasUnit);
                glBindTexture(GL_TEXTURE_2D, atlasTextureId);
            }

            if (shader instanceof WaterShaderProgram) {
                WaterShaderProgram waterShader = (WaterShaderProgram) shader;
                Integer underwaterPaletteId = gm.getUnderwaterPaletteTextureId();
                if (underwaterPaletteId != null) {
                    glActiveTexture(GL_TEXTURE0 + waterUnit);
                    glBindTexture(GL_TEXTURE_2D, underwaterPaletteId);
                    int loc = waterShader.getUnderwaterPaletteLocation();
                    if (loc != -1) {
                        glUniform1i(loc, waterUnit);
                    }
                    glActiveTexture(GL_TEXTURE0);
                }
            }

            // Select attribute locations based on which shader we're using
            AttribLocations attribs;
            if (usePriorityShader) {
                attribs = priorityAttribs;
            } else if (useWaterShader) {
                attribs = waterAttribs;
            } else {
                attribs = defaultAttribs;
            }
            if (attribs == null || quadVboId == 0 || instanceVboId == 0) {
                shader.stop();
                return;
            }

            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

            // Bind VAO (required for OpenGL 3.2+ core profile)
            glBindVertexArray(vaoId);

            // Set projection matrix uniform - REQUIRED for correct rendering
            int projectionLoc;
            if (usePriorityShader) {
                projectionLoc = cachedPriorityProjectionLoc;
            } else if (useWaterShader) {
                projectionLoc = cachedWaterProjectionLoc;
            } else {
                projectionLoc = cachedDefaultProjectionLoc;
            }
            if (projectionLoc != -1) {
                float[] projMatrix = gm.getProjectionMatrixBuffer();
                if (projMatrix != null) {
                    glUniformMatrix4fv(projectionLoc, false, projMatrix);
                }
            }

            // Set camera offset uniform (replaces glTranslatef)
            // X is negated to scroll objects left when camera moves right
            // Y is NOT negated because vertex Y is already in screen space (flipped from Genesis coords)
            int cameraOffsetLoc;
            if (usePriorityShader) {
                cameraOffsetLoc = cachedPriorityCameraOffsetLoc;
            } else if (useWaterShader) {
                cameraOffsetLoc = cachedWaterCameraOffsetLoc;
            } else {
                cameraOffsetLoc = cachedDefaultCameraOffsetLoc;
            }
            if (cameraOffsetLoc != -1) {
                glUniform2f(cameraOffsetLoc, -cameraX, cameraY);
            }

            if (triangles != null) {
                glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
                triangles.draw(instanceBuffer, instanceCount);
            } else {
                uploadInstances(attribs);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, instanceCount);
            }

            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindVertexArray(0);

            shader.stop();
            glDisable(GL_BLEND);

            PatternRenderCommand.resetFrameState();
        }

        private void uploadInstances(AttribLocations attribs) {
            glBindBuffer(GL_ARRAY_BUFFER, instanceVboId);
            instanceBuffer.rewind();
            instanceBuffer.limit(floatCount);
            if (isEmbedded()) {
                // A mobile driver can stall on a sub-range update while an earlier draw
                // uses the same buffer. Replace the store and reuse the VAO set up at init.
                glBufferData(GL_ARRAY_BUFFER, instanceBuffer, GL_DYNAMIC_DRAW);
                return;
            }

            long bytes = (long) floatCount * Float.BYTES;
            long base = reserveInstanceRange(instanceStreamCursor, bytes, INSTANCE_STREAM_BYTES);
            if (base < 0) {
                // Orphan: queued draws keep the old storage; this batch starts a new one.
                glBufferData(GL_ARRAY_BUFFER, INSTANCE_STREAM_BYTES, GL_STREAM_DRAW);
                base = 0;
            }
            glBufferSubData(GL_ARRAY_BUFFER, base, instanceBuffer);
            instanceStreamCursor = base + bytes;
            pointInstanceAttributes(attribs, base);
        }

        @Override
        public void discard() {
            if (!leased) {
                return;
            }
            leased = false;
            recycleCommand(this);
        }

        /**
         * Ensures buffer has required capacity, pre-allocating at max capacity
         * to avoid mid-frame native memory allocations.
         */
        private FloatBuffer ensureBuffer(FloatBuffer buffer, int required) {
            if (buffer == null) {
                // Pre-allocate at max batch capacity
                return MemoryUtil.memAllocFloat(MAX_PATTERNS_PER_BATCH * FLOATS_PER_INSTANCE);
            }
            if (buffer.capacity() < required) {
                MemoryUtil.memFree(buffer);
                return MemoryUtil.memAllocFloat(MAX_PATTERNS_PER_BATCH * FLOATS_PER_INSTANCE);
            }
            return buffer;
        }

        private void enableAttrib(int location, int size, int type, int stride, long offset) {
            if (location < 0) {
                return;
            }
            glEnableVertexAttribArray(location);
            glVertexAttribPointer(location, size, type, false, stride, offset);
        }
    }
}
