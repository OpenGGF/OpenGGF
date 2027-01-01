package com.openggf.game.chaotix;

import java.io.IOException;
import java.util.Arrays;

/** One logical indexed layer, before the Mega Drive background and the final colour lookup. */
final class ChaotixRaster {
    static final int WIDTH = 320;
    static final int UNIT = 256;
    private final ChaotixSpriteBank art;
    private final int[] palette;
    private final int[] stageColours;
    private final byte[] pixels;
    private final int height;

    ChaotixRaster(ChaotixSpriteBank art, int[] palette, int height) {
        this.art = art;
        this.stageColours = palette;
        this.palette = palette.clone();
        this.pixels = new byte[WIDTH * height];
        this.height = height;
    }

    void begin(int first, int second) {
        Arrays.fill(pixels, (byte) 0);
        // Restore all character and arm slots before a change of partner.
        System.arraycopy(stageColours, 0, palette, 0, 16);
        // Player art and the corresponding separate arms share 18 entries.
        palette[first] = palette[first + 8] = 18;
        palette[second] = palette[second + 8] = 36;
    }

    byte[] pixels() {
        return pixels;
    }

    int height() {
        return height;
    }

    void span(int left, int right, int y, int colour) {
        if (left >= WIDTH || right <= 0 || y < 0 || y >= height || left >= right) return;
        int offset = y * WIDTH;
        Arrays.fill(pixels, offset + Math.max(0, left), offset + Math.min(right, WIDTH), (byte) colour);
    }

    void draw(int sheet, int frame, int x, int y) throws IOException {
        draw(sheet, frame, x, y, 0, UNIT, UNIT);
    }

    // SH2Program+$1380 and +$1F18. Mirrored columns round toward positive
    // infinity, mirrored rows toward negative infinity. Do not round each
    // output width independently. Shared span edges must stay coincident.
    void draw(int sheet, int frame, int x, int y, int flags, int scaleX, int scaleY) throws IOException {
        var spans = art.frame(sheet, frame);
        if (scaleX <= 0 || scaleY <= 0) throw new IOException("Invalid sprite scale");
        int stepX = (1 << 24) / scaleX;
        int stepY = (1 << 24) / scaleY;
        int base = palette[sheet] + ((flags & 4) == 0 ? 0 : 128);
        boolean reverse = (flags & 1) != 0;
        int stride = (flags & 8) == 0 ? 1 : 2;
        for (var span : spans) {
            int v = (flags & 2) == 0 ? span.y() : -1 - span.y();
            int top = Math.max(0, y + edge(v, stepY, 0));
            int bottom = Math.min(height, y + edge(v + 1, stepY, 0));
            if (top >= bottom) continue;
            byte[] colours = span.pixels();
            int rounding = reverse ? 0xFFFF : 0;
            for (int col = 0; col < colours.length; col += stride) {
                if (colours[col] == 0) continue;
                int u = span.x() + col;
                if (reverse) u = -1 - u;
                int left = x + edge(u, stepX, rounding);
                int right = x + edge(u + 1, stepX, rounding);
                for (int row = top; row < bottom; row++) {
                    span(left, right, row, base + colours[col]);
                }
            }
        }
    }

    private static int edge(int coordinate, int step, int rounding) {
        return (int) (((long) coordinate * step + rounding) >> 16);
    }
}
