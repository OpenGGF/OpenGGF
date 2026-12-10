package com.openggf.game.arena;

import com.openggf.game.ModApi;

import java.util.Objects;

/**
 * Native rules for a hosted arena run: which of the game's solo competition modes runs and
 * how many laps finish it. Items stay with the run policy's monitor rule.
 *
 * <p>{@code laps} stands in for the game's own lap-total variable (S3K
 * {@code Competition_total_laps}), which the native menu always sets to
 * {@value #DEFAULT_LAPS}.
 *
 * @param mode native solo mode; {@link ArenaMode#TIME_ATTACK} runs without items
 * @param laps laps that finish the race, {@value #MIN_LAPS} to {@value #MAX_LAPS}
 */
@ModApi
public record ArenaOptions(ArenaMode mode, int laps) {
    public static final int MIN_LAPS = 1;
    public static final int MAX_LAPS = 9;
    /** The native Competition total. */
    public static final int DEFAULT_LAPS = 5;
    /** Solo Match Race over the native five laps: the hosted arena rules before options existed. */
    public static final ArenaOptions DEFAULT = new ArenaOptions(ArenaMode.MATCH_RACE, DEFAULT_LAPS);

    public ArenaOptions {
        Objects.requireNonNull(mode, "mode");
        if (laps < MIN_LAPS || laps > MAX_LAPS)
            throw new IllegalArgumentException("Arena lap total must be " + MIN_LAPS + " to " + MAX_LAPS);
    }
}
