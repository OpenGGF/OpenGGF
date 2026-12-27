package com.openggf.editor.terrain;

import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.PatternDesc;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/** Pictures of the front of a level without any graphics context, for a person to look at. */
public final class LevelPicture {
    private LevelPicture() { }

    /** A part of a level at life size; what lies outside it stays dark. */
    public static BufferedImage of(Level level, int left, int top, int width, int height, int backdrop) {
        return of(level, 0, left, top, width, height, backdrop);
    }

    /** @param layer 0 for the front, 1 for the background */
    public static BufferedImage of(Level level, int layer, int left, int top, int width, int height, int backdrop) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int size = level.getBlockPixelSize();
        var map = level.getMap();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int wx = left + x, wy = top + y, colour = backdrop;
            if (wx >= 0 && wy >= 0 && wx < map.getWidth() * size && wy < map.getHeight() * size) {
                int block = Byte.toUnsignedInt(map.getValue(layer, wx / size, wy / size));
                if (block >= level.getBlockCount()) block &= 0x7F;
                int pixel = block < level.getBlockCount() ? pixel(level, level.getBlock(block).getChunkDesc(wx % size / 16, wy % size / 16), wx % 16, wy % 16) : -1;
                if (pixel >= 0) colour = pixel;
            }
            image.setRGB(x, y, colour);
        }
        return image;
    }

    private static int pixel(Level level, ChunkDesc cell, int x, int y) {
        if (cell.getChunkIndex() >= level.getChunkCount()) return -1;
        int cx = cell.getHFlip() ? 15 - x : x, cy = cell.getVFlip() ? 15 - y : y;
        var tile = level.getChunk(cell.getChunkIndex()).getPatternDesc(cx / 8, cy / 8);
        if (tile.getPatternIndex() >= level.getPatternCount()) return -1;
        int value = value(level, tile, cx % 8, cy % 8);
        if (value == 0) return -1;
        var colour = level.getPalette(tile.getPaletteIndex()).getColor(value);
        return Byte.toUnsignedInt(colour.r) << 16 | Byte.toUnsignedInt(colour.g) << 8 | Byte.toUnsignedInt(colour.b);
    }

    private static int value(Level level, PatternDesc tile, int x, int y) {
        return level.getPattern(tile.getPatternIndex()).getPixel(tile.getHFlip() ? 7 - x : x, tile.getVFlip() ? 7 - y : y) & 15;
    }

    /** Where a player stands and what they bump into, drawn over a picture made by {@link #of}. */
    public static void solids(BufferedImage image, Level level, int left, int top) {
        int size = level.getBlockPixelSize();
        var map = level.getMap();
        for (int y = 0; y < image.getHeight(); y += 16) for (int x = 0; x < image.getWidth(); x += 16) {
            int wx = left + x, wy = top + y;
            if (wx < 0 || wy < 0 || wx >= map.getWidth() * size || wy >= map.getHeight() * size) continue;
            int block = Byte.toUnsignedInt(map.getValue(0, wx / size, wy / size));
            if (block >= level.getBlockCount()) block &= 0x7F;
            var cell = level.getBlock(block).getChunkDesc(wx % size / 16, wy % size / 16);
            if (!cell.hasPrimarySolidity() || cell.getChunkIndex() >= level.getChunkCount()) continue;
            int shape = level.getChunk(cell.getChunkIndex()).getSolidTileIndex();
            if (shape <= 0 || shape >= level.getSolidTileCount()) continue;
            for (int i = 0; i < 16; i++) {
                int height = level.getSolidTile(shape).heights[cell.getHFlip() ? 15 - i : i];
                if (cell.getVFlip()) height = -height;
                if (height == 0) continue;
                int row = height > 0 ? 16 - height : -height - 1;
                if (x + i < image.getWidth() && y + row < image.getHeight()) image.setRGB(x + i, y + row, 0xFF2020);
            }
        }
    }

    public static void label(BufferedImage image, String text, int x, int y) {
        Graphics2D g = image.createGraphics();
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        g.setColor(Color.BLACK);
        g.fillRect(x, y, g.getFontMetrics().stringWidth(text) + 6, 14);
        g.setColor(Color.WHITE);
        g.drawString(text, x + 3, y + 11);
        g.dispose();
    }

    public static BufferedImage scaled(BufferedImage image, int divide) {
        var small = new BufferedImage(image.getWidth() / divide, image.getHeight() / divide, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < small.getHeight(); y++) for (int x = 0; x < small.getWidth(); x++) {
            int r = 0, g = 0, b = 0;
            for (int i = 0; i < divide * divide; i++) {
                int rgb = image.getRGB(x * divide + i % divide, y * divide + i / divide);
                r += rgb >> 16 & 255; g += rgb >> 8 & 255; b += rgb & 255;
            }
            int n = divide * divide;
            small.setRGB(x, y, r / n << 16 | g / n << 8 | b / n);
        }
        return small;
    }
}
