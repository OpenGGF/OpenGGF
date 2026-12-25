package com.openggf.editor.welcome;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectLevel;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.SourceStages;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.MutableLevel;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Playable starting templates built purely from the selected host game's own ROM blocks and chunks
 * through the existing blank/clone library paths. Never fabricates pixel art or custom collision
 * profiles; omits any shape a host's flat-authored library cannot represent faithfully.
 */
public final class EditorStarterTemplates {
    public enum Template {
        FLAT_GROUND,
        HILLS,
        SKY_PLATFORMS,
        LOOP_RUN,
        EMPTY,
        STOCK_COPY;

        public String label() {
            return switch (this) {
                case FLAT_GROUND -> UiMessages.text("editor.welcome.template.flat_ground");
                case HILLS -> UiMessages.text("editor.welcome.template.hills");
                case SKY_PLATFORMS -> UiMessages.text("editor.welcome.template.sky_platforms");
                case LOOP_RUN -> UiMessages.text("editor.welcome.template.loop_run");
                case EMPTY -> UiMessages.text("editor.welcome.template.empty");
                case STOCK_COPY -> UiMessages.text("editor.welcome.template.stock_copy");
            };
        }

        public String note() {
            return switch (this) {
                case FLAT_GROUND -> UiMessages.text("editor.welcome.template.flat_ground_note");
                case HILLS -> UiMessages.text("editor.welcome.template.hills_note");
                case SKY_PLATFORMS -> UiMessages.text("editor.welcome.template.sky_platforms_note");
                case LOOP_RUN -> UiMessages.text("editor.welcome.template.loop_run_note");
                case EMPTY -> UiMessages.text("editor.welcome.template.empty_note");
                case STOCK_COPY -> UiMessages.text("editor.welcome.template.stock_copy_note");
            };
        }

        public String defaultName() {
            return switch (this) {
                case FLAT_GROUND -> UiMessages.text("editor.welcome.default_name.flat_ground");
                case HILLS -> UiMessages.text("editor.welcome.default_name.hills");
                case SKY_PLATFORMS -> UiMessages.text("editor.welcome.default_name.sky_platforms");
                case LOOP_RUN -> UiMessages.text("editor.welcome.default_name.loop_run");
                case EMPTY -> UiMessages.text("editor.welcome.default_name.empty");
                case STOCK_COPY -> UiMessages.text("editor.welcome.default_name.stock_copy");
            };
        }
    }

    private static final int COURSE_WIDTH_PX = 2048;
    private static final int COURSE_HEIGHT_PX = 768;
    private static final int FLOOR_Y = 512;

    private EditorStarterTemplates() { }

    /**
     * Templates available for {@code game}.
     * <ul>
     *   <li>Sonic 1 omits {@link Template#LOOP_RUN} because S1's single-path loops rely on native
     *       collision-block remapping ({@code resolveCollisionBlockIndex}), which flat authored
     *       projects explicitly reject.</li>
     *   <li>Sonic CD uses native stage-backed projects, so only {@link Template#STOCK_COPY} applies.</li>
     * </ul>
     */
    public static List<Template> availableFor(GameId game) {
        Objects.requireNonNull(game, "game");
        return switch (game) {
            case S1 -> List.of(Template.FLAT_GROUND, Template.HILLS, Template.SKY_PLATFORMS,
                    Template.EMPTY, Template.STOCK_COPY);
            case S2, S3K -> List.of(Template.FLAT_GROUND, Template.HILLS, Template.SKY_PLATFORMS,
                    Template.LOOP_RUN, Template.EMPTY, Template.STOCK_COPY);
            case SCD -> List.of(Template.STOCK_COPY);
            case STANDALONE -> List.of();
        };
    }

    public static boolean isSupported(GameId game, Template template) {
        return availableFor(game).contains(template);
    }

    /** Builds a playable project document for {@code template} using {@code rawLibrary} from {@code zone}/{@code act}. */
    public static EditorProjectDocument build(
            GameModule module,
            Level rawLibrary,
            int zone,
            int act,
            String sourceFingerprint,
            Template template,
            String name) throws IOException {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(rawLibrary, "rawLibrary");
        Objects.requireNonNull(sourceFingerprint, "sourceFingerprint");
        Objects.requireNonNull(template, "template");
        GameId game = module.getGameId();
        if (!isSupported(game, template)) {
            throw new IllegalArgumentException("Template " + template + " is not supported for " + game.code());
        }
        String resolvedName = (name == null || name.isBlank()) ? template.defaultName() : name.strip();

        if (template == Template.STOCK_COPY) {
            return buildStockCopy(module, rawLibrary, zone, act, sourceFingerprint, resolvedName);
        }

        Level authoringLib = LevelObjectArt.authoringLibrary(rawLibrary, module.getObjectArtProvider());
        int blockPx = authoringLib.getBlockPixelSize();
        int widthBlocks = Math.max(4, COURSE_WIDTH_PX / blockPx);
        int heightBlocks = Math.max(3, COURSE_HEIGHT_PX / blockPx);

        EditorProjectLevel blank = EditorProjectLevel.blank(authoringLib, widthBlocks, heightBlocks);
        ModObjectZoneSet family = game == GameId.S3K
                ? ModObjectZoneSet.valueOf((authoringLib instanceof Sonic3kLevel nativeLevel
                        ? nativeLevel.getObjectZoneSet() : S3kZoneSet.forZone(authoringLib.getZoneIndex())).name())
                : null;

        int pixelWidth = widthBlocks * blockPx;
        int pixelHeight = heightBlocks * blockPx;
        int maxX = Math.max(0, pixelWidth - 320);
        int maxY = Math.max(0, pixelHeight - 224);
        int startX = 96;
        int startY = template == Template.EMPTY ? Math.min(256, maxY) : FLOOR_Y - 32;

        EditorProjectMetadata metadata = new EditorProjectMetadata(
                game, resolvedName, zone, act, sourceFingerprint,
                startX, startY, 0, maxX, 0, maxY,
                exportMusic(module.getZoneRegistry().getMusicReference(zone, act)), family,
                SourceStages.settings(module, authoringLib, zone, act, false));

        SourceStages.settleColors(blank, metadata);
        EditorProjectDocument document = EditorProjectDocument.create(metadata, blank);
        if (template == Template.EMPTY) {
            return document;
        }

        MutableLevel level = document.level();
        int emptyBlock = Byte.toUnsignedInt(level.getMap().getValue(0, 0, 0));
        int emptyChunk = findEmptyChunk(level, emptyBlock);
        ChunkPalette chunks = inspectChunks(level, emptyBlock, emptyChunk);
        BlockAllocator allocator = new BlockAllocator(level, emptyBlock);

        switch (template) {
            case FLAT_GROUND -> buildFlatGround(document, level, chunks, allocator, game);
            case HILLS -> buildHills(document, level, chunks, allocator, game);
            case SKY_PLATFORMS -> buildSkyPlatforms(document, level, chunks, allocator, game);
            case LOOP_RUN -> buildLoopRun(document, level, rawLibrary, authoringLib, chunks, allocator, game);
            default -> { }
        }
        document.markStartedFromTemplate();
        return document;
    }

    private static EditorProjectDocument buildStockCopy(
            GameModule module, Level rawLibrary, int zone, int act, String fingerprint, String name) throws IOException {
        Level source = rawLibrary;
        if (!(source instanceof com.openggf.game.internal.NativeProjectLevel)
                && !(source instanceof MutableLevel)
                && !(source instanceof EditorProjectLevel)) {
            source = LevelObjectArt.authoringLibrary(source, module.getObjectArtProvider());
        }
        var zones = module.getZoneRegistry();
        int[] start = source instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                ? nativeLevel.nativeProjectStart() : zones.getStartPosition(zone, act);
        ModObjectZoneSet family = module.getGameId() == GameId.S3K
                ? ModObjectZoneSet.valueOf((source instanceof Sonic3kLevel nativeLevel
                        ? nativeLevel.getObjectZoneSet() : S3kZoneSet.forZone(source.getZoneIndex())).name())
                : null;
        var metadata = new EditorProjectMetadata(module.getGameId(), name, zone, act, fingerprint,
                start[0], start[1], source.getMinX(), source.getMaxX(), source.getMinY(), source.getMaxY(),
                exportMusic(zones.getMusicReference(zone, act)), family,
                SourceStages.settings(module, source, zone, act, true));
        return EditorProjectDocument.cloneLevel(metadata, source);
    }

    // ------------------------------------------------------------------ Flat ground

    private static void buildFlatGround(
            EditorProjectDocument document, MutableLevel level, ChunkPalette chunks,
            BlockAllocator allocator, GameId game) {
        int blockPx = level.getBlockPixelSize();
        int floorRow = FLOOR_Y / blockPx;
        int w = level.getMap().getWidth();
        int h = level.getMap().getHeight();

        int surfaceBlock = composeSolidSurfaceBlock(level, chunks, allocator, 0);
        int fillBlock = composeFullSolidBlock(level, chunks, allocator);

        for (int bx = 0; bx < w; bx++) {
            level.setBlockInMap(0, bx, floorRow, surfaceBlock);
            for (int by = floorRow + 1; by < h; by++) {
                level.setBlockInMap(0, bx, by, fillBlock);
            }
        }
        placeRingRow(level, 320, FLOOR_Y - 24, 32, 8);
        placeRingRow(level, 960, FLOOR_Y - 24, 32, 6);
        placeGoal(document, level, game, document.metadata().maxX() + 184, FLOOR_Y - 32);
    }

    // ------------------------------------------------------------------ Hills

    private static void buildHills(
            EditorProjectDocument document, MutableLevel level, ChunkPalette chunks,
            BlockAllocator allocator, GameId game) {
        int blockPx = level.getBlockPixelSize();
        int side = level.getChunksPerBlockSide();
        int floorRow = FLOOR_Y / blockPx;
        int w = level.getMap().getWidth();
        int h = level.getMap().getHeight();

        int surfaceBlock = composeSolidSurfaceBlock(level, chunks, allocator, 0);
        int fillBlock = composeFullSolidBlock(level, chunks, allocator);

        // Fill base flat floor across the entire course so start and finish are seamless.
        for (int bx = 0; bx < w; bx++) {
            level.setBlockInMap(0, bx, floorRow, surfaceBlock);
            for (int by = floorRow + 1; by < h; by++) {
                level.setBlockInMap(0, bx, by, fillBlock);
            }
        }

        // Compose gentle sloped hill blocks above floorRow (rise 1 chunk = 16 px or 2 chunks = 32 px
        // using real slope chunks from the host's library when available, else smooth 1-chunk steps).
        int upBlock = composeHillBlock(level, chunks, allocator, HillShape.RISE_LEFT_TO_RIGHT);
        int crestBlock = composeHillBlock(level, chunks, allocator, HillShape.CREST);
        int downBlock = composeHillBlock(level, chunks, allocator, HillShape.FALL_LEFT_TO_RIGHT);

        // Place two rolling hills along the middle of the 2048 px course, above floorRow.
        int hillRow = Math.max(0, floorRow - 1);
        if (side == 8) {
            // S2/S3K: 16 blocks wide (128 px each). Start at bx=0..2, Hill 1 at bx=3..6, valley 7..8, Hill 2 at 9..11, finish 12..15.
            placeHillSpan(level, hillRow, 3, upBlock, crestBlock, crestBlock, downBlock);
            placeHillSpan(level, hillRow, 9, upBlock, crestBlock, downBlock);
            placeRingArc(level, 3 * 128 + 128, FLOOR_Y - 64, 32, 7);
            placeRingArc(level, 9 * 128 + 96, FLOOR_Y - 64, 32, 5);
        } else {
            // S1: 8 blocks wide (256 px each). Start at bx=0..1, Hill at bx=2..4, finish at 5..7.
            placeHillSpan(level, hillRow, 2, upBlock, crestBlock, downBlock);
            placeRingArc(level, 2 * 256 + 160, FLOOR_Y - 64, 32, 7);
        }

        placeGoal(document, level, game, document.metadata().maxX() + 184, FLOOR_Y - 32);
    }

    private static void placeHillSpan(MutableLevel level, int row, int startBx, int... blockIds) {
        for (int i = 0; i < blockIds.length; i++) {
            int bx = startBx + i;
            if (bx >= 0 && bx < level.getMap().getWidth()) {
                level.setBlockInMap(0, bx, row, blockIds[i]);
            }
        }
    }

    // ------------------------------------------------------------------ Sky platforms

    private static void buildSkyPlatforms(
            EditorProjectDocument document, MutableLevel level, ChunkPalette chunks,
            BlockAllocator allocator, GameId game) {
        int blockPx = level.getBlockPixelSize();
        int side = level.getChunksPerBlockSide();
        int floorRow = FLOOR_Y / blockPx;
        int w = level.getMap().getWidth();
        int h = level.getMap().getHeight();

        // Thin 2-chunk-tall (32 px) sky deck block at top of floorRow.
        int fullDeck = composeDeckBlock(level, chunks, allocator, 0, side, 0, 2);
        // Elevated deck (3 chunks = 48 px higher, sits in row above floorRow at its bottom!).
        int raisedDeck = composeDeckBlock(level, chunks, allocator, 1, side - 1, side - 3, 2);
        // Split island block with a comfortable 48 px (3-chunk) gap in the middle for S1's 256 px blocks,
        // or a left/right edge block with 32 px gap on each side for S2/S3K's 128 px blocks.
        int islandBlock = side == 16
                ? composeSplitIsland16(level, chunks, allocator)
                : composeDeckBlock(level, chunks, allocator, 1, side - 1, 0, 2);

        // Starting island & finish runway are solid decks so start and goal walk-off never fall.
        if (side == 8) {
            // 16 blocks x 128 px = 2048 px.
            level.setBlockInMap(0, 0, floorRow, fullDeck);
            level.setBlockInMap(0, 1, floorRow, fullDeck);
            level.setBlockInMap(0, 2, floorRow, islandBlock);
            level.setBlockInMap(0, 3, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 4, floorRow, islandBlock);
            level.setBlockInMap(0, 5, floorRow, islandBlock);
            level.setBlockInMap(0, 6, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 7, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 8, floorRow, islandBlock);
            level.setBlockInMap(0, 9, floorRow, islandBlock);
            level.setBlockInMap(0, 10, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 11, floorRow, fullDeck);
            for (int bx = 12; bx < w; bx++) {
                level.setBlockInMap(0, bx, floorRow, fullDeck);
            }
        } else {
            // S1: 8 blocks x 256 px = 2048 px. Every gap is <= 64 px so jumping is effortless!
            level.setBlockInMap(0, 0, floorRow, fullDeck);
            level.setBlockInMap(0, 1, floorRow, islandBlock);
            level.setBlockInMap(0, 2, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 3, floorRow, islandBlock);
            level.setBlockInMap(0, 4, floorRow - 1, raisedDeck);
            level.setBlockInMap(0, 5, floorRow, islandBlock);
            level.setBlockInMap(0, 6, floorRow, fullDeck);
            level.setBlockInMap(0, 7, floorRow, fullDeck);
        }

        placeRingArc(level, 384, FLOOR_Y - 76, 32, 5);
        placeRingArc(level, 864, FLOOR_Y - 76, 32, 5);
        placeRingArc(level, 1344, FLOOR_Y - 76, 32, 5);
        placeGoal(document, level, game, document.metadata().maxX() + 184, FLOOR_Y - 32);
    }

    // ------------------------------------------------------------------ Loop run (S2 & S3K)

    private static void buildLoopRun(
            EditorProjectDocument document, MutableLevel level, Level rawLibrary, Level authoringLib,
            ChunkPalette chunks, BlockAllocator allocator, GameId game) {
        int blockPx = level.getBlockPixelSize();
        int floorRow = FLOOR_Y / blockPx;
        int w = level.getMap().getWidth();
        int h = level.getMap().getHeight();

        int surfaceBlock = composeSolidSurfaceBlock(level, chunks, allocator, 0);
        int fillBlock = composeFullSolidBlock(level, chunks, allocator);

        // Long flat lead-in runway (bx = 0..5 -> 768 px) so Sonic hits full running speed,
        // and full flat finish runway after the loop through the right edge of the map.
        for (int bx = 0; bx < w; bx++) {
            level.setBlockInMap(0, bx, floorRow, surfaceBlock);
            for (int by = floorRow + 1; by < h; by++) {
                level.setBlockInMap(0, bx, by, fillBlock);
            }
        }

        // Try to transplant a genuine, contiguous 2x2 loop + path-swapper from the host's stock act!
        boolean placedNativeLoop = tryPlaceNativeLoop(level, rawLibrary, authoringLib, game, 6, floorRow - 2);
        if (!placedNativeLoop) {
            // Fallback: build a high-speed rolling dip/archway from the host's real slope blocks
            // so the course stays thrilling and 100% completable even on non-standard ROM libraries.
            int upBlock = composeHillBlock(level, chunks, allocator, HillShape.RISE_LEFT_TO_RIGHT);
            int crestBlock = composeHillBlock(level, chunks, allocator, HillShape.CREST);
            int downBlock = composeHillBlock(level, chunks, allocator, HillShape.FALL_LEFT_TO_RIGHT);
            placeHillSpan(level, Math.max(0, floorRow - 1), 6, upBlock, crestBlock, crestBlock, downBlock);
        }

        placeRingRow(level, 256, FLOOR_Y - 24, 32, 8);
        placeRingRow(level, 1280, FLOOR_Y - 24, 32, 6);
        placeGoal(document, level, game, document.metadata().maxX() + 184, FLOOR_Y - 32);
    }

    /**
     * Locates a genuine loop + path-swapper in the stock S2/S3K map and stamps its blocks (and
     * path-swapper object) onto the blank course at {@code (destBx, destTopBy)} so its bottom
     * aligns flush with {@code floorRow}.
     */
    private static boolean tryPlaceNativeLoop(
            MutableLevel target, Level raw, Level authoringLib, GameId game, int destBx, int destTopBy) {
        if (destTopBy < 0 || destBx + 2 >= target.getMap().getWidth()) return false;
        int swapperId = game == GameId.S2 ? 0x03 : game == GameId.S3K ? 0x01 : -1;
        if (swapperId < 0) return false;
        int blockPx = raw.getBlockPixelSize();
        if (blockPx != 128 || target.getBlockPixelSize() != 128) return false;

        // Build mapping from authoringLib block index -> compacted blank block index by matching chunk composition.
        int[] blockMap = matchCompactedBlocks(authoringLib, target);

        // Search stock path-swappers for one sitting inside a clean 2x2 loop (blocks containing both
        // primary and secondary solidity with V-flipped upper loop curves).
        for (ObjectSpawn swapper : raw.getObjects()) {
            if (swapper.objectKey() != null || swapper.objectId() != swapperId) continue;
            int sx = swapper.x() / blockPx;
            int sy = swapper.y() / blockPx;
            // Try candidate 2x2 windows containing the swapper in the upper half of the loop.
            for (int topY = Math.max(0, sy - 1); topY <= sy; topY++) {
                for (int leftX = Math.max(0, sx - 1); leftX <= sx; leftX++) {
                    if (leftX + 1 >= raw.getMap().getWidth() || topY + 1 >= raw.getMap().getHeight()) continue;
                    int b00 = Byte.toUnsignedInt(raw.getMap().getValue(0, leftX, topY));
                    int b10 = Byte.toUnsignedInt(raw.getMap().getValue(0, leftX + 1, topY));
                    int b01 = Byte.toUnsignedInt(raw.getMap().getValue(0, leftX, topY + 1));
                    int b11 = Byte.toUnsignedInt(raw.getMap().getValue(0, leftX + 1, topY + 1));
                    if (!isMapped(blockMap, b00) || !isMapped(blockMap, b10)
                            || !isMapped(blockMap, b01) || !isMapped(blockMap, b11)) continue;
                    if (!looksLikeLoop2x2(raw, b00, b10, b01, b11)) continue;

                    // Stamp the 2x2 loop directly onto the runway!
                    target.setBlockInMap(0, destBx, destTopBy, blockMap[b00]);
                    target.setBlockInMap(0, destBx + 1, destTopBy, blockMap[b10]);
                    target.setBlockInMap(0, destBx, destTopBy + 1, blockMap[b01]);
                    target.setBlockInMap(0, destBx + 1, destTopBy + 1, blockMap[b11]);

                    // Copy all path-swappers inside that 2x2 window at their exact relative offset.
                    int nextId = nextObjectId(target);
                    int winLeftPx = leftX * blockPx;
                    int winTopPx = topY * blockPx;
                    int destLeftPx = destBx * blockPx;
                    int destTopPx = destTopBy * blockPx;
                    for (ObjectSpawn obj : raw.getObjects()) {
                        if (obj.objectKey() != null || obj.objectId() != swapperId) continue;
                        if (obj.x() >= winLeftPx - 16 && obj.x() <= winLeftPx + 2 * blockPx + 16
                                && obj.y() >= winTopPx - 16 && obj.y() <= winTopPx + 2 * blockPx + 16) {
                            int nx = destLeftPx + (obj.x() - winLeftPx);
                            int ny = destTopPx + (obj.y() - winTopPx);
                            target.addObjectSpawn(new ObjectSpawn(nx, ny, obj.objectId(), obj.subtype(),
                                    obj.renderFlags(), obj.respawnTracked(), obj.rawYWord(), nextId++));
                        }
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isMapped(int[] blockMap, int index) {
        return index >= 0 && index < blockMap.length && blockMap[index] >= 0;
    }

    private static boolean looksLikeLoop2x2(Level raw, int b00, int b10, int b01, int b11) {
        // Upper loop blocks have V-flipped solid chunks (ceiling curves); lower blocks have dual-path
        // floor entry/exit chunks and flat floor along the bottom edge (row 7) to meet our flat runway!
        if (!hasFlippedSolidChunks(raw, b00) || !hasFlippedSolidChunks(raw, b10)) return false;
        if (!hasDualPathSolidity(raw, b01) && !hasDualPathSolidity(raw, b11)) return false;
        return hasBottomEdgeFloor(raw, b01) && hasBottomEdgeFloor(raw, b11);
    }

    private static boolean hasFlippedSolidChunks(Level level, int blockIndex) {
        if (blockIndex >= level.getBlockCount()) return false;
        Block blk = level.getBlock(blockIndex);
        int side = blk.getGridSide();
        int count = 0;
        for (int cy = 0; cy < side; cy++) {
            for (int cx = 0; cx < side; cx++) {
                ChunkDesc d = blk.getChunkDesc(cx, cy);
                if (d.getVFlip() && (d.hasPrimarySolidity() || d.hasSecondarySolidity())) count++;
            }
        }
        return count >= 4;
    }

    private static boolean hasDualPathSolidity(Level level, int blockIndex) {
        if (blockIndex >= level.getBlockCount()) return false;
        Block blk = level.getBlock(blockIndex);
        int side = blk.getGridSide();
        boolean primaryOnly = false;
        boolean secondaryOnly = false;
        for (int cy = 0; cy < side; cy++) {
            for (int cx = 0; cx < side; cx++) {
                ChunkDesc d = blk.getChunkDesc(cx, cy);
                if (d.hasPrimarySolidity() && !d.hasSecondarySolidity()) primaryOnly = true;
                if (d.hasSecondarySolidity() && !d.hasPrimarySolidity()) secondaryOnly = true;
            }
        }
        return primaryOnly && secondaryOnly;
    }

    private static boolean hasBottomEdgeFloor(Level level, int blockIndex) {
        if (blockIndex >= level.getBlockCount()) return false;
        Block blk = level.getBlock(blockIndex);
        int side = blk.getGridSide();
        int bottomRow = side - 1;
        int solidCount = 0;
        for (int cx = 0; cx < side; cx++) {
            ChunkDesc d = blk.getChunkDesc(cx, bottomRow);
            if (d.hasPrimarySolidity() || d.hasSecondarySolidity()) solidCount++;
        }
        return solidCount >= side - 2;
    }

    private static int[] matchCompactedBlocks(Level source, MutableLevel target) {
        int[] chunkMap = new int[source.getChunkCount()];
        Arrays.fill(chunkMap, -1);
        for (int sc = 0; sc < source.getChunkCount(); sc++) {
            int[] state = source.getChunk(sc).saveState();
            for (int tc = 0; tc < target.getChunkCount(); tc++) {
                if (Arrays.equals(state, target.getChunk(tc).saveState())) {
                    chunkMap[sc] = tc;
                    break;
                }
            }
        }
        int[] blockMap = new int[source.getBlockCount()];
        Arrays.fill(blockMap, -1);
        for (int sb = 0; sb < source.getBlockCount(); sb++) {
            int[] srcState = source.getBlock(sb).saveState();
            int[] remapped = new int[srcState.length];
            boolean ok = true;
            for (int i = 0; i < srcState.length; i++) {
                int ci = srcState[i] & 0x3FF;
                if (ci >= chunkMap.length || chunkMap[ci] < 0) { ok = false; break; }
                remapped[i] = (srcState[i] & ~0x3FF) | chunkMap[ci];
            }
            if (!ok) continue;
            for (int tb = 0; tb < target.getBlockCount(); tb++) {
                if (Arrays.equals(remapped, target.getBlock(tb).saveState())) {
                    blockMap[sb] = tb;
                    break;
                }
            }
        }
        return blockMap;
    }

    // ------------------------------------------------------------------ Block & chunk composition from host library

    private record ChunkPalette(int emptyChunk, int surfaceChunk, int fillChunk, int slopeUpChunk, int slopeDownChunk) { }

    private enum HillShape { RISE_LEFT_TO_RIGHT, CREST, FALL_LEFT_TO_RIGHT }

    private static int findEmptyChunk(MutableLevel level, int emptyBlock) {
        return level.getBlock(emptyBlock).getChunkDesc(0, 0).getChunkIndex();
    }

    private static ChunkPalette inspectChunks(MutableLevel level, int emptyBlock, int emptyChunk) {
        int side = level.getChunksPerBlockSide();
        int surfaceChunk = -1;
        int fillChunk = -1;
        int slopeUpChunk = -1;
        int slopeDownChunk = -1;
        int bestUpScore = -1;
        int bestDownScore = -1;

        // First prefer chunks that actually appear in the host's blocks with real visible art and flat/sloped solidity.
        for (int b = 0; b < level.getBlockCount(); b++) {
            if (b == emptyBlock) continue;
            Block blk = level.getBlock(b);
            for (int cy = 0; cy < side; cy++) {
                for (int cx = 0; cx < side; cx++) {
                    ChunkDesc desc = blk.getChunkDesc(cx, cy);
                    if (!desc.hasPrimarySolidity()) continue;
                    int ci = desc.getChunkIndex();
                    if (ci == emptyChunk || ci >= level.getChunkCount()) continue;
                    if (!hasVisiblePixels(level, ci)) continue;
                    int solidIdx = level.getChunk(ci).getSolidTileIndex();
                    if (solidIdx <= 0 || solidIdx >= level.getSolidTileCount()) continue;
                    SolidTile tile = level.getSolidTile(solidIdx);
                    int angle = tile.getAngle() & 0xFF;
                    boolean flatFull = (angle == 0 || angle == 0xFF) && isFullHeight(tile);
                    if (flatFull && !desc.getVFlip()) {
                        if (surfaceChunk < 0 && cy == 0) surfaceChunk = ci;
                        if (fillChunk < 0 && cy > 0) fillChunk = ci;
                    }
                    if (!desc.getHFlip() && !desc.getVFlip()) {
                        int hL = tile.heights[0] & 0xFF;
                        int hR = tile.heights[15] & 0xFF;
                        if (hL > 0 && hL <= 16 && hR > 0 && hR <= 16) {
                            if (hR > hL && hR >= 12 && hL <= 10 && angle >= 0xD0 && angle <= 0xFA) {
                                int score = (hR - hL) + (hR == 16 ? 10 : 0);
                                if (score > bestUpScore) { bestUpScore = score; slopeUpChunk = ci; }
                            }
                            if (hL > hR && hL >= 12 && hR <= 10 && angle >= 0x06 && angle <= 0x30) {
                                int score = (hL - hR) + (hL == 16 ? 10 : 0);
                                if (score > bestDownScore) { bestDownScore = score; slopeDownChunk = ci; }
                            }
                        }
                    }
                }
            }
        }

        // Fallbacks if a library's flat chunks were only at non-zero rows or vice versa.
        if (surfaceChunk < 0) surfaceChunk = fillChunk;
        if (fillChunk < 0) fillChunk = surfaceChunk;
        if (surfaceChunk < 0) {
            surfaceChunk = composeFallbackFlatChunk(level, emptyBlock, emptyChunk);
            fillChunk = surfaceChunk;
        }
        return new ChunkPalette(emptyChunk, surfaceChunk, fillChunk, slopeUpChunk, slopeDownChunk);
    }

    private static int composeFallbackFlatChunk(MutableLevel level, int emptyBlock, int emptyChunk) {
        int solid = -1;
        for (int i = 1; i < level.getSolidTileCount(); i++) {
            SolidTile tile = level.getSolidTile(i);
            int ang = tile.getAngle() & 0xFF;
            if ((ang == 0 || ang == 0xFF) && isFullHeight(tile)) { solid = i; break; }
        }
        if (solid < 0) solid = Math.min(1, level.getSolidTileCount() - 1);
        int pattern = 0;
        for (int p = 0; p < Math.min(2048, level.getPatternCount()); p++) {
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                if (level.getPattern(p).getPixel(x, y) != 0) { pattern = p; break; }
            }
            if (pattern != 0) break;
        }
        Set<Integer> reserved = usedChunksInBlock(level, emptyBlock);
        for (int c = level.getChunkCount() - 1; c >= 0; c--) {
            if (c != emptyChunk && !reserved.contains(c)) {
                int pDesc = pattern | 0x4000;
                level.restoreChunkState(c, new int[]{pDesc, pDesc, pDesc, pDesc, solid, solid});
                return c;
            }
        }
        return Math.max(0, level.getChunkCount() - 1);
    }

    private static boolean isFullHeight(SolidTile tile) {
        for (byte h : tile.heights) {
            if (Math.abs((int) h) != 16) return false;
        }
        return true;
    }

    private static boolean hasVisiblePixels(MutableLevel level, int chunkIndex) {
        Chunk chunk = level.getChunk(chunkIndex);
        for (int py = 0; py < 2; py++) {
            for (int px = 0; px < 2; px++) {
                int pat = chunk.getPatternDesc(px, py).getPatternIndex();
                if (pat < 0 || pat >= level.getPatternCount()) continue;
                var pattern = level.getPattern(pat);
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        if (pattern.getPixel(x, y) != 0) return true;
                    }
                }
            }
        }
        return false;
    }

    private static Set<Integer> usedChunksInBlock(MutableLevel level, int blockIndex) {
        Set<Integer> used = new HashSet<>();
        Block blk = level.getBlock(blockIndex);
        for (int y = 0; y < blk.getGridSide(); y++) {
            for (int x = 0; x < blk.getGridSide(); x++) {
                used.add(blk.getChunkDesc(x, y).getChunkIndex());
            }
        }
        return used;
    }

    private static int solidDesc(int chunkIndex) {
        return (chunkIndex & 0x3FF) | 0xF000;
    }

    private static int topSolidDesc(int chunkIndex) {
        return (chunkIndex & 0x3FF) | 0x5000;
    }

    private static int composeSolidSurfaceBlock(MutableLevel level, ChunkPalette chunks, BlockAllocator allocator, int startRow) {
        int side = level.getChunksPerBlockSide();
        int[] state = new int[side * side];
        Arrays.fill(state, chunks.emptyChunk());
        for (int cy = startRow; cy < side; cy++) {
            int desc = solidDesc(cy == startRow ? chunks.surfaceChunk() : chunks.fillChunk());
            for (int cx = 0; cx < side; cx++) state[cy * side + cx] = desc;
        }
        return allocator.allocate(state);
    }

    private static int composeFullSolidBlock(MutableLevel level, ChunkPalette chunks, BlockAllocator allocator) {
        int side = level.getChunksPerBlockSide();
        int[] state = new int[side * side];
        Arrays.fill(state, solidDesc(chunks.fillChunk()));
        return allocator.allocate(state);
    }

    private static int composeDeckBlock(
            MutableLevel level, ChunkPalette chunks, BlockAllocator allocator,
            int colStart, int colEnd, int rowStart, int thicknessRows) {
        int side = level.getChunksPerBlockSide();
        int[] state = new int[side * side];
        Arrays.fill(state, chunks.emptyChunk());
        for (int cy = rowStart; cy < Math.min(side, rowStart + thicknessRows); cy++) {
            int desc = cy == rowStart ? solidDesc(chunks.surfaceChunk()) : solidDesc(chunks.fillChunk());
            for (int cx = Math.max(0, colStart); cx < Math.min(side, colEnd); cx++) {
                state[cy * side + cx] = desc;
            }
        }
        return allocator.allocate(state);
    }

    private static int composeSplitIsland16(MutableLevel level, ChunkPalette chunks, BlockAllocator allocator) {
        int side = level.getChunksPerBlockSide();
        int[] state = new int[side * side];
        Arrays.fill(state, chunks.emptyChunk());
        // Two 6-chunk platforms separated by a 4-chunk (64 px) jumpable gap, with 2-chunk gaps at edges.
        for (int cy = 0; cy < 2; cy++) {
            int desc = solidDesc(cy == 0 ? chunks.surfaceChunk() : chunks.fillChunk());
            for (int cx = 2; cx < 8; cx++) state[cy * side + cx] = desc;
            for (int cx = 11; cx < 16; cx++) state[cy * side + cx] = desc;
        }
        return allocator.allocate(state);
    }

    private static int composeHillBlock(
            MutableLevel level, ChunkPalette chunks, BlockAllocator allocator, HillShape shape) {
        int side = level.getChunksPerBlockSide();
        int[] state = new int[side * side];
        Arrays.fill(state, chunks.emptyChunk());
        int heightRows = 2; // 32 px hill crest above the runway — smooth, runnable and fun!
        int bottom = side - 1;

        switch (shape) {
            case CREST -> {
                for (int cx = 0; cx < side; cx++) {
                    state[(bottom - heightRows + 1) * side + cx] = solidDesc(chunks.surfaceChunk());
                    for (int cy = bottom - heightRows + 2; cy <= bottom; cy++) {
                        state[cy * side + cx] = solidDesc(chunks.fillChunk());
                    }
                }
            }
            case RISE_LEFT_TO_RIGHT -> {
                int half = side / 2;
                int slope = chunks.slopeUpChunk() >= 0 ? chunks.slopeUpChunk() : chunks.surfaceChunk();
                for (int cx = 0; cx < side; cx++) {
                    if (cx < half - 1) {
                        // Approaches at runway level; empty in hillRow (runway is below).
                        continue;
                    } else if (cx == half - 1) {
                        state[bottom * side + cx] = topSolidDesc(slope);
                    } else if (cx < side - 2) {
                        state[bottom * side + cx] = solidDesc(chunks.surfaceChunk());
                    } else if (cx == side - 2) {
                        state[(bottom - 1) * side + cx] = topSolidDesc(slope);
                        state[bottom * side + cx] = solidDesc(chunks.fillChunk());
                    } else {
                        state[(bottom - 1) * side + cx] = solidDesc(chunks.surfaceChunk());
                        state[bottom * side + cx] = solidDesc(chunks.fillChunk());
                    }
                }
            }
            case FALL_LEFT_TO_RIGHT -> {
                int half = side / 2;
                int slope = chunks.slopeDownChunk() >= 0 ? chunks.slopeDownChunk() : chunks.surfaceChunk();
                for (int cx = 0; cx < side; cx++) {
                    if (cx == 0) {
                        state[(bottom - 1) * side + cx] = solidDesc(chunks.surfaceChunk());
                        state[bottom * side + cx] = solidDesc(chunks.fillChunk());
                    } else if (cx == 1) {
                        state[(bottom - 1) * side + cx] = topSolidDesc(slope);
                        state[bottom * side + cx] = solidDesc(chunks.fillChunk());
                    } else if (cx < half) {
                        state[bottom * side + cx] = solidDesc(chunks.surfaceChunk());
                    } else if (cx == half) {
                        state[bottom * side + cx] = topSolidDesc(slope);
                    }
                }
            }
        }
        return allocator.allocate(state);
    }

    private static final class BlockAllocator {
        private final MutableLevel level;
        private final int emptyBlock;
        private int cursor;

        BlockAllocator(MutableLevel level, int emptyBlock) {
            this.level = level;
            this.emptyBlock = emptyBlock;
            this.cursor = level.getBlockCount() - 1;
        }

        int allocate(int[] state) {
            while (cursor >= 0 && cursor == emptyBlock) cursor--;
            if (cursor < 0) throw new IllegalStateException("Asset library has no spare block slot for template");
            int allocated = cursor--;
            level.restoreBlockState(allocated, state);
            return allocated;
        }
    }

    // ------------------------------------------------------------------ Placements (rings & goal)

    private static void placeRingRow(MutableLevel level, int startX, int y, int stepX, int count) {
        int nextId = nextRingId(level);
        for (int i = 0; i < count; i++) {
            level.addRingSpawn(new RingSpawn(startX + i * stepX, y, nextId++));
        }
    }

    private static void placeRingArc(MutableLevel level, int startX, int peakY, int stepX, int count) {
        int nextId = nextRingId(level);
        double mid = (count - 1) / 2.0;
        for (int i = 0; i < count; i++) {
            double norm = mid <= 0 ? 0 : (i - mid) / mid;
            int dy = (int) Math.round(norm * norm * 24);
            level.addRingSpawn(new RingSpawn(startX + i * stepX, peakY + dy, nextId++));
        }
    }

    private static void placeGoal(EditorProjectDocument document, MutableLevel level, GameId game, int x, int y) {
        int nextId = nextObjectId(level);
        if (game == GameId.S3K) {
            level.addObjectSpawn(new ObjectSpawn(x, y, 0, 0, 0, false, y, nextId, "openggf", "openggf:authored-goal"));
        } else {
            level.addObjectSpawn(new ObjectSpawn(x, y, 0x0D, 0, 0, false, y, nextId));
        }
    }

    private static int nextObjectId(MutableLevel level) {
        int max = 0;
        for (ObjectSpawn spawn : level.getObjects()) max = Math.max(max, spawn.layoutIndex() + 1);
        return max;
    }

    private static int nextRingId(MutableLevel level) {
        int max = 0;
        for (RingSpawn spawn : level.getRings()) max = Math.max(max, spawn.placementId() + 1);
        return max;
    }

    private static FullLevelExporter.ExportMusic exportMusic(MusicReference music) {
        return music instanceof MusicReference.Stock stock
                ? new FullLevelExporter.ExportMusic.Stock(Math.max(0, stock.musicId()))
                : new FullLevelExporter.ExportMusic.Track(
                        ((MusicReference.Namespaced) music).owner(),
                        ((MusicReference.Namespaced) music).localName());
    }
}
