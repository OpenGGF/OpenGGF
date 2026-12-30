package com.openggf.game.internal;

/** Render-only layout addressing for independently streamed background rows. */
public interface BackgroundRowLayout {
    /** All coordinates and the width of the tilemap being built are in pixels. */
    int backgroundLayoutX(int sourceX, int sourceY, int windowWidth);

    /** True only when every row at this width maps each X back to itself. */
    default boolean hasDirectBackgroundColumns(int windowWidth) {
        return false;
    }
}
