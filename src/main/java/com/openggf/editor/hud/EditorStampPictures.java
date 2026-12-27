package com.openggf.editor.hud;

import com.openggf.editor.render.EditorObjectPreviewCache;
import com.openggf.editor.stamp.Stamp;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.editor.hud.EditorHudTheme.*;
import static com.openggf.platform.gl.GL.glDeleteTextures;

/**
 * Small pictures of stamps: the terrain is decoded once per stamp from its own definitions and the
 * level's tiles, objects and rings are drawn over it from the shared object pictures. The HUD and a
 * desktop window both list stamps with them.
 */
public final class EditorStampPictures implements AutoCloseable {
    /** Where a picture is drawn; row 0 of a texture is at the top. */
    public interface Target {
        void image(int texture, float x, float y, float w, float h);
        /** Marks something that has no picture of its own. */
        void frame(float x, float y, float w, float h, int rgb);
    }

    private static final int SIDE = 128, LIMIT = 64;
    /** Placements drawn on one picture; more would be specks. */
    private static final int MAX_SPRITES = 96;

    private record Terrain(int texture, int width, int height) { }
    /** What a stamp covers in pixels, with a little air around bare objects. */
    private record Frame(int x, int y, int width, int height) { }

    private final Map<Stamp, Terrain> terrain = new LinkedHashMap<>(16, .75f, true);
    private final Map<Stamp, Frame> frames = new LinkedHashMap<>();
    private final List<Integer> retired = new ArrayList<>();
    private Level level;
    private long art;

    /** Forgets pictures of another level or of tiles and colours that have changed. */
    public void refresh(Level current, long artVersion) {
        // The last frame's commands have been submitted by now.
        for (int texture : retired) glDeleteTextures(texture);
        retired.clear();
        if (current == level && artVersion == art) return;
        level = current;
        art = artVersion;
        for (Terrain picture : terrain.values()) retired.add(picture.texture());
        terrain.clear();
        frames.clear();
    }

    void draw(EditorHudCanvas c, Stamp stamp, EditorObjectPreviewCache sprites, float x, float y, float w, float h) {
        draw(new Target() {
            @Override public void image(int texture, float left, float top, float width, float height) { c.image(texture, left, top, width, height, 0, 0, 1, 1, 1); }
            @Override public void frame(float left, float top, float width, float height, int rgb) { c.frame(left, top, width, height, 1, rgb, 1); }
        }, stamp, sprites, x, y, w, h);
    }

    /** Draws a stamp as large as fits in the box, at most at twice its size. */
    public void draw(Target c, Stamp stamp, EditorObjectPreviewCache sprites, float x, float y, float w, float h) {
        if (level == null) return;
        sprites.lend(stamp.sprites());
        try { drawLent(c, stamp, sprites, x, y, w, h); }
        finally { sprites.lend(null); }
    }

    private void drawLent(Target c, Stamp stamp, EditorObjectPreviewCache sprites, float x, float y, float w, float h) {
        int block = level.getBlockPixelSize();
        Frame frame = frames.computeIfAbsent(stamp, value -> frame(value, sprites, block));
        float scale = Math.min(2, Math.min(w / frame.width(), h / frame.height()));
        float left = x + (w - frame.width() * scale) / 2, top = y + (h - frame.height() * scale) / 2;
        if (stamp.area() != null) {
            Terrain picture = terrain.get(stamp);
            if (picture == null) {
                picture = compose(stamp, level);
                terrain.put(stamp, picture);
                if (terrain.size() > LIMIT) {
                    var oldest = terrain.entrySet().iterator();
                    retired.add(oldest.next().getValue().texture());
                    oldest.remove();
                }
            }
            c.image(picture.texture(), left, top, frame.width() * scale, frame.height() * scale);
        }
        int drawn = 0;
        for (var object : stamp.visibleObjects()) {
            if (drawn++ == MAX_SPRITES) return;
            float ox = left + (object.x() - frame.x()) * scale, oy = top + (object.y() - frame.y()) * scale;
            var sprite = sprites.sprite(object);
            if (sprite != null) c.image(sprite.texture(), ox - sprite.originX() * scale, oy - sprite.originY() * scale,
                    sprite.width() * scale, sprite.height() * scale);
            else c.frame(ox - 3, oy - 3, 6, 6, ACCENT);
        }
        var ring = sprites.ring();
        for (var spawn : stamp.rings()) {
            if (drawn++ == MAX_SPRITES) return;
            float size = Math.max(3, 16 * scale), rx = left + (spawn.x() - frame.x()) * scale - size / 2, ry = top + (spawn.y() - frame.y()) * scale - size / 2;
            if (ring != null) c.image(ring.texture(), rx, ry, size, size);
            else c.frame(rx, ry, size, size, GOLD);
        }
    }

    private static Frame frame(Stamp stamp, EditorObjectPreviewCache sprites, int block) {
        if (stamp.area() != null) return new Frame(stamp.area().x() * block, stamp.area().y() * block,
                stamp.area().width() * block, stamp.area().height() * block);
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (var object : stamp.visibleObjects()) {
            var sprite = sprites.sprite(object);
            int ox = sprite == null ? 16 : sprite.originX(), oy = sprite == null ? 16 : sprite.originY();
            left = Math.min(left, object.x() - ox); top = Math.min(top, object.y() - oy);
            right = Math.max(right, object.x() - ox + (sprite == null ? 32 : sprite.width()));
            bottom = Math.max(bottom, object.y() - oy + (sprite == null ? 32 : sprite.height()));
        }
        for (var ring : stamp.rings()) {
            left = Math.min(left, ring.x() - 10); top = Math.min(top, ring.y() - 10);
            right = Math.max(right, ring.x() + 10); bottom = Math.max(bottom, ring.y() + 10);
        }
        return new Frame(left - 2, top - 2, right - left + 4, bottom - top + 4);
    }

    /** Terrain at up to {@link #SIDE} pixels a side; larger areas are averaged down from four samples a pixel. */
    private static Terrain compose(Stamp stamp, Level level) {
        int block = level.getBlockPixelSize(), grid = block / 16;
        int fullWidth = stamp.area().width() * block, fullHeight = stamp.area().height() * block;
        float step = Math.max(1, Math.max(fullWidth, fullHeight) / (float) SIDE);
        int width = Math.max(1, Math.round(fullWidth / step)), height = Math.max(1, Math.round(fullHeight / step));
        int[][] colors = new int[Math.max(1, Math.min(4, level.getPaletteCount()))][16];
        for (int line = 0; line < colors.length; line++) for (int i = 0; i < 16; i++) colors[line][i] = EditorTileAtlas.paletteColor(level, line, i);
        byte[] rgba = new byte[width * height * 4];
        int samples = step > 1 ? 2 : 1;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int red = 0, green = 0, blue = 0, hits = 0;
            for (int sy = 0; sy < samples; sy++) for (int sx = 0; sx < samples; sx++) {
                int color = pixel(stamp, level, colors, block, grid, Math.min(fullWidth - 1, (int) ((x + sx / (float) samples) * step)),
                        Math.min(fullHeight - 1, (int) ((y + sy / (float) samples) * step)));
                if (color < 0) continue;
                red += color >> 16 & 255; green += color >> 8 & 255; blue += color & 255; hits++;
            }
            if (hits == 0) continue;
            int at = (y * width + x) * 4;
            rgba[at] = (byte) (red / hits); rgba[at + 1] = (byte) (green / hits); rgba[at + 2] = (byte) (blue / hits);
            rgba[at + 3] = (byte) (255 * hits / (samples * samples));
        }
        return new Terrain(EditorHudCanvas.upload(width, height, rgba), width, height);
    }

    /** Colour of one pixel of the stamp's terrain as 0xRRGGBB, or -1 where it is see-through. */
    private static int pixel(Stamp stamp, Level level, int[][] colors, int block, int grid, int x, int y) {
        var states = stamp.blockStates().get(stamp.blocks().get(y / block * stamp.area().width() + x / block));
        var cell = new ChunkDesc(states.get((y % block / 16) * grid + x % block / 16));
        var chunk = stamp.chunkStates().get(cell.getChunkIndex());
        if (chunk == null) return -1;
        int cx = cell.getHFlip() ? 15 - x % 16 : x % 16, cy = cell.getVFlip() ? 15 - y % 16 : y % 16;
        var tile = new PatternDesc(chunk.get((cy >> 3) * 2 + (cx >> 3)));
        if (tile.getPatternIndex() >= level.getPatternCount()) return -1;
        Pattern pattern = level.getPattern(tile.getPatternIndex());
        int value = pattern.getPixel(tile.getHFlip() ? 7 - (cx & 7) : cx & 7, tile.getVFlip() ? 7 - (cy & 7) : cy & 7) & 15;
        return value == 0 ? -1 : colors[Math.floorMod(tile.getPaletteIndex(), colors.length)][value];
    }

    @Override public void close() {
        for (Terrain picture : terrain.values()) glDeleteTextures(picture.texture());
        for (int texture : retired) glDeleteTextures(texture);
        terrain.clear();
        retired.clear();
        level = null;
    }
}
