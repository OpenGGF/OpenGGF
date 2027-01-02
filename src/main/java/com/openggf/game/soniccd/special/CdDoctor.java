package com.openggf.game.soniccd.special;

import static com.openggf.game.soniccd.special.CdSkyPlace.*;

/**
 * Stage 8's face at the horizon and what hangs above it, measured. It is the same on both sides, so places are told from
 * the middle outwards. Curves are laid through the disc's dots, and there the painters build him.
 */
final class CdDoctor {
    /** His middle lies between two dots. */
    static final int MIDDLE = 128;
    private static final int BLACK = 33, WHITE = 34, PALE = 35, SKIN = 36, PINK = 39, NIGHT = 40, YELLOW = 41, GREY = 42, BROWN = 43, BLUE = 46, CYAN = 47;

    private final byte[] dots;
    /**
     * For cd/doctor.glsl, four numbers each. The skull: its middle line, half its width, half its height, and the line of the light on it.
     * A lens: how far out its middle is, its line, half its width and height. The nose: the middle line of its tip, half its width and
     * height, and where its bridge begins. Half the bridge's width, and an ear: how far out, its line and half its height. The light on a
     * lens: how far out, its line, its radius, and the line of the glasses' bridge. Two rows for the edge of the moustache, as a polynomial.
     * Then its three points and the two gaps between them: how far out, and the line.
     */
    final float[] face = new float[4 * 10];
    /** The bar: where it ends, its middle line, half its height, and how far inside the pink begins. Then how far inside the blue begins, the star's line and radius, a ball's radius, and how far out the balls are and how far above and below. */
    final float[] badge = new float[4 * 3];
    /** Three stars of light: how far out, their line, and their radius. */
    final float[] stars = new float[4 * 3];

    CdDoctor(byte[] dots) {
        this.dots = dots;
        int top = 0;
        while (!brown(at(1, top))) top++;
        int glasses = skull(top);
        lens(glasses);
        nose();
        ear(glasses);
        moustache(glasses);
        badge();
        stars(glasses);
    }

    /** Returns the first line of the glasses. */
    private int skull(int top) {
        float[] half = new float[HORIZON];
        int lens = top;
        while (!black(lens)) lens++;
        // His ears begin a little lower.
        for (int y = top; y < lens + 5; y++) while (at((int) half[y] + 1, y) != NIGHT) half[y]++;
        oval(half, top, lens + 5, 0);
        float sum = 0, all = 0;
        for (int y = top; y < lens; y++) if (at(1, y) == WHITE || at(1, y) == PALE) { sum += y + 0.5f; all++; }
        face[3] = sum / all;
        return lens;
    }

    private boolean black(int y) {
        for (int u = 1; u < 40; u++) if (at(u, y) == BLACK) return true;
        return false;
    }

    private void lens(int top) {
        int u = 1, out = 0;
        float[] half = new float[HORIZON];
        float middle = 0, sum = 0, all = 0, line = 0;
        while (at(u, top) != BLACK) u++;
        while (at(u + 1, top + 3) == BLACK) u++;
        // Lower down, metal joins the two lenses. So their inner edges count only as far as that.
        for (int y = top; y < top + 9; y++) {
            int in = u;
            for (out = u; dark(at(out + 1, y)); ) out++;
            while (dark(at(in - 1, y))) in--;
            middle += (in + out - 1) / 18f;
        }
        for (int y = top; y < top + 21; y++) {
            for (out = u; dark(at(out + 1, y)); ) out++;
            half[y] = out - middle;
        }
        oval(half, top, top + 21, 5);
        face[4] = middle;
        for (int y = top; y < top + 9; y++) for (int i = 6; i < u + 9; i++) if (at(i, y) == WHITE) { sum += i - 0.5f; line += y + 0.5f; all++; }
        face[16] = sum / all;
        face[17] = line / all;
        face[18] = (float) Math.sqrt(all / Math.PI);
        for (int y = top; y < top + 20; y++) if (at(1, y) == WHITE) face[19] = y + 0.5f;
    }

    private static boolean dark(int dot) { return dot == BLACK || dot == WHITE || dot == GREY; }

    private void nose() {
        int first = (int) face[19], last;
        while (at(1, first) != PINK) first++;
        float widest = 0, sum = 0, all = 0;
        for (last = first; pink(last) > 0; last++) widest = Math.max(widest, pink(last));
        for (int y = first; y < last; y++) if (pink(y) == widest) { sum += y + 0.5f; all++; }
        face[8] = sum / all;
        face[9] = widest;
        face[10] = last - face[8];
        face[11] = first;
        face[12] = pink(first + 4);
    }

    /** It stands beside the skull, just above the moustache. */
    private void ear(int glasses) {
        float line = 0, low = HORIZON, high = 0, all = 0, sum = 0;
        for (int y = glasses + 5; y < glasses + 13; y++) {
            float skull = (float) (face[1] * Math.sqrt(1 - sq((y + 0.5f - face[0]) / face[2])));
            for (int u = Math.round(skull) + 1; u < skull + 7; u++) {
                if (at(u, y) < SKIN || at(u, y) >= PINK) continue;
                sum += u - 0.5f;
                line += y + 0.5f;
                all++;
                low = Math.min(low, y);
                high = Math.max(high, y + 1);
            }
        }
        face[13] = sum / all;
        face[14] = line / all;
        face[15] = (high - low) / 2 + 0.7f;
    }

    private float pink(int y) {
        int u = 1;
        while (at(u, y) == PINK || at(u, y) == WHITE) u++;
        return u - 1;
    }

    private void moustache(int glasses) {
        // The gaps between its points, going down along its end. Whatever is not brown or black there is sky.
        int first = glasses, n = 0;
        while (end(first) == 0) first++;
        int turn = end(first), line = first;
        boolean out = true;
        for (int y = first; y < HORIZON; y++) {
            int far = end(y);
            if (out ? far >= turn : far <= turn) { turn = far; line = y; }
            else if (Math.abs(far - turn) > 4) { point(n++, turn, line); out = !out; turn = far; line = y; }
        }
        point(n, turn, line);
        double[][] sums = new double[5][6];
        for (int u = (int) face[9] + 2; u < face[28]; u++) {
            int top;
            // As far out as his ear there is a face above it, and further out the sky.
            if (u < face[13] + 6) for (top = HORIZON; brown(at(u, top - 1)); ) top--;
            else for (top = first; !brown(at(u, top)); ) top++;
            add(sums, (u - 0.5) / 100, top);
        }
        double[] edges = solve(sums);
        for (int i = 0; i < 5; i++) face[20 + i] = (float) edges[i];
    }

    private void point(int n, float u, float line) {
        face[28 + 2 * n] = u;
        face[29 + 2 * n] = line + 0.5f;
    }

    /** How far out brown or black reaches on a line. */
    private int end(int y) {
        for (int u = MIDDLE - 1; u > 50; u--) if (brown(at(u, y)) || at(u, y) == BLACK) return u;
        return 0;
    }

    private void badge() {
        int out = 40, top = 0, blue, pink;
        while (at(out, top) != BLACK) top++;
        for (pink = top; at(out, pink) != PINK; ) pink++;
        for (blue = pink; at(out, blue) != CYAN; ) blue++;
        int low = blue;
        while (at(out, low) != NIGHT) low++;
        float middle = (top + low) / 2f;
        int end = out;
        while (at(end, (int) middle) != YELLOW) end++;
        badge[0] = end + 1;
        badge[1] = middle;
        badge[2] = (low - top) / 2f;
        badge[3] = pink - top;
        badge[4] = blue - top;
        int tip = 0, foot = top;
        while (at(1, tip) != BLACK) tip++;
        for (int y = low; y < low + 12; y++) for (int u = 6; u < 16; u++) if (at(u, y) == BLACK) foot = y + 1;
        // From its tip to its feet a star with five points measures its radius and the cosine of 36 degrees.
        badge[6] = (foot - tip) / 1.809f;
        badge[5] = tip + badge[6];
        float sum = 0, all = 0, high = HORIZON;
        for (int y = tip; y < middle; y++) for (int u = end + 3; u < end + 14; u++) if (at(u, y) == YELLOW || at(u, y) == WHITE && at(u - 1, y) != BLACK && y < top + 2) {
            sum += u - 0.5f;
            all++;
            high = Math.min(high, y);
        }
        badge[7] = (float) Math.sqrt(all / Math.PI) + 0.5f;
        badge[8] = sum / all;
        badge[9] = middle - high - badge[7] + 0.5f;
    }

    private void stars(int glasses) {
        int n = 0;
        for (int u = (int) badge[6]; u < MIDDLE && n < 3; u++) {
            int left = u, high = HORIZON, low = 0;
            while (u < MIDDLE) {
                boolean any = false;
                // Nothing of the bar or of the balls at its end is that low.
                for (int y = (int) (badge[1] + (u < badge[0] ? badge[2] : badge[9] + badge[7] + 1)); y < glasses + 10; y++) {
                    if (at(u, y) != WHITE && at(u, y) != CYAN && at(u, y) != BLUE || u < badge[6]) continue;
                    any = true;
                    high = Math.min(high, y);
                    low = Math.max(low, y + 1);
                }
                if (!any) break;
                u++;
            }
            if (u - left < 8) continue;
            stars[4 * n + 2] = (low - high) / 1.809f;
            stars[4 * n + 1] = high + stars[4 * n + 2];
            stars[4 * n++] = (left + u) / 2f - 0.5f;
        }
    }

    /** Half its width on every line gives an oval: its middle line, half its width, half its height. */
    private void oval(float[] half, int from, int to, int out) {
        double[][] sums = new double[3][4];
        for (int y = from; y < to; y++) add(sums, (y + 0.5) / 100, sq(half[y]));
        double[] of = solve(sums);
        double middle = -of[1] / (2 * of[2]), wide = of[0] - of[2] * middle * middle;
        face[out] = (float) (100 * middle);
        face[out + 1] = (float) Math.sqrt(wide);
        face[out + 2] = (float) (100 * Math.sqrt(-wide / of[2]));
    }

    private static void add(double[][] sums, double x, double y) {
        for (int i = 0; i < sums.length; i++) {
            for (int k = 0; k < sums.length; k++) sums[i][k] += Math.pow(x, i + k);
            sums[i][sums.length] += y * Math.pow(x, i);
        }
    }

    /** The polynomial that lies closest to all points added. */
    private static double[] solve(double[][] sums) {
        int n = sums.length;
        for (int i = 0; i < n; i++) for (int row = 0; row < n; row++) {
            if (row == i) continue;
            double times = sums[row][i] / sums[i][i];
            for (int k = i; k <= n; k++) sums[row][k] -= times * sums[i][k];
        }
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = sums[i][n] / sums[i][i];
        return out;
    }

    private static float sq(float x) { return x * x; }

    private static boolean brown(int dot) { return dot >= BROWN && dot < BLUE; }

    /** The dot so many columns to the left of his middle, counted from 1. */
    private int at(int out, int y) { return dots[(BACK + y) * DOTS + MIDDLE - out]; }
}
