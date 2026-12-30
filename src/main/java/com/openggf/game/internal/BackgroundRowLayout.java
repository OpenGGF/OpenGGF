package com.openggf.game.internal;

/** Render-only layout addressing for independently streamed background rows. */
public interface BackgroundRowLayout {
    /** All coordinates and the width of the tilemap being built are in pixels. */
    int backgroundLayoutX(int sourceX, int sourceY, int windowWidth);
}
