package com.openggf.editor.share;

import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.util.Objects;

/**
 * Software-renders a deterministic 320x224 Genesis-style cover picture from a level's map,
 * blocks, chunks, patterns, palettes and rings around the player's starting area.
 *
 * <p>Requires no OpenGL context or AWT, so sharing works identically headless, on desktop,
 * and on Android.
 */
public final class LevelCoverGenerator {
    public static final int COVER_WIDTH = 320;
    public static final int COVER_HEIGHT = 224;
    private static final int RING_GOLD = 0xFFFFD840;
    private static final int RING_OUTLINE = 0xFF8C4C00;
    private static final int START_ACCENT = 0xFF38A8FF;

    private LevelCoverGenerator() { }

    /** Renders a cover {@link PixelImage} centred near {@code (startX, startY)} inside the level bounds. */
    public static PixelImage render(Level level, int startX, int startY) {
        Objects.requireNonNull(level, "level");
        int[] pixels = new int[COVER_WIDTH * COVER_HEIGHT];
        int backdrop = backdropArgb(level);
        java.util.Arrays.fill(pixels, backdrop);

        var map = level.getMap();
        int blockSize = level.getBlockPixelSize();
        int mapPixelW = map.getWidth() * blockSize;
        int mapPixelH = map.getHeight() * blockSize;
        if (mapPixelW <= 0 || mapPixelH <= 0 || level.getBlockCount() == 0 || level.getChunkCount() == 0) {
            return new PixelImage(COVER_WIDTH, COVER_HEIGHT, pixels);
        }

        // Frame the player start roughly a third from the left, clamped inside the authored bounds.
        int maxCamX = Math.max(0, Math.min(level.getMaxX(), Math.max(0, mapPixelW - COVER_WIDTH)));
        int maxCamY = Math.max(0, Math.min(level.getMaxY(), Math.max(0, mapPixelH - COVER_HEIGHT)));
        int minCamX = Math.max(0, Math.min(level.getMinX(), maxCamX));
        int minCamY = Math.max(0, Math.min(level.getMinY(), maxCamY));
        int camX = Math.clamp(startX - COVER_WIDTH / 3, minCamX, maxCamX);
        int camY = Math.clamp(startY - COVER_HEIGHT / 2, minCamY, maxCamY);

        int[] paletteCache = buildPaletteCache(level);
        if (map.getLayerCount() > 1) {
            drawLayer(level, 1, camX / 2, camY / 4, pixels, paletteCache);
        }
        drawLayer(level, 0, camX, camY, pixels, paletteCache);
        drawRings(level, camX, camY, pixels);
        drawStartMarker(startX - camX, startY - camY, pixels);
        return new PixelImage(COVER_WIDTH, COVER_HEIGHT, pixels);
    }

    /** Encodes the generated cover picture directly to PNG bytes. */
    public static byte[] renderPng(Level level, int startX, int startY) {
        return PngCodec.encode(render(level, startX, startY));
    }

    private static void drawLayer(Level level, int layer, int camX, int camY, int[] pixels, int[] paletteCache) {
        var map = level.getMap();
        int blockSize = level.getBlockPixelSize();
        int chunksPerSide = level.getChunksPerBlockSide();
        int mapW = map.getWidth();
        int mapH = map.getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();

        for (int screenY = 0; screenY < COVER_HEIGHT; screenY++) {
            int worldY = camY + screenY;
            if (worldY < 0) continue;
            int by = worldY / blockSize;
            if (by >= mapH) continue;
            int inBlockY = worldY - by * blockSize;
            int cy = inBlockY / 16;
            int inChunkY = inBlockY & 15;
            int rowBase = screenY * COVER_WIDTH;

            for (int screenX = 0; screenX < COVER_WIDTH; screenX++) {
                int worldX = camX + screenX;
                if (worldX < 0) continue;
                int bx = worldX / blockSize;
                if (bx >= mapW) continue;
                int blockIdx = Byte.toUnsignedInt(map.getValue(layer, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                if (block == null) continue;

                int inBlockX = worldX - bx * blockSize;
                int cx = inBlockX / 16;
                if (cx >= chunksPerSide || cy >= chunksPerSide) continue;
                ChunkDesc chunkDesc = block.getChunkDesc(cx, cy);
                int chunkIdx = chunkDesc.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);
                if (chunk == null) continue;

                int localX = inBlockX & 15;
                int localY = inChunkY;
                if (chunkDesc.getHFlip()) localX = 15 - localX;
                if (chunkDesc.getVFlip()) localY = 15 - localY;

                PatternDesc pDesc = chunk.getPatternDesc(localX >> 3, localY >> 3);
                int patternIdx = pDesc.getPatternIndex();
                if (patternIdx < 0 || patternIdx >= patternCount) continue;
                Pattern pattern = level.getPattern(patternIdx);
                if (pattern == null) continue;

                int px = localX & 7;
                int py = localY & 7;
                if (pDesc.getHFlip()) px = 7 - px;
                if (pDesc.getVFlip()) py = 7 - py;

                int colorIndex = Byte.toUnsignedInt(pattern.getPixel(px, py));
                if (colorIndex == 0) continue;
                int palIndex = pDesc.getPaletteIndex() & 3;
                pixels[rowBase + screenX] = paletteCache[(palIndex << 4) | (colorIndex & 15)];
            }
        }
    }

    private static void drawRings(Level level, int camX, int camY, int[] pixels) {
        if (level.getRings() == null) return;
        for (RingSpawn ring : level.getRings()) {
            int sx = ring.x() - camX;
            int sy = ring.y() - camY;
            if (sx < -6 || sx >= COVER_WIDTH + 6 || sy < -6 || sy >= COVER_HEIGHT + 6) continue;
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    int distSq = dx * dx + dy * dy;
                    if (distSq >= 6 && distSq <= 16) {
                        plot(pixels, sx + dx, sy + dy, distSq >= 13 ? RING_OUTLINE : RING_GOLD);
                    }
                }
            }
        }
    }

    private static void drawStartMarker(int cx, int cy, int[] pixels) {
        if (cx < 0 || cx >= COVER_WIDTH || cy < 0 || cy >= COVER_HEIGHT) return;
        // Subtle 5x5 diamond marker at the start point if the level has minimal terrain.
        for (int dy = -2; dy <= 2; dy++) {
            int span = 2 - Math.abs(dy);
            for (int dx = -span; dx <= span; dx++) {
                plot(pixels, cx + dx, cy + dy, (dx == 0 && dy == 0) ? 0xFFFFFFFF : START_ACCENT);
            }
        }
    }

    private static void plot(int[] pixels, int x, int y, int argb) {
        if (x >= 0 && x < COVER_WIDTH && y >= 0 && y < COVER_HEIGHT) {
            pixels[y * COVER_WIDTH + x] = argb;
        }
    }

    private static int backdropArgb(Level level) {
        int palIndex = level.getPaletteCount() > 2 ? 2 : 0;
        if (level.getPaletteCount() > palIndex && level.getPalette(palIndex) != null) {
            Palette.Color c = level.getPalette(palIndex).getColor(0);
            int r = Byte.toUnsignedInt(c.r);
            int g = Byte.toUnsignedInt(c.g);
            int b = Byte.toUnsignedInt(c.b);
            if ((r | g | b) != 0) {
                return 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return 0xFF182848;
    }

    private static int[] buildPaletteCache(Level level) {
        int[] cache = new int[64];
        int count = Math.min(4, level.getPaletteCount());
        for (int p = 0; p < count; p++) {
            Palette palette = level.getPalette(p);
            if (palette == null) continue;
            for (int c = 0; c < 16; c++) {
                Palette.Color color = palette.getColor(c);
                cache[(p << 4) | c] = 0xFF000000
                        | (Byte.toUnsignedInt(color.r) << 16)
                        | (Byte.toUnsignedInt(color.g) << 8)
                        | Byte.toUnsignedInt(color.b);
            }
        }
        return cache;
    }
}
