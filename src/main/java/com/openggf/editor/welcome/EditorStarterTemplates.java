package com.openggf.editor.welcome;

import com.openggf.editor.EditorPlacementIdAllocator;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectLevel;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.editor.project.SourceStages;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.LevelCreations;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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

        /** What it is in the look of one act. */
        public String note(Outcome outcome) {
            return switch (outcome) {
                case AS_NAMED -> note();
                case STEPS -> UiMessages.text("editor.welcome.template.steps_note");
                case HILLS_NO_LOOP -> UiMessages.text("editor.welcome.template.hills_no_loop_note");
                case STEPS_NO_LOOP -> UiMessages.text("editor.welcome.template.steps_no_loop_note");
                case TRIMMED -> UiMessages.text("editor.welcome.template.trimmed_copy_note");
                case FRESH -> UiMessages.text("editor.welcome.template.no_copy_note");
                case IMPOSSIBLE -> UiMessages.text("editor.welcome.template.impossible_note");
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

    /** What a starting point turned out to be: zones do not all have the slopes and loops its name promises. */
    public enum Outcome { AS_NAMED, STEPS, HILLS_NO_LOOP, STEPS_NO_LOOP, TRIMMED, FRESH, IMPOSSIBLE }

    /** A new project and what became of its starting point. */
    public record Start(EditorProjectDocument document, Outcome outcome) { }

    private static final int COURSE_WIDTH_PX = 2048;
    private static final int COURSE_HEIGHT_PX = 768;
    private static final int START_X = 96;
    /** How far beyond the last picture Sonic 1 and 2 let a player run, onto ground that must be there: Sonic_LevelBound (s2.asm:37233-37251). */
    private static final int BEYOND = 0x40;
    /** Colours of the second palette line that the HUD of Sonic 3 & Knuckles draws with. */
    private static final int S3K_HUD_LINE1_RESERVED_MASK = 0xD022;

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
        return start(module, rawLibrary, zone, act, sourceFingerprint, template, name).document();
    }

    /** The same, with what the zone had to offer for it. */
    public static Start start(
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
            var copy = buildPlayableStockCopy(module, rawLibrary, zone, act, sourceFingerprint, resolvedName);
            return new Start(copy.document(), switch (copy.outcome()) {
                case COPIED -> Outcome.AS_NAMED;
                case TRIMMED -> Outcome.TRIMMED;
                case FRESH -> Outcome.FRESH;
            });
        }

        Level authoringLib = LevelObjectArt.authoringLibrary(rawLibrary, module.getObjectArtProvider());
        int blockPx = authoringLib.getBlockPixelSize();
        int widthBlocks = Math.max(4, COURSE_WIDTH_PX / blockPx);
        int heightBlocks = Math.max(3, COURSE_HEIGHT_PX / blockPx);

        EditorProjectLevel blank = EditorProjectLevel.blank(authoringLib, widthBlocks, heightBlocks);
        int maxX = Math.max(0, widthBlocks * blockPx - 320 - BEYOND), maxY = Math.max(0, heightBlocks * blockPx - 224);
        ModLevelSettings settings = SourceStages.settings(module, authoringLib, zone, act, false);
        EditorProjectMetadata metadata = new EditorProjectMetadata(
                game, resolvedName, zone, act, sourceFingerprint,
                START_X, Math.min(256, maxY), 0, maxX, 0, maxY,
                exportMusic(module.getZoneRegistry().getMusicReference(zone, act)), objectFamily(game, authoringLib), settings);

        SourceStages.settleColors(blank, metadata);
        EditorProjectDocument document = EditorProjectDocument.create(metadata, blank);
        MutableLevel level = document.level();
        ZoneBackground.copy(module, settings, authoringLib, level);
        Outcome outcome = Outcome.AS_NAMED;
        if (template != Template.EMPTY) {
            var ground = new StarterGround(module, level, authoringLib, zone, act);
            switch (template) {
                case FLAT_GROUND -> ground.flat();
                case HILLS -> { if (!ground.hills()) outcome = Outcome.STEPS; }
                case SKY_PLATFORMS -> ground.islands();
                default -> { if (!ground.loop()) outcome = ground.hills() ? Outcome.HILLS_NO_LOOP : Outcome.STEPS_NO_LOOP; }
            }
            placeCourse(document, ground, template, game, maxX + 184);
            document.markStartedFromTemplate();
        }

        if (game == GameId.S3K) sanitizeS3kReachablePalettes(level);
        return new Start(document, outcome);
    }

    /** The start, the goal and some rings, all just above the ground. */
    private static void placeCourse(EditorProjectDocument document, StarterGround ground, Template template, GameId game, int goalX) {
        MutableLevel level = document.level();
        EditorProjectMetadata metadata = document.metadata();
        document.setMetadata(metadata.withStart(START_X, ground.surface(START_X) - 32));
        var ids = new EditorPlacementIdAllocator(level);
        placeGoal(level, game, goalX, ground.surface(goalX) - 32, ids.nextObjectId());
        int[] groups = template == Template.SKY_PLATFORMS ? new int[] {200, 472, 696, 920, 1144, 1368} : new int[] {200, 560, 920, 1280};
        int count = template == Template.SKY_PLATFORMS ? 4 : 6;
        for (int from : groups) for (int i = 0; i < count; i++) {
            int x = from + i * 24, y = ground.surface(x) - 24;
            if (y > 0 && y < metadata.maxY() + 200) level.addRingSpawn(new RingSpawn(x, y, ids.nextRingId()));
        }
    }

    /** Which of its two sets of objects a level of Sonic 3 & Knuckles uses; null for the other games. */
    public static ModObjectZoneSet objectFamily(GameId game, Level level) {
        return game != GameId.S3K ? null : ModObjectZoneSet.valueOf((level instanceof Sonic3kLevel nativeLevel
                ? nativeLevel.getObjectZoneSet() : S3kZoneSet.forZone(level.getZoneIndex())).name());
    }

    /** Outcome of copying a stock act into a playable authored project. */
    public enum StockCopyOutcome { COPIED, TRIMMED, FRESH }

    /** A playable project produced from a stock act, plus whether it was copied, trimmed, or built fresh. */
    public record StockCopyResult(EditorProjectDocument document, StockCopyOutcome outcome) { }

    /**
     * Single shared rule used by both "Copy a level from the game" ({@link Template#STOCK_COPY})
     * and "Make a project from the level on screen" ({@code EditorProjectWorkspace.adoptLevelOnScreen}):
     * clones the stock act strictly (preserving {@link EditorProjectLevel#copyOf}'s rejection of
     * native-only mechanics such as Sonic 1 loop-flag collision remaps), drops stock objects that
     * only work in their original stage ({@link SourceStages#works}), and validates playability
     * through {@link EditorProjectRuntimeModule#prepare}. Acts that cannot run outside their
     * original game (such as Sonic 1 Green Hill / Star Light loops) become a fresh playable flat
     * starter level in the same zone's style, tiles, palettes, background, and scroll.
     */
    public static StockCopyResult buildPlayableStockCopy(
            GameModule module, Level rawLibrary, int zone, int act, String fingerprint, String name) throws IOException {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(rawLibrary, "rawLibrary");
        Objects.requireNonNull(fingerprint, "fingerprint");
        String resolvedName = (name == null || name.isBlank()) ? Template.STOCK_COPY.defaultName() : name.strip();
        try {
            Level source = rawLibrary;
            if (!(source instanceof com.openggf.game.internal.NativeProjectLevel)
                    && !(source instanceof MutableLevel)
                    && !(source instanceof EditorProjectLevel)) {
                source = LevelObjectArt.authoringLibrary(source, module.getObjectArtProvider());
            }
            var zones = module.getZoneRegistry();
            int[] start = source instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                    ? nativeLevel.nativeProjectStart() : zones.getStartPosition(zone, act);
            ModObjectZoneSet family = objectFamily(module.getGameId(), source);
            ModLevelSettings settings = SourceStages.settings(module, source, zone, act, true);
            var metadata = new EditorProjectMetadata(module.getGameId(), resolvedName, zone, act, fingerprint,
                    start[0], start[1], source.getMinX(), source.getMaxX(), source.getMinY(), source.getMaxY(),
                    exportMusic(zones.getMusicReference(zone, act)), family, settings);
            var copy = EditorProjectDocument.cloneLevel(metadata, source);
            copy.setCreations(LevelCreations.library(source));
            copy.setLooks(LevelCreations.looks(source));
            StockCopyOutcome outcome = StockCopyOutcome.COPIED;
            if (!(source instanceof com.openggf.game.internal.NativeProjectLevel)) {
                if (copy.leaveOut(spawn -> spawn.objectKey() == null
                        && !SourceStages.works(module, family, settings.source(), spawn.objectId()))) {
                    outcome = StockCopyOutcome.TRIMMED;
                }
                EditorProjectRuntimeModule.prepare(module, copy, copy.metadata().startX(), copy.metadata().startY());
            }
            return new StockCopyResult(copy, outcome);
        } catch (IllegalArgumentException | ModZoneRegistrationException needsItsOwnGame) {
            var fresh = build(module, rawLibrary, zone, act, fingerprint, Template.FLAT_GROUND, resolvedName);
            // It stands in for the stage, so what is built from the stage's tiles moves as it does there.
            fresh.setMetadata(fresh.metadata().withSettings(fresh.metadata().settings()
                    .withSource(SourceStages.settings(module, rawLibrary, zone, act, true).source())));
            return new StockCopyResult(fresh, StockCopyOutcome.FRESH);
        }
    }

    private static boolean isS3kReserved(int line, int color) {
        if (color <= 0 || color >= 16) return false;
        if (line == 0) return true;
        return line == 1 && ((S3K_HUD_LINE1_RESERVED_MASK & (1 << color)) != 0);
    }

    /**
     * Ensures every reachable FG and BG tile in an S3K starter level complies with S3K's custom
     * palette ownership rules (no palette line 0, and no HUD-reserved cells on palette line 1),
     * cloning patterns and preserving original RGB colors in free palette slots whenever possible.
     */
    private static void sanitizeS3kReachablePalettes(MutableLevel level) {
        int mapLayers = level.getMap().getLayerCount();
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        boolean[] usedBlocks = new boolean[level.getBlockCount()];
        for (int layer = 0; layer < mapLayers; layer++) {
            for (int y = 0; y < mapH; y++) {
                for (int x = 0; x < mapW; x++) {
                    int b = Byte.toUnsignedInt(level.getMap().getValue(layer, x, y));
                    if (b < usedBlocks.length) usedBlocks[b] = true;
                }
            }
        }
        boolean[] usedChunks = new boolean[level.getChunkCount()];
        for (int b = 0; b < usedBlocks.length; b++) {
            if (!usedBlocks[b]) continue;
            Block blk = level.getBlock(b);
            int side = blk.getGridSide();
            for (int cy = 0; cy < side; cy++) {
                for (int cx = 0; cx < side; cx++) {
                    int ci = blk.getChunkDesc(cx, cy).getChunkIndex();
                    if (ci >= 0 && ci < usedChunks.length) usedChunks[ci] = true;
                }
            }
        }

        int addressablePatterns = Math.min(2048, level.getPatternCount());
        boolean[] usedPatterns = new boolean[addressablePatterns];
        int[] patternLineMask = new int[addressablePatterns];
        boolean[][] legalUsedColors = new boolean[4][16];
        boolean anyOffending = false;

        for (int c = 0; c < usedChunks.length; c++) {
            if (!usedChunks[c]) continue;
            Chunk chunk = level.getChunk(c);
            for (int py = 0; py < 2; py++) {
                for (int px = 0; px < 2; px++) {
                    PatternDesc desc = chunk.getPatternDesc(px, py);
                    int patIdx = desc.getPatternIndex();
                    int line = desc.getPaletteIndex();
                    if (patIdx < 0 || patIdx >= addressablePatterns) continue;
                    usedPatterns[patIdx] = true;
                    patternLineMask[patIdx] |= (1 << line);
                    Pattern pat = level.getPattern(patIdx);
                    for (int iy = 0; iy < 8; iy++) {
                        for (int ix = 0; ix < 8; ix++) {
                            int col = Byte.toUnsignedInt(pat.getPixel(ix, iy));
                            if (col == 0) continue;
                            if (isS3kReserved(line, col)) {
                                anyOffending = true;
                            } else {
                                legalUsedColors[line][col] = true;
                            }
                        }
                    }
                }
            }
        }
        if (!anyOffending) return;

        // Remap offending (patternIndex, srcLine) pairs cleanly, caching per pair.
        Map<Long, int[]> remappedCache = new HashMap<>(); // key=(patIdx<<2)|srcLine -> [dstPatIdx, dstLine]
        int freePatternCursor = addressablePatterns - 1;

        for (int c = 0; c < usedChunks.length; c++) {
            if (!usedChunks[c]) continue;
            Chunk chunk = level.getChunk(c);
            int[] state = chunk.saveState();
            boolean chunkDirty = false;
            for (int q = 0; q < 4; q++) {
                int word = state[q];
                int patIdx = word & 0x7FF;
                int srcLine = (word >>> 13) & 3;
                if (patIdx >= addressablePatterns) continue;
                long key = (((long) patIdx) << 2) | srcLine;
                int[] mapped = remappedCache.get(key);
                if (mapped == null) {
                    Pattern srcPat = level.getPattern(patIdx);
                    if (!patternUsesS3kReserved(srcPat, srcLine)) continue;
                    int dstLine = chooseS3kTargetLine(level, srcPat, srcLine, legalUsedColors);
                    int[] colorMap = buildS3kColorMap(level, srcPat, srcLine, dstLine, legalUsedColors);
                    Pattern dstPat = new Pattern();
                    for (int iy = 0; iy < 8; iy++) {
                        for (int ix = 0; ix < 8; ix++) {
                            int col = Byte.toUnsignedInt(srcPat.getPixel(ix, iy));
                            dstPat.setPixel(ix, iy, (byte) (col == 0 ? 0 : colorMap[col]));
                        }
                    }
                    int dstPatIdx;
                    boolean onlyUsedUnderSrcLine = patternLineMask[patIdx] == (1 << srcLine);
                    if (onlyUsedUnderSrcLine) {
                        dstPatIdx = patIdx;
                    } else {
                        while (freePatternCursor >= 0 && usedPatterns[freePatternCursor]) freePatternCursor--;
                        dstPatIdx = freePatternCursor >= 0 ? freePatternCursor-- : patIdx;
                        usedPatterns[dstPatIdx] = true;
                    }
                    level.setPattern(dstPatIdx, dstPat);
                    mapped = new int[]{dstPatIdx, dstLine};
                    remappedCache.put(key, mapped);
                }
                state[q] = (word & ~0x67FF) | ((mapped[1] & 3) << 13) | (mapped[0] & 0x7FF);
                chunkDirty = true;
            }
            if (chunkDirty) {
                level.restoreChunkState(c, state);
            }
        }
    }

    private static boolean patternUsesS3kReserved(Pattern pat, int line) {
        if (line != 0 && line != 1) return false;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int col = Byte.toUnsignedInt(pat.getPixel(x, y));
                if (col != 0 && isS3kReserved(line, col)) return true;
            }
        }
        return false;
    }

    private static int chooseS3kTargetLine(MutableLevel level, Pattern pat, int srcLine, boolean[][] legalUsed) {
        if (srcLine == 1) return 1; // Keep line 1 for non-reserved pixels; remap only reserved indices on line 1.
        // For line 0 patterns, pick whichever legal line (2, 3, or 1) already holds the closest RGB
        // colors without modifying any stock palette entry (so stock objects/rings keep exact colors).
        Palette srcPal = level.getPalette(srcLine);
        int bestLine = 2;
        long bestTotalDist = Long.MAX_VALUE;
        for (int candidate : new int[]{2, 3, 1}) {
            Palette dstPal = level.getPalette(candidate);
            long totalDist = 0;
            boolean[] seen = new boolean[16];
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int col = Byte.toUnsignedInt(pat.getPixel(x, y));
                    if (col == 0 || seen[col]) continue;
                    seen[col] = true;
                    Palette.Color wanted = srcPal.getColor(col);
                    int wr = Byte.toUnsignedInt(wanted.r);
                    int wg = Byte.toUnsignedInt(wanted.g);
                    int wb = Byte.toUnsignedInt(wanted.b);
                    int minDist = Integer.MAX_VALUE;
                    for (int s = 1; s < 16; s++) {
                        if (isS3kReserved(candidate, s)) continue;
                        Palette.Color c = dstPal.getColor(s);
                        int dr = Byte.toUnsignedInt(c.r) - wr;
                        int dg = Byte.toUnsignedInt(c.g) - wg;
                        int db = Byte.toUnsignedInt(c.b) - wb;
                        int dist = dr * dr + dg * dg + db * db;
                        if (dist < minDist) minDist = dist;
                    }
                    totalDist += minDist;
                }
            }
            if (totalDist < bestTotalDist) { bestTotalDist = totalDist; bestLine = candidate; }
        }
        return bestLine;
    }

    private static int[] buildS3kColorMap(
            MutableLevel level, Pattern pat, int srcLine, int dstLine, boolean[][] legalUsed) {
        int[] map = new int[16];
        Palette srcPal = level.getPalette(srcLine);
        Palette dstPal = level.getPalette(dstLine);
        boolean[] seen = new boolean[16];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int col = Byte.toUnsignedInt(pat.getPixel(x, y));
                if (col == 0 || seen[col]) continue;
                seen[col] = true;
                if (srcLine == dstLine && !isS3kReserved(dstLine, col)) {
                    map[col] = col;
                    legalUsed[dstLine][col] = true;
                    continue;
                }
                Palette.Color wanted = srcPal.getColor(col);
                int wr = Byte.toUnsignedInt(wanted.r);
                int wg = Byte.toUnsignedInt(wanted.g);
                int wb = Byte.toUnsignedInt(wanted.b);
                // Remap to the closest existing legal color on dstLine without mutating stock palette entries.
                int nearest = 2;
                int bestDist = Integer.MAX_VALUE;
                for (int s = 1; s < 16; s++) {
                    if (isS3kReserved(dstLine, s)) continue;
                    Palette.Color c = dstPal.getColor(s);
                    int dr = Byte.toUnsignedInt(c.r) - wr;
                    int dg = Byte.toUnsignedInt(c.g) - wg;
                    int db = Byte.toUnsignedInt(c.b) - wb;
                    int dist = dr * dr + dg * dg + db * db;
                    if (dist < bestDist) { bestDist = dist; nearest = s; }
                }
                legalUsed[dstLine][nearest] = true;
                map[col] = nearest;
            }
        }
        return map;
    }

    private static void placeGoal(MutableLevel level, GameId game, int x, int y, int id) {
        level.addObjectSpawn(game == GameId.S3K
                ? new ObjectSpawn(x, y, 0, 0, 0, false, y, id, "openggf", "openggf:authored-goal")
                : new ObjectSpawn(x, y, 0x0D, 0, 0, false, y, id));
    }

    private static FullLevelExporter.ExportMusic exportMusic(MusicReference music) {
        return music instanceof MusicReference.Stock stock
                ? new FullLevelExporter.ExportMusic.Stock(Math.max(0, stock.musicId()))
                : new FullLevelExporter.ExportMusic.Track(
                        ((MusicReference.Namespaced) music).owner(),
                        ((MusicReference.Namespaced) music).localName());
    }
}
