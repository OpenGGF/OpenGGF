package com.openggf.level;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.game.GameServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;

import java.util.Arrays;
import java.util.List;

/**
 * Base class for all Level implementations, providing shared fields and
 * accessor methods.
 *
 * <p>Each game-specific subclass (Sonic1Level, Sonic2Level, Sonic3kLevel)
 * extends this class and adds its own loading logic and game-specific methods.
 */
@com.openggf.game.ModApi
public abstract class AbstractLevel implements Level {
    private com.openggf.level.objects.creation.CreationArt spriteArt;
    final com.openggf.level.objects.creation.CreationArt creationArt() {
        if (spriteArt == null) spriteArt = new com.openggf.level.objects.creation.CreationArt(creations);
        return spriteArt;
    }
    com.openggf.game.modzone.ModLevelSettings authoredSettings = com.openggf.game.modzone.ModLevelSettings.DEFAULT;
    com.openggf.level.objects.creation.LookSet looks = com.openggf.level.objects.creation.LookSet.EMPTY;
    private com.openggf.level.objects.creation.CreationLibrary creations = com.openggf.level.objects.creation.CreationLibrary.EMPTY;
    final com.openggf.level.objects.creation.CreationLibrary creations() { return creations; }
    private java.util.Map<String, com.openggf.level.objects.creation.CreationDefinition> creationsById = java.util.Map.of();
    final com.openggf.level.objects.creation.CreationDefinition creation(String id) { return creationsById.get(id); }
    private LevelLooks lookResources;
    final String stockLookSeats() { return lookResources == null ? "" : lookResources.stockSeats(); }
    final LevelLooks lookResources() {
        if (lookResources == null) lookResources = new LevelLooks();
        return lookResources;
    }
    final void releaseLooks() {
        if (lookResources != null) lookResources.release();
        lookResources = null;
    }
    final void releaseCreationArt() {
        if (spriteArt != null) spriteArt.release();
        spriteArt = null;
    }
    final void setCreations(com.openggf.level.objects.creation.CreationLibrary value) {
        if (creations != value) releaseCreationArt();
        creations = java.util.Objects.requireNonNull(value);
        creationsById = value.creations().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                com.openggf.level.objects.creation.CreationDefinition::id, java.util.function.Function.identity()));
    }


    protected static final int PALETTE_COUNT = 4;

    protected Palette[] palettes;
    protected Pattern[] patterns;
    protected Chunk[] chunks;
    protected Block[] blocks;
    protected SolidTile[] solidTiles;
    protected Map map;
    protected List<ObjectSpawn> objects;
    protected List<RingSpawn> rings;
    protected RingSpriteSheet ringSpriteSheet;
    protected final int zoneIndex;

    protected int patternCount;
    protected int chunkCount;
    protected int blockCount;
    protected int solidTileCount;
    protected int minX;
    protected int maxX;
    protected int minY;
    protected int maxY;

    /** Initial placement admission, independent of gameplay snapshot epochs. */
    @com.openggf.game.rewind.RewindTransient(reason = "Immutable load admission identity; placement lists belong to this decoded level lifetime")
    RegisteredLevelPlacements initialPlacementAuthority;

    // Snapshot epoch counter for copy-on-write tracking.
    // Incremented on each snapshot restore; used by Block/Chunk/Map to
    // detect when to clone internal arrays.
    private long snapshotEpoch = 0L;

    protected AbstractLevel(int zoneIndex) {
        this.zoneIndex = zoneIndex;
    }

    // ===== Level interface accessors =====

    @Override
    public int getPaletteCount() {
        return PALETTE_COUNT;
    }

    @Override
    public Palette getPalette(int index) {
        if (index >= PALETTE_COUNT) {
            throw new IllegalArgumentException("Invalid palette index: " + index);
        }
        return palettes[index];
    }

    @Override
    public void setPalette(int index, Palette palette) {
        if (index >= 0 && index < PALETTE_COUNT && palette != null) {
            palettes[index] = palette;
        }
    }

    @Override
    public int getPatternCount() {
        return patternCount;
    }

    @Override
    public Pattern getPattern(int index) {
        if (index >= patternCount) {
            throw new IllegalArgumentException("Invalid pattern index: " + index);
        }
        return patterns[index];
    }

    @Override
    public void ensurePatternCapacity(int minCount) {
        if (minCount <= patternCount) {
            return;
        }
        patterns = Arrays.copyOf(patterns, minCount);
        GraphicsManager graphicsMan = GameServices.graphics();
        boolean batch = PatternAtlasInternalAccess.beginEmbeddedBatch(graphicsMan);
        try {
            for (int i = patternCount; i < minCount; i++) {
                patterns[i] = new Pattern();
                if (graphicsMan.isGlInitialized()) {
                    graphicsMan.cachePatternTexture(patterns[i], i);
                }
            }
        } finally {
            if (batch) graphicsMan.endPatternAtlasBatch();
        }
        patternCount = minCount;
    }

    @Override
    public int getChunkCount() {
        return chunkCount;
    }

    @Override
    public Chunk getChunk(int index) {
        if (index >= chunkCount) {
            throw new IllegalArgumentException("Invalid chunk index: " + index);
        }
        return chunks[index];
    }

    @Override
    public int getBlockCount() {
        return blockCount;
    }

    @Override
    public Block getBlock(int index) {
        if (index >= blockCount) {
            throw new IllegalArgumentException("Invalid block index: " + index);
        }
        return blocks[index];
    }

    @Override
    public int getSolidTileCount() {
        return solidTileCount;
    }

    @Override
    public SolidTile getSolidTile(int index) {
        if (index >= solidTileCount) {
            throw new IllegalArgumentException("Invalid solid tile index: " + index);
        }
        return solidTiles[index];
    }

    @Override
    public Map getMap() {
        return map;
    }

    @Override
    public List<ObjectSpawn> getObjects() {
        return objects;
    }

    @Override
    public List<RingSpawn> getRings() {
        return rings;
    }

    /** Engine decoded admission publishes validated placement tables without replacing native geometry owners. */
    final void installDecodedPlacements(List<ObjectSpawn> objectSpawns,List<RingSpawn> ringSpawns) {
        List<ObjectSpawn> admittedObjects=List.copyOf(objectSpawns);
        List<RingSpawn> admittedRings=List.copyOf(ringSpawns);
        objects=admittedObjects;
        rings=admittedRings;
    }

    @Override
    public RingSpriteSheet getRingSpriteSheet() {
        return ringSpriteSheet;
    }

    @Override
    public int getMinX() {
        return minX;
    }

    @Override
    public int getMaxX() {
        return maxX;
    }

    @Override
    public int getMinY() {
        return minY;
    }

    @Override
    public int getMaxY() {
        return maxY;
    }

    @Override
    public int getZoneIndex() {
        return zoneIndex;
    }

    // ===== Snapshot epoch API =====

    /** Returns the current snapshot epoch for copy-on-write tracking. */
    public long currentEpoch() {
        return snapshotEpoch;
    }

    /** Increments the snapshot epoch. Called after restoring a snapshot. */
    public void bumpEpoch() {
        snapshotEpoch++;
    }

    /** Returns a reference to the live blocks array. */
    public Block[] blocksReference() {
        return blocks;
    }

    /** Returns a reference to the live chunks array. */
    public Chunk[] chunksReference() {
        return chunks;
    }

    /** Replaces the live blocks array (used by snapshot restore). */
    public void replaceBlocks(Block[] newBlocks) {
        this.blocks = newBlocks;
        this.blockCount = newBlocks.length;
    }

    /** Replaces the live chunks array (used by snapshot restore). */
    public void replaceChunks(Chunk[] newChunks) {
        this.chunks = newChunks;
        this.chunkCount = newChunks.length;
    }

}
