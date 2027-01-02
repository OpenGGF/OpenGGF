package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

import static com.openggf.game.soniccd.special.CdSkyPlace.*;

/** Stage 7's round towers and its pyramid: where each stands, and how brightly its windows shine on which lines. */
final class CdTowers {
    static final int MOST = 8;
    /** A line on which there is nothing but walls. Below it the haze begins. */
    private static final int WALLS = 80;
    /** The walls' own colour in the shade. */
    private static final int SHADE = 30;

    /** The pyramid's middle, half the width of its top, and the line of that. */
    final float[] pyramid = new float[3];
    /** A row for each tower, and in it for each line: the tower's middle, half its width, the line of its roof, and the light of its windows. */
    final FloatBuffer towers = LookKit.floats(HORIZON * MOST * 4);

    CdTowers(byte[] dots) {
        int n = 0;
        for (int x = 0; x < DOTS; x++) {
            int left = x;
            while (x < DOTS && at(dots, x, WALLS) % 16 != 0) x++;
            if (x == left) continue;
            float middle = (left + x) / 2f;
            int top = WALLS;
            if (x - left > DOTS / 8) {
                while (at(dots, (int) middle, top - 1) % 16 != 0) top--;
                int half = 0;
                while (at(dots, (int) middle + half, top + 4) % 16 != 0) half++;
                pyramid[0] = middle;
                pyramid[1] = half;
                pyramid[2] = top;
            } else if (n < MOST) {
                while (at(dots, left, top - 1) % 16 != 0 && at(dots, x - 1, top - 1) % 16 != 0) top--;
                for (int y = 0; y < HORIZON; y++) {
                    towers.put(middle).put((x - left) / 2f).put(top).put(y > top + 1 && y < WALLS + 16 ? windows(dots, left, x, y) : 0);
                }
                n++;
            }
        }
        towers.rewind();
    }

    /** How bright the windows of a line are. They are in the shade just above it or just below. */
    private static float windows(byte[] dots, int left, int right, int y) {
        float sum = 0;
        int all = 0;
        for (int x = left; x < right; x++) {
            if (at(dots, x, y - 2) != SHADE && at(dots, x, y + 2) != SHADE) continue;
            int dot = at(dots, x, y);
            sum += dot == 17 || dot == 18 ? 1 : dot >= 25 && dot <= 27 ? (29 - dot) / 5f : 0;
            all++;
        }
        return all > 0 && sum / all > 0.2f ? sum / all : 0;
    }

    private static int at(byte[] dots, int x, int y) { return dots[y * DOTS + x]; }
}
