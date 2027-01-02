package com.openggf.game.specialstage.look;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.level.Palette;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Joins a sprite's tiles, front first. Repeated drawings share a picture even as the colours change. */
public final class LookImages {
    private static final int LOCAL_LINES = LookFrame.PALETTE_COLOURS / 16;
    private final Map<ImageKey, LookImage> images = new HashMap<>();
    private final byte[] tile = new byte[64];
    private final int[] paletteLines = new int[LOCAL_LINES];
    private int paletteLineCount = 4;
    /** Never starts over, because looks keep what they have made of a picture under its number. */
    private int imageCount;
    private Object imageAtlas;

    private record ImageKey(int drawing, int[] pieces) {
        @Override public boolean equals(Object other) {
            return other instanceof ImageKey key && key.drawing == drawing && Arrays.equals(pieces, key.pieces);
        }

        @Override public int hashCode() {
            return 31 * Arrays.hashCode(pieces) + drawing;
        }
    }

    private GraphicsManager graphics;
    private int[] pieces = new int[128];
    private int count, left, top, right, bottom;

    public LookImages() {
        for (int i = 0; i < 4; i++) paletteLines[i] = i;
    }

    public void use(GraphicsManager graphics) {
        if (imageAtlas != graphics.getPatternAtlas()) {
            clear();
            imageAtlas = graphics.getPatternAtlas();
        }
        this.graphics = graphics;
    }

    public void clear() {
        images.clear();
        graphics = null;
        imageAtlas = null;
        paletteLineCount = 4;
    }

    public void begin() {
        count = 0;
        left = top = Integer.MAX_VALUE;
        right = bottom = Integer.MIN_VALUE;
    }

    /** Positions are relative to the origin of the picture. */
    public void tile(int pattern, int palette, boolean hFlip, boolean vFlip, int x, int y) {
        if (count == pieces.length) pieces = Arrays.copyOf(pieces, 2 * count);
        pieces[count++] = x;
        pieces[count++] = y;
        pieces[count++] = pattern;
        pieces[count++] = palette << 2 | (hFlip ? 1 : 0) | (vFlip ? 2 : 0);
        left = Math.min(left, x);
        top = Math.min(top, y);
        right = Math.max(right, x + 8);
        bottom = Math.max(bottom, y + 8);
    }

    public LookImage finish() {
        return finish(0);
    }

    /** A character can replace the tiles at the same addresses for each drawing. */
    public LookImage finish(int drawing) {
        if (count == 0) return null;
        int[] key = Arrays.copyOf(pieces, count);
        ImageKey imageKey = new ImageKey(drawing, key);
        LookImage known = images.get(imageKey);
        if (known != null) return known;
        int width = right - left, height = bottom - top;
        byte[] pixels = new byte[width * height];
        for (int i = 0; i < key.length; i += 4) {
            paint(key[i + 2], line(key[i + 3] >> 2), (key[i + 3] & 1) != 0, (key[i + 3] & 2) != 0,
                    pixels, width, key[i] - left, key[i + 1] - top, false);
        }
        LookImage made = new LookImage(++imageCount, width, height, -left, -top, pixels);
        images.put(imageKey, made);
        return made;
    }

    public void paint(int pattern, int line, boolean hFlip, boolean vFlip, byte[] out, int width, int x, int y, boolean over) {
        if (!PatternAtlasInternalAccess.copyTile(graphics, pattern, tile)) return;
        for (int row = 0; row < 8; row++) {
            for (int column = 0; column < 8; column++) {
                int colour = tile[(vFlip ? 7 - row : row) * 8 + (hFlip ? 7 - column : column)] & 15;
                int to = (y + row) * width + x + column;
                if (colour != 0 && (over || out[to] == 0)) out[to] = (byte) (line * 16 + colour);
            }
        }
    }

    /** Our own numbering: the ROM's four lines, then any that another game's character brings. */
    private int line(int engineLine) {
        for (int i = 0; i < paletteLineCount; i++) if (paletteLines[i] == engineLine) return i;
        if (paletteLineCount == LOCAL_LINES) return 0;
        paletteLines[paletteLineCount] = engineLine;
        return paletteLineCount++;
    }

    public void colours(GraphicsManager graphics, LookFrame frame, Palette[] plain) {
        frame.colours(graphics, paletteLines, paletteLineCount, plain);
    }
}
