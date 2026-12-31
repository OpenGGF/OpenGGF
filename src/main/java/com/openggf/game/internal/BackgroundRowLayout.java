package com.openggf.game.internal;

/** Render-only layout addressing for independently streamed background rows. */
public interface BackgroundRowLayout {
    /** All coordinates and the width of the tilemap being built are in pixels. */
    int backgroundLayoutX(int sourceX, int sourceY, int windowWidth);

    /** Rows that either keep their layout X or repeat a strip from its left edge. */
    interface Repeating extends BackgroundRowLayout {
        /** Width in pixels of the repeated strip, or zero to use the original column. */
        int backgroundRowPeriod(int sourceY, int windowWidth);

        @Override
        default int backgroundLayoutX(int sourceX, int sourceY, int windowWidth) {
            int period = backgroundRowPeriod(sourceY, windowWidth);
            return period > 0 ? Math.floorMod(sourceX, period) : sourceX;
        }
    }
}
