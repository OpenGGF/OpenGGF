package com.openggf.game.soniccd.special;

import java.util.Arrays;

import static com.openggf.game.soniccd.special.CdCourse.Ground;
import static com.openggf.game.soniccd.special.CdCourse.Part;
import static com.openggf.game.soniccd.special.CdStampFloor.STAMP_EDGE;

/**
 * The two outlines to trace through a stamp. Ink alone is ambiguous. A black
 * dot can be the dark side of a kerb, a groove in stone or deep water. Read the
 * whole stamp, including its neighbours within the art, before choosing.
 */
final class CdCourseStamp {
    static final int AREA = STAMP_EDGE * STAMP_EDGE;
    // Each group of four bits becomes four signed distances in cd/edges.frag.
    static final int HIGH = 1, WATER = 2, ROUGH = 4, METAL = 8;
    static final int WHITE = 1, YELLOW = 2, GROOVE = 4, SHADOW = 8;

    final byte[] dots = new byte[AREA], relief = new byte[AREA], paint = new byte[AREA];
    private final int type;
    private final int inks;
    private final boolean band;

    CdCourseStamp(CdCourse course, int x, int y, Part part) {
        int colours = 0;
        for (int i = 0; i < AREA; i++) {
            int c = course.map.colourAt(x * 32 + i % 32, y * 32 + i / 32);
            dots[i] = (byte) c;
            colours |= 1 << c;
        }
        inks = colours;
        type = course.map.type(x, y);
        band = has(2) || has(3);
        if (inks == 1) {
            Arrays.fill(relief, (byte) WATER);
        } else if (part.machine()) {
            Arrays.fill(relief, (byte) METAL);
        } else if (part == Part.STONE) {
            switch (course.ground) {
                case CONCRETE -> concrete();
                case GRAVEL -> gravel(course.map.entry(x, y) >> 2 & 511);
                case LAWN, SANDSTONE -> lawn(course.ground == Ground.SANDSTONE);
            }
        } else if (part == Part.NOTCH || part == Part.RAM || part == Part.CLAMP || part == Part.VENT) {
            // The darker half of a fitting lies in the same painted shadow as its slab.
            for (int i = 0; i < AREA; i++) if (dots[i] == 6 || dots[i] == 3) paint[i] = SHADOW;
        }
    }

    private boolean has(int c) { return (inks & (1 << c)) != 0; }

    private void mark(int i, boolean kerb, boolean print, boolean groove) {
        int c = dots[i];
        if (relief[i] == 0) {
            if (c == 2 || c == 3) {
                if (kerb) relief[i] = HIGH;
                else paint[i] = YELLOW;
            } else if (c == 1 && print) paint[i] = WHITE;
            else if ((c == 7 || c == 8) && groove) paint[i] = GROOVE;
        }
        if (c == 3 || c == 6) paint[i] |= SHADOW;
    }

    private void concrete() {
        boolean field = type == 4 || has(13) || has(14) || has(15);
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (c >= 13 || c == 8 && field && (!band || beside(i, 13, 15))) relief[i] = HIGH | ROUGH;
            else if (type == 3 && c != 5 && c != 6 || c >= 9 && c <= 12
                    || c == 8 && !band && beside(i, 9, 12)) relief[i] = WATER;
            mark(i, band, !band, !band);
        }
    }

    private void gravel(int stamp) {
        boolean bank = type == 3 || has(0) || (inks >> 8) != 0;
        boolean grit = (inks & ~((1 << 5) | (1 << 6) | (1 << 7))) == 0
                && (type == 4 || stamp == 15 || stamp >= 42 && stamp <= 62);
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (grit && pebbles(i)) relief[i] = ROUGH;
            else if (c == 0 || c >= 9 || c == 8 && !band) relief[i] = WATER;
            mark(i, false, !bank, c == 8 || !bank && !grit);
        }
    }

    // Black on the outside of a yellow band is the shadow on its bevel.
    // Black beside blue or around the glittering pools is the deep part.
    private void lawn(boolean checks) {
        boolean field = has(9) || has(15);
        boolean bank = type == 3 || has(0) || has(8);
        boolean offshore = type == 3 && !has(5) && !has(6);
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            // Even the islands beyond the track are cut from the lawn.
            // The little blue studs set in the fourth course's yellow line
            // share an ink with the points of light on the open water.
            if (checks && c == 13 && band) {
                relief[i] = HIGH;
                paint[i] = WHITE;
            } else if (c == 9 || c == 15 || c == 8 && field
                    && (offshore || beside(i, 9, 9) || beside(i, 15, 15))) {
                relief[i] = HIGH | ROUGH;
            } else if (c == 0 || c >= 10 && c <= 13 || c == 8 && !band && (offshore || solid(i))) {
                relief[i] = WATER;
            }
            mark(i, band, !band && !bank, !band && !bank);
        }
    }

    // Some bends have a second, single-dot line in the stone. Only
    // the solid bank contains a square of four dots of the same ink.
    private boolean solid(int i) {
        int x = i % 32, y = i / 32;
        for (int dy = -1; dy <= 1; dy += 2) {
            if (y + dy < 0 || y + dy >= 32 || dots[i + dy * 32] != dots[i]) continue;
            for (int dx = -1; dx <= 1; dx += 2) {
                if (x + dx >= 0 && x + dx < 32 && dots[i + dx] == dots[i] && dots[i + dx + dy * 32] == dots[i]) {
                    return true;
                }
            }
        }
        return false;
    }

    // A gravel patch can begin several stamps before the centre is rough to run on.
    // Dither among the three greys traces the bed, even through a painted shadow.
    // On a solid shadow boundary only one pair per line changes colour.
    private boolean pebbles(int i) {
        int x = i % 32, y = i / 32;
        int left = Math.clamp(x - 2, 0, 27), top = Math.clamp(y - 2, 0, 27);
        int changes = 0;
        for (int v = top; v < top + 5; v++) {
            for (int u = left; u < left + 5; u++) {
                int k = v * 32 + u;
                if (u > left && dots[k - 1] != dots[k]) changes++;
                if (v > top && dots[k - 32] != dots[k]) changes++;
            }
        }
        return changes >= 9;
    }

    private boolean beside(int i, int low, int high) {
        int x = i % 32, y = i / 32;
        for (int v = Math.max(y - 2, 0); v <= Math.min(y + 2, 31); v++) {
            for (int u = Math.max(x - 2, 0); u <= Math.min(x + 2, 31); u++) {
                int c = dots[v * 32 + u];
                if (c >= low && c <= high) return true;
            }
        }
        return false;
    }
}
