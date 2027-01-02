package com.openggf.game.sonic2.specialstage;

import com.openggf.game.sonic2.specialstage.look.LookPace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plays pictures on pretend devices with a screen of 2560 by 1440. */
class TestLookPace {
    private static final int WIDTH = 2560, HEIGHT = 1440;

    private final LookPace pace = new LookPace();
    /** Whether a picture that misses its turn waits for the screen's next one. */
    private boolean waits = true;
    private double moment;
    private int late, timed, fewest;

    /**
     * @param pixels seconds that all the pixels of a full scene take, {@code shapes} those of a scene of any size, and
     *               {@code game} what the game needs before it
     */
    private void play(int pictures, double pixels, double shapes, double game) {
        late = timed = 0;
        fewest = HEIGHT;
        for (int i = 0; i < pictures; i++) {
            pace.picture(moment);
            int lines = pace.lines(WIDTH, HEIGHT);
            fewest = Math.min(fewest, lines);
            double share = (double) lines / HEIGHT, drawing = shapes + pixels * share * share;
            if (pace.timing()) {
                timed++;
                pace.took(drawing, (double) WIDTH * HEIGHT * share * share);
            }
            double turns = Math.max(1, (game + drawing) * 60);
            if (turns > 1) late++;
            moment += (waits ? Math.ceil(turns) : turns) / 60;
        }
    }

    @Test void aDeviceThatKeepsUpDrawsEverythingAndIsNeverTimed() {
        for (int hiccups = 0; hiccups < 20; hiccups++) {
            play(60, 0.010, 0.002, 0.004);
            assertEquals(0, timed);
            assertEquals(HEIGHT, fewest);
            moment += 3;
        }
    }

    @ParameterizedTest @CsvSource({"0.040, true, 500", "0.040, false, 500", "0.013, true, 900", "0.013, false, 900"})
    void aSlowDeviceGetsAsManyPixelsAsItCanDrawInTime(double pixels, boolean waits, int atLeast) {
        this.waits = waits;
        play(100, pixels, 0.003, 0.004);
        play(1200, pixels, 0.003, 0.004);
        assertEquals(0, late);
        assertEquals(0, timed);
        assertTrue(fewest > atLeast, "far fewer lines than it can draw: " + fewest);
    }

    @Test void whereFewerPixelsWouldNotHelpTheSceneKeepsThemAll() {
        play(100, 0.003, 0.012, 0.020);
        assertEquals(8, timed);
        play(500, 0.003, 0.012, 0.020);
        assertEquals(0, timed);
        assertEquals(HEIGHT, fewest);
    }

    @Test void aSlowGameNeverChangesTheScene() {
        play(600, 0.003, 0.002, 0.030);
        assertEquals(4, timed);
        assertEquals(HEIGHT, fewest);
    }

    @Test void theSlowestStillGetsAsMuchAsTheGamesOwnPictureHas() {
        play(3000, 2, 0.002, 0.004);
        play(1, 2, 0.002, 0.004);
        assertEquals(225, fewest, 2);
        assertEquals(200, pace.lines(320, 200));
    }
}
