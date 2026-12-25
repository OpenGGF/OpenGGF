package com.openggf.editor.hud;

import com.openggf.level.Chunk;
import com.openggf.level.MutableLevel;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import java.util.Arrays;

/**
 * A small picture of a whole level, worked out from its pieces instead of drawn: every tile counts
 * with the colours it has. It remembers the pieces it knows, so after an edit only what changed is
 * worked out again.
 */
final class LevelMapPicture {
    private static final int TILE = Pattern.PATTERN_WIDTH, TILES = 2048, CHUNKS = 1024, BLOCKS = 256;

    private MutableLevel level;
    /** Points along one side of a tile. */
    private int detail;
    private int width, height, side;
    /** Alpha, red, green and blue of every point, the colours already weighed with how much of it is drawn. */
    private int[] points = new int[0];
    private final byte[][] tiles = new byte[TILES][];
    private final int[][] tilePoints = new int[TILES * 4][];
    private final int[] palette = new int[64];
    private final int[][] chunks = new int[CHUNKS][], blocks = new int[BLOCKS][], blockPoints = new int[BLOCKS][];
    private int[] cells = new int[0];

    /**
     * The front of {@code source}, its first {@code blocksAcross} by {@code blocksDown} blocks, as {@code across}
     * by {@code down} pixels: red, green, blue and alpha, not premultiplied.
     */
    byte[] draw(MutableLevel source, int blocksAcross, int blocksDown, int across, int down) {
        refresh(source, (int) ((long) across * source.getMap().getWidth() / blocksAcross));
        int width = blocksAcross * side * 2 * detail, height = blocksDown * side * 2 * detail;
        byte[] picture = new byte[across * down * 4];
        for (int y = 0; y < down; y++) {
            int y0 = (int) ((long) y * height / down), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * height / down));
            for (int x = 0; x < across; x++) {
                int x0 = (int) ((long) x * width / across), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * width / across));
                int a = 0, r = 0, g = 0, b = 0;
                for (int py = y0; py < y1; py++) for (int at = py * this.width + x0, end = py * this.width + x1; at < end; at++) {
                    int point = points[at];
                    a += point >>> 24;
                    r += point >> 16 & 255;
                    g += point >> 8 & 255;
                    b += point & 255;
                }
                if (a == 0) continue;
                int to = (y * across + x) * 4;
                picture[to] = (byte) Math.min(255, r * 255 / a);
                picture[to + 1] = (byte) Math.min(255, g * 255 / a);
                picture[to + 2] = (byte) Math.min(255, b * 255 / a);
                picture[to + 3] = (byte) (a / ((y1 - y0) * (x1 - x0)));
            }
        }
        return picture;
    }

    private void refresh(MutableLevel source, int across) {
        var map = source.getMap();
        int blockSide = source.getChunksPerBlockSide(), wide = map.getWidth() * blockSide * 2;
        int wanted = 1;
        while (wanted < TILE && wide * wanted < across) wanted *= 2;
        boolean fresh = level != source || detail != wanted || cells.length != map.getWidth() * map.getHeight() || side != blockSide;
        if (fresh) {
            level = source;
            detail = wanted;
            side = blockSide;
            width = wide * detail;
            height = map.getHeight() * blockSide * 2 * detail;
            points = new int[width * height];
            cells = new int[map.getWidth() * map.getHeight()];
            Arrays.fill(cells, -1);
            for (Object[] known : new Object[][] {tiles, tilePoints, chunks, blocks, blockPoints}) Arrays.fill(known, null);
        }
        boolean[] newChunk = changedChunks(), newBlock = new boolean[BLOCKS];
        for (int block = 0; block < Math.min(BLOCKS, level.getBlockCount()); block++) {
            int[] now = level.getBlock(block).saveState();
            newBlock[block] = !Arrays.equals(now, blocks[block]);
            for (int i = 0; i < now.length && !newBlock[block]; i++) newBlock[block] = newChunk[now[i] & 0x3FF];
            blocks[block] = now;
            if (newBlock[block]) blockPoints[block] = null;
        }
        for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++) {
            int block = Byte.toUnsignedInt(map.getValue(0, x, y)), cell = y * map.getWidth() + x;
            // A map may mark a block with its highest bit.
            if (block >= level.getBlockCount()) block &= 0x7F;
            if (block >= level.getBlockCount() || block == cells[cell] && !newBlock[block]) continue;
            cells[cell] = block;
            int size = side * 2 * detail;
            int[] from = blockPoints(block);
            for (int row = 0; row < size; row++) System.arraycopy(from, row * size, points, (y * size + row) * width + x * size, size);
        }
    }

    /** Which chunks look different now, because of themselves, a tile or a colour. */
    private boolean[] changedChunks() {
        boolean[] newLine = new boolean[4], newTile = new boolean[TILES], newChunk = new boolean[CHUNKS];
        for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) for (int c = 0; c < 16; c++) {
            var colour = level.getPalette(line).getColor(c);
            int now = Byte.toUnsignedInt(colour.r) << 16 | Byte.toUnsignedInt(colour.g) << 8 | Byte.toUnsignedInt(colour.b);
            newLine[line] |= now != palette[line * 16 + c];
            palette[line * 16 + c] = now;
        }
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        for (int tile = 0; tile < Math.min(TILES, level.getPatternCount()); tile++) {
            level.getPattern(tile).copyInto(pixels, 0);
            newTile[tile] = !Arrays.equals(pixels, tiles[tile]);
            if (newTile[tile]) tiles[tile] = pixels.clone();
            for (int line = 0; line < 4; line++) if (newTile[tile] || newLine[line]) tilePoints[tile * 4 + line] = null;
        }
        for (int chunk = 0; chunk < Math.min(CHUNKS, level.getChunkCount()); chunk++) {
            int[] now = level.getChunk(chunk).saveState();
            newChunk[chunk] = !Arrays.equals(now, chunks[chunk]);
            for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) newChunk[chunk] |= newTile[now[i] & 0x7FF] || newLine[now[i] >> 13 & 3];
            chunks[chunk] = now;
        }
        return newChunk;
    }

    private int[] blockPoints(int block) {
        if (blockPoints[block] != null) return blockPoints[block];
        int size = side * 2 * detail;
        int[] made = new int[size * size];
        for (int cell = 0; cell < side * side; cell++) {
            int word = blocks[block][cell];
            int[] chunk = chunks[word & 0x3FF];
            if (chunk == null) continue;
            boolean across = (word & 0x400) != 0, down = (word & 0x800) != 0;
            for (int quarter = 0; quarter < 4; quarter++) {
                var tile = new PatternDesc(chunk[(down ? 1 - quarter / 2 : quarter / 2) * 2 + (across ? 1 - quarter % 2 : quarter % 2)]);
                int[] from = tilePoints(tile.getPatternIndex(), tile.getPaletteIndex());
                if (from == null) continue;
                boolean flipX = tile.getHFlip() != across, flipY = tile.getVFlip() != down;
                int left = (cell % side * 2 + quarter % 2) * detail, top = (cell / side * 2 + quarter / 2) * detail;
                for (int y = 0; y < detail; y++) for (int x = 0; x < detail; x++)
                    made[(top + y) * size + left + x] = from[(flipY ? detail - 1 - y : y) * detail + (flipX ? detail - 1 - x : x)];
            }
        }
        return blockPoints[block] = made;
    }

    private int[] tilePoints(int tile, int line) {
        if (tiles[tile] == null) return null;
        int key = tile * 4 + line;
        if (tilePoints[key] != null) return tilePoints[key];
        int[] made = new int[detail * detail];
        int size = TILE / detail;
        for (int y = 0; y < detail; y++) for (int x = 0; x < detail; x++) {
            int r = 0, g = 0, b = 0, drawn = 0;
            for (int py = y * size; py < (y + 1) * size; py++) for (int px = x * size; px < (x + 1) * size; px++) {
                int colour = tiles[tile][py * TILE + px] & 15;
                if (colour == 0) continue;
                int rgb = palette[line * 16 + colour];
                r += rgb >> 16;
                g += rgb >> 8 & 255;
                b += rgb & 255;
                drawn++;
            }
            int all = size * size;
            made[y * detail + x] = drawn * 255 / all << 24 | r / all << 16 | g / all << 8 | b / all;
        }
        return tilePoints[key] = made;
    }

    /** Puts a dot into a finished picture, over whatever is there. */
    static void dot(byte[] picture, int across, int down, int x, int y, int size, int rgb) {
        for (int py = Math.max(0, y - size / 2); py < Math.min(down, y - size / 2 + size); py++)
            for (int px = Math.max(0, x - size / 2); px < Math.min(across, x - size / 2 + size); px++) {
                int at = (py * across + px) * 4;
                picture[at] = (byte) (rgb >> 16);
                picture[at + 1] = (byte) (rgb >> 8);
                picture[at + 2] = (byte) rgb;
                picture[at + 3] = (byte) 255;
            }
    }
}
