package com.openggf.tools.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.level.ChunkDesc;

/** April prototype sensor queries. A positive floor result removes whole pixels from Y. */
record CrackersTerrain(CrackersStage.Layer map, RomByteReader profiles) {
    enum Side {
        FLOOR(0, 1), LEFT(-1, 0), CEILING(0, -1), RIGHT(1, 0);

        private static final Side[] QUADRANTS = values();
        final int dx, dy, angle, miss;

        Side(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
            angle = ordinal() * 64;
            miss = dx + dy > 0 ? -128 : 127;
        }

        static Side forAngle(int angle) {
            return QUADRANTS[((angle + 0x20) & 0xFF) >> 6];
        }
    }

    record Contact(int correction, int angle) {
        boolean touching(Side side) {
            return side.miss < 0 ? correction >= 0 : correction < 0;
        }
    }

    private record Sample(int depth, int angle, boolean inverted) {}

    // sub_1BF6 adds the unsigned block column to the row base. A
    // coordinate past the right edge can still resolve within the next
    // row. Stop only when the resulting index leaves the decoded layout.
    private ChunkDesc cell(int x, int y) {
        int index = ((y & 0xFFFF) >> 7) * map.stride() + ((x & 0xFFFF) >> 7);
        if (index >= map.layout().length) return null;
        var block = map.blocks()[Byte.toUnsignedInt(map.layout()[index])];
        return block.getChunkDesc((x >> 4) & 7, (y >> 4) & 7);
    }

    // sub_1B3E. The first bank uses the upper mode bits. The
    // vertical array is labelled CollisionArrayRota in this disassembly.
    private Sample sample(int x, int y, boolean secondBank, Side side, boolean allowTop) {
        var desc = cell(x, y);
        if (desc == null) return null;
        var mode = secondBank ? desc.getPrimaryCollisionMode() : desc.getSecondaryCollisionMode();
        // $FAE8 is a bit set indexed by mode. Only 1 and 3 are admitted for
        // support, only 3 for a wall or ceiling obstruction.
        if (mode.getValue() != 3 && !(allowTop && mode.getValue() == 1)) {
            return null;
        }
        var chunk = map.chunks()[desc.getChunkIndex()];
        int shape = secondBank ? chunk.getSolidTileIndex() : chunk.getSolidTileAltIndex();
        int flips = CrackersStage.collisionFlips(desc, shape);
        boolean flipX = (flips & 0x400) != 0, flipY = (flips & 0x800) != 0;
        int angle = profiles.readU8(0x2000 + shape);
        if (flipX) angle = -angle & 0xFF;
        if (flipY) angle = (0x80 - angle) & 0xFF;
        boolean vertical = side.dy != 0;
        int offset = vertical ? 0x1000 + ((x & 15) ^ (flipX ? 15 : 0)) : (y & 15) ^ (flipY ? 15 : 0);
        return new Sample(profiles.readU8(shape * 16 + offset), angle == 0 ? side.angle : angle,
                vertical ? flipY : flipX);
    }

    // sub_1DA8 samples the centre of a descending ring. Any solid
    // first-bank tile with a non-empty column sends it to the tile top.
    // Only the descriptor X flip applies, even for shapes $F0 and above.
    boolean ringFloor(int x, int y) {
        var desc = cell(x, y);
        if (desc == null || desc.getSecondaryCollisionMode().getValue() == 0) return false;
        int shape = map.chunks()[desc.getChunkIndex()].getSolidTileAltIndex();
        int column = (x & 15) ^ (desc.getHFlip() ? 15 : 0);
        return profiles.readU8(0x1000 + shape * 16 + column) != 16;
    }

    // sub_BF84, sub_C048, sub_C116, sub_C1DA. Depth 16 looks ahead;
    // depth zero looks back. Preserve the ROM's asymmetric endpoint tests.
    Contact sense(int x, int y, boolean secondBank, Side side, boolean allowTop) {
        int pos = (side.dx == 0 ? y : x) & 15;
        boolean forward = side.miss < 0;
        Sample here = sample(x, y, secondBank, side, allowTop);
        if (here == null || here.depth == 16) {
            Sample next = sample(x + 16 * side.dx, y + 16 * side.dy, secondBank, side, allowTop);
            if (next == null || next.depth == 16) return new Contact(side.miss, side.angle);
            if (next.inverted == forward) return new Contact(forward ? pos - 15 : pos, side.angle);
            if (forward && pos < next.depth) return new Contact(side.miss, side.angle);
            return new Contact(forward ? pos - next.depth - 15 : pos + next.depth, next.angle);
        }
        if (here.depth != 0 && here.inverted != forward) {
            return new Contact(forward ? pos - here.depth + 1 : pos + here.depth - 16, here.angle);
        }
        Sample previous = sample(x - 16 * side.dx, y - 16 * side.dy, secondBank, side, allowTop);
        if (previous != null && previous.depth != 16) {
            int correction = forward ? Math.min(16, pos + 17 - previous.depth)
                    : Math.max(-16, pos - 32 - previous.depth);
            return new Contact(correction, previous.angle);
        }
        return new Contact(forward ? pos + 1 : pos - 16,
                here.depth != 0 ? side.angle : here.angle);
    }

    // sub_C29E compares the two corners and uses the quadrant angle on a tie.
    Contact support(int x, int y, int radiusX, int radiusY, boolean secondBank, Side side) {
        int dx = side.dx * radiusX, dy = side.dy * radiusY;
        int acrossX = side.dy * radiusX, acrossY = -side.dx * radiusY;
        Contact a = sense(x + dx + acrossX, y + dy + acrossY, secondBank, side, true);
        Contact b = sense(x + dx - acrossX, y + dy - acrossY, secondBank, side, true);
        if (a.correction == b.correction) return new Contact(a.correction, side.angle);
        return (a.correction > b.correction) == (side.miss < 0) ? a : b;
    }
}
