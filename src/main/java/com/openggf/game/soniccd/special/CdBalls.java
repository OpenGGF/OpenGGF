package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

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

    /** Stage 7's planet, which reaches out of the picture: its middle and its radius, from its lowest line and from how wide it is in the first. */
    static float[] overhead(byte[] dots) {
        int left = 0, right, low = 0;
        while (!solid(dots, left, BACK)) left++;
        for (right = left; solid(dots, right, BACK); ) right++;
        float middle = (left + right) / 2f, half = (right - left) / 2f;
        while (solid(dots, (int) middle, BACK + low)) low++;
        float high = low - 0.5f, radius = (half * half + high * high) / (2 * high);
        return new float[] {middle, low - radius, radius};
    }

    /** Stage 3's domes: the middle, the radius, the top and the foot of each. Nothing else in front is blue there. */
    static float[] domes(byte[] dots) {
        float[] out = new float[16];
        int n = 0, left = -1, top = HORIZON, foot = 0;
        for (int x = 0; x < DOTS && n < out.length; x++) {
            boolean any = false;
            for (int y = HORIZON / 2; y < HORIZON; y++) {
                int dot = dots[y * DOTS + x];
                if (dot < 34 || dot > 38) continue;
                any = true;
                top = Math.min(top, y);
                foot = Math.max(foot, y + 1);
            }
            if (any && left < 0) left = x;
            if (any || left < 0) continue;
            for (float each : new float[] {(left + x) / 2f, (x - left) / 2f, top, foot}) out[n++] = each;
            left = -1;
            top = HORIZON;
            foot = 0;
        }
        return out;
    }

    /**
     * Stage 4's things that hover by themselves in the farther plane. Some are alike, and the first of those is painted
     * for all. Returns the first column of the plate. {@code out} gets, for each, its middle, half its width, and how far
     * to the right and down from there the middle and the top of its drawing lie, from the middle of the plate. {@code ball}
     * gets the first one's middle, its eave, which is its first line of full width, and half that width.
     */
    static int hovering(byte[] dots, CdSkyPlace.Plate plate, float[] out, float[] ball) {
        int[] lefts = new int[4], tops = new int[4], sizes = new int[4];
        int n = 0, left = -1, top = plate.to();
        for (int x = 0; x < DOTS && n < 4; x++) {
            int high = plate.to();
            for (int y = plate.to() - 1; y >= plate.from(); y--) if (solid(dots, x, y)) high = y;
            if (high < plate.to() && left < 0) left = x;
            top = Math.min(top, high);
            if (high < plate.to() || left < 0) continue;
            lefts[n] = left;
            tops[n] = top;
            sizes[n++] = x - left;
            left = -1;
            top = plate.to();
        }
        int first = lefts[0] - 4, eave = tops[0];
        while (!solid(dots, lefts[0], eave) || !solid(dots, lefts[0] + sizes[0] - 1, eave)) eave++;
        ball[0] = lefts[0] + sizes[0] / 2f;
        ball[1] = eave + 1;
        ball[2] = sizes[0] / 2f;
        for (int i = 0; i < n; i++) {
            int same = 0;
            while (sizes[same] != sizes[i]) same++;
            out[i * 4] = lefts[i] + sizes[i] / 2f;
            out[i * 4 + 1] = sizes[i] / 2f + 1;
            out[i * 4 + 2] = lefts[same] - lefts[i] + out[i * 4] - first - plate.wide() / 2f;
            out[i * 4 + 3] = tops[same] - tops[i];
        }
        return first;
    }

    /** Stage 4's two observatories on their pillars: the middle of each, the line below its deck, and half the deck's width. */
    static float[] observatories(byte[] dots) {
        float[] out = new float[8];
        int n = 0;
        for (int x = 0; x < DOTS && n < out.length; x++) for (int y = BACK + 88; y < BACK + 98; y++) {
            int wide = 0;
            while (wide < 20 && solid(dots, x + wide, y)) wide++;
            if (wide < 14 || wide > 18) continue;
            out[n] = x + wide / 2f;
            out[n + 1] = y + 1;
            out[n + 2] = wide / 2f;
            n += 4;
            x += wide;
            break;
        }
        return out;
    }

    /** Stage 4's clock, the highest thing in front that isn't a mast: its middle and its radius. */
    static float[] clock(byte[] dots) {
        for (int y = 0; ; y++) for (int x = 0; x < DOTS - 3; x++) {
            if (!solid(dots, x, y) || !solid(dots, x + 1, y) || !solid(dots, x + 2, y)) continue;
            // It gets wider down to its middle.
            int left = x, right = x;
            for (int line = y; line < y + 8; line++) {
                while (solid(dots, left - 1, line)) left--;
                while (solid(dots, right + 1, line)) right++;
            }
            float radius = (right + 1 - left) / 2f;
            return new float[] {left + radius, y + radius, radius};
        }
    }

    /**
     * Stage 3's strings of bubbles. The colours of their dots take turns. For every eight columns: the middle of the
     * nearest string, its top, its foot, and 1 if it comes near.
     */
    static FloatBuffer strings(byte[] dots) {
        FloatBuffer out = LookKit.floats(DOTS / 8 * 4);
        int first = -1, last = -1, top = HORIZON, foot = 0;
        for (int x = 0; x < DOTS; x++) {
            int high = HORIZON, low = 0;
            for (int y = 0; y < HORIZON; y++) {
                int dot = dots[y * DOTS + x];
                if (dot < 26 || dot > 29) continue;
                high = Math.min(high, y);
                low = y + 1;
            }
            if (low > 0) {
                if (first < 0) first = x;
                last = x;
                top = Math.min(top, high);
                foot = Math.max(foot, low);
            }
            if (first < 0 || x - last < 5 && x < DOTS - 1) continue;
            float middle = (first + last + 1) / 2f;
            for (int each = (int) middle / 8 - 1; each < middle / 8 + 1; each++) {
                if (Math.abs(each * 8 + 4 - middle) >= 8) continue;
                int at = (each & DOTS / 8 - 1) * 4;
                out.put(at, middle).put(at + 1, top).put(at + 2, foot).put(at + 3, 1);
            }
            first = -1;
            top = HORIZON;
            foot = 0;
        }
        return out;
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
