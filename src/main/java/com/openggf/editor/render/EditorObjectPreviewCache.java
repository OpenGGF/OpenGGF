package com.openggf.editor.render;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.Level;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.platform.memory.MemoryUtil;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;

/**
 * Detached ROM mapping thumbnails shared by editor front ends. Reuses the production CPU
 * rasterizer; never constructs gameplay objects, admits PLC jobs, or writes world/rewind state.
 * Textures belong to the drawing front end's GL context and are released before it closes.
 */
public final class EditorObjectPreviewCache implements AutoCloseable {
    public record Sprite(int texture, int width, int height, int originX, int originY) { }
    /** Pure-CPU rasterized sprite picture safe for off-main-thread thumbnail generation. */
    public record Raster(int width, int height, int originX, int originY, int[] argb) { }
    private com.openggf.level.objects.creation.CreationLibrary library;
    private record Key(Object pose, boolean hFlip, boolean vFlip) { }
    private static final int LIMIT = 512;
    private final Map<Key, Sprite> sprites = new LinkedHashMap<>(32, .75f, true);
    private final java.util.List<Integer> retired = new java.util.ArrayList<>();
    /** What each placement on screen looks like, by identity: an edited placement is another object. */
    private final Map<ObjectSpawn, Object> drawn = new java.util.IdentityHashMap<>();
    private static final Object NO_PICTURE = new Object();
    private static final int DRAWN_LIMIT = 8192;
    private Level level;
    private com.openggf.level.objects.creation.LookSet looks;
    private Map<String, ObjectSpriteSheet> sourceArt;
    private Map<String, ObjectSpriteSheet> art = Map.of();
    private EditorStockObjectPalette palette;
    private int[] colors = new int[64], spare = new int[64];
    private ObjectSpriteSheet ringSheet;
    private Key ringPose;
    private int generation;

    /** Changes whenever other objects may have gained or lost their picture. */
    public int generation() { return generation; }

    public void refresh(Level level, EditorStockObjectPalette palette) {
        // ImGui/HUD commands retain texture handles until their frame is submitted.
        for (int texture : retired) glDeleteTextures(texture);
        retired.clear();
        var art = LevelObjectArt.sheets(level);
        int[] next = spare;
        java.util.Arrays.fill(next, 0);
        if (level != null) for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++)
            for (int color = 0; color < 16; color++) {
                var rgb = level.getPalette(line).getColor(color);
                next[line * 16 + color] = 0xff000000 | (rgb.r & 255) << 16 | (rgb.g & 255) << 8 | rgb.b & 255;
            }
        var current = level instanceof com.openggf.level.AbstractLevel base ? com.openggf.level.LevelCreations.library(base) : null;
        var nextLooks = com.openggf.level.LevelCreations.looks(level);
        if (looks != nextLooks || library != current || this.level != level || sourceArt != art || this.palette != palette) {
            generation++;
            drawn.clear();
        }
        if (looks != nextLooks || library != current || this.level != level || sourceArt != art || !java.util.Arrays.equals(colors, next)) {
            close();
            sourceArt = art;
            looks = nextLooks;
            this.art = new java.util.HashMap<>(art);
            looks.entries().forEach((key, look) -> this.art.computeIfPresent(key,
                    (ignored, sheet) -> com.openggf.game.LookArt.sheet(sheet, look, 0)));
            var rings = level == null ? null : level.getRingSpriteSheet();
            ringSheet = rings == null || rings.getFrameCount() == 0 ? null : new ObjectSpriteSheet(rings.getPatterns(),
                    java.util.List.of(new com.openggf.level.render.SpriteMappingFrame(rings.getFrame(0).pieces().stream()
                            .map(p -> new com.openggf.level.render.SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(),
                                    p.heightTiles(), p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex())).toList())),
                    rings.getPaletteIndex(), 0);
        }
        library = current;
        this.level = level;
        this.palette = palette;
        spare = colors;
        colors = next;
    }

    public boolean available(EditorStockObjectPalette.Entry entry) {
        // Some providers eagerly load other-zone sheets whose palette or mappings do not
        // describe a placeable object here. Keep those in the explicit all/internal view.
        if (entry.stockObjectId() != null && entry.previewArtKey() == null
                && !LevelObjectArt.sourceIds(level).contains(entry.stockObjectId())) return false;
        return palette != null && resolve(palette.previewSpawn(entry, 0, 0)) != null;
    }

    /** Preview the first changed character pose at the project start. */
    Sprite player(com.openggf.editor.project.EditorProjectDocument doc, String subject) {
        var key = new Key(subject, false, false);
        if (sprites.containsKey(key)) return sprites.get(key);
        var sprite = com.openggf.editor.sprite.EditorLooks.preview(doc, subject);
        if (sprite != null) {
            var frame = sprite.frames().getFirst();
            int[] pixels = new int[frame.length()];
            for (int i = 0; i < pixels.length; i++) {
                int index = frame.pixel(i);
                if (index != 0) pixels[i] = sprite.usesCustomPalette()
                        ? 0xff000000 | com.openggf.level.objects.creation.CreationPalette.rgb(looks.find(subject).colors().color(index))
                        : colors[sprite.palette()*16 + index];
            }
            return upload(key, new Picture(sprite.width(), sprite.height(), sprite.width()/2, sprite.height()/2, pixels));
        }
        sprites.put(key, null);
        return null;
    }

    private record Resolved(ObjectPreview pose, java.util.List<ObjectSpriteSheet> sheets) { }
    private Resolved resolve(ObjectSpawn spawn) {
        if (palette == null) return null;
        var pose = palette.preview(spawn);
        if (pose.parts().isEmpty()) return null;
        var sheets = new java.util.ArrayList<ObjectSpriteSheet>();
        for (var part : pose.parts()) {
            var sheet = "ring".equals(part.artKey()) ? ringSheet : art.get(part.artKey());
            if (sheet == null || part.frame() < 0 || part.frame() >= sheet.getFrameCount()
                    || sheet.getFrame(part.frame()).pieces().isEmpty()) return null;
            sheets.add(sheet);
        }
        return new Resolved(pose, java.util.List.copyOf(sheets));
    }

    public Sprite ring() {
        if (ringSheet == null) return null;
        if (ringPose == null) ringPose = new Key(new Resolved(ObjectPreview.frame("ring", 0), java.util.List.of(ringSheet)), false, false);
        return sprites.containsKey(ringPose) ? sprites.get(ringPose) : sprite((Resolved) ringPose.pose(), 0);
    }

    /** The picture of a placement or brush, or null when it has none. A level's own placements are looked up once. */
    public Sprite sprite(ObjectSpawn spawn) {
        Object known = drawn.get(spawn);
        if (known == null) {
            Sprite found = make(spawn);
            // Brushes and things in the hand are new objects every frame; they must not pile up.
            if (drawn.size() >= DRAWN_LIMIT) drawn.clear();
            known = found == null ? NO_PICTURE : found;
            drawn.put(spawn, known);
        }
        return known == NO_PICTURE ? null : (Sprite) known;
    }

    private Sprite make(ObjectSpawn spawn) {
        if (library != null && spawn.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation placement) {
            var sprite = library.find(placement.creationId());
            if (sprite != null) return own(sprite, library, sprite.id(), idle(sprite).steps().getFirst().frame(), spawn.renderFlags());
            sprite = lent == null ? null : lent.find(placement.creationId());
            return sprite == null ? null : own(sprite, lent, new Lent(sprite), idle(sprite).steps().getFirst().frame(), spawn.renderFlags());
        }
        return sprite(resolve(spawn), spawn.renderFlags());
    }

    private record Own(Object sprite, int frame) { }
    /** A borrowed drawing, told apart by being that one and not by all its pixels. */
    private record Lent(com.openggf.level.objects.creation.CreationDefinition sprite) {
        @Override public boolean equals(Object other) { return other instanceof Lent that && that.sprite == sprite; }
        @Override public int hashCode() { return System.identityHashCode(sprite); }
    }
    private com.openggf.level.objects.creation.CreationLibrary lent;

    /** Drawings to fall back on for sprites the level no longer has, such as those a stamp carries; null for none. */
    public void lend(com.openggf.level.objects.creation.CreationLibrary drawings) { lent = drawings; }

    /** One of the creator's own sprites as it moves when nothing happens, at {@code tick} sixtieths of a second; null when it is gone. */
    public Sprite sprite(String creationId, long tick) {
        var sprite = library == null ? null : library.find(creationId);
        return sprite == null ? null : own(sprite, library, sprite.id(), com.openggf.editor.sprite.SpriteStudioAnimations.frameAt(idle(sprite), tick), 0);
    }

    private static com.openggf.level.objects.creation.CreationDefinition.Animation idle(com.openggf.level.objects.creation.CreationDefinition sprite) {
        return sprite.animation(com.openggf.level.objects.creation.CreationDefinition.Role.IDLE);
    }

    private Sprite own(com.openggf.level.objects.creation.CreationDefinition sprite, com.openggf.level.objects.creation.CreationLibrary library,
                       Object identity, int index, int flags) {
        var key = new Key(new Own(identity, index), (flags & 1) != 0, (flags & 2) != 0);
        if (sprites.containsKey(key)) return sprites.get(key);
        var frame = sprite.frames().get(index);
        int[] pixels = new int[frame.length()];
        for (int i = 0; i < pixels.length; i++) {
            int color = frame.pixel(i);
            if (color != 0) pixels[i] = sprite.usesCustomPalette()
                    ? 0xff000000 | com.openggf.level.objects.creation.CreationPalette.rgb(library.palettes().get(sprite.palette() - 4).color(color))
                    : colors[sprite.palette() * 16 + color];
        }
        return upload(key, new Picture(sprite.width(), sprite.height(), sprite.width()/2, sprite.height()/2, pixels));
    }
    private record Picture(int width, int height, int originX, int originY, int[] argb) {}
    private Sprite sprite(Resolved resolved, int flags) {
        if (resolved == null) return null;
        var key = new Key(resolved, (flags & 1) != 0, (flags & 2) != 0);
        if (sprites.containsKey(key)) return sprites.get(key);
        var pieces = new java.util.ArrayList<com.openggf.level.render.SpriteMappingPiece>();
        int[] palette = colors;
        var tiles = new java.util.ArrayList<com.openggf.level.Pattern>();
        var offsets = new java.util.IdentityHashMap<ObjectSpriteSheet, Integer>();
        for (int i = 0; i < resolved.pose().parts().size(); i++) {
            var part = resolved.pose().parts().get(i);
            var sheet = resolved.sheets().get(i);
            int offset = offsets.computeIfAbsent(sheet, source -> {
                int base = tiles.size(); java.util.Collections.addAll(tiles, source.getPatterns()); return base;
            });
            int paletteLine = part.paletteLine() < 0 ? sheet.getPaletteIndex() : part.paletteLine();
            var look = looks.find(part.artKey());
            if (look != null && look.colors() != null) {
                if (palette == colors) palette = colors.clone();
                int line = (Math.max(0, paletteLine) + sheet.getFrame(part.frame()).pieces().getFirst().paletteIndex()) & 3;
                for (int n = 1; n < 16; n++) palette[line*16+n] = 0xff000000
                        | com.openggf.level.objects.creation.CreationPalette.rgb(look.colors().color(n));
            }
            for (var piece : sheet.getFrame(part.frame()).pieces()) {
                int x = part.x() + (part.hFlip() ? -piece.xOffset() - piece.widthTiles() * 8 : piece.xOffset());
                int y = part.y() + (part.vFlip() ? -piece.yOffset() - piece.heightTiles() * 8 : piece.yOffset());
                pieces.add(new com.openggf.level.render.SpriteMappingPiece(x, y, piece.widthTiles(), piece.heightTiles(),
                        piece.tileIndex() + offset, part.hFlip() ^ piece.hFlip(), part.vFlip() ^ piece.vFlip(),
                        (paletteLine + piece.paletteIndex()) & 3, piece.priority()));
            }
        }
        var pixels = SpriteMappingRasterizer.rasterize(new com.openggf.level.render.SpriteMappingFrame(pieces),
                tiles.toArray(com.openggf.level.Pattern[]::new), palette, 0, 0);
        if (pixels.width() > 2048 || pixels.height() > 2048) return null;
        return upload(key, new Picture(pixels.width(), pixels.height(), pixels.originX(), pixels.originY(), pixels.argb()));
    }

    /**
     * Pure-CPU detached rasterizer sharing the exact same ROM mapping, look, ring, and custom
     * sprite decoding as {@link EditorObjectPreviewCache}, with zero GL calls so background
     * thumbnail threads can draw real object pictures safely.
     */
    public static SoftwareRasterizer softwareRasterizer(Level level, EditorStockObjectPalette palette) {
        return new SoftwareRasterizer(level, palette);
    }

    public static final class SoftwareRasterizer {
        private final com.openggf.level.objects.creation.CreationLibrary library;
        private final com.openggf.level.objects.creation.LookSet looks;
        private final Map<String, ObjectSpriteSheet> art;
        private final EditorStockObjectPalette palette;
        private final int[] colors;
        private final ObjectSpriteSheet ringSheet;
        private final Map<Key, Raster> cache = new LinkedHashMap<>(32, .75f, true);

        SoftwareRasterizer(Level level, EditorStockObjectPalette palette) {
            this.palette = palette;
            this.colors = new int[64];
            if (level != null) {
                for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) {
                    var p = level.getPalette(line);
                    if (p == null) continue;
                    for (int color = 0; color < 16; color++) {
                        var rgb = p.getColor(color);
                        colors[line * 16 + color] = 0xff000000
                                | (rgb.r & 255) << 16 | (rgb.g & 255) << 8 | (rgb.b & 255);
                    }
                }
            }
            this.library = level instanceof com.openggf.level.AbstractLevel base
                    ? com.openggf.level.LevelCreations.library(base)
                    : com.openggf.level.objects.creation.CreationLibrary.EMPTY;
            this.looks = level == null
                    ? com.openggf.level.objects.creation.LookSet.EMPTY
                    : com.openggf.level.LevelCreations.looks(level);
            var sourceArt = level == null ? Map.<String, ObjectSpriteSheet>of() : LevelObjectArt.sheets(level);
            var resolvedArt = new java.util.HashMap<>(sourceArt);
            looks.entries().forEach((key, look) -> resolvedArt.computeIfPresent(key,
                    (ignored, sheet) -> com.openggf.game.LookArt.sheet(sheet, look, 0)));
            this.art = resolvedArt;
            var rings = level == null ? null : level.getRingSpriteSheet();
            this.ringSheet = rings == null || rings.getFrameCount() == 0 ? null : new ObjectSpriteSheet(
                    rings.getPatterns(),
                    java.util.List.of(new com.openggf.level.render.SpriteMappingFrame(rings.getFrame(0).pieces().stream()
                            .map(p -> new com.openggf.level.render.SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(),
                                    p.heightTiles(), p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex())).toList())),
                    rings.getPaletteIndex(), 0);
        }

        public Raster ring() {
            if (ringSheet == null) return null;
            return rasterizeResolved(new Resolved(ObjectPreview.frame("ring", 0), java.util.List.of(ringSheet)), 0);
        }

        public Raster sprite(ObjectSpawn spawn) {
            if (spawn == null) return null;
            if (library != null && spawn.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation placement) {
                var sprite = library.find(placement.creationId());
                if (sprite == null || sprite.frames().isEmpty()) return null;
                boolean hFlip = (spawn.renderFlags() & 1) != 0;
                boolean vFlip = (spawn.renderFlags() & 2) != 0;
                var key = new Key(sprite.id(), hFlip, vFlip);
                if (cache.containsKey(key)) return cache.get(key);
                var idle = sprite.animation(com.openggf.level.objects.creation.CreationDefinition.Role.IDLE);
                int frameIdx = (idle != null && !idle.steps().isEmpty())
                        ? Math.clamp(idle.steps().getFirst().frame(), 0, sprite.frames().size() - 1) : 0;
                var frame = sprite.frames().get(frameIdx);
                int w = sprite.width(), h = sprite.height();
                int[] pixels = new int[w * h];
                boolean opaque = false;
                for (int y = 0; y < h; y++) {
                    int sy = vFlip ? (h - 1 - y) : y;
                    for (int x = 0; x < w; x++) {
                        int sx = hFlip ? (w - 1 - x) : x;
                        int color = frame.pixel(sy * w + sx) & 0xFF;
                        if (color != 0) {
                            int argb = sprite.usesCustomPalette()
                                    ? 0xff000000 | com.openggf.level.objects.creation.CreationPalette.rgb(
                                            library.palettes().get(sprite.palette() - 4).color(color))
                                    : colors[(Math.clamp(sprite.palette(), 0, 3)) * 16 + (color & 15)];
                            pixels[y * w + x] = argb;
                            opaque = true;
                        }
                    }
                }
                Raster result = opaque ? new Raster(w, h, w / 2, h / 2, pixels) : null;
                cache.put(key, result);
                return result;
            }
            if (palette == null) return null;
            var pose = palette.preview(spawn);
            if (pose.parts().isEmpty()) return null;
            var sheets = new java.util.ArrayList<ObjectSpriteSheet>();
            for (var part : pose.parts()) {
                var sheet = "ring".equals(part.artKey()) ? ringSheet : art.get(part.artKey());
                if (sheet == null || part.frame() < 0 || part.frame() >= sheet.getFrameCount()
                        || sheet.getFrame(part.frame()).pieces().isEmpty()) return null;
                sheets.add(sheet);
            }
            return rasterizeResolved(new Resolved(pose, java.util.List.copyOf(sheets)), spawn.renderFlags());
        }

        private Raster rasterizeResolved(Resolved resolved, int flags) {
            boolean hFlip = (flags & 1) != 0;
            boolean vFlip = (flags & 2) != 0;
            var key = new Key(resolved, hFlip, vFlip);
            if (cache.containsKey(key)) return cache.get(key);
            var pieces = new java.util.ArrayList<com.openggf.level.render.SpriteMappingPiece>();
            int[] pal = colors;
            var tiles = new java.util.ArrayList<com.openggf.level.Pattern>();
            var offsets = new java.util.IdentityHashMap<ObjectSpriteSheet, Integer>();
            for (int i = 0; i < resolved.pose().parts().size(); i++) {
                var part = resolved.pose().parts().get(i);
                var sheet = resolved.sheets().get(i);
                int offset = offsets.computeIfAbsent(sheet, source -> {
                    int base = tiles.size();
                    java.util.Collections.addAll(tiles, source.getPatterns());
                    return base;
                });
                int paletteLine = part.paletteLine() < 0 ? sheet.getPaletteIndex() : part.paletteLine();
                var look = looks.find(part.artKey());
                if (look != null && look.colors() != null) {
                    if (pal == colors) pal = colors.clone();
                    int line = (Math.max(0, paletteLine) + sheet.getFrame(part.frame()).pieces().getFirst().paletteIndex()) & 3;
                    for (int n = 1; n < 16; n++) {
                        pal[line * 16 + n] = 0xff000000
                                | com.openggf.level.objects.creation.CreationPalette.rgb(look.colors().color(n));
                    }
                }
                for (var piece : sheet.getFrame(part.frame()).pieces()) {
                    int x = part.x() + (part.hFlip() ? -piece.xOffset() - piece.widthTiles() * 8 : piece.xOffset());
                    int y = part.y() + (part.vFlip() ? -piece.yOffset() - piece.heightTiles() * 8 : piece.yOffset());
                    pieces.add(new com.openggf.level.render.SpriteMappingPiece(
                            x, y, piece.widthTiles(), piece.heightTiles(),
                            piece.tileIndex() + offset, part.hFlip() ^ piece.hFlip(), part.vFlip() ^ piece.vFlip(),
                            (paletteLine + piece.paletteIndex()) & 3, piece.priority()));
                }
            }
            var raw = SpriteMappingRasterizer.rasterize(new com.openggf.level.render.SpriteMappingFrame(pieces),
                    tiles.toArray(com.openggf.level.Pattern[]::new), pal, 0, 0);
            if (raw.width() <= 0 || raw.height() <= 0 || raw.width() > 2048 || raw.height() > 2048) {
                cache.put(key, null);
                return null;
            }
            int w = raw.width(), h = raw.height();
            int[] out = (hFlip || vFlip) ? new int[w * h] : raw.argb();
            boolean opaque = false;
            if (hFlip || vFlip) {
                for (int y = 0; y < h; y++) {
                    int sy = vFlip ? (h - 1 - y) : y;
                    for (int x = 0; x < w; x++) {
                        int sx = hFlip ? (w - 1 - x) : x;
                        int c = raw.argb()[sy * w + sx];
                        out[y * w + x] = c;
                        opaque |= (c >>> 24) != 0;
                    }
                }
            } else {
                for (int c : out) {
                    if ((c >>> 24) != 0) { opaque = true; break; }
                }
            }
            Raster result = opaque
                    ? new Raster(w, h, hFlip ? w - raw.originX() : raw.originX(), vFlip ? h - raw.originY() : raw.originY(), out)
                    : null;
            cache.put(key, result);
            return result;
        }
    }
    private Sprite upload(Key key, Picture pixels) {
        boolean opaque = false;
        var rgba = MemoryUtil.memAlloc(pixels.width() * pixels.height() * 4);
        try {
            for (int y = 0; y < pixels.height(); y++) for (int x = 0; x < pixels.width(); x++) {
                int color = pixels.argb()[(key.vFlip() ? pixels.height() - 1 - y : y) * pixels.width()
                        + (key.hFlip() ? pixels.width() - 1 - x : x)];
                opaque |= (color >>> 24) != 0;
                rgba.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >>> 24));
            }
            if (!opaque) { sprites.put(key, null); return null; }
            rgba.flip();
            int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
            int texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, pixels.width(), pixels.height(), 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glBindTexture(GL_TEXTURE_2D, oldTexture);
            var sprite = new Sprite(texture, pixels.width(), pixels.height(),
                    key.hFlip() ? pixels.width() - pixels.originX() : pixels.originX(),
                    key.vFlip() ? pixels.height() - pixels.originY() : pixels.originY());
            sprites.put(key, sprite);
            if (sprites.size() > LIMIT) drawn.clear();
            while (sprites.size() > LIMIT) {
                var first = sprites.entrySet().iterator();
                var removed = first.next().getValue(); first.remove();
                if (removed != null) retired.add(removed.texture());
            }
            return sprite;
        } finally { MemoryUtil.memFree(rgba); }
    }

    @Override public void close() {
        for (int texture : retired) glDeleteTextures(texture);
        retired.clear();
        for (var sprite : sprites.values()) if (sprite != null) glDeleteTextures(sprite.texture());
        sprites.clear();
        drawn.clear();
        ringPose = null;
    }
}
