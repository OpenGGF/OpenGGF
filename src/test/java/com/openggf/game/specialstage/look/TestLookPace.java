package com.openggf.game.specialstage.look;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plays pictures on pretend devices with a screen of 2560 by 1440. */
class TestLookPace {
    private static final int WIDTH = 2560, HEIGHT = 1440;
    private static final double ALL = (double) WIDTH * HEIGHT, TURN = 1 / 60.0;

    private final LookPace pace = new LookPace();
    /** Whether a picture that misses its turn waits for the screen's next one. */
    private boolean waits = true;
    /** How many times as long everything takes on a chip that is still waking up. */
    private double drowsy = 1;
    private int late, timed, fewest, scenes;

    /**
     * @param pixels seconds that all the pixels of a full scene take the chip, {@code shapes} what it has to do at any size,
     *               and {@code game} what the game needs besides
     */
    private void play(int pictures, double pixels, double shapes, double game) {
        late = timed = scenes = 0;
        fewest = HEIGHT;
        double free = 0;
        for (int i = 0; i < pictures; i++) {
            int lines = pace.lines(WIDTH, HEIGHT);
            fewest = Math.min(fewest, lines);
            double share = (double) lines / HEIGHT * lines / HEIGHT, drawing = 0;
            if (i % pace.turns() == 0) {
                scenes++;
                drawing = (shapes + pixels * share) * drowsy;
                if (pace.timing()) {
                    timed++;
                    pace.took(drawing, ALL * share, ALL);
                }
            }
            // A picture that only repeats the one before gives the chip time to finish that.
            free = Math.max(0, free + Math.max(game, drawing) - TURN * (1 + 1e-9));
            double turns = free > (pace.turns() - 1) * TURN ? 1 + (waits ? Math.ceil(free * 60) : free * 60) : 1;
            if (turns > 1) {
                late++;
                free = 0;
            }
            drowsy = Math.max(1, drowsy * Math.pow(0.9, turns));
            pace.picture(turns);
        }
    }

    @Test void aDeviceThatKeepsUpDrawsEverythingAndIsNeverTimed() {
        for (int hiccups = 0; hiccups < 20; hiccups++) {
            play(150, 0.010, 0.002, 0.004);
            assertEquals(0, timed);
            assertEquals(HEIGHT, fewest);
            pace.picture(200);
        }
    }

    @Test void aChipThatOnlyHasToWakeUpIsLeftAlone() {
        drowsy = 5;
        play(200, 0.010, 0.002, 0.004);
        assertTrue(late > 3, "too few late pictures to tell: " + late);
        assertEquals(0, timed);
        assertEquals(HEIGHT, fewest);
    }

    /** The time for all pixels and for the shapes, and how many lines of 1440 there is time for. */
    @ParameterizedTest @CsvSource({"0.040, 0.003, true, 620", "0.040, 0.003, false, 620", "0.014, 0.003, true, 1040", "0.020, 0.003, false, 880",
            "0.060, 0.006, true, 395"})
    void aSlowDeviceGetsAsManyPixelsAsItCanDrawInTime(double pixels, double shapes, boolean waits, int about) {
        this.waits = waits;
        play(200, pixels, shapes, 0.004);
        assertTrue(timed < 40, "took long to settle: " + timed);
        play(1200, pixels, shapes, 0.004);
        assertEquals(0, late);
        assertEquals(0, timed);
        assertEquals(1, pace.turns());
        assertEquals(about, fewest, about * 0.06);
    }

    @Test void aChipThatWasTimedHalfAsleepGetsItsPixelsBack() {
        while (pace.lines(WIDTH, HEIGHT) == HEIGHT) play(1, 0.040, 0.003, 0.004);
        play(200, 0.014, 0.003, 0.004);
        play(1, 0.014, 0.003, 0.004);
        assertEquals(1040, fewest, 60);
    }

    @ParameterizedTest @CsvSource({"0.150, 0.004, 535", "0.060, 0.012, 650"})
    void theSlowestDrawsEveryOtherPictureSoThatMoreOfItIsLeft(double pixels, double shapes, int about) {
        play(300, pixels, shapes, 0.004);
        play(600, pixels, shapes, 0.004);
        assertEquals(0, late);
        assertEquals(300, scenes);
        assertEquals(about, fewest, about * 0.1);
    }

    @Test void whereFewerPixelsWouldNotHelpTheSceneKeepsThemAll() {
        play(300, 0.003, 0.040, 0.004);
        assertTrue(timed > 0);
        play(1, 0.003, 0.040, 0.004);
        assertEquals(HEIGHT, fewest);
    }

    @Test void aSlowGameNeverChangesTheScene() {
        play(600, 0.003, 0.002, 0.030);
        assertEquals(5, timed);
        assertEquals(HEIGHT, fewest);
    }

    @Test void noSceneGetsTooSmallToMakeOut() {
        play(600, 2, 0.002, 0.004);
        play(1, 2, 0.002, 0.004);
        assertEquals(360, fewest, 1);
        assertEquals(200, pace.lines(320, 200));
    }
}
