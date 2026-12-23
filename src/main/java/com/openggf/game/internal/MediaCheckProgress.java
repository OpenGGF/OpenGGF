package com.openggf.game.internal;

/**
 * Hears how far a whole-media check has come while {@link HostedGameMedia} opens a game's media, so
 * a player's launch can show it. It only listens: it never changes what is read or verified, the
 * resulting identity, or any refusal. Calls arrive on the opening thread, only while the open is
 * running, with fractions from 0 to 1 that never decrease. A check that completes reports exactly 1;
 * a refused or failed one simply stops.
 */
@FunctionalInterface
public interface MediaCheckProgress {
    /** Ignores progress: what every caller without a listener gets. */
    MediaCheckProgress NONE = fraction -> { };

    /** The fraction of the check done so far, 0 to 1. */
    void checked(double fraction);

    /** Called once before the check, with the game's full name. */
    default void begin(String mediaName) { }
}
