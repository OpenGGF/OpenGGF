package com.openggf.game.sonic2.specialstage.look;

/** Where to draw: a framebuffer, a rectangle of real pixels in it, and the 224-high screen it shows. */
public final class HalfpipeTarget {
    /** On a TV each H32 pixel was a quarter wider than it was tall. */
    public static final float H32_PIXEL_ASPECT = 1.25f;

    /** Bound when {@link HalfpipeLook#draw} starts, and must hold the finished picture when it returns. */
    public final int framebuffer;
    public final int x, y, width, height;
    /** Width of the screen in the 224-high units of the camera and the HUD: 320 is 10:7, 400 is 16:9. */
    public final float logicalWidth;
    /** How many lines high to draw the track, or 0 for one to each real pixel. */
    public final int trackLines;

    public HalfpipeTarget(int framebuffer, int x, int y, int width, int height, float logicalWidth, int trackLines) {
        this.framebuffer = framebuffer;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.logicalWidth = logicalWidth;
        this.trackLines = trackLines;
    }

    /** Real pixels per 224-high unit. */
    public float scale() {
        return height / 224f;
    }

    /** A column of the original 256-wide screen in 224-high units, as wide as a TV showed it. */
    public float screenX(float nativeX) {
        return logicalWidth / 2 + (nativeX - 128) * H32_PIXEL_ASPECT;
    }
}
