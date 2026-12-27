package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.internal.BackgroundLayoutWorkspace;
import com.openggf.game.internal.EncodedCollisionLayout;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.events.S3kSeamlessMutationExecutor;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.level.SolidProfileDecoder;
import com.openggf.level.*;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.resources.LevelResourcePlan;
import com.openggf.level.resources.ModLevelInputLimits;
import com.openggf.level.resources.ResourceLoader;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.game.modzone.ModPaletteClaim;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Level implementation for Sonic 3 &amp; Knuckles.
 *
 * <p>Key differences from Sonic 2:
 * <ul>
 *   <li>Patterns use Kosinski Moduled (KosM) compression</li>
 *   <li>Layout is uncompressed: 0x1000 bytes with 8-byte header</li>
 *   <li>Collision indices are noninterleaved (primary 0x600 + secondary 0x600)</li>
 *   <li>LevelLoadBlock entries are 24 bytes with embedded PLC and palette indices</li>
 * </ul>
 */
public class Sonic3kLevel extends AbstractLevel implements EncodedCollisionLayout, BackgroundLayoutWorkspace {
    private boolean nativeBackgroundLayoutWorkspace;
    S3kCollisionLayout collisionLayout;
    /** Immutable construction asset; MOVEA.W positive words address this current-ROM prefix. */
    private final byte[] collisionRomPrefix;
    private final CollisionIndexEncoding collisionIndexEncoding;
    private final boolean[] backgroundCollisionRows = new boolean[Sonic3kConstants.MAP_HEIGHT];
    private static final Logger LOG = Logger.getLogger(Sonic3kLevel.class.getName());

    private static final int BLOCK_GRID_SIDE = 8;

    // Validation may allocate decoded placeholders without writing Block_table.
    // Keep that distinction in the existing COW geometry objects: rewind restores
    // those same objects, without adding state to the public LevelSnapshot.
    private static final class UnwrittenPatternChunk extends Chunk { }
    private final java.util.Map<int[][], java.util.BitSet> snapshotUnwrittenPatterns =
            new java.util.WeakHashMap<>();
    private static final int NATIVE_BLOCK_TABLE_BYTES = 0x1800;

    /** Immutable, sparse native pattern bytes; null entries have no known writer. */
    static final class ResidentChunkPatterns {
        static final ResidentChunkPatterns EMPTY = new ResidentChunkPatterns(new byte[0][]);
        private final byte[][] entries;

        private ResidentChunkPatterns(byte[][] entries) {
            this.entries = new byte[entries.length][];
            for (int i = 0; i < entries.length; i++) {
                this.entries[i] = entries[i] == null ? null : entries[i].clone();
            }
        }

        int extent() { return entries.length; }

        byte[] entry(int index) {
            return index < entries.length && entries[index] != null ? entries[index].clone() : null;
        }
    }

    synchronized ResidentChunkPatterns residentChunkPatterns() {
        return residentChunkPatterns(0);
    }

    private synchronized ResidentChunkPatterns residentChunkPatterns(int start) {
        int limit = Math.min(chunkCount, NATIVE_BLOCK_TABLE_BYTES / Chunk.CHUNK_SIZE_IN_ROM);
        int knownEnd = 0;
        for (int i = start; i < limit; i++) {
            if (!(chunks[i] instanceof UnwrittenPatternChunk)) knownEnd = i + 1;
        }
        byte[][] entries = new byte[knownEnd][];
        for (int i = start; i < knownEnd; i++) {
            if (chunks[i] instanceof UnwrittenPatternChunk) continue;
            byte[] bytes = new byte[Chunk.CHUNK_SIZE_IN_ROM];
            int[] state = chunks[i].saveState();
            for (int word = 0; word < 4; word++) {
                bytes[word * 2] = (byte) (state[word] >>> 8);
                bytes[word * 2 + 1] = (byte) state[word];
            }
            entries[i] = bytes;
        }
        return new ResidentChunkPatterns(entries);
    }

    private byte[] primaryCollisionIndexTable = new byte[0];
    private byte[] secondaryCollisionIndexTable = new byte[0];
    private final Integer minXOverride;
    private final S3kZoneSet objectZoneSet;
    private final boolean stockRomZoneIdentity;
    private final List<ModPaletteClaim> customZonePaletteClaims;
    /**
     * False for a level built off the frame thread ahead of its install: the
     * constructor then skips palette/pattern publication and the installer
     * calls {@link #publishGraphics} on the frame thread instead.
     */
    private final boolean publishGraphicsOnLoad;
    /** Level-art sheets built alongside a prepared load, consumed once by the art provider. */
    private Sonic3kObjectArtProvider.PreparedLevelArt preparedLevelArt;
    private Sonic3kObjectArtProvider.PreparedStandaloneArt preparedStandaloneArt;
    private int fgLayoutWidthBlocks = Sonic3kConstants.MAP_WIDTH;
    private int fgLayoutHeightBlocks = Sonic3kConstants.MAP_HEIGHT;
    private int bgLayoutWidthBlocks = Sonic3kConstants.MAP_WIDTH;
    private int bgLayoutHeightBlocks = Sonic3kConstants.MAP_HEIGHT;
    private final List<Integer> patternLoadCueSchedule;
    private final TerrainArtSources terrainArtSources;

    private enum TerrainMaterializationState { COMPLETE, PENDING, MATERIALIZING, FAILED }
    private TerrainMaterializationState terrainMaterializationState = TerrainMaterializationState.COMPLETE;
    private DeferredTerrain deferredTerrain;

    /** Already-resolved cartridge inputs; no live saved-entry flags are consulted at resume. */
    private record DeferredTerrain(RomByteReader rom, LevelResourcePlan plan,
            int primaryCollisionAddress, int secondaryCollisionAddress, boolean interleavedCollision,
            int layoutAddress, byte[] retainedBlocks, ResidentChunkPatterns retainedChunks) {
        private DeferredTerrain {
            retainedBlocks = retainedBlocks.clone();
        }
    }

    /** ROM LoadLevelLoadBlock selection retained with the loaded level, including rewind. */
    record TerrainArtSources(int primary, int secondary) { }

    TerrainArtSources terrainArtSources() {
        return java.util.Objects.requireNonNull(terrainArtSources,
                "Loaded S3K level has no ROM terrain art selection");
    }

    /** Explicit cartridge-owned solid-profile tables; no global constants are changed. */
    public enum CollisionIndexEncoding { BYTE_AT_STRIDE_2, UNSIGNED_WORD }

    public record CollisionProfile(int heightsAddress, int widthsAddress, int anglesAddress,
            int solidProfileCount, CollisionIndexEncoding indexEncoding) {
        public CollisionProfile(int heightsAddress, int widthsAddress, int anglesAddress) {
            this(heightsAddress, widthsAddress, anglesAddress,
                    (Sonic3kConstants.SOLID_TILE_MAP_SIZE + 1) / SolidTile.TILE_SIZE_IN_ROM,
                    CollisionIndexEncoding.BYTE_AT_STRIDE_2);
        }
        public CollisionProfile {
            if (heightsAddress < 0 || widthsAddress < 0 || anglesAddress < 0)
                throw new IllegalArgumentException("Negative collision table address");
            if (solidProfileCount < 1 || solidProfileCount > 0x10000)
                throw new IllegalArgumentException("Collision profile count must fit unsigned word indices");
            java.util.Objects.requireNonNull(indexEncoding, "indexEncoding");
        }
        private static CollisionProfile lockedOn() {
            return new CollisionProfile(Sonic3kConstants.SOLID_TILE_VERTICAL_MAP_ADDR,
                    Sonic3kConstants.SOLID_TILE_HORIZONTAL_MAP_ADDR, Sonic3kConstants.SOLID_TILE_ANGLE_ADDR);
        }
        public void validate(Rom rom) throws IOException {
            long size = rom.getSize();
            long bytes = (long) solidProfileCount * SolidTile.TILE_SIZE_IN_ROM;
            if ((long) heightsAddress + bytes > size
                    || (long) widthsAddress + bytes > size
                    || (long) anglesAddress + solidProfileCount > size)
                throw new IOException("Collision profile exceeds the supplied cartridge");
        }
    }

    private static CollisionProfile validatedCollisionProfile(Rom rom, CollisionProfile profile) throws IOException {
        java.util.Objects.requireNonNull(profile, "collisionProfile").validate(rom);
        return profile;
    }

    /** ROM-backed alternative cartridge assembly, retaining the ordinary decode pipeline. */
    public Sonic3kLevel(CollisionProfile collisionProfile, Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet, publishGraphicsOnLoad,
                null, new byte[0], new byte[0], ResidentChunkPatterns.EMPTY,
                validatedCollisionProfile(rom, collisionProfile));
    }

    /**
     * Creates an S3K level using a LevelResourcePlan for resource loading.
     *
     * @param rom                    The ROM to load from
     * @param zoneIndex              ROM zone ID (0=AIZ, 1=HCZ, etc.)
     * @param resourcePlan           Resource plan for patterns/blocks/chunks
     * @param primaryCollisionAddr   ROM address of primary collision index data
     * @param secondaryCollisionAddr ROM address of secondary collision index data
     * @param interleavedCollision   true if collision data is interleaved (SK zones),
     *                               false if non-interleaved (S3K zones: primary 0x600 + secondary 0x600)
     * @param layoutAddr             ROM address of uncompressed layout data (0x1000 bytes)
     * @param levelBoundariesAddr    ROM address of level boundaries (8 bytes)
     * @param characterPaletteAddr   ROM address of character palette
     * @param levelPaletteAddr       ROM address of level palette data
     * @param minXOverride           Optional override for loaded minX boundary
     * @param objects                Object spawn list for this zone/act
     * @param rings                  Ring spawn list for this zone/act
     * @param ringSpriteSheet        Ring art and frame mappings
     */
    public Sonic3kLevel(Rom rom,
                        int zoneIndex,
                        LevelResourcePlan resourcePlan,
                        int primaryCollisionAddr,
                        int secondaryCollisionAddr,
                        boolean interleavedCollision,
                        int layoutAddr,
                        int levelBoundariesAddr,
                        int characterPaletteAddr,
                        int levelPaletteAddr,
                        Integer minXOverride,
                        List<ObjectSpawn> objects,
                        List<RingSpawn> rings,
                        RingSpriteSheet ringSpriteSheet) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr,
                characterPaletteAddr, levelPaletteAddr, minXOverride,
                objects, rings, ringSpriteSheet, true);
    }

    /**
     * As the main constructor, with {@code publishGraphicsOnLoad} false when the
     * level is being built off the frame thread (see
     * {@link com.openggf.level.resources.PreparableLevelLoader}); the installer
     * then publishes palettes and patterns through {@link #publishGraphics}.
     */
    public Sonic3kLevel(Rom rom,
                        int zoneIndex,
                        LevelResourcePlan resourcePlan,
                        int primaryCollisionAddr,
                        int secondaryCollisionAddr,
                        boolean interleavedCollision,
                        int layoutAddr,
                        int levelBoundariesAddr,
                        int characterPaletteAddr,
                        int levelPaletteAddr,
                        Integer minXOverride,
                        List<ObjectSpawn> objects,
                        List<RingSpawn> rings,
                        RingSpriteSheet ringSpriteSheet,
                        boolean publishGraphicsOnLoad) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr,
                characterPaletteAddr, levelPaletteAddr, minXOverride, objects, rings,
                ringSpriteSheet, publishGraphicsOnLoad, null);
    }

    Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet,
            boolean publishGraphicsOnLoad, TerrainArtSources terrainArtSources) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr, interleavedCollision,
                layoutAddr, levelBoundariesAddr, characterPaletteAddr, levelPaletteAddr, minXOverride,
                objects, rings, ringSpriteSheet, publishGraphicsOnLoad, terrainArtSources, new byte[0]);
    }

    Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet,
                publishGraphicsOnLoad, terrainArtSources, retainedPatterns, new byte[0]);
    }

    Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns, byte[] retainedBlocks) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet, publishGraphicsOnLoad,
                terrainArtSources, retainedPatterns, retainedBlocks, ResidentChunkPatterns.EMPTY);
    }

    Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns, byte[] retainedBlocks,
            ResidentChunkPatterns retainedChunks) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet, publishGraphicsOnLoad,
                terrainArtSources, retainedPatterns, retainedBlocks, retainedChunks, CollisionProfile.lockedOn());
    }

    enum TerrainBuild { FULL, NATIVE_DEFERRED, TRANSITION_PREFIX }

    /** Builds a complete level, native load prefix, or immutable seamless transition prefix. */
    Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns, byte[] retainedBlocks,
            ResidentChunkPatterns retainedChunks, TerrainBuild terrainBuild) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet, publishGraphicsOnLoad,
                terrainArtSources, retainedPatterns, retainedBlocks, retainedChunks,
                CollisionProfile.lockedOn(), terrainBuild);
    }

    private Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns, byte[] retainedBlocks,
            ResidentChunkPatterns retainedChunks, CollisionProfile collisionProfile) throws IOException {
        this(rom, zoneIndex, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision, layoutAddr, levelBoundariesAddr, characterPaletteAddr,
                levelPaletteAddr, minXOverride, objects, rings, ringSpriteSheet, publishGraphicsOnLoad,
                terrainArtSources, retainedPatterns, retainedBlocks, retainedChunks, collisionProfile, TerrainBuild.FULL);
    }

    private Sonic3kLevel(Rom rom, int zoneIndex, LevelResourcePlan resourcePlan,
            int primaryCollisionAddr, int secondaryCollisionAddr, boolean interleavedCollision,
            int layoutAddr, int levelBoundariesAddr, int characterPaletteAddr,
            int levelPaletteAddr, Integer minXOverride, List<ObjectSpawn> objects,
            List<RingSpawn> rings, RingSpriteSheet ringSpriteSheet, boolean publishGraphicsOnLoad,
            TerrainArtSources terrainArtSources, byte[] retainedPatterns, byte[] retainedBlocks,
            ResidentChunkPatterns retainedChunks, CollisionProfile collisionProfile,
            TerrainBuild terrainBuild) throws IOException {
        super(zoneIndex);
        collisionRomPrefix = rom.readBytes(0, 0x8000);
        collisionIndexEncoding = collisionProfile.indexEncoding();
        this.terrainArtSources = terrainArtSources;
        this.publishGraphicsOnLoad = publishGraphicsOnLoad;
        this.objects = objects != null ? objects : Collections.emptyList();
        this.rings = rings != null ? rings : Collections.emptyList();
        this.ringSpriteSheet = ringSpriteSheet;
        this.minXOverride = minXOverride;
        this.objectZoneSet = S3kZoneSet.forZone(zoneIndex);
        this.stockRomZoneIdentity = true;
        customZonePaletteClaims = List.of();
        this.patternLoadCueSchedule = resourcePlan.getPatternLoadCueSchedule();

        loadPalettes(rom, characterPaletteAddr, levelPaletteAddr);
        loadPatternsWithPlan(rom, resourcePlan, retainedPatterns);
        loadSolidTiles(rom, collisionProfile);
        if (terrainBuild == TerrainBuild.NATIVE_DEFERRED) {
            // Retain the immutable logical cartridge, never a file-owned Rom scope.
            // Decoding (including cache lookups) remains behind the explicit resume.
            deferredTerrain = new DeferredTerrain(RomByteReader.fromRom(rom), resourcePlan,
                    primaryCollisionAddr, secondaryCollisionAddr, interleavedCollision,
                    layoutAddr, retainedBlocks, Objects.requireNonNull(retainedChunks));
            terrainMaterializationState = TerrainMaterializationState.PENDING;
            chunks = new Chunk[0];
            blocks = new Block[0];
            loadBoundaries(rom, levelBoundariesAddr);
        } else {
            loadTerrain(rom, resourcePlan, primaryCollisionAddr, secondaryCollisionAddr,
                    interleavedCollision, layoutAddr, retainedBlocks, retainedChunks);
            loadBoundaries(rom, levelBoundariesAddr);
            if (terrainBuild == TerrainBuild.FULL) {
                validateResourceReferences();
            }
        }
    }

    /**
     * Completes the destination banks with the predecessor's words beyond the
     * destination writes. The predecessor can change while preparation runs.
     */
    void finishPreparedTransitionTerrain(Sonic3kLevel predecessor) {
        if (predecessor != null) {
            if (chunkCount < predecessor.chunkCount) {
                retainUnwrittenChunkPatterns(predecessor.residentChunkPatterns(chunkCount));
            }
            int writtenBlocks = blockCount;
            if (writtenBlocks < predecessor.blockCount) {
                if (predecessor.blockCount * 128 > 0x8000) {
                    throw new IllegalStateException("Native 128x128 resident extent exceeded");
                }
                ensureBlockCapacity(predecessor.blockCount);
                for (int i = writtenBlocks; i < blockCount; i++) {
                    blocks[i].restoreState(predecessor.blocks[i].saveState());
                }
            }
        }
        validateResourceReferences();
    }

    /** True until terrain was successfully decoded and validated, including a terminal failure. */
    public synchronized boolean hasPendingTerrainMaterialization() {
        return terrainMaterializationState != TerrainMaterializationState.COMPLETE;
    }

    /**
     * Runs the selected terrain decode once, after the caller's native terrain-ready gate.
     * Repeated successful calls are inert. A failed decode is terminal: discard this level.
     */
    public synchronized void materializeTerrain() throws IOException {
        if (terrainMaterializationState == TerrainMaterializationState.COMPLETE) {
            return;
        }
        if (terrainMaterializationState != TerrainMaterializationState.PENDING) {
            throw new IllegalStateException("S3K terrain materialization cannot resume from "
                    + terrainMaterializationState);
        }
        terrainMaterializationState = TerrainMaterializationState.MATERIALIZING;
        DeferredTerrain input = deferredTerrain;
        try (Rom terrainRom = Rom.fromReader(input.rom(), "Deferred S3K terrain")) {
            loadTerrain(terrainRom, input.plan(), input.primaryCollisionAddress(),
                    input.secondaryCollisionAddress(), input.interleavedCollision(),
                    input.layoutAddress(), input.retainedBlocks(), input.retainedChunks());
            validateResourceReferences();
        } catch (IOException | RuntimeException | Error failure) {
            // Do not expose a partly decoded terrain or let a retry reuse its writes.
            chunks = new Chunk[0];
            blocks = new Block[0];
            chunkCount = 0;
            blockCount = 0;
            map = null;
            collisionLayout = null;
            primaryCollisionIndexTable = new byte[0];
            secondaryCollisionIndexTable = new byte[0];
            Arrays.fill(backgroundCollisionRows, false);
            fgLayoutWidthBlocks = Sonic3kConstants.MAP_WIDTH;
            fgLayoutHeightBlocks = Sonic3kConstants.MAP_HEIGHT;
            bgLayoutWidthBlocks = Sonic3kConstants.MAP_WIDTH;
            bgLayoutHeightBlocks = Sonic3kConstants.MAP_HEIGHT;
            terrainMaterializationState = TerrainMaterializationState.FAILED;
            throw failure;
        } finally {
            deferredTerrain = null;
        }
        terrainMaterializationState = TerrainMaterializationState.COMPLETE;
    }

    private void loadTerrain(Rom rom, LevelResourcePlan plan, int primaryCollisionAddr,
            int secondaryCollisionAddr, boolean interleavedCollision, int layoutAddr,
            byte[] retainedBlocks, ResidentChunkPatterns retainedChunks) throws IOException {
        loadChunksWithCollision(rom, plan, primaryCollisionAddr, secondaryCollisionAddr,
                interleavedCollision);
        retainUnwrittenChunkPatterns(retainedChunks);
        loadBlocksWithPlan(rom, plan, retainedBlocks);
        loadMap(rom, layoutAddr);
    }

    /** Starts construction from already bounded, validated S3K v2 export payloads. */
    public static InMemoryBuilder inMemoryBuilder(int zoneIndex,
                                                   byte[] patterns,
                                                   byte[] chunks,
                                                   byte[] blocks) {
        return new InMemoryBuilder(zoneIndex, patterns, chunks, blocks);
    }

    private Sonic3kLevel(InMemoryBuilder source) {
        super(source.zoneIndex);
        collisionRomPrefix = new byte[0];
        collisionIndexEncoding = CollisionIndexEncoding.BYTE_AT_STRIDE_2;
        minXOverride = null;
        source.requireComplete();
        source.validateResourceReferences();
        objectZoneSet = source.objectZoneSet;
        stockRomZoneIdentity = false;
        publishGraphicsOnLoad = false;
        patternLoadCueSchedule = List.of();
        terrainArtSources = null;

        decodePatterns(source.patternBytes, null);
        decodeSolidProfiles(source.solidHeights, source.solidWidths, source.solidAngles);
        decodeChunks(source.chunkBytes, source.primaryCollisionIndices, source.secondaryCollisionIndices);
        decodeBlocks(source.blockBytes);
        decodeInMemoryMap(source.mapWidth, source.mapHeight, source.foregroundMap, source.backgroundMap);
        customZonePaletteClaims = source.paletteClaims;
        palettes = composeInMemoryPalettes(source.characterPalette, customZonePaletteClaims);
        objects = source.objectSpawns;
        rings = source.ringSpawns;
        ringSpriteSheet = source.ringSpriteSheet;
        minX = source.minX;
        maxX = source.maxX;
        minY = source.minY;
        maxY = source.maxY;

        primaryCollisionIndexTable = strideCollisionTable(source.primaryCollisionIndices);
        secondaryCollisionIndexTable = strideCollisionTable(source.secondaryCollisionIndices);
        validateResourceReferences();
    }

    /** Returns the explicit S3K object pointer-table family for this level. */
    public S3kZoneSet getObjectZoneSet() {
        return objectZoneSet;
    }

    /** Whether {@link #getZoneIndex()} is an actual S3K ROM zone id rather than a synthetic index. */
    public boolean hasStockRomZoneIdentity() {
        return stockRomZoneIdentity;
    }

    /** Immutable claims from the loaded payload, including runtime-generated replacements. */
    List<ModPaletteClaim> customZonePaletteClaims() {
        return customZonePaletteClaims;
    }

    /** Post-load ROM event scripts require an installed native ROM zone identity. */
    static boolean currentLevelHasStockRomZoneIdentity() {
        var manager = GameServices.levelOrNull();
        return manager != null && manager.getCurrentLevel() instanceof Sonic3kLevel loaded
                && loaded.hasStockRomZoneIdentity();
    }

    /** Strict builder for the prepared format-v2 S3K level payload. */
    public static final class InMemoryBuilder {
        private final int zoneIndex;
        private final byte[] patternBytes;
        private final byte[] chunkBytes;
        private final byte[] blockBytes;
        private int mapWidth;
        private int mapHeight;
        private byte[] foregroundMap;
        private byte[] backgroundMap;
        private Palette characterPalette;
        private List<ModPaletteClaim> paletteClaims;
        private byte[] solidHeights;
        private byte[] solidWidths;
        private byte[] solidAngles;
        private int[] primaryCollisionIndices;
        private int[] secondaryCollisionIndices;
        private int minX;
        private int maxX;
        private int minY;
        private int maxY;
        private boolean boundariesSet;
        private S3kZoneSet objectZoneSet;
        private List<ObjectSpawn> objectSpawns;
        private List<RingSpawn> ringSpawns;
        private RingSpriteSheet ringSpriteSheet;

        private InMemoryBuilder(int zoneIndex, byte[] patterns, byte[] chunks, byte[] blocks) {
            if (zoneIndex < 0) {
                throw new IllegalArgumentException("Zone index must not be negative");
            }
            this.zoneIndex = zoneIndex;
            patternBytes = exactPreparedRecords(patterns, Pattern.PATTERN_SIZE_IN_ROM,
                    2048, "pattern");
            chunkBytes = exactPreparedRecords(chunks, Chunk.CHUNK_SIZE_IN_ROM,
                    1024, "chunk");
            blockBytes = exactPreparedRecords(blocks, LevelConstants.BLOCK_SIZE_IN_ROM,
                    256, "8x8 block");
        }

        public InMemoryBuilder layout(int width, int height, byte[] foreground, byte[] background) {
            int cells = checkedMapCells(width, height);
            requireExactLength(foreground, cells, "Foreground map");
            if (background != null) {
                requireExactLength(background, cells, "Background map");
            }
            mapWidth = width;
            mapHeight = height;
            foregroundMap = foreground.clone();
            backgroundMap = background == null ? new byte[cells] : background.clone();
            return this;
        }

        public InMemoryBuilder characterPalette(Palette palette) {
            characterPalette = Objects.requireNonNull(palette, "palette");
            return this;
        }

        public InMemoryBuilder paletteClaims(List<ModPaletteClaim> claims) {
            Objects.requireNonNull(claims, "claims");
            Set<Integer> cells = new HashSet<>();
            for (ModPaletteClaim claim : claims) {
                Objects.requireNonNull(claim, "claim");
                int cell = claim.line() * Palette.PALETTE_SIZE + claim.color();
                if (!cells.add(cell)) {
                    throw new IllegalArgumentException("Duplicate creator palette claim for line "
                            + claim.line() + ", color " + claim.color());
                }
            }
            paletteClaims = List.copyOf(claims);
            return this;
        }

        public InMemoryBuilder solidProfiles(byte[] heights, byte[] widths, byte[] angles) {
            Objects.requireNonNull(heights, "heights");
            Objects.requireNonNull(widths, "widths");
            Objects.requireNonNull(angles, "angles");
            if (heights.length == 0 || heights.length % SolidTile.TILE_SIZE_IN_ROM != 0) {
                throw new IllegalArgumentException(
                        "Solid heights require one exact 16-byte record per profile");
            }
            if (widths.length != heights.length) {
                throw new IllegalArgumentException("Solid width and height profile counts must match");
            }
            int count = heights.length / SolidTile.TILE_SIZE_IN_ROM;
            if (count > 256 || angles.length != count) {
                throw new IllegalArgumentException("Solid angles must match the 1..256 profile count");
            }
            solidHeights = heights.clone();
            solidWidths = widths.clone();
            solidAngles = angles.clone();
            return this;
        }

        public InMemoryBuilder collisionIndices(int[] primary, int[] secondary) {
            validateUnsigned16(primary, "Primary collision indices");
            validateUnsigned16(secondary, "Secondary collision indices");
            primaryCollisionIndices = primary.clone();
            secondaryCollisionIndices = secondary.clone();
            return this;
        }

        public InMemoryBuilder boundaries(int minX, int maxX, int minY, int maxY) {
            if (minX < 0 || maxX > 0xFFFF || minX > maxX) {
                throw new IllegalArgumentException(
                        "Horizontal boundaries must be ordered unsigned 16-bit values");
            }
            if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || minY > maxY) {
                throw new IllegalArgumentException(
                        "Vertical boundaries must be ordered signed 16-bit values");
            }
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            boundariesSet = true;
            return this;
        }

        public InMemoryBuilder objectZoneSet(S3kZoneSet zoneSet) {
            objectZoneSet = Objects.requireNonNull(zoneSet, "zoneSet");
            return this;
        }

        public InMemoryBuilder spawns(List<ObjectSpawn> objects, List<RingSpawn> rings,
                                      RingSpriteSheet ringSheet) {
            Objects.requireNonNull(objects, "objects");
            Objects.requireNonNull(rings, "rings");
            ModLevelInputLimits limits = ModLevelInputLimits.production();
            if (objects.size() > limits.maxLevelObjects()) {
                throw new IllegalArgumentException("Object count exceeds production mod limit "
                        + limits.maxLevelObjects());
            }
            if (rings.size() > limits.maxLevelRings()) {
                throw new IllegalArgumentException("Ring count exceeds production mod limit "
                        + limits.maxLevelRings());
            }
            objectSpawns = List.copyOf(objects);
            ringSpawns = List.copyOf(rings);
            ringSpriteSheet = Objects.requireNonNull(ringSheet, "ringSheet");
            return this;
        }

        public Sonic3kLevel build() {
            return new Sonic3kLevel(this);
        }

        private void requireComplete() {
            if (foregroundMap == null || characterPalette == null || paletteClaims == null
                    || solidHeights == null || primaryCollisionIndices == null
                    || !boundariesSet || objectZoneSet == null || objectSpawns == null) {
                throw new IllegalStateException("In-memory S3K level builder is incomplete");
            }
        }

        private void validateResourceReferences() {
            int patternCount = patternBytes.length / Pattern.PATTERN_SIZE_IN_ROM;
            int chunkCount = chunkBytes.length / Chunk.CHUNK_SIZE_IN_ROM;
            int blockCount = blockBytes.length / LevelConstants.BLOCK_SIZE_IN_ROM;
            for (int offset = 0; offset < chunkBytes.length; offset += Short.BYTES) {
                int pattern = unsigned16(chunkBytes, offset) & 0x7FF;
                if (pattern >= patternCount) {
                    throw new IllegalArgumentException(
                            "Chunk descriptor references missing pattern " + pattern);
                }
            }
            for (int offset = 0; offset < blockBytes.length; offset += Short.BYTES) {
                int chunk = unsigned16(blockBytes, offset) & 0x3FF;
                if (chunk >= chunkCount) {
                    int block = offset / LevelConstants.BLOCK_SIZE_IN_ROM;
                    throw new IllegalArgumentException(
                            "Block " + block + " references missing chunk " + chunk);
                }
            }
            validateCollisionReferences(primaryCollisionIndices, chunkCount,
                    solidAngles.length, "primary");
            validateCollisionReferences(secondaryCollisionIndices, chunkCount,
                    solidAngles.length, "secondary");
            validateMapReferences(foregroundMap, blockCount, "foreground");
            validateMapReferences(backgroundMap, blockCount, "background");
        }

        private static byte[] exactPreparedRecords(byte[] data, int recordSize,
                                                   int maximum, String label) {
            Objects.requireNonNull(data, label);
            if (data.length == 0 || data.length % recordSize != 0) {
                throw new IllegalArgumentException("S3K v2 " + label
                        + " data must contain exact " + recordSize + "-byte records");
            }
            if (data.length / recordSize > maximum) {
                throw new IllegalArgumentException("S3K v2 " + label
                        + " count exceeds " + maximum);
            }
            return data.clone();
        }

        private static int checkedMapCells(int width, int height) {
            ModLevelInputLimits limits = ModLevelInputLimits.production();
            if (width <= 0 || width > limits.maxMapWidth()) {
                throw new IllegalArgumentException("Map width must be in 1.." + limits.maxMapWidth());
            }
            if (height <= 0 || height > limits.maxMapHeight()) {
                throw new IllegalArgumentException("Map height must be in 1.." + limits.maxMapHeight());
            }
            long cells = (long) width * height;
            if (cells > limits.maxMapCells()) {
                throw new IllegalArgumentException("Map cell count exceeds production mod limit "
                        + limits.maxMapCells());
            }
            return (int) cells;
        }

        private static void requireExactLength(byte[] data, int expected, String label) {
            Objects.requireNonNull(data, label);
            if (data.length != expected) {
                throw new IllegalArgumentException(label + " must contain exactly "
                        + expected + " bytes");
            }
        }

        private static void validateUnsigned16(int[] values, String label) {
            Objects.requireNonNull(values, label);
            for (int value : values) {
                if (value < 0 || value > 0xFFFF) {
                    throw new IllegalArgumentException(label
                            + " contain a value outside unsigned 16-bit range");
                }
            }
        }

        private static void validateCollisionReferences(int[] values, int chunkCount,
                                                        int solidCount, String label) {
            if (values.length != chunkCount) {
                throw new IllegalArgumentException(label
                        + " collision count must exactly match chunk count " + chunkCount);
            }
            for (int value : values) {
                if (value >= solidCount) {
                    throw new IllegalArgumentException(label + " collision index " + value
                            + " exceeds solid profile count " + solidCount);
                }
            }
        }

        private static void validateMapReferences(byte[] values, int blockCount, String label) {
            for (byte value : values) {
                int block = Byte.toUnsignedInt(value);
                if (block >= blockCount) {
                    throw new IllegalArgumentException(label
                            + " map references missing block " + block);
                }
            }
        }

        private static int unsigned16(byte[] data, int offset) {
            return (Byte.toUnsignedInt(data[offset]) << 8)
                    | Byte.toUnsignedInt(data[offset + 1]);
        }
    }

    /**
     * Publishes this level's palettes and patterns to the graphics manager,
     * exactly as the constructor does when {@code publishGraphicsOnLoad} is
     * true, but with the pattern uploads batched into one atlas upload.
     * No-op without an initialised GL context, matching the constructor.
     */
    public synchronized void publishGraphics(GraphicsManager graphics) {
        if (graphics == null || !graphics.isGlInitialized()) {
            return;
        }
        publishPalettes(graphics);
        graphics.beginPatternAtlasBatch();
        try {
            for (int i = 0; i < patternCount; i++) {
                if (patterns[i] != null) {
                    graphics.cachePatternTexture(patterns[i], i);
                }
            }
        } finally {
            graphics.endPatternAtlasBatch();
        }
    }

    /** Attaches level-art sheets built alongside a prepared load. */
    public void attachPreparedLevelArt(Sonic3kObjectArtProvider.PreparedLevelArt art) {
        this.preparedLevelArt = art;
    }

    boolean hasPreparedLevelArt() {
        return preparedLevelArt != null;
    }

    /** Removes and returns prepared level-art sheets, or {@code null} when none were attached. */
    public Sonic3kObjectArtProvider.PreparedLevelArt takePreparedLevelArt() {
        Sonic3kObjectArtProvider.PreparedLevelArt art = preparedLevelArt;
        preparedLevelArt = null;
        return art;
    }

    /** Attaches standalone object/boss art sheets built alongside a prepared load. */
    public void attachPreparedStandaloneArt(Sonic3kObjectArtProvider.PreparedStandaloneArt art) {
        this.preparedStandaloneArt = art;
    }

    boolean hasPreparedStandaloneArt() {
        return preparedStandaloneArt != null;
    }

    /** Removes and returns prepared standalone art sheets, or {@code null} when none were attached. */
    public Sonic3kObjectArtProvider.PreparedStandaloneArt takePreparedStandaloneArt() {
        Sonic3kObjectArtProvider.PreparedStandaloneArt art = preparedStandaloneArt;
        preparedStandaloneArt = null;
        return art;
    }

    // ===== Level interface overrides =====

    @Override
    public synchronized void ensurePatternCapacity(int minCount) {
        super.ensurePatternCapacity(minCount);
    }

    /** Puts the first picture of each script into this level's own tiles, without touching the live graphics. */
    void primeDetachedAnimation(List<com.openggf.level.animation.AniPlcScriptState> scripts) {
        int required = patternCount;
        for (var script : scripts) required = Math.max(required, script.requiredPatternCount());
        int loaded = patternCount;
        patterns = Arrays.copyOf(patterns, required);
        for (int i = loaded; i < required; i++) patterns[i] = new Pattern();
        patternCount = required;
        for (var script : scripts) script.primeInto(patterns);
    }

    /** Immutable production provenance for the PLCs applied to this level image. */
    public List<Integer> getPatternLoadCueSchedule() {
        return patternLoadCueSchedule;
    }

    @Override
    public int getLayerWidthBlocks(int layer) {
        return layer == 1 ? bgLayoutWidthBlocks : fgLayoutWidthBlocks;
    }

    @Override
    public int getLayerHeightBlocks(int layer) {
        return layer == 1 ? bgLayoutHeightBlocks : fgLayoutHeightBlocks;
    }

    @Override
    public boolean hasBackgroundCollisionRowAt(int y) {
        // Find_Tile_BG masks an already-shifted word row. ScreenInit pairs
        // the normal $FFFF/$7C and looping $7FF/$3C registers. Rows whose interleaved BG pointer word is zero
        // have no layout source and must not wrap through the declared visual
        // BG height.
        int row = (((y & 0xFFFF) >>> 5) & ((collisionScreenYWrapValue() >>> 5) & 0x7C)) >>> 2;
        return backgroundCollisionRows[row];
    }

    // ===== Loading methods =====

    private void loadPalettes(Rom rom, int characterPaletteAddr, int levelPaletteAddr) throws IOException {
        palettes = new Palette[PALETTE_COUNT];
        GraphicsManager graphicsMan = publishGraphicsOnLoad ? GameServices.graphics() : null;

        // Palette 0: character palette (Sonic)
        palettes[0] = new Palette();
        if (characterPaletteAddr > 0) {
            byte[] charPalData = rom.readBytes(characterPaletteAddr, Palette.PALETTE_SIZE_IN_ROM);
            palettes[0].fromSegaFormat(charPalData);
        }

        // Palettes 1-3: level palettes
        // S3K level palettes are 3 palette lines (48 bytes = 3 * 16 colors * 2 bytes)
        if (levelPaletteAddr > 0) {
            int palSize = 3 * Palette.PALETTE_SIZE_IN_ROM;
            byte[] levelPalData = rom.readBytes(levelPaletteAddr, palSize);
            for (int i = 0; i < 3; i++) {
                palettes[i + 1] = new Palette();
                int start = i * Palette.PALETTE_SIZE_IN_ROM;
                int end = start + Palette.PALETTE_SIZE_IN_ROM;
                if (end <= levelPalData.length) {
                    palettes[i + 1].fromSegaFormat(Arrays.copyOfRange(levelPalData, start, end));
                }
            }
        } else {
            for (int i = 1; i < PALETTE_COUNT; i++) {
                palettes[i] = new Palette();
            }
        }

        if (publishGraphicsOnLoad && graphicsMan.isGlInitialized()) {
            publishPalettes(graphicsMan);
        }
    }

    private void publishPalettes(GraphicsManager graphics) {
        // loc_4FD62 (sonic3k.asm:104776-104797) loads PalID_AIZFire and patches
        // its six flame colours before VInt_8_NoFlash (sonic3k.asm:748-752)
        // displays them. Queue both writes for the same picture during this reload.
        var manager = GameServices.levelOrNull();
        var request = manager == null ? null : manager.getExecutingSeamlessTransitionRequest();
        boolean fireReload = request != null
                && S3kSeamlessMutationExecutor.MUTATION_AIZ1_POST_RELOAD_ACT2.equals(request.mutationKey());
        for (int i = 0; i < palettes.length; i++) {
            if (fireReload) {
                PaletteUploadPresentation.cacheLevelPalette(graphics, palettes[i], i);
            } else {
                graphics.cachePaletteTexture(palettes[i], i);
            }
        }
    }

    private void loadPatternsWithPlan(Rom rom, LevelResourcePlan plan, byte[] retained) throws IOException {
        GraphicsManager graphicsMan = publishGraphicsOnLoad ? GameServices.graphics() : null;
        ResourceLoader loader = new ResourceLoader(rom);

        byte[] result = loader.loadWithRetainedBytes(plan.getPatternOps(), 0x10000, retained);

        if (result.length % Pattern.PATTERN_SIZE_IN_ROM != 0) {
            LOG.warning(String.format("S3K pattern data not 32-byte aligned: %d bytes (remainder %d). Truncating.",
                    result.length, result.length % Pattern.PATTERN_SIZE_IN_ROM));
            int alignedLength = (result.length / Pattern.PATTERN_SIZE_IN_ROM) * Pattern.PATTERN_SIZE_IN_ROM;
            result = Arrays.copyOf(result, alignedLength);
        }
        decodePatterns(result, publishGraphicsOnLoad && graphicsMan.isGlInitialized() ? graphicsMan : null);

        LOG.info("S3K pattern count: " + patternCount + " (" + result.length + " bytes)");
    }

    private void decodePatterns(byte[] data, GraphicsManager graphics) {
        patternCount = data.length / Pattern.PATTERN_SIZE_IN_ROM;
        patterns = new Pattern[patternCount];
        // fromSegaFormat only reads its argument, so one tile buffer serves every pattern.
        byte[] tile = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        // One atlas batch for the level's tiles: each page uploads once, not once per tile.
        if (graphics != null) {
            graphics.beginPatternAtlasBatch();
        }
        try {
            for (int i = 0; i < patternCount; i++) {
                patterns[i] = new Pattern();
                System.arraycopy(data, i * Pattern.PATTERN_SIZE_IN_ROM, tile, 0, Pattern.PATTERN_SIZE_IN_ROM);
                patterns[i].fromSegaFormat(tile);
                if (graphics != null) {
                    graphics.cachePatternTexture(patterns[i], i);
                }
            }
        } finally {
            if (graphics != null) {
                graphics.endPatternAtlasBatch();
            }
        }
    }

    private void loadSolidTiles(Rom rom, CollisionProfile profile) throws IOException {
        int heightsAddr = profile.heightsAddress();
        int widthsAddr = profile.widthsAddress();
        int anglesAddr = profile.anglesAddress();

        if (heightsAddr == 0 || widthsAddr == 0 || anglesAddr == 0) {
            LOG.warning("S3K collision addresses not set - collision will not work");
            solidTileCount = 0;
            solidTiles = new SolidTile[0];
            return;
        }

        solidTileCount = profile.solidProfileCount();
        int profileBytes = solidTileCount * SolidTile.TILE_SIZE_IN_ROM;
        byte[] heightsBuffer = rom.readBytes(heightsAddr, profileBytes);
        byte[] widthsBuffer = rom.readBytes(widthsAddr, profileBytes);

        byte[] angles = new byte[solidTileCount];
        for (int i = 0; i < solidTileCount; i++) {
            angles[i] = rom.readByte(anglesAddr + i);
        }
        decodeSolidProfiles(heightsBuffer, widthsBuffer, angles);

        LOG.fine("S3K SolidTiles loaded: " + solidTileCount);
    }

    private void decodeSolidProfiles(byte[] heights, byte[] widths, byte[] angles) {
        solidTileCount = angles.length;
        solidTiles = SolidProfileDecoder.decode(heights, widths, angles);
    }

    /**
     * Loads chunks (16x16 tiles) from the resource plan and collision indices from ROM.
     *
     * <p>S3K collision data is uncompressed. Two formats exist:
     * <ul>
     *   <li>Non-interleaved (S3K zones): primary 0x600 bytes at primaryAddr,
     *       secondary 0x600 bytes at secondaryAddr</li>
     *   <li>Interleaved (SK zones): primary and secondary bytes alternate,
     *       primaryAddr points to even bytes, secondaryAddr = primaryAddr + 1</li>
     * </ul>
     */
    private void loadChunksWithCollision(Rom rom, LevelResourcePlan plan,
                                         int primaryCollisionAddr,
                                         int secondaryCollisionAddr,
                                         boolean interleaved) throws IOException {
        ResourceLoader loader = new ResourceLoader(rom);

        byte[] chunkBuffer = loader.loadWithOverlays(plan.getChunkOps(), 0x10000);

        chunkCount = chunkBuffer.length / Chunk.CHUNK_SIZE_IN_ROM;
        if (chunkBuffer.length % Chunk.CHUNK_SIZE_IN_ROM != 0) {
            throw new IOException("Inconsistent S3K chunk data");
        }

        // S3K collision indices are read via chunkIndex*2 in the original code.
        // Keep raw tables and apply stride during lookup.
        int tableSize = interleaved
                ? Sonic3kConstants.COLLISION_INDEX_SIZE * 2
                : Sonic3kConstants.COLLISION_INDEX_SIZE;
        byte[] primaryCollision = primaryCollisionAddr > 0
                ? rom.readBytes(primaryCollisionAddr, tableSize)
                : new byte[0];
        byte[] secondaryCollision = secondaryCollisionAddr > 0
                ? rom.readBytes(secondaryCollisionAddr, tableSize)
                : new byte[0];
        primaryCollisionIndexTable = Arrays.copyOf(primaryCollision, primaryCollision.length);
        secondaryCollisionIndexTable = Arrays.copyOf(secondaryCollision, secondaryCollision.length);
        if (collisionIndexEncoding == CollisionIndexEncoding.UNSIGNED_WORD) {
            // Original S3 sub_1074C (s3.asm:17490-17514) reads MOVE.W indices.
            // Validate both complete native banks before constructing any chunks.
            if (interleaved || chunkCount > tableSize / 2)
                throw new IOException("Word collision indices require complete non-interleaved banks");
            for (byte[] bank : new byte[][]{primaryCollision, secondaryCollision}) {
                validateWordCollisionBank(bank, chunkCount, solidTileCount);
            }
        }

        int[] primaryIndices = new int[chunkCount];
        int[] secondaryIndices = new int[chunkCount];
        for (int i = 0; i < chunkCount; i++) {
            primaryIndices[i] = readCollisionIndex(primaryCollision, i, collisionIndexEncoding);
            secondaryIndices[i] = readCollisionIndex(secondaryCollision, i, collisionIndexEncoding);
        }
        decodeChunks(chunkBuffer, primaryIndices, secondaryIndices);

        LOG.info("S3K chunk count: " + chunkCount + " (" + chunkBuffer.length + " bytes)");
    }

    private void retainUnwrittenChunkPatterns(ResidentChunkPatterns retained) {
        // skdisasm044fa467 ICZ1BGE_Transition -> Load_Level leaves Block_table
        // resident. The target's non-deferred ROM writes win; LoadSolids owns
        // current collision indices independently of those four pattern words.
        int targetWrittenCount = chunkCount;
        ensureChunkCapacity(Math.max(chunkCount, retained.extent()));
        for (int i = targetWrittenCount; i < retained.extent(); i++) {
            byte[] bytes = retained.entry(i);
            if (bytes == null) continue;
            Chunk chunk = new Chunk();
            chunk.fromSegaFormat(bytes, readCollisionIndex(primaryCollisionIndexTable, i, collisionIndexEncoding),
                    readCollisionIndex(secondaryCollisionIndexTable, i, collisionIndexEncoding));
            chunks[i] = chunk;
        }
    }

    private void decodeChunks(byte[] data, int[] primary, int[] secondary) {
        chunkCount = data.length / Chunk.CHUNK_SIZE_IN_ROM;
        chunks = new Chunk[chunkCount];
        for (int i = 0; i < chunkCount; i++) {
            chunks[i] = new Chunk();
            chunks[i].fromSegaFormat(Arrays.copyOfRange(data,
                    i * Chunk.CHUNK_SIZE_IN_ROM, (i + 1) * Chunk.CHUNK_SIZE_IN_ROM),
                    primary[i], secondary[i]);
        }
    }

    /**
     * Applies an 8x8 pattern overlay at runtime.
     * Clears all trailing tiles. Use the range-preserving overload for partial writes.
     */
    public synchronized void applyPatternOverlay(byte[] overlayData, int destOffsetBytes) {
        applyPatternOverlay(overlayData, destOffsetBytes, true);
    }

    /**
     * Applies an 8x8 pattern overlay at runtime.
     *
     * @param overlayData      decompressed tile data
     * @param destOffsetBytes  destination byte offset in pattern memory
     * @param clearTrailing    true to clear tiles above the written range; false to preserve them
     */
    public synchronized void applyPatternOverlay(byte[] overlayData,
                                                 int destOffsetBytes,
                                                 boolean clearTrailing) {
        if (overlayData == null || overlayData.length == 0 || destOffsetBytes < 0) {
            return;
        }

        if (destOffsetBytes % Pattern.PATTERN_SIZE_IN_ROM != 0) {
            LOG.warning("Pattern overlay offset is not 32-byte aligned: 0x"
                    + Integer.toHexString(destOffsetBytes));
            return;
        }

        int usableLength = (overlayData.length / Pattern.PATTERN_SIZE_IN_ROM) * Pattern.PATTERN_SIZE_IN_ROM;
        int startPatternIndex = destOffsetBytes / Pattern.PATTERN_SIZE_IN_ROM;
        int overlayPatternCount = usableLength / Pattern.PATTERN_SIZE_IN_ROM;
        int requiredPatternCount = startPatternIndex + overlayPatternCount;
        ensurePatternCapacity(requiredPatternCount);

        GraphicsManager graphics = GameServices.graphics();
        graphics.beginPatternAtlasBatch();
        try {
            byte[] tileBytes = new byte[Pattern.PATTERN_SIZE_IN_ROM];
            for (int i = 0; i < overlayPatternCount; i++) {
                int src = i * Pattern.PATTERN_SIZE_IN_ROM;
                System.arraycopy(overlayData, src, tileBytes, 0, Pattern.PATTERN_SIZE_IN_ROM);

                int patternIndex = startPatternIndex + i;
                Pattern pattern = patterns[patternIndex];
                if (pattern == null) {
                    pattern = new Pattern();
                    patterns[patternIndex] = pattern;
                }
                pattern.fromSegaFormat(tileBytes);

                if (graphics.isGlInitialized()) {
                    graphics.cachePatternTexture(pattern, patternIndex);
                }
            }

            // Some event paths intentionally patch only a subset of the pattern table.
            if (clearTrailing && requiredPatternCount < patternCount) {
                for (int i = requiredPatternCount; i < patternCount; i++) {
                    if (patterns[i] != null) {
                        patterns[i].clear();
                        if (graphics.isGlInitialized()) {
                            graphics.cachePatternTexture(patterns[i], i);
                        }
                    }
                }
            }
        } finally {
            graphics.endPatternAtlasBatch();
        }
    }

    /**
     * Applies a 16x16 block-map overlay at runtime.
     * In engine terminology this updates {@link Chunk} data.
     */
    public synchronized void applyChunkOverlay(byte[] overlayData, int destOffsetBytes) {
        applyChunkOverlay(overlayData, destOffsetBytes, true);
    }

    /**
     * Applies a 16x16 block-map overlay at runtime.
     *
     * @param overlayData      decompressed chunk bytes
     * @param destOffsetBytes  destination byte offset in chunk memory
     * @param clearTrailing    true to clear chunks above the written range; false to preserve them
     */
    public synchronized void applyChunkOverlay(byte[] overlayData,
                                               int destOffsetBytes,
                                               boolean clearTrailing) {
        if (overlayData == null || overlayData.length == 0 || destOffsetBytes < 0) {
            return;
        }
        if (destOffsetBytes % Chunk.CHUNK_SIZE_IN_ROM != 0) {
            LOG.warning("Chunk overlay offset is not 8-byte aligned: 0x"
                    + Integer.toHexString(destOffsetBytes));
            return;
        }

        int usableLength = (overlayData.length / Chunk.CHUNK_SIZE_IN_ROM) * Chunk.CHUNK_SIZE_IN_ROM;
        int startChunkIndex = destOffsetBytes / Chunk.CHUNK_SIZE_IN_ROM;
        int overlayChunkCount = usableLength / Chunk.CHUNK_SIZE_IN_ROM;
        int requiredChunkCount = startChunkIndex + overlayChunkCount;
        ensureChunkCapacity(requiredChunkCount);

        // Rewind keyframes share the live chunks array by reference
        // (LevelSnapshot contract): write into a cloned array with freshly
        // constructed Chunk instances so previously captured keyframes keep
        // the pre-overlay terrain and collision.
        Chunk[] newChunks = chunks.clone();
        byte[] chunkBytes = new byte[Chunk.CHUNK_SIZE_IN_ROM];
        for (int i = 0; i < overlayChunkCount; i++) {
            int src = i * Chunk.CHUNK_SIZE_IN_ROM;
            System.arraycopy(overlayData, src, chunkBytes, 0, Chunk.CHUNK_SIZE_IN_ROM);

            int chunkIndex = startChunkIndex + i;
            int solidIndex = readCollisionIndex(primaryCollisionIndexTable, chunkIndex, collisionIndexEncoding);
            int altSolidIndex = readCollisionIndex(secondaryCollisionIndexTable, chunkIndex, collisionIndexEncoding);
            Chunk chunk = new Chunk();
            chunk.fromSegaFormat(chunkBytes, solidIndex, altSolidIndex);
            newChunks[chunkIndex] = chunk;
        }

        // Some event paths intentionally patch only a subset of the chunk table.
        // Preserve trailing entries by default for compatibility, with optional
        // clear mode retained for intro swap parity behavior.
        if (clearTrailing && requiredChunkCount < chunkCount) {
            byte[] emptyChunkBytes = new byte[Chunk.CHUNK_SIZE_IN_ROM];
            for (int i = requiredChunkCount; i < chunkCount; i++) {
                if (newChunks[i] != null) {
                    Chunk cleared = new Chunk();
                    cleared.fromSegaFormat(emptyChunkBytes, 0, 0);
                    newChunks[i] = cleared;
                }
            }
        }
        chunks = newChunks;
    }

    /**
     * Rotates a 128x128 block definition's 16x16 descriptors right by the
     * given number of grid entries (row-major), preserving rewind snapshots
     * via copy-on-write.
     *
     * <p>ROM: {@code LBZ1_RotateChunks} rotates chunk {@code $DB}'s 64-word
     * chunk-table definition by 24 words during {@code Adjust_LBZ2Layout},
     * shifting the chunk graphics down three 16x16 rows.
     */
    public synchronized void rotateBlockChunkDescs(int blockIndex, int rotateBy) {
        Block block = getBlock(blockIndex);
        if (block == null) {
            return;
        }
        block.cowEnsureWritable(currentEpoch());
        int side = block.getGridSide();
        int total = side * side;
        ChunkDesc[] original = new ChunkDesc[total];
        for (int i = 0; i < total; i++) {
            original[i] = block.getChunkDesc(i % side, i / side);
        }
        for (int i = 0; i < total; i++) {
            ChunkDesc source = original[((i - rotateBy) % total + total) % total];
            block.setChunkDesc(i % side, i / side, source);
        }
    }

    /**
     * Saves the state of all chunks as a 2D int array.
     * Used for snapshot/restore during pre-computation of transition tilemaps.
     */
    public int[][] snapshotChunks() {
        int[][] snapshot = new int[chunkCount][];
        java.util.BitSet unwritten = new java.util.BitSet(chunkCount);
        for (int i = 0; i < chunkCount; i++) {
            snapshot[i] = chunks[i].saveState();
            if (chunks[i] instanceof UnwrittenPatternChunk) unwritten.set(i);
        }
        snapshotUnwrittenPatterns.put(snapshot, unwritten);
        return snapshot;
    }

    /**
     * Restores all chunks from a previously saved snapshot.
     * Installs fresh Chunk instances into a cloned array so rewind keyframes
     * sharing the previous array (LevelSnapshot contract) are not mutated.
     */
    public void restoreChunks(int[][] snapshot) {
        java.util.BitSet unwritten = snapshotUnwrittenPatterns.get(snapshot);
        // An owned snapshot is the entire prior table, including its extent.
        // Temporary precomputation overlays must not leave a newly known tail.
        // External full-state prefixes retain their existing partial-write semantics.
        Chunk[] newChunks = unwritten != null ? new Chunk[snapshot.length] : chunks.clone();
        for (int i = 0; i < snapshot.length && i < newChunks.length; i++) {
            // An opaque snapshot made here preserves provenance. An external
            // full six-word state is an explicit pattern write, like the existing
            // mutation surface's restoreChunkState operation.
            Chunk chunk = unwritten != null && unwritten.get(i)
                    ? new UnwrittenPatternChunk() : new Chunk();
            chunk.restoreState(snapshot[i]);
            newChunks[i] = chunk;
        }
        chunks = newChunks;
        chunkCount = newChunks.length;
    }

    /**
     * Applies a 128x128 block-map overlay at runtime.
     * In engine terminology this updates {@link Block} data.
     */
    public synchronized void applyBlockOverlay(byte[] overlayData, int destOffsetBytes) {
        applyBlockOverlay(overlayData, destOffsetBytes, true);
    }

    /**
     * Applies a 128x128 block-map overlay at runtime.
     *
     * @param overlayData      decompressed block bytes
     * @param destOffsetBytes  destination byte offset in block memory
     * @param clearTrailing    true to clear blocks above the written range; false to preserve them
     */
    public synchronized void applyBlockOverlay(byte[] overlayData,
                                               int destOffsetBytes,
                                               boolean clearTrailing) {
        if (overlayData == null || overlayData.length == 0 || destOffsetBytes < 0) {
            return;
        }
        if (destOffsetBytes % LevelConstants.BLOCK_SIZE_IN_ROM != 0) {
            LOG.warning("Block overlay offset is not 128-byte aligned: 0x"
                    + Integer.toHexString(destOffsetBytes));
            return;
        }

        int usableLength = (overlayData.length / LevelConstants.BLOCK_SIZE_IN_ROM)
                * LevelConstants.BLOCK_SIZE_IN_ROM;
        int startBlockIndex = destOffsetBytes / LevelConstants.BLOCK_SIZE_IN_ROM;
        int overlayBlockCount = usableLength / LevelConstants.BLOCK_SIZE_IN_ROM;
        int requiredBlockCount = startBlockIndex + overlayBlockCount;
        ensureBlockCapacity(requiredBlockCount);

        // Same rewind-keyframe isolation contract as applyChunkOverlay: clone
        // the array and install fresh Block instances instead of mutating
        // entries shared with captured LevelSnapshots.
        Block[] newBlocks = blocks.clone();
        byte[] blockBytes = new byte[LevelConstants.BLOCK_SIZE_IN_ROM];
        for (int i = 0; i < overlayBlockCount; i++) {
            int src = i * LevelConstants.BLOCK_SIZE_IN_ROM;
            System.arraycopy(overlayData, src, blockBytes, 0, LevelConstants.BLOCK_SIZE_IN_ROM);

            int blockIndex = startBlockIndex + i;
            Block prior = newBlocks[blockIndex];
            Block block = prior != null ? new Block(prior.getGridSide()) : new Block();
            block.fromSegaFormat(blockBytes);
            newBlocks[blockIndex] = block;
        }

        if (clearTrailing && requiredBlockCount < blockCount) {
            byte[] emptyBlockBytes = new byte[LevelConstants.BLOCK_SIZE_IN_ROM];
            for (int i = requiredBlockCount; i < blockCount; i++) {
                if (newBlocks[i] != null) {
                    Block cleared = new Block(newBlocks[i].getGridSide());
                    cleared.fromSegaFormat(emptyBlockBytes);
                    newBlocks[i] = cleared;
                }
            }
        }
        blocks = newBlocks;
    }

    private void ensureChunkCapacity(int minCount) {
        if (minCount <= chunkCount) {
            return;
        }
        int oldCount = chunkCount;
        chunks = Arrays.copyOf(chunks, minCount);
        for (int i = oldCount; i < minCount; i++) {
            chunks[i] = new UnwrittenPatternChunk();
        }
        chunkCount = minCount;
    }

    private void ensureBlockCapacity(int minCount) {
        if (minCount <= blockCount) {
            return;
        }
        int oldCount = blockCount;
        blocks = Arrays.copyOf(blocks, minCount);
        for (int i = oldCount; i < minCount; i++) {
            blocks[i] = new Block();
        }
        blockCount = minCount;
    }

    private void loadBlocksWithPlan(Rom rom, LevelResourcePlan plan, byte[] retained) throws IOException {
        ResourceLoader loader = new ResourceLoader(rom);
        byte[] blockBuffer = loader.loadWithRetainedBytes(plan.getBlockOps(), 0x8000, retained);
        if (blockBuffer.length % LevelConstants.BLOCK_SIZE_IN_ROM != 0)
            throw new IOException("Unaligned resident 128x128 definition write");

        decodeBlocks(blockBuffer);

        LOG.info("S3K block count: " + blockCount + " (" + blockBuffer.length + " bytes)");
    }

    /** Immutable construction carry of only resident 128x128 definition bytes, never arbitrary RAM. */
    byte[] residentBlockBytes() {
        if (blockCount * 128 > 0x8000) throw new IllegalStateException("Native 128x128 resident extent exceeded");
        byte[] packed = new byte[blockCount * 128];
        for (int block = 0; block < blockCount; block++)
            for (int row = 0; row < 8; row++) for (int col = 0; col < 8; col++) {
                int word = blocks[block].getChunkDesc(col, row).get();
                int offset = block * 128 + row * 16 + col * 2;
                packed[offset] = (byte) (word >>> 8);packed[offset + 1] = (byte) word;
            }
        return packed;
    }

    void useNativeBackgroundLayoutWorkspace() {
        nativeBackgroundLayoutWorkspace = true;
    }

    @Override
    public int backgroundLayoutPeriodY() {
        // LevelSetup (sonic3k.asm:102252-102253) and Get_LevelAddrChunkRow
        // (sonic3k.asm:103029-103042) address 32 row pointers even when only seven BG rows are populated.
        return nativeBackgroundLayoutWorkspace && collisionLayout != null ? 0x1000 : 0;
    }

    @Override
    public ChunkDesc backgroundLayoutChunkAt(int x, int y) {
        return collisionLayout.backgroundDrawDescriptor(this, x, y);
    }

    @Override public boolean hasEncodedCollisionLayout() { return collisionLayout != null; }
    @Override public ChunkDesc collisionChunkDescAt(byte layer, int x, int y) {
        return collisionLayout.descriptor(this, layer, x, y, collisionScreenYWrapValue());
    }

    int collisionRomByteAt(int address) {
        if (address < 0 || address >= collisionRomPrefix.length)
            throw new IllegalStateException(String.format("Unmodelled collision ROM address $%06X", address));
        return collisionRomPrefix[address] & 0xFF;
    }

    private int collisionScreenYWrapValue() {
        // LevelSetup's $FFFF/$7C until the live ScreenInit installs looping registers.
        var manager = GameServices.levelOrNull();
        return manager != null && manager.getCurrentLevel() == this
                ? GameServices.camera().screenYWrapValue() : 0xFFFF;
    }

    private void decodeBlocks(byte[] data) {
        blockCount = data.length / LevelConstants.BLOCK_SIZE_IN_ROM;
        blocks = new Block[blockCount];
        for (int i = 0; i < blockCount; i++) {
            blocks[i] = new Block(BLOCK_GRID_SIDE);
            blocks[i].fromSegaFormat(Arrays.copyOfRange(data,
                    i * LevelConstants.BLOCK_SIZE_IN_ROM, (i + 1) * LevelConstants.BLOCK_SIZE_IN_ROM),
                    BLOCK_GRID_SIDE * BLOCK_GRID_SIDE);
        }
    }

    /**
     * Loads the S3K level layout.
     *
     * <p>S3K layout format (0x1000 bytes):
     * <ul>
     *   <li>Header (8 bytes): FG cols/row (word), BG cols/row (word), FG rows (word), BG rows (word)</li>
     *   <li>Data (0xFF8 bytes): row pointer offsets + chunk index bytes</li>
     * </ul>
     *
     * <p>The layout is loaded into a 2-layer Map matching S2's format (128 wide, 16 tall)
     * for compatibility with the engine's rendering and collision systems.
     */
    private void loadMap(Rom rom, int layoutAddr) throws IOException {
        if (layoutAddr == 0) {
            LOG.warning("S3K layout address is 0 - using empty map");
            map = new Map(Sonic3kConstants.MAP_LAYERS, Sonic3kConstants.MAP_WIDTH, Sonic3kConstants.MAP_HEIGHT);
            return;
        }

        byte[] layoutData = rom.readBytes(layoutAddr, Sonic3kConstants.LEVEL_LAYOUT_TOTAL_SIZE);
        for (int row = 0; row < backgroundCollisionRows.length; row++) {
            int ptrPos = Sonic3kConstants.LEVEL_LAYOUT_HEADER_SIZE + 2 + row * 4;
            int rowPointerWord = ((layoutData[ptrPos] & 0xFF) << 8) | (layoutData[ptrPos + 1] & 0xFF);
            backgroundCollisionRows[row] = decodeLayoutRowOffset(rowPointerWord) >= 0;
        }

        // Parse header
        int fgColsPerRow = ((layoutData[0] & 0xFF) << 8) | (layoutData[1] & 0xFF);
        int bgColsPerRow = ((layoutData[2] & 0xFF) << 8) | (layoutData[3] & 0xFF);
        int fgRows = ((layoutData[4] & 0xFF) << 8) | (layoutData[5] & 0xFF);
        int bgRows = ((layoutData[6] & 0xFF) << 8) | (layoutData[7] & 0xFF);

        fgLayoutWidthBlocks = clampLayoutDimension(fgColsPerRow, Sonic3kConstants.MAP_WIDTH);
        fgLayoutHeightBlocks = clampLayoutDimension(fgRows, Sonic3kConstants.MAP_HEIGHT);
        bgLayoutWidthBlocks = clampLayoutDimension(bgColsPerRow, Sonic3kConstants.MAP_WIDTH);
        bgLayoutHeightBlocks = clampLayoutDimension(bgRows, Sonic3kConstants.MAP_HEIGHT);

        LOG.info(String.format("S3K layout header: FG %dx%d, BG %dx%d",
                fgColsPerRow, fgRows, bgColsPerRow, bgRows));

        // Derive map dimensions from the actual layout data (like S1),
        // capped at the safety maximums in Sonic3kConstants.
        int mapWidth = Math.max(fgLayoutWidthBlocks, bgLayoutWidthBlocks);
        // Retain the complete 32-row layout-pointer workspace even when the header's
        // gameplay bounds use fewer rows. Zone events write dormant pointer entries
        // (FBZ2 writes rows 28-31) before full-plane refreshes.
        int mapHeight = Math.max(Sonic3kConstants.MAP_HEIGHT,
                Math.max(fgLayoutHeightBlocks, bgLayoutHeightBlocks));
        collisionLayout = new S3kCollisionLayout(layoutData, mapWidth, mapHeight);
        map = collisionLayout.newMap(this, null);

        LOG.info("S3K map loaded successfully");
    }

    /** Load_Level's in-place scene layout swap; the canonical zone/act stays unchanged. */
    public void applySceneLayout(Rom rom, int layoutAddr) throws IOException { loadMap(rom, layoutAddr); }

    /** Internal scene-owner operation, invoked only by the actual ScreenInit mutation. */
    public void clearUnusedSceneLayoutTail() {
        if (collisionLayout == null) throw new IllegalStateException("No encoded scene layout owner");
        collisionLayout.clearUnusedLayoutTail(this);
    }

    public void copyLayoutRowPointer(int layer, int sourceRow, int destRow) {
        copyLayoutRowPointer(layer, sourceRow, layer, destRow);
    }

    /** Internal native row-pointer mutation, invoked inside the zone mutation pipeline. */
    public void copyLayoutRowPointer(int sourceLayer, int sourceRow, int destLayer, int destRow) {
        copyLayoutRowPointer(sourceLayer, sourceRow, destLayer, destRow, 0);
    }

    /** Copies the native row pointer with a block-column displacement. */
    public void copyLayoutRowPointer(int sourceLayer, int sourceRow, int destLayer, int destRow, int sourceColumn) {
        if (collisionLayout == null) throw new IllegalStateException("No encoded layout row owner");
        int pointer = collisionLayout.copyRowPointer(this, sourceLayer, sourceRow, destLayer, destRow, sourceColumn);
        if (destLayer == 1) backgroundCollisionRows[destRow] = decodeLayoutRowOffset(pointer) >= 0;
    }

    /** Logical layout geometry is separate from the shared level snapshot's table bytes. */
    public record SceneLayoutSnapshot(int width, int height, byte[] mapData,
            int fgWidth, int fgHeight, int bgWidth, int bgHeight, boolean[] backgroundRows) { }

    public SceneLayoutSnapshot captureSceneLayout() {
        return new SceneLayoutSnapshot(map.getWidth(), map.getHeight(), map.getData(),
                fgLayoutWidthBlocks, fgLayoutHeightBlocks, bgLayoutWidthBlocks, bgLayoutHeightBlocks,
                backgroundCollisionRows.clone());
    }

    public void restoreSceneLayout(SceneLayoutSnapshot snapshot) {
        map = collisionLayout == null ? new Map(2, snapshot.width(), snapshot.height(), snapshot.mapData())
                : collisionLayout.newMap(this, snapshot.mapData());
        fgLayoutWidthBlocks=snapshot.fgWidth(); fgLayoutHeightBlocks=snapshot.fgHeight();
        bgLayoutWidthBlocks=snapshot.bgWidth(); bgLayoutHeightBlocks=snapshot.bgHeight();
        System.arraycopy(snapshot.backgroundRows(), 0, backgroundCollisionRows, 0, backgroundCollisionRows.length);
    }

    void restoreBackgroundCollisionRows(SceneLayoutSnapshot snapshot) {
        System.arraycopy(snapshot.backgroundRows(), 0, backgroundCollisionRows, 0, backgroundCollisionRows.length);
    }

    /** LoadSolids rewrites collision indices on the resident 16x16 definitions. */
    public void applySceneCollisionIndices(byte[] primary, byte[] secondary) {
        Chunk[] updated = chunks.clone();
        for (int i=0;i<updated.length;i++) {
            int[] state=updated[i].saveState();
            state[4]=readCollisionIndex(primary,i); state[5]=readCollisionIndex(secondary,i);
            Chunk chunk = updated[i] instanceof UnwrittenPatternChunk
                    ? new UnwrittenPatternChunk() : new Chunk();
            chunk.restoreState(state); updated[i]=chunk;
        }
        chunks=updated;
    }

    private void decodeInMemoryMap(int width, int height, byte[] foreground, byte[] background) {
        byte[] interleaved = new byte[Math.multiplyExact(Math.multiplyExact(width, height),
                Sonic3kConstants.MAP_LAYERS)];
        for (int y = 0; y < height; y++) {
            int sourceRow = y * width;
            int destinationRow = sourceRow * Sonic3kConstants.MAP_LAYERS;
            System.arraycopy(foreground, sourceRow, interleaved, destinationRow, width);
            System.arraycopy(background, sourceRow, interleaved, destinationRow + width, width);
        }
        map = new Map(Sonic3kConstants.MAP_LAYERS, width, height, interleaved);
        fgLayoutWidthBlocks = width;
        fgLayoutHeightBlocks = height;
        bgLayoutWidthBlocks = width;
        bgLayoutHeightBlocks = height;
    }

    private static Palette[] composeInMemoryPalettes(Palette character,
                                                      List<ModPaletteClaim> claims) {
        Palette[] result = new Palette[PALETTE_COUNT];
        result[0] = character;
        byte[][] creatorLines = new byte[PALETTE_COUNT - 1][Palette.PALETTE_SIZE_IN_ROM];
        for (ModPaletteClaim claim : claims) {
            int line = claim.line() - 1;
            int offset = claim.color() * Palette.BYTES_PER_COLOR;
            creatorLines[line][offset] = (byte) (claim.segaColor() >>> 8);
            creatorLines[line][offset + 1] = (byte) claim.segaColor();
        }
        for (int i = 0; i < creatorLines.length; i++) {
            result[i + 1] = new Palette();
            result[i + 1].fromSegaFormat(creatorLines[i]);
        }
        // Exports leave the HUD's own colours to the game.
        // Seed them before the initial palette texture upload.
        for (int color=1;color<Palette.PALETTE_SIZE;color++) {
            if (S3kHudPaletteUseContract.isReserved(1,color))
                result[1].getColor(color).fromSegaFormat(S3kHudPaletteUseContract.hostSegaWord(1,color));
        }
        return result;
    }

    private static byte[] strideCollisionTable(int[] indices) {
        byte[] table = new byte[Math.multiplyExact(indices.length,
                Sonic3kConstants.COLLISION_INDEX_STRIDE_BYTES)];
        for (int i = 0; i < indices.length; i++) {
            table[i * Sonic3kConstants.COLLISION_INDEX_STRIDE_BYTES] = (byte) indices[i];
        }
        return table;
    }

    private static int clampLayoutDimension(int value, int fallback) {
        if (value <= 0) {
            return fallback;
        }
        return Math.min(value, fallback);
    }

    static int decodeLayoutRowOffset(int rowPointerWord) {
        int pointer = rowPointerWord & Sonic3kConstants.LEVEL_LAYOUT_ROW_POINTER_MASK;
        if (pointer == 0) {
            return -1;
        }
        if (pointer >= Sonic3kConstants.LEVEL_LAYOUT_RAM_BASE) {
            return pointer - Sonic3kConstants.LEVEL_LAYOUT_RAM_BASE;
        }
        // Fallback for unexpected builds: treat as direct offset.
        return pointer;
    }

    static int readCollisionIndex(byte[] collisionTable, int chunkIndex) {
        if (collisionTable == null || chunkIndex < 0) {
            return 0;
        }
        int offset = chunkIndex * Sonic3kConstants.COLLISION_INDEX_STRIDE_BYTES;
        if (offset < 0 || offset >= collisionTable.length) {
            LOG.warning(String.format(
                    "S3K collision index out of bounds: chunkIndex=%d, offset=0x%X, tableLength=0x%X",
                    chunkIndex, offset, collisionTable.length));
            return 0;
        }
        return Byte.toUnsignedInt(collisionTable[offset]);
    }

    static int readCollisionIndex(byte[] table, int chunkIndex, CollisionIndexEncoding encoding) {
        if (encoding == CollisionIndexEncoding.BYTE_AT_STRIDE_2) return readCollisionIndex(table, chunkIndex);
        long offset = (long) chunkIndex * 2;
        if (table == null || chunkIndex < 0 || offset + 1 >= table.length)
            throw new IllegalArgumentException("Incomplete unsigned-word collision index " + chunkIndex);
        return (Byte.toUnsignedInt(table[(int) offset]) << 8) | Byte.toUnsignedInt(table[(int) offset + 1]);
    }

    static void validateWordCollisionBank(byte[] bank, int chunkCount, int profileCount) throws IOException {
        if (bank == null || (bank.length & 1) != 0 || chunkCount < 0 || chunkCount > bank.length / 2)
            throw new IOException("Incomplete unsigned-word collision bank");
        for (int index = 0; index < bank.length / 2; index++) {
            int value = readCollisionIndex(bank, index, CollisionIndexEncoding.UNSIGNED_WORD);
            if (value >= profileCount)
                throw new IOException("Collision index " + value + " exceeds profile count " + profileCount);
        }
    }

    private void validateResourceReferences() {
        if (map == null || blockCount == 0 || chunkCount == 0 || patternCount == 0) {
            LOG.warning("S3K resource validation skipped due to incomplete level data.");
            return;
        }

        int maxMapBlockIndex = 0;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                int fg = Byte.toUnsignedInt(map.getValue(0, x, y));
                int bg = Byte.toUnsignedInt(map.getValue(1, x, y));
                if (fg > maxMapBlockIndex) maxMapBlockIndex = fg;
                if (bg > maxMapBlockIndex) maxMapBlockIndex = bg;
            }
        }

        int maxBlockChunkIndex = 0;
        for (int blockIdx = 0; blockIdx < blockCount; blockIdx++) {
            Block block = blocks[blockIdx];
            for (int cy = 0; cy < BLOCK_GRID_SIDE; cy++) {
                for (int cx = 0; cx < BLOCK_GRID_SIDE; cx++) {
                    int chunkIndex = block.getChunkDesc(cx, cy).getChunkIndex();
                    if (chunkIndex > maxBlockChunkIndex) {
                        maxBlockChunkIndex = chunkIndex;
                    }
                }
            }
        }

        int maxChunkPatternIndex = 0;
        for (int chunkIdx = 0; chunkIdx < chunkCount; chunkIdx++) {
            Chunk chunk = chunks[chunkIdx];
            for (int py = 0; py < 2; py++) {
                for (int px = 0; px < 2; px++) {
                    int patternIndex = chunk.getPatternDesc(px, py).getPatternIndex();
                    if (patternIndex > maxChunkPatternIndex) {
                        maxChunkPatternIndex = patternIndex;
                    }
                }
            }
        }

        if (maxMapBlockIndex >= blockCount) {
            LOG.warning("S3K map references block " + maxMapBlockIndex +
                    " but blockCount is " + blockCount);
        }
        // ROM parity: on the Mega Drive the chunk table is a fixed-size RAM buffer.
        // Block ChunkDescs may reference indices beyond the decompressed data;
        // those slots are implicitly zero (transparent).  Extend the array so
        // that every block reference resolves to a valid (empty) Chunk.
        if (maxBlockChunkIndex >= chunkCount) {
            LOG.info("S3K extending chunk array from " + chunkCount +
                    " to " + (maxBlockChunkIndex + 1) + " to cover all block references");
            ensureChunkCapacity(maxBlockChunkIndex + 1);
        }
        if (maxChunkPatternIndex >= patternCount) {
            LOG.warning("S3K chunks reference pattern " + maxChunkPatternIndex +
                    " but patternCount is " + patternCount);
        }
    }

    private void loadBoundaries(Rom rom, int levelBoundariesAddr) throws IOException {
        if (levelBoundariesAddr == 0) {
            minX = 0;
            maxX = 0x6000;
            minY = 0;
            maxY = 0x0800;
        } else {
            this.minX = rom.read16BitAddr(levelBoundariesAddr);
            this.maxX = rom.read16BitAddr(levelBoundariesAddr + 2);
            // Y boundaries use (short) cast for sign extension: S3K zones can have
            // negative Y bounds (e.g., AIZ intro minY), unlike X which is always >= 0.
            this.minY = (short) rom.read16BitAddr(levelBoundariesAddr + 4);
            this.maxY = (short) rom.read16BitAddr(levelBoundariesAddr + 6);
        }
        if (minXOverride != null) {
            this.minX = minXOverride;
        }
    }
}
