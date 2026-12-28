package com.openggf.game.sonic1.scroll;

import java.util.Arrays;

/** Source columns retained on the 512-pixel repeating strip drawn by S1's background routines. */
final class Sonic1BackgroundColumns {
    static final int PERIOD = 512;
    static final int BLOCK = 16;
    static final int UNDRAWN = Integer.MIN_VALUE;
    private static final int RIGHT_EDGE = 320;

    private final int[] source = new int[PERIOD / BLOCK];
    private int nextBoundaryParity;

    void initialize(int scrollX) {
        Arrays.fill(source, UNDRAWN);
        for (int x = -BLOCK; x <= RIGHT_EDGE; x += BLOCK) {
            write(scrollX + x);
        }
        // The first DeformLayers call precedes the full draw. With zero
        // displacement, a matching BGScroll_Block2/3 parity requests the
        // right column, which the full draw already includes.
        nextBoundaryParity = (scrollX & BLOCK) ^ BLOCK;
    }

    boolean advance(int previousX, int scrollX) {
        // BGScroll_Block2 and BGScroll_Block3
        // (docs/s1disasm/_inc/DeformLayers (REV01).asm:834-880).
        int crossed = Math.floorDiv(scrollX, BLOCK) - Math.floorDiv(previousX, BLOCK);
        if (Math.abs(crossed) <= 1) {
            if ((scrollX & BLOCK) != nextBoundaryParity) return false;
            nextBoundaryParity ^= BLOCK;
            return write(scrollX + (scrollX < previousX ? -BLOCK : RIGHT_EDGE));
        }

        // A camera snap can skip several entering columns. Keep the last strip's
        // worth of writes in travel order, including the earlier hills sampled
        // by the water shear beyond the visible window.
        int step = crossed > 0 ? BLOCK : -BLOCK;
        int edge = scrollX + (crossed > 0 ? RIGHT_EDGE : -BLOCK);
        int count = Math.min(Math.abs(crossed), source.length);
        boolean changed = false;
        for (int i = count - 1; i >= 0; i--) {
            changed |= write(edge - i * step);
        }
        nextBoundaryParity = (scrollX & BLOCK) ^ BLOCK;
        return changed;
    }

    int sourceX(int pixelX) {
        int offset = Math.floorMod(pixelX, PERIOD);
        int column = source[offset / BLOCK];
        return column == UNDRAWN ? UNDRAWN : column + offset % BLOCK;
    }

    private boolean write(int x) {
        int position = Math.floorDiv(x, BLOCK);
        int cell = Math.floorMod(position, source.length);
        int column = position * BLOCK;
        boolean changed = source[cell] != column;
        source[cell] = column;
        return changed;
    }

    State capture() {
        return new State(source.clone(), nextBoundaryParity);
    }

    void restore(State state) {
        System.arraycopy(state.source(), 0, source, 0, source.length);
        nextBoundaryParity = state.nextBoundaryParity();
    }

    record State(int[] source, int nextBoundaryParity) {
        @Override
        public boolean equals(Object obj) {
            return obj instanceof State other && nextBoundaryParity == other.nextBoundaryParity
                    && Arrays.equals(source, other.source);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(source) + nextBoundaryParity;
        }
    }
}
