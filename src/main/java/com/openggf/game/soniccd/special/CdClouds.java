package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A bank of cumulus clouds for modern/cumulus.glsl. The disc's outline says how high it stands. Under that lie round heads,
 * each as large as fits there: first those that make the outline, and then others before them, down to the horizon and
 * nearer and nearer to us. The outline is the disc's, and the heads are our own.
 */
final class CdClouds {
    /** So many columns share a list of the heads around them, and it can have so many. */
    static final int STRIP = 8, MOST = 40;
    private static final int WIDE = 512, HORIZON = 128;
    /** Cloud colours from white to dark blue. The rest is sky, or the giant. */
    private static final int WHITE = 33, DARK = 38, GIANT = 41;
    private static final double[] BRIGHT = {1, 0.8, 0.55, 0.3, 0, 0};
    /** How far to the left something can still throw its shade on a place, and how far bumps stand out of a head. */
    private static final double SHADE = 14, BUMPS = 6;
    /** One flag for so many dots each way says whether a head covers them. The lowest line of flags is below the horizon. */
    private static final int COARSE = 4, FLAGS = WIDE / COARSE, BELOW = 5;

    private record Head(double x, double y, double z, double r) { }

    private final List<Head> heads = new ArrayList<>();
    private final boolean[] covered = new boolean[FLAGS * (HORIZON / COARSE + BELOW)];

    /** @param top how high the bank stands at each column */
    private CdClouds(double[] top, int seed) {
        Random random = new Random(40 + seed);
        for (double r = 17; r > 5; r -= 1.5) for (int x = 0; x < WIDE; x++) {
            if (top[x] > 0.6 * r && !covered(x, top[x] - r) && fits(top, x, r)) add(x, top[x] - r, 0, r);
        }
        for (double r = 18; r > 6; r *= 0.72) for (int i = (int) (4000 / r); i > 0; i--) {
            int x = random.nextInt(WIDE);
            double room = top[x] - 1.3 * r, y = room - random.nextDouble() * (room + 0.6 * r);
            if (room > -0.6 * r && !covered(x, y)) add(x, y, (1 - Math.max(y, 0) / top[x]) * (8 + 0.5 * top[x]) + random.nextDouble() * 4, r);
        }
        // Behind them all are more, so that no one looks through a bank between two heads.
        for (double x = 0, r; x < WIDE; x += 1.2 * r) {
            double high = top[(int) x];
            r = Math.clamp(0.3 * high, 5, 14);
            for (double y = 0.85 * high - r; y > -r; y -= 1.3 * r) heads.add(new Head(x, y, -6, r));
        }
    }

    private boolean covered(double x, double y) { return covered[((int) y / COARSE + BELOW) * FLAGS + ((int) x / COARSE & FLAGS - 1)]; }

    private void add(double x, double y, double z, double r) {
        heads.add(new Head(x, y, z, r));
        double reach = 0.85 * r / COARSE, across = x / COARSE - 0.5, up = y / COARSE + BELOW - 0.5;
        for (int j = Math.max(0, (int) (up - reach)); j <= up + reach; j++) for (int i = (int) Math.floor(across - reach); i <= across + reach; i++) {
            if ((i - across) * (i - across) + (j - up) * (j - up) < reach * reach) covered[j * FLAGS + (i & FLAGS - 1)] = true;
        }
    }

    /** Whether a head whose top is the outline at a column stays below the outline everywhere. */
    private static boolean fits(double[] top, int x, double r) {
        for (int d = 1; d < r; d++) {
            double high = top[x] - r + Math.sqrt(r * r - d * d) - 1.2;
            if (high > top[x - d & WIDE - 1] || high > top[x + d & WIDE - 1]) return false;
        }
        return true;
    }

    /**
     * Stage 2: the farther plane's two banks and then the nearer plane's. The farther plane has both in one drawing. Going
     * down from a cloud's head its colour falls from white into blue, and where it turns white again a nearer head begins.
     */
    static FloatBuffer banks(byte[] dots) {
        double[][] tops = {new double[WIDE], new double[WIDE], new double[WIDE]};
        for (int x = 0; x < WIDE; x++) {
            tops[2][x] = HORIZON - first(dots, x, 0);
            int top = first(dots, x, HORIZON);
            tops[0][x] = HORIZON - top;
            tops[1][x] = -1;
            if (tops[0][x] < 0) continue;
            boolean dark = false;
            for (int y = top + 2; y < HORIZON - 1; y++) {
                double b = bright(dots, x, y);
                if (b < 0.55) dark = true;
                else if (dark && b > 0.78) {
                    tops[1][x] = HORIZON - y;
                    break;
                }
            }
        }
        return lists(new CdClouds(smooth(tops[0], 5), 0), new CdClouds(smooth(tops[1], 5), 1), new CdClouds(smooth(tops[2], 2), 2));
    }

    /** Stage 4's one bank. It lies before the feet of the cliffs, and water begins at its own foot. */
    static FloatBuffer bank(byte[] dots) {
        double[] top = new double[WIDE];
        for (int x = 0; x < WIDE; x++) {
            int y = HORIZON - 14;
            while (dots[y * WIDE + x] == 17 || dots[y * WIDE + x] == 34 || dots[y * WIDE + x] == 40) y--;
            top[x] = Math.max(17, HORIZON - 1 - y);
        }
        return lists(new CdClouds(smooth(top, 2), 3));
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
    private static double[] smooth(double[] top, int rounds) {
        double[] out = top.clone();
        for (int x = 0; x < WIDE; x++) {
            if (top[x] != -1) continue;
            int left = 1, right = 1;
            while (top[x - left & WIDE - 1] == -1) left++;
            while (top[x + right & WIDE - 1] == -1) right++;
            out[x] = Math.max(7, Math.max(top[x - left & WIDE - 1] - 2.5 * left, top[x + right & WIDE - 1] - 2.5 * right));
        }
        for (int round = 0; round < rounds; round++) {
            double[] next = new double[WIDE];
            for (int x = 0; x < WIDE; x++) next[x] = (out[x - 1 & WIDE - 1] + 2 * out[x] + out[x + 1 & WIDE - 1]) / 4;
            out = next;
        }
        return out;
    }

    /** For each bank and every {@link #STRIP} columns the heads that matter there: {@link #MOST} times a middle and a radius. */
    private static FloatBuffer lists(CdClouds... banks) {
        FloatBuffer out = LookKit.floats(banks.length * WIDE / STRIP * MOST * 4);
        int line = 0;
        for (CdClouds bank : banks) for (int strip = 0; strip < WIDE; strip += STRIP, line++) {
            int at = line * MOST * 4, end = at + MOST * 4;
            for (Head h : bank.heads) {
                // It may be nearer round the back.
                double x = h.x - strip > WIDE / 2 ? h.x - WIDE : strip - h.x > WIDE / 2 ? h.x + WIDE : h.x;
                if (at == end || x + h.r < strip - SHADE || x - h.r > strip + STRIP + BUMPS) continue;
                out.put(at, (float) x).put(at + 1, (float) h.y).put(at + 2, (float) h.z).put(at + 3, (float) h.r);
                at += 4;
            }
        }
        return out;
    }
}
