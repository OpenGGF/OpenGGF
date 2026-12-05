package com.openggf.graphics;

import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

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
    public record Body(Role role, int anchorX, int anchorY) {
        public Body { java.util.Objects.requireNonNull(role, "role"); }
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
     * One prepared tile. {@code rowStart}/{@code rowEnd} are the visible pixel rows of an
     * 8x8 tile in screen order ({@code 0}/{@code 8} when whole): a VDP sprite mask can
     * hide single scanlines.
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

    public record Frame(List<Tile> tiles, List<Primitive> primitives, Map<Integer, PatternVersion> patternVersions) {
        public Frame { tiles = List.copyOf(tiles); primitives = List.copyOf(primitives); patternVersions = Map.copyOf(patternVersions); }
        public Frame(List<Tile> tiles) { this(tiles, List.of(), Map.of()); }
        public static Frame empty() { return new Frame(List.of()); }

        @Override
        public boolean equals(Object object) {
            return this == object || object instanceof Frame other
                    && tiles.equals(other.tiles) && primitives.equals(other.primitives)
                    && patternVersions.equals(other.patternVersions);
        }
    }

    /** Mutable only while the loop-tail producer runs; finish makes a defensive immutable copy. */
    static final class Builder {
        final ArrayList<Tile> tiles;
        final List<Primitive> primitives = new ArrayList<>();
        final HashMap<Integer, PatternVersion> patternVersions;
        int firstPatternVersion = Integer.MAX_VALUE;
        int lastPatternVersion = Integer.MIN_VALUE;
        final int cameraX, cameraY;
        final Function<Object, Attributes> descriptorDecoder;
        Layer layer = Layer.OBJECT;
        Builder(int cameraX, int cameraY, Function<Object, Attributes> descriptorDecoder, Scratch scratch) {
            this.cameraX = cameraX; this.cameraY = cameraY; this.descriptorDecoder = descriptorDecoder;
            this.tiles = scratch.tiles; this.patternVersions = scratch.patternVersions;
        }

        void add(GraphicsManager graphics, int id, Object descriptor,
                 float x, float y, float width, float height) {
            Attributes desc = descriptorDecoder.apply(descriptor);
            tiles.add(new Tile(layer, id, desc.palette(), desc.hFlip(), desc.vFlip(),
                    desc.priority(), x - cameraX, y - cameraY, width, height,
                    graphics.isUseSpritePriorityShader(), graphics.getCurrentSpriteTileOcclusionPaletteMask(),
                    graphics.isGhostRenderEffectActive(), graphics.getGhostRenderAlpha(), 0, 8,
                    graphics.spritePresentationSubject, graphics.isGhostRenderColourPreserved(),
                    graphics.currentSpritePixelOperation));
            SpriteMotionInternalAccess.emitted(graphics, tiles.getLast());
            if (graphics.currentSpritePixelOperation == SpriteSatEntry.PixelOperation.SHADOW_15)
                bindPatternVersion(graphics, id, graphics.scenePatternSample(id));
        }
        void addRows(GraphicsManager graphics, int id, Object descriptor,
                     int x, int y, int rowStart, int rowEnd) {
            Attributes desc = descriptorDecoder.apply(descriptor);
            tiles.add(new Tile(layer, id, desc.palette(), desc.hFlip(), desc.vFlip(),
                    desc.priority(), x - cameraX, y - cameraY, 8, 8,
                    graphics.isUseSpritePriorityShader(), graphics.getCurrentSpriteTileOcclusionPaletteMask(),
                    graphics.isGhostRenderEffectActive(), graphics.getGhostRenderAlpha(), rowStart, rowEnd,
                    graphics.spritePresentationSubject, graphics.isGhostRenderColourPreserved(),
                    graphics.currentSpritePixelOperation));
            SpriteMotionInternalAccess.emitted(graphics, tiles.getLast());
            if (graphics.currentSpritePixelOperation == SpriteSatEntry.PixelOperation.SHADOW_15)
                bindPatternVersion(graphics, id, graphics.scenePatternSample(id));
        }
    }

    /**
     * Renderer-owned working storage for one preparation at a time. Preparation runs every
     * frame and only publishes defensive immutable copies, so its growable buffers are reused.
     */
    static final class Scratch {
        final ArrayList<Tile> tiles = new ArrayList<>();
        final HashMap<Integer, PatternVersion> patternVersions = new HashMap<>();
        final java.util.BitSet referenced = new java.util.BitSet();
        void clear() { tiles.clear(); patternVersions.clear(); referenced.clear(); }
    }

    private SpritePresentation() { }

    /** The owning renderer decodes its opaque descriptor; this buffer knows only primitive attributes. */
    public static Frame prepare(GraphicsManager graphics, int cameraX, int cameraY, Runnable producer,
                                Function<Object, Attributes> descriptorDecoder) {
        if (graphics.spritePresentationBuilder != null || graphics.isSpriteSatCollectionActive())
            throw new IllegalStateException("nested sprite preparation");
        // Preparation is never nested; a reentrant caller would still get private storage.
        Scratch scratch = graphics.spritePresentationScratch != null ? graphics.spritePresentationScratch : new Scratch();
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
            return new Frame(builder.tiles, builder.primitives, referencedPatterns(builder, scratch.referenced));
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

    private static final long MAX_REFERENCED_RANGE = 1 << 20;

    private static Map<Integer, PatternVersion> referencedPatterns(Builder builder, java.util.BitSet referenced) {
        Map<Integer, PatternVersion> referencedPatterns = new HashMap<>();
        int first = builder.firstPatternVersion, last = builder.lastPatternVersion;
        if (first > last) return referencedPatterns;
        List<Tile> tiles = builder.tiles;
        if ((long) last - first < MAX_REFERENCED_RANGE) {
            // Mark referenced versioned addresses, then publish the already boxed keys:
            // tiles repeat addresses, and static ROM art has no mutable DPLC generation.
            for (int i = 0, n = tiles.size(); i < n; i++) {
                int id = tiles.get(i).patternId();
                if (id >= first && id <= last) referenced.set(id - first);
            }
            if (referenced.isEmpty()) return referencedPatterns;
            for (Map.Entry<Integer, PatternVersion> entry : builder.patternVersions.entrySet()) {
                if (entry.getValue() != null && referenced.get(entry.getKey() - first))
                    referencedPatterns.put(entry.getKey(), entry.getValue());
            }
            return referencedPatterns;
        }
        for (int i = 0, n = tiles.size(); i < n; i++) {
            // Most tiles reference static ROM art. Avoid boxing every static
            // address merely to discover it has no mutable DPLC generation.
            int id = tiles.get(i).patternId();
            if (id < first || id > last) continue;
            PatternVersion version = builder.patternVersions.get(id);
            if (version != null) referencedPatterns.put(id, version);
        }
        return referencedPatterns;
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
        if (builder != null) {
            builder.patternVersions.putAll(versions);
            for (int id : versions.keySet()) {
                builder.firstPatternVersion = Math.min(builder.firstPatternVersion, id);
                builder.lastPatternVersion = Math.max(builder.lastPatternVersion, id);
            }
        }
    }

    /** Bind directly into the current producer, without an intermediate bank map. */
    public static void bindPatternVersion(GraphicsManager graphics, int id, PatternVersion version) {
        Builder builder = graphics.spritePresentationBuilder;
        if (builder != null) {
            builder.patternVersions.put(id, version);
            builder.firstPatternVersion = Math.min(builder.firstPatternVersion, id);
            builder.lastPatternVersion = Math.max(builder.lastPatternVersion, id);
        }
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
