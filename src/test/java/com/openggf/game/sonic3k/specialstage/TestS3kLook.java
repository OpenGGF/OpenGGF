package com.openggf.game.sonic3k.specialstage;

import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class TestS3kLook {
    @Test
    void samePictureOnOpeningAndAfterRunning() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(800, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            S3kLookCheck.run();
        }
    }

    @Test
    void theBallKeepsRollingAndTurningThroughUnevenUpdates() {
        double[] drawLate = {0, .0031, .0004, .0018, .0034};
        double[] updateLate = {0, 0, .008, 0, .004, 0, 0, 0, .020, 0, .004, 0, 0};
        for (int hz : new int[]{60, 120, 144}) {
            var motion = new S3kLookMotion();
            int next = 0;
            double expected = 60.0 / hz;
            S3kLookMotion.View previous = null;
            for (int frame = 0; frame < hz * 10; frame++) {
                double now = frame / (double) hz + drawLate[frame % drawLate.length];
                while (next / 60.0 + updateLate[next % updateLate.length] <= now) {
                    motion.accept(view(next++), now);
                }
                var shown = motion.show(now);
                assertSame(shown, motion.show(now), "two views of one instant");
                if (frame > hz * 2) {
                    double travel = Math.IEEEremainder(shown.x() - previous.x(), 32) * 16;
                    double turn = Math.IEEEremainder(shown.angle() - previous.angle(), 256) / 4;
                    assertEquals(expected, travel, .05 * expected, hz + " Hz, picture " + frame);
                    assertTrue(turn >= -1e-10 && turn <= expected * 1.16,
                            "a turn jumped or went backwards at " + hz + " Hz, picture " + frame);
                    int phase = (int) (frame * expected) % 32;
                    if (phase >= 4 && phase <= 15) assertTrue(turn > .94 * expected);
                    if (phase >= 20) assertEquals(0, turn, 1e-10);
                    assertEquals(0, Math.IEEEremainder(frame * expected - shown.x() * 16, 32 * 16), .6);
                }
                previous = shown;
            }
        }
    }

    @Test
    void pauseStepAndRewindDoNotExtrapolate() {
        var motion = new S3kLookMotion();
        motion.accept(view(253), 0);
        motion.accept(view(254), 1.0 / 60);
        var held = motion.show(.022);
        double phase = motion.fraction();
        motion.paused(true);
        assertEquals(held, motion.show(.042));
        assertEquals(held, motion.show(1));
        assertEquals(phase, motion.fraction());
        motion.accept(view(255), 2);
        assertEquals(view(255), motion.show(2));
        assertEquals(0, motion.fraction());
        motion.paused(false);
        motion.accept(view(5), 3);
        assertEquals(view(5), motion.show(3));
    }

    @Test
    void aSphereTurnsRedBehindTheRunnerAtEverySpeedAndBackAgainInARewind() {
        int cell = 5 * GRID_SIZE + 7;
        for (int step : new int[]{16, 20, 24, 32, -16, -20, -24, -32}) for (int turn : new int[]{0, 16}) {
            var grid = new Sonic3kSpecialStageGrid();
            var queue = new Sonic3kSpecialStageCollisionQueue();
            var motion = new S3kLookMotion();
            grid.setCellByIndex(cell, CELL_BLUE);
            var views = new ArrayList<S3kLookMotion.View>();
            var stages = new ArrayList<Sonic3kSpecialStageSnapshot.CollisionQueueSnapshot>();
            var types = new ArrayList<Integer>();
            var seen = new ArrayList<Double>();
            // From just before the sphere until it's below the picture, also with a turn on top of it.
            int x = 7 * 256 - 9 * step, y = 5 * 256, wait = turn;
            double speed = Math.abs(step) / 16.0;
            for (int i = 0; Math.abs(x - 7 * 256) < 192 || i < 9; i++) {
                if (x >> 8 == 7 && (x & CELL_ALIGN_MASK) == 0 && wait > 0) wait--;
                else x += step;
                if ((x + 128) >> 8 == 7 && grid.getCellByIndex(cell) == CELL_BLUE) queue.addBlueSphere(cell);
                queue.update(grid, null, x, y);
                types.add(grid.getCellByIndex(cell));
                stages.add(queue.captureRewindSnapshot());
                views.add(new S3kLookMotion.View(i, S3kLookMotion.position(x, 1), S3kLookMotion.position(y, 0), 64, 0, 0, 0, 0, 0));
                motion.accept(views.get(i), i / 60.0);
                if (types.get(i) == CELL_TOUCHED) motion.touched(cell, queue.age(cell));
                motion.show(i / 60.0);
                seen.add(motion.change(types.get(i), cell, queue.age(cell), speed));
                String at = step + " a step, turning for " + turn + ", " + (x - 7 * 256) + " from the middle: " + seen;
                if (i > 0) assertTrue(seen.get(i) >= seen.get(i - 1) - .01, "went back at " + at);
                boolean passed = step > 0 ? x >= 7 * 256 + 32 : x < 7 * 256;
                if (!passed) assertTrue(seen.get(i) <= .5, "red underfoot at " + at);
                if (types.get(i) == CELL_RED) assertTrue(seen.get(i) >= .5, "later than the stage at " + at);
                assertEquals(1, motion.change(CELL_RED, cell + 1, 0, speed), "a sphere that starts out red");
            }
            assertTrue(seen.getLast() > .9, "out of view before it was red, " + step + " a step: " + seen);
            for (int i = seen.size() - 1; i >= 0; i--) {
                queue.restoreRewindSnapshot(stages.get(i));
                motion.reset();
                motion.accept(views.get(i), 9 - i / 60.0);
                if (types.get(i) == CELL_TOUCHED) motion.touched(cell, queue.age(cell));
                assertEquals(seen.get(i), motion.change(types.get(i), cell, queue.age(cell), speed), .06, step + " a step, back at update " + i);
            }
            assertEquals(1, motion.change(CELL_RED, cell, 0, speed), "touched earlier this time, with another display");
        }
    }

    private static S3kLookMotion.View view(int update) {
        // A full quarter turn in 16 updates followed by 16 pointing straight.
        int angle = (64 * (update / 32) + 4 * Math.min(16, update % 32)) & 255;
        return new S3kLookMotion.View(update, update / 16.0 % 32, 0, angle, 0, 160, 170, 0, 0);
    }
}
