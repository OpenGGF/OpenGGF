package com.openggf.graphics;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** CPU sprite-table presentation. Contains logical ROM-cache addresses, never GL commands or atlas UVs. */
public final class SpritePresentation {
    public enum Layer {
        PLAYER, OBJECT, RINGS, HUD, HUD_COUNTERS;
        public boolean isHud() { return this == HUD || this == HUD_COUNTERS; }
    }
    private static final Layer[] LAYERS = Layer.values();

    /**
     * {@link Layer#valueOf} for SAT debug sources. Submission stores {@link Layer#name()}
     * itself, so an identity match avoids the enum directory lookup on every replayed entry.
     */
    static Layer layerNamed(String name) {
        for (Layer layer : LAYERS) if (layer.name() == name) return layer;
        return Layer.valueOf(name);
    }

    /** Semantic display ownership, independent of native sprite admission and gameplay flags. */
    public enum Part { WORLD, BODY, APPENDAGE, ATTACHED_EFFECT, OBJECT_BODY }
    /** Immutable source-pixel geometry; pose/art eligibility belongs to the producer. */
    public record MaskPoint(int x, int y) { }
    /** A source region can retain disjoint islands and holes through an even/odd contour. */
    public record MaskRegion(java.util.Set<Integer> pieces, List<MaskPoint> polygon) {
        public MaskRegion { pieces = java.util.Set.copyOf(pieces); polygon = List.copyOf(polygon); }
        public boolean contains(int piece, int x, int y) {
            if (!pieces.contains(piece)) return false;
            return polygonContains(polygon, x, y);
        }
    }
    public record HeadMask(int anchorX, int anchorY, java.util.Set<Integer> pieces, List<MaskPoint> polygon,
                           List<MaskRegion> foreground) {
        public HeadMask {
            pieces = java.util.Set.copyOf(pieces); polygon = List.copyOf(polygon);
            foreground = List.copyOf(foreground);
        }
        public HeadMask(int anchorX, int anchorY, java.util.Set<Integer> pieces, List<MaskPoint> polygon) {
            this(anchorX, anchorY, pieces, polygon, List.of());
        }
        public boolean contains(int piece, int x, int y) {
            return pieces.contains(piece) && polygonContains(polygon, x, y);
        }
        /** Foreground gloves/soles stay native; only opaque non-head pixels are replayed. */
        public boolean foregroundContains(int piece, int x, int y) {
            return foreground.stream().anyMatch(region -> region.contains(piece, x, y));
        }
    }
    private static boolean polygonContains(List<MaskPoint> polygon, int x, int y) {
        double px = x + .5, py = y + .5;
        boolean inside = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            MaskPoint a = polygon.get(i), b = polygon.get(j);
            if ((a.y() > py) != (b.y() > py)
                    && px < (b.x() - a.x()) * (py - a.y()) / (b.y() - a.y()) + a.x()) inside = !inside;
        }
        return inside;
    }
    /** Producer-supplied replay after native admission; graphics does not choose a runtime renderer. */
    @FunctionalInterface
    public interface HeadSatReplay {
        void replay(GraphicsManager graphics, List<SpriteSatEntry> entries,
                    java.util.function.Consumer<SpriteSatEntry> emitter);
    }
    public record HeadTransform(HeadMask mask,
                                int piece, int originX, int originY, boolean hFlip, boolean vFlip,
                                int percent, int fragmentBase, Map<Integer, PatternVersion> patterns,
                                HeadSatReplay replay) {
        public HeadTransform {
            java.util.Objects.requireNonNull(mask, "mask");
            java.util.Objects.requireNonNull(replay, "replay");
            patterns = Map.copyOf(patterns);
        }
    }
    public enum Role { NONE, LEADER, TEAM, BADNIK, PICKUP }
    /** Whole-picture anchor independent of reviewed anatomy masks. Coordinates belong to the producer. */
    public record Body(Role role, int anchorX, int anchorY, SpriteMotionProjection.Offset offset) {
        public Body(Role role, int anchorX, int anchorY) {
            this(role, anchorX, anchorY, SpriteMotionProjection.Offset.ZERO);
        }
        public Body {
            java.util.Objects.requireNonNull(role, "role");
            java.util.Objects.requireNonNull(offset, "offset");
        }
    }
    /** Trusted source identity resolves its derived GPU row only when the deferred command executes. */
    @FunctionalInterface public interface PaletteReplay {
        int palette(GraphicsManager graphics,int nativePalette);
    }
    public record Subject(String id, Part part, boolean suppressed, int headScalePercent, HeadTransform head, Body body,
                          PaletteReplay paletteReplay) {
        public Subject(String id, Part part, boolean suppressed, int headScalePercent, HeadTransform head, Body body) {
            this(id,part,suppressed,headScalePercent,head,body,null);
        }
        public static final Subject WORLD = new Subject("", Part.WORLD, false);
        public Subject(String id, Part part, boolean suppressed) { this(id, part, suppressed, 100, null, null); }
        public Subject(String id, Part part, boolean suppressed, int headScalePercent) {
            this(id, part, suppressed, headScalePercent, null, null);
        }
        public Subject(String id, Part part, boolean suppressed, int headScalePercent, HeadTransform head) {
            this(id, part, suppressed, headScalePercent, head, null);
        }
        public Subject {
            java.util.Objects.requireNonNull(id, "subject id");
            java.util.Objects.requireNonNull(part, "subject part");
            if (part == Part.WORLD && suppressed) throw new IllegalArgumentException("World presentation cannot be suppressed");
        }
    }

    /**
     * One prepared tile. Positions are relative to the collection camera except for HUD
     * layers, which are relative to the drawn picture. {@code rowStart}/{@code rowEnd}
     * are the visible pixel rows of an 8x8 tile in screen order ({@code 0}/{@code 8}
     * when whole). A VDP sprite mask can hide single scanlines.
     */
    public record Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                       boolean priority, float x, float y, float width, float height,
                       boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha,
                       int rowStart, int rowEnd, Subject subject, boolean ghostColour,
                       SpriteSatEntry.PixelOperation pixelOperation) {
        public Tile {
            java.util.Objects.requireNonNull(subject, "subject");
            java.util.Objects.requireNonNull(pixelOperation, "pixel operation");
        }
        /** Compatibility shape for native operators whose ghost effect desaturates. */
        public Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                    boolean priority, float x, float y, float width, float height,
                    boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha,
                    int rowStart, int rowEnd, Subject subject, SpriteSatEntry.PixelOperation pixelOperation) {
            this(layer, patternId, palette, hFlip, vFlip, priority, x, y, width, height,
                    priorityShader, occlusionMask, ghost, ghostAlpha, rowStart, rowEnd, subject, false, pixelOperation);
        }
        /** Compatibility shape for a coloured ghost with an ordinary indexed draw. */
        public Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                    boolean priority, float x, float y, float width, float height,
                    boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha,
                    int rowStart, int rowEnd, Subject subject, boolean ghostColour) {
            this(layer, patternId, palette, hFlip, vFlip, priority, x, y, width, height,
                    priorityShader, occlusionMask, ghost, ghostAlpha, rowStart, rowEnd, subject, ghostColour,
                    SpriteSatEntry.PixelOperation.NORMAL);
        }
        /** A tile whose ghost effect (when {@code ghost}) desaturates. */
        public Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                    boolean priority, float x, float y, float width, float height,
                    boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha,
                    int rowStart, int rowEnd, Subject subject) {
            this(layer, patternId, palette, hFlip, vFlip, priority, x, y, width, height,
                    priorityShader, occlusionMask, ghost, ghostAlpha, rowStart, rowEnd, subject,
                    SpriteSatEntry.PixelOperation.NORMAL);
        }
        public Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                    boolean priority, float x, float y, float width, float height,
                    boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha,
                    int rowStart, int rowEnd) {
            this(layer, patternId, palette, hFlip, vFlip, priority, x, y, width, height,
                    priorityShader, occlusionMask, ghost, ghostAlpha, rowStart, rowEnd, Subject.WORLD);
        }
        public Tile(Layer layer, int patternId, int palette, boolean hFlip, boolean vFlip,
                    boolean priority, float x, float y, float width, float height,
                    boolean priorityShader, int occlusionMask, boolean ghost, float ghostAlpha) {
            this(layer, patternId, palette, hFlip, vFlip, priority, x, y, width, height,
                    priorityShader, occlusionMask, ghost, ghostAlpha, 0, 8);
        }

        public boolean rowClipped() {
            return rowStart > 0 || rowEnd < 8;
        }

        // Dormant pose baking compares whole runs of these tiles. On ART, generated
        // record equality dispatches every component through method-handle adapters.
        @Override
        public boolean equals(Object object) {
            return this == object || object instanceof Tile other
                    && layer == other.layer && patternId == other.patternId && palette == other.palette
                    && hFlip == other.hFlip && vFlip == other.vFlip && priority == other.priority
                    && Float.compare(x, other.x) == 0 && Float.compare(y, other.y) == 0
                    && Float.compare(width, other.width) == 0 && Float.compare(height, other.height) == 0
                    && priorityShader == other.priorityShader && occlusionMask == other.occlusionMask
                    && ghost == other.ghost && Float.compare(ghostAlpha, other.ghostAlpha) == 0
                    && rowStart == other.rowStart && rowEnd == other.rowEnd
                    && Objects.equals(subject, other.subject) && ghostColour == other.ghostColour
                    && pixelOperation == other.pixelOperation;
        }
    }

    /** A version of a mutable virtual DPLC slot, packed as four immutable groups of sixteen pixels. */
    public record PatternVersion(long a, long b, long c, long d) { }

    public record Attributes(int palette, boolean hFlip, boolean vFlip, boolean priority) {
        private static final Attributes[] NATIVE = new Attributes[4 * 8];

        static {
            for (int i = 0; i < NATIVE.length; i++) {
                NATIVE[i] = new Attributes(i >>> 3, (i & 1) != 0, (i & 2) != 0, (i & 4) != 0);
            }
        }

        public static Attributes of(int palette, boolean hFlip, boolean vFlip, boolean priority) {
            if (palette >= 0 && palette < 4) {
                int flags = (hFlip ? 1 : 0) | (vFlip ? 2 : 0) | (priority ? 4 : 0);
                return NATIVE[(palette << 3) | flags];
            }
            return new Attributes(palette, hFlip, vFlip, priority);
        }
    }

    public interface Geometry {
        GLCommandable command(int cameraX, int cameraY);
        /** Reconstruct for the supplied render host; existing geometry keeps its legacy dispatch. */
        default GLCommandable command(GraphicsManager graphics, int cameraX, int cameraY) {
            return command(cameraX, cameraY);
        }
    }

    public record Primitive(int beforeTile, Layer layer, Geometry primitive, Subject subject) {
        public Primitive { java.util.Objects.requireNonNull(subject, "subject"); }
        public Primitive(int beforeTile, Layer layer, Geometry primitive) {
            this(beforeTile, layer, primitive, Subject.WORLD);
        }
    }

    /** Immutable CPU picture. The engine can replay these columns without expanding tile records. */
    public static final class Frame {
        private static final SpriteSatEntry.PixelOperation[] OPERATIONS = SpriteSatEntry.PixelOperation.values();
        static final int TILE_INTS = 4;
        static final int STYLE_INTS = 9;
        private static final int[] NO_INTS = {};
        private static final long[] NO_WORDS = {};
        private static final Subject[] NO_SUBJECTS = {};
        private static final Frame EMPTY = new Frame(NO_INTS, NO_INTS, NO_SUBJECTS, List.of(), NO_INTS, NO_WORDS, null);

        // Tiles: pattern id, x bits, y bits, style index.
        // Styles: palette, occlusion mask, width/height/alpha bits, first/end row, subject index, flags.
        private final int[] tiles, styles;
        private final Subject[] subjects;
        private final List<Primitive> primitives;
        private final int[] patternIds;
        private final long[] patternWords;
        final MotionPacket.TileBindings motion;
        private volatile List<Tile> tileView;
        private volatile Map<Integer, PatternVersion> versionView;

        private Frame(int[] tiles, int[] styles, Subject[] subjects, List<Primitive> primitives,
                      int[] patternIds, long[] patternWords, MotionPacket.TileBindings motion) {
            this.tiles = tiles;
            this.styles = styles;
            this.subjects = subjects;
            this.primitives = primitives;
            this.patternIds = patternIds;
            this.patternWords = patternWords;
            this.motion = motion;
        }

        Frame(SpriteFrameScratch scratch, List<Primitive> primitives, MotionPacket.TileBindings motion) {
            // Columns equal to ones this scratch published recently are shared, not copied again.
            this(scratch.tileCount == 0 ? NO_INTS : scratch.freezeTiles(),
                    scratch.styleCount == 0 ? NO_INTS : scratch.freezeStyles(),
                    scratch.subjectCount == 0 ? NO_SUBJECTS : scratch.freezeSubjects(),
                    List.copyOf(primitives),
                    scratch.referencedCount == 0 ? NO_INTS : scratch.freezePatternIds(),
                    scratch.referencedCount == 0 ? NO_WORDS : scratch.freezePatternWords(), motion);
        }

        Frame(List<Tile> tiles, List<Primitive> primitives, Map<Integer, PatternVersion> versions,
              MotionPacket.TileBindings motion) {
            this(pack(tiles, versions), primitives, motion);
        }

        public Frame(List<Tile> tiles, List<Primitive> primitives, Map<Integer, PatternVersion> versions) {
            this(tiles, primitives, versions, null);
        }

        public Frame(List<Tile> tiles) { this(tiles, List.of(), Map.of()); }
        public static Frame empty() { return EMPTY; }

        private static SpriteFrameScratch pack(List<Tile> tiles, Map<Integer, PatternVersion> versions) {
            var scratch = new SpriteFrameScratch();
            for (Tile tile : tiles) scratch.add(tile, tile.x(), tile.y());
            versions.forEach((id, version) -> scratch.bind(id, Objects.requireNonNull(version)));
            scratch.sortPatterns(false);
            return scratch;
        }

        public List<Tile> tiles() {
            var view = tileView;
            if (view == null) tileView = view = tileCount() == 0 ? List.of() : new TileView();
            return view;
        }

        private final class TileView extends AbstractList<Tile> implements RandomAccess {
            @Override public int size() { return tileCount(); }
            @Override public Tile get(int index) { return tile(index); }
        }

        public List<Primitive> primitives() { return primitives; }

        public Map<Integer, PatternVersion> patternVersions() {
            var view = versionView;
            if (view == null) {
                if (patternIds.length == 0) view = Map.of();
                else {
                    var versions = HashMap.<Integer, PatternVersion>newHashMap(patternIds.length);
                    for (int i = 0; i < patternIds.length; i++) versions.put(patternIds[i], versionAt(i));
                    view = Map.copyOf(versions);
                }
                versionView = view;
            }
            return view;
        }

        public PatternVersion patternVersion(int id) {
            int index = Arrays.binarySearch(patternIds, id);
            return index < 0 ? null : versionAt(index);
        }

        int patternCount() { return patternIds.length; }
        int patternIdAt(int index) { return patternIds[index]; }
        long patternWord(int index, int word) { return patternWords[index * 4 + word]; }

        private PatternVersion versionAt(int index) {
            int row = index * 4;
            return new PatternVersion(patternWords[row], patternWords[row + 1], patternWords[row + 2], patternWords[row + 3]);
        }

        public int tileCount() { return tiles.length / TILE_INTS; }

        /** Tests the layers used by tiles without materializing the tile view. */
        public boolean hasLayer(Predicate<Layer> test) {
            // Every packed style is referenced by at least one tile.
            for (int flags = 8; flags < styles.length; flags += STYLE_INTS) {
                if (test.test(LAYERS[styles[flags] & 0xF])) return true;
            }
            return false;
        }

        public int patternId(int index) { return tiles[index * TILE_INTS]; }
        public float x(int index) { return Float.intBitsToFloat(tiles[index * TILE_INTS + 1]); }
        public float y(int index) { return Float.intBitsToFloat(tiles[index * TILE_INTS + 2]); }
        private int style(int index) { return tiles[index * TILE_INTS + 3] * STYLE_INTS; }
        private int flags(int index) { return styles[style(index) + 8]; }
        public int palette(int index) { return styles[style(index)]; }
        public int occlusionMask(int index) { return styles[style(index) + 1]; }
        public float width(int index) { return Float.intBitsToFloat(styles[style(index) + 2]); }
        public float height(int index) { return Float.intBitsToFloat(styles[style(index) + 3]); }
        public float ghostAlpha(int index) { return Float.intBitsToFloat(styles[style(index) + 4]); }
        public int rowStart(int index) { return styles[style(index) + 5]; }
        public int rowEnd(int index) { return styles[style(index) + 6]; }
        public Subject subject(int index) { return subjects[styles[style(index) + 7]]; }
        public Layer layer(int index) { return LAYERS[flags(index) & 0xF]; }
        public boolean hFlip(int index) { return (flags(index) & 1 << 4) != 0; }
        public boolean vFlip(int index) { return (flags(index) & 1 << 5) != 0; }
        public boolean priority(int index) { return (flags(index) & 1 << 6) != 0; }
        public boolean priorityShader(int index) { return (flags(index) & 1 << 7) != 0; }
        public boolean ghost(int index) { return (flags(index) & 1 << 8) != 0; }
        public boolean ghostColour(int index) { return (flags(index) & 1 << 9) != 0; }
        public SpriteSatEntry.PixelOperation pixelOperation(int index) { return OPERATIONS[flags(index) >>> 10]; }

        public Tile tile(int index) {
            Objects.checkIndex(index, tileCount());
            return new Tile(layer(index), patternId(index), palette(index), hFlip(index), vFlip(index),
                    priority(index), x(index), y(index), width(index), height(index), priorityShader(index),
                    occlusionMask(index), ghost(index), ghostAlpha(index), rowStart(index), rowEnd(index),
                    subject(index), ghostColour(index), pixelOperation(index));
        }

        public boolean hasHeadTransforms() {
            for (Subject subject : subjects) if (subject.head() != null) return true;
            return false;
        }

        /**
         * Rewind keeps the visual payload and can share equal columns with an older checkpoint.
         * Subjects retain producer identity, including distinct subjects that compare equal.
         */
        public Frame forRewind(int previousCount, IntFunction<Frame> previousAt) {
            if (tileCount() == 0 && primitives.isEmpty() && patternIds.length == 0) return EMPTY;
            int[] sharedTiles = null, sharedStyles = null, sharedIds = null;
            Subject[] sharedSubjects = null;
            long[] sharedWords = null;
            for (int i = 0; i < previousCount; i++) {
                Frame previous = previousAt.apply(i);
                if (previous == null) continue;
                if (sharedTiles == null && Arrays.equals(tiles, previous.tiles)) sharedTiles = previous.tiles;
                if (sharedStyles == null && Arrays.equals(styles, previous.styles)) sharedStyles = previous.styles;
                if (sharedSubjects == null && sameSubjectIdentities(previous.subjects))
                    sharedSubjects = previous.subjects;
                if (sharedIds == null && Arrays.equals(patternIds, previous.patternIds)) sharedIds = previous.patternIds;
                if (sharedWords == null && Arrays.equals(patternWords, previous.patternWords)) sharedWords = previous.patternWords;
                if (sharedTiles != null && sharedStyles != null && sharedSubjects != null
                        && sharedIds != null && sharedWords != null) break;
            }
            if (sharedTiles == null) sharedTiles = tiles;
            if (sharedStyles == null) sharedStyles = styles;
            if (sharedSubjects == null) sharedSubjects = subjects;
            if (sharedIds == null) sharedIds = patternIds;
            if (sharedWords == null) sharedWords = patternWords;
            if (motion == null && sharedTiles == tiles && sharedStyles == styles && sharedSubjects == subjects
                    && sharedIds == patternIds && sharedWords == patternWords) return this;
            return new Frame(sharedTiles, sharedStyles, sharedSubjects, primitives, sharedIds, sharedWords, null);
        }

        private boolean sameSubjectIdentities(Subject[] other) {
            if (subjects.length != other.length) return false;
            for (int i = 0; i < subjects.length; i++) {
                if (subjects[i] != other[i]) return false;
            }
            return true;
        }

        public boolean sharesStorageWith(Frame other) {
            return tiles == other.tiles && styles == other.styles && subjects == other.subjects
                    && patternIds == other.patternIds && patternWords == other.patternWords;
        }

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            return other instanceof Frame frame && Arrays.equals(tiles, frame.tiles) && Arrays.equals(styles, frame.styles)
                    && Arrays.equals(subjects, frame.subjects) && primitives.equals(frame.primitives)
                    && Arrays.equals(patternIds, frame.patternIds) && Arrays.equals(patternWords, frame.patternWords);
        }

        private boolean matchesPose(SpriteFrameScratch scratch) {
            // Versioned art still takes the full freeze and value comparison path.
            return scratch.referencedCount == 0 && patternIds.length == 0 && primitives.isEmpty()
                    && Arrays.equals(tiles, 0, tiles.length, scratch.tiles, 0, scratch.tileCount * TILE_INTS)
                    && Arrays.equals(styles, 0, styles.length, scratch.styles, 0, scratch.styleCount * STYLE_INTS)
                    && matchesPoseSubjects(scratch);
        }

        private boolean matchesPoseSubjects(SpriteFrameScratch scratch) {
            // API 29 lacks the Object[] range overload. A pose compares values, whereas
            // rewind sharing above needs the original subject identities.
            if (subjects.length != scratch.subjectCount) return false;
            for (int i = 0; i < subjects.length; i++) {
                if (!Objects.equals(subjects[i], scratch.subjects[i])) return false;
            }
            return true;
        }

        @Override public int hashCode() {
            return 31 * Arrays.hashCode(tiles) + Arrays.hashCode(patternIds);
        }
    }

    /** Mutable only while the loop-tail producer runs. */
    static final class Builder {
        final List<Primitive> primitives = new ArrayList<>();
        final SpriteFrameScratch scratch;
        final int cameraX, cameraY;
        final Function<Object, Attributes> descriptorDecoder;
        int hudInset;
        Layer layer = Layer.OBJECT;

        Builder(int cameraX, int cameraY, Function<Object, Attributes> descriptorDecoder, SpriteFrameScratch scratch) {
            this.cameraX = cameraX;
            this.cameraY = cameraY;
            this.descriptorDecoder = descriptorDecoder;
            this.scratch = scratch;
        }

        int tileCount() { return scratch.tileCount; }

        void add(GraphicsManager graphics, int id, Object descriptor,
                 float x, float y, float width, float height) {
            add(graphics, id, descriptor, x - cameraX, y - cameraY, width, height, 0, 8);
        }

        void addRows(GraphicsManager graphics, int id, Object descriptor,
                     int x, int y, int rowStart, int rowEnd) {
            add(graphics, id, descriptor, x - cameraX, y - cameraY, 8, 8, rowStart, rowEnd);
        }

        private void add(GraphicsManager graphics, int id, Object descriptor, float x, float y,
                         float width, float height, int rowStart, int rowEnd) {
            Attributes desc = descriptorDecoder.apply(descriptor);
            boolean ghost = graphics.isGhostRenderEffectActive();
            var operation = graphics.currentSpritePixelOperation;
            // Keep native SAT admission camera-relative. Only the admitted HUD tiles
            // need a stable screen position when another picture replays this table.
            if (layer.isHud()) x += hudInset;
            scratch.add(layer, id, desc.palette(), desc.hFlip(), desc.vFlip(), desc.priority(),
                    x, y, width, height, graphics.isUseSpritePriorityShader(),
                    graphics.getCurrentSpriteTileOcclusionPaletteMask(), ghost, graphics.getGhostRenderAlpha(),
                    rowStart, rowEnd, graphics.spritePresentationSubject, graphics.isGhostRenderColourPreserved(), operation);
            if (!ghost && graphics.spriteMotionOwner != null)
                scratch.bindMotion(graphics.spriteMotionOwner);
            if (operation == SpriteSatEntry.PixelOperation.SHADOW_15)
                scratch.bind(id, graphics.scenePatternSample(id));
        }

        /**
         * Direct SAT entry ingestion for CPU presentation preparation: expands the entry's
         * tiles straight into {@link SpriteFrameScratch} without packing/decoding a transient
         * {@code PatternDesc} or dispatching per-tile {@code TileConsumer} callbacks.
         */
        void addSatEntry(GraphicsManager graphics, SpriteSatEntry entry) {
            SpritePiece piece = entry.piece();
            int colCount = piece.colCountTiles();
            int rowCount = piece.rowCountTiles();
            String debugSource = piece.debugSource();
            if (debugSource != null) {
                layer = SpritePresentation.layerNamed(debugSource);
            }
            if (colCount <= 0 || rowCount <= 0) return;

            Layer activeLayer = layer;
            Subject subject = Objects.requireNonNull(entry.presentationSubject(), "subject");
            SpriteSatEntry.PixelOperation operation = Objects.requireNonNull(entry.pixelOperation(), "pixel operation");
            boolean entryGhost = entry.isGhost();
            boolean ghost = entryGhost || graphics.isGhostRenderEffectActive();
            float ghostAlpha = entryGhost
                    ? Math.max(0.0f, Math.min(1.0f, entry.ghost().alpha()))
                    : graphics.getGhostRenderAlpha();
            boolean ghostColour = entryGhost
                    ? entry.ghost().preserveColour()
                    : graphics.isGhostRenderColourPreserved();
            boolean priorityShader = graphics.isUseSpritePriorityShader();
            int occlusionMask = entry.tileOcclusionPaletteMask();
            MotionPacket.Binding motionOwner = !ghost
                    ? (graphics.spriteMotionCollection != null ? entry.motionOwner() : graphics.spriteMotionOwner)
                    : null;
            boolean bindShadow = operation == SpriteSatEntry.PixelOperation.SHADOW_15;

            int pieceX = piece.x();
            int pieceY = piece.y();
            int widthTiles = piece.widthTiles();
            int heightTiles = piece.heightTiles();
            int firstPatternIndex = piece.firstPatternIndex();
            int palette = piece.paletteIndex();
            boolean hFlip = piece.hFlip();
            boolean vFlip = piece.vFlip();
            boolean effectivePriority = piece.effectiveHighPriority();
            int startCol = piece.startColTile();
            int startRow = piece.startRowTile();
            int xOffset = (activeLayer.isHud() ? hudInset : 0) - cameraX;
            int yOffset = -cameraY;
            boolean wrapY = graphics.isVerticalWrapAdjustEnabled();
            boolean unclipped = entry.visibleTopY() <= pieceY && entry.visibleBottomY() >= piece.endYExclusive();

            if (unclipped) {
                int styleIdx = scratch.resolveStyle(activeLayer, palette, hFlip, vFlip, effectivePriority,
                        8f, 8f, priorityShader, occlusionMask, ghost, ghostAlpha, 0, 8,
                        subject, ghostColour, operation);
                scratch.ensureTileCapacity(rowCount * colCount);
                for (int ty = 0; ty < rowCount; ty++) {
                    int sourceRow = startRow + ty;
                    int drawRow = vFlip ? heightTiles - 1 - sourceRow : sourceRow;
                    int rawDrawY = pieceY + drawRow * 8;
                    float tileY = (wrapY ? graphics.adjustVerticalWrapY(rawDrawY) : rawDrawY) + yOffset;
                    for (int tx = 0; tx < colCount; tx++) {
                        int sourceCol = startCol + tx;
                        int drawCol = hFlip ? widthTiles - 1 - sourceCol : sourceCol;
                        int patternIndex = firstPatternIndex + sourceCol * heightTiles + sourceRow;
                        float tileX = pieceX + drawCol * 8 + xOffset;
                        scratch.addTileFast(patternIndex, tileX, tileY, styleIdx);
                        if (motionOwner != null) scratch.bindMotion(motionOwner);
                        if (bindShadow) scratch.bind(patternIndex, graphics.scenePatternSample(patternIndex));
                    }
                }
                return;
            }

            for (int ty = 0; ty < rowCount; ty++) {
                int sourceRow = startRow + ty;
                int drawRow = vFlip ? heightTiles - 1 - sourceRow : sourceRow;
                int rawDrawY = pieceY + drawRow * 8;
                int rowStart = entry.visibleTileRowStart(rawDrawY);
                int rowEnd = entry.visibleTileRowEnd(rawDrawY);
                if (rowStart >= rowEnd) continue;
                int styleIdx = scratch.resolveStyle(activeLayer, palette, hFlip, vFlip, effectivePriority,
                        8f, 8f, priorityShader, occlusionMask, ghost, ghostAlpha, rowStart, rowEnd,
                        subject, ghostColour, operation);
                scratch.ensureTileCapacity(colCount);
                float tileY = (wrapY ? graphics.adjustVerticalWrapY(rawDrawY) : rawDrawY) + yOffset;
                for (int tx = 0; tx < colCount; tx++) {
                    int sourceCol = startCol + tx;
                    int drawCol = hFlip ? widthTiles - 1 - sourceCol : sourceCol;
                    int patternIndex = firstPatternIndex + sourceCol * heightTiles + sourceRow;
                    float tileX = pieceX + drawCol * 8 + xOffset;
                    scratch.addTileFast(patternIndex, tileX, tileY, styleIdx);
                    if (motionOwner != null) scratch.bindMotion(motionOwner);
                    if (bindShadow) scratch.bind(patternIndex, graphics.scenePatternSample(patternIndex));
                }
            }
        }
    }

    private SpritePresentation() { }

    /** The owning renderer decodes its opaque descriptor; this buffer knows only primitive attributes. */
    public static Frame prepare(GraphicsManager graphics, int cameraX, int cameraY, Runnable producer,
                                Function<Object, Attributes> descriptorDecoder) {
        return prepare(graphics, cameraX, cameraY, producer, descriptorDecoder, null);
    }

    /**
     * Comparison only, never a publication. A stationary pose often emits exactly
     * the same tiles for dozens of updates. Run its producer each time, but keep
     * the previous value when every packed column still matches.
     */
    public static Frame comparePose(GraphicsManager graphics, Runnable producer,
                                    Function<Object, Attributes> descriptorDecoder, Frame previous) {
        return prepare(graphics, 0, 0, producer, descriptorDecoder, previous);
    }

    private static Frame prepare(GraphicsManager graphics, int cameraX, int cameraY, Runnable producer,
                                 Function<Object, Attributes> descriptorDecoder, Frame previous) {
        if (graphics.spritePresentationBuilder != null || graphics.isSpriteSatCollectionActive())
            throw new IllegalStateException("nested sprite preparation");
        // Preparation is never nested; a reentrant caller would still get private storage.
        SpriteFrameScratch scratch = graphics.spritePresentationScratch != null
                ? graphics.spritePresentationScratch : new SpriteFrameScratch();
        graphics.spritePresentationScratch = null;
        scratch.clear();
        Builder builder = new Builder(cameraX, cameraY, descriptorDecoder, scratch);
        boolean priority = graphics.isUseSpritePriorityShader();
        int mask = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        boolean ghost = graphics.isGhostRenderEffectActive();
        boolean ghostColour = graphics.isGhostRenderColourPreserved();
        float alpha = graphics.getGhostRenderAlpha();
        graphics.spritePresentationBuilder = builder;
        try {
            producer.run();
            // This is the displayed sprite table's art, not a snapshot of every
            // staging-bank slot. Unreferenced DPLC tails retain arbitrary older
            // animation data and cannot affect this frame's presentation.
            scratch.sortPatterns(true);
            if (previous != null && builder.primitives.isEmpty() && previous.matchesPose(scratch)) return previous;
            // An empty preparation is still a distinct publication for motion and scroll pairing.
            return new Frame(scratch, builder.primitives, scratch.freezeMotion(graphics.spriteMotionCollection));
        } finally {
            scratch.clear();
            graphics.spritePresentationScratch = scratch;
            graphics.spritePresentationBuilder = null;
            graphics.cancelSpritePresentationCollection();
            if (ghost) graphics.beginGhostRenderEffect(alpha, ghostColour); else graphics.endGhostRenderEffect();
            graphics.setUseSpritePriorityShader(priority);
            graphics.setCurrentSpriteTileOcclusionPaletteMask(mask);
        }
    }

    /** Draws the visible pixel rows of a prepared 8x8 tile whose top is at {@code y}. */
    public static void renderTileRows(GraphicsManager graphics, Tile tile, Object descriptor, int x, int y) {
        graphics.renderPatternRowsWithId(tile.patternId(), descriptor, tile.palette(), tile.hFlip(), tile.vFlip(),
                tile.priority(), x, y, tile.rowStart(), tile.rowEnd());
    }

    public static boolean isPreparing(GraphicsManager graphics) {
        return graphics.spritePresentationBuilder != null;
    }

    public static Subject subject(GraphicsManager graphics) { return graphics.spritePresentationSubject; }

    /** Records source coordinates before SAT clipping; preparation rebases them with the native tiles. */
    public static void withHead(GraphicsManager graphics, HeadTransform head, Runnable producer) {
        Subject subject = graphics.spritePresentationSubject;
        withSubject(graphics, new Subject(subject.id(), subject.part(), subject.suppressed(),
                subject.headScalePercent(), head, subject.body()), producer);
    }

    public static void bindPatternVersions(GraphicsManager graphics, Map<Integer, PatternVersion> versions) {
        Builder builder = graphics.spritePresentationBuilder;
        if (builder != null) versions.forEach(builder.scratch::bind);
    }

    /** Bind directly into the current producer, without an intermediate bank map. */
    public static void bindPatternVersion(GraphicsManager graphics, int id, PatternVersion version) {
        Builder builder = graphics.spritePresentationBuilder;
        if (builder != null) builder.scratch.bind(id, version);
    }

    public static void bindPatternVersion(GraphicsManager graphics, int id, long a, long b, long c, long d) {
        Builder builder = graphics.spritePresentationBuilder;
        if (builder != null) builder.scratch.bind(id, a, b, c, d);
    }

    /**
     * Lambda-free form of {@link #withSubject} for per-tile loops: installs {@code subject}
     * and returns the previous tag, which the caller restores with {@link #restoreSubject}
     * in a {@code finally} block.
     */
    public static Subject enterSubject(GraphicsManager graphics, Subject subject) {
        Subject previous = graphics.spritePresentationSubject;
        graphics.spritePresentationSubject = java.util.Objects.requireNonNull(subject, "subject");
        return previous;
    }

    public static void restoreSubject(GraphicsManager graphics, Subject previous) {
        graphics.spritePresentationSubject = previous;
    }

    /** Scope tags at the producer; SAT replay carries the immutable tag through its native post-pass. */
    public static void withSubject(GraphicsManager graphics, Subject subject, Runnable producer) {
        Subject previous = graphics.spritePresentationSubject;
        graphics.spritePresentationSubject = java.util.Objects.requireNonNull(subject, "subject");
        try { producer.run(); }
        finally { graphics.spritePresentationSubject = previous; }
    }

    public static void layer(GraphicsManager graphics, Layer layer) {
        if (graphics.spritePresentationBuilder != null) graphics.spritePresentationBuilder.layer = layer;
    }

    /** The HUD and its counters share the picture's left margin throughout SAT replay. */
    public static void beginHud(GraphicsManager graphics, int inset) {
        Builder builder = graphics.spritePresentationBuilder;
        if (builder == null) return;
        builder.layer = Layer.HUD;
        builder.hudInset = inset;
    }

    /** A producer's semantic layer survives SAT admission independently of its object-slot owner. */
    public static void withLayer(GraphicsManager graphics, Layer layer, Runnable producer) {
        Builder builder = graphics == null ? null : graphics.spritePresentationBuilder;
        if (builder == null) { producer.run(); return; }
        Layer previous = builder.layer;
        builder.layer = java.util.Objects.requireNonNull(layer, "layer");
        try { producer.run(); }
        finally { builder.layer = previous; }
    }

    /** Engine presentation bridge; atlas residency is not part of the creator API. */
    public static PatternVersion patternSample(GraphicsManager graphics, int patternId) {
        return graphics.scenePatternSample(patternId);
    }

    /** Graphics-owned CPU geometry; game/network presenters choose their own wire representation. */
    public enum PrimitiveKind { RECTANGLE, VERTEX }
    public record Vertex(int x1, int y1, int x2, int y2, int argb) { }
    public record PrimitiveGeometry(PrimitiveKind kind, int method, List<Vertex> vertices) {
        public PrimitiveGeometry { vertices = List.copyOf(vertices); }
    }

    /** GL command records stay package-private and outside the creator contract. */
    public static PrimitiveGeometry geometry(Primitive primitive) {
        int method;
        List<GLCommand.PresentationPrimitive> values;
        if (primitive.primitive() instanceof GLCommand.PresentationPrimitive value) {
            method = Math.max(0, value.method()); values = List.of(value);
        } else if (primitive.primitive() instanceof GLCommandGroup.PresentationGroup group) {
            method = group.method(); values = group.vertices();
        } else throw new IllegalStateException("Opaque geometry cannot be projected");
        var kind = values.getFirst().type() == GLCommand.CommandType.RECTI
                ? PrimitiveKind.RECTANGLE : PrimitiveKind.VERTEX;
        var vertices = new ArrayList<Vertex>();
        for (var value : values) {
            if (value.blend() != GLCommand.BlendType.SOLID && value.blend() != GLCommand.BlendType.ONE_MINUS_SRC_ALPHA) {
                throw new IllegalStateException("Unsupported scene primitive blend");
            }
            int color = Math.round(value.alpha() * 255) << 24 | Math.round(value.red() * 255) << 16
                    | Math.round(value.green() * 255) << 8 | Math.round(value.blue() * 255);
            vertices.add(new Vertex(value.x1(), value.y1(), value.x2(), value.y2(), color));
        }
        return new PrimitiveGeometry(kind, method, vertices);
    }

    /** Samples the graphics upload's existing 64 palette-index bytes, independent of gameplay types. */
    static PatternVersion patternVersion(byte[] pixels) {
        return new PatternVersion(pack(pixels, 0), pack(pixels, 16), pack(pixels, 32), pack(pixels, 48));
    }

    private static long pack(byte[] pixels, int first) {
        long value = 0;
        for (int i = 0; i < 16; i++) value |= (long) (pixels[first + i] & 15) << (4 * i);
        return value;
    }
}
