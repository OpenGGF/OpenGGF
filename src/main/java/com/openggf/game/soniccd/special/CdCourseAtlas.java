package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.level.Palette;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.soniccd.special.CdCourse.Part;
import static com.openggf.game.soniccd.special.CdStampFloor.*;

/**
 * A square centred on each intersection of four stamps. The inner 32 dots belong to
 * this square. The outer 16 on each side let a curve run across a join in the map.
 * A stamp's relief and its paint are usually shared with different neighbours.
 * Pack the two independently. Only the small atlas and the reduced map reach play.
 */
final class CdCourseAtlas {
    static final int COLUMNS = 32;
    private static final int AREA = STAMP_EDGE * STAMP_EDGE;
    // Each group of four bits becomes four signed distances in cd/edges.frag.
    private static final int HIGH = 1, WATER = 2, ROUGH = 4, METAL = 8;
    private static final int WHITE = 1, YELLOW = 2, GROOVE = 4, SHADOW = 8;
    private final List<byte[]> masks = new ArrayList<>();
    private final Map<ByteBuffer, Integer> numbers = new HashMap<>();
    private final List<Long> corners = new ArrayList<>();
    private final Map<Long, Integer> tiles = new HashMap<>();
    private final float[][] light = new float[16][3];
    private final CdCourse course;

    // Upper half locates the two outline tiles, lower half the fitting, its turn and the stamp type.
    final byte[] grid = new byte[MAP_STAMPS * MAP_STAMPS * 8];
    final Shore shore = new Shore();
    // One texel per 4x4 square. RGB averages light, A says how much is water or rough ground.
    static final int FAR = MAP_PIXELS / 4;
    final byte[] distant = new byte[FAR * FAR * 4];

    CdCourseAtlas(CdCourse course, short[] colours) {
        this.course = course;
        var colour = new Palette.Color();
        for (int i = 0; i < 16; i++) {
            colour.fromSegaFormat(colours[i]);
            light[i][0] = colour.rFloat() * colour.rFloat();
            light[i][1] = colour.gFloat() * colour.gFloat();
            light[i][2] = colour.bFloat() * colour.bFloat();
        }
        Stamp[] stamps = new Stamp[1 << 14];
        int[] relief = new int[MAP_STAMPS * MAP_STAMPS], paint = new int[relief.length];
        for (int y = 0; y < MAP_STAMPS; y++) for (int x = 0; x < MAP_STAMPS; x++) {
            var cell = course.at(x, y);
            int i = y * MAP_STAMPS + x, raw = course.map.entry(x, y) >> 2;
            Stamp s = stamps[raw];
            if (s == null) stamps[raw] = s = stamp(x, y, cell.part());
            relief[i] = s.relief;
            shore.at[i] = masks.get(s.relief);
            paint[i] = s.paint;
            int at = grid.length / 2 + i * 4;
            grid[at] = (byte) cell.part().ordinal();
            grid[at + 1] = (byte) cell.turn();
            grid[at + 2] = (byte) course.map.type(x, y);
            for (int line = 0; line < 8; line++) {
                System.arraycopy(s.colours, line * 32, distant, ((y * 8 + line) * FAR + x * 8) * 4, 32);
            }
        }
        for (int y = 0; y < MAP_STAMPS; y++) for (int x = 0; x < MAP_STAMPS; x++) {
            int i = (y * MAP_STAMPS + x) * 4;
            locate(i, relief, x, y);
            locate(i + 2, paint, x, y);
        }
    }

    /** Keep the small relief masks for the one point the CPU needs, under
     * Sonic. Read the same shoreline as the shader, including diagonal cuts. */
    static final class Shore {
        private final byte[][] at = new byte[MAP_STAMPS * MAP_STAMPS][];

        double sunk(CdLookFrame.Eye eye) {
            double height = (eye.z() - CdSpecialStageSonic.GROUND_Z) / 8;
            int x = (int) eye.x(), y = (int) eye.y();
            if (height >= 16 || !wet(x, y)) return 0;
            // Down the nine-dot quay, tapering the offset on the way into a jump.
            double best = 9.5 * 9.5;
            for (int v = y - 9; v <= y + 9; v++) for (int u = x - 9; u <= x + 9; u++) {
                if (wet(u, v)) continue;
                double dx = u + 0.5 - eye.x(), dy = v + 0.5 - eye.y();
                best = Math.min(best, dx * dx + dy * dy);
            }
            double t = (Math.sqrt(best) - 0.5) / 9;
            return 10 * t * t * (3 - 2 * t) * (1 - Math.max(0, height) / 16);
        }

        private boolean wet(int x, int y) {
            if (x < 0 || y < 0 || x >= MAP_PIXELS || y >= MAP_PIXELS) return false;
            byte[] tile = at[(y >> 5) * MAP_STAMPS + (x >> 5)];
            return (tile[(y & 31) * STAMP_EDGE + (x & 31)] & WATER) != 0;
        }
    }

    private int mask(byte[] dots) {
        return numbers.computeIfAbsent(ByteBuffer.wrap(dots), ignored -> {
            masks.add(dots);
            return masks.size() - 1;
        });
    }

    private void locate(int i, int[] map, int x, int y) {
        int a = Math.max(y - 1, 0) * MAP_STAMPS, b = y * MAP_STAMPS, left = Math.max(x - 1, 0);
        long key = map[a + left] | (long) map[a + x] << 16 | (long) map[b + left] << 32 | (long) map[b + x] << 48;
        int tile = tiles.computeIfAbsent(key, k -> {
            corners.add(k);
            return corners.size() - 1;
        });
        grid[i] = (byte) (tile % COLUMNS);
        grid[i + 1] = (byte) (tile / COLUMNS);
    }

    /** Four stamps per tile, only until the two passes of the distance transform have run. */
    LookImage squares() {
        int width = COLUMNS * 64, height = (corners.size() + COLUMNS - 1) / COLUMNS * 64;
        byte[] pixels = new byte[width * height];
        for (int i = 0; i < corners.size(); i++) {
            long key = corners.get(i);
            int start = (i / COLUMNS * width + i % COLUMNS) * 64;
            for (int j = 0; j < 4; j++, key >>>= 16) {
                byte[] mask = masks.get((int) key & 0xffff);
                int at = start + (j / 2 * width + j % 2) * 32;
                for (int line = 0; line < 32; line++, at += width) {
                    System.arraycopy(mask, line * 32, pixels, at, 32);
                }
            }
        }
        return new LookImage(0, width, height, 0, 0, pixels);
    }

    private record Stamp(int relief, int paint, byte[] colours) {}

    private Stamp stamp(int x, int y, Part part) {
        int type = course.map.type(x, y);
        byte[] dots = new byte[AREA], relief = new byte[AREA], paint = new byte[AREA];
        boolean band = false, field = type == 4, visible = false, bank = type == 3;
        boolean grit = course.ground == CdCourse.Ground.GRAVEL;
        for (int i = 0; i < AREA; i++) {
            int c = course.map.colourAt(x * 32 + i % 32, y * 32 + i / 32);
            dots[i] = (byte) c;
            // Blank stamps carry the water on across the open sea.
            visible |= c != 0;
            band |= c == 2 || c == 3;
            field |= c >= 13;
            bank |= c == 0 || c == 8 || c >= 9;
            grit &= c >= 5 && c <= 7;
        }
        boolean kerb = band && part == Part.STONE;
        // Here the plain grey squares are shadow, the dithered ones gravel.
        int stamp = course.map.entry(x, y) >> 2 & 511;
        grit &= type == 4 || stamp == 15 || stamp >= 42 && stamp <= 62;
        for (int i = 0; i < AREA; i++) {
            int c = dots[i];
            if (part.machine()) {
                relief[i] = METAL;
            } else if (part == Part.STONE) {
                if (course.ground == CdCourse.Ground.GRAVEL) {
                    if (grit && gravel(dots, i)) {
                        relief[i] = ROUGH;
                    } else if (c == 0 || c >= 9 || c == 8 && !band) {
                        relief[i] = WATER;
                    } else if (c == 1 && !bank) paint[i] = WHITE;
                    else if (c == 2 || c == 3) paint[i] = YELLOW;
                    else if (c == 8 || c == 7 && !bank && !grit) paint[i] = GROOVE;
                    if (c == 3 || c == 6) paint[i] |= SHADOW;
                    continue;
                }
                // A dither or sparkle belongs to the material around it. The thin
                // black and white outlines either side of a kerb are its bevel.
                boolean turf = c >= 13 || c == 8 && field && (!band || beside(dots, i, 13, 15));
                boolean pool = type == 3 && c != 5 && c != 6 || c >= 9 && c <= 12
                        || c == 8 && !kerb && beside(dots, i, 9, 12);
                if (turf) relief[i] = HIGH | ROUGH;
                else if (pool) relief[i] = WATER;
                else if (kerb && (c == 2 || c == 3)) relief[i] = HIGH;
                else if (!kerb && c == 1) paint[i] = WHITE;
                else if (c == 2 || c == 3) paint[i] = YELLOW;
                else if (!kerb && (c == 7 || c == 8)) paint[i] = GROOVE;
                if (c == 3 || c == 6) paint[i] |= SHADOW;
            }
        }
        if (!visible) Arrays.fill(relief, (byte) WATER);
        return new Stamp(mask(relief), mask(paint), reduce(part, dots, relief, paint));
    }

    // A gravel patch can begin several stamps before the centre is rough to run on.
    // Dither among the three greys traces the bed, even through a painted shadow.
    // On a solid shadow boundary only one pair per line changes colour.
    private static boolean gravel(byte[] dots, int i) {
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

    private static boolean beside(byte[] dots, int i, int low, int high) {
        int x = i % 32, y = i / 32;
        for (int v = Math.max(y - 2, 0); v <= Math.min(y + 2, 31); v++) {
            for (int u = Math.max(x - 2, 0); u <= Math.min(x + 2, 31); u++) {
                int c = dots[v * 32 + u];
                if (c >= low && c <= high) return true;
            }
        }
        return false;
    }

    /** First level of the distant picture. Average the materials' finished colours
     * before filtering, so the rail lamps, open grates and bevels survive a long view. */
    private byte[] reduce(Part part, byte[] dots, byte[] relief, byte[] paint) {
        byte[] result = new byte[8 * 8 * 4];
        float[] sum = new float[result.length];
        for (int i = 0; i < AREA; i++) {
            int k = (i / 128 * 8 + i % 32 / 4) * 4, c = dots[i];
            boolean natural = (relief[i] & (WATER | ROUGH)) != 0;
            float scale = 1;
            if (natural) {
                // Preserve the amount of water through all the mip levels. Rough ground
                // uses the bottom 15 values, below a single dot of water (16).
                sum[k + 3] += relief[i] == WATER ? 1 : 1f / 17;
                scale = relief[i] == WATER ? 0.76f : 0.92f;
                if (course.ground == CdCourse.Ground.GRAVEL && relief[i] == WATER && (c == 0 || c == 8)) c = 9;
            } else if (part == Part.STONE) {
                if ((paint[i] & WHITE) != 0) scale = 0.75f;
                else if ((paint[i] & GROOVE) != 0) scale = 0.65f;
                else if (relief[i] == HIGH || (paint[i] & YELLOW) != 0) scale = 0.86f;
                else c = (paint[i] & SHADOW) != 0 ? 6 : 5;
            } else if (part == Part.GRATE || part == Part.HALF_GRATE && c != 5) {
                c = 1;
                scale = 0.18f;
            } else if (part.machine()) {
                scale = c == course.ground.lamp ? 1.5f : c == 4 ? 0.76f : 0.58f;
            } else {
                scale = c == 8 ? 0.10f : 0.88f;
            }
            for (int j = 0; j < 3; j++) sum[k + j] += light[c][j] * scale;
        }
        for (int i = 0; i < sum.length; i++) {
            float value = sum[i] / 16;
            result[i] = (byte) Math.min(255, Math.round(255 * (i % 4 == 3 ? value : Math.sqrt(value))));
        }
        return result;
    }
}
