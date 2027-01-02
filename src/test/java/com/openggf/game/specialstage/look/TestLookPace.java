package com.openggf.game.specialstage.look;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plays pictures on pretend devices with a screen of 2560 by 1440. */
class TestLookPace {
    private static final int WIDTH = 2560, HEIGHT = 1440;
    private static final double ALL = (double) WIDTH * HEIGHT, TURN = 1 / 60.0;
    /** What the chip does for every picture besides the scene, in seconds. */
    private static final double REST = 0.002;

    private LookPace pace = new LookPace();
    /** Whether a picture that misses its turn waits for the screen's next one. */
    private boolean waits = true;
    /** A chip may choose another speed for every size. It is up to this much slower for some of them. */
    private double restless;
    private final Random random = new Random(1);
    private final Chip chip = new Chip();
    /** When the game starts its next picture, and when the last one was on the screen. */
    private double time, shown;
    private int late, timed, fewest, scenes;

    /** Does one thing after another, and may save power. */
    private static final class Chip {
        /** A chip that saves power looks this often whether it could do with a lower speed or needs a higher one. */
        double watch = Double.POSITIVE_INFINITY;
        double speed = 1, limit = 1;
        private double time, looked, busy;

        /** When it has done work that would take it so many seconds at full speed. */
        double done(double from, double work) {
            pass(from, false);
            while (work > 1e-12) {
                double end = Math.min(looked + watch, time + work / speed);
                work -= (end - time) * speed;
                pass(end, true);
            }
            return time;
        }

        private void pass(double until, boolean working) {
            while (time < until) {
                double end = Math.min(looked + watch, until);
                if (working) busy += end - time;
                time = end;
                if (time < looked + watch) return;
                double share = busy / watch;
                speed = Math.clamp(speed * (share > 0.9 ? 1.5 : share < 0.7 ? 0.85 : 1), 0.15, limit);
                looked = time;
                busy = 0;
            }
        }
    }

    /**
     * The game is one picture ahead of the screen: it starts as soon as the last but one is on it.
     *
     * @param pixels seconds that all the pixels of a full scene take the chip, {@code shapes} what it has to do at any size,
     *               and {@code game} what the game needs besides
     */
    private void play(int pictures, double pixels, double shapes, double game) {
        late = timed = scenes = 0;
        fewest = HEIGHT;
        double slower = 1;
        for (int i = 0, before = 0; i < pictures; i++) {
            int lines = pace.lines(WIDTH, HEIGHT);
            fewest = Math.min(fewest, lines);
            if (lines != before) slower = 1 + restless * random.nextDouble();
            before = lines;
            double began = time;
            time += game;
            if (i % pace.turns() == 0) {
                scenes++;
                double share = (double) lines / HEIGHT * lines / HEIGHT, scene = (shapes + pixels * share) * slower;
                if (pace.timing()) {
                    timed++;
                    int times = pace.times();
                    double idle = Math.max(time, chip.time);
                    time = chip.done(time, scene * times);
                    pace.took((time - idle) / times, ALL * share, ALL);
                } else {
                    chip.done(time, scene);
                }
            }
            double due = shown + TURN, done = Math.max(due, chip.done(time, REST));
            if (waits) done = due + Math.ceil((done - due) / TURN - 1e-6) * TURN;
            time = Math.max(time, shown);
            shown = done;
            double turns = (time - began) / TURN;
            if (shown > due + 1e-6) late++;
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
        chip.watch = 0.1;
        chip.speed = 0.25;
        play(200, 0.010, 0.002, 0.004);
        assertTrue(late > 3, "too few late pictures to tell: " + late);
        assertEquals(0, timed);
        assertEquals(HEIGHT, fewest);
    }

    /** The time for all pixels and for the shapes, and how many lines of 1440 there is time for. */
    @ParameterizedTest @CsvSource({"0.040, 0.003, true, 710", "0.040, 0.003, false, 710", "0.014, 0.003, true, 1130", "0.020, 0.003, false, 970",
            "0.060, 0.006, true, 470"})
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

    /** On a real phone two sizes that were nearly the same once seemed to show that fewer pixels do not help at all. */
    @ParameterizedTest @CsvSource({"0.018, 0.003, 930", "0.025, 0.002, 840", "0.040, 0.003, 620"})
    void aChipThatChangesItsSpeedIsNotTakenForAWorseOne(double pixels, double shapes, int about) {
        restless = 0.25;
        for (int i = 0; i < 300; i++) {
            pace = new LookPace();
            play(150, pixels, shapes, 0.004);
            play(1, pixels, shapes, 0.004);
            assertEquals(1, pace.turns(), "turns for a picture, device " + i);
            assertTrue(fewest > about * 0.7, fewest + " lines, device " + i);
            // It gets hot.
            play(300, pixels * 1.25, shapes * 1.25, 0.004);
            play(1, pixels * 1.25, shapes * 1.25, 0.004);
            assertEquals(1, pace.turns(), "turns for a picture, hot device " + i);
            assertTrue(fewest > about * 0.4, fewest + " lines, hot device " + i);
        }
    }

    @Test void aDeviceThatHasCooledDownGetsItsPixelsBackWhereNobodySeesIt() {
        play(200, 0.040, 0.003, 0.004);
        play(600, 0.014, 0.003, 0.004);
        assertEquals(710, pace.lines(WIDTH, HEIGHT), 40, "lines while it is seen");
        pace.again();
        play(40, 0.014, 0.003, 0.004);
        pace.seen();
        play(600, 0.014, 0.003, 0.004);
        assertEquals(1040, fewest, 60);
        assertEquals(0, late + timed);
    }

    /**
     * The chip of a phone runs no faster than it has to, and when it is hot it cannot. What it is given must go by what it can
     * do: a real phone that had grown hot once drew a small scene every other time because it had timed its chip half asleep.
     */
    @ParameterizedTest @CsvSource({"1.00, 0.007, 0.002, 1440", "0.47, 0.003, 0.001, 1440", "0.47, 0.008, 0.001, 1060", "0.47, 0.015, 0.002, 680"})
    void aChipThatSavesPowerIsJudgedByWhatItCanDo(double limit, double pixels, double shapes, int about) {
        chip.watch = 0.01;
        play(600, pixels, shapes, 0.004);
        chip.limit = limit;
        play(600, pixels, shapes, 0.004);
        play(1200, pixels, shapes, 0.004);
        assertEquals(1, pace.turns());
        assertEquals(about, fewest, about * 0.07);
        assertTrue(late < 12, late + " of 1200 pictures late");
        // It has cooled down, and dozes. Behind the white screen it is woken.
        chip.limit = 1;
        chip.watch = 0.1;
        chip.speed = 0.3;
        pace.again();
        play(40, pixels, shapes, 0.004);
        pace.seen();
        play(600, pixels, shapes, 0.004);
        assertEquals(Math.min(HEIGHT, HEIGHT * Math.sqrt((0.0105 - shapes) / pixels)), fewest, 30, "lines once it has cooled down");
        assertEquals(0, late + timed);
    }

    @ParameterizedTest @CsvSource({"0.200, 0.004, 500", "0.060, 0.012, 650"})
    void theSlowestDrawsEveryOtherPictureSoThatMoreOfItIsLeft(double pixels, double shapes, int about) {
        for (boolean first : new boolean[] {true, false}) {
            play(300, pixels, shapes, 0.004);
            pace.seen();
            play(600, pixels, shapes, 0.004);
            assertEquals(0, late);
            assertEquals(300, scenes);
            assertEquals(about, fewest, about * (first ? 0.3 : 0.1));
            pace.again();
        }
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
