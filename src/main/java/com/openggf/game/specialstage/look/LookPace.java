package com.openggf.game.specialstage.look;

/**
 * Finds out how much of a display a slow device can draw in time.
 *
 * <p>While pictures come in time, nothing happens. When they keep coming late, the next few are timed. If it is the
 * graphics chip that takes so long, the scene gets only as many pixels as there should be time for. Should pictures still
 * come late, it goes on from there. Where too few would be left, the scene is drawn for every other turn of the screen
 * only, and keeps more of them.</p>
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
     * A chip that has little to do slows down to save power. What it can do only shows while it is busy, so a picture that is
     * timed is drawn over and over for about this many seconds.
     */
    private static final double BUSY = 0.035;
    /**
     * Anything can hold a picture up, and a chip takes its time to wake, so the quickest one counts. A size is timed until
     * this many pictures in a row were no quicker, and never for more than {@link #MOST}.
     */
    private static final int NO_QUICKER = 4, MOST = 40;
    /** While nobody can see the scene, this many sizes are timed one after another. */
    private static final int TRIES = 4;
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
    /** Which size is being timed, or 0 while none is. */
    private int tried;
    private int timed, noQuicker;
    private double quickest;
    /** A size that took too long, and how long. Once all has been well for a while there is none. */
    private double slowPixels, slowTook;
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
        if (behind == 0) slowPixels = 0;
        if (behind >= TOO_MANY) next();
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
        slowPixels = 0;
        next();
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

    /** Whether to time the next picture and tell {@link #took}. */
    public boolean timing() {
        return tried > 0;
    }

    /** How many times in a row to draw the next picture while timing it. */
    public int times() {
        return (int) Math.clamp(Math.ceil(BUSY / quickest), 1, 8);
    }

    /** A picture with this many of {@code all} its scene's pixels has taken the chip this many seconds. */
    public void took(double seconds, double pixels, double all) {
        noQuicker = seconds < quickest * 0.98 ? 0 : noQuicker + 1;
        quickest = Math.min(quickest, seconds);
        if (++timed < MOST && noQuicker < NO_QUICKER) return;
        boolean hidden = turnsBefore > 0;
        double took = quickest, fewest = Math.min(FEWEST, all);
        if (took <= ROOM[turns - 1]) {
            // Late pictures that the chip is not to blame for would be late at any size.
            if (!hidden) resting = REST;
            tried = 0;
            return;
        }
        if (pixels < 0.4 * slowPixels && took > 0.7 * slowTook) {
            // The pixels are hardly to blame, so the scene may as well have them all.
            most = Double.MAX_VALUE;
            if (turns == 2) resting = REST;
            turns = 2;
            slowPixels = tried = 0;
            return;
        }
        // Two sizes timed one right after the other tell what a pixel takes, and what takes as long at any size. Otherwise the
        // chip may have changed its speed in between, and all of it has to pass for pixels.
        double each = took / pixels;
        if (hidden && slowPixels > pixels) each = Math.clamp((slowTook - took) / (slowPixels - pixels), each / 4, each);
        if (hidden || slowPixels == 0) {
            slowPixels = pixels;
            slowTook = took;
        }
        most = pixels + (0.95 * ROOM[turns - 1] - took) / each;
        if (most < fewest && turns == 1) {
            turns = 2;
            most = pixels + (0.95 * ROOM[1] - took) / each;
        }
        most = Math.clamp(most, fewest, all);
        if (hidden && tried < TRIES) {
            next();
            return;
        }
        // It is likely to be right. If it is not, a few more late pictures are enough to tell.
        tried = 0;
        behind = TOO_MANY / 2;
    }
}
