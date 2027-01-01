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
    /** The size tried before: its pixels and its time. */
    private double pixelsBefore, tookBefore;
    /** How long the first took, and the most pixels that were quick enough, or 0. */
    private double tookFirst, fitting;

    /** A picture has stayed on the screen for this many of its turns. One is in time. */
    public void picture(double itsTurns) {
        if (tried > 0) return;
        if (resting > 0) {
            resting--;
            return;
        }
        behind = Math.max(0, behind + Math.clamp(itsTurns - 1, -1, WORST) - FORGIVEN);
        if (behind < TOO_MANY) return;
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
            tookFirst = took;
            if (took <= ROOM[turns - 1]) {
                tried = 0;
                resting = REST;
                return;
            }
        }
        // Two sizes tell what a pixel takes and what takes as long at any size. One alone has to pass for nothing but pixels.
        double each = took / pixels;
        if (tried > 1) each = Math.max(each / 20, (tookBefore - took) / (pixelsBefore - pixels));
        double fits = fits(took, pixels, each);
        if (turns == 1 && fits < Math.min(FEWEST, all)) {
            turns = 2;
            fits = fits(took, pixels, each);
        }
        fits = Math.clamp(fits, Math.min(FEWEST, all), all);
        boolean fit = took <= ROOM[turns - 1];
        if (fit) fitting = Math.max(fitting, pixels);
        if (tried < TRIES && (fit ? fits > pixels * 1.2 : fits < pixels * 0.95)) {
            pixelsBefore = pixels;
            tookBefore = took;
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
