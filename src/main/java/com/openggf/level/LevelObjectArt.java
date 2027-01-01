package com.openggf.level;

import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ObjectArtProvider;
import com.openggf.level.metadata.ObjectArtPreviewSource;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;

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
    private record Catalogue(SheetCatalogue art, Set<Integer> sourceIds,
                             Map<Integer, Palette> palettes, boolean nativeLibrary) { }
    private static final Catalogue EMPTY = new Catalogue(new SheetCatalogue(Map.of()), Set.of(), Map.of(), false);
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
    public static <T extends Level> T inherit(T target, Level source) {
        var data = catalogue(source);
        CATALOGUES.put(target, new Catalogue(data.art(), data.sourceIds(), Map.of(), false));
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
        CATALOGUES.put(level, new Catalogue(new SheetCatalogue(Map.copyOf(snapshots)), sourceIds, palettes, true));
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
