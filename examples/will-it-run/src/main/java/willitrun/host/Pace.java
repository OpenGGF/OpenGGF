// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import willitrun.core.Fixed;
import willitrun.sound.Mixer;

/**
 * Fits Doom's 35 tics a second into OpenGGF's updates: 35 in every 60, evenly spread, or in every 50 when the player
 * has chosen a PAL region. Scenes are not told the region, so the time between updates has to show it. Sound is made
 * an update at a time, so its length depends on this too.
 */
final class Pace {
    private static final int TICS = 35, NTSC = 60, PAL = 50;
    /** Updates timed together, and how many such times in a row must disagree before the rate changes. */
    private static final int WINDOW = 50, SURE = 3;

    private int rate = NTSC, clock;
    private long started;
    private int updates, against;
    private boolean known;

    /** Every update, with the time. */
    void watch(long nanos) {
        if (updates == 0) started = nanos;
        if (updates++ < WINDOW) return;
        int seen = near(nanos - started, PAL) ? PAL : near(nanos - started, NTSC) ? NTSC : 0;
        started = nanos;
        updates = 1;
        against = seen == 0 || seen == rate ? 0 : against + 1;
        if (against > 0 && (!known || against == SURE)) {
            rate = seen;
            clock %= rate;
            against = 0;
        }
        known |= seen != 0;
    }

    private static boolean near(long elapsed, int rate) {
        long expected = 1_000_000_000L * WINDOW / rate;
        return Math.abs(elapsed - expected) < expected / 100;
    }

    /** Every update: whether a tic falls in it. */
    boolean tic() {
        clock += TICS;
        if (clock < rate) return false;
        clock -= rate;
        return true;
    }

    /** How far time has moved from the last tic to the next, 0..FRACUNIT. */
    int frac() { return clock * Fixed.FRACUNIT / rate; }

    /** The samples of sound that last one update. */
    int samples() { return Mixer.RATE / rate; }
}
