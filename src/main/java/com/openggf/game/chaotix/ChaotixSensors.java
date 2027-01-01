package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

/** The retail foreground probes. The two paths have separate 1 KiB shape banks. */
final class ChaotixSensors {
    enum Side {
        FLOOR(0, 1), LEFT(-1, 0), CEILING(0, -1), RIGHT(1, 0);
        private static final Side[] SIDES = values();

        final int dx, dy, angle, miss;

        Side(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
            angle = ordinal() * 64;
            miss = dx + dy > 0 ? -128 : 127;
        }

        // ObjPlayer_GroundCollision treats exactly $20 as a floor.
        static Side forAngle(int angle) {
            return angle == 0x20 ? FLOOR : SIDES[((angle + 0x20) & 255) >>> 6];
        }
    }

    record Hit(int correction, int angle, int surface) {}
    private record Sample(int depth, int angle, int surface, boolean inverted) {}

    private static final int OBSTRUCTION = 8;
    private static final int SUPPORT = 0x7A;
    private final ChaotixMap map;
    private final RomByteReader profiles;
    private final int[] surfaces;

    ChaotixSensors(RomByteReader rom, ChaotixMap map, ChaotixMap.Stage stage) {
        this.map = map;
        profiles = rom.window(0x22C000, 0x2100);
        // sub_8F565E maps the third solidity value to an attraction-specific
        // surface. For example a rail has type 5 on Isolated Island.
        surfaces = new int[] {0, 1, rom.readU8(0x75696 + stage.attraction()), 3};
    }

    void rails(boolean active) {
        surfaces[2] = active ? 5 : 0;
    }

    boolean blocksThrow(int x, int y, boolean alternate) {
        return surfaces[(map.descriptor(x, y) >>> (alternate ? 12 : 14)) & 3] >= 3;
    }

    // sub_8F5384 (main.asm:115717-115775). Shapes $F0 and above invert an
    // axis for collision only. A quadrant-aligned surface takes the probe's angle.
    private Sample sample(int x, int y, boolean alternate, Side side, int mask) {
        int word = map.descriptor(x, y);
        int surface = surfaces[(word >>> (alternate ? 12 : 14)) & 3];
        if ((mask & (1 << surface)) == 0) return null;
        int shape = map.shape(word, alternate);
        if (shape >= 0xF0) word ^= (shape & 1) == 0 ? 0x400 : 0x800;
        boolean h = (word & 0x400) != 0;
        boolean v = (word & 0x800) != 0;
        boolean vertical = side.dy != 0;
        int offset = vertical ? 0x1000 + ((x & 15) ^ (h ? 15 : 0)) : (y & 15) ^ (v ? 15 : 0);
        int angle = profiles.readU8(0x2000 + shape);
        if (h) angle = -angle;
        if (v) angle = 128 - angle;
        if ((angle & 63) == 0) angle = side.angle;
        return new Sample(profiles.readU8(shape * 16 + offset), angle & 255, surface, vertical ? v : h);
    }

    // GetBlockDistY, sub_88ED46, sub_88EE1A, GetBlockDistX (main.asm:28408-28851).
    // An empty profile looks ahead. A fully occupied one looks behind,
    // where only a solid wall can extend the contact.
    Hit sense(int x, int y, boolean alternate, Side side, boolean support) {
        int mask = support ? SUPPORT : OBSTRUCTION;
        int pos = (side.dx == 0 ? y : x) & 15;
        boolean forward = side.miss < 0;
        Sample here = sample(x, y, alternate, side, mask);
        if (here == null || here.depth == 16) {
            Sample next = sample(x + side.dx * 16, y + side.dy * 16, alternate, side, mask);
            if (next == null || next.depth == 16) return new Hit(side.miss, side.angle, 0);
            if (next.inverted == forward) return new Hit(forward ? pos - 15 : pos, side.angle, next.surface);
            if (forward && pos < next.depth) return new Hit(side.miss, side.angle, 0);
            return new Hit(forward ? pos - next.depth - 15 : pos + next.depth, next.angle, next.surface);
        }
        if (here.depth != 0 && here.inverted != forward) {
            return new Hit(forward ? pos - here.depth + 1 : pos + here.depth - 16, here.angle, here.surface);
        }
        Sample prior = sample(x - side.dx * 16, y - side.dy * 16, alternate, side, OBSTRUCTION);
        if (prior != null && prior.depth != 16) {
            return new Hit(forward ? Math.min(16, pos + 17 - prior.depth) : -16, prior.angle, prior.surface);
        }
        return new Hit(forward ? pos + 1 : pos - 16, here.depth == 0 ? here.angle : side.angle, here.surface);
    }

    Hit support(int x, int y, int w, int h, boolean alternate, Side side) {
        int dx = side.dx * w, dy = side.dy * h;
        int acrossX = side.dy * w, acrossY = -side.dx * h;
        boolean allowTop = side == Side.FLOOR || side == Side.CEILING;
        Hit a = sense(x + dx + acrossX, y + dy + acrossY, alternate, side, allowTop);
        Hit b = sense(x + dx - acrossX, y + dy - acrossY, alternate, side, allowTop);
        if (a.correction == b.correction) return new Hit(a.correction, side.angle, b.surface);
        return (a.correction > b.correction) == (side.miss < 0) ? a : b;
    }
}
