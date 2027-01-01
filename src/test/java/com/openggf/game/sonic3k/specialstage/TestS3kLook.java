package com.openggf.game.sonic3k.specialstage;

import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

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

    private static S3kLookMotion.View view(int update) {
        // A full quarter turn in 16 updates followed by 16 pointing straight.
        int angle = (64 * (update / 32) + 4 * Math.min(16, update % 32)) & 255;
        return new S3kLookMotion.View(update, update / 16.0 % 32, 0, angle, 0, 160, 170, 0, 0);
    }
}
