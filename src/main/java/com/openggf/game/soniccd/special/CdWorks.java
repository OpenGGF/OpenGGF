package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

import static com.openggf.game.soniccd.special.CdSkyPlace.*;

/** Stage 7's tanks at the horizon. Each has a lamp or another dot that only its kind has. That tells where it stands, and here is how we build one. */
final class CdWorks {
    /** The data has as many columns. Its first row says what stands where, and then come two rows for each kind. */
    static final int WIDE = 16, HIGH = 15;
    /** The first of the lines that they stand on. */
    private static final int TOP = 112;
    /** What a piece is made of, and its shape: upright and round, lying and round, a dome, flat, or a tower of struts. As in cd/works.frag. */
    private static final int STEEL = 0, BRASS = 1, ENAMEL = 2, DARK = 3, PALE = 4, RED = 5, CYAN = 6, GLASS = 7, UPRIGHT = 0, LYING = 1, DOME = 2, FLAT = 3, STRUTS = 4;

    private enum Kind { DRUM, TANK, SILO, CASK, FOOT, HALL, PUMPS }

    /** From back to front: the middle, half the width, the first and the last line, what it is made of, and its shape. */
    private static final float[][] DRUM = {
            {0, 7.9f, 12.6f, 16, DARK, UPRIGHT}, {0, 7.6f, 0.2f, 12.8f, BRASS, UPRIGHT}, {0, 7.9f, 0, 0.9f, BRASS, UPRIGHT}, {0, 7.9f, 12, 12.9f, BRASS, UPRIGHT},
            {0, 7.75f, 6.9f, 8.1f, DARK, UPRIGHT}, {-5.5f, 0.55f, 7, 8, CYAN, FLAT}, {5.5f, 0.55f, 7, 8, CYAN, FLAT}},
            TANK = {{0, 14, 10, 14, STEEL, LYING}, {-9, 0.4f, 9.8f, 14.2f, STEEL, LYING}, {-3, 0.4f, 9.8f, 14.2f, STEEL, LYING}, {3, 0.4f, 9.8f, 14.2f, STEEL, LYING}, {9, 0.4f, 9.8f, 14.2f, STEEL, LYING},
                    {-6, 0.5f, 13.6f, 16, STEEL, UPRIGHT}, {0, 0.5f, 13.6f, 16, STEEL, UPRIGHT}, {6, 0.5f, 13.6f, 16, STEEL, UPRIGHT}, {-8.5f, 0.5f, 11, 12, GLASS, FLAT}, {8.5f, 0.5f, 11, 12, GLASS, FLAT},
                    {-18.8f, 1.1f, 10, 11, STEEL, LYING}, {18.8f, 1.1f, 10, 11, STEEL, LYING}, {-16, 1.9f, 8.1f, 16, STEEL, UPRIGHT}, {16, 1.9f, 8.1f, 16, STEEL, UPRIGHT}, {-16, 2.3f, 14.8f, 16, STEEL, UPRIGHT}, {16, 2.3f, 14.8f, 16, STEEL, UPRIGHT}},
            SILO = {{0, 3.9f, 14.1f, 16, STEEL, UPRIGHT}, {0, 2.6f, 8.5f, 14.2f, STEEL, UPRIGHT}, {0, 2.8f, 8, 8.9f, DARK, UPRIGHT}, {0, 2.9f, 5.8f, 8.1f, PALE, DOME}, {0, 0.45f, 10, 11.8f, DARK, FLAT}, {0, 0.5f, 13, 14, RED, FLAT}},
            FOOT = {{0, 3.8f, 9, 16, STEEL, UPRIGHT}, {0, 4, 14.8f, 16, STEEL, UPRIGHT}, {-2, 0.5f, 9.4f, 12, DARK, FLAT}, {2, 0.5f, 9.4f, 12, DARK, FLAT}, {0, 3.4f, 8, 9.3f, DARK, UPRIGHT},
                    {-2.9f, 0.5f, 8.9f, 9.8f, PALE, FLAT}, {2.9f, 0.5f, 8.9f, 9.8f, PALE, FLAT}, {0, 1, 9.8f, 10.7f, PALE, FLAT}},
            CASK = {{0, 3.8f, 9, 16, STEEL, UPRIGHT}, {0, 4, 14.8f, 16, STEEL, UPRIGHT}, {-2, 0.5f, 9.4f, 12, DARK, FLAT}, {2, 0.5f, 9.4f, 12, DARK, FLAT}, {0, 3.4f, 8, 9.3f, DARK, UPRIGHT},
                    {-2.9f, 0.5f, 8.9f, 9.8f, PALE, FLAT}, {2.9f, 0.5f, 8.9f, 9.8f, PALE, FLAT}, {0, 1, 9.8f, 10.7f, PALE, FLAT},
                    {0, 3.7f, 0.2f, 7.9f, BRASS, UPRIGHT}, {0, 3.9f, 0, 0.8f, BRASS, UPRIGHT}, {0, 3.9f, 7.3f, 8.1f, BRASS, UPRIGHT}, {0, 3.8f, 2.9f, 4.1f, DARK, UPRIGHT}},
            HALL = {{0, 16, 12, 16, DARK, FLAT}, {0, 7.6f, 2.3f, 9.4f, ENAMEL, DOME}, {0, 16, 8.6f, 12.8f, BRASS, FLAT}, {0, 8.2f, 8.2f, 9.1f, STEEL, FLAT}, {-7.9f, 0.4f, 3, 12, STEEL, UPRIGHT}, {7.9f, 0.4f, 3, 12, STEEL, UPRIGHT},
                    {-3.5f, 1, 10.4f, 12.8f, DARK, FLAT}, {3.5f, 1, 10.4f, 12.8f, DARK, FLAT}, {-15, 0.8f, 8, 8.9f, PALE, FLAT}, {-9.5f, 0.8f, 8, 8.9f, PALE, FLAT}, {9.5f, 0.8f, 8, 8.9f, PALE, FLAT}, {15, 0.8f, 8, 8.9f, PALE, FLAT},
                    {-11, 1, 13, 13.8f, PALE, FLAT}, {11, 1, 13, 13.8f, PALE, FLAT}, {0, 7.8f, 14.1f, 14.9f, PALE, FLAT}},
            PUMPS = {{-7, 0.95f, 12.5f, 16, STEEL, UPRIGHT}, {-7, 1, 12, 13, PALE, DOME}, {-4, 0.95f, 12.5f, 16, STEEL, UPRIGHT}, {-4, 1, 12, 13, PALE, DOME}, {4.5f, 0.35f, 4, 13, STEEL, UPRIGHT}, {15.5f, 5.8f, 9.6f, 15, STEEL, DOME},
                    {15.5f, 6.4f, 14.7f, 16, STEEL, UPRIGHT}, {7.6f, 1.6f, 10, 13, STEEL, UPRIGHT}, {6, 3, 12.6f, 16, STEEL, UPRIGHT}, {0, 2, 2, 16, STEEL, STRUTS}};
    private static final float[][][] PIECES = {DRUM, TANK, SILO, CASK, FOOT, HALL, PUMPS};

    private CdWorks() { }

    static FloatBuffer parts(byte[] dots) {
        FloatBuffer out = LookKit.floats(WIDE * HIGH * 4);
        int n = 0;
        for (int x = 1; x < DOTS - 18 && n < WIDE; x++) {
            float[] its = null;
            if (at(dots, x, 7) == 35 && at(dots, x + 11, 7) == 35) its = part(Kind.DRUM, x + 6, 8, 8);
            if (at(dots, x, 11) == 31 && at(dots, x + 17, 11) == 31) its = part(Kind.TANK, x + 9, 20, 20);
            if (at(dots, x, 13) == 20) its = part(Kind.SILO, x + 0.5f, 4, 4);
            if (at(dots, x, 8) == 30 && at(dots, x + 1, 8) == 30) its = part(at(dots, x, 2) % 16 == 0 ? Kind.FOOT : Kind.CASK, x + 1, 4, 4);
            if (at(dots, x, 5) == 17 && at(dots, x + 1, 5) == 17) its = part(Kind.HALL, x + 1, 16, 16);
            if (at(dots, x, 2) % 16 != 0 && at(dots, x + 3, 2) % 16 != 0 && at(dots, x - 1, 2) % 16 == 0 && at(dots, x + 1, 2) % 16 == 0) its = part(Kind.PUMPS, x + 2, 8, 22);
            if (its != null) for (int i = 0; i < 4; i++) out.put(n * 4 + i, its[i]);
            if (its != null) n++;
        }
        for (int kind = 0; kind < PIECES.length; kind++) for (int i = 0; i < PIECES[kind].length; i++) {
            float[] its = PIECES[kind][i];
            int row = (1 + 2 * kind) * WIDE * 4 + i * 4;
            for (int k = 0; k < 4; k++) out.put(row + k, its[k]);
            out.put(row + WIDE * 4, its[4]).put(row + WIDE * 4 + 1, its[5]).put(row + WIDE * 4 + 2, 1);
        }
        return out;
    }

    /** Its middle, its kind counted from 1, and how far it reaches to the left and to the right. */
    private static float[] part(Kind kind, float middle, float left, float right) { return new float[] {middle, kind.ordinal() + 1, left, right}; }

    private static int at(byte[] dots, int x, int line) { return dots[(TOP + line) * DOTS + x]; }
}
