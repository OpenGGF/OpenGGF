package com.openggf.game.specialstage.look;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps the last few updates and follows their average rate on the screen's own beat.
 * Time is in seconds. Indices start at zero on entry and after each rewind.
 */
public abstract class LookMotion<T> {
    private static final int KEEP = 32;
    /** Measure across twenty updates to average out bursts and gaps. */
    private static final int RATE_WINDOW = 21, STEADY = 7;
    /** How firmly the picture follows the game's pace, in radians a second, without overshooting. */
    private static final double FOLLOW = 1.8;
    /** Never hurry or wait for more than this many updates at a time. */
    private static final double CATCH_UP = 2;
    private static final double PAUSE_SECONDS = 0.2;
    /** Longer than this between two pictures and the player was watching something else. */
    private static final double AWAY_SECONDS = 0.1;
    /** The screen's beat is found over this many pictures. The first few only tell its pace. */
    private static final int BEATS = 64, FIRST_BEATS = 8;
    /** A picture may begin this much of a turn before its own. */
    private static final double EARLY = 0.2;

    private final double ahead;
    private double nominalRate;
    private final List<T> ticks = new ArrayList<>(Collections.nCopies(KEEP, null));
    private final double[] arrivals = new double[KEEP];
    protected long newest = -1;
    protected long oldest;
    protected double shown;
    protected double rate;
    private double lastNow = Double.NaN;
    protected boolean paused;
    /** When the last picture was begun, when it was due, and how far apart they are due. */
    private double lastStart, lastBeat, pace;
    /** How many pictures tell this beat, up to {@link #BEATS}, and how many in a row have missed a turn. */
    private int beats, missed;

    /** @param ahead maximum updates to predict when the next is late */
    protected LookMotion(double nominalRate, double ahead) {
        this.nominalRate = nominalRate;
        this.ahead = ahead;
        rate = nominalRate;
    }

    /** A host can exist before its stage knows the rate of the selected game. Rewinds keep that rate. */
    protected final void reset(double nominalRate) {
        this.nominalRate = nominalRate;
        reset();
    }

    /** Stage samples per second, independent of the screen's refresh rate or uneven arrivals. */
    protected final double nominalRate() { return nominalRate; }

    public void reset() {
        Collections.fill(ticks, null);
        newest = -1;
        oldest = 0;
        rate = nominalRate;
    }

    public final T newest() {
        return newest < 0 ? null : tick(newest);
    }

    /** The update before {@link #newest}, or null. */
    public final T previous() {
        return newest <= oldest ? null : tick(newest - 1);
    }

    protected final void remember(T tick, double now) {
        if (newest >= 0) {
            double gap = now - arrivals[slot(newest)];
            if (gap > PAUSE_SECONDS) {
                // A pause or load should not count as slow play.
                for (int i = 0; i < KEEP; i++) arrivals[i] += gap - 1 / rate;
            }
        }
        newest++;
        ticks.set(slot(newest), tick);
        arrivals[slot(newest)] = now;
        oldest = Math.max(oldest, newest - KEEP + 1);
        // A manual step while play is paused shows that update itself.
        if (newest == 0 || paused) shown = newest;
        if (newest == 0) lastNow = now;
    }

    /** See {@link LookHost#paused(boolean)}. */
    public final void paused(boolean paused) {
        this.paused = paused;
    }

    /**
     * Nobody sees this picture, because the original has the screen or a white one covers it. The next one that is seen
     * starts in the right place, even in a pause, when nothing else would tell it how far the stage has got.
     */
    public void follow(double now) {
        if (newest >= 0) advance(now, false);
    }

    /**
     * A screen takes its pictures evenly, but the game begins each one after whatever else it had to do first,
     * so sometimes a little late and sometimes a lot. The scene moves by the even beat that runs through the starts.
     */
    private double beat(double now) {
        double gap = now - lastStart;
        double turns = beats < FIRST_BEATS ? 1 : Math.max(1, Math.floor((now - lastBeat) / pace + EARLY));
        lastStart = now;
        missed = turns > 1 ? missed + 1 : 0;
        if (beats == 0 || now <= lastBeat || gap > AWAY_SECONDS || missed > 2) {
            // The first picture, one after a time away, or a screen that has changed its pace.
            beats = 1;
            missed = 0;
            return lastBeat = now;
        }
        beats = Math.min(BEATS, beats + 1);
        pace += (gap / turns - pace) / (beats - 1);
        double due = lastBeat + turns * pace;
        return lastBeat = due + (now - due) / beats;
    }

    /** Move {@link #shown} on, and return the seconds since the last picture. */
    protected final double advance(double clock) {
        return advance(clock, true);
    }

    private double advance(double clock, boolean seen) {
        // A comparison film draws two views of one moment.
        if (paused || beats > 0 && clock == lastStart) return 0;
        double now = beat(clock);
        double away = Double.isNaN(lastNow) ? 0 : now - lastNow;
        double dt = Math.max(0, Math.min(AWAY_SECONDS, away));
        lastNow = now;
        // Paused or loading: hold the picture until the stage moves again.
        if (now - arrivals[slot(newest)] > PAUSE_SECONDS) return dt;
        long first = Math.max(oldest, newest - RATE_WINDOW + 1);
        double n = newest - first + 1, meanTime = 0, spread = 0, together = 0;
        for (long i = first; i <= newest; i++) meanTime += arrivals[slot(i)] / n;
        double meanIndex = (first + newest) / 2.0;
        for (long i = first; i <= newest; i++) {
            double t = arrivals[slot(i)] - meanTime;
            spread += t * t;
            together += t * (i - meanIndex);
        }
        // The straight line through the recent arrivals says where an even game would be by now. A few of them
        // are too uneven to tell the pace.
        double measured = n < STEADY || spread <= 0 ? nominalRate : together / spread;
        // The correction is measured before the step below. To show a contact
        // on its own frame, allow for just the one refresh we are about to draw.
        double refresh = Math.min(1, rate * (beats > 1 ? pace : dt));
        double behind = meanIndex + measured * (now - meanTime) - refresh - shown;
        if (!seen || away > AWAY_SECONDS) {
            // There is nothing on the screen to move on from, so start in the right place.
            rate = measured;
            shown += behind + refresh;
        } else {
            behind = Math.max(-CATCH_UP, Math.min(CATCH_UP, behind));
            rate += FOLLOW * FOLLOW * behind * dt;
            shown += Math.max(0, (rate + 2 * FOLLOW * behind) * dt);
        }
        shown = Math.max(oldest, Math.min(newest + ahead, shown));
        return dt;
    }

    protected final T tick(long index) {
        return ticks.get(slot(Math.max(oldest, Math.min(newest, index))));
    }

    private static int slot(long index) {
        return (int) (index % KEEP);
    }
}
