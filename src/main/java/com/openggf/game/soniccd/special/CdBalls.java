package com.openggf.game.soniccd.special;

import static com.openggf.game.soniccd.special.CdSkyPlace.*;

/** The round things in the disc's backdrops: where each stands, and how large it is. */
final class CdBalls {
    /** The black of the night side of stage 1's Earth. */
    private static final int NIGHT = 24;
    /** The first of the giant's six browns. */
    private static final int BROWN = 41;

    private CdBalls() { }

    private static boolean solid(byte[] dots, int x, int y) { return dots[y * DOTS + x] % 16 != 0; }

    /**
     * Stage 1's balls stand by themselves between two lines: their middle, half their height and half their width.
     * In their shadow the disc has nothing but black. {@code filled} gets what lies beside it in the light there.
     */
    static float[] planets(byte[] dots, int from, int to, byte[] filled) {
        float[] out = new float[16];
        int n = 0, left = -1, top = to, bottom = from;
        for (int x = 0; x < DOTS && n < out.length; x++) {
            boolean any = false;
            for (int y = from; y < to; y++) {
                if (!solid(dots, x, y)) continue;
                any = true;
                top = Math.min(top, y);
                bottom = Math.max(bottom, y + 1);
            }
            if (any && left < 0) left = x;
            if (any || left < 0) continue;
            for (int y = top - 3; y < bottom + 3; y++) {
                byte last = 0;
                for (int at = x + 2; at >= left - 3; at--) {
                    // From the right first, for the rim on the sunny side, and then from the left over the night.
                    byte dot = dots[Math.clamp(y, top, bottom - 1) * DOTS + Math.clamp(at, left, x - 1)];
                    filled[y * DOTS + at] = last = dot % 16 == 0 || dot == NIGHT ? last : dot;
                }
                for (int at = left - 3; at < x + 3; at++) {
                    byte dot = dots[Math.clamp(y, top, bottom - 1) * DOTS + Math.clamp(at, left, x - 1)];
                    if (dot % 16 != 0 && dot != NIGHT) last = dot;
                    filled[y * DOTS + at] = last;
                }
            }
            for (float each : new float[] {left + x, top + bottom, bottom - top, x - left}) out[n++] = each / 2;
            left = -1;
            top = to;
            bottom = from;
        }
        return out;
    }

    /** Stage 2's giant: its middle and its radius, from its highest line and from how wide it is at the horizon. */
    static float[] giant(byte[] dots) {
        int top = 0, left = DOTS, right = 0;
        for (int y = HORIZON - 1; y >= 0; y--) for (int x = 0; x < DOTS; x++) {
            int n = dots[(HORIZON + y) * DOTS + x];
            if (n < BROWN || n > BROWN + 5) continue;
            top = y;
            if (y < HORIZON - 1) continue;
            left = Math.min(left, x);
            right = Math.max(right, x + 1);
        }
        float half = (right - left) / 2f, high = HORIZON - 0.5f - top, radius = (half * half + high * high) / (2 * high);
        return new float[] {left + half, top + radius, radius};
    }

    /**
     * Stage 5's ribs stand on a half ball: its radius, half a rib's width, and the way from one rib to the next at the
     * horizon. In a line of the disc the ribs stand as far apart as the ball is wide there.
     */
    static float[] dome(byte[] dots) {
        int[] apart = new int[2];
        int wide = 0;
        for (int i = 0; i < 2; i++) {
            int line = HORIZON + (i == 0 ? HORIZON - 1 : HORIZON / 4), first = -1;
            for (int x = 1; x < DOTS; x++) {
                if (!solid(dots, x, line) || solid(dots, x - 1, line)) continue;
                if (first >= 0) apart[i] = x - first;
                first = x;
                if (i == 0) for (wide = 0; solid(dots, x + wide, line); ) wide++;
            }
        }
        double narrow = apart[1] / (double) apart[0];
        return new float[] {(float) (HORIZON * 3 / 4 / Math.sqrt(1 - narrow * narrow)), wide / 2f, apart[0]};
    }
}
