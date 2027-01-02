package com.openggf.game.soniccd.special;

import java.util.function.IntConsumer;

import static com.openggf.game.soniccd.special.CdStampFloor.*;

/**
 * The disc's map before choosing any colours. Art and animation scripts never
 * change. A frame holds one of twelve arrangements of the changing cells.
 */
final class CdLookMap {
    private final byte[] art, types;
    private final short[] base;
    private final int[][] hazards, fans;
    private final Cells[] steps = new Cells[4 * 3];

    CdLookMap(byte[] art, byte[] types, short[] map, int[][] hazards, int[][] fans) {
        this.art = art;
        this.types = types;
        base = map.clone();
        this.hazards = hazards;
        this.fans = fans;
    }

    /** Include the steps not on the screen yet, so nothing needs decoding on a turn. */
    void stamps(IntConsumer accept) {
        for (short entry : base) accept.accept(entry & 0xffff);
        for (var script : hazards) for (int i = 1; i < script.length; i++) accept.accept(script[i] & 0xffff);
        for (var script : fans) for (int i = 1; i < script.length; i++) accept.accept(script[i] & 0xffff);
    }

    int dot(int entry, int x, int y) {
        return stampColour(art, entry, x, y);
    }

    Cells at(int hazard, int fan) {
        int step = hazard * 3 + fan;
        if (steps[step] == null) steps[step] = new Cells(hazard, fan);
        return steps[step];
    }

    final class Cells {
        final int hazard, fan;
        private final short[] map = base.clone();

        private Cells(int hazard, int fan) {
            this.hazard = hazard;
            this.fan = fan;
            // AnimateStamps (scddisasm/src/Special Stage/Sub.asm:1240-1279). Offsets count bytes.
            for (int[] cell : hazards) map[cell[0] >> 1] = (short) cell[hazard + 1];
            for (int[] cell : fans) map[cell[0] >> 1] = (short) cell[fan + 1];
        }

        /** Only the fan and hazard scripts can change a stamp during play. */
        void changesSince(Cells previous, IntConsumer cell) {
            if (previous == null || previous.hazard != hazard) for (var e : hazards) cell.accept(e[0] >> 1);
            if (previous == null || previous.fan != fan) for (var e : fans) cell.accept(e[0] >> 1);
        }

        int entry(int col, int row) {
            if (col < 0 || col >= MAP_STAMPS || row < 0 || row >= MAP_STAMPS) return 0;
            return map[col + row * MAP_STAMPS] & 0xffff;
        }

        int type(int col, int row) { return types[entry(col, row) >> 2 & 511] & 255; }

        /** Low two bits give the quarter turn, bit two mirrors the stamp before turning. */
        int direction(int col, int row) { return entry(col, row) >>> 13; }

        /** The same spot on another stamp, keeping this cell's turn and reflection. */
        int colourFrom(int stamp, int x, int y) {
            return dot((entry(x >> 5, y >> 5) & 0xe000) | stamp << 2, x, y);
        }

        int colourAt(int x, int y) { return dot(entry(x >> 5, y >> 5), x, y); }
    }
}
