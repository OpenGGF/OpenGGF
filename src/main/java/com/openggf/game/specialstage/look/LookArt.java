package com.openggf.game.specialstage.look;

/**
 * Pictures a look may want before the first frame, decoded from the player's ROM. Everything
 * that moves arrives with its {@link LookFrame} instead.
 */
public final class LookArt {
    private final LookImage sky;

    public LookArt(LookImage sky) {
        this.sky = sky;
    }

    /** The ROM's starfield, repeating both ways. Null if the stage has none. */
    public LookImage sky() {
        return sky;
    }
}
