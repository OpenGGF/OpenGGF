package com.openggf.game.internal;

import com.openggf.sprites.art.SpriteArtSet;

/** Optional presentation of a carried power-up with its own tile and animation script.
 * Only the immutable cursor crosses worlds. A pose is read on the current draw owner. */
public interface CarriedShieldAnimation {
    interface Cursor { }

    record Pose(SpriteArtSet art, int mappingFrame, boolean behind, boolean hFlip, boolean vFlip) { }

    /** A private animation script can play over a held act without
     * consuming its timer, bank or object updates. Advance on input ticks. */
    interface Playback {
        Pose step(boolean facingLeft);
    }

    Playback detachedPlayback();
    Cursor shieldCursor();
    void resumeShield(Cursor cursor);
    Pose shieldPose();
}
