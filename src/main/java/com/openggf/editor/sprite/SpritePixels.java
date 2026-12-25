package com.openggf.editor.sprite;

import java.util.Arrays;

/** Raster operations on palette-index pictures stored in rows from the top left. */
public final class SpritePixels {
    public interface Plot { void at(int x, int y); }

    private SpritePixels() { }

    public static void line(int x0, int y0, int x1, int y1, Plot plot) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, error = dx + dy;
        while (true) {
            plot.at(x0, y0);
            if (x0 == x1 && y0 == y1) return;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x0 += sx; }
            if (twice <= dx) { error += dx; y0 += sy; }
        }
    }

    public static void rectangle(int x0, int y0, int x1, int y1, boolean filled, Plot plot) {
        int left = Math.min(x0, x1), right = Math.max(x0, x1), top = Math.min(y0, y1), bottom = Math.max(y0, y1);
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if (filled || x == left || x == right || y == top || y == bottom) plot.at(x, y);
    }

    /** The ellipse that touches all four sides of the box between two corners. */
    public static void ellipse(int x0, int y0, int x1, int y1, boolean filled, Plot plot) {
        int left = Math.min(x0, x1), right = Math.max(x0, x1), top = Math.min(y0, y1), bottom = Math.max(y0, y1);
        int[] from = new int[bottom - top + 1], to = new int[from.length];
        Arrays.fill(from, Integer.MAX_VALUE);
        Arrays.fill(to, Integer.MIN_VALUE);
        outline(left, top, right, bottom, (x, y) -> {
            if (filled) {
                from[y - top] = Math.min(from[y - top], x);
                to[y - top] = Math.max(to[y - top], x);
            } else plot.at(x, y);
        });
        if (filled) for (int row = 0; row < from.length; row++)
            for (int x = from[row]; x <= to[row]; x++) plot.at(x, row + top);
    }

    /** Midpoint ellipse for a box of any parity. */
    private static void outline(int x0, int y0, int x1, int y1, Plot plot) {
        long a = x1 - x0, b = y1 - y0, odd = b & 1;
        long dx = 4 * (1 - a) * b * b, dy = 4 * (odd + 1) * a * a, error = dx + dy + odd * a * a;
        int top = y0, bottom = y1;
        y0 += (int) ((b + 1) / 2);
        y1 = y0 - (int) odd;
        a = 8 * a * a;
        long step = 8 * b * b;
        do {
            plot.at(x1, y0); plot.at(x0, y0); plot.at(x0, y1); plot.at(x1, y1);
            long twice = 2 * error;
            if (twice <= dy) { y0++; y1--; error += dy += a; }
            if (twice >= dx || 2 * error > dy) { x0++; x1--; error += dx += step; }
        } while (x0 <= x1);
        // Boxes one pixel wide finish before their ends are reached.
        while (y0 - y1 <= b && (y0 <= bottom || y1 >= top)) {
            if (y0 <= bottom) { plot.at(x0 - 1, y0); plot.at(x1 + 1, y0); }
            if (y1 >= top) { plot.at(x0 - 1, y1); plot.at(x1 + 1, y1); }
            y0++;
            y1--;
        }
    }

    /** Recolours the area of one colour touching a pixel along its sides. */
    public static void fill(byte[] pixels, int width, int height, int x, int y, int value) {
        if (x < 0 || y < 0 || x >= width || y >= height) return;
        byte from = pixels[y * width + x];
        if (from == value) return;
        int[] queue = new int[width * height];
        int read = 0, written = 0;
        queue[written++] = y * width + x;
        pixels[y * width + x] = (byte) value;
        while (read < written) {
            int at = queue[read++], column = at % width;
            if (column > 0 && pixels[at - 1] == from) { pixels[at - 1] = (byte) value; queue[written++] = at - 1; }
            if (column < width - 1 && pixels[at + 1] == from) { pixels[at + 1] = (byte) value; queue[written++] = at + 1; }
            if (at >= width && pixels[at - width] == from) { pixels[at - width] = (byte) value; queue[written++] = at - width; }
            if (at + width < pixels.length && pixels[at + width] == from) { pixels[at + width] = (byte) value; queue[written++] = at + width; }
        }
    }

    static byte[] flip(byte[] pixels, int width, int height, boolean horizontal) {
        byte[] next = new byte[pixels.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                next[(horizontal ? y : height - 1 - y) * width + (horizontal ? width - 1 - x : x)] = pixels[y * width + x];
        return next;
    }

    /** A quarter turn clockwise; the result is {@code height} wide and {@code width} high. */
    static byte[] rotate(byte[] pixels, int width, int height) {
        byte[] next = new byte[pixels.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) next[x * height + height - 1 - y] = pixels[y * width + x];
        return next;
    }

    static byte[] crop(byte[] pixels, int width, int x, int y, int w, int h) {
        byte[] next = new byte[w * h];
        for (int row = 0; row < h; row++) System.arraycopy(pixels, (y + row) * width + x, next, row * w, w);
        return next;
    }

    /** Draws one picture over another. Clear pixels leave what is below unless {@code opaque}. */
    static void blit(byte[] source, int sw, int sh, byte[] target, int width, int height, int x, int y, boolean opaque) {
        for (int row = Math.max(0, -y); row < sh && y + row < height; row++)
            for (int column = Math.max(0, -x); column < sw && x + column < width; column++) {
                byte value = source[row * sw + column];
                if (opaque || value != 0) target[(y + row) * width + x + column] = value;
            }
    }

    /** Smallest box around the drawn pixels as {left, top, right, bottom} (inclusive), or null when clear. */
    static int[] bounds(byte[] pixels, int width) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = -1, bottom = -1;
        for (int i = 0; i < pixels.length; i++) if (pixels[i] != 0) {
            left = Math.min(left, i % width);
            right = Math.max(right, i % width);
            top = Math.min(top, i / width);
            bottom = i / width;
        }
        return right < 0 ? null : new int[] {left, top, right, bottom};
    }

    static byte[] mapped(byte[] pixels, int[] table) {
        byte[] next = new byte[pixels.length];
        for (int i = 0; i < next.length; i++) next[i] = (byte) table[pixels[i]];
        return next;
    }
}
