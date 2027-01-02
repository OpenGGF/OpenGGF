package com.openggf;

import com.openggf.debug.PerformanceProfiler;
import com.openggf.game.internal.SpecialStageDisplays;
import com.openggf.graphics.GpuStopwatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * What the performance panel says about a special stage: the display on the screen, how many pixels its scene has, and
 * how long the processor and the graphics chip take for it. Every display is measured in the same way, so they compare.
 */
final class SpecialStageMeter {
    private static final long INTERVAL = 1_000_000_000;
    private final PerformanceProfiler profiler;
    private final LongSupplier clock;
    private long next;
    /** Pictures left to time. Where one scene lasts for two pictures, only one of them is any work. */
    private int left;
    private double longest, gpu = Double.NaN;

    SpecialStageMeter(PerformanceProfiler profiler, LongSupplier clock) {
        this.profiler = profiler;
        this.clock = clock;
    }

    /**
     * Draws the stage. While the panel is up, waits for the graphics chip once a second to time it.
     *
     * @param displays what the player can choose from, or null
     */
    void draw(SpecialStageDisplays displays, boolean panel, Runnable stage) {
        if (!panel) {
            gpu = Double.NaN;
            next = clock.getAsLong();
            stage.run();
            return;
        }
        profiler.beginSection("display");
        long now = clock.getAsLong();
        var shown = displays == null ? null : displays.shown();
        // A display that is timing itself would get in the way.
        if (now >= next && (shown == null || !shown.settling())) {
            next = now + INTERVAL;
            left = shown == null ? 1 : shown.turns();
            longest = 0;
        }
        if (left == 0) {
            stage.run();
        } else {
            var reading = GpuStopwatch.time(clock, stage);
            profiler.recordSectionTime("gpu wait", reading.heldUpNanos());
            longest = Math.max(longest, reading.seconds());
            if (--left == 0) gpu = longest;
        }
        profiler.endSection("display");
    }

    /** Short lines for the panel. */
    List<String> lines(SpecialStageDisplays displays) {
        var lines = new ArrayList<String>();
        var shown = displays == null ? null : displays.shown();
        if (shown != null) {
            String name = DisplayHotkeyToasts.specialStage(shown.display());
            lines.add(shown.width() == 0 ? name : name + " " + shown.width() + "x" + shown.height());
            if (shown.turns() > 1) lines.add("every 2nd picture");
        }
        if (shown != null && shown.settling()) lines.add("gpu finding size");
        else if (!Double.isNaN(gpu)) lines.add(String.format(Locale.ROOT, "gpu %.1fms", gpu * 1000));
        return lines;
    }
}
