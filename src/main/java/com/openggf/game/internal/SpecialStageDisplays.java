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
     * Paces the smooth displays by this clock instead of real time, or by real time again if it is null. A film is drawn
     * faster or slower than it will be watched, and has to come out the same every time. So a display that is chosen
     * then does not open on the side but at once.
     */
    void displayClock(LongSupplier nanoseconds);

    /**
     * The display on the screen, for the performance panel. After a change that is still the one before, until the next is ready.
     */
    Shown shown();

    /**
     * @param display  one of the setting's values
     * @param width    pixels of the scene, or 0 when the stage draws its own pictures
     * @param turns    how many pictures in a row show the same scene
     * @param settling it is busy finding out how many pixels this device can draw
     */
    record Shown(String display, int width, int height, int turns, boolean settling) { }

    /** Holds a picture still through redraws and display changes while play is paused. */
    default void displayPaused(boolean paused) {}
}
