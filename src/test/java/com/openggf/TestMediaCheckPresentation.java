package com.openggf;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the media check screen paints: late enough not to flash, at most 30 times a second, ending full. */
class TestMediaCheckPresentation {
    private long now;
    private final List<Double> painted = new ArrayList<>();
    private final MediaCheckPresentation screen = new MediaCheckPresentation(() -> now,
            (name, fraction) -> {
                assertEquals("Sonic CD", name);
                painted.add(fraction);
            });

    @Test
    void aFastCheckShowsNothing() {
        screen.begin("Sonic CD");
        screen.checked(0);
        now = MediaCheckPresentation.SHOW_AFTER_NANOS - 1;
        screen.checked(0.9);
        screen.checked(1);
        assertTrue(painted.isEmpty());
        assertFalse(screen.shown());
    }

    @Test
    void aSlowCheckPaintsAtMostThirtyTimesASecondAndEndsOnAFullMeter() {
        screen.begin("Sonic CD");
        screen.checked(0);
        int calls = 0;
        for (now = 0; now <= 2_000_000_000L; now += 1_000_000L) {
            screen.checked(Math.min(0.99, now / 2_000_000_000.0));
            calls++;
        }
        screen.checked(1);
        assertTrue(calls > 1_000);
        // 1.75 s shown at 30 frames a second, plus the first frame and the full meter.
        assertTrue(painted.size() <= 1 + 53 + 1, "painted " + painted.size() + " frames");
        assertTrue(painted.size() >= 50, "painted " + painted.size() + " frames");
        assertEquals(1.0, painted.getLast());
        for (int i = 1; i < painted.size(); i++) assertTrue(painted.get(i) >= painted.get(i - 1));
    }

    @Test
    void slowFramesAreSpacedSoDrawingTakesAboutTwoPercentOfTheCheck() {
        long[] clock = {0};
        List<Long> paintedAt = new ArrayList<>();
        var slow = new MediaCheckPresentation(() -> clock[0], (name, fraction) -> {
            paintedAt.add(clock[0]);
            clock[0] += 5_000_000L; // software rendering: 5 ms a frame
        });
        slow.begin("Sonic CD");
        for (clock[0] = 0; clock[0] < 4_000_000_000L; clock[0] += 1_000_000L) slow.checked(clock[0] / 4e9);
        slow.checked(1);
        long drawing = paintedAt.size() * 5_000_000L;
        assertTrue(drawing <= 0.03 * 4_000_000_000L, paintedAt.size() + " frames took " + drawing / 1e6 + " ms");
        for (int i = 2; i < paintedAt.size() - 1; i++) {
            assertTrue(paintedAt.get(i) - paintedAt.get(i - 1) >= 245_000_000L, "frames at least 49 costs apart");
        }
    }

    @Test
    void oneSlowFrameDoesNotStallTheMeter() {
        long[] clock = {0};
        List<Long> paintedAt = new ArrayList<>();
        var screen = new MediaCheckPresentation(() -> clock[0], (name, fraction) -> {
            paintedAt.add(clock[0]);
            clock[0] += paintedAt.size() == 1 ? 400_000_000L : 1_000_000L; // the first frame loads resources
        });
        screen.begin("Sonic CD");
        for (clock[0] = 0; clock[0] < 3_000_000_000L; clock[0] += 1_000_000L) screen.checked(clock[0] / 3e9);
        for (int i = 1; i < paintedAt.size(); i++) {
            assertTrue(paintedAt.get(i) - paintedAt.get(i - 1) <= MediaCheckPresentation.MAX_FRAME_NANOS + 401_000_000L,
                    "gap before frame " + i);
        }
        assertTrue(paintedAt.size() >= 10, "painted " + paintedAt.size());
    }

    @Test
    void progressNeverRunsBackwardsOrPastTheEnd() {
        screen.begin("Sonic CD");
        now = MediaCheckPresentation.SHOW_AFTER_NANOS;
        screen.checked(0.5);
        now += 1_000_000_000L;
        screen.checked(0.25);
        now += 1_000_000_000L;
        screen.checked(7);
        assertEquals(List.of(0.5, 0.5, 1.0), painted);
    }

    @Test
    void nothingPaintsAfterClose() {
        screen.begin("Sonic CD");
        now = MediaCheckPresentation.SHOW_AFTER_NANOS;
        screen.checked(0.5);
        screen.close();
        now += 1_000_000_000L;
        screen.checked(1);
        screen.begin("Sonic CD");
        screen.checked(1);
        assertEquals(List.of(0.5), painted);
    }

    @Test
    void theMeterFillsInWholePixelsInsideItsEdge() {
        assertEquals(0, MediaCheckPresentation.filledWidth(160, 0));
        assertEquals(79, MediaCheckPresentation.filledWidth(160, 0.5));
        assertEquals(158, MediaCheckPresentation.filledWidth(160, 1));
        assertEquals(160, MediaCheckPresentation.barWidth(320));
        assertEquals(160, MediaCheckPresentation.barWidth(528));
    }
}
