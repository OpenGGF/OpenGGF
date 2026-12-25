package com.openggf.game.internal;

import com.openggf.level.ChunkDesc;

/** Render layout with a native row-addressing period independent of its populated height. */
public interface BackgroundLayoutWorkspace {
    /** Returns the native vertical period in pixels, or zero for ordinary map addressing. */
    int backgroundLayoutPeriodY();

    ChunkDesc backgroundLayoutChunkAt(int x, int y);
}
