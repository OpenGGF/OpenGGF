package com.openggf.game.sonic2.specialstage.look;

/**
 * Pictures a look may want before the first frame, decoded from the player's ROM. Everything
 * that moves arrives with its {@link HalfpipeFrame} instead.
 */
public final class HalfpipeArt {
    private final HalfpipeImage sky;

    public HalfpipeArt(HalfpipeImage sky) {
        this.sky = sky;
    }

    /** The ROM's starfield, 256×256 and repeating both ways. Null if the stage has none. */
    public HalfpipeImage sky() {
        return sky;
    }
}
