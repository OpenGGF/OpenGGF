package com.openggf.game.specialstage.look;

/**
 * Finds out how much of a display a slow device can draw in time.
 *
 * <p>While pictures come in time, nothing happens. When they keep coming late, the next ones are timed. If it is the
 * graphics chip that takes so long, the scene gets fewer pixels: one size after another is tried until one takes as long as
 * it may. Where too few would be left, the scene is drawn for every other turn of the screen only, and keeps more of them.</p>
 */
public final class LookPace {
    /**
     * Having missed this many turns of the screen is too much, but every picture that comes in time makes up for a little.
     * A chip that has dozed through an easier display misses about half as many before it is wide awake.
     */
    private static final double TOO_MANY = 15, FORGIVEN = 1 / 40.0;
    /** A pause, or one moment when the game was held up, is no worse than this many. */
    private static final double WORST = 3;
    /**
     * Anything can hold a picture up, and a chip takes its time to wake, so the quickest one counts. A size is timed until
     * this many pictures in a row were no quicker, and never for more than {@link #MOST}.
     */
    private static final int NO_QUICKER = 4, MOST = 40;
    private static final int TRIES = 6;
    /** Seconds a picture may take the chip when it has one turn of the screen, and when it has two. The screen needs some too. */
    private static final double[] ROOM = {0.011, 0.026};
    /** No scene gets fewer pixels than this. */
    private static final double FEWEST = 640 * 360;
    /** When fewer pixels would not help, do not ask again for this many pictures. */
    private static final int REST = 600;

    private double most = Double.MAX_VALUE;
    private int turns = 1;
    private double behind;
    private int resting;
    /** Which size is being tried, or 0 while none is. */
    private int tried;
    private int timed, noQuicker;
    private double quickest;
    /** The first size tried, how long it took, and the most pixels that were quick enough, or 0. */
    private double pixelsFirst, tookFirst, fitting;
    /** What {@link #again} may have to go back to. No turns mean that it is not at it. */
    private double mostBefore;
    private int turnsBefore;

    /** A picture has stayed on the screen for this many of its turns. One is in time. */
    public void picture(double itsTurns) {
        if (tried > 0) return;
        if (resting > 0) {
            resting--;
            return;
        }
        behind = Math.max(0, behind + Math.clamp(itsTurns - 1, -1, WORST) - FORGIVEN);
        if (behind < TOO_MANY) return;
        begin();
    }

    /**
     * Nobody can see the scene for a while. If it has fewer pixels than it should, this is the time to find out whether the
     * device can draw more of them by now: it may have been hot, or busy with something else.
     */
    public void again() {
        if (tried > 0 || most == Double.MAX_VALUE && turns == 1) return;
        mostBefore = most;
        turnsBefore = turns;
        most = Double.MAX_VALUE;
        turns = 1;
        begin();
    }

    /** From now on the scene is seen. What {@link #again} has not found out by now has to wait for the next time. */
    public void seen() {
        if (turnsBefore == 0) return;
        if (tried > 0) {
            most = mostBefore;
            turns = turnsBefore;
            tried = 0;
        }
        turnsBefore = 0;
    }

    private void begin() {
        behind = fitting = 0;
        next();
    }

    private void next() {
        tried++;
        timed = noQuicker = 0;
        quickest = Double.MAX_VALUE;
    }

    /** How many lines to draw of a scene that would fill this many pixels. */
    public int lines(int width, int height) {
        return (int) Math.round(height * Math.min(1, Math.sqrt(most / ((double) width * height))));
    }

    /** For how many turns of the screen a picture stays: one, or two on the slowest devices. */
    public int turns() {
        return turns;
    }

    /** Whether to time the next picture, from an idle chip to an idle one, and tell {@link #took}. */
    public boolean timing() {
        return tried > 0;
    }

    /** A picture with this many of {@code all} its scene's pixels has taken the chip this many seconds. */
    public void took(double seconds, double pixels, double all) {
        noQuicker = seconds < quickest * 0.98 ? 0 : noQuicker + 1;
        quickest = Math.min(quickest, seconds);
        if (++timed < MOST && noQuicker < NO_QUICKER) return;
        double took = quickest;
        if (tried == 1) {
            pixelsFirst = pixels;
            tookFirst = took;
            if (took <= ROOM[turns - 1]) {
                // Late pictures that the chip is not to blame for would be late at any size.
                if (turnsBefore == 0) resting = REST;
                tried = 0;
                return;
            }
        }
        // Two sizes tell what a pixel takes and what takes as long at any size. One alone has to pass for nothing but pixels.
        // A chip changes its speed all the time. Next to a size that is nearly the same, that would be all there is to see.
        double each = took / pixels;
        if (tried > 1) each = Math.clamp((tookFirst - took) / Math.max(1, pixelsFirst - pixels), each / 4, each);
        double fits = fits(took, pixels, each);
        if (turns == 1 && fits < Math.min(FEWEST, all)) {
            turns = 2;
            fits = fits(took, pixels, each);
        }
        fits = Math.clamp(fits, Math.min(FEWEST, all), all);
        boolean fit = took <= ROOM[turns - 1];
        if (fit) fitting = Math.max(fitting, pixels);
        if (tried < TRIES && (fit ? fits > pixels * 1.2 : fits < pixels * 0.95)) {
            most = fits;
            next();
            return;
        }
        if (!fit) {
            // Where the pixels are hardly to blame, the scene may as well have them all.
            if (tried > 1) most = fitting > 0 ? fitting : took > 0.7 * tookFirst ? Double.MAX_VALUE : pixels;
            resting = REST;
        }
        tried = 0;
    }

    private double fits(double took, double pixels, double each) {
        return pixels + (0.95 * ROOM[turns - 1] - took) / each;
    }
}
