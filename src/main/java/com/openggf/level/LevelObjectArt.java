package com.openggf.level;

import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ObjectArtProvider;
import com.openggf.level.metadata.ObjectArtPreviewSource;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteSheet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;

/**
 * Detached authoring-art catalogue published by the normal ROM load. A weak sidecar
 * retains CPU sheets outside gameplay/rewind graphs, never live providers or objects.
 * This transient view is rebuilt from the source ROM when a saved project opens.
 */
public final class LevelObjectArt {
    /** {@code stock} holds the colours the art was made for, line by line, as the game loads them. */
    private record Catalogue(SheetCatalogue art, Set<Integer> sourceIds,
                             Map<Integer, Palette> palettes, boolean nativeLibrary, List<Palette> stock) { }
    private static final Catalogue EMPTY = new Catalogue(new SheetCatalogue(Map.of()), Set.of(), Map.of(), false, List.of());
    // Values must not reference their Level keys (including through providers/closures).
    private static final Map<Level, Catalogue> CATALOGUES = Collections.synchronizedMap(new WeakHashMap<>());
    private LevelObjectArt() { }
    private static Catalogue catalogue(Level level) { return CATALOGUES.getOrDefault(level, EMPTY); }
    /** Explicit project-library loading only. Never called by drawing or ordinary editor snapshots. */
    public static Level authoringLibrary(Level source, ObjectArtProvider provider) throws IOException {
        if (!catalogue(source).nativeLibrary()
                || !(ObjectArtOverlayProvider.owner(provider)
                        instanceof ObjectArtPreviewSource extra)) return source;
        Level detached = extra.editorAssetLibrary(source);
        if (detached != source) publish(detached, provider);
        return detached;
    }
    public static Map<String, ObjectSpriteSheet> sheets(Level level) {
        return catalogue(level).art().sheets();
    }
    public static Set<Integer> sourceIds(Level level) {
        return catalogue(level).sourceIds();
    }
    /** The line of the level's colours that {@code sheet} is drawn with, and that a look with colours of its own replaces. */
    public static int line(ObjectSpriteSheet sheet) {
        int line = Math.max(0, sheet.getPaletteIndex()) & 3;
        return sheet.getFrameCount() == 0 || sheet.getFrame(0).pieces().isEmpty() ? line
                : (line + sheet.getFrame(0).pieces().getFirst().paletteIndex()) & 3;
    }

    /** Whether it is known which colours the game loads {@code level}'s art with. */
    public static boolean knowsColors(Level level) { return !catalogue(level).stock().isEmpty(); }

    /** The colours of {@code level} that are not those the game loads its art with: one mask of colour numbers for each line but the player's. */
    public static int[] changedColors(Level level) {
        var stock = catalogue(level).stock();
        int[] changed = new int[4];
        for (int line = 1; line < Math.min(4, Math.min(stock.size(), level.getPaletteCount())); line++)
            for (int color = 1; color < Palette.PALETTE_SIZE; color++) {
                var was = stock.get(line).getColor(color);
                var is = level.getPalette(line).getColor(color);
                if (was.r != is.r || was.g != is.g || was.b != is.b) changed[line] |= 1 << color;
            }
        return changed;
    }

    /** Gives {@code cells} of {@code level}, one mask of colour numbers for each line, the colours the game loads its art with. */
    public static void restoreColors(Level level, int[] cells) {
        var stock = catalogue(level).stock();
        for (int line = 0; line < Math.min(4, Math.min(stock.size(), level.getPaletteCount())); line++)
            for (int color = 0; color < Palette.PALETTE_SIZE; color++) if ((cells[line] >> color & 1) != 0) {
                var was = stock.get(line).getColor(color);
                level.getPalette(line).setColor(color, new Palette.Color(was.r, was.g, was.b));
            }
    }

    /**
     * The colours of {@code level} that a creator changed and {@code sheet} is drawn with: one mask of
     * colour numbers for each palette line. The first line belongs to the player and is not looked at.
     * {@code paletteLine} is the line the sheet is drawn from, or -1 for its own.
     */
    public static int[] changedColors(Level level, SpriteSheet<?> sheet, int paletteLine) {
        int[] changed = changedColors(level);
        if ((changed[1] | changed[2] | changed[3]) == 0) return changed;
        int[] used = new int[4];
        var patterns = sheet.getPatterns();
        for (int f = 0; f < sheet.getFrameCount(); f++) for (var piece : sheet.getFrame(f).pieces()) {
            int line = Math.max(0, paletteLine < 0 ? sheet.getPaletteIndex() : paletteLine) + piece.paletteIndex() & 3;
            if (changed[line] == 0) continue;
            for (int tile = 0; tile < piece.widthTiles() * piece.heightTiles(); tile++) {
                int index = piece.tileIndex() + tile;
                if (index < 0 || index >= patterns.length || patterns[index] == null) continue;
                for (int i = 0; i < 64; i++) used[line] |= 1 << (patterns[index].getPixel(i % 8, i / 8) & 15);
            }
        }
        for (int line = 0; line < 4; line++) changed[line] &= used[line];
        return changed;
    }
    /** A level read from a project file has no pictures of its own, so it takes the ring's here as well. */
    public static <T extends Level> T inherit(T target, Level source) {
        var data = catalogue(source);
        if (target instanceof AbstractLevel base && base.ringSpriteSheet == null)
            base.ringSpriteSheet = source.getRingSpriteSheet();
        CATALOGUES.put(target, new Catalogue(data.art(), data.sourceIds(), Map.of(), false, data.stock()));
        return target;
    }
    /** First native-library copy selects its static art phase; authored copies retain their edited colors. */
    public static <T extends Level> T initialize(T target, Level source) {
        var data = catalogue(source);
        inherit(target, source);
        if (target instanceof AbstractLevel base && data.nativeLibrary())
            data.palettes().forEach((line, palette) -> base.palettes[line] = palette.deepCopy());
        return target;
    }
    static void publish(Level level, ObjectArtProvider provider) throws IOException {
        if (!(level instanceof AbstractLevel)) return;
        var sources = new LinkedHashMap<String, ObjectSpriteSheet>();
        for (var key : provider.getRendererKeys()) {
            var sheet = provider.getSheet(key);
            if (sheet != null) sources.put(key, sheet);
        }
        Map<Integer, Palette> palettes = Map.of();
        if (ObjectArtOverlayProvider.owner(provider) instanceof ObjectArtPreviewSource extra) {
            extra.editorPreviewSheets(level).forEach((key, sheet) -> {
                if (!ObjectArtOverlayProvider.overrides(provider, key)) sources.put(key, sheet);
            });
            palettes = Map.copyOf(extra.editorPreviewPalettes(level));
        }
        var snapshots = new LinkedHashMap<String, SheetSnapshot>();
        sources.forEach((key, sheet) -> snapshots.put(key, SheetSnapshot.capture(sheet)));
        var sourceIds = level.getObjects().stream().filter(spawn -> spawn.objectKey() == null)
                .map(ObjectSpawn::objectId).collect(Collectors.toUnmodifiableSet());
        var stock = new ArrayList<Palette>();
        for (int line = 0; line < level.getPaletteCount(); line++)
            stock.add(palettes.getOrDefault(line, level.getPalette(line)).deepCopy());
        CATALOGUES.put(level, new Catalogue(new SheetCatalogue(Map.copyOf(snapshots)), sourceIds, palettes, true, List.copyOf(stock)));
    }

    /** Captures the load-time pixels without allocating a Pattern and a byte array for every tile. */
    private record SheetSnapshot(byte[] pixels, List<SpriteMappingFrame> frames, int paletteIndex, int frameDelay) {
        private static SheetSnapshot capture(ObjectSpriteSheet source) {
            Pattern[] patterns = source.getPatterns();
            byte[] pixels = new byte[patterns.length * Pattern.PATTERN_SIZE_IN_MEM];
            for (int i = 0; i < patterns.length; i++) {
                Pattern pattern = patterns[i];
                if (pattern == null) {
                    continue;
                }
                if (pattern.getClass() != Pattern.class) {
                    // Match Pattern.copyFrom's pixel storage semantics for Mod API subclasses.
                    Pattern copy = new Pattern();
                    copy.copyFrom(pattern);
                    pattern = copy;
                }
                pattern.copyInto(pixels, i * Pattern.PATTERN_SIZE_IN_MEM);
            }
            int frameCount = source.getFrameCount();
            var frames = new ArrayList<SpriteMappingFrame>(frameCount);
            for (int i = 0; i < frameCount; i++) {
                frames.add(new SpriteMappingFrame(List.copyOf(source.getFrame(i).pieces())));
            }
            return new SheetSnapshot(pixels, List.copyOf(frames), source.getPaletteIndex(), source.getFrameDelay());
        }

        private ObjectSpriteSheet materialize() {
            var patterns = new Pattern[pixels.length / Pattern.PATTERN_SIZE_IN_MEM];
            int offset = 0;
            for (int i = 0; i < patterns.length; i++) {
                var pattern = new Pattern();
                for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                    for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                        pattern.setPixel(x, y, pixels[offset++]);
                    }
                }
                patterns[i] = pattern;
            }
            return new ObjectSpriteSheet(patterns, frames, paletteIndex, frameDelay);
        }
    }

    /** Inherited levels share the same snapshot and its first editor-side materialization. */
    private static final class SheetCatalogue {
        private Map<String, SheetSnapshot> snapshots;
        private Map<String, ObjectSpriteSheet> sheets;

        private SheetCatalogue(Map<String, SheetSnapshot> snapshots) {
            this.snapshots = snapshots;
        }

        private synchronized Map<String, ObjectSpriteSheet> sheets() {
            if (sheets == null) {
                var decoded = new LinkedHashMap<String, ObjectSpriteSheet>();
                snapshots.forEach((key, snapshot) -> decoded.put(key, snapshot.materialize()));
                sheets = Map.copyOf(decoded);
                snapshots = null;
            }
            return sheets;
        }
    }
}
