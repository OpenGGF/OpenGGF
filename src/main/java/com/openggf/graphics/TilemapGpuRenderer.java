package com.openggf.graphics;

import com.openggf.game.EngineOnly;
import com.openggf.util.ShortIndexedView;
import com.openggf.graphics.TilemapResidencyState.ForegroundResidencyState;
import com.openggf.graphics.TilemapResidencyState.BackgroundResidencyState;
import com.openggf.util.IntIndexedView;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.function.Supplier;
import java.util.logging.Logger;

import com.openggf.platform.memory.MemoryUtil;

import static com.openggf.platform.gl.GL.*;

/**
 * GPU renderer that draws a tilemap texture into the current framebuffer.
 */
@com.openggf.game.ModApi
public class TilemapGpuRenderer {
    private static final Logger LOGGER = Logger.getLogger(TilemapGpuRenderer.class.getName());

    @com.openggf.game.ModApi
    public enum Layer {
        BACKGROUND,
        FOREGROUND
    }

    private TilemapShaderProgram shader;
    private boolean stockShader;
    private TilemapShaderProgram backgroundShader;
    private Supplier<PatternAtlas> atlasSource = () -> null;

    void setAtlasSource(Supplier<PatternAtlas> atlasSource) {
        this.atlasSource = atlasSource;
    }

    // Package-only diagnostic access keeps GL program ownership out of the Mod API.
    TilemapShaderProgram samplingShaderForDiagnostics() {
        return shader;
    }

    private TilemapTexture backgroundTexture = new TilemapTexture(true);
    private boolean cinematicBackgroundActive;

    /** An owned descriptor texture keeps cinematic window uploads outside native GPU residency. */
    void withCinematicBackground(CinematicBackgroundResidency residency, Runnable draw) {
        if (cinematicBackgroundActive) throw new IllegalStateException("Nested cinematic background residency");
        // Pending row spans belong to the native foreground texture; escalate them to a
        // full upload so the restored residency republishes them after the private draw.
        if (foregroundPendingSpanCount > 0 || foregroundPendingColumns.count() > 0) {
            foregroundDirty = true;
            foregroundPendingSpanCount = 0;
            foregroundPendingColumns.clear();
        }
        BackgroundResidencyState saved = captureBackgroundResidency();
        // The private draw publishes its own foreground array, which clears the coverage owner
        // of the native one; the native image may still be streaming, so restore it with it.
        ForegroundCoverage savedCoverage = foregroundCoverage;
        var savedForeground = new ForegroundResidencyState(foregroundTexture, foregroundWindowTexture,
                foregroundData, foregroundWidthTiles, foregroundHeightTiles, foregroundDirty,
                foregroundWindow, foregroundVerticalScrollSplit, uploadedWindowDescriptors);
        foregroundTexture = residency.foregroundTexture;
        foregroundWindowTexture = residency.foregroundWindowTexture;
        foregroundData = null; foregroundWidthTiles = 0; foregroundHeightTiles = 0; foregroundDirty = false;
        foregroundWindow = null; foregroundVerticalScrollSplit = null; uploadedWindowDescriptors = null;
        PatternLookupBuffer savedLookupTexture = patternLookup;
        patternLookup = residency.lookup == null ? cinematicPatternLookup : residency.lookup;
        byte[] savedLookup = lookupData;
        int savedLookupSize = lookupSize;
        boolean savedLookupDirty = lookupDirty;
        boolean savedClipHorizontal = clipHorizontal;
        lookupData = null; lookupSize = 0; lookupDirty = false;
        cinematicBackgroundActive = true;
        if (residency.keptForeground == null) {
            restoreBackgroundResidency(new BackgroundResidencyState(residency.texture, null, null, null, 0, 0, false, false, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 0, -1, 0));
        } else {
            restoreBackgroundResidency(residency.keptBackground);
            restoreForegroundResidency(residency.keptForeground);
            lookupData = residency.keptLookup; lookupSize = residency.keptLookupSize; lookupDirty = residency.keptLookupDirty;
        }
        boolean drawn = false;
        try { draw.run(); drawn = true; }
        finally {
            if (drawn && residency.lookup != null) {
                residency.keptBackground = captureBackgroundResidency();
                residency.keptForeground = new ForegroundResidencyState(foregroundTexture, foregroundWindowTexture,
                        foregroundData, foregroundWidthTiles, foregroundHeightTiles, foregroundDirty,
                        foregroundWindow, foregroundVerticalScrollSplit, uploadedWindowDescriptors);
                residency.keptLookup = lookupData; residency.keptLookupSize = lookupSize; residency.keptLookupDirty = lookupDirty;
            } else residency.forget();
            restoreBackgroundResidency(saved);
            restoreForegroundResidency(savedForeground);
            foregroundCoverage = savedCoverage;
            clipHorizontal = savedClipHorizontal;
            patternLookup = savedLookupTexture;
            lookupData = savedLookup; lookupSize = savedLookupSize; lookupDirty = savedLookupDirty;
            cinematicBackgroundActive = false;
        }
    }

    private void restoreForegroundResidency(ForegroundResidencyState state) {
        foregroundTexture = state.texture();
        foregroundWindowTexture = state.windowTexture();
        foregroundData = state.data();
        foregroundWidthTiles = state.width(); foregroundHeightTiles = state.height();
        foregroundDirty = state.dirty(); foregroundWindow = state.window();
        foregroundVerticalScrollSplit = state.split(); uploadedWindowDescriptors = state.uploadedWindow();
    }

    private BackgroundResidencyState captureBackgroundResidency() {
        return new BackgroundResidencyState(backgroundTexture, backgroundData, backgroundColumnUploadData, backgroundRowUploadData, backgroundWidthTiles, backgroundHeightTiles, backgroundDirty, backgroundIncrementalDirty, backgroundRingBaseXTiles, backgroundRingBaseYTiles, backgroundPendingSourceColumn, backgroundPendingDestinationColumn, backgroundPendingColumnCount, backgroundPendingSourceRow, backgroundPendingDestinationRow, backgroundPendingRowCount, backgroundRenderRingBaseXOverride, backgroundRenderRingBaseYOverride, backgroundContentGeneration, backgroundRenderGenerationOverride, bgVdpWrapHeight);
    }

    private void restoreBackgroundResidency(BackgroundResidencyState state) {
        backgroundTexture = state.backgroundTexture();
        backgroundData = state.backgroundData();
        backgroundColumnUploadData = state.backgroundColumnUploadData();
        backgroundRowUploadData = state.backgroundRowUploadData();
        backgroundWidthTiles = state.backgroundWidthTiles();
        backgroundHeightTiles = state.backgroundHeightTiles();
        backgroundDirty = state.backgroundDirty();
        backgroundIncrementalDirty = state.backgroundIncrementalDirty();
        backgroundRingBaseXTiles = state.backgroundRingBaseXTiles();
        backgroundRingBaseYTiles = state.backgroundRingBaseYTiles();
        backgroundPendingSourceColumn = state.backgroundPendingSourceColumn();
        backgroundPendingDestinationColumn = state.backgroundPendingDestinationColumn();
        backgroundPendingColumnCount = state.backgroundPendingColumnCount();
        backgroundPendingSourceRow = state.backgroundPendingSourceRow();
        backgroundPendingDestinationRow = state.backgroundPendingDestinationRow();
        backgroundPendingRowCount = state.backgroundPendingRowCount();
        backgroundRenderRingBaseXOverride = state.backgroundRenderRingBaseXOverride();
        backgroundRenderRingBaseYOverride = state.backgroundRenderRingBaseYOverride();
        backgroundContentGeneration = state.backgroundContentGeneration();
        backgroundRenderGenerationOverride = state.backgroundRenderGenerationOverride();
        bgVdpWrapHeight = state.bgVdpWrapHeight();
    }

    private TilemapTexture foregroundTexture = new TilemapTexture(true);
    private int preparedBackgroundColumn;

    /** One lookup table, one allocation or one private background column per tick.
     * The foreground is filled later alongside its matching collision column. */
    PreparedLevelGraphics.Transfer stagePreparedPlanes(TilemapGpuRenderer live, int columnWidth, int tileBudget) {
        if (lookupDirty) {
            if (lookupSize <= 0 || lookupSize > tileBudget) {
                throw new IllegalStateException("Invalid prepared pattern lookup");
            }
            patternLookup.upload(lookupData, lookupSize);
            lookupDirty = false;
            return PreparedLevelGraphics.Transfer.LOOKUP;
        }
        if (foregroundData != null && !foregroundTexture.hasStorage(foregroundWidthTiles, foregroundHeightTiles)) {
            foregroundTexture.init(foregroundWidthTiles, foregroundHeightTiles);
            return PreparedLevelGraphics.Transfer.FOREGROUND_STORAGE;
        }
        if (backgroundData == null) return PreparedLevelGraphics.Transfer.COMPLETE;
        if (!backgroundTexture.hasStorage(backgroundWidthTiles, backgroundHeightTiles)) {
            backgroundTexture.init(backgroundWidthTiles, backgroundHeightTiles);
            return PreparedLevelGraphics.Transfer.BACKGROUND_STORAGE;
        }
        if (preparedBackgroundColumn == backgroundWidthTiles) return PreparedLevelGraphics.Transfer.COMPLETE;
        int count = Math.min(Math.min(columnWidth, tileBudget / backgroundHeightTiles),
                backgroundWidthTiles - preparedBackgroundColumn);
        if (!live.backgroundTexture.uploadColumnsTo(backgroundTexture, backgroundData, backgroundWidthTiles, backgroundHeightTiles,
                preparedBackgroundColumn, preparedBackgroundColumn, count)) {
            throw new IllegalStateException("Invalid prepared background slice");
        }
        preparedBackgroundColumn += count;
        return PreparedLevelGraphics.Transfer.BACKGROUND_COLUMN;
    }

    void uploadPreparedColumn(TilemapGpuRenderer live, int first, int count) {
        if (foregroundData != null && !live.foregroundTexture.uploadColumnsTo(foregroundTexture, foregroundData,
                foregroundWidthTiles, foregroundHeightTiles, first, first, count)) {
            throw new IllegalStateException("Prepared foreground column outside its texture");
        }
    }

    /** Refuse a stale layout. A synchronous full upload is never a valid handoff. */
    void takePreparedPlanes(TilemapGpuRenderer prepared) {
        if (foregroundData != prepared.foregroundData || backgroundData != prepared.backgroundData
                || lookupData != prepared.lookupData || prepared.lookupDirty
                || lookupData != null && prepared.patternLookup.getSize() != lookupSize
                || foregroundData != null && !prepared.foregroundTexture.hasStorage(foregroundWidthTiles, foregroundHeightTiles)
                || backgroundData != null && !prepared.backgroundTexture.hasStorage(backgroundWidthTiles, backgroundHeightTiles)) {
            throw new IllegalStateException("Prepared terrain no longer matches the destination");
        }
        if (lookupData != null) {
            var previous = patternLookup;
            patternLookup = prepared.patternLookup;
            prepared.patternLookup = previous;
            lookupDirty = false;
        }
        if (foregroundData != null) {
            foregroundTexture.exchangeStorage(prepared.foregroundTexture);
            foregroundDirty = false;
        }
        if (backgroundData != null) {
            backgroundTexture.exchangeStorage(prepared.backgroundTexture);
            backgroundDirty = false;
        }
    }

    void releasePreparedPlanes() {
        patternLookup.cleanup();
        foregroundTexture.cleanup();
        backgroundTexture.cleanup();
    }

    TilemapTexture foregroundTextureForDiagnostics() { return foregroundTexture; }
    TilemapTexture backgroundTextureForDiagnostics() { return backgroundTexture; }
    int lookupTextureForDiagnostics() { return patternLookup.getTextureId(); }

    private TilemapTexture foregroundWindowTexture = new TilemapTexture();
    private ForegroundWindow foregroundWindow;
    private com.openggf.graphics.ForegroundScrollSplit foregroundVerticalScrollSplit;

    void setForegroundVerticalScrollSplit(
            com.openggf.graphics.ForegroundScrollSplit split) {
        foregroundVerticalScrollSplit = split;
    }
    private int[] uploadedWindowDescriptors;
    private final int[] savedWindowScissor = new int[4];

    public void setForegroundWindow(ForegroundWindow window) {
        foregroundWindow = window;
    }
    private PatternLookupBuffer patternLookup = new PatternLookupBuffer();
    private final PatternLookupBuffer cinematicPatternLookup = new PatternLookupBuffer();
    private final HScrollBuffer foregroundLineScrollBuffer = new HScrollBuffer(true);
    private VScrollBuffer columnVScrollBuffer;
    private final QuadRenderer quadRenderer = new QuadRenderer();

    /**
     * Construct with the configured viewport width.
     * Column count scales as ceil(screenWidth/16): 20 at native 320px.
     * The caller (GraphicsManager) reads the configured width and injects it here
     * so this low-level class stays free of GameServices / SonicConfiguration.
     *
     * @param screenWidth viewport width in pixels (e.g. 320 for native)
     */
    public TilemapGpuRenderer(int screenWidth) {
        columnVScrollBuffer = new VScrollBuffer(columnCount(screenWidth));
    }

    /**
     * No-arg constructor for tests or callers without access to config.
     * Defaults to native 320px (20 vscroll columns).
     */
    public TilemapGpuRenderer() {
        this(320);
    }

    private static int columnCount(int width) {
        return Math.max(1, (Math.max(1, width) + 15) / 16);
    }

    public void applyResolvedDisplayWidth(int screenWidth) {
        int resolvedColumnCount = columnCount(screenWidth);
        if (columnVScrollBuffer.getEntryCount() == resolvedColumnCount) {
            return;
        }

        boolean rendererInitialized = shader != null;
        if (rendererInitialized) {
            columnVScrollBuffer.cleanup();
        }
        columnVScrollBuffer = new VScrollBuffer(resolvedColumnCount);
        if (rendererInitialized) {
            columnVScrollBuffer.init();
        }
        perColumnVScroll = false;
    }

    public int getVScrollColumnCapacity() {
        return columnVScrollBuffer.getEntryCount();
    }

    // Dummy 1x1 textures used as fallback when no real texture is available.
    // This prevents macOS OpenGL driver warnings about unbound samplers.
    private int dummyTextureId = 0;
    private int dummyScrollTextureId = 0;

    private byte[] backgroundData;
    private byte[] backgroundColumnUploadData;
    private byte[] backgroundRowUploadData;
    private int backgroundWidthTiles;
    private int backgroundHeightTiles;
    private boolean backgroundDirty = false;
    private boolean backgroundIncrementalDirty = false;
    private int backgroundRingBaseXTiles = 0;
    private int backgroundRingBaseYTiles = 0;
    private int backgroundPendingSourceColumn = 0;
    private int backgroundPendingDestinationColumn = 0;
    private int backgroundPendingColumnCount = 0;
    private int backgroundPendingSourceRow = 0;
    private int backgroundPendingDestinationRow = 0;
    private int backgroundPendingRowCount = 0;
    private int backgroundRenderRingBaseXOverride = -1;
    private int backgroundRenderRingBaseYOverride = -1;
    private int backgroundContentGeneration = 0;
    private int backgroundRenderGenerationOverride = -1;

    private byte[] foregroundData;
    private int foregroundWidthTiles;
    private int foregroundHeightTiles;
    private boolean foregroundDirty = false;
    // Disjoint row spans [first, end) of foregroundData awaiting upload into the existing
    // texture. Edits in separate parts of the level stay separate uploads; past the cap
    // the two closest spans merge.
    private static final int MAX_FOREGROUND_ROW_SPANS = 8;
    private final int[] foregroundPendingSpanFirst = new int[MAX_FOREGROUND_ROW_SPANS + 1];
    private final int[] foregroundPendingSpanEnd = new int[MAX_FOREGROUND_ROW_SPANS + 1];
    private int foregroundPendingSpanCount;
    // Disjoint tile-column spans awaiting upload: columns a streamed image drew since
    // its last upload (see ForegroundCoverage).
    private final PendingSpans foregroundPendingColumns = new PendingSpans(MAX_FOREGROUND_ROW_SPANS);
    // Owner of a foreground image still being drawn; consulted before each foreground draw.
    private ForegroundCoverage foregroundCoverage;
    // Range of the per-line foreground H-scroll words of the next draw, when known.
    private boolean perLineForegroundRangeKnown;
    private int perLineForegroundMinScroll;
    private int perLineForegroundMaxScroll;

    private byte[] lookupData;
    private int lookupSize;
    private boolean lookupDirty = false;

    // Per-line scroll state (set before render, reset after)
    private boolean perLineScroll = false;
    private int perLineHScrollTextureId = 0;
    private float perLineScreenHeight = 224.0f;
    private float perLineVdpWrapWidth = 0.0f;
    private float perLineNametableBase = 0.0f;
    private float perLineScrollSampleYOffsetPx = 0.0f;
    private float upperBandWrapHeightPx = 0.0f;
    private float upperBandWrapWidthTiles = 0.0f;
    private boolean perColumnVScroll = false;
    private int cinematicColumnPhaseX;
    private int cinematicNativeColumnCount;

    void setCinematicColumnPhase(int phase) {
        phase = Math.floorMod(phase, 16);
        if (cinematicColumnPhaseX == phase) return;
        if (phase != 0 && cinematicColumnPhaseX == 0)
            cinematicNativeColumnCount = columnVScrollBuffer.getEntryCount();
        cinematicColumnPhaseX = phase;
        applyResolvedDisplayWidth((cinematicNativeColumnCount + (phase == 0 ? 0 : 1)) * 16);
    }


    private float bgVdpWrapHeight = 0.0f;

    private int shimmerFrameCounter = 0;
    private int shimmerStyle = 0;

    public void init(String shaderPath) throws IOException {
        if (shader == null) {
            shader = new TilemapShaderProgram(shaderPath);
            shader.cacheUniformLocations();
            stockShader = GraphicsManager.TILEMAP_SHADER_PATH.equals(shaderPath);
            if (driver() instanceof com.openggf.platform.gl.GlesState) {
                // Keep the plane dimensions, wrap and scroll uniforms resident.
                // Parallax already separates the two draws, so this costs no
                // extra program switches. Both programs use the same GLSL.
                backgroundShader = new TilemapShaderProgram(shaderPath);
                backgroundShader.cacheUniformLocations();
            }

            // Create a dummy 1x1 texture to bind to unused sampler units.
            // This prevents macOS OpenGL driver warnings about unbound samplers
            // when the shader is first validated.
            dummyTextureId = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, dummyTextureId);
            ByteBuffer pixel = MemoryUtil.memAlloc(4);
            try {
                pixel.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0).flip();
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            } finally {
                MemoryUtil.memFree(pixel);
            }
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindTexture(GL_TEXTURE_2D, 0);

            // Use a complete zero scroll table, with the same format and
            // sampler state as the active one. Switching to per-line scroll
            // should only change data, even on drivers specialising the first
            // draw for a particular texture shape.
            dummyScrollTextureId = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, dummyScrollTextureId);
            FloatBuffer emptyScroll = MemoryUtil.memAllocFloat(HScrollBuffer.VISIBLE_LINES);
            try {
                for (int i = 0; i < HScrollBuffer.VISIBLE_LINES; i++) {
                    emptyScroll.put(0.0f);
                }
                emptyScroll.flip();
                glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, emptyScroll.remaining(), 1, 0, GL_RED, GL_FLOAT, emptyScroll);
            } finally {
                MemoryUtil.memFree(emptyScroll);
            }
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glBindTexture(GL_TEXTURE_2D, 0);

            columnVScrollBuffer.init();
            foregroundLineScrollBuffer.init();

            LOGGER.info("Tilemap GPU renderer initialized.");
        }
        quadRenderer.init();
    }

    public void setTilemapData(Layer layer, byte[] data, int widthTiles, int heightTiles) {
        if (layer == Layer.FOREGROUND) {
            if (data != foregroundData) {
                // A coverage owner describes one array; another array needs its own registration.
                this.foregroundCoverage = null;
            }
            this.foregroundData = data;
            this.foregroundWidthTiles = widthTiles;
            this.foregroundHeightTiles = heightTiles;
            this.foregroundDirty = true;
            this.foregroundPendingSpanCount = 0;
            this.foregroundPendingColumns.clear();
        } else {
            this.backgroundData = data;
            this.backgroundWidthTiles = widthTiles;
            this.backgroundHeightTiles = heightTiles;
            this.backgroundDirty = true;
            this.backgroundIncrementalDirty = false;
            this.backgroundPendingColumnCount = 0;
            this.backgroundPendingRowCount = 0;
            this.backgroundRingBaseXTiles = 0;
            this.backgroundRingBaseYTiles = 0;
            this.backgroundContentGeneration++;
        }
    }

    /**
     * Republishes rows {@code firstRow..firstRow+rowCount-1} of the foreground array that
     * is already resident. Any other array or geometry, or a pending full upload, takes
     * the ordinary {@link #setTilemapData} path. Overlapping or adjacent spans join;
     * separate ones upload separately, up to {@link #MAX_FOREGROUND_ROW_SPANS}.
     */
    void setForegroundTilemapRows(byte[] data, int widthTiles, int heightTiles, int firstRow, int rowCount) {
        if (foregroundDirty || data != foregroundData || widthTiles != foregroundWidthTiles
                || heightTiles != foregroundHeightTiles || rowCount <= 0
                || firstRow < 0 || firstRow > heightTiles - rowCount) {
            setTilemapData(Layer.FOREGROUND, data, widthTiles, heightTiles);
            return;
        }
        int first = firstRow;
        int end = firstRow + rowCount;
        // Absorb every pending span the new one overlaps or touches.
        for (int i = foregroundPendingSpanCount - 1; i >= 0; i--) {
            if (foregroundPendingSpanFirst[i] <= end && first <= foregroundPendingSpanEnd[i]) {
                first = Math.min(first, foregroundPendingSpanFirst[i]);
                end = Math.max(end, foregroundPendingSpanEnd[i]);
                removeForegroundPendingSpan(i);
            }
        }
        foregroundPendingSpanFirst[foregroundPendingSpanCount] = first;
        foregroundPendingSpanEnd[foregroundPendingSpanCount] = end;
        foregroundPendingSpanCount++;
        if (foregroundPendingSpanCount > MAX_FOREGROUND_ROW_SPANS) {
            mergeClosestForegroundPendingSpans();
        }
    }

    /**
     * Republishes tile columns {@code firstColumn..firstColumn+columnCount-1} (every row)
     * of the foreground array that is already resident. Any other array or geometry, or a
     * pending full upload, takes the ordinary {@link #setTilemapData} path.
     */
    void setForegroundTilemapColumns(byte[] data, int widthTiles, int heightTiles,
                                     int firstColumn, int columnCount) {
        if (foregroundDirty || data != foregroundData || widthTiles != foregroundWidthTiles
                || heightTiles != foregroundHeightTiles || columnCount <= 0
                || firstColumn < 0 || firstColumn > widthTiles - columnCount) {
            setTilemapData(Layer.FOREGROUND, data, widthTiles, heightTiles);
            return;
        }
        foregroundPendingColumns.add(firstColumn, firstColumn + columnCount);
    }

    /**
     * Registers the owner of the resident foreground array while parts of it are still
     * undrawn, or clears it ({@code null}). Replacing the array clears it as well.
     */
    void setForegroundCoverage(byte[] data, ForegroundCoverage coverage) {
        if (coverage == null) {
            foregroundCoverage = null;
        } else if (data == foregroundData) {
            foregroundCoverage = coverage;
        }
    }

    ForegroundCoverage foregroundCoverageForDiagnostics() { return foregroundCoverage; }

    int foregroundPendingColumnCountForDiagnostics() { return foregroundPendingColumns.total(); }

    /**
     * Asks the coverage owner to draw what this foreground draw can sample: screen X
     * {@code 0..windowWidth-1} shifted by the uniform world offset, or by each line's
     * H-scroll word when per-line scroll is active (plus the at most 3px LZ shimmer).
     * Per-line scroll whose words are not known here (a texture supplied by another
     * owner) covers the whole image.
     */
    private void coverForegroundDraw(int windowWidth, float worldOffsetX) {
        ForegroundCoverage coverage = foregroundCoverage;
        byte[] data = foregroundData;
        int first;
        int last;
        if (perLineScroll) {
            if (!perLineForegroundRangeKnown) {
                coverage.coverAll(data);
                return;
            }
            first = -perLineForegroundMaxScroll;
            last = -perLineForegroundMinScroll + windowWidth - 1;
        } else {
            first = (int) Math.floor(worldOffsetX);
            last = first + windowWidth;
        }
        coverage.coverColumns(data, first - FOREGROUND_COVERAGE_SLACK_PX, last + FOREGROUND_COVERAGE_SLACK_PX);
    }

    /** Shimmer (3px) and fractional offsets, rounded up to a tile pair. */
    private static final int FOREGROUND_COVERAGE_SLACK_PX = 16;

    private void recordPerLineForegroundRange(IntIndexedView packedHScroll) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int i = 0, n = packedHScroll.size(); i < n; i++) {
            int word = (short) (packedHScroll.get(i) >>> 16);
            min = Math.min(min, word);
            max = Math.max(max, word);
        }
        perLineForegroundMinScroll = min;
        perLineForegroundMaxScroll = max;
        perLineForegroundRangeKnown = true;
    }

    private void recordPerLineForegroundRange(int[] packedHScroll) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int packed : packedHScroll) {
            int word = (short) (packed >>> 16);
            min = Math.min(min, word);
            max = Math.max(max, word);
        }
        perLineForegroundMinScroll = min;
        perLineForegroundMaxScroll = max;
        perLineForegroundRangeKnown = true;
    }

    private void removeForegroundPendingSpan(int index) {
        foregroundPendingSpanCount--;
        foregroundPendingSpanFirst[index] = foregroundPendingSpanFirst[foregroundPendingSpanCount];
        foregroundPendingSpanEnd[index] = foregroundPendingSpanEnd[foregroundPendingSpanCount];
    }

    /** Joins the two disjoint spans with the fewest rows between them. */
    private void mergeClosestForegroundPendingSpans() {
        int bestA = 0;
        int bestB = 1;
        int bestGap = Integer.MAX_VALUE;
        for (int a = 0; a < foregroundPendingSpanCount; a++) {
            for (int b = a + 1; b < foregroundPendingSpanCount; b++) {
                int gap = Math.max(foregroundPendingSpanFirst[a], foregroundPendingSpanFirst[b])
                        - Math.min(foregroundPendingSpanEnd[a], foregroundPendingSpanEnd[b]);
                if (gap < bestGap) {
                    bestGap = gap;
                    bestA = a;
                    bestB = b;
                }
            }
        }
        foregroundPendingSpanFirst[bestA] = Math.min(foregroundPendingSpanFirst[bestA], foregroundPendingSpanFirst[bestB]);
        foregroundPendingSpanEnd[bestA] = Math.max(foregroundPendingSpanEnd[bestA], foregroundPendingSpanEnd[bestB]);
        removeForegroundPendingSpan(bestB);
    }

    /** Diagnostics: pending foreground rows, first pending row and span count (0 = none). */
    int foregroundPendingRowCountForDiagnostics() {
        int rows = 0;
        for (int i = 0; i < foregroundPendingSpanCount; i++) {
            rows += foregroundPendingSpanEnd[i] - foregroundPendingSpanFirst[i];
        }
        return rows;
    }

    int foregroundPendingFirstRowForDiagnostics() {
        int first = Integer.MAX_VALUE;
        for (int i = 0; i < foregroundPendingSpanCount; i++) first = Math.min(first, foregroundPendingSpanFirst[i]);
        return first;
    }

    int foregroundPendingSpanCountForDiagnostics() { return foregroundPendingSpanCount; }
    boolean foregroundFullUploadPendingForDiagnostics() { return foregroundDirty; }

    /**
     * Publishes a complete physical Plane B texture while retaining its logical
     * X/Y ring origins. Unlike {@link #setTilemapData}, this does not reinterpret
     * physical slot zero as logical slot zero.
     */
    public void setBackgroundTilemapDataPhysical(byte[] data, int widthTiles, int heightTiles,
                                                 int originXTiles, int originYTiles) {
        this.backgroundData = data;
        this.backgroundWidthTiles = widthTiles;
        this.backgroundHeightTiles = heightTiles;
        this.backgroundDirty = true;
        this.backgroundIncrementalDirty = false;
        this.backgroundPendingColumnCount = 0;
        this.backgroundPendingRowCount = 0;
        this.backgroundRingBaseXTiles = widthTiles > 0
                ? Math.floorMod(originXTiles, widthTiles) : 0;
        this.backgroundRingBaseYTiles = heightTiles > 0
                ? Math.floorMod(originYTiles, heightTiles) : 0;
        this.backgroundContentGeneration++;
    }

    /**
     * Registers a logical background-window shift. The CPU array remains in
     * normal left-to-right order; the texture retains old columns in a ring and
     * only receives the newly entering columns.
     */
    public void setBackgroundTilemapDataIncremental(byte[] data, int widthTiles, int heightTiles,
            int shiftTiles) {
        setBackgroundTilemapDataIncremental(data, widthTiles, heightTiles, shiftTiles, 0);
    }

    /**
     * Registers a two-dimensional logical background-window shift. Each axis
     * advances an independent physical texture origin and publishes only its
     * newly entering columns or rows.
     */
    public void setBackgroundTilemapDataIncremental(byte[] data, int widthTiles, int heightTiles,
            int shiftXTiles, int shiftYTiles) {
        int requiredBytes = checkedTilemapByteCount(widthTiles, heightTiles);
        if (data == null || widthTiles <= 0 || heightTiles <= 0
                || (shiftXTiles == 0 && shiftYTiles == 0)
                || shiftXTiles <= -widthTiles || shiftXTiles >= widthTiles
                || shiftYTiles <= -heightTiles || shiftYTiles >= heightTiles
                || requiredBytes < 0 || requiredBytes > data.length
                || backgroundData == null
                || backgroundWidthTiles != widthTiles
                || backgroundHeightTiles != heightTiles
                || backgroundDirty || backgroundIncrementalDirty) {
            setTilemapData(Layer.BACKGROUND, data, widthTiles, heightTiles);
            return;
        }
        backgroundData = data;
        backgroundRingBaseXTiles = (int) Math.floorMod(
                (long) backgroundRingBaseXTiles + shiftXTiles, widthTiles);
        backgroundRingBaseYTiles = (int) Math.floorMod(
                (long) backgroundRingBaseYTiles + shiftYTiles, heightTiles);

        backgroundPendingColumnCount = Math.abs(shiftXTiles);
        if (backgroundPendingColumnCount > 0) {
            backgroundPendingSourceColumn = shiftXTiles > 0
                    ? widthTiles - backgroundPendingColumnCount : 0;
            backgroundPendingDestinationColumn = mapBackgroundLogicalColumn(
                    backgroundPendingSourceColumn);
        }

        backgroundPendingRowCount = Math.abs(shiftYTiles);
        if (backgroundPendingRowCount > 0) {
            backgroundPendingSourceRow = shiftYTiles > 0
                    ? heightTiles - backgroundPendingRowCount : 0;
            backgroundPendingDestinationRow = mapBackgroundLogicalRow(backgroundPendingSourceRow);
        }
        backgroundIncrementalDirty = true;
        backgroundContentGeneration++;
    }

    /**
     * Enable per-scanline horizontal scroll for the next render() call.
     * The tilemap shader will sample hScroll per-scanline instead of using WorldOffsetX.
     * Automatically resets after render().
     */
    public void enablePerLineScroll(int hScrollTextureId, float screenHeight,
            float vdpWrapWidth, float nametableBase, float sampleYOffsetPx) {
        this.perLineScroll = true;
        this.perLineForegroundRangeKnown = false;
        this.perLineHScrollTextureId = hScrollTextureId;
        this.perLineScreenHeight = screenHeight;
        this.perLineVdpWrapWidth = vdpWrapWidth;
        this.perLineNametableBase = nametableBase;
        this.perLineScrollSampleYOffsetPx = sampleYOffsetPx;
    }

    /**
     * Limits the X wrap width for the upper portion of a BG tilemap.
     * Used by MGZ2 state 8 where the cloud rows only occupy the left portion of
     * the BG layout while lower rows expose the fake-floor strip.
     */
    public void setUpperBandWrap(float heightPx, float widthTiles) {
        this.upperBandWrapHeightPx = heightPx;
        this.upperBandWrapWidthTiles = widthTiles;
    }

    /**
     * Enable per-scanline foreground scroll for the next render() call from packed HScroll data.
     * Extracts FG values (high 16-bit word) and uploads them to a dedicated one-row texture.
     */
    public void enablePerLineForegroundScroll(int[] packedHScroll) {
        if (packedHScroll == null || packedHScroll.length == 0) {
            this.perLineScroll = false;
            return;
        }
        foregroundLineScrollBuffer.upload(packedHScroll);
        enablePerLineScroll(foregroundLineScrollBuffer.getTextureId(), foregroundLineScrollBuffer.lineCount(), 0.0f, 0.0f, 0.0f);
        if (foregroundCoverage != null) recordPerLineForegroundRange(packedHScroll);
    }

    public void enablePerLineForegroundScroll(IntIndexedView packedHScroll) {
        if (packedHScroll == null || packedHScroll.size() == 0) {
            this.perLineScroll = false;
            return;
        }
        foregroundLineScrollBuffer.upload(packedHScroll);
        enablePerLineScroll(foregroundLineScrollBuffer.getTextureId(), foregroundLineScrollBuffer.lineCount(), 0.0f, 0.0f, 0.0f);
        if (foregroundCoverage != null) recordPerLineForegroundRange(packedHScroll);
    }

    /**
     * Enable per-column vertical scroll for the next render() call.
     * Column count scales with viewport width: ceil(screenWidth/16) — 20 at native 320px.
     * Automatically resets after render().
     */
    public void enablePerColumnVScroll(short[] columnVScroll) {
        if (columnVScroll == null || columnVScroll.length == 0) {
            this.perColumnVScroll = false;
            return;
        }
        columnVScrollBuffer.upload(columnVScroll);
        this.perColumnVScroll = true;
    }

    /** Enables per-column scroll from frame-owned read-only storage. */
    public void enablePerColumnVScroll(ShortIndexedView columnVScroll) {
        if (columnVScroll == null || columnVScroll.size() == 0) {
            this.perColumnVScroll = false;
            return;
        }
        columnVScrollBuffer.upload(columnVScroll);
        this.perColumnVScroll = true;
    }

    /**
     * Set shimmer state for underwater distortion. Called once per frame.
     * The shader gates shimmer on UseUnderwaterPalette, so only water zone
     * renders with underwater palette enabled will apply the distortion.
     */
    public void setShimmerState(int frameCounter, int shimmerStyle) {
        this.shimmerFrameCounter = frameCounter;
        this.shimmerStyle = shimmerStyle;
    }

    private static float resolvePerLineScrollSampleRow(float pixelYFromTop,
            float sampleYOffsetPx, float screenHeight) {
        float maxScanline = screenHeight - 1.0f;
        if (maxScanline <= 0.0f) {
            return 0.0f;
        }
        float scanline = pixelYFromTop - sampleYOffsetPx;
        if (scanline < 0.0f) {
            return 0.0f;
        }
        if (scanline > maxScanline) {
            return maxScanline;
        }
        return scanline;
    }

    public int getShimmerStyle() {
        return shimmerStyle;
    }

    public void setBgVdpWrapHeight(float heightTiles) {
        this.bgVdpWrapHeight = heightTiles;
    }

    public float getBgVdpWrapHeight() {
        return bgVdpWrapHeight;
    }

    public void setPatternLookupData(byte[] data, int size) {
        this.lookupData = data;
        this.lookupSize = size;
        this.lookupDirty = true;
    }

    public void render(
            Layer layer,
            int windowWidth,
            int windowHeight,
            int viewportX,
            int viewportY,
            int viewportWidth,
            int viewportHeight,
            float worldOffsetX,
            float worldOffsetY,
            int atlasWidth,
            int atlasHeight,
            int atlasTextureId,
            int paletteTextureId,
            int underwaterPaletteTextureId,
            int priorityPass,
            boolean wrapY,
            boolean maskOutput,
            boolean useUnderwaterPalette,
            float waterlineScreenY) {
        try {
            renderInternal(layer, windowWidth, windowHeight, viewportX, viewportY,
                    viewportWidth, viewportHeight, worldOffsetX, worldOffsetY,
                    atlasWidth, atlasHeight, atlasTextureId, paletteTextureId,
                    underwaterPaletteTextureId, priorityPass, wrapY, maskOutput,
                    useUnderwaterPalette, waterlineScreenY);
        } finally {
            resetOneShotRenderState();
        }
    }

    private void renderInternal(
            Layer layer,
            int windowWidth,
            int windowHeight,
            int viewportX,
            int viewportY,
            int viewportWidth,
            int viewportHeight,
            float worldOffsetX,
            float worldOffsetY,
            int atlasWidth,
            int atlasHeight,
            int atlasTextureId,
            int paletteTextureId,
            int underwaterPaletteTextureId,
            int priorityPass,
            boolean wrapY,
            boolean maskOutput,
            boolean useUnderwaterPalette,
            float waterlineScreenY) {
        byte[] tilemapData = layer == Layer.FOREGROUND ? foregroundData : backgroundData;
        int tilemapWidthTiles = layer == Layer.FOREGROUND ? foregroundWidthTiles : backgroundWidthTiles;
        int tilemapHeightTiles = layer == Layer.FOREGROUND ? foregroundHeightTiles : backgroundHeightTiles;
        TilemapTexture tilemapTexture = layer == Layer.FOREGROUND ? foregroundTexture : backgroundTexture;
        int renderRingBaseX = layer == Layer.BACKGROUND && backgroundRenderRingBaseXOverride >= 0
                ? backgroundRenderRingBaseXOverride
                : (layer == Layer.BACKGROUND ? backgroundRingBaseXTiles : 0);
        int renderRingBaseY = layer == Layer.BACKGROUND && backgroundRenderRingBaseYOverride >= 0
                ? backgroundRenderRingBaseYOverride
                : (layer == Layer.BACKGROUND ? backgroundRingBaseYTiles : 0);
        // The override is a one-call token. Consume it before any early return or
        // GL operation so a failed/skipped draw cannot leak frame state forward.
        int renderGeneration = backgroundRenderGenerationOverride;
        backgroundRenderRingBaseXOverride = -1;
        backgroundRenderRingBaseYOverride = -1;
        backgroundRenderGenerationOverride = -1;
        if (layer == Layer.BACKGROUND && renderGeneration >= 0
                && renderGeneration != backgroundContentGeneration) {
            // A retained command can become stale when a later registration
            // conservatively coalesces pending partials into a full upload. Skip
            // it without draining the newest upload; its matching command owns
            // that coherent generation.
            return;
        }
        if (layer == Layer.BACKGROUND && backgroundIncrementalDirty
                && !tilemapTexture.hasStorage(tilemapWidthTiles, tilemapHeightTiles)) {
            escalateBackgroundUploadToFull();
            renderRingBaseX = 0;
            renderRingBaseY = 0;
        }

        if (shader == null || tilemapData == null || lookupData == null) {
            return;
        }

        if (layer == Layer.FOREGROUND) {
            if (foregroundCoverage != null) {
                // Draws undrawn parts of the image this pass samples; queues their columns.
                coverForegroundDraw(windowWidth, worldOffsetX);
            }
            if (foregroundDirty) {
                tilemapTexture.upload(tilemapData, tilemapWidthTiles, tilemapHeightTiles);
                foregroundDirty = false;
            } else {
                for (int i = 0; i < foregroundPendingColumns.count(); i++) {
                    int first = foregroundPendingColumns.first(i);
                    if (!tilemapTexture.uploadColumns(tilemapData, tilemapWidthTiles, tilemapHeightTiles,
                            first, first, foregroundPendingColumns.end(i) - first)) {
                        tilemapTexture.upload(tilemapData, tilemapWidthTiles, tilemapHeightTiles);
                        foregroundPendingSpanCount = 0;
                        break;
                    }
                }
                for (int i = 0; i < foregroundPendingSpanCount; i++) {
                    int first = foregroundPendingSpanFirst[i];
                    if (!tilemapTexture.uploadRows(tilemapData, tilemapWidthTiles, tilemapHeightTiles,
                            first, first, foregroundPendingSpanEnd[i] - first)) {
                        // Texture recreated or resized since the last full upload.
                        tilemapTexture.upload(tilemapData, tilemapWidthTiles, tilemapHeightTiles);
                        break;
                    }
                }
            }
            foregroundPendingSpanCount = 0;
            foregroundPendingColumns.clear();
        } else if (backgroundDirty) {
            tilemapTexture.upload(tilemapData, tilemapWidthTiles, tilemapHeightTiles);
            backgroundDirty = false;
        } else if (backgroundIncrementalDirty) {
            if (!uploadPendingBackgroundSpans(tilemapTexture)) {
                // Context loss or texture recreation invalidated the retained
                // physical ring. Rebuild canonical storage and publish base 0.
                tilemapTexture.upload(tilemapData, tilemapWidthTiles, tilemapHeightTiles);
                escalateBackgroundUploadToFull();
                backgroundDirty = false;
                renderRingBaseX = 0;
                renderRingBaseY = 0;
            }
            backgroundIncrementalDirty = false;
            backgroundPendingColumnCount = 0;
            backgroundPendingRowCount = 0;
        }
        if (lookupDirty) {
            patternLookup.upload(lookupData, lookupSize);
            lookupDirty = false;
        }

        int patternLookupTextureId = patternLookup.getTextureId();
        int boundPatternLookupTexture = patternLookupTextureId != 0 ? patternLookupTextureId : dummyScrollTextureId;
        int boundHScrollTexture = (perLineScroll && perLineHScrollTextureId != 0) ? perLineHScrollTextureId : dummyScrollTextureId;
        int columnVScrollTextureId = columnVScrollBuffer.getTextureId();
        int boundColumnVScrollTexture = (perColumnVScroll && columnVScrollTextureId != 0)
                ? columnVScrollTextureId : dummyScrollTextureId;
        if (backgroundProjection != null) {
            if (backgroundProjection.columnVScrollTexture() != 0) {
                boundColumnVScrollTexture = backgroundProjection.columnVScrollTexture();
            }
            int lineVScrollTextureId = backgroundProjection.lineVScrollTexture();
            glActiveTexture(GL_TEXTURE7);
            glBindTexture(GL_TEXTURE_2D, lineVScrollTextureId != 0 ? lineVScrollTextureId : dummyScrollTextureId);
        }
        TilemapShaderProgram plane = layer == Layer.BACKGROUND && backgroundShader != null
                ? backgroundShader : shader;
        plane.use();
        plane.cacheUniformLocations();
        plane.setColumnPhase(cinematicColumnPhaseX);
        plane.setTotalPaletteLines((float) RenderContext.getTotalPaletteLines());

        plane.setTextureUnits(0, 1, 2, 3, 4);
        plane.setSecondAtlasTexture(8);
        plane.setTilemapDimensions(tilemapWidthTiles, tilemapHeightTiles);
        plane.setTilemapRingBase(renderRingBaseX, renderRingBaseY);
        plane.setAtlasDimensions(atlasWidth, atlasHeight);
        plane.setLookupSize(lookupSize);
        plane.setWindowDimensions(windowWidth, windowHeight);
        plane.setViewport(viewportX, viewportY, viewportWidth, viewportHeight);
        plane.setWorldOffset(worldOffsetX, worldOffsetY);
        plane.setWrapY(wrapY);
        plane.setClipHorizontal(clipHorizontal);
        plane.setPriorityPass(priorityPass);
        plane.setMaskOutput(maskOutput);
        // The stock fragment shader ignores the line on dry passes. Keep it
        // stable when switching between colour and mask targets.
        plane.setWaterSplit(useUnderwaterPalette,
                backgroundShader == null || useUnderwaterPalette ? waterlineScreenY : 0);
        plane.setPerLineScroll(perLineScroll);
        plane.setVdpWrapWidth(perLineScroll ? perLineVdpWrapWidth : 0.0f);
        plane.setVdpWrapHeight(layer == Layer.BACKGROUND ? bgVdpWrapHeight : 0.0f);
        plane.setNametableBase(perLineScroll ? perLineNametableBase : 0.0f);
        plane.setPerLineScrollSampleYOffsetPx(perLineScroll ? perLineScrollSampleYOffsetPx : 0.0f);
        plane.setUpperBandWrap(layer == Layer.BACKGROUND ? upperBandWrapHeightPx : 0.0f,
                layer == Layer.BACKGROUND ? upperBandWrapWidthTiles : 0.0f);
        // Always assign HScrollTexture to unit 5 to satisfy macOS sampler validation.
        plane.setHScrollTexture(5);
        plane.setVScrollColumnTexture(6);
        plane.setPerColumnVScroll(perColumnVScroll
                || (backgroundProjection != null && backgroundProjection.columnVScrollTexture() != 0));
        plane.setBackgroundProjection(backgroundProjection);
        // The column texture is sized from the configured screen width, while
        // windowWidth is the FBO render width for BG passes (e.g. 512 at native
        // 320), so the shader must sample with the texture's own entry count.
        plane.setVScrollColumnCount(columnVScrollBuffer.getEntryCount());
        if (perLineScroll) {
            plane.setScreenHeight(perLineScreenHeight);
        }
        boolean shimmer = shimmerStyle != 0 || (backgroundProjection != null && backgroundProjection.shimmerStyle() != 0);
        plane.setShimmerParams(backgroundShader == null || shimmer ? shimmerFrameCounter : 0, shimmerStyle);

        PatternAtlas atlas = atlasSource.get();
        int secondPage = atlas != null && atlas.getTextureId() == atlasTextureId ? atlas.getTextureId(1) : 0;
        glActiveTexture(GL_TEXTURE8);
        glBindTexture(GL_TEXTURE_2D, secondPage != 0 ? secondPage : dummyTextureId);

        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tilemapTexture.getTextureId());

        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, boundPatternLookupTexture);

        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D, atlasTextureId);

        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, paletteTextureId);

        glActiveTexture(GL_TEXTURE4);
        // Keep both palette samplers valid and identically shaped even
        // before a water split becomes active. Dry draws read only unit 3.
        glBindTexture(GL_TEXTURE_2D, underwaterPaletteTextureId != 0 ? underwaterPaletteTextureId : paletteTextureId);

        // Always bind HScrollTexture to unit 5 to satisfy macOS sampler validation.
        // Use dummy one-row texture when per-line scroll is not active.
        glActiveTexture(GL_TEXTURE5);
        glBindTexture(GL_TEXTURE_2D, boundHScrollTexture);

        // Bind per-column VScroll texture (or dummy when disabled).
        glActiveTexture(GL_TEXTURE6);
        glBindTexture(GL_TEXTURE_2D, boundColumnVScrollTexture);

        if (layer == Layer.FOREGROUND && foregroundWindow != null) {
            drawWithForegroundWindow(windowWidth, windowHeight, viewportX, viewportY, viewportWidth, viewportHeight);
        } else if (layer == Layer.FOREGROUND && foregroundVerticalScrollSplit != null) {
            drawWithForegroundVerticalScrollSplit(windowWidth, windowHeight, viewportX, viewportY,
                    viewportWidth, viewportHeight, worldOffsetX, worldOffsetY);
        } else {
            quadRenderer.draw(0, 0, windowWidth, windowHeight);
        }

        plane.stop();
    }

    private void drawWithForegroundVerticalScrollSplit(int width, int height, int viewportX, int viewportY,
                                                       int viewportWidth, int viewportHeight,
                                                       float worldX, float lowerY) {
        boolean scissorEnabled = glIsEnabled(GL_SCISSOR_TEST);
        glGetIntegerv(GL_SCISSOR_BOX, savedWindowScissor);
        glEnable(GL_SCISSOR_TEST);
        int split = Math.min(viewportHeight, foregroundVerticalScrollSplit.scanline() * viewportHeight / height);
        try {
            // Both priority passes and the sprite-occlusion mask use this exact
            // sampling. HScroll still indexes screen scanlines, independent of Y.
            setWindowScissor(viewportX, viewportY + viewportHeight - split,
                    viewportWidth, split, scissorEnabled);
            shader.setWorldOffset(worldX, foregroundVerticalScrollSplit.upperScrollY());
            quadRenderer.draw(0, 0, width, height);
            setWindowScissor(viewportX, viewportY, viewportWidth, viewportHeight - split, scissorEnabled);
            shader.setWorldOffset(worldX, lowerY);
            quadRenderer.draw(0, 0, width, height);
        } finally {
            glScissor(savedWindowScissor[0], savedWindowScissor[1], savedWindowScissor[2], savedWindowScissor[3]);
            if (!scissorEnabled) glDisable(GL_SCISSOR_TEST);
        }
    }

    private void drawWithForegroundWindow(int width, int height, int viewportX, int viewportY,
                                          int viewportWidth, int viewportHeight) {
        var window = foregroundWindow;
        if (!java.util.Arrays.equals(uploadedWindowDescriptors, window.descriptors())
                || !foregroundWindowTexture.hasStorage(window.widthTiles(), window.heightTiles())) {
            byte[] pixels = packWindowDescriptors(window.descriptors());
            foregroundWindowTexture.upload(pixels, window.widthTiles(), window.heightTiles());
            uploadedWindowDescriptors = window.descriptors().clone();
        }
        boolean scissorEnabled = glIsEnabled(GL_SCISSOR_TEST);
        glGetIntegerv(GL_SCISSOR_BOX, savedWindowScissor);
        glEnable(GL_SCISSOR_TEST);
        int split = Math.min(viewportHeight, Math.max(0, window.top() * viewportHeight / height));
        try {
            setWindowScissor(viewportX, viewportY + viewportHeight - split,
                    viewportWidth, split, scissorEnabled);
            quadRenderer.draw(0, 0, width, height);

            // The window replaces Plane A, including transparent texels. Use the
            // same priority pass/mask output so visible tiles and sprite occlusion agree.
            setWindowScissor(viewportX, viewportY, viewportWidth, viewportHeight - split, scissorEnabled);
            shader.setTilemapDimensions(window.widthTiles(), window.heightTiles());
            shader.setTilemapRingBase(0, 0);
            shader.setWorldOffset(0, 0);
            shader.setPerLineScroll(false);
            shader.setPerColumnVScroll(false);
            shader.setVdpWrapWidth(0);
            shader.setVdpWrapHeight(0);
            shader.setNametableBase(0);
            shader.setWrapY(false);
            shader.setShimmerParams(0, 0);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, foregroundWindowTexture.getTextureId());
            quadRenderer.draw(0, 0, width, height);
        } finally {
            glScissor(savedWindowScissor[0], savedWindowScissor[1], savedWindowScissor[2], savedWindowScissor[3]);
            if (!scissorEnabled) {
                glDisable(GL_SCISSOR_TEST);
            }
        }
    }

    private void setWindowScissor(int x, int y, int width, int height, boolean intersect) {
        if (intersect) {
            int right = Math.min(x + width, savedWindowScissor[0] + savedWindowScissor[2]);
            int top = Math.min(y + height, savedWindowScissor[1] + savedWindowScissor[3]);
            x = Math.max(x, savedWindowScissor[0]);
            y = Math.max(y, savedWindowScissor[1]);
            width = Math.max(0, right - x);
            height = Math.max(0, top - y);
        }
        glScissor(x, y, width, height);
    }

    static byte[] packWindowDescriptors(int[] descriptors) {
        byte[] pixels = new byte[descriptors.length * 4];
        for (int i = 0; i < descriptors.length; i++) {
            int descriptor = descriptors[i];
            pixels[i * 4] = (byte) descriptor;
            pixels[i * 4 + 1] = (byte) (((descriptor >> 8) & 7)
                    | (((descriptor >> 13) & 3) << 3)
                    | ((descriptor & 0x800) != 0 ? 0x20 : 0)
                    | ((descriptor & 0x1000) != 0 ? 0x40 : 0)
                    | ((descriptor & 0x8000) != 0 ? 0x80 : 0));
            pixels[i * 4 + 3] = (byte) 0xFF;
        }
        return pixels;
    }

    private boolean clipHorizontal;
    private TilemapGpuRendererInternalAccess.BackgroundProjection backgroundProjection;

    void setBackgroundProjection(TilemapGpuRendererInternalAccess.BackgroundProjection projection) {
        backgroundProjection = projection;
    }

    /** One draw only; finite foreground layout sampling must not repeat at its edges. */
    void setClipHorizontal(boolean value) { clipHorizontal = value; }

    /** A replacement shader can give the low and high passes independent meanings. */
    boolean canCombineForeground() {
        return stockShader && foregroundData != null && lookupData != null
                && !cinematicBackgroundActive && !hasPendingOneShotRenderState();
    }

    private void resetOneShotRenderState() {
        clipHorizontal = false;
        backgroundProjection = null;
        foregroundWindow = null;
        foregroundVerticalScrollSplit = null;
        perLineScroll = false;
        perLineForegroundRangeKnown = false;
        perLineScrollSampleYOffsetPx = 0.0f;
        upperBandWrapHeightPx = 0.0f;
        upperBandWrapWidthTiles = 0.0f;
        perColumnVScroll = false;
        backgroundRenderRingBaseXOverride = -1;
        backgroundRenderRingBaseYOverride = -1;
        backgroundRenderGenerationOverride = -1;
    }

    protected boolean hasPendingOneShotRenderState() {
        return clipHorizontal || backgroundProjection != null || foregroundWindow != null || foregroundVerticalScrollSplit != null || perLineScroll || perColumnVScroll
                || perLineScrollSampleYOffsetPx != 0.0f
                || upperBandWrapHeightPx != 0.0f
                || upperBandWrapWidthTiles != 0.0f
                || backgroundRenderRingBaseXOverride >= 0
                || backgroundRenderRingBaseYOverride >= 0
                || backgroundRenderGenerationOverride >= 0;
    }

    private boolean uploadPendingBackgroundSpans(TilemapTexture texture) {
        if (!texture.hasStorage(backgroundWidthTiles, backgroundHeightTiles)) {
            return false;
        }
        if (backgroundPendingColumnCount > 0 && !uploadPendingBackgroundColumns(texture)) {
            return false;
        }
        return backgroundPendingRowCount <= 0 || uploadPendingBackgroundRows(texture);
    }

    private boolean uploadPendingBackgroundColumns(TilemapTexture texture) {
        byte[] uploadData = prepareBackgroundColumnUploadData();
        int firstCount = Math.min(backgroundPendingColumnCount,
                backgroundWidthTiles - backgroundPendingDestinationColumn);
        if (!texture.uploadColumns(uploadData, backgroundWidthTiles, backgroundHeightTiles,
                backgroundPendingSourceColumn, backgroundPendingDestinationColumn, firstCount)) {
            return false;
        }
        int remaining = backgroundPendingColumnCount - firstCount;
        if (remaining > 0) {
            if (!texture.uploadColumns(uploadData, backgroundWidthTiles, backgroundHeightTiles,
                    backgroundPendingSourceColumn + firstCount, 0, remaining)) {
                return false;
            }
        }
        return true;
    }

    private boolean uploadPendingBackgroundRows(TilemapTexture texture) {
        byte[] uploadData = prepareBackgroundRowUploadData();
        int firstCount = Math.min(backgroundPendingRowCount,
                backgroundHeightTiles - backgroundPendingDestinationRow);
        if (!texture.uploadRows(uploadData, backgroundWidthTiles, backgroundHeightTiles,
                backgroundPendingSourceRow, backgroundPendingDestinationRow, firstCount)) {
            return false;
        }
        int remaining = backgroundPendingRowCount - firstCount;
        return remaining <= 0 || texture.uploadRows(uploadData,
                backgroundWidthTiles, backgroundHeightTiles,
                backgroundPendingSourceRow + firstCount, 0, remaining);
    }

    private byte[] prepareBackgroundColumnUploadData() {
        if (backgroundRingBaseYTiles == 0) {
            return backgroundData;
        }
        int requiredBytes = backgroundWidthTiles * backgroundHeightTiles * 4;
        if (backgroundColumnUploadData == null || backgroundColumnUploadData.length != requiredBytes) {
            backgroundColumnUploadData = new byte[requiredBytes];
        }
        int rowBytes = backgroundWidthTiles * 4;
        for (int physicalRow = 0; physicalRow < backgroundHeightTiles; physicalRow++) {
            int logicalRow = Math.floorMod(physicalRow - backgroundRingBaseYTiles,
                    backgroundHeightTiles);
            System.arraycopy(backgroundData, logicalRow * rowBytes,
                    backgroundColumnUploadData, physicalRow * rowBytes, rowBytes);
        }
        return backgroundColumnUploadData;
    }

    private byte[] prepareBackgroundRowUploadData() {
        if (backgroundRingBaseXTiles == 0) {
            return backgroundData;
        }
        int requiredBytes = backgroundWidthTiles * backgroundHeightTiles * 4;
        if (backgroundRowUploadData == null || backgroundRowUploadData.length != requiredBytes) {
            backgroundRowUploadData = new byte[requiredBytes];
        }
        int rowBytes = backgroundWidthTiles * 4;
        for (int logicalRow = 0; logicalRow < backgroundHeightTiles; logicalRow++) {
            for (int physicalColumn = 0; physicalColumn < backgroundWidthTiles; physicalColumn++) {
                int logicalColumn = Math.floorMod(physicalColumn - backgroundRingBaseXTiles,
                        backgroundWidthTiles);
                System.arraycopy(backgroundData, logicalRow * rowBytes + logicalColumn * 4,
                        backgroundRowUploadData, logicalRow * rowBytes + physicalColumn * 4, 4);
            }
        }
        return backgroundRowUploadData;
    }

    private void escalateBackgroundUploadToFull() {
        backgroundDirty = true;
        backgroundIncrementalDirty = false;
        backgroundPendingColumnCount = 0;
        backgroundPendingRowCount = 0;
        backgroundRingBaseXTiles = 0;
        backgroundRingBaseYTiles = 0;
        backgroundContentGeneration++;
    }

    private int mapBackgroundLogicalColumn(int logicalColumn) {
        return backgroundWidthTiles <= 0 ? logicalColumn
                : (int) Math.floorMod(
                        (long) backgroundRingBaseXTiles + logicalColumn, backgroundWidthTiles);
    }

    private int mapBackgroundLogicalRow(int logicalRow) {
        return backgroundHeightTiles <= 0 ? logicalRow
                : (int) Math.floorMod(
                        (long) backgroundRingBaseYTiles + logicalRow, backgroundHeightTiles);
    }

    /** @deprecated use {@link #getBackgroundRingBaseXTiles()}. */
    @EngineOnly
    @Deprecated
    public int getBackgroundRingBaseTiles() {
        return getBackgroundRingBaseXTiles();
    }

    public int getBackgroundRingBaseXTiles() {
        return backgroundRingBaseXTiles;
    }

    public int getBackgroundRingBaseYTiles() {
        return backgroundRingBaseYTiles;
    }

    /** Uses the frame command's captured ring origin for the next BG draw only. */
    public void setBackgroundRenderRingBaseOverride(int ringBaseTiles, int contentGeneration) {
        setBackgroundRenderRingBaseOverride(ringBaseTiles, 0, contentGeneration);
    }

    /** Uses the frame command's captured ring origins for the next BG draw only. */
    public void setBackgroundRenderRingBaseOverride(int ringBaseXTiles, int ringBaseYTiles,
            int contentGeneration) {
        backgroundRenderRingBaseXOverride = ringBaseXTiles;
        backgroundRenderRingBaseYOverride = ringBaseYTiles;
        backgroundRenderGenerationOverride = contentGeneration;
    }

    /** Immutable render token captured before a retained background command is queued. */
    public BackgroundRenderState captureBackgroundRenderState() {
        return new BackgroundRenderState(
                backgroundRingBaseXTiles, backgroundRingBaseYTiles, backgroundContentGeneration);
    }

    @com.openggf.game.ModApi
    public record BackgroundRenderState(
            int ringBaseXTiles, int ringBaseYTiles, int contentGeneration) { }

    public int getBackgroundContentGeneration() {
        return backgroundContentGeneration;
    }

    public boolean isBackgroundContentGenerationCurrent(int generation) {
        return generation == backgroundContentGeneration;
    }

    public boolean hasBackgroundBaseline(byte[] data, int widthTiles, int heightTiles) {
        return backgroundData == data
                && backgroundWidthTiles == widthTiles
                && backgroundHeightTiles == heightTiles;
    }

    protected int getPendingBackgroundUploadBytes() {
        if (backgroundDirty) {
            return backgroundData == null ? 0 : backgroundData.length;
        }
        if (!backgroundIncrementalDirty) {
            return 0;
        }
        int columnBytes = backgroundPendingColumnCount == 0 ? 0
                : checkedTilemapByteCount(backgroundPendingColumnCount, backgroundHeightTiles);
        int rowBytes = backgroundPendingRowCount == 0 ? 0
                : checkedTilemapByteCount(backgroundWidthTiles, backgroundPendingRowCount);
        if (columnBytes < 0 || rowBytes < 0) {
            return Integer.MAX_VALUE;
        }
        long totalBytes = (long) columnBytes + rowBytes;
        return totalBytes > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) totalBytes;
    }

    protected int getPendingBackgroundUploadCallCount() {
        if (backgroundDirty) {
            return 1;
        }
        if (!backgroundIncrementalDirty) {
            return 0;
        }
        int columnCalls = backgroundPendingColumnCount == 0 ? 0
                : (backgroundPendingDestinationColumn + backgroundPendingColumnCount
                        <= backgroundWidthTiles ? 1 : 2);
        int rowCalls = backgroundPendingRowCount == 0 ? 0
                : (backgroundPendingDestinationRow + backgroundPendingRowCount
                        <= backgroundHeightTiles ? 1 : 2);
        return columnCalls + rowCalls;
    }

    protected int getPendingBackgroundColumnCount() {
        return backgroundIncrementalDirty ? backgroundPendingColumnCount : 0;
    }

    protected int getPendingBackgroundRowCount() {
        return backgroundIncrementalDirty ? backgroundPendingRowCount : 0;
    }

    protected int mapBackgroundLogicalColumnForTest(int logicalColumn) {
        return mapBackgroundLogicalColumn(logicalColumn);
    }

    protected void consumePendingBackgroundUploadForTest() {
        backgroundDirty = false;
        backgroundIncrementalDirty = false;
        backgroundPendingColumnCount = 0;
        backgroundPendingRowCount = 0;
    }

    /** Applies the real pending texture-upload plan to a headless recording texture. */
    protected boolean applyPendingBackgroundUploadForTest(TilemapTexture texture) {
        if (texture == null || backgroundData == null) {
            return false;
        }
        if (backgroundDirty) {
            texture.upload(backgroundData, backgroundWidthTiles, backgroundHeightTiles);
            if (!texture.hasStorage(backgroundWidthTiles, backgroundHeightTiles)) {
                return false;
            }
        } else if (backgroundIncrementalDirty && !uploadPendingBackgroundSpans(texture)) {
            return false;
        }
        consumePendingBackgroundUploadForTest();
        return true;
    }

    /** Applies the pending upload plan to a CPU texture image for headless parity tests. */
    protected void applyPendingBackgroundUploadForTest(byte[] physicalTexture) {
        if (physicalTexture == null || backgroundData == null
                || physicalTexture.length != backgroundData.length) {
            throw new IllegalArgumentException("physical texture size must match background data");
        }
        if (backgroundDirty) {
            System.arraycopy(backgroundData, 0, physicalTexture, 0, backgroundData.length);
        } else if (backgroundIncrementalDirty) {
            copyPendingColumnsToPhysicalTexture(physicalTexture);
            copyPendingRowsToPhysicalTexture(physicalTexture);
        }
        consumePendingBackgroundUploadForTest();
    }

    private void copyPendingColumnsToPhysicalTexture(byte[] physicalTexture) {
        for (int logicalRow = 0; logicalRow < backgroundHeightTiles; logicalRow++) {
            int physicalRow = mapBackgroundLogicalRow(logicalRow);
            for (int column = 0; column < backgroundPendingColumnCount; column++) {
                int sourceColumn = backgroundPendingSourceColumn + column;
                int destinationColumn = Math.floorMod(backgroundPendingDestinationColumn + column,
                        backgroundWidthTiles);
                System.arraycopy(backgroundData,
                        (logicalRow * backgroundWidthTiles + sourceColumn) * 4,
                        physicalTexture,
                        (physicalRow * backgroundWidthTiles + destinationColumn) * 4, 4);
            }
        }
    }

    private void copyPendingRowsToPhysicalTexture(byte[] physicalTexture) {
        for (int row = 0; row < backgroundPendingRowCount; row++) {
            int sourceRow = backgroundPendingSourceRow + row;
            int destinationRow = Math.floorMod(backgroundPendingDestinationRow + row,
                    backgroundHeightTiles);
            for (int logicalColumn = 0; logicalColumn < backgroundWidthTiles; logicalColumn++) {
                int physicalColumn = mapBackgroundLogicalColumn(logicalColumn);
                System.arraycopy(backgroundData,
                        (sourceRow * backgroundWidthTiles + logicalColumn) * 4,
                        physicalTexture,
                        (destinationRow * backgroundWidthTiles + physicalColumn) * 4, 4);
            }
        }
    }

    private static int checkedTilemapByteCount(int widthTiles, int heightTiles) {
        if (widthTiles <= 0 || heightTiles <= 0) {
            return -1;
        }
        try {
            return Math.multiplyExact(Math.multiplyExact(widthTiles, heightTiles), 4);
        } catch (ArithmeticException overflow) {
            return -1;
        }
    }

    public void cleanup() {
        if (backgroundShader != null) {
            backgroundShader.cleanup();
            backgroundShader = null;
        }
        if (shader != null) {
            shader.cleanup();
            shader = null;
            stockShader = false;
        }
        if (dummyTextureId != 0) {
            glDeleteTextures(dummyTextureId);
            dummyTextureId = 0;
        }
        if (dummyScrollTextureId != 0) {
            glDeleteTextures(dummyScrollTextureId);
            dummyScrollTextureId = 0;
        }
        columnVScrollBuffer.cleanup();
        foregroundLineScrollBuffer.cleanup();
        backgroundTexture.cleanup();
        foregroundTexture.cleanup();
        foregroundPendingSpanCount = 0;
        foregroundWindowTexture.cleanup();
        uploadedWindowDescriptors = null;
        foregroundWindow = null;
        foregroundVerticalScrollSplit = null;
        patternLookup.cleanup();
        cinematicPatternLookup.cleanup();
        quadRenderer.cleanup();
        backgroundData = null;
        backgroundColumnUploadData = null;
        backgroundRowUploadData = null;
        backgroundWidthTiles = 0;
        backgroundHeightTiles = 0;
        backgroundDirty = false;
        backgroundIncrementalDirty = false;
        backgroundPendingColumnCount = 0;
        backgroundPendingRowCount = 0;
        backgroundRingBaseXTiles = 0;
        backgroundRingBaseYTiles = 0;
        backgroundRenderRingBaseXOverride = -1;
        backgroundRenderRingBaseYOverride = -1;
        backgroundRenderGenerationOverride = -1;
        backgroundContentGeneration++;
        bgVdpWrapHeight = 0.0f;
        lookupData = null;
        lookupSize = 0;
        lookupDirty = false;
    }
}
