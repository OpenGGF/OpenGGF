package com.openggf.graphics;

import com.openggf.graphics.TilemapResidencyState.BackgroundResidencyState;
import com.openggf.graphics.TilemapResidencyState.ForegroundResidencyState;

/** Private cinematic descriptor textures; its owner closes it with the scene renderer. */
public final class CinematicBackgroundResidency implements AutoCloseable {
    final TilemapTexture texture = new TilemapTexture();
    final TilemapTexture foregroundTexture = new TilemapTexture();
    final TilemapTexture foregroundWindowTexture = new TilemapTexture();
    /** A lookup of its own, so another private draw cannot replace what this one keeps; null when nothing is kept. */
    final PatternLookupBuffer lookup;
    ForegroundResidencyState keptForeground;
    BackgroundResidencyState keptBackground;
    byte[] keptLookup;
    int keptLookupSize;
    boolean keptLookupDirty;

    /** Textures for one draw at a time: every draw publishes its images again. */
    public CinematicBackgroundResidency() { this(false); }

    /** With {@code keep}, what one draw uploaded is still there for the next one until {@link #forget()}. */
    public CinematicBackgroundResidency(boolean keep) { lookup = keep ? new PatternLookupBuffer() : null; }

    /** The next draw starts with nothing uploaded. */
    public void forget() {
        keptForeground = null;
        keptBackground = null;
        keptLookup = null;
    }

    @Override public void close() {
        forget();
        texture.cleanup();
        foregroundTexture.cleanup();
        foregroundWindowTexture.cleanup();
        if (lookup != null) lookup.cleanup();
    }
}
