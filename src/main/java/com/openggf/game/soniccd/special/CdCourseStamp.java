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
        int stamp = course.map.entry(x, y) >> 2 & 511;
        type = course.map.type(x, y);
        band = has(2) || has(3);
        if (inks == 1) {
            Arrays.fill(relief, (byte) WATER);
        } else if (part.machine()) {
            Arrays.fill(relief, (byte) METAL);
        } else if (part == Part.WORKS) {
            works(stamp);
        } else if (part == Part.STONE || part == Part.HALF_GRATE && course.ground == Ground.DECK
                || course.ground == Ground.PLATFORM && (part == Part.SHEET || part == Part.TRUSS || part == Part.GIRDER)) {
            switch (course.ground) {
                case CONCRETE -> concrete();
                case GRAVEL -> gravel(stamp);
                case LAWN, SANDSTONE -> lawn(course.ground == Ground.SANDSTONE);
                case DECK -> deck(stamp);
                case GRANITE -> granite(course.map, x, y, stamp);
                case PLATFORM -> platform(course.map, x, y, stamp);
            }
        } else if (part == Part.NOTCH || part == Part.RAM || part == Part.CLAMP || part == Part.VENT
                || part == Part.PAIR || part == Part.FLUTE && course.ground == Ground.DECK) {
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

    // Cable runs are engraved into the deck. The same grey fills the
    // shadow of a railing and the hairline in a circuit diagram.
    private void deck(int stamp) {
        boolean engraved = stamp >= 9 && stamp <= 17 || stamp >= 32 && stamp <= 35
                || stamp == 42 || stamp == 43 || stamp == 50 || stamp == 51;
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (type == 3 && stamp >= 86) {
                // Beyond the bumpers the city lights run in long strips
                // across black water. Preserve all four inks separately.
                relief[i] = WATER;
                if (c != 8) paint[i] = switch (c) {
                    case 4 -> YELLOW;
                    case 9 -> GROOVE;
                    case 10 -> SHADOW;
                    default -> WHITE;
                };
            } else if (c == 0 || band && c == 8 && solid(i)) relief[i] = WATER;
            else if (engraved && c == 6) paint[i] = GROOVE;
            else if (stamp == 39) paint[i] = SHADOW;
            else mark(i, false, true, !band);
        }
    }

    // On the granite a speck of dark stone and a shadow are the same
    // ink. The fully lit stamp has the same specks in the same places.
    private void granite(CdLookMap.Cells map, int x, int y, int stamp) {
        boolean paving = stamp >= 10 && stamp <= 15 || stamp >= 40 && stamp <= 59;
        boolean shaded = stamp >= 3 && stamp <= 9 || stamp == 30 || stamp >= 56 && stamp <= 59;
        // A 16-dot block is one colour through the bevel, even where only
        // a corner remains. On a green block only the four pins are gold.
        byte[] blocks = new byte[4];
        if (paving) for (int i = 0; i < AREA; i++) {
            int block = block(i);
            if (dots[i] == 3 || dots[i] == 2 && (type == 0 || solid(i))) blocks[block] |= YELLOW;
            if (dots[i] == 3 || dots[i] == 8) blocks[block] |= SHADOW;
        }
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (stamp >= 60 && stamp <= 82 && (c == 0 || c == 8 || c == 14)) {
                relief[i] = WATER;
            } else if (paving && (c == 2 || c == 3 || c >= 8 && c <= 11)) {
                relief[i] = HIGH | ROUGH;
                paint[i] = blocks[block(i)];
            } else if (c == 1) {
                paint[i] = WHITE;
            } else if (stamp == 30 && c == 15 && map.colourFrom(29, x * 32 + i % 32, y * 32 + i / 32) == 1) {
                paint[i] = WHITE | SHADOW;
            } else if (shaded && c >= 5 && c <= 7) {
                int sun = map.colourFrom(8, x * 32 + i % 32, y * 32 + i / 32);
                if (sun == 15 || sun < c) paint[i] = SHADOW;
            }
        }
    }

    private static int block(int i) { return i / (32 * 16) * 2 + i % 32 / 16; }

    // As on the sixth course, match the unshaded stamp before reading the ink.
    // The shadow turns red into black, white into the palest chip of granite,
    // and the white grid into exactly the colour of the road.
    private void platform(CdLookMap.Cells map, int x, int y, int stamp) {
        int source = switch (stamp) {
            case 4, 5, 6, 7, 8, 9 -> 3;
            case 11, 12 -> 10;
            case 33, 98, 100 -> 31;
            case 99, 101 -> 32;
            case 39, 41 -> stamp - 1;
            case 77, 78, 79, 80, 81 -> stamp - 9;
            case 89 -> 68;
            default -> stamp;
        };
        boolean bank = switch (stamp) {
            case 51, 54, 55, 60, 62, 87, 97 -> true;
            default -> false;
        };
        boolean racing = source >= 68 && source <= 76;
        boolean rail = band && stamp != 45 && stamp != 46;
        boolean curve = stamp >= 63 && stamp <= 67 || stamp == 58;
        for (int i = 0; i < AREA; i++) {
            int ink = dots[i];
            int c = source == stamp ? ink : map.colourFrom(source, x * 32 + i % 32, y * 32 + i / 32);
            if (c != ink) paint[i] = SHADOW;
            if (rail && (c == 2 || c == 3 || c == 15 || curve && (c == 8 || c == 1)
                    || c == 8 && beside(i, 15, 15))) {
                relief[i] = HIGH;
                if (c == 15) paint[i] |= YELLOW; // blue studs in the yellow rail
            } else if (type == 3 || stamp == 96 || bank && wet(i)) {
                relief[i] = WATER;
                if (c == 8 || c == 5) paint[i] = SHADOW;
            } else if (c >= 10 && c <= 12 || c == 8 && beside(i, 10, 12)) {
                relief[i] = HIGH | ROUGH;
            } else if (racing && c == 13 && beside(i, 8, 8) && beside(i, 1, 1)) {
                // The hairline between the grass and the white enamel.
                relief[i] = HIGH;
            } else if (racing && (c == 1 || c == 4)) {
                relief[i] = HIGH;
                paint[i] |= c == 1 ? WHITE : GROOVE;
            } else if (!band && c == 1) paint[i] |= WHITE;
            else if (c == 2) paint[i] |= YELLOW;
        }
    }

    // At a cut corner, only the submerged part of each two-dot cross
    // belongs to the water. Ignore the black hairline under the rail.
    private boolean wet(int i) {
        int c = dots[i];
        if (c == 0 || c == 8 && solid(i)) return true;
        int x = i % 32, y = i / 32;
        return (c == 1 || c == 5) && (x == 15 || x == 16 || y == 15 || y == 16)
                && (beside(i, 0, 0) || beside(i, 8, 8, true));
    }

    private void works(int stamp) {
        // The brass fittings and even the gaps between adjacent cylinders
        // belong to the machine. Only at the clipped corners can the deck
        // run into the same stamp. A black pair out on the deck is a bolt.
        boolean clipped = stamp == 62 || stamp >= 71 && stamp <= 75;
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (!clipped || c >= 9 || c == 2 || c == 3 || c == 8 && (stamp >= 72 || onFrame(i))
                    || stamp == 74 && c != 7 && (c != 5 || !solid(i))) relief[i] = HIGH | ROUGH;
            else if (c == 8) paint[i] = GROOVE;
            else if (c == 6) paint[i] = SHADOW;
        }
    }

    // The isolated pins are two dots across. On the frame the dark
    // outline continues, or meets the metal, two dots away on one axis.
    private boolean onFrame(int i) {
        return i >= 64 && iron(i - 64) || i < AREA - 64 && iron(i + 64)
                || i % 32 >= 2 && iron(i - 2) || i % 32 < 30 && iron(i + 2);
    }

    private boolean iron(int i) {
        return dots[i] >= 8 || dots[i] == 2 || dots[i] == 3;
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

    private boolean beside(int i, int low, int high) { return beside(i, low, high, false); }

    private boolean beside(int i, int low, int high, boolean solidOnly) {
        int x = i % 32, y = i / 32;
        for (int v = Math.max(y - 2, 0); v <= Math.min(y + 2, 31); v++) {
            for (int u = Math.max(x - 2, 0); u <= Math.min(x + 2, 31); u++) {
                int c = dots[v * 32 + u];
                if (c >= low && c <= high && (!solidOnly || solid(v * 32 + u))) return true;
            }
        }
        return false;
    }
}
