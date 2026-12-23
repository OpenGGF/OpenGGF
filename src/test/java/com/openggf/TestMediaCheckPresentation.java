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
