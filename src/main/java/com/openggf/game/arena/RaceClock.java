package com.openggf.game.arena;

import com.openggf.game.ModApi;

/** Immutable hosted-race contract. */
@ModApi
public record RaceClock(boolean running, int currentLap, int completedLaps, Failure failure, boolean suspended) {
    public RaceClock(boolean running, int currentLap, int completedLaps, Failure failure) {
        this(running, currentLap, completedLaps, failure, false);
    }

    /** A hosted transfer is outside race time. Native pre-GO, respawn
     * and finish samples still belong to the ordinary recording clock. */
    public static final RaceClock SUSPENDED = new RaceClock(false, 0, 0, Failure.NONE, true);
    @ModApi public enum Failure { NONE, GAME_OVER, TIME_OVER }
    public static final RaceClock ACT = new RaceClock(true, 0, 0, Failure.NONE);
}
