package com.openggf.game.internal;

import com.openggf.level.Level;

/** What a background redraws of its own tiles for the place the camera is at, as the mountains of Hill Top. */
@FunctionalInterface
public interface ScrollDrivenArt {
    ScrollDrivenArt NONE = (level, cameraX) -> { };

    /** Follows the scrolling of the same frame. */
    void redraw(Level level, int cameraX);
}
