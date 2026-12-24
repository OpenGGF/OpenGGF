package com.openggf.editor.ground;

/**
 * How the ground near a place is drawn, so new ground can be drawn the same way: a strip of
 * neighbouring columns, each read downwards from the surface the player walks on.
 */
final class GroundLook {
    interface Pixels { int at(int worldX, int worldY); }
    interface Solid { boolean at(int worldX, int worldY); }

    /** Grass may stand this much higher than the surface. */
    static final int ABOVE = 4;
    static final int DEEP = 48;
    /** The height of a stretch that repeats, which is that of a cell of the level. */
    private static final int BAND = 16, ALIKE = 8;
    private static final int REACH = 256, HIGH = 80, LONG = 64, SHORT = 16, DRAWN = 8, TOP = 3;

    private final int[][] columns;
    private final int left, depth;
    /** Where a stretch begins that can go on for any height, or -1. */
    private int band = -1;

    private GroundLook(int[][] columns, int left, int depth) { this.columns = columns; this.left = left; this.depth = depth; }

    /** Looks outwards from a point of the level for a stretch without steps; null when there is none that is drawn. */
    static GroundLook near(Pixels pixels, Solid solid, int x, int y, int bottom) {
        for (int off = 0; off <= REACH; off += SHORT / 2) for (int side = off == 0 ? 1 : -1; side <= 1; side += 2) {
            int at = x + side * off, surface = surface(pixels, solid, at, y, HIGH, bottom);
            if (surface < 0) continue;
            int from = at, to = at + 1, up = surface, down = surface;
            while (to - from < LONG && (up = surface(pixels, solid, from - 1, up, 1, bottom)) >= 0) from--;
            while (to - from < LONG && (down = surface(pixels, solid, to, down, 1, bottom)) >= 0) to++;
            if (to - from >= SHORT) return read(pixels, solid, from, (to - from) / SHORT * SHORT, at, surface, bottom);
        }
        return null;
    }

    /** The drawn surface of a column nearest to a height, or -1. */
    private static int surface(Pixels pixels, Solid solid, int x, int y, int most, int bottom) {
        if (x < 0) return -1;
        for (int off = 0; off <= most; off++) for (int at : new int[] {y + off, y - off}) {
            if (at < 1 || at + DRAWN >= bottom || !solid.at(x, at) || solid.at(x, at - 1)) continue;
            int drawn = 0;
            for (int i = 0; i < DRAWN; i++) if (pixels.at(x, at + i) != 0) drawn++;
            if (drawn >= DRAWN - 1) return at;
        }
        return -1;
    }

    private static GroundLook read(Pixels pixels, Solid solid, int left, int width, int known, int surface, int bottom) {
        int[] surfaces = new int[width];
        int at = surface;
        for (int x = known; x >= left; x--) { at = surface(pixels, solid, x, at, 1, bottom); if (x < left + width) surfaces[x - left] = at; }
        at = surface;
        for (int x = known; x < left + width; x++) { at = surface(pixels, solid, x, at, 1, bottom); surfaces[x - left] = at; }
        int[][] columns = new int[width][ABOVE + DEEP];
        int depth = DEEP;
        for (int i = 0; i < width; i++) for (int d = -ABOVE; d < DEEP; d++) {
            int value = surfaces[i] + d < 0 || surfaces[i] + d >= bottom ? 0 : pixels.at(left + i, surfaces[i] + d);
            columns[i][ABOVE + d] = value;
            if (d >= DRAWN && value == 0) depth = Math.min(depth, d);
        }
        var look = new GroundLook(columns, left, depth);
        // What stands behind the ground is no part of it: only blades in the colours of the surface are.
        for (int[] column : columns) {
            int blades = 1;
            while (blades <= ABOVE && look.grass(column[ABOVE - blades])) blades++;
            for (int d = blades; d <= ABOVE; d++) column[ABOVE - d] = 0;
        }
        look.findBand();
        return look;
    }

    /** Finds the stretch that looks most like the one a cell further down; it has to be alike for the most part. */
    private void findBand() {
        int least = columns.length * ALIKE / 2;
        for (int start = ABOVE; start + BAND + ALIKE <= depth; start += 4) {
            int off = 0;
            for (int x = left; x < left + columns.length; x++) for (int d = start; d < start + ALIKE; d++) if (at(x, d) != at(x, d + BAND)) off++;
            if (off < least) { least = off; band = start; }
        }
    }

    /** From this depth on, ground that was put on top of older ground is filled evenly; -1 when nothing in the drawing repeats. */
    int band() { return band; }

    /** The even filling between new ground and old, measured from the old surface, where it runs into the old picture at {@link #band}. */
    int filling(int worldX, int belowOld) { return at(worldX, band + Math.floorMod(belowOld - band, BAND)); }

    /** Whether the top of the ground has this colour. */
    boolean grass(int value) {
        if (value != 0) for (int[] column : columns) for (int d = 0; d < TOP; d++) if (column[ABOVE + d] == value) return true;
        return false;
    }

    /** The colour at a depth below the surface; a negative depth is above it, and 0 is clear. */
    int at(int worldX, int depth) {
        int[] column = columns[Math.floorMod(worldX - left, columns.length)];
        if (depth < this.depth) {
            int value = column[ABOVE + depth];
            // A gap in the drawing closes with what is beneath it.
            for (int below = depth + 1; value == 0 && depth >= 0 && below < this.depth; below++) value = column[ABOVE + below];
            return value;
        }
        // Deeper than what was read, its lower half goes on.
        int half = this.depth / 2;
        return at(worldX, half + (depth - half) % (this.depth - half));
    }
}
