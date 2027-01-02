package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

/**
 * How high the clouds of stage 2 stand, column by column. The disc's farther plane has two banks in one drawing. Going
 * down from a cloud's head its colour falls from white into blue, and where it turns white again a nearer head begins.
 */
final class CdClouds {
    private static final int WIDE = 512, HORIZON = 128;
    /** Cloud colours from white to dark blue. The rest is sky, or the giant. */
    private static final int WHITE = 33, DARK = 38, GIANT = 41;
    private static final double[] BRIGHT = {1, 0.8, 0.55, 0.3, 0, 0};

    private CdClouds() { }

    /** The farther plane's two banks and then the nearer plane's: 512 columns of four floats, a height and how steep it is. */
    static FloatBuffer banks(byte[] dots) {
        double[][] banks = {new double[WIDE], new double[WIDE], new double[WIDE]};
        for (int x = 0; x < WIDE; x++) {
            banks[2][x] = HORIZON - first(dots, x, 0);
            int top = first(dots, x, HORIZON);
            banks[0][x] = HORIZON - top;
            banks[1][x] = -1;
            if (banks[0][x] < 0) continue;
            boolean dark = false;
            for (int y = top + 2; y < HORIZON - 1; y++) {
                double b = bright(dots, x, y);
                if (b < 0.55) dark = true;
                else if (dark && b > 0.78) {
                    banks[1][x] = HORIZON - y;
                    break;
                }
            }
        }
        FloatBuffer out = LookKit.floats(WIDE * banks.length * 4);
        for (int i = 0; i < banks.length; i++) {
            double[] smooth = smooth(banks[i]);
            for (int x = 0; x < WIDE; x++) {
                out.put((i * WIDE + x) * 4, (float) smooth[x]);
                out.put((i * WIDE + x) * 4 + 1, (float) (smooth[x + 2 & WIDE - 1] - smooth[x - 2 & WIDE - 1]) / 4);
            }
        }
        return out;
    }

    private static boolean cloud(int number) { return number >= WHITE && number <= DARK; }

    /** The first line of cloud in a column of a plane. */
    private static int first(byte[] dots, int x, int plane) {
        for (int y = 24; y < HORIZON; y++) {
            int n = dots[(plane + y) * WIDE + x];
            if (cloud(n)) return y;
            if (plane > 0 && n >= GIANT) return HORIZON + 1;
        }
        return HORIZON + 4;
    }

    private static double bright(byte[] dots, int x, int y) {
        double sum = 0, all = 0.01;
        for (int dy = -1; dy < 2; dy++) for (int dx = -1; dx < 2; dx++) {
            int n = dots[(HORIZON + y + dy) * WIDE + (x + dx & WIDE - 1)];
            if (!cloud(n)) continue;
            sum += BRIGHT[n - WHITE];
            all++;
        }
        return sum / all;
    }

    /** Where the giant stands, and where there's no nearer head, a bank falls off to both sides. Then single dots round off. */
    private static double[] smooth(double[] heights) {
        double[] out = heights.clone();
        for (int x = 0; x < WIDE; x++) {
            if (heights[x] != -1) continue;
            int left = 1, right = 1;
            while (heights[x - left & WIDE - 1] == -1) left++;
            while (heights[x + right & WIDE - 1] == -1) right++;
            out[x] = Math.max(7, Math.max(heights[x - left & WIDE - 1] - 1.2 * left, heights[x + right & WIDE - 1] - 1.2 * right));
        }
        for (int round = 0; round < 3; round++) {
            double[] next = new double[WIDE];
            for (int x = 0; x < WIDE; x++) next[x] = (out[x - 1 & WIDE - 1] + 2 * out[x] + out[x + 1 & WIDE - 1]) / 4;
            out = next;
        }
        return out;
    }
}
