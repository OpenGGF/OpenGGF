package com.openggf.editor.ground;

import com.openggf.level.SolidTile;

import java.util.Arrays;

/**
 * The solid part of one 16x16 cell as it stands on screen. Each column is solid from the bottom for
 * a positive height, from the top for a negative one, and 16 is solid all the way.
 */
public final class GroundProfile {
    public static final int SIZE = SolidTile.TILE_SIZE_IN_ROM;
    /** The angle of surfaces that run straight along a cell: the player keeps to the nearest of the four sides. */
    static final int STRAIGHT = 0xFF;
    public static final GroundProfile EMPTY = new GroundProfile(new byte[SIZE]);
    static final GroundProfile FULL = flat(SIZE);

    private final byte[] columns;

    private GroundProfile(byte[] columns) { this.columns = columns; }

    static GroundProfile of(int... heights) {
        byte[] columns = new byte[SIZE];
        for (int x = 0; x < SIZE; x++) columns[x] = (byte) (Math.abs(heights[x]) >= SIZE ? SIZE : heights[x]);
        return new GroundProfile(columns);
    }

    interface Drawn { boolean at(int x, int y); }

    /** The shape that follows a picture: each column is solid from its first drawn pixel, or down to its last one when it hangs from above. */
    static GroundProfile around(Drawn drawn) {
        int[] heights = new int[SIZE];
        for (int x = 0; x < SIZE; x++) {
            int first = 0, last = SIZE - 1;
            while (first < SIZE && !drawn.at(x, first)) first++;
            while (last >= 0 && !drawn.at(x, last)) last--;
            heights[x] = last < 0 ? 0 : first == 0 && last < SIZE - 1 ? -last - 1 : SIZE - first;
        }
        return of(heights);
    }

    static GroundProfile flat(int height) {
        int[] heights = new int[SIZE];
        Arrays.fill(heights, height);
        return of(heights);
    }

    /** A tile's surface with the turns its place in the level gives it. */
    static GroundProfile of(SolidTile tile, boolean across, boolean down) {
        int[] heights = new int[SIZE];
        for (int x = 0; x < SIZE; x++) {
            int height = tile.heights[across ? SIZE - 1 - x : x];
            heights[x] = down ? -height : height;
        }
        return of(heights);
    }

    /** The same surface turned over; doing it twice changes nothing. */
    GroundProfile turned(boolean across, boolean down) {
        if (!across && !down) return this;
        int[] heights = new int[SIZE];
        for (int x = 0; x < SIZE; x++) heights[x] = down ? -columns[across ? SIZE - 1 - x : x] : columns[across ? SIZE - 1 - x : x];
        return of(heights);
    }

    public int column(int x) { return columns[x]; }

    GroundProfile with(int x, int height) {
        int[] heights = new int[SIZE];
        for (int i = 0; i < SIZE; i++) heights[i] = i == x ? height : columns[i];
        return of(heights);
    }

    public boolean solid(int x, int y) {
        int height = columns[x];
        return height > 0 ? y >= SIZE - height : y < -height;
    }

    /** Standing ground, filled up wherever the cell above is solid along its lower edge. */
    GroundProfile risenTo(GroundProfile above) {
        boolean standing = false;
        for (byte column : columns) standing |= column > 0;
        if (!standing) return this;
        int[] heights = new int[SIZE];
        for (int x = 0; x < SIZE; x++) heights[x] = columns[x] >= 0 && above.solid(x, SIZE - 1) ? SIZE : columns[x];
        return of(heights);
    }

    public boolean empty() {
        for (byte column : columns) if (column != 0) return false;
        return true;
    }

    byte[] heights() { return columns.clone(); }

    /**
     * The same surface read row by row, as walls use it: positive widths are solid from the right.
     * The games' own tables follow this rule.
     */
    byte[] widths() {
        byte[] widths = new byte[SIZE];
        for (int y = 0; y < SIZE; y++) {
            int right = 0, left = 0;
            while (right < SIZE && solid(SIZE - 1 - right, y)) right++;
            while (left < SIZE && solid(left, y)) left++;
            widths[y] = (byte) (right >= left ? right : -left);
        }
        return widths;
    }

    /**
     * Which way the surface runs, as the games count it: 256 steps to a full turn, flat ground at 0
     * and a hill climbing to the right just below 256. It is the line that fits the surface best,
     * which is within a few steps of what the games' own tables say.
     */
    int angle() {
        double count = 0, sumX = 0, sumY = 0, sumXX = 0, sumYY = 0, sumXY = 0, outX = 0, outY = 0;
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) if (solid(x, y)) for (int side = 0; side < 4; side++) {
            int dx = side == 0 ? -1 : side == 1 ? 1 : 0, dy = side == 2 ? -1 : side == 3 ? 1 : 0;
            if (x + dx < 0 || x + dx >= SIZE || y + dy < 0 || y + dy >= SIZE || solid(x + dx, y + dy)) continue;
            double px = x + .5 + dx * .5, py = y + .5 + dy * .5;
            count++;
            sumX += px; sumY += py; sumXX += px * px; sumYY += py * py; sumXY += px * py;
            outX += dx; outY += dy;
        }
        if (count == 0) return STRAIGHT;
        double xx = sumXX - sumX * sumX / count, yy = sumYY - sumY * sumY / count, xy = sumXY - sumX * sumY / count;
        if (Math.abs(xy) < 1e-9 && (xx < 1e-9 || yy < 1e-9)) return STRAIGHT;
        double turn = .5 * Math.atan2(2 * xy, xx - yy), runX = Math.cos(turn), runY = Math.sin(turn);
        // The player runs with the ground on the right hand side of the way ahead.
        if (runY * outX - runX * outY < 0) { runX = -runX; runY = -runY; }
        return 2 * (int) Math.round(Math.atan2(runY, runX) * 64 / Math.PI) & 0xFF;
    }

    /** An angle after turning the cell over; doing it twice changes nothing. */
    static int turned(int angle, boolean across, boolean down) {
        if (angle == STRAIGHT) return angle;
        int turned = across ? -angle : angle;
        return (down ? 0x80 - turned : turned) & 0xFF;
    }

    @Override public boolean equals(Object other) { return other instanceof GroundProfile profile && Arrays.equals(columns, profile.columns); }
    @Override public int hashCode() { return Arrays.hashCode(columns); }
    @Override public String toString() { return Arrays.toString(columns); }
}
