package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

/** Stage 6's castle stands on a grid. The disc puts it together out of a few blocks, and cd/castle.frag builds each of them as what it is. */
final class CdCastle {
    /** A block's side in dots, how many there are across, its first line, and how many lie on top of one another. */
    static final int SIDE = 8, WIDE = 64, TOP = 80, HIGH = 6;

    /** In the order of cd/castle.frag. */
    private enum Block { NONE, HEDGE, DOME, LANTERN, SHAFT, SLABS, TOWER, RAIL, ARCADE, PIER, BATTLEMENT, WALL, GATE, PYLON, PYLON_END }

    private CdCastle() { }

    /** Which block stands where, row by row. */
    static FloatBuffer blocks(byte[] dots) {
        FloatBuffer out = LookKit.floats(WIDE * HIGH * 4);
        for (int i = 0; i < WIDE * HIGH; i++) out.put(block(dots, i % WIDE * SIDE, TOP + i / WIDE * SIDE).ordinal()).put(0).put(0).put(0);
        return out.flip();
    }

    private static Block block(byte[] dots, int left, int top) {
        int empty = 0, green = 0, white = 0, black = 0, above = 0;
        for (int i = 0; i < SIDE * SIDE; i++) {
            int n = at(dots, left + i % SIDE, top + i / SIDE);
            if (n % 16 == 0) empty++;
            if (empty == i + 1) above = empty / SIDE;
            if (n == 18 || n >= 25 && n <= 27) green++;
            if (n == 17) white++;
            if (n == 24) black++;
        }
        if (empty == SIDE * SIDE) return Block.NONE;
        if (green > SIDE) return Block.HEDGE;
        // How much air there is above it, and how much one sees through it.
        if (above > 0) return above == 1 ? Block.DOME : above == 3 ? Block.SLABS : Block.RAIL;
        if (empty == 24) return at(dots, left, top + 3) == 0 ? Block.PIER : Block.ARCADE;
        if (empty == 8) return Block.LANTERN;
        if (empty + green > 0) return Block.BATTLEMENT;
        if (white > SIDE) return Block.SHAFT;
        // And how many dark openings.
        if (black != 4) return black < 4 ? Block.WALL : Block.GATE;
        return at(dots, left + 7, top + 7) == 24 ? Block.PYLON : at(dots, left, top + 7) == 24 ? Block.PYLON_END : Block.TOWER;
    }

    private static int at(byte[] dots, int x, int y) { return dots[y * CdSkyPlace.DOTS + x]; }
}
