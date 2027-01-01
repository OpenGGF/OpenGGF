package com.openggf.game.specialstage.look;

/**
 * Finds out how much a slow device can draw, so that a look that wants a lot of it can ask for less.
 *
 * <p>While pictures come in time, nothing happens. When they fall behind, the next few are timed, first at their own size
 * and then, if that takes long, a little smaller. If the smaller ones are quicker, it is their pixels that take so long,
 * and from then on the scene gets only as many as there is time for. If they are not, fewer pixels would not help.</p>
 */
public final class LookPace {
    /** Pictures a second that the game can fill with something new. */
    private static final double RATE = 60;
    /** Falling behind by this many pictures is too much, but each one that comes makes up for a little. */
    private static final double TOO_MANY = 5, FORGIVEN = 1 / 40.0;
    /** How many pictures of each size to time. Other programs may hold up some of them, so the quickest counts. */
    private static final int TIMED = 4;
    /** The lines that a smaller one keeps. */
    private static final double SMALLER = 0.75;
    /** What the pixels may take of a picture's sixtieth of a second. The rest is for the game, its sound and the screen. */
    private static final double SHARE = 0.006;
    /** When fewer pixels would not help, do not ask again for this many pictures. */
    private static final int REST = 600;
    /** As many pixels as the game's own picture has on a wide screen. A scene never gets fewer. */
    private static final double FEWEST = 400 * 224;

    private double most = Double.MAX_VALUE;
    private double last;
    private double behind;
    /** How many pictures are left to time, of both sizes, and to wait before the next look. */
    private int timing, resting;
    private double quickest, quickestSmaller, pixels;

    /** The next picture shows this moment, in seconds. Only count the ones that the player sees. */
    public void picture(double moment) {
        // A pause is no worse than one picture that never came.
        double missed = Math.clamp((moment - last) * RATE - 1, -1, 1);
        last = moment;
        if (resting > 0) resting--;
        else if (timing == 0) behind = Math.max(0, behind + missed - FORGIVEN);
        if (behind < TOO_MANY) return;
        behind = 0;
        quickest = quickestSmaller = Double.MAX_VALUE;
        timing = 2 * TIMED;
    }

    /** How many lines to draw of a scene that would fill this many pixels. */
    public int lines(int width, int height) {
        double share = Math.min(1, Math.sqrt(most / ((double) width * height)));
        return (int) (height * (timing > 0 && timing <= TIMED ? share * SMALLER : share));
    }

    /** The scene has fewer lines on a device that is too slow for all of them. Counters and messages keep the screen's own. */
    public LookTarget scaled(LookTarget to) {
        int lines = lines(to.width, to.height);
        if (lines == to.height) return to;
        return new LookTarget(to.framebuffer, 0, 0, Math.round((float) to.width * lines / to.height), lines, to.logicalWidth, to.trackLines, to.pixelAspect);
    }

    /** Whether to time the next picture, from an idle graphics chip to an idle one, and tell {@link #took}. */
    public boolean timing() {
        return timing > 0;
    }

    /** A picture whose scene has this many pixels took this many seconds. */
    public void took(double seconds, double itsPixels) {
        if (timing > TIMED) {
            quickest = Math.min(quickest, seconds);
            pixels = itsPixels;
            // The pixels cannot take longer than the whole picture.
            if (--timing > TIMED || quickest > SHARE) return;
            timing = 0;
            resting = REST;
            return;
        }
        quickestSmaller = Math.min(quickestSmaller, seconds);
        if (--timing > 0) return;
        double each = (quickest - quickestSmaller) / (pixels - itsPixels), fits = Math.max(FEWEST, SHARE / each);
        if (each > 0 && fits < Math.min(most, pixels)) most = fits;
        else resting = REST;
    }
}
