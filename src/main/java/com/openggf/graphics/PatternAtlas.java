package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.level.Pattern;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

/**
 * Texture atlas for 8x8 indexed patterns.
 * Stores patterns across one or more GL textures to avoid per-tile texture binds.
 */
@com.openggf.game.ModApi
public class PatternAtlas {
    private static final Logger LOGGER = Logger.getLogger(PatternAtlas.class.getName());

    public static final int TILE_SIZE = Pattern.PATTERN_WIDTH;
    static final float UV_INSET_PIXELS = 0.01f;
    private static final int MAX_ATLASES = 2;
    private static final int NATIVE_PATTERN_ID_MAX = 0x7FF;
    private static final int GOVERNED_RANGE_ALIGNMENT = 0x1000;
    // Max distinct submitted slots tracked exactly per page per batch.
    // Desktop GL keeps horizontal runs up to the limit. Larger batches
    // use the changed bounds or at most three widely separated rows.
    // A whole sprite presentation (~65-70 scattered tiles in S3K LRZ1) must stay on
    // the exact path: its bounding rectangle was ~37x the dirty bytes, and that one
    // mid-frame glTexSubImage2D was measured at 1-100 ms against ~0.02 ms for the runs.
    static final int DIRTY_SLOT_TRACK_LIMIT = 256;

    private final int atlasWidth;
    private final int atlasHeight;
    private final int tilesPerRow;
    private final int tilesPerColumn;
    private final int maxSlots;
    private final ThreadLocal<ArrayDeque<StaticRangeAuthority>> staticRangeAuthorities =
            ThreadLocal.withInitial(ArrayDeque::new);

    // Tiered lookup, no Integer autoboxing on any render path:
    //  - fastEntries: flat array for dense low IDs (level tiles)
    //  - rangeEntries: per-PatternAtlasRange flat arrays (objects, HUD, sidekicks, ...)
    //    indexed by patternId - range.base(); lazily allocated on first use
    //  - sparseFallback: open-addressing int map for IDs outside both (e.g. aliases
    //    created in governance gaps, which bypass range validation)
    // Invariant: LEVEL_TILES IDs are served exclusively by fastEntries — the fast
    // array covers exactly that range, so the LEVEL_TILES rangeEntries slot is
    // never allocated. Derived (not duplicated) so growing LEVEL_TILES cannot
    // silently split its storage between tiers.
    static final int FAST_ENTRIES_SIZE = PatternAtlasRange.LEVEL_TILES.endExclusive();
    // PatternAtlasRange bases/sizes are 4KB-aligned, so range ownership of any ID
    // resolves with one shift + one array read. buildRangeBlockTable() fails fast
    // at class init if a future range breaks that alignment.
    private static final int RANGE_BLOCK_SHIFT = 12;
    private static final PatternAtlasRange[] RANGE_BY_BLOCK = buildRangeBlockTable();
    private Entry[] fastEntries = new Entry[FAST_ENTRIES_SIZE];
    private final Entry[][] rangeEntries = new Entry[PatternAtlasRange.values().length][];
    private final SparsePatternMap sparseFallback = new SparsePatternMap();
    private final List<AtlasPage> pages = new ArrayList<>();
    // The frame owner snapshots only immutable slot addresses. Discovery must
    // not walk the entire sparse ID space or inspect live pixels on a worker.
    private final java.util.Set<Entry> sessionEntries = java.util.Collections.newSetFromMap(
            new java.util.IdentityHashMap<>());
    // Streams sink sessions to the GPU without waiting on draws that sample the atlas.
    // Sized for several full-page sessions before the buffer is orphaned.
    private PixelUnpackStream unpackStream = new PixelUnpackStream(4 * 1024 * 1024);
    private boolean initialized = false;
    private Object levelResidency = new Object();

    // Batch upload support: CPU-side pixel buffer mirrors the GPU atlas.
    // During batch mode, uploadPattern() writes to cpuPixels only (no GL calls).
    // endBatch() chooses transfers from the final contents of each dirty page.
    private byte[][] cpuPixels;      // per-atlas-page pixel data [atlasWidth * atlasHeight]
    private boolean[] dirtyPages;    // tracks which pages were written during batch
    // Exact dirty-slot tracking (per page): fixed-capacity slot list with overflow flag.
    // Bounds (min/max dirty tile x/y) keep updating even after the slot list overflows.
    private int[][] dirtySlots;
    // One bit per page slot: O(1) de-duplication of the exact dirty-slot list.
    private long[][] dirtySlotBits;
    private int[] dirtySlotCounts;
    private boolean[] dirtySlotOverflow;
    private int[] dirtyMinTileX;
    private int[] dirtyMinTileY;
    private int[] dirtyMaxTileX;
    private int[] dirtyMaxTileY;
    private final ChangedRows[] changedRows = new ChangedRows[MAX_ATLASES];
    private boolean batchMode = false;
    private int batchDepth;
    // The open batch holds art that only a sprite picture can show.
    private boolean pictureArtBatch;
    // A finished picture-art batch left its changes in the CPU mirror for a picture's restore to send.
    private boolean deferredUpload;
    private byte[] patternUploadScratch;
    private final PatternSampleTable scenePatternSamples = new PatternSampleTable();
    private final PerformanceProfiler profiler;
    // GL upload seam: production sink issues the real GL calls; tests install a
    // recording sink so dirty-tracking/upload decisions run without a GL context.
    private AtlasUploadSink uploadSink = new GlUploadSink();

    /**
     * Package-private seam between upload-decision logic and the GL calls that
     * execute it. {@code src} is CPU-side pixel data ({@code srcStride} bytes per
     * row); the sink uploads the {@code width}x{@code height} rectangle whose
     * top-left source byte is {@code src[srcOffset]} to texel ({@code x},{@code y}).
     */
    interface AtlasUploadSink {
        default boolean embedded() { return false; }

        void begin(int textureId);

        void upload(byte[] src, int srcOffset, int srcStride, int x, int y, int width, int height);

        void end();
    }

    /** Test seam: replace the GL upload sink with a recording implementation. */
    void setUploadSink(AtlasUploadSink sink) {
        this.uploadSink = sink;
    }

    /**
     * Test seam: give headless-created pages synthetic non-zero texture ids so
     * endBatch() flushes them through the (stubbed) upload sink. Pages are treated
     * as already in sync with the CPU mirror (no full-page dirty mark).
     */
    void assignHeadlessTextureIdsForTesting() {
        int nextId = 1;
        for (AtlasPage page : pages) {
            if (page.textureId() == 0) {
                page.setTextureId(nextId);
            }
            nextId++;
        }
    }

    /** Describes a registered virtual pattern ID range for collision detection. */
    @com.openggf.game.ModApi
    public record PatternRange(int base, int size, String category) {}

    public void registerRange(PatternAtlasRange range) {
        java.util.Objects.requireNonNull(range, "range");
        ArrayDeque<StaticRangeAuthority> authorities = staticRangeAuthorities.get();
        StaticRangeAuthority authority = new StaticRangeAuthority(range);
        authorities.push(authority);
        try {
            registerRange(range.base(), range.size(), range.category());
        } finally {
            authorities.removeFirstOccurrence(authority);
            if (authorities.isEmpty()) {
                staticRangeAuthorities.remove();
            }
        }
    }

    private final List<PatternRange> registeredRanges = new ArrayList<>();

    /**
     * Registers a virtual pattern ID range for collision detection.
     * Fails fast if the range overlaps an existing registered range.
     *
     * @param base     the starting pattern ID
     * @param size     the number of patterns in this range
     * @param category a human-readable name for logging (e.g., "Objects", "HUD")
     */
    public void registerRange(int base, int size, String category) {
        String rangeCategory = java.util.Objects.requireNonNull(category, "category");
        ArrayDeque<StaticRangeAuthority> authorities = staticRangeAuthorities.get();
        StaticRangeAuthority authority = authorities.peek();
        if (authority == null) {
            staticRangeAuthorities.remove();
        }
        PatternAtlasRange staticOwner = authority != null
                ? authority.consumeIfMatches(base, size, rangeCategory) : null;
        registerRange(base, size, rangeCategory, staticOwner);
    }

    private void registerRange(int base, int size, String category,
                               PatternAtlasRange staticOwner) {
        if (base < 0 || size <= 0
                || base % GOVERNED_RANGE_ALIGNMENT != 0
                || size % GOVERNED_RANGE_ALIGNMENT != 0) {
            throw new IllegalArgumentException("Pattern ranges require positive 0x"
                    + Integer.toHexString(GOVERNED_RANGE_ALIGNMENT)
                    + "-aligned base and size: base=0x" + Integer.toHexString(base)
                    + " size=0x" + Integer.toHexString(size));
        }
        String rangeCategory = java.util.Objects.requireNonNull(category, "category");
        int newEnd = Math.addExact(base, size);
        for (PatternAtlasRange reserved : PatternAtlasRange.values()) {
            if (reserved == staticOwner) {
                continue;
            }
            if (base < reserved.endExclusive() && reserved.base() < newEnd) {
                throw new IllegalArgumentException("Pattern range collision: " + rangeCategory
                        + " [0x" + Integer.toHexString(base) + "-0x"
                        + Integer.toHexString(newEnd) + "] overlaps permanently reserved "
                        + reserved.category() + " [0x" + Integer.toHexString(reserved.base())
                        + "-0x" + Integer.toHexString(reserved.endExclusive()) + "]");
            }
        }
        for (PatternRange existing : registeredRanges) {
            int existingEnd = checkedRangeEnd(existing);
            if (base < existingEnd && existing.base() < newEnd) {
                throw new IllegalArgumentException("Pattern range collision: " + rangeCategory
                    + " [0x" + Integer.toHexString(base) + "-0x" + Integer.toHexString(newEnd)
                    + "] overlaps " + existing.category()
                    + " [0x" + Integer.toHexString(existing.base())
                    + "-0x" + Integer.toHexString(existingEnd) + "]");
            }
        }
        registeredRanges.add(new PatternRange(base, size, rangeCategory));
    }

    private static final class StaticRangeAuthority {
        private final PatternAtlasRange range;
        private boolean consumed;

        private StaticRangeAuthority(PatternAtlasRange range) {
            this.range = range;
        }

        private PatternAtlasRange consumeIfMatches(int base, int size, String category) {
            if (consumed || base != range.base() || size != range.size()
                    || !category.equals(range.category())) {
                return null;
            }
            consumed = true;
            return range;
        }
    }

    private static int checkedRangeEnd(PatternRange range) {
        return Math.addExact(range.base(), range.size());
    }

    /** Clears all registered ranges. Called on level unload or atlas reset. */
    public void clearRanges() {
        registeredRanges.clear();
    }

    /** Read-only view of registered governance ranges for verification. */
    public List<PatternRange> registeredRangesForTesting() {
        return List.copyOf(registeredRanges);
    }

    public PatternAtlas(int atlasWidth, int atlasHeight) {
        this(atlasWidth, atlasHeight, null);
    }

    public PatternAtlas(int atlasWidth, int atlasHeight, PerformanceProfiler profiler) {
        if (atlasWidth % TILE_SIZE != 0 || atlasHeight % TILE_SIZE != 0) {
            throw new IllegalArgumentException("Atlas size must be divisible by tile size");
        }
        this.atlasWidth = atlasWidth;
        this.atlasHeight = atlasHeight;
        this.tilesPerRow = atlasWidth / TILE_SIZE;
        this.tilesPerColumn = atlasHeight / TILE_SIZE;
        this.maxSlots = tilesPerRow * tilesPerColumn;
        this.profiler = profiler;
    }

    // Lazily allocated (no LWJGL native loading at construction) packed staging
    // buffer for one upload-sink session; a session never exceeds one page.
    private ByteBuffer fullPageUploadBuffer;

    private ByteBuffer ensureFullPageUploadBuffer() {
        int pagePixels = atlasWidth * atlasHeight;
        if (fullPageUploadBuffer == null || fullPageUploadBuffer.capacity() < pagePixels) {
            if (fullPageUploadBuffer != null) {
                MemoryUtil.memFree(fullPageUploadBuffer);
            }
            fullPageUploadBuffer = MemoryUtil.memAlloc(pagePixels);
        }
        return fullPageUploadBuffer;
    }

    public int getAtlasWidth() {
        return atlasWidth;
    }

    public int getAtlasHeight() {
        return atlasHeight;
    }

    public int getMaxSlotsPerAtlas() {
        return maxSlots;
    }

    public int getTextureId() {
        return getTextureId(0);
    }

    public int getTextureId(int atlasIndex) {
        if (atlasIndex < 0 || atlasIndex >= pages.size()) {
            return 0;
        }
        return pages.get(atlasIndex).textureId();
    }

    public boolean isInitialized() {
        return initialized;
    }

    public void init() {
        if (initialized) {
            return;
        }
        // Eagerly allocate the CPU-side pixel mirror BEFORE creating textures so
        // ALL uploads populate it and fresh textures can be marked fully dirty
        // (their GL contents are undefined until the first flush syncs the mirror).
        ensureCpuMirror();
        if (pages.isEmpty()) {
            pages.add(createPage(0));
        } else {
            for (AtlasPage page : pages) {
                if (page.textureId() == 0) {
                    page.setTextureId(createTexture());
                    markPageFullyDirty(page.atlasIndex());
                }
            }
        }
        initialized = true;
    }

    private void ensureCpuMirror() {
        if (cpuPixels != null) {
            return;
        }
        int pagePixels = atlasWidth * atlasHeight;
        cpuPixels = new byte[MAX_ATLASES][];
        for (AtlasPage page : pages) {
            cpuPixels[page.atlasIndex()] = new byte[pagePixels];
        }
        dirtyPages = new boolean[MAX_ATLASES];
        dirtySlots = new int[MAX_ATLASES][DIRTY_SLOT_TRACK_LIMIT];
        dirtySlotBits = new long[MAX_ATLASES][(maxSlots + 63) >>> 6];
        dirtySlotCounts = new int[MAX_ATLASES];
        dirtySlotOverflow = new boolean[MAX_ATLASES];
        dirtyMinTileX = new int[MAX_ATLASES];
        dirtyMinTileY = new int[MAX_ATLASES];
        dirtyMaxTileX = new int[MAX_ATLASES];
        dirtyMaxTileY = new int[MAX_ATLASES];
        for (int i = 0; i < MAX_ATLASES; i++) {
            changedRows[i] = new ChangedRows();
            clearDirtyState(i);
        }
    }

    /**
     * Marks every tile of a page dirty so the next {@link #endBatch()} uploads the
     * whole page. Used when a GL texture is (re)created for a page whose contents
     * are undefined relative to the CPU mirror. Package-private for tests.
     */
    void markPageFullyDirty(int atlasIndex) {
        // Never skip silently: an undefined GL texture must not be treated as clean.
        ensureCpuMirror();
        if (atlasIndex < 0 || atlasIndex >= dirtyPages.length) {
            throw new IllegalArgumentException("atlasIndex out of range: " + atlasIndex);
        }
        dirtyPages[atlasIndex] = true;
        if (atlasIndex < pages.size()) {
            Arrays.fill(pages.get(atlasIndex).matchingSamples, null);
        }
        dirtySlotOverflow[atlasIndex] = true;
        changedRows[atlasIndex].requireRectangle();
        dirtyMinTileX[atlasIndex] = 0;
        dirtyMinTileY[atlasIndex] = 0;
        dirtyMaxTileX[atlasIndex] = tilesPerRow - 1;
        dirtyMaxTileY[atlasIndex] = tilesPerColumn - 1;
    }

    private void clearDirtyState(int atlasIndex) {
        // Every set bit has a list entry (bits are set only when the slot is listed).
        long[] bits = dirtySlotBits[atlasIndex];
        int[] slots = dirtySlots[atlasIndex];
        for (int i = 0; i < dirtySlotCounts[atlasIndex]; i++) {
            bits[slots[i] >>> 6] = 0L;
        }
        dirtyPages[atlasIndex] = false;
        dirtySlotCounts[atlasIndex] = 0;
        dirtySlotOverflow[atlasIndex] = false;
        changedRows[atlasIndex].count = 0;
        dirtyMinTileX[atlasIndex] = Integer.MAX_VALUE;
        dirtyMinTileY[atlasIndex] = Integer.MAX_VALUE;
        dirtyMaxTileX[atlasIndex] = -1;
        dirtyMaxTileY[atlasIndex] = -1;
    }

    private void markTileDirty(int atlasIndex, int slot, int tileX, int tileY) {
        if (dirtyPages == null || atlasIndex < 0 || atlasIndex >= dirtyPages.length) {
            return;
        }
        noteSubmittedSlot(atlasIndex, slot);
        changedRows[atlasIndex].include(tileX, tileY);
        // Bounds must keep updating even after the exact slot list overflows so the
        // fallback rectangle always covers the union of every dirty tile.
        if (tileX < dirtyMinTileX[atlasIndex]) {
            dirtyMinTileX[atlasIndex] = tileX;
        }
        if (tileX > dirtyMaxTileX[atlasIndex]) {
            dirtyMaxTileX[atlasIndex] = tileX;
        }
        if (tileY < dirtyMinTileY[atlasIndex]) {
            dirtyMinTileY[atlasIndex] = tileY;
        }
        if (tileY > dirtyMaxTileY[atlasIndex]) {
            dirtyMaxTileY[atlasIndex] = tileY;
        }
    }

    // Preserve the original run budget, even when we can skip writing the
    // mirror. Removing equal tiles from a contiguous run could split one
    // driver call into many, or move a whole sheet back onto the run path.
    private void noteSubmittedSlot(int atlasIndex, int slot) {
        dirtyPages[atlasIndex] = true;
        if (dirtySlotOverflow[atlasIndex]) {
            return;
        }
        long[] bits = dirtySlotBits[atlasIndex];
        long mask = 1L << slot;
        if ((bits[slot >>> 6] & mask) != 0) {
            return;
        }
        int count = dirtySlotCounts[atlasIndex];
        if (count < DIRTY_SLOT_TRACK_LIMIT) {
            dirtySlots[atlasIndex][count] = slot;
            bits[slot >>> 6] |= mask;
            dirtySlotCounts[atlasIndex] = count + 1;
        } else {
            dirtySlotOverflow[atlasIndex] = true;
        }
    }

    public Entry cachePattern(Pattern pattern, int patternId) {
        boolean newEmptySlot = pattern == null && initialized && getEntry(patternId) == null;
        Entry entry = ensureEntry(patternId, false);
        if (entry == null) {
            return null;
        }
        if (pattern != null) {
            if (!initialized) invalidateSampleMatch(entry);
            if (uploadPattern(pattern, initialized ? entry : null)) {
                publishPatternSample(entry, initialized);
            }
        } else if (newEmptySlot) {
            flushDeferredUploads();
            // A newly admitted ID must never see the previous owner's pixels.
            byte[] pixels = ensurePatternUploadScratch();
            Arrays.fill(pixels, (byte) 0);
            uploadPatternPixels(pixels, entry);
        }
        return entry;
    }

    private boolean buildingLevel;

    /** Immutable coordinates include aliases. Copying the addresses leaves
     * both the physical slots and their current contents live during a load. */
    Entry[] sessionSlots() {
        return sessionEntries.toArray(Entry[]::new);
    }

    private java.util.BitSet inheritedSlots;
    private int inheritedCursor;
    private final long[] sampleScratch = new long[4];

    /** Reserve the same physical addresses before the worker allocates level
     * tiles. A native write to any alias supersedes the whole inherited slot. */
    void beginLevelBuild(Entry[] inherited) {
        if (initialized || batchMode || !pages.isEmpty()) throw new IllegalStateException("Atlas already in use");
        beginBatch();
        buildingLevel = true;
        inheritedSlots = new java.util.BitSet();
        inheritedCursor = 0;
        for (Entry entry : inherited) {
            int index = entry.atlasIndex();
            while (pages.size() <= index) pages.add(createPage(pages.size(), true));
            var page = pages.get(index);
            page.nextSlot = Math.max(page.nextSlot, entry.slot() + 1);
            inheritedSlots.set(index * maxSlots + entry.slot());
            putEntry(entry.patternId(), entry);
        }
        for (var page : pages) {
            int first = page.atlasIndex() * maxSlots;
            for (int slot = page.nextSlot - 1; slot >= 0; slot--) {
                if (!inheritedSlots.get(first + slot)) page.freeSlot(slot);
            }
        }
    }

    /** Bounded frame-owner reads, before the private pages are uploaded.
     * Preserve both the full mirror (including aliases) and the ID-keyed
     * samples used by frozen and headless draws. A new level's own art wins. */
    boolean stageSessionPatterns(Entry[] inherited, PatternAtlas live, int budget) {
        if (inheritedSlots == null) return true;
        int end = Math.min(inherited.length, inheritedCursor + budget);
        for (; inheritedCursor < end; inheritedCursor++) {
            Entry entry = inherited[inheritedCursor];
            int id = entry.patternId(), page = entry.atlasIndex();
            if (getEntry(id) != entry || !inheritedSlots.get(page * maxSlots + entry.slot())) continue;
            if (live.getEntry(id) != entry) {
                removeEntry(id);
                continue;
            }
            if (live.sampleWords(id, sampleScratch)) {
                scenePatternSamples.put(id, sampleScratch[0], sampleScratch[1], sampleScratch[2], sampleScratch[3], null);
            }
            if (live.cpuPixels != null && live.cpuPixels[page] != null) {
                int offset = (entry.tileY() * atlasWidth + entry.tileX()) * TILE_SIZE;
                for (int row = 0; row < TILE_SIZE; row++, offset += atlasWidth) {
                    System.arraycopy(live.cpuPixels[page], offset, cpuPixels[page], offset, TILE_SIZE);
                }
            }
        }
        if (inheritedCursor < inherited.length) return false;
        inheritedSlots = null;
        return true;
    }

    private int allocatedPages;

    /** The private CPU pages were already allocated by beginLevelBuild on the worker. */
    void allocateLevelPage() {
        if (!buildingLevel || initialized) throw new IllegalStateException("No pending level pages");
        if (pages.isEmpty()) throw new IllegalStateException("Prepared level has no pattern pages");
        var page = pages.get(allocatedPages++);
        page.setTextureId(createTexture());
        initialized = allocatedPages == pages.size();
    }

    private int preparedPage;
    private int preparedSlot;

    /** Upload a bounded part of a private build. Unallocated slots are never sampled.
     * Runtime allocations still upload their patterns through the normal dirty path. */
    boolean stageLevelPatterns(int remaining, PatternAtlas live) {
        if (!buildingLevel || remaining <= 0) throw new IllegalStateException("No atlas build");
        // Staging consumes fresh offsets in the live stream, never its pattern
        // bank. A cancelled private build owns only the new texture names.
        AtlasUploadSink sink = live.uploadSink;
        while (preparedPage < pages.size() && remaining > 0) {
            var page = pages.get(preparedPage);
            int limit = Math.min(page.nextSlot, preparedSlot + remaining);
            if (preparedSlot < limit) {
                sink.begin(page.textureId());
                try {
                    while (preparedSlot < limit) {
                        int first = preparedSlot % tilesPerRow;
                        int count = Math.min(tilesPerRow - first, limit - preparedSlot);
                        int x = first * TILE_SIZE;
                        int y = preparedSlot / tilesPerRow * TILE_SIZE;
                        sink.upload(cpuPixels[preparedPage], y * atlasWidth + x, atlasWidth,
                                x, y, count * TILE_SIZE, TILE_SIZE);
                        preparedSlot += count;
                        remaining -= count;
                    }
                } finally {
                    sink.end();
                }
            }
            if (preparedSlot == page.nextSlot) {
                clearDirtyState(preparedPage++);
                preparedSlot = 0;
            }
        }
        return preparedPage == pages.size();
    }

    /** Transfer the renderer's scratch buffers, including outstanding fences.
     * All shared bank contents have already been staged before publication. */
    void exchangeUploadBuffers(PatternAtlas previous) {
        var stream = unpackStream;
        unpackStream = previous.unpackStream;
        previous.unpackStream = stream;
        var buffer = fullPageUploadBuffer;
        fullPageUploadBuffer = previous.fullPageUploadBuffer;
        previous.fullPageUploadBuffer = buffer;
    }

    void finishLevelBuild() {
        buildingLevel = false;
        endBatch();
    }

    public Entry cachePatternHeadless(Pattern pattern, int patternId) {
        Entry entry = ensureEntry(patternId, true);
        if (entry != null && pattern != null) {
            invalidateSampleMatch(entry);
            uploadPattern(pattern, buildingLevel ? entry : null);
            publishPatternSample(entry, false);
        }
        return entry;
    }

    private void publishPatternSample(Entry entry, boolean upload) {
        scenePatternSamples.put(entry.patternId(), patternUploadScratch);
        if (upload && getTextureId(entry.atlasIndex()) != 0 && pixelsFitSample(patternUploadScratch)) {
            pages.get(entry.atlasIndex()).certify(entry);
        }
    }

    // Samples store nibbles while the ordinary upload preserves all eight bits.
    private static boolean pixelsFitSample(byte[] pixels) {
        int bits = 0;
        for (byte pixel : pixels) {
            bits |= pixel;
        }
        return (bits & 0xF0) == 0;
    }

    // A sheet owner may reuse an exact image only while the same entry
    // owns the physical slot. Count even a hit towards the batch run budget.
    boolean resubmitImage(int id, Object image) {
        if (!batchMode || !initialized || image == null) return false;
        Entry entry = getEntry(id);
        if (entry == null) return false;
        AtlasPage page = pages.get(entry.atlasIndex());
        if (page.matchingSamples[entry.slot()] != entry || page.pixelVersions == null
                || page.pixelVersions[entry.slot()] != image) return false;
        flushDeferredUploads();
        noteSubmittedSlot(entry.atlasIndex(), entry.slot());
        return true;
    }

    void rememberImage(int id, Object image) {
        if (!batchMode || !initialized) return;
        Entry entry = getEntry(id);
        if (entry == null) return;
        AtlasPage page = pages.get(entry.atlasIndex());
        if (page.matchingSamples[entry.slot()] != entry) return;
        if (page.pixelVersions == null) page.pixelVersions = new Object[maxSlots];
        page.pixelVersions[entry.slot()] = image;
    }

    private void invalidateSampleMatch(Entry entry) {
        Entry[] matches = pages.get(entry.atlasIndex()).matchingSamples;
        if (matches[entry.slot()] == entry) {
            matches[entry.slot()] = null;
        }
    }

    boolean sampleWords(int patternId, long[] out) {
        return scenePatternSamples.copyWords(patternId, out);
    }

    /** Single palette index shared by every resident texel, or -1 if we cannot prove it. */
    int solidColourIndex(int first, int count) {
        flushDeferredUploads(); // a pending page refuses a proof it can give once sent
        if (count <= 0 || !sampleWords(first, sampleScratch)) return -1;
        int index = (int) (sampleScratch[0] & 15);
        long packed = index * 0x1111111111111111L;
        for (int i = 0; i < count; i++) {
            Entry entry = getEntry(first + i);
            // A recorded sample may be headless, superseded through an alias,
            // awaiting upload, or truncated from an eight-bit source.
            if (entry == null || dirtyPages == null || dirtyPages[entry.atlasIndex()]
                    || pages.get(entry.atlasIndex()).matchingSamples[entry.slot()] != entry
                    || !scenePatternSamples.matches(first + i, packed, packed, packed, packed)) return -1;
        }
        return index;
    }

    SpritePresentation.PatternVersion scenePatternSample(int patternId) {
        return scenePatternSamples.get(patternId);
    }
    /** Private presentation owners release their CPU pixel version together with atlas residency. */
    void releaseScenePatternSample(int patternId) {
        Entry entry = getEntry(patternId);
        if (entry != null) invalidateSampleMatch(entry);
        scenePatternSamples.remove(patternId);
    }

    public Entry updatePattern(Pattern pattern, int patternId) {
        return cachePattern(pattern, patternId);
    }

    public Entry updatePatternHeadless(Pattern pattern, int patternId) {
        return cachePatternHeadless(pattern, patternId);
    }

    public Entry getEntry(int patternId) {
        if (patternId >= 0 && patternId < FAST_ENTRIES_SIZE) {
            return fastEntries[patternId];
        }
        PatternAtlasRange range = storageRangeFor(patternId);
        if (range != null) {
            Entry[] entries = rangeEntries[range.ordinal()];
            return entries == null ? null : entries[patternId - range.base()];
        }
        return sparseFallback.get(patternId);
    }

    private static PatternAtlasRange[] buildRangeBlockTable() {
        int blockSize = 1 << RANGE_BLOCK_SHIFT;
        int maxEnd = 0;
        for (PatternAtlasRange range : PatternAtlasRange.values()) {
            // Fail fast (surfaces as ExceptionInInitializerError at first class use)
            // if a future range breaks the 4KB alignment the block table depends on,
            // instead of silently demoting that range's IDs to the fallback map.
            if (range.base() % blockSize != 0 || range.size() % blockSize != 0) {
                throw new IllegalStateException("PatternAtlasRange " + range
                        + " must be aligned to 0x" + Integer.toHexString(blockSize)
                        + " for block-table lookup: base=0x" + Integer.toHexString(range.base())
                        + " size=0x" + Integer.toHexString(range.size()));
            }
            maxEnd = Math.max(maxEnd, range.endExclusive());
        }
        PatternAtlasRange[] table = new PatternAtlasRange[maxEnd >> RANGE_BLOCK_SHIFT];
        for (PatternAtlasRange range : PatternAtlasRange.values()) {
            int endBlock = range.endExclusive() >> RANGE_BLOCK_SHIFT;
            for (int block = range.base() >> RANGE_BLOCK_SHIFT; block < endBlock; block++) {
                table[block] = range;
            }
        }
        return table;
    }

    /**
     * Resolves which {@link PatternAtlasRange} stores a pattern ID, or {@code null}
     * if the ID belongs in the sparse fallback map. Must be used consistently by
     * every read/write/remove so an entry is always found where it was stored.
     */
    private static PatternAtlasRange storageRangeFor(int patternId) {
        if (patternId < 0) {
            return null;
        }
        int block = patternId >>> RANGE_BLOCK_SHIFT;
        return block < RANGE_BY_BLOCK.length ? RANGE_BY_BLOCK[block] : null;
    }

    /**
     * Remove a pattern entry from the atlas and reclaim its slot.
     * If other entries (aliases) share the same physical slot, the slot
     * is NOT freed until all references are removed.
     *
     * @param patternId The pattern ID to remove
     * @return true if the pattern was removed, false if it wasn't cached
     */
    public boolean removeEntry(int patternId) {
        Entry old;
        if (patternId >= 0 && patternId < FAST_ENTRIES_SIZE) {
            old = fastEntries[patternId];
            fastEntries[patternId] = null;
        } else {
            PatternAtlasRange range = storageRangeFor(patternId);
            if (range != null) {
                Entry[] entries = rangeEntries[range.ordinal()];
                if (entries != null) {
                    int index = patternId - range.base();
                    old = entries[index];
                    entries[index] = null;
                } else {
                    old = null;
                }
            } else {
                old = sparseFallback.remove(patternId);
            }
        }
        if (old == null) return false;
        sessionEntries.remove(old);
        releaseSlot(old);
        return true;
    }

    private void releaseSlot(Entry entry) {
        invalidateSampleMatch(entry);
        AtlasPage page = pages.get(entry.atlasIndex());
        if (page.release(entry.slot()) && inheritedSlots != null) {
            inheritedSlots.clear(entry.atlasIndex() * maxSlots + entry.slot());
        }
    }

    /**
     * Create an alias entry that points to the same atlas slot as another pattern.
     * This allows multiple pattern IDs to share the same texture data without
     * allocating additional atlas slots.
     *
     * Will NOT overwrite an existing entry - if aliasId already has an entry,
     * this method returns false and leaves it unchanged.
     *
     * @param aliasId The new pattern ID to create
     * @param targetId The existing pattern ID to alias to
     * @return true if the alias was created, false if target doesn't exist or aliasId already exists
     */
    public boolean aliasEntry(int aliasId, int targetId) {
        // Don't overwrite existing entries (e.g., ring patterns)
        if (getEntry(aliasId) != null) {
            return false;
        }
        Entry target = getEntry(targetId);
        if (target == null) {
            return false;
        }
        // Create a new entry with the alias ID but same atlas coordinates as target
        Entry alias = new Entry(aliasId, target.atlasIndex(), target.slot(),
                target.tileX(), target.tileY(), target.u0(), target.v0(), target.u1(), target.v1());
        putEntry(aliasId, alias);
        return true;
    }

    // A prepared level must keep exactly the banks a normal level load
    // keeps. In particular the native DPLC addresses, dust at WATER + $4000
    // and donor shields at EFFECTS + $1000 are session art.
    private record LevelBank(PatternAtlasRange range, int first, int end) {
        LevelBank(PatternAtlasRange range) { this(range, 0, range.size()); }

        boolean contains(int id) {
            int index = id - range.base();
            return index >= first && index < end;
        }
    }

    private static final LevelBank[] LEVEL_BANKS = {
            new LevelBank(PatternAtlasRange.LEVEL_TILES, NATIVE_PATTERN_ID_MAX + 1, FAST_ENTRIES_SIZE),
            new LevelBank(PatternAtlasRange.OBJECTS),
            new LevelBank(PatternAtlasRange.WATER_SURFACE, 0, 0x4000),
            new LevelBank(PatternAtlasRange.TRANSIENT_EFFECTS, 0, 0x1000),
            new LevelBank(PatternAtlasRange.TRANSIENT_EFFECTS, 0x2000, PatternAtlasRange.TRANSIENT_EFFECTS.size()),
            new LevelBank(PatternAtlasRange.MGZ_ZOOM_CUES)
    };

    private static boolean levelOwned(int id) {
        for (var bank : LEVEL_BANKS) if (bank.contains(id)) return true;
        return false;
    }

    void reclaimLevelPatterns() {
        for (var bank : LEVEL_BANKS) {
            Entry[] entries = bank.range() == PatternAtlasRange.LEVEL_TILES
                    ? fastEntries : rangeEntries[bank.range().ordinal()];
            if (entries != null) reclaimEntries(entries, bank.first(), bank.end());
        }
        levelResidency = new Object();
    }

    Object levelResidency(int patternId) {
        if ((patternId > NATIVE_PATTERN_ID_MAX && PatternAtlasRange.LEVEL_TILES.contains(patternId))
                || PatternAtlasRange.OBJECTS.contains(patternId)
                || PatternAtlasRange.WATER_SURFACE.contains(patternId)
                || PatternAtlasRange.TRANSIENT_EFFECTS.contains(patternId)
                || PatternAtlasRange.MGZ_ZOOM_CUES.contains(patternId)) {
            return levelResidency;
        }
        return null;
    }

    private void reclaimEntries(Entry[] entries, int start, int end) {
        for (int i = start; i < end; i++) {
            Entry entry = entries[i];
            if (entry != null) {
                // LEVEL_BANKS excludes session entries. We already have the
                // exact storage cell, including for aliases of session art.
                entries[i] = null;
                releaseSlot(entry);
                scenePatternSamples.remove(entry.patternId());
            }
        }
    }

    boolean usesMultiplePages() {
        return pages.size() > 1 && pages.get(1).occupied() > 0;
    }

    String describeOccupancy() {
        Map<String, int[]> entriesByRange = new LinkedHashMap<>();
        countEntriesByPage(entriesByRange, PatternAtlasRange.LEVEL_TILES.name(), fastEntries);
        for (PatternAtlasRange range : PatternAtlasRange.values()) {
            countEntriesByPage(entriesByRange, range.name(), rangeEntries[range.ordinal()]);
        }
        for (Entry entry : sparseFallback.table) {
            if (entry == null || entry == SparsePatternMap.TOMBSTONE) {
                continue;
            }
            String category = "UNREGISTERED";
            for (PatternRange range : registeredRanges) {
                if (entry.patternId() >= range.base() && entry.patternId() < checkedRangeEnd(range)) {
                    category = range.category();
                    break;
                }
            }
            entriesByRange.computeIfAbsent(category, ignored -> new int[MAX_ATLASES])[entry.atlasIndex()]++;
        }
        StringJoiner summary = new StringJoiner("; ");
        for (AtlasPage page : pages) {
            int index = page.atlasIndex();
            StringJoiner counts = new StringJoiner(", ");
            entriesByRange.forEach((range, entries) -> {
                if (entries[index] != 0) {
                    counts.add(range + "=" + entries[index]);
                }
            });
            summary.add("page " + index + ": " + page.occupied()
                    + "/" + maxSlots + " occupied slots, pattern IDs (including aliases): " + counts);
        }
        return summary.toString();
    }

    private static void countEntriesByPage(Map<String, int[]> counts, String range, Entry[] entries) {
        if (entries == null) {
            return;
        }
        for (Entry entry : entries) {
            if (entry != null) {
                counts.computeIfAbsent(range, ignored -> new int[MAX_ATLASES])[entry.atlasIndex()]++;
            }
        }
    }

    public int getAtlasCount() {
        return pages.size();
    }

    public void cleanup() {
        for (AtlasPage page : pages) {
            if (page.textureId() != 0) {
                glDeleteTextures(page.textureId());
            }
        }
        unpackStream.delete();
        cleanupCommon();
    }

    public void cleanupHeadless() {
        cleanupCommon();
    }

    private void cleanupCommon() {
        initialized = false;
        levelResidency = new Object();
        batchMode = false;
        batchDepth = 0;
        pictureArtBatch = false;
        deferredUpload = false;
        Arrays.fill(fastEntries, null);
        Arrays.fill(rangeEntries, null);
        sparseFallback.clear();
        scenePatternSamples.clear();
        sessionEntries.clear();
        inheritedSlots = null;
        pages.clear();
        cpuPixels = null;
        dirtyPages = null;
        dirtySlots = null;
        dirtySlotBits = null;
        dirtySlotCounts = null;
        dirtySlotOverflow = null;
        dirtyMinTileX = null;
        dirtyMinTileY = null;
        dirtyMaxTileX = null;
        dirtyMaxTileY = null;
        if (fullPageUploadBuffer != null) {
            MemoryUtil.memFree(fullPageUploadBuffer);
            fullPageUploadBuffer = null;
        }
    }

    int availableSlots() {
        int available = (MAX_ATLASES - pages.size()) * maxSlots;
        for (AtlasPage page : pages) {
            available += page.maxSlots - page.occupied();
        }
        return available;
    }

    private Entry ensureEntry(int patternId, boolean headless) {
        validatePatternIdGovernance(patternId);
        Entry existing = getEntry(patternId);
        if (existing != null) {
            return existing;
        }

        AtlasPage page = getOrCreatePage(headless);
        if (page == null) {
            LOGGER.warning("Pattern atlas capacity exceeded; patternId=" + patternId);
            return null;
        }

        int slot = page.allocateSlot();
        if (slot < 0) {
            LOGGER.warning("Pattern atlas slot allocation failed; patternId=" + patternId);
            return null;
        }
        int tileX = slot % tilesPerRow;
        int tileY = slot / tilesPerRow;

        int pixelX = tileX * TILE_SIZE;
        int pixelY = tileY * TILE_SIZE;

        float u0 = (pixelX + UV_INSET_PIXELS) / (float) atlasWidth;
        float u1 = (pixelX + TILE_SIZE - UV_INSET_PIXELS) / (float) atlasWidth;
        float v0 = (pixelY + UV_INSET_PIXELS) / (float) atlasHeight;
        float v1 = (pixelY + TILE_SIZE - UV_INSET_PIXELS) / (float) atlasHeight;

        Entry entry = new Entry(patternId, page.atlasIndex(), slot, tileX, tileY, u0, v0, u1, v1);
        putEntry(patternId, entry);
        return entry;
    }

    private void validatePatternIdGovernance(int patternId) {
        if (patternId <= NATIVE_PATTERN_ID_MAX) {
            return;
        }
        if (PatternAtlasRange.forPatternId(patternId) != null) {
            return;
        }
        for (PatternRange range : registeredRanges) {
            if (patternId >= range.base() && patternId < checkedRangeEnd(range)) {
                return;
            }
        }
        throw new IllegalArgumentException("Virtual pattern ID 0x"
                + Integer.toHexString(patternId)
                + " is outside PatternAtlasRange governance");
    }

    private void putEntry(int patternId, Entry entry) {
        Entry previous;
        if (patternId >= 0 && patternId < FAST_ENTRIES_SIZE) {
            previous = fastEntries[patternId];
            fastEntries[patternId] = entry;
        } else {
            PatternAtlasRange range = storageRangeFor(patternId);
            if (range != null) {
                Entry[] entries = rangeEntries[range.ordinal()];
                if (entries == null) {
                    entries = new Entry[range.size()];
                    rangeEntries[range.ordinal()] = entries;
                }
                int index = patternId - range.base();
                previous = entries[index];
                entries[index] = entry;
            } else {
                previous = sparseFallback.put(patternId, entry);
            }
        }
        // If we displaced an existing entry at the same patternId, release its slot ref.
        // ensureEntry() short-circuits on existing IDs, so this branch is defensive — but
        // any code path that overwrites a live entry must keep ref counts balanced.
        pages.get(entry.atlasIndex()).retain(entry.slot());
        if (previous != null) {
            sessionEntries.remove(previous);
            releaseSlot(previous);
        }
        if (!levelOwned(patternId)) sessionEntries.add(entry);
    }

    /**
     * Begin batch mode. Pattern uploads write to a CPU-side buffer only.
     * Call {@link #endBatch()} to flush each changed page under one texture bind.
     */
    public void beginBatch() {
        ensureCpuMirror();
        batchDepth++;
        batchMode = true;
    }

    /**
     * End batch mode and upload the dirty region of every dirty atlas page to the
     * GPU. Through {@value #DIRTY_SLOT_TRACK_LIMIT} distinct submissions, desktop
     * uses horizontal runs and GLES may bridge gaps or use the changed rectangle.
     * Larger batches use one changed rectangle or up to three disjoint horizontal bands.
     */
    public void endBatch() {
        if (!batchMode || --batchDepth > 0) {
            return;
        }
        batchMode = false;
        pictureArtBatch = false;
        uploadDirtyPages();
    }

    /**
     * Begins a batch of tiles that reach the screen only through the sprite picture
     * being collected, such as a playable's tile load. Pair with
     * {@link #endPictureArtBatch()}. Nested inside another batch it is an ordinary batch.
     */
    void beginPictureArtBatch() {
        beginBatch();
        if (batchDepth == 1) pictureArtBatch = true;
    }

    /**
     * Drawing a picture first restores its frozen tiles, and a published picture can
     * be an older one, which replaces these slots before any draw samples them. The
     * changes therefore wait in the CPU mirror and share that restore's upload. Any
     * other atlas write, a solid-colour query and the start of command execution
     * send them first.
     */
    void endPictureArtBatch() {
        if (!pictureArtBatch) {
            endBatch();
            return;
        }
        if (--batchDepth > 0) {
            return;
        }
        batchMode = false;
        pictureArtBatch = false;
        deferredUpload = cpuPixels != null && dirtyPages != null;
    }

    /** Sends the changes {@link #endPictureArtBatch()} left pending. */
    void flushDeferredUploads() {
        if (deferredUpload) {
            uploadDirtyPages();
        }
    }

    private void uploadDirtyPages() {
        if (cpuPixels == null || dirtyPages == null) {
            return;
        }
        // Time the per-dirty-page glTexSubImage2D uploads. endBatch() runs at most
        // a few times per frame, but DPLC-driven calls happen mid render.sprites.
        // Using beginSection here would truncate render.sprites every frame, so we
        // measure manually and credit render.atlas_upload via recordSectionTime,
        // which preserves the active section by shifting its start timestamp.
        long uploadStartNanos = System.nanoTime();
        boolean uploadedAny = false;
        try {
            for (int i = 0; i < pages.size(); i++) {
                if (i >= dirtyPages.length || !dirtyPages[i]) {
                    continue;
                }
                int textureId = getTextureId(i);
                if (textureId == 0) {
                    // No texture yet (headless page): keep the dirty state pending so a
                    // later flush after texture creation still syncs the mirror.
                    continue;
                }
                uploadedAny = true;
                flushDirtyPage(i, textureId);
            }
            // A failed upload leaves its page dirty. Retry before the next draw.
            deferredUpload = false;
        } finally {
            if (profiler != null && uploadedAny) {
                profiler.recordSectionTime("render.atlas_upload",
                        System.nanoTime() - uploadStartNanos);
            }
        }
    }

    private void flushDirtyPage(int atlasIndex, int textureId) {
        if (dirtyMaxTileY[atlasIndex] < 0) {
            clearDirtyState(atlasIndex); // every submitted slot was already current
            return;
        }
        byte[] page = cpuPixels[atlasIndex];
        try {
            uploadDirtyPage(atlasIndex, textureId, page);
        } catch (RuntimeException | Error failure) {
            Arrays.fill(pages.get(atlasIndex).matchingSamples, null);
            throw failure;
        }
        // A throwing sink leaves the dirty state intact so a later flush can retry.
        clearDirtyState(atlasIndex);
    }

    // Replacing a sprite sheet can change a few tiles on widely separated
    // rows. Keep the rows ordered so an upload can cover any adjacent group
    // without overlapping the next one, even when we bridge an unchanged gap.
    private static final class ChangedRows {
        // Six rows give at most 15 ways to cut the list into two or three
        // bands. Bound both the work per dirty tile and the calls per page.
        private static final int LIMIT = 6;
        private final int[] y = new int[LIMIT];
        private final int[] left = new int[LIMIT];
        private final int[] right = new int[LIMIT];
        private int count;

        void requireRectangle() {
            count = LIMIT + 1;
        }

        void include(int x, int row) {
            if (count > LIMIT) return;
            for (int i = 0; i < count; i++) {
                if (y[i] == row) {
                    left[i] = Math.min(left[i], x);
                    right[i] = Math.max(right[i], x);
                    return;
                }
            }
            if (count == LIMIT) {
                requireRectangle();
                return;
            }
            int at = count++;
            while (at > 0 && y[at - 1] > row) {
                y[at] = y[at - 1];
                left[at] = left[at - 1];
                right[at] = right[at - 1];
                at--;
            }
            y[at] = row;
            left[at] = right[at] = x;
        }

        // All ranges use an exclusive end. One R8 texel occupies one byte.
        private int startX(int first, int end) {
            int min = left[first];
            for (int i = first + 1; i < end; i++) min = Math.min(min, left[i]);
            return min * TILE_SIZE;
        }

        private int endX(int first, int end) {
            int max = right[first];
            for (int i = first + 1; i < end; i++) max = Math.max(max, right[i]);
            return (max + 1) * TILE_SIZE;
        }

        private int height(int first, int end) {
            return (y[end - 1] - y[first] + 1) * TILE_SIZE;
        }

        private int bytes(int first, int end) {
            return (endX(first, end) - startX(first, end)) * height(first, end);
        }

        boolean uploadBands(AtlasUploadSink sink, byte[] page, int stride, int rectangleBytes, int extraCallBytes) {
            if (count < 2 || count > LIMIT) return false;
            // Keep the existing one-span-per-row plan for small row sets.
            // Bridging a gap here can increase the payload on frequent updates.
            if (count <= 3) {
                int saved = rectangleBytes;
                for (int i = 0; i < count; i++) saved -= bytes(i, i + 1);
                if (saved < extraCallBytes * (count - 1)) return false;
                for (int i = 0; i < count; i++) upload(sink, page, stride, i, i + 1);
                return true;
            }
            int first = count;
            int second = count;
            int best = rectangleBytes;
            for (int a = 1; a < count; a++) {
                int prefix = bytes(0, a) + extraCallBytes;
                for (int b = count; b > a; b--) {
                    int cost = prefix + bytes(a, b);
                    if (b < count) cost += extraCallBytes + bytes(b, count);
                    if (cost < best) {
                        best = cost;
                        first = a;
                        second = b;
                    }
                }
            }
            if (first == count) return false;
            // Retain the original dirty bounds until every upload succeeds.
            upload(sink, page, stride, 0, first);
            upload(sink, page, stride, first, second);
            if (second < count) upload(sink, page, stride, second, count);
            return true;
        }

        private void upload(AtlasUploadSink sink, byte[] page, int stride, int first, int end) {
            int x = startX(first, end);
            int top = y[first] * TILE_SIZE;
            sink.upload(page, top * stride + x, stride, x, top, endX(first, end) - x, height(first, end));
        }
    }

    // GLES, 12 paired blocks writing an in-use R8 sheet. One 442,368-byte
    // upload added 4.7 ms. 16 and 64 calls for the same 10,240 bytes added
    // 5.2 and 17.8 ms. Approximate 0.30 ms/call + 10 ns/byte in byte units.
    private static final int GLES_CALL_BYTES = 30_000;
    private enum Transfers { RUNS, ROWS, RECTANGLE }

    private Transfers embeddedTransfers(int[] slots, int count, int rectangleBytes) {
        int runs = 1;
        int rows = 1;
        int spanTiles = count;
        for (int i = 1; i < count; i++) {
            int previous = slots[i - 1];
            int next = slots[i];
            if (previous / tilesPerRow != next / tilesPerRow) {
                rows++;
                runs++;
            } else if (next != previous + 1) {
                runs++;
                spanTiles += next - previous - 1;
            }
        }
        int runCost = runs * GLES_CALL_BYTES + count * TILE_SIZE * TILE_SIZE;
        int rowCost = rows * GLES_CALL_BYTES + spanTiles * TILE_SIZE * TILE_SIZE;
        // Submitted runs may contain unchanged slots. The tighter changed
        // bounds also suffice because the mirror already holds the final bytes.
        if (GLES_CALL_BYTES + rectangleBytes < Math.min(runCost, rowCost)) {
            return Transfers.RECTANGLE;
        }
        return rowCost < runCost ? Transfers.ROWS : Transfers.RUNS;
    }

    private void uploadDirtyPage(int atlasIndex, int textureId, byte[] page) {
        uploadSink.begin(textureId);
        try {
            int x0 = dirtyMinTileX[atlasIndex] * TILE_SIZE;
            int y0 = dirtyMinTileY[atlasIndex] * TILE_SIZE;
            int width = (dirtyMaxTileX[atlasIndex] + 1) * TILE_SIZE - x0;
            int height = (dirtyMaxTileY[atlasIndex] + 1) * TILE_SIZE - y0;
            boolean embedded = uploadSink.embedded();
            if (!dirtySlotOverflow[atlasIndex]) {
                int[] slots = dirtySlots[atlasIndex];
                int count = dirtySlotCounts[atlasIndex];
                Arrays.sort(slots, 0, count);
                Transfers plan = embedded ? embeddedTransfers(slots, count, width * height) : Transfers.RUNS;
                if (plan != Transfers.RECTANGLE) {
                    uploadRuns(page, slots, count, plan == Transfers.ROWS);
                    return;
                }
            } else {
                if (changedRows[atlasIndex].uploadBands(uploadSink, page, atlasWidth,
                        width * height, embedded ? GLES_CALL_BYTES : 16 * 1024)) {
                    return;
                }
            }
            uploadSink.upload(page, y0 * atlasWidth + x0, atlasWidth, x0, y0, width, height);
        } finally {
            uploadSink.end();
        }
    }

    private void uploadRuns(byte[] page, int[] slots, int count, boolean joinGaps) {
        byte[] tile = ensurePatternUploadScratch();
        for (int i = 0; i < count;) {
            int first = slots[i++];
            int tileRow = first / tilesPerRow;
            int last = first;
            while (i < count && slots[i] / tilesPerRow == tileRow
                    && (joinGaps || slots[i] == last + 1)) {
                last = slots[i++];
            }
            int pixelX = (first % tilesPerRow) * TILE_SIZE;
            int pixelY = tileRow * TILE_SIZE;
            if (last == first) {
                for (int row = 0; row < TILE_SIZE; row++) {
                    System.arraycopy(page, (pixelY + row) * atlasWidth + pixelX,
                            tile, row * TILE_SIZE, TILE_SIZE);
                }
                uploadSink.upload(tile, 0, TILE_SIZE, pixelX, pixelY, TILE_SIZE, TILE_SIZE);
            } else {
                uploadSink.upload(page, pixelY * atlasWidth + pixelX, atlasWidth,
                        pixelX, pixelY, (last - first + 1) * TILE_SIZE, TILE_SIZE);
            }
        }
    }

    /**
     * A certified sample can skip the mirror comparison. A dirty page still
     * needs flushing, including after texture creation or a failed upload.
     */
    void restoreFrozenPattern(SpritePresentation.PatternVersion version, int patternId, boolean headless) {
        restoreFrozenPattern(patternId, headless, version.a(), version.b(), version.c(), version.d(), version);
    }

    void restoreFrozenPattern(int patternId, boolean headless, long a, long b, long c, long d,
                              SpritePresentation.PatternVersion version) {
        Entry entry = ensureEntry(patternId, headless);
        if (entry == null) return;
        int atlasIndex = entry.atlasIndex();
        AtlasPage atlasPage = pages.get(atlasIndex);
        Entry[] matches = atlasPage.matchingSamples;
        if (!headless && matches[entry.slot()] == entry && scenePatternSamples.matches(patternId, a, b, c, d)) {
            flushRestoredPage(atlasPage);
            return;
        }

        invalidateSampleMatch(entry);
        scenePatternSamples.put(patternId, a, b, c, d, version);
        if (headless && cpuPixels == null) return;
        ensureCpuMirror();
        byte[] page = cpuPixels[atlasIndex];
        int start = entry.tileY() * TILE_SIZE * atlasWidth + entry.tileX() * TILE_SIZE;
        if (!matchesFrozenPixels(page, start, a, b, c, d)) {
            matches[entry.slot()] = null;
            for (int word = 0, rowStart = start; word < 4; word++, rowStart += 2 * atlasWidth) {
                long packed = frozenWord(word, a, b, c, d);
                for (int x = 0; x < TILE_SIZE; x++) {
                    page[rowStart + x] = (byte) ((packed >>> (x * 4)) & 15);
                    page[rowStart + atlasWidth + x] = (byte) ((packed >>> ((x + TILE_SIZE) * 4)) & 15);
                }
            }
            markTileDirty(atlasIndex, entry.slot(), entry.tileX(), entry.tileY());
        }
        if (!headless) {
            flushRestoredPage(atlasPage);
            if (atlasPage.textureId() != 0) atlasPage.certify(entry);
        }
    }

    private boolean matchesFrozenPixels(byte[] page, int start, long a, long b, long c, long d) {
        for (int word = 0, rowStart = start; word < 4; word++, rowStart += 2 * atlasWidth) {
            long packed = frozenWord(word, a, b, c, d);
            for (int x = 0; x < TILE_SIZE; x++) {
                if (page[rowStart + x] != (byte) ((packed >>> (x * 4)) & 15)
                        || page[rowStart + atlasWidth + x] != (byte) ((packed >>> ((x + TILE_SIZE) * 4)) & 15)) {
                    return false;
                }
            }
        }
        return true;
    }

    private void flushRestoredPage(AtlasPage page) {
        if (!batchMode && dirtyPages[page.atlasIndex()] && page.textureId() != 0) {
            flushDirtyPage(page.atlasIndex(), page.textureId());
        }
    }

    private static long frozenWord(int word, long a, long b, long c, long d) {
        return switch (word) { case 0 -> a; case 1 -> b; case 2 -> c; default -> d; };
    }

    /**
     * Copies the pattern into {@link #patternUploadScratch} (where callers sample it)
     * and writes it to the entry's slot; a null entry samples CPU art without
     * touching GL (headless or pre-initialization).
     * Returns false when both the sample and physical slot are already current.
     */
    boolean uploadPattern(Pattern pattern, Entry entry) {
        // Only picture art and a picture's restore share a deferred upload. Joining an
        // unrelated batch could push both past the exact slot list into one rectangle.
        // The flush reuses the upload scratch, so it precedes the copy below.
        if (entry != null && !pictureArtBatch) flushDeferredUploads();
        byte[] patternPixels = ensurePatternUploadScratch();
        pattern.copyInto(patternPixels, 0);
        if (entry != null) {
            // Only certified slots can skip the write. An untouched slot on a
            // prepared page may have undefined GL contents despite a zero mirror.
            if (batchMode && pages.get(entry.atlasIndex()).matchingSamples[entry.slot()] == entry
                    && matchesTile(entry, patternPixels)) {
                noteSubmittedSlot(entry.atlasIndex(), entry.slot());
                return false;
            }
            uploadPatternPixels(patternPixels, entry);
        }
        return true;
    }

    private boolean matchesTile(Entry entry, byte[] pixels) {
        // The packed sample alone loses the high nibble. Compare all eight bits
        // against the last write, including any still pending in this batch.
        byte[] page = cpuPixels[entry.atlasIndex()];
        int dst = (entry.tileY() * atlasWidth + entry.tileX()) * TILE_SIZE;
        for (int src = 0; src < TILE_SIZE * TILE_SIZE; src += TILE_SIZE, dst += atlasWidth) {
            if (!Arrays.equals(page, dst, dst + TILE_SIZE, pixels, src, src + TILE_SIZE)) return false;
        }
        return true;
    }

    private void uploadPatternPixels(byte[] patternPixels, Entry entry) {
        if (inheritedSlots != null) inheritedSlots.clear(entry.atlasIndex() * maxSlots + entry.slot());
        pages.get(entry.atlasIndex()).matchingSamples[entry.slot()] = null;
        int pixelX = entry.tileX() * TILE_SIZE;
        int pixelY = entry.tileY() * TILE_SIZE;

        // Always write to the CPU-side buffer (keeps it in sync for future batches)
        if (cpuPixels != null && entry.atlasIndex() < cpuPixels.length) {
            byte[] page = cpuPixels[entry.atlasIndex()];
            for (int row = 0; row < TILE_SIZE; row++) {
                int srcRowStart = row * TILE_SIZE;
                int dstRowStart = (pixelY + row) * atlasWidth + pixelX;
                System.arraycopy(patternPixels, srcRowStart, page, dstRowStart, TILE_SIZE);
            }
        }

        if (batchMode) {
            // Record the dirty tile — actual GL upload deferred to endBatch()
            markTileDirty(entry.atlasIndex(), entry.slot(), entry.tileX(), entry.tileY());
            return;
        }

        // Immediate upload (non-batch path): bind, upload one tile, unbind.
        int textureId = getTextureId(entry.atlasIndex());
        try {
            uploadSink.begin(textureId);
            try {
                uploadSink.upload(patternPixels, 0, TILE_SIZE, pixelX, pixelY, TILE_SIZE, TILE_SIZE);
            } finally {
                uploadSink.end();
            }
        } catch (RuntimeException | Error failure) {
            // The CPU mirror already changed. Equal frozen replay must retry the
            // physical write even when bind, upload or unbind failed.
            markTileDirty(entry.atlasIndex(), entry.slot(), entry.tileX(), entry.tileY());
            throw failure;
        }
    }

    /**
     * Production sink. A begin/end session collects every rectangle into one packed
     * direct buffer, stages it through {@link PixelUnpackStream} with one buffer
     * write, and issues each {@code glTexSubImage2D} from the unpack buffer at
     * {@link #end()}. Uploads from client memory made the frame thread wait for the
     * driver to drain its queue (see {@link PixelUnpackStream}); buffer-sourced
     * uploads are queued copies with the same result.
     */
    private final class GlUploadSink implements AtlasUploadSink {
        // Per pending rectangle: x, y, width, height, offset in the packed staging buffer.
        private static final int PENDING_FIELDS = 5;
        private int[] pending = new int[PENDING_FIELDS * 64];
        private int pendingCount;
        private int sessionTexture;

        @Override
        public boolean embedded() {
            return isEmbedded();
        }

        @Override
        public void begin(int textureId) {
            sessionTexture = textureId;
            pendingCount = 0;
            ensureFullPageUploadBuffer().clear();
        }

        @Override
        public void upload(byte[] src, int srcOffset, int srcStride, int x, int y,
                int width, int height) {
            // A session holds either the exact runs (at most DIRTY_SLOT_TRACK_LIMIT
            // tiles) or disjoint bands or one rectangle, so a page-sized buffer fits it.
            ByteBuffer staging = ensureFullPageUploadBuffer();
            int stagingOffset = staging.position();
            if (srcStride == width) {
                staging.put(src, srcOffset, width * height);
            } else {
                // Pack the rectangle's rows tightly instead of staging the page stride.
                for (int row = 0; row < height; row++) {
                    staging.put(src, srcOffset + row * srcStride, width);
                }
            }
            int base = pendingCount * PENDING_FIELDS;
            if (base + PENDING_FIELDS > pending.length) {
                pending = Arrays.copyOf(pending, pending.length * 2);
            }
            pending[base] = x;
            pending[base + 1] = y;
            pending[base + 2] = width;
            pending[base + 3] = height;
            pending[base + 4] = stagingOffset;
            pendingCount++;
        }

        @Override
        public void end() {
            if (pendingCount == 0) {
                return;
            }
            ByteBuffer staging = ensureFullPageUploadBuffer();
            staging.flip();
            boolean bufferOffsets = com.openggf.platform.gl.GL.driver().supportsPixelUnpackOffsets();
            try {
                long bufferOffset = bufferOffsets ? unpackStream.stage(staging) : 0;
                ByteBuffer clientView = bufferOffsets ? null : staging.duplicate();
                glBindTexture(GL_TEXTURE_2D, sessionTexture);
                // Width is a whole number of 8-pixel tiles, so GL_UNPACK_ALIGNMENT
                // (1 to 8) never pads the tightly packed GL_RED rows.
                for (int i = 0; i < pendingCount; i++) {
                    int base = i * PENDING_FIELDS;
                    int width = pending[base + 2], height = pending[base + 3];
                    int offset = pending[base + 4];
                    if (bufferOffsets) {
                        glTexSubImage2D(GL_TEXTURE_2D, 0, pending[base], pending[base + 1],
                                width, height, GL_RED, GL_UNSIGNED_BYTE, bufferOffset + offset);
                    } else {
                        clientView.limit(offset + width * height).position(offset);
                        glTexSubImage2D(GL_TEXTURE_2D, 0, pending[base], pending[base + 1],
                                width, height, GL_RED, GL_UNSIGNED_BYTE, clientView);
                    }
                }
            } finally {
                // Every other upload in the engine reads client memory.
                pendingCount = 0;
                glBindTexture(GL_TEXTURE_2D, 0);
                if (bufferOffsets) PixelUnpackStream.unbind();
            }
        }
    }

    private byte[] ensurePatternUploadScratch() {
        if (patternUploadScratch == null) {
            patternUploadScratch = new byte[TILE_SIZE * TILE_SIZE];
        }
        return patternUploadScratch;
    }

    private AtlasPage getOrCreatePage(boolean headless) {
        for (AtlasPage page : pages) {
            if (page.hasCapacity()) {
                return page;
            }
        }
        if (pages.size() >= MAX_ATLASES) {
            return null;
        }
        AtlasPage next = createPage(pages.size(), headless);
        pages.add(next);
        return next;
    }

    private AtlasPage createPage(int atlasIndex) {
        return createPage(atlasIndex, false);
    }

    private AtlasPage createPage(int atlasIndex, boolean headless) {
        if (!headless) {
            ensureCpuMirror();
        }
        if (cpuPixels != null) {
            cpuPixels[atlasIndex] = new byte[atlasWidth * atlasHeight];
        }
        int textureId = headless ? 0 : createTexture();
        if (textureId != 0) {
            // Fresh GL texture contents are undefined: schedule a full sync from the
            // CPU mirror so dirty-rect uploads never leave stale/undefined texels.
            markPageFullyDirty(atlasIndex);
        }
        return new AtlasPage(atlasIndex, textureId, maxSlots);
    }

    private int createTexture() {
        int textureId = glGenTextures();

        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, atlasWidth, atlasHeight, 0,
                GL_RED, GL_UNSIGNED_BYTE, (ByteBuffer) null);

        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);

        glBindTexture(GL_TEXTURE_2D, 0);
        return textureId;
    }

    private static final class AtlasPage {
        private final int atlasIndex;
        private int textureId;
        private final int maxSlots;
        // The entry whose ID-keyed sample matches this slot's mirror bytes.
        // At most one alias is certified per slot. Any write clears its certificate.
        private final Entry[] matchingSamples;
        private Object[] pixelVersions;
        private int nextSlot;
        // A live slot holds its alias count. A free slot uses the same word
        // to link the LIFO free list. No boxed keys or per-release allocation.
        private final int[] refsOrNextFree;
        private int firstFree = -1;
        private int freeCount;

        // A frozen picture or a different upload may certify the same entry
        // again with new bytes. Never carry over the previous source identity.
        private void certify(Entry entry) {
            matchingSamples[entry.slot()] = entry;
            if (pixelVersions != null) pixelVersions[entry.slot()] = null;
        }

        private AtlasPage(int atlasIndex, int textureId, int maxSlots) {
            this.atlasIndex = atlasIndex;
            this.textureId = textureId;
            this.maxSlots = maxSlots;
            this.matchingSamples = new Entry[maxSlots];
            this.refsOrNextFree = new int[maxSlots];
        }

        private int occupied() {
            return nextSlot - freeCount;
        }

        private boolean hasCapacity() {
            return nextSlot < maxSlots || firstFree >= 0;
        }

        private int allocateSlot() {
            if (firstFree >= 0) {
                int slot = firstFree;
                firstFree = refsOrNextFree[slot];
                refsOrNextFree[slot] = 0;
                freeCount--;
                return slot;
            }
            if (nextSlot >= maxSlots) {
                return -1;
            }
            return nextSlot++;
        }

        private void retain(int slot) {
            refsOrNextFree[slot]++;
        }

        /** A session or level alias can keep the slot alive after its original ID goes away. */
        private boolean release(int slot) {
            if (--refsOrNextFree[slot] != 0) return false;
            freeSlot(slot);
            return true;
        }

        private void freeSlot(int slot) {
            refsOrNextFree[slot] = firstFree;
            firstFree = slot;
            freeCount++;
        }

        private int atlasIndex() {
            return atlasIndex;
        }

        private int textureId() {
            return textureId;
        }

        private void setTextureId(int textureId) {
            this.textureId = textureId;
        }
    }

    @com.openggf.game.ModApi
    public record Entry(int patternId, int atlasIndex, int slot, int tileX, int tileY,
            float u0, float v0, float u1, float v1) {
    }

    /**
     * Minimal open-addressing int-keyed map for pattern IDs outside the fast array
     * and outside every {@link PatternAtlasRange}. Linear probing with tombstone
     * deletion; entries store their own key ({@link Entry#patternId()}), so no
     * boxing and no parallel key array. Package-private for focused tests.
     *
     * <p><b>Why hand-rolled despite being cold:</b> this path is rarely reached —
     * {@code ensureEntry} governance throws for unranged IDs, so only
     * {@code aliasEntry} (which bypasses validation, and has no production callers
     * today) can populate it. The map exists to keep the atlas uniformly
     * boxing/allocation-free per the performance-optimization plan, not because
     * this tier was measured hot. A {@code HashMap<Integer, Entry>} would be
     * functionally equivalent here.
     *
     * <p><b>Invariants:</b>
     * <ul>
     * <li>{@code used} counts live entries <em>plus</em> tombstones and is capped
     *     at 50% of capacity before any insert. Tombstones must count because they
     *     lengthen probe chains exactly like live entries; excluding them would let
     *     deletion churn degrade lookups toward full-table scans.</li>
     * <li>Probe-chain discipline: a {@code null} slot terminates a probe (the key
     *     is absent); a tombstone never terminates — probing must continue past it
     *     so entries inserted before a later-deleted neighbor stay reachable.
     *     Inserts reuse the first tombstone seen, but only after the full chain
     *     confirms the key is absent.</li>
     * <li>{@code size} (live entries only) drives the rehash decision when the
     *     {@code used} cap is hit: double capacity if live load justifies growth
     *     ({@code size * 4 > capacity}), otherwise rehash at the same capacity
     *     purely to purge accumulated tombstones.</li>
     * </ul>
     */
    static final class SparsePatternMap {
        private static final Entry TOMBSTONE =
                new Entry(Integer.MIN_VALUE, -1, -1, -1, -1, 0f, 0f, 0f, 0f);
        private static final int INITIAL_CAPACITY = 16;

        private Entry[] table = new Entry[INITIAL_CAPACITY];
        private int size;
        private int used; // live entries plus tombstones

        Entry get(int key) {
            Entry[] t = table;
            int mask = t.length - 1;
            int index = indexFor(key, t.length);
            for (Entry e = t[index]; e != null; e = t[index = (index + 1) & mask]) {
                if (e != TOMBSTONE && e.patternId() == key) {
                    return e;
                }
            }
            return null;
        }

        /** {@code key} must equal {@code entry.patternId()}; returns the displaced entry. */
        Entry put(int key, Entry entry) {
            if (key != entry.patternId()) {
                throw new IllegalArgumentException("key " + key
                        + " != entry.patternId() " + entry.patternId());
            }
            if ((used + 1) * 2 > table.length) {
                // Double only when live load justifies it; otherwise rehash at the
                // same capacity purely to purge accumulated tombstones.
                rehash(size * 4 > table.length ? table.length * 2 : table.length);
            }
            Entry[] t = table;
            int mask = t.length - 1;
            int index = indexFor(key, t.length);
            int firstTombstone = -1;
            while (true) {
                Entry e = t[index];
                if (e == null) {
                    if (firstTombstone >= 0) {
                        t[firstTombstone] = entry;
                    } else {
                        t[index] = entry;
                        used++;
                    }
                    size++;
                    return null;
                }
                if (e == TOMBSTONE) {
                    if (firstTombstone < 0) {
                        firstTombstone = index;
                    }
                } else if (e.patternId() == key) {
                    t[index] = entry;
                    return e;
                }
                index = (index + 1) & mask;
            }
        }

        Entry remove(int key) {
            Entry[] t = table;
            int mask = t.length - 1;
            int index = indexFor(key, t.length);
            for (Entry e = t[index]; e != null; e = t[index = (index + 1) & mask]) {
                if (e != TOMBSTONE && e.patternId() == key) {
                    t[index] = TOMBSTONE;
                    size--;
                    return e;
                }
            }
            return null;
        }

        void clear() {
            Arrays.fill(table, null);
            size = 0;
            used = 0;
        }

        int size() {
            return size;
        }

        int capacity() {
            return table.length;
        }

        private void rehash(int newCapacity) {
            Entry[] old = table;
            table = new Entry[newCapacity];
            size = 0;
            used = 0;
            for (Entry e : old) {
                if (e != null && e != TOMBSTONE) {
                    insertFresh(e);
                }
            }
        }

        /** Insert into a table known to have a free slot and no duplicate of this key. */
        private void insertFresh(Entry entry) {
            Entry[] t = table;
            int mask = t.length - 1;
            int index = indexFor(entry.patternId(), t.length);
            while (t[index] != null) {
                index = (index + 1) & mask;
            }
            t[index] = entry;
            size++;
            used++;
        }

        /** Bucket for a key at a given power-of-two capacity. Exposed for collision tests. */
        static int indexFor(int key, int capacity) {
            int h = key * 0x9E3779B9;
            return (h ^ (h >>> 16)) & (capacity - 1);
        }
    }
}
