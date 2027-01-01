package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.game.internal.SpecialStageDisplays;
import com.openggf.game.internal.SpecialStageDisplays.Shown;
import com.openggf.graphics.PixelFont;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** What the performance panel says about a special stage, with a made-up clock and graphics chip. */
class TestSpecialStageMeter {
    private static final long TURN = 1_000_000_000 / 60;
    private final PerformanceProfiler profiler = PerformanceProfiler.getInstance();
    private final SpecialStageMeter meter = new SpecialStageMeter(profiler, this::clock);
    private PresentationOffscreenTestContext context;
    private long now = TURN, work;
    private boolean asked;
    private int waits;
    private Shown shown = new Shown("MODERN", 1060, 449, 1, false);

    @BeforeEach
    void open() {
        context = PresentationOffscreenTestContext.openConfigured(16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
        profiler.setEnabled(true);
        profiler.reset();
    }

    @AfterEach
    void close() {
        profiler.reset();
        context.close();
    }

    @Test
    void aHiddenPanelNeverHoldsTheGameUp() {
        play(120, false, 10);
        assertEquals(0, waits);
        assertEquals(List.of(), sections());
    }

    @Test
    void everyDisplayIsTimedOnceASecond() {
        play(119, true, 10);
        assertEquals(2, waits);
        assertEquals(List.of("Modern 1060x449", "gpu 10.0ms"), meter.lines(displays));
        assertEquals(List.of("display", "gpu wait"), sections());
        shown = new Shown("ORIGINAL", 0, 0, 1, false);
        play(60, true, 2);
        assertEquals(List.of("Original", "gpu 2.0ms"), meter.lines(displays));
        // Sonic 1's maze has no displays to choose from.
        assertEquals(List.of("gpu 2.0ms"), meter.lines(null));
        play(1, false, 2);
        assertEquals(List.of("Original"), meter.lines(displays), "an old time stays");
    }

    /** Every second picture is only a copy of the one before. */
    @Test
    void aSceneThatLastsForTwoPicturesIsTimedWhenItIsDrawn() {
        shown = new Shown("3D_HIGH", 1600, 720, 2, false);
        play(119, true, 1, 24);
        assertEquals(List.of("3D (H) 1600x720", "every 2nd picture", "gpu 24.0ms"), meter.lines(displays));
        play(60, true, 24, 1);
        assertEquals("gpu 24.0ms", meter.lines(displays).getLast());
    }

    @Test
    void aDisplayThatTimesItselfIsLeftAlone() {
        shown = new Shown("MODERN", 3200, 1357, 1, true);
        play(120, true, 10);
        assertEquals(0, waits);
        assertEquals(List.of("Modern 3200x1357", "gpu finding size"), meter.lines(displays));
        for (String line : List.of("Modern 3200x1357", "gpu finding size", "every 2nd picture")) {
            assertTrue(new PixelFont().measureWidth(line, 0.5f) <= 85, line + " is wider than the panel");
        }
    }

    /** @param busy milliseconds that the chip needs for one picture after the other, over and over */
    private void play(int pictures, boolean panel, int... busy) {
        for (int i = 0; i < pictures; i++) {
            long turn = now;
            int picture = i;
            profiler.beginFrame();
            meter.draw(displays, panel, () -> work = busy[picture % busy.length] * 1_000_000L);
            profiler.endFrame();
            work = 0;
            asked = false;
            now = Math.max(now, turn + TURN);
        }
    }

    /** Whoever asks twice with work on the chip has waited for it in between. */
    private long clock() {
        if (work > 0 && asked) {
            waits++;
            now += work;
            work = 0;
        }
        asked = work > 0;
        return now;
    }

    private List<String> sections() {
        return profiler.getSnapshot().getSectionsSortedByName().stream().map(section -> section.name()).toList();
    }

    private final SpecialStageDisplays displays = new SpecialStageDisplays() {
        @Override public SonicConfiguration displaySetting() { return SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY; }
        @Override public boolean smooth() { return true; }
        @Override public void displayClock(LongSupplier nanoseconds) { }
        @Override public Shown shown() { return shown; }
    };
}
