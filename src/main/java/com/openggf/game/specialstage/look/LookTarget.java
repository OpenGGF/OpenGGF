package com.openggf.game.specialstage.look;

/** Where to draw: a framebuffer, a rectangle of real pixels in it, and the 224-high screen it shows. */
public final class LookTarget {
    /** On a TV each H32 pixel was a quarter wider than it was tall. */
    public static final float H32_PIXEL_ASPECT = 1.25f;

    /** Bound when {@link StageLook#draw} starts, and must hold the finished picture when it returns. */
    public final int framebuffer;
    public final int x, y, width, height;
    /** Width of the screen in the 224-high units of the camera and the HUD: 320 is 10:7, 400 is 16:9. */
    public final float logicalWidth;
    /** How many lines high to draw the track, or 0 for one to each real pixel. */
    public final int trackLines;
    /** Width of one native dot, in units of a scanline. */
    public final float pixelAspect;
    /** How many lines there is time to draw the scene with. Counters and messages always have all of the screen's. */
    public final int sceneLines;

    public LookTarget(int framebuffer, int x, int y, int width, int height, float logicalWidth, int trackLines, float pixelAspect) {
        this(framebuffer, x, y, width, height, logicalWidth, trackLines, pixelAspect, height);
    }

    public LookTarget(int framebuffer, int x, int y, int width, int height, float logicalWidth, int trackLines, float pixelAspect, int sceneLines) {
        this.framebuffer = framebuffer;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.logicalWidth = logicalWidth;
        this.trackLines = trackLines;
        this.pixelAspect = pixelAspect;
        this.sceneLines = sceneLines;
    }

    /** The picture of the scene alone. On a slow device it is smaller than the screen. */
    public LookTarget scene() {
        if (sceneLines == height) return this;
        return new LookTarget(framebuffer, 0, 0, Math.round((float) width * sceneLines / height), sceneLines, logicalWidth, trackLines, pixelAspect);
    }

    /** Real pixels per 224-high unit. */
    public float scale() {
        return height / 224f;
    }

    /** A column of the original screen in 224-high units, as wide as a TV showed it. */
    public float screenX(float nativeX) {
        return logicalWidth / 2 + (nativeX - 160 / pixelAspect) * pixelAspect;
    }
}
