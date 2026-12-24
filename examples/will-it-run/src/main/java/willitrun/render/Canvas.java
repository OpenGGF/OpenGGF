// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import willitrun.core.Screen;

/** r_draw.c: the innermost loops. Coordinates count from the view window's top-left corner. */
final class Canvas {
    private static final int FUZZ_STEPS = 50;

    /** The light tables; a "light" anywhere in this package is a position in this array. */
    private final byte[] maps;
    private final byte[] translations = new byte[3 * 256];
    /** +1 reads the pixel below, -1 the one above. */
    private final int[] fuzzRows = {
        1, -1, 1, -1, 1, 1, -1, 1, 1, -1, 1, 1, 1, -1, 1, 1, 1, -1, -1, -1, -1, 1, -1, -1, 1, 1, 1, 1, -1, 1, -1, 1,
        1, -1, -1, 1, 1, -1, -1, -1, -1, 1, 1, 1, 1, -1, 1, 1, -1, 1};
    /** Never reset: each shadowy pixel depends on how many were drawn since the program started. */
    private int fuzzPosition;
    private byte[] pixels;
    private int stride, origin, height, centerY;

    Canvas(byte[] colormaps) {
        maps = colormaps;
        // The player's green ramp becomes grey, brown or red.
        for (int table = 0; table < 3; table++)
            for (int i = 0; i < 256; i++)
                translations[table * 256 + i] = (byte) (i >> 4 == 7 ? 0x60 - 0x20 * table + (i & 15) : i);
    }

    void target(Screen to, int left, int top, int viewHeight) {
        pixels = to.pixels;
        stride = to.width;
        origin = top * stride + left;
        height = viewHeight;
        centerY = viewHeight / 2;
    }

    /**
     * R_DrawColumn: a scaled vertical strip, {@code top} to {@code bottom} inclusive. {@code middle} is the source row
     * (fixed point) at the view's centre line and {@code step} the source rows per pixel.
     */
    void column(int x, int top, int bottom, byte[] source, int at, int middle, int step, int light) {
        byte[] to = pixels, map = maps;
        int down = stride, frac = middle + (top - centerY) * step, dest = origin + top * down + x;
        for (int end = dest + (bottom - top) * down; dest <= end; dest += down) {
            to[dest] = map[light + (source[at + (frac >> 16 & 127)] & 255)];
            frac += step;
        }
    }

    /** R_DrawTranslatedColumn: {@code table} 1-3 is the player colour from the thing's flags. */
    void translated(int x, int top, int bottom, byte[] source, int at, int middle, int step, int light, int table) {
        byte[] to = pixels, map = maps, colours = translations;
        int down = stride, frac = middle + (top - centerY) * step, dest = origin + top * down + x;
        int first = (table - 1) * 256;
        for (int end = dest + (bottom - top) * down; dest <= end; dest += down) {
            to[dest] = map[light + (colours[first + (source[at + (frac >> 16)] & 255)] & 255)];
            frac += step;
        }
    }

    /** R_DrawFuzzColumn: spectres and invisible players darken and jiggle what is already on the screen. */
    void fuzz(int x, int top, int bottom) {
        top = Math.max(top, 1);
        bottom = Math.min(bottom, height - 2);
        byte[] to = pixels, map = maps;
        int down = stride, position = fuzzPosition, dest = origin + top * down + x;
        for (int end = dest + (bottom - top) * down; dest <= end; dest += down) {
            to[dest] = map[6 * 256 + (to[dest + fuzzRows[position] * down] & 255)];
            if (++position == FUZZ_STEPS) position = 0;
        }
        fuzzPosition = position;
    }

    /** R_DrawSpan: one row of floor or ceiling, {@code x1} to {@code x2} inclusive. */
    void span(int y, int x1, int x2, byte[] flat, int u, int v, int uStep, int vStep, int light) {
        byte[] to = pixels, map = maps;
        // Both coordinates share one int, 6 bits of position and 10 of fraction each. The lost precision and the
        // carry from v into u are visible in the original's floors.
        int position = u << 10 & 0xffff0000 | v >> 6 & 0xffff;
        int step = uStep << 10 & 0xffff0000 | vStep >> 6 & 0xffff;
        int row = origin + y * stride;
        for (int dest = row + x1, end = row + x2; dest <= end; dest++) {
            to[dest] = map[light + (flat[position >>> 26 | position >> 4 & 0xfc0] & 255)];
            position += step;
        }
    }
}
