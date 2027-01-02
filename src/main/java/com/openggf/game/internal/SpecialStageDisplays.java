package com.openggf.game.internal;

import com.openggf.configuration.SonicConfiguration;

import java.util.function.LongSupplier;

/**
 * Native engine SPI: a special stage that the player can see drawn in several ways. It reads the choice
 * for every picture, so it may change at any moment. The stage plays the same whatever is chosen.
 */
public interface SpecialStageDisplays {
    /** The setting that holds the player's choice. */
    SonicConfiguration displaySetting();

    /** Whether the player's choice moves between the stage's own pictures, so that a faster screen can show more. */
    boolean smooth();

    /**
     * Paces the smooth displays by this clock instead of real time. A film is drawn faster or slower than
     * it will be watched.
     */
    void displayClock(LongSupplier nanoseconds);

    /** Holds a picture still through redraws and display changes while play is paused. */
    default void displayPaused(boolean paused) {}
}
