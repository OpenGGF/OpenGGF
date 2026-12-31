package com.openggf.game.sonic2;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.game.internal.BackgroundRowLayout;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.data.RomChannel;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.*;
import com.openggf.level.scroll.MovingBackgroundWindow;
import com.openggf.level.resources.LevelResourcePlan;
import com.openggf.level.resources.LoadOp;
import com.openggf.level.resources.ResourceLoader;
import com.openggf.data.compression.KosinskiReader;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;

import com.openggf.data.compression.NemesisReader;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

public class Sonic2Level extends AbstractLevel implements BackgroundRowLayout {
    private static final int MAP_LAYERS = 2;
    private static final int MAP_HEIGHT = 16;
    private static final int MAP_WIDTH = 128;

    private static final boolean KOS_DEBUG_LOG = false;

    private static final Logger LOG = Logger.getLogger(Sonic2Level.class.getName());

    @Override
    public int backgroundLayoutX(int sourceX, int sourceY, int windowWidth) {
        // SwScrl_ARZ_RowHeights (s2.asm:17827-17843): rows 4-11 scroll
        // independently of the foliage. A wider moving window can reach
        // non-repeating mountain columns beyond the end of Act 1. Keep
        // these rows on their native repeat, leaving both fast bands alone.
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_ARZ && sourceY >= 336 && sourceY < 576
                && windowWidth > MovingBackgroundWindow.PLANE_WIDTH) {
            return Math.floorMod(sourceX, MovingBackgroundWindow.PLANE_WIDTH);
        }
        return sourceX;
    }

    /**
     * Decompressed size in bytes of the zone's 8x8 tile art -- LoadZoneTiles' {@code d3}
     * after {@code bsr.w KosDec / move.w a1,d3} (docs/s2disasm/s2.asm:6482-6483), which is
     * the Chunk_Table write pointer the Kosinski decode leaves behind, i.e. the composed
     * decompressed byte count. See {@link #getZoneTileArtByteSize()}.
     */
    private int zoneTileArtByteSize;

    /** Palette line 0 replacement supplied by a game patch, or null for stock loading. */
    private Palette characterPaletteOverride;

    private enum TerrainState { COMPLETE, DEFERRED, DECODING, FAILED }

    private TerrainState terrainState = TerrainState.COMPLETE;
    private TerrainSource deferredTerrain;
    private PatternSource deferredPatterns;
    private Palette[] deferredZonePalettes;

    private record PatternSource(RomByteReader rom, int baseAddress,
                                 LevelResourcePlan plan, boolean publishGraphics) {
        List<com.openggf.level.resources.LoadOp> operations() {
            return plan != null ? plan.getPatternOps()
                    : List.of(com.openggf.level.resources.LoadOp.kosinskiBase(baseAddress));
        }
    }

    /** The continuation retains an immutable logical cartridge view. */
    private record TerrainSource(RomByteReader rom, LevelResourcePlan plan,
                                 int chunks, int blocks, int map, int collision, int alternateCollision,
                                 int heights, int widths, int angles) { }


    /**
     * LoadZoneTiles' decompressed 8x8 art size in bytes (docs/s2disasm/s2.asm:6482).
     *
     * <p>LoadZoneTiles uploads this art in {@code $1000}-byte DMA chunks and spends one
     * {@code bsr.w WaitForVint} per chunk (:6519, inside the {@code dbf d7,-} loop spanning
     * :6506-6523). The chunk count is extracted as {@code rol.w #4,d7 / andi.w #$F,d7}
     * (:6485-6486) -- bits 15-12 of the byte size, i.e. {@code size / $1000} -- and
     * {@code dbf} runs the body {@code d7 + 1} times.
     *
     * <p>HTZ and WFZ decode a supplement over the base tileset and take {@code d3} from that
     * second decode, as the constants {@code ArtTile_ArtKos_NumTiles_HTZ / _WFZ} =
     * {@code Main + Sup - 1} record (:6488, :6494). This field follows the same rule -- it is
     * the last decode's end offset, not the composed buffer's extent -- which matters for
     * HTZ, whose supplement finishes inside the larger EHZ base it overlays. The remaining
     * one-tile difference against the ROM constants cannot move the {@code size / $1000}
     * quotient for either zone.
     */
    public int getZoneTileArtByteSize() {
        return zoneTileArtByteSize;
    }

    /**
     * AniArt_Load / Dynamic_Normal initially copy each script's first ROM frame to its
     * native destination. A detached picture needs that art too, but owns no live graph,
     * DMA job or GPU cache. Leave unrelated unpopulated slots missing so the rasterizer
     * continues to reject unknown art instead of drawing invented replacement patterns.
     */
    void primeDetachedAnimation(List<com.openggf.level.animation.AniPlcScriptState> scripts) {
        int required = patternCount;
        for (var script : scripts) required = Math.max(required, script.requiredPatternCount());
        if (required > patternCount) {
            patterns = Arrays.copyOf(patterns, required);
            patternCount = required;
        }
        for (var script : scripts) script.primeInto(patterns);
    }

    /** Between a zone's own tiles and its moving ones lie some that nothing draws with. */
    void fillGaps() {
        for (int i = 0; i < patterns.length; i++) if (patterns[i] == null) patterns[i] = new Pattern();
    }

    Pattern[] prepareRunwayPatterns(Rom rom, List<com.openggf.level.animation.AniPlcScriptState> scripts) {
        Pattern[] base = patterns;
        int count = patternCount;
        patterns = base.clone();
        try {
            extendHtzDynamicArt(rom);
            primeDetachedAnimation(scripts);
            return patterns;
        } finally {
            patterns = base;
            patternCount = count;
        }
    }

    public Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            int patternsAddr,
            int chunksAddr,
            int blocksAddr,
            int mapAddr,
            int collisionsAddr,
            int altCollisionsAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr) throws IOException {
        this(rom, zoneIndex, characterPaletteAddr, levelPalettesAddr, levelPalettesSize, patternsAddr,
                chunksAddr, blocksAddr, mapAddr, collisionsAddr, altCollisionsAddr, solidTileHeightsAddr,
                solidTileWidthsAddr, solidTilesAngleAddr, objectSpawns, ringSpawns, ringSpriteSheet,
                levelBoundariesAddr, null);
    }

    /**
     * Standard loading with an optional palette line 0 replacement. A non-null
     * {@code characterPaletteOverride} replaces the {@code Pal_SonicTails} line
     * and takes precedence over cross-game donation (a patch owns gameplay).
     */
    public Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            int patternsAddr,
            int chunksAddr,
            int blocksAddr,
            int mapAddr,
            int collisionsAddr,
            int altCollisionsAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr,
            Palette characterPaletteOverride) throws IOException {
        this(rom, zoneIndex, characterPaletteAddr, levelPalettesAddr, levelPalettesSize, patternsAddr,
                chunksAddr, blocksAddr, mapAddr, collisionsAddr, altCollisionsAddr, solidTileHeightsAddr,
                solidTileWidthsAddr, solidTilesAngleAddr, objectSpawns, ringSpawns, ringSpriteSheet,
                levelBoundariesAddr, characterPaletteOverride, true);
    }

    /** Stock ROM construction whose detached path never reads or publishes live presentation state. */
    public Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            int patternsAddr,
            int chunksAddr,
            int blocksAddr,
            int mapAddr,
            int collisionsAddr,
            int altCollisionsAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr,
            Palette characterPaletteOverride, boolean publishGraphics) throws IOException {
        this(rom, zoneIndex, characterPaletteAddr, levelPalettesAddr, levelPalettesSize,
                patternsAddr, chunksAddr, blocksAddr, mapAddr, collisionsAddr, altCollisionsAddr,
                solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr, objectSpawns,
                ringSpawns, ringSpriteSheet, levelBoundariesAddr, characterPaletteOverride, publishGraphics, false);
    }

    Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            int patternsAddr,
            int chunksAddr,
            int blocksAddr,
            int mapAddr,
            int collisionsAddr,
            int altCollisionsAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr,
            Palette characterPaletteOverride, boolean publishGraphics, boolean deferTerrain) throws IOException {
        super(zoneIndex);
        this.characterPaletteOverride = characterPaletteOverride;
        loadPalettes(rom, characterPaletteAddr, levelPalettesAddr, levelPalettesSize, publishGraphics, deferTerrain);
        if (deferTerrain) {
            var source = RomByteReader.fromRom(rom);
            deferredPatterns = new PatternSource(source, patternsAddr, null, publishGraphics);
            patterns = new Pattern[0];
            deferTerrain(new TerrainSource(source, null,
                    chunksAddr, blocksAddr, mapAddr, collisionsAddr, altCollisionsAddr,
                    solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr));
        } else {
            loadPatterns(rom, patternsAddr, publishGraphics);
            loadSolidTiles(rom, solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr);
            loadChunks(rom, chunksAddr, collisionsAddr, altCollisionsAddr);
            loadBlocks(rom, blocksAddr);
            loadMap(rom, mapAddr);
        }
        this.objects = List.copyOf(objectSpawns);
        this.rings = List.copyOf(ringSpawns);
        this.ringSpriteSheet = ringSpriteSheet;
        loadBoundaries(rom, levelBoundariesAddr);
    }

    /** Starts strict construction of a Sonic 2-shaped level from mod-owned data. */
    public static InMemoryBuilder inMemoryBuilder(int zoneIndex, LevelResourcePlan resourcePlan) {
        return new InMemoryBuilder(zoneIndex, resourcePlan);
    }

    /** Starts construction from already bounded, validated raw export payloads. */
    public static InMemoryBuilder inMemoryBuilder(int zoneIndex, byte[] patterns,
                                                   byte[] chunks, byte[] blocks) {
        return new InMemoryBuilder(zoneIndex, patterns, chunks, blocks);
    }

    private Sonic2Level(InMemoryBuilder source) throws IOException {
        super(source.zoneIndex);
        copyInMemoryLevel(source.delegate.build());
    }

    private void copyInMemoryLevel(ModLevel decoded) {
        palettes = new Palette[decoded.getPaletteCount()];
        for (int i = 0; i < palettes.length; i++) palettes[i] = decoded.getPalette(i);
        patternCount = decoded.getPatternCount();
        zoneTileArtByteSize = Math.multiplyExact(patternCount, Pattern.PATTERN_SIZE_IN_ROM);
        patterns = new Pattern[patternCount];
        for (int i = 0; i < patternCount; i++) patterns[i] = decoded.getPattern(i);
        chunkCount = decoded.getChunkCount();
        chunks = new Chunk[chunkCount];
        for (int i = 0; i < chunkCount; i++) chunks[i] = decoded.getChunk(i);
        blockCount = decoded.getBlockCount();
        blocks = new Block[blockCount];
        for (int i = 0; i < blockCount; i++) blocks[i] = decoded.getBlock(i);
        solidTileCount = decoded.getSolidTileCount();
        solidTiles = new SolidTile[solidTileCount];
        for (int i = 0; i < solidTileCount; i++) solidTiles[i] = decoded.getSolidTile(i);
        map = decoded.getMap();
        objects = decoded.getObjects();
        rings = decoded.getRings();
        ringSpriteSheet = decoded.getRingSpriteSheet();
        minX = decoded.getMinX();
        maxX = decoded.getMaxX();
        minY = decoded.getMinY();
        maxY = decoded.getMaxY();
    }

    /**
     * Builder for the exact uncompressed v1 level payload shapes used by mod zones.
     * Every array is copied when supplied so authoring buffers cannot mutate a live level.
     */
    public static final class InMemoryBuilder {
        private final int zoneIndex;
        private final ModLevel.Builder delegate;

        private InMemoryBuilder(int zoneIndex, LevelResourcePlan resourcePlan) {
            this.zoneIndex = zoneIndex;
            delegate = ModLevel.builder(zoneIndex, 8, resourcePlan);
        }

        private InMemoryBuilder(int zoneIndex, byte[] patterns, byte[] chunks, byte[] blocks) {
            this.zoneIndex = zoneIndex;
            delegate = ModLevel.builder(zoneIndex, 8, patterns, chunks, blocks);
        }

        public InMemoryBuilder layout(int width, int height, byte[] foreground, byte[] background) {
            delegate.layout(width, height, foreground, background);
            return this;
        }

        public InMemoryBuilder paletteLines(byte[][] lines) {
            delegate.paletteLines(lines);
            return this;
        }

        public InMemoryBuilder solidProfiles(byte[] heights, byte[] widths, byte[] angles) {
            delegate.solidProfiles(heights, widths, angles);
            return this;
        }

        public InMemoryBuilder collisionIndices(int[] primary, int[] secondary) {
            delegate.collisionIndices(primary, secondary);
            return this;
        }

        public InMemoryBuilder boundaries(int minX, int maxX, int minY, int maxY) {
            delegate.boundaries(minX, maxX, minY, maxY);
            return this;
        }

        public InMemoryBuilder spawns(List<ObjectSpawn> objects, List<RingSpawn> rings,
                                      RingSpriteSheet ringSheet) {
            delegate.spawns(objects, rings, ringSheet);
            return this;
        }

        public Sonic2Level build() throws IOException {
            return new Sonic2Level(this);
        }
    }

    /**
     * Creates a Sonic2Level using a LevelResourcePlan for overlay-based resource loading.
     *
     * <p>This constructor supports zones that compose resources from multiple sources,
     * such as Hill Top Zone which overlays HTZ-specific patterns and blocks on top
     * of shared EHZ/HTZ base data.
     *
     * @param rom                    The ROM to load from
     * @param zoneIndex              Zone index (ROM zone ID)
     * @param characterPaletteAddr   Address of character palette
     * @param levelPalettesAddr      Address of level palettes
     * @param levelPalettesSize      Size of level palette data
     * @param resourcePlan           Resource plan defining pattern/block/chunk/collision loading
     * @param mapAddr                Address of level layout
     * @param solidTileHeightsAddr   Address of solid tile heights
     * @param solidTileWidthsAddr    Address of solid tile widths
     * @param solidTilesAngleAddr    Address of solid tile angles
     * @param objectSpawns           Object spawn data
     * @param ringSpawns             Ring spawn data
     * @param ringSpriteSheet        Ring sprite sheet
     * @param levelBoundariesAddr    Address of level boundaries
     */
    public Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            LevelResourcePlan resourcePlan,
            int mapAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr) throws IOException {
        this(rom, zoneIndex, characterPaletteAddr, levelPalettesAddr, levelPalettesSize, resourcePlan,
                mapAddr, solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr, objectSpawns,
                ringSpawns, ringSpriteSheet, levelBoundariesAddr, null);
    }

    /** Resource-plan loading with an optional palette line 0 replacement (see the standard overload). */
    public Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            LevelResourcePlan resourcePlan,
            int mapAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr,
            Palette characterPaletteOverride) throws IOException {
        this(rom, zoneIndex, characterPaletteAddr, levelPalettesAddr, levelPalettesSize,
                resourcePlan, mapAddr, solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr,
                objectSpawns, ringSpawns, ringSpriteSheet, levelBoundariesAddr, characterPaletteOverride, true, false);
    }

    Sonic2Level(Rom rom,
            int zoneIndex,
            int characterPaletteAddr,
            int levelPalettesAddr,
            int levelPalettesSize,
            LevelResourcePlan resourcePlan,
            int mapAddr,
            int solidTileHeightsAddr,
            int solidTileWidthsAddr,
            int solidTilesAngleAddr,
            List<ObjectSpawn> objectSpawns,
            List<RingSpawn> ringSpawns,
            RingSpriteSheet ringSpriteSheet,
            int levelBoundariesAddr,
            Palette characterPaletteOverride, boolean publishGraphics, boolean deferTerrain) throws IOException {
        super(zoneIndex);
        this.characterPaletteOverride = characterPaletteOverride;
        loadPalettes(rom, characterPaletteAddr, levelPalettesAddr, levelPalettesSize, publishGraphics, deferTerrain);
        if (deferTerrain) {
            var source = RomByteReader.fromRom(rom);
            deferredPatterns = new PatternSource(source, 0, resourcePlan, publishGraphics);
            patterns = new Pattern[0];
            deferTerrain(new TerrainSource(source, resourcePlan,
                    0, 0, mapAddr, 0, 0, solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr));
        } else {
            loadPatternsWithPlan(rom, resourcePlan, publishGraphics);
            loadSolidTiles(rom, solidTileHeightsAddr, solidTileWidthsAddr, solidTilesAngleAddr);
            loadChunksWithPlan(rom, resourcePlan);
            loadBlocksWithPlan(rom, resourcePlan);
            loadMap(rom, mapAddr);
        }
        this.objects = List.copyOf(objectSpawns);
        this.rings = List.copyOf(ringSpawns);
        this.ringSpriteSheet = ringSpriteSheet;
        loadBoundaries(rom, levelBoundariesAddr);
    }

    List<com.openggf.level.resources.LoadOp> preparedTileDecodeOperations() {
        if (deferredPatterns == null) throw new IllegalStateException("No prepared S2 tile decode");
        return deferredPatterns.operations();
    }

    /** LoadZoneTiles (s2.asm:6471-6499) decodes tile patterns before its DMA waits. */
    void materializeTitlePatterns() throws IOException {
        var source = deferredPatterns;
        if (source == null) throw new IllegalStateException("No prepared S2 tile decode");
        try (var patternRom = Rom.fromReader(source.rom(), "S2 zone title patterns")) {
            if (source.plan() == null) loadPatterns(patternRom, source.baseAddress(), source.publishGraphics());
            else loadPatternsWithPlan(patternRom, source.plan(), source.publishGraphics());
        } finally {
            deferredPatterns = null;
        }
    }

    private void deferTerrain(TerrainSource source) {
        deferredTerrain = source;
        terrainState = TerrainState.DEFERRED;
        clearTerrain();
    }

    private void clearTerrain() {
        chunks = new Chunk[0];
        blocks = new Block[0];
        solidTiles = new SolidTile[0];
        chunkCount = 0;
        blockCount = 0;
        solidTileCount = 0;
        map = null;
    }

    /** Level_TtlCard (s2.asm:4937-4945) loads maps and collision after LoadZoneTiles returns. */
    void materializeTerrain() throws IOException {
        if (terrainState == TerrainState.COMPLETE) return;
        if (terrainState != TerrainState.DEFERRED) {
            throw new IllegalStateException("Cannot resume S2 terrain in " + terrainState);
        }
        terrainState = TerrainState.DECODING;
        var source = deferredTerrain;
        try (Rom terrainRom = Rom.fromReader(source.rom(), "S2 level terrain")) {
            loadSolidTiles(terrainRom, source.heights(), source.widths(), source.angles());
            if (source.plan() != null) {
                loadChunksWithPlan(terrainRom, source.plan());
                loadBlocksWithPlan(terrainRom, source.plan());
            } else {
                loadChunks(terrainRom, source.chunks(), source.collision(), source.alternateCollision());
                loadBlocks(terrainRom, source.blocks());
            }
            loadMap(terrainRom, source.map());
            if (deferredZonePalettes != null) {
                // loadZoneBlockMaps (s2.asm:20107-20116) installs the zone
                // lines before the next interrupt can see DrawInitialBG.
                palettes = deferredZonePalettes;
                deferredZonePalettes = null;
                publishPaletteCaches(GameServices.graphics());
            }
        } catch (IOException | RuntimeException | Error failure) {
            clearTerrain();
            terrainState = TerrainState.FAILED;
            throw failure;
        } finally {
            deferredTerrain = null;
        }
        terrainState = TerrainState.COMPLETE;
    }

    void publishTitlePalette(Rom rom, int characterPaletteAddr, boolean separateMapLoad) throws IOException {
        if (separateMapLoad) {
            // Level_LoadPal (s2.asm:4879-4882) loads both lines of Pal_BGND
            // (s2.asm:3909-3910). The two higher lines are still clear.
            deferredZonePalettes = palettes;
            var second = new Palette();
            second.fromSegaFormat(rom.readBytes(characterPaletteAddr + Palette.PALETTE_SIZE_IN_ROM,
                    Palette.PALETTE_SIZE_IN_ROM));
            palettes = new Palette[]{palettes[0], second, new Palette(), new Palette()};
        }
        publishPaletteCaches(GameServices.graphics());
    }

    private void loadPalettes(Rom rom, int characterPaletteAddr, int levelPalettesAddr,
                              int levelPalettesSize, boolean publishGraphics, boolean deferTerrain) throws IOException {
        byte[][] lines = new byte[PALETTE_COUNT][Palette.PALETTE_SIZE_IN_ROM];
        lines[0] = rom.readBytes(characterPaletteAddr, Palette.PALETTE_SIZE_IN_ROM);
        byte[] levelBytes = rom.readBytes(levelPalettesAddr, levelPalettesSize);
        int loadedPalettes = Math.min(PALETTE_COUNT - 1,
                levelBytes.length / Palette.PALETTE_SIZE_IN_ROM);
        for (int i = 0; i < loadedPalettes; i++) {
            lines[i + 1] = Arrays.copyOfRange(levelBytes,
                    i * Palette.PALETTE_SIZE_IN_ROM, (i + 1) * Palette.PALETTE_SIZE_IN_ROM);
        }
        decodePaletteLines(lines);
        if (publishGraphics) {
            applyCrossGamePalette();
            if (!deferTerrain) publishPaletteCaches(GameServices.graphics());
        }
    }

    private void decodePaletteLines(byte[][] lines) {
        palettes = new Palette[PALETTE_COUNT];
        for (int i = 0; i < PALETTE_COUNT; i++) {
            palettes[i] = new Palette();
            palettes[i].fromSegaFormat(lines[i]);
        }

        // A game patch (Knuckles in Sonic 2) owns palette line 0 outright: the
        // lock-on program's Pal_BGND carries Knuckles' colours in indices 2-5
        // and S2's universal colours elsewhere (docs/kis2/BRANCH_DIFFS.md).
        if (characterPaletteOverride != null) {
            palettes[0] = characterPaletteOverride.deepCopy();
        }
    }

    private void applyCrossGamePalette() {
        if (characterPaletteOverride == null && com.openggf.game.CrossGameFeatureProvider.isActive()) {
            // "Knuckles in Sonic 2" donation stand-in: replace palette line 0 with the
            // S2-compatible Knuckles palette from the S3K ROM (0x060BEA).
            // Only indices 2-5 differ (Knuckles' reds vs Sonic's blues);
            // indices 0-1 and 6-15 are identical to S2's Pal_SonicTails.
            String mainChar = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
            Palette hostPal = GameServices.crossGameFeatures()
                    .loadHostCompatiblePalette(mainChar);
            if (hostPal != null) {
                palettes[0] = hostPal;
            }
        }
    }

    private void publishPaletteCaches(GraphicsManager graphicsMan) {
        if (graphicsMan.isGlInitialized()) {
            for (int i = 0; i < palettes.length; i++) {
                graphicsMan.cachePaletteTexture(palettes[i], i);
            }
        }
    }

    private void loadPatterns(Rom rom, int patternsAddr, boolean publishGraphics) throws IOException {
        byte[] result;
        try (var channel = RomChannel.at(rom, patternsAddr)) {
            result = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }

        zoneTileArtByteSize = result.length;
        decodePatterns(result, false, publishGraphics);
        LOG.fine("Pattern count: " + patternCount + " (" + result.length + " bytes)");
    }

    // Loads chunks with both primary and secondary collision indices.
    private void loadChunks(Rom rom, int chunksAddr, int collisionAddr, int altCollisionAddr) throws IOException {
        final int CHUNK_BUFFER_SIZE = 0xFFFF; // 64KB
        final int SOLID_TILE_REF_BUFFER_LENGTH = 0x300;

        byte[] chunkBuffer;
        byte[] solidTileRefBuffer;
        byte[] solidTileAltRefBuffer;
        try (var channel = RomChannel.at(rom, chunksAddr)) {
            chunkBuffer = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }
        try (var channel = RomChannel.at(rom, collisionAddr)) {
            solidTileRefBuffer = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }
        try (var channel = RomChannel.at(rom, altCollisionAddr)) {
            solidTileAltRefBuffer = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }
        chunkBuffer = applyAnimatedPatternMappings(rom, chunkBuffer);

        int decodedChunkCount = chunkBuffer.length / Chunk.CHUNK_SIZE_IN_ROM;
        decodeChunks(chunkBuffer, unsignedBytes(solidTileRefBuffer, decodedChunkCount),
                unsignedBytes(solidTileAltRefBuffer, decodedChunkCount));

        LOG.fine("Chunk count: " + chunkCount + " (" + chunkBuffer.length + " bytes)");
    }

    private byte[] applyAnimatedPatternMappings(Rom rom, byte[] chunkBuffer) throws IOException {
        if (chunkBuffer == null || chunkBuffer.length == 0) {
            return chunkBuffer;
        }
        if (zoneIndex < 0 || zoneIndex >= 0x11) {
            return chunkBuffer;
        }
        int tableAddr = address(rom, Sonic2Constants.ANIM_PAT_MAPS_ADDR);
        int offset = rom.read16BitAddr(tableAddr + zoneIndex * 2);
        if (offset == 0) {
            return chunkBuffer;
        }
        int listAddr = tableAddr + offset;
        int destOffset = rom.read16BitAddr(listAddr);
        if (destOffset == 0) {
            return chunkBuffer;
        }
        int wordCount = rom.read16BitAddr(listAddr + 2);
        int wordsToCopy = wordCount + 1; // bytesToWcnt(n) = n/2 - 1
        int srcAddr = listAddr + 4;
        int maxBytes = wordsToCopy * 2;
        int requiredSize = destOffset + maxBytes;
        if (requiredSize > chunkBuffer.length) {
            chunkBuffer = Arrays.copyOf(chunkBuffer, requiredSize);
        }
        int available = Math.min(maxBytes, chunkBuffer.length - destOffset);
        if (available <= 0) {
            return chunkBuffer;
        }
        wordsToCopy = available / 2;
        for (int i = 0; i < wordsToCopy; i++) {
            int value = rom.read16BitAddr(srcAddr + i * 2L);
            int dest = destOffset + i * 2;
            chunkBuffer[dest] = (byte) ((value >> 8) & 0xFF);
            chunkBuffer[dest + 1] = (byte) (value & 0xFF);
        }
        return chunkBuffer;
    }

    /**
     * @param rom
     * @param tileHeightsAddr
     * @param anglesAddr
     * @throws IOException
     */
    private void loadSolidTiles(Rom rom, int tileHeightsAddr, int tileWidthsAddr, int anglesAddr) throws IOException {
        byte[] solidTileHeightsBuffer = rom.readBytes(tileHeightsAddr, Sonic2Constants.SOLID_TILE_MAP_SIZE);
        byte[] solidTileWidthsBuffer = rom.readBytes(tileWidthsAddr, Sonic2Constants.SOLID_TILE_MAP_SIZE);
        int count = solidTileHeightsBuffer.length / SolidTile.TILE_SIZE_IN_ROM;
        byte[] angles = new byte[count];
        for (int i = 0; i < count; i++) {
            angles[i] = rom.readByte(anglesAddr + i);
        }
        decodeSolidProfiles(solidTileHeightsBuffer, solidTileWidthsBuffer, angles);
    }

    private void decodeSolidProfiles(byte[] heights, byte[] widths, byte[] angles) throws IOException {
        if (heights.length == 0 || heights.length % SolidTile.TILE_SIZE_IN_ROM != 0
                || widths.length != heights.length
                || angles.length != heights.length / SolidTile.TILE_SIZE_IN_ROM) {
            throw new IOException("Inconsistent SolidTile data");
        }
        solidTileCount = angles.length;
        LOG.fine("how many solid tiles fit?:" + solidTileCount);
        solidTiles = new SolidTile[solidTileCount];
        for (int i = 0; i < solidTileCount; i++) {
            byte[] heightProfile = Arrays.copyOfRange(heights,
                    i * SolidTile.TILE_SIZE_IN_ROM, (i + 1) * SolidTile.TILE_SIZE_IN_ROM);
            byte[] widthProfile = Arrays.copyOfRange(widths,
                    i * SolidTile.TILE_SIZE_IN_ROM, (i + 1) * SolidTile.TILE_SIZE_IN_ROM);
            solidTiles[i] = new SolidTile(i, heightProfile, widthProfile, angles[i]);
        }

        LOG.fine("SolidTiles loaded");

    }

    private void loadBlocks(Rom rom, int blocksAddr) throws IOException {
        byte[] blockBuffer;
        try (var channel = RomChannel.at(rom, blocksAddr)) {
            blockBuffer = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }

        decodeBlocks(blockBuffer);
        LOG.fine("Block count: " + blockCount + " (" + blockBuffer.length + " bytes)");

    }

    private void loadMap(Rom rom, int mapAddr) throws IOException {
        final int MAP_BUFFER_SIZE = 0xFFFF; // 64KB

        byte[] buffer;
        try (var channel = RomChannel.at(rom, mapAddr)) {
            buffer = KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }

        if (buffer.length != MAP_LAYERS * MAP_HEIGHT * MAP_WIDTH) {
            throw new IOException("Inconsistent map data");
        }

        decodeInterleavedMap(MAP_WIDTH, MAP_HEIGHT, buffer);

        LOG.fine("Map loaded successfully. Byte count: " + buffer.length);
    }

    private void loadBoundaries(Rom rom, int levelBoundariesAddr) throws IOException {
        // Each entry is 8 bytes:
        // 0-1: minX (unsigned)
        // 2-3: maxX (unsigned)
        // 4-5: minY (signed)
        // 6-7: maxY (signed)

        setBoundaries(rom.read16BitAddr(levelBoundariesAddr),
                rom.read16BitAddr(levelBoundariesAddr + 2),
                (short) rom.read16BitAddr(levelBoundariesAddr + 4),
                (short) rom.read16BitAddr(levelBoundariesAddr + 6));
    }

    private void decodeLayerMaps(int width, int height, byte[] foreground, byte[] background) {
        byte[] interleaved = new byte[Math.multiplyExact(Math.multiplyExact(width, height), MAP_LAYERS)];
        for (int y = 0; y < height; y++) {
            int sourceRow = y * width;
            int destinationRow = y * width * MAP_LAYERS;
            System.arraycopy(foreground, sourceRow, interleaved, destinationRow, width);
            System.arraycopy(background, sourceRow, interleaved, destinationRow + width, width);
        }
        decodeInterleavedMap(width, height, interleaved);
    }

    private void decodeInterleavedMap(int width, int height, byte[] interleaved) {
        map = new Map(MAP_LAYERS, width, height, interleaved);
    }

    private void setBoundaries(int minX, int maxX, int minY, int maxY) {
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
    }

    // ===== Resource Plan-based loading methods =====

    /**
     * Loads patterns using a LevelResourcePlan, supporting overlay composition.
     *
     * <p>For zones like HTZ, this loads the base EHZ_HTZ patterns first, then
     * overlays HTZ-specific patterns at the specified offset (0x3F80 bytes).
     *
     * <p>HTZ also requires extended pattern space for dynamic art (mountains/clouds)
     * which are normally loaded by Dynamic_HTZ at runtime. We pre-fill these with
     * sky blue placeholder patterns to avoid garbled rendering.
     */
    private void loadPatternsWithPlan(Rom rom, LevelResourcePlan plan, boolean publishGraphics) throws IOException {
        ResourceLoader loader = new ResourceLoader(rom);
        // Use a large initial buffer - will be trimmed to actual size
        byte[] result = loader.loadWithOverlays(plan.getPatternOps(), 0x10000);
        // LoadZoneTiles' d3. For an overlay zone the ROM does not keep the base decode's
        // a1: it runs a second KosDec for the supplement and takes the size from there
        // (docs/s2disasm/s2.asm:6485-6494 for HTZ, :6491-6497 for WFZ), so the size is the
        // last decode's end, not the composed buffer's extent -- HTZ's supplement finishes
        // inside the EHZ base it overlays, and the ROM discards the base tail. Recorded
        // before the HTZ dynamic-art padding below, which LoadZoneTiles never uploads
        // (PatchHTZTiles owns those tiles).
        zoneTileArtByteSize = loader.lastOpEndBytes();
        decodePatterns(result, publishGraphics && zoneIndex == Sonic2Constants.ZONE_HTZ, publishGraphics);

        if (plan.hasPatternOverlays()) {
            LOG.info("Pattern count: " + patternCount + " (" + result.length + " bytes) [with overlays]");
        } else {
            LOG.fine("Pattern count: " + patternCount + " (" + result.length + " bytes)");
        }
    }

    /**
     * PatchHTZTiles equivalent: fills HTZ dynamic art pattern slots with actual
     * decompressed cliff art and uncompressed cloud art from the ROM.
     *
     * <p>Reference: s2.asm PatchHTZTiles (line 86777). The ROM decompresses
     * ArtNem_HTZCliffs and scatters 128-byte chunks to VRAM tile slots. The
     * first 24 tiles (6 strips × 4 tiles) go to $0500-$0517 (mountains).
     * Cloud art (ArtUnc_HTZClouds, 1024 bytes = 32 tiles) fills $0518-$051F
     * with the initial 8 tiles.
     *
     * <p>Dynamic_HTZ then streams position-specific mountain/cloud art every
     * frame at runtime, overwriting these initial values.
     */
    private void fillHtzDynamicArtPatterns(Rom rom, GraphicsManager graphicsMan, int startIndex) {
        try {
            if (rom == null) {
                fillEmptyPatterns(graphicsMan, startIndex);
                return;
            }

            // 1. Decompress cliff art (ArtNem_HTZCliffs → ~6KB)
            byte[] cliffArt;
            try (var ch = RomChannel.at(rom, Sonic2Constants.ART_NEM_HTZ_CLIFFS_ADDR)) {
                cliffArt = NemesisReader.decompress(ch);
            }

            // 2. Fill mountain tile slots ($0500-$0517) with the first 24 tiles
            //    from decompressed cliff art (matching PatchHTZTiles' initial frame).
            int destTile = Sonic2Constants.HTZ_MOUNTAINS_TILE_INDEX;
            int srcOff = 0;
            int mountainsFilled = 0;
            for (int i = 0; i < Sonic2Constants.HTZ_MOUNTAINS_TILE_COUNT && destTile < patternCount; i++, destTile++) {
                patterns[destTile] = new Pattern();
                if (srcOff + Pattern.PATTERN_SIZE_IN_ROM <= cliffArt.length) {
                    byte[] tile = new byte[Pattern.PATTERN_SIZE_IN_ROM];
                    System.arraycopy(cliffArt, srcOff, tile, 0, Pattern.PATTERN_SIZE_IN_ROM);
                    patterns[destTile].fromSegaFormat(tile);
                    srcOff += Pattern.PATTERN_SIZE_IN_ROM;
                    mountainsFilled++;
                } else {
                    patterns[destTile].fromSegaFormat(new byte[Pattern.PATTERN_SIZE_IN_ROM]);
                }
                if (graphicsMan != null && graphicsMan.isGlInitialized()) {
                    graphicsMan.cachePatternTexture(patterns[destTile], destTile);
                }
            }

            // 3. Load uncompressed cloud art and fill cloud tile slots ($0518-$051F)
            byte[] cloudArt = rom.readBytes(Sonic2Constants.ART_UNC_HTZ_CLOUDS_ADDR,
                    Sonic2Constants.ART_UNC_HTZ_CLOUDS_SIZE);
            destTile = Sonic2Constants.HTZ_CLOUDS_TILE_INDEX;
            srcOff = 0;
            int cloudsFilled = 0;
            for (int i = 0; i < Sonic2Constants.HTZ_CLOUDS_TILE_COUNT && destTile < patternCount; i++, destTile++) {
                patterns[destTile] = new Pattern();
                if (srcOff + Pattern.PATTERN_SIZE_IN_ROM <= cloudArt.length) {
                    byte[] tile = new byte[Pattern.PATTERN_SIZE_IN_ROM];
                    System.arraycopy(cloudArt, srcOff, tile, 0, Pattern.PATTERN_SIZE_IN_ROM);
                    patterns[destTile].fromSegaFormat(tile);
                    srcOff += Pattern.PATTERN_SIZE_IN_ROM;
                    cloudsFilled++;
                } else {
                    patterns[destTile].fromSegaFormat(new byte[Pattern.PATTERN_SIZE_IN_ROM]);
                }
                if (graphicsMan != null && graphicsMan.isGlInitialized()) {
                    graphicsMan.cachePatternTexture(patterns[destTile], destTile);
                }
            }

            // 4. Fill any remaining slots between cloud end and patternCount with empty
            for (int i = Math.max(startIndex, Sonic2Constants.HTZ_DYNAMIC_TILES_END); i < patternCount; i++) {
                if (patterns[i] == null) {
                    patterns[i] = new Pattern();
                    patterns[i].fromSegaFormat(new byte[Pattern.PATTERN_SIZE_IN_ROM]);
                    if (graphicsMan != null && graphicsMan.isGlInitialized()) {
                        graphicsMan.cachePatternTexture(patterns[i], i);
                    }
                }
            }
            // Also fill gaps between startIndex and mountain range
            for (int i = startIndex; i < Sonic2Constants.HTZ_MOUNTAINS_TILE_INDEX && i < patternCount; i++) {
                if (patterns[i] == null) {
                    patterns[i] = new Pattern();
                    patterns[i].fromSegaFormat(new byte[Pattern.PATTERN_SIZE_IN_ROM]);
                    if (graphicsMan != null && graphicsMan.isGlInitialized()) {
                        graphicsMan.cachePatternTexture(patterns[i], i);
                    }
                }
            }

            LOG.info("HTZ PatchHTZTiles: filled " + mountainsFilled + " mountain tiles from cliff art ("
                    + cliffArt.length + " bytes), " + cloudsFilled + " cloud tiles from cloud art");

        } catch (IOException e) {
            LOG.warning("Failed to load HTZ dynamic art, using empty placeholders: " + e.getMessage());
            fillEmptyPatterns(graphicsMan, startIndex);
        }
    }

    private void fillEmptyPatterns(GraphicsManager graphicsMan, int startIndex) {
        byte[] empty = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        for (int i = startIndex; i < patternCount; i++) {
            patterns[i] = new Pattern();
            patterns[i].fromSegaFormat(empty);
            if (graphicsMan != null && graphicsMan.isGlInitialized()) {
                graphicsMan.cachePatternTexture(patterns[i], i);
            }
        }
    }

    /**
     * Loads chunks (16x16 tile mappings) using a LevelResourcePlan, supporting overlay composition.
     *
     * <p>For zones like HTZ, this loads the base EHZ chunks first, then overlays
     * HTZ-specific chunks at the specified offset (0x0980 bytes). This also
     * loads the collision indices from the plan.
     */
    private void loadChunksWithPlan(Rom rom, LevelResourcePlan plan) throws IOException {
        ResourceLoader loader = new ResourceLoader(rom);

        // Load chunk data (usually single source)
        byte[] chunkBuffer = loader.loadWithOverlays(plan.getChunkOps(), 0x10000);
        chunkBuffer = applyAnimatedPatternMappings(rom, chunkBuffer);

        chunkCount = chunkBuffer.length / Chunk.CHUNK_SIZE_IN_ROM;
        if (chunkBuffer.length % Chunk.CHUNK_SIZE_IN_ROM != 0) {
            throw new IOException("Inconsistent chunk data");
        }

        // Load collision indices from the plan
        byte[] solidTileRefBuffer;
        byte[] solidTileAltRefBuffer;

        LoadOp primaryCollision = plan.getPrimaryCollision();
        LoadOp secondaryCollision = plan.getSecondaryCollision();

        if (primaryCollision != null) {
            solidTileRefBuffer = loader.loadSingle(primaryCollision);
        } else {
            solidTileRefBuffer = new byte[0];
        }

        if (secondaryCollision != null) {
            solidTileAltRefBuffer = loader.loadSingle(secondaryCollision);
        } else {
            solidTileAltRefBuffer = new byte[0];
        }

        decodeChunks(chunkBuffer, unsignedBytes(solidTileRefBuffer, chunkCount),
                unsignedBytes(solidTileAltRefBuffer, chunkCount));

        LOG.fine("Chunk count: " + chunkCount + " (" + chunkBuffer.length + " bytes)");
    }

    /**
     * Loads blocks (128x128 tile mappings) using a LevelResourcePlan, supporting overlay composition.
     *
     * <p>Most zones use shared block data without overlays (e.g., HTZ uses shared EHZ_HTZ blocks).
     * This method supports overlays for future zones that may need them.
     */
    private void loadBlocksWithPlan(Rom rom, LevelResourcePlan plan) throws IOException {
        loadBlocksWithPlan(new ResourceLoader(rom), plan);
    }

    private void loadBlocksWithPlan(ResourceLoader loader, LevelResourcePlan plan) throws IOException {

        // Load and compose block data with overlays, aligned to block size
        byte[] blockBuffer = loader.loadWithOverlaysAligned(
                plan.getBlockOps(), 0x10000, LevelConstants.BLOCK_SIZE_IN_ROM);

        decodeBlocks(blockBuffer);

        if (plan.hasBlockOverlays()) {
            LOG.info("Block count: " + blockCount + " (" + blockBuffer.length + " bytes) [with overlays]");
        } else {
            LOG.fine("Block count: " + blockCount + " (" + blockBuffer.length + " bytes)");
        }
    }

    private void decodeChunks(byte[] chunkBuffer, int[] primaryCollision,
                              int[] secondaryCollision) throws IOException {
        if (chunkBuffer.length % Chunk.CHUNK_SIZE_IN_ROM != 0) {
            throw new IOException("Inconsistent chunk data");
        }
        chunkCount = chunkBuffer.length / Chunk.CHUNK_SIZE_IN_ROM;
        if (primaryCollision.length != chunkCount || secondaryCollision.length != chunkCount) {
            throw new IllegalArgumentException("Collision index counts must exactly match chunk count " + chunkCount);
        }
        chunks = new Chunk[chunkCount];
        for (int i = 0; i < chunkCount; i++) {
            chunks[i] = new Chunk();
            byte[] data = Arrays.copyOfRange(chunkBuffer, i * Chunk.CHUNK_SIZE_IN_ROM,
                    (i + 1) * Chunk.CHUNK_SIZE_IN_ROM);
            chunks[i].fromSegaFormat(data, primaryCollision[i], secondaryCollision[i]);
        }
    }

    private void decodePatterns(byte[] data, boolean extendHtzDynamicArt,
                                boolean cacheImmediately) throws IOException {
        if (data.length % Pattern.PATTERN_SIZE_IN_ROM != 0) {
            throw new IOException("Inconsistent pattern data");
        }
        int loadedCount = data.length / Pattern.PATTERN_SIZE_IN_ROM;
        patternCount = extendHtzDynamicArt
                ? Math.max(loadedCount, Sonic2Constants.HTZ_DYNAMIC_TILES_END)
                : loadedCount;
        patterns = new Pattern[patternCount];
        GraphicsManager graphicsMan = cacheImmediately || extendHtzDynamicArt
                ? GameServices.graphics() : null;
        // One atlas batch for the level's tiles: each page uploads once, not once per tile.
        if (graphicsMan != null) {
            graphicsMan.beginPatternAtlasBatch();
        }
        try {
            for (int i = 0; i < loadedCount; i++) {
                patterns[i] = new Pattern();
                patterns[i].fromSegaFormat(Arrays.copyOfRange(data,
                        i * Pattern.PATTERN_SIZE_IN_ROM, (i + 1) * Pattern.PATTERN_SIZE_IN_ROM));
                if (graphicsMan != null && cacheImmediately && graphicsMan.isGlInitialized()) {
                    graphicsMan.cachePatternTexture(patterns[i], i);
                }
            }
            if (extendHtzDynamicArt && patternCount > loadedCount) {
                fillHtzDynamicArtPatterns(GameServices.rom().getRom(), graphicsMan, loadedCount);
            }
        } finally {
            if (graphicsMan != null) {
                graphicsMan.endPatternAtlasBatch();
            }
        }
    }

    void extendHtzDynamicArt(Rom rom) {
        if (zoneIndex == Sonic2Constants.ZONE_HTZ && patternCount < Sonic2Constants.HTZ_DYNAMIC_TILES_END) {
            int loadedCount = patternCount;
            patternCount = Sonic2Constants.HTZ_DYNAMIC_TILES_END;
            patterns = Arrays.copyOf(patterns, patternCount);
            fillHtzDynamicArtPatterns(rom, null, loadedCount);
        }
    }

    void finishPreparedLoad(Rom rom) {
        applyCrossGamePalette();
        extendHtzDynamicArt(rom);

        GraphicsManager graphics = GameServices.graphics();
        publishPaletteCaches(graphics);
        if (!graphics.isGlInitialized()) {
            return;
        }
        graphics.beginPatternAtlasBatch();
        try {
            for (int i = 0; i < patternCount; i++) {
                graphics.cachePatternTexture(patterns[i], i);
            }
        } finally {
            graphics.endPatternAtlasBatch();
        }
    }

    private void decodeBlocks(byte[] data) throws IOException {
        if (data.length % LevelConstants.BLOCK_SIZE_IN_ROM != 0) {
            throw new IOException("Inconsistent block data");
        }
        blockCount = data.length / LevelConstants.BLOCK_SIZE_IN_ROM;
        blocks = new Block[blockCount];
        for (int i = 0; i < blockCount; i++) {
            blocks[i] = new Block();
            blocks[i].fromSegaFormat(Arrays.copyOfRange(data,
                    i * LevelConstants.BLOCK_SIZE_IN_ROM, (i + 1) * LevelConstants.BLOCK_SIZE_IN_ROM));
        }
        if (blockCount > 0) {
            blocks[0] = new Block();
        }
    }

    private static int[] unsignedBytes(byte[] data, int count) {
        int[] decoded = new int[count];
        for (int i = 0; i < Math.min(data.length, count); i++) {
            decoded[i] = Byte.toUnsignedInt(data[i]);
        }
        return decoded;
    }

}
