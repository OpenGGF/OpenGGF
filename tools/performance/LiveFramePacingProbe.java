package com.openggf;

import com.openggf.configuration.DisplayPacing;

import java.util.Arrays;
import java.util.Locale;

/**
 * Replays controlled update and drawing costs through the live scheduler.
 * Inputs are the display and workload matrix below. CSV timings are simulated
 * host time, independent of machine speed. No ROM, renderer or audio device.
 * Origin: 2026-12-20 Android slowdown investigation. See tools/README.md.
 */
public final class LiveFramePacingProbe implements LiveFrameRuntime.Owner {
    private static final long SECOND = 1_000_000_000L;
    private static final long MS = 1_000_000L;

    private record Display(int region, int cap, int panel, boolean blocking, boolean regulated,
                           boolean auto, boolean interpolate, DisplayPacing pacing, long wakeDelay) {
        void run() {
            for (int total : new int[]{8, 15, 17, 18, 20, 22, 25, 30, 34, 40, 45, 50, 70}) {
                sample("steady", 2, total - 2, 0);
            }
            for (String kind : new String[]{"once", "hitch", "burst"}) {
                for (int extra : new int[]{12, 17, 25, 42, 80, 260}) sample(kind, 2, 6, extra);
            }
            for (int tick : new int[]{5, 10, 14, 18, 25, 32, 50}) sample("cpu", tick, 5, 0);
            sample("optional", 2, 4, 0);
        }

        void sample(String kind, int updateMs, int drawMs, int extraMs) {
            new LiveFramePacingProbe(this, kind, updateMs, drawMs, extraMs).measure();
        }
    }

    public static void main(String[] args) {
        System.out.println("case,hz,cap,panel,blocking,regulated,automatic,interpolation,pacing,wakeDelayNs,"
                + "updateMs,drawMs,extraMs,seconds,updatesPerSecond,picturesPerSecond,discardedMs,"
                + "extraUpdates,p95PictureGapMs,maxPictureGapMs,startCadence,endCadence,reason");
        for (boolean block : new boolean[]{false, true}) {
            for (int panel : new int[]{50, 59, 60, 90, 120, 144}) {
                int cap = panel == 59 ? 60 : panel;
                new Display(60, cap, panel, block, true, true, false, DisplayPacing.AUTO, 0).run();
                new Display(60, cap, panel, block, true, true, true, DisplayPacing.AUTO, 0).run();
                new Display(60, cap, panel, block, true, true, false, DisplayPacing.AUTO, 340_000).run();
            }
            new Display(60, 60, 60, block, false, true, false, DisplayPacing.AUTO, 0).run();
            new Display(60, 60, 60, block, true, true, false, DisplayPacing.EXACT, 0).run();
            new Display(60, 60, 60, block, true, false, false, DisplayPacing.AUTO, 0).run();
            new Display(50, 50, 50, block, true, true, false, DisplayPacing.AUTO, 0).run();
            new Display(50, 60, 60, block, true, true, false, DisplayPacing.AUTO, 0).run();
            new Display(60, 30, 60, block, true, false, false, DisplayPacing.AUTO, 0).run();
            new Display(60, 20, 60, block, true, false, false, DisplayPacing.AUTO, 0).run();
            new Display(60, 144, 240, block, true, false, true, DisplayPacing.EXACT, 0).run();
        }
        new Display(60, 60, 0, false, true, true, false, DisplayPacing.AUTO, 0).run();
    }

    private final Display display;
    private final String kind;
    private final int updateMs, drawMs, extraMs;
    private final double refresh;
    private final LiveFrameRuntime.HostState host;
    private final LiveFrameRuntime runtime;
    private long now = SECOND, start, lastSwap;
    private int interval, spikes, ticks, pictures, extraUpdates;
    private final long[] gaps = new long[20 * 240];
    private int gapCount;

    private LiveFramePacingProbe(Display d, String kind, int updateMs, int drawMs, int extraMs) {
        display = d;
        this.kind = kind;
        this.updateMs = updateMs;
        this.drawMs = drawMs;
        this.extraMs = extraMs;
        refresh = d.panel == 59 ? 60_000.0 / 1001 : d.panel;
        host = new LiveFrameRuntime.HostState(d.region, d.cap, true, false, this, false, false,
                d.pacing, new DisplayOutput(1, d.panel), d.regulated, d.interpolate, false, d.auto);
        runtime = new LiveFrameRuntime(this, () -> now);
    }

    @Override public LiveFrameRuntime.HostState hostState() { return host; }
    @Override public void serviceDevice() {}
    @Override public void swapInterval(int interval) { this.interval = interval; }

    @Override public boolean tick(boolean history) {
        ticks++;
        now += (updateMs + (history && kind.equals("optional") ? 3 : 0)) * MS;
        return true;
    }

    @Override public boolean draw(LivePictureRequest picture) {
        pictures++;
        if (start != 0) {
            long elapsed = now - start;
            boolean spike = switch (kind) {
                case "once" -> spikes == 0 && elapsed >= SECOND;
                case "hitch" -> elapsed >= (spikes + 1L) * SECOND / 2;
                case "burst" -> elapsed < 5 * SECOND;
                default -> false;
            };
            if (spike) {
                now += extraMs * MS;
                spikes++;
            }
            if (kind.equals("optional") && elapsed < 5 * SECOND) now += (ticks % 3 == 0 ? 9 : 8) * MS;
        }
        now += drawMs * MS;
        return true;
    }

    @Override public void swap() {
        if (display.blocking) {
            // First vblank after submission, respecting the requested interval.
            long next = (long) Math.floor((now - SECOND) * refresh / SECOND) + 1;
            if (lastSwap > 0) next = Math.max(next, Math.round((lastSwap - SECOND) * refresh / SECOND) + interval);
            now = SECOND + Math.round(next * SECOND / refresh);
        }
        if (start != 0 && lastSwap > start) gaps[gapCount++] = now - lastSwap;
        lastSwap = now;
    }

    private void step() {
        var frame = runtime.iterate();
        if (start != 0) extraUpdates += Math.max(0, frame.services() - 1);
        if (frame.wakeAtNanos() > now) now = frame.wakeAtNanos() + display.wakeDelay;
    }

    private void measure() {
        while (now < 6 * SECOND) step();
        start = now;
        var before = runtime.statistics();
        while (now - start < 20 * SECOND) step();
        var after = runtime.statistics();
        if (ticks != after.services() || pictures != after.pictures() || pictures != after.swaps()) {
            throw new AssertionError(after);
        }
        double span = (now - start) / (double) SECOND;
        Arrays.sort(gaps, 0, gapCount);
        System.out.printf(Locale.ROOT, "%s,%d,%d,%d,%b,%b,%b,%b,%s,%d,%d,%d,%d,%.6f,%.4f,%.4f,%.3f,%d,%.3f,%.3f,%s,%s,%s%n",
                kind, display.region, display.cap, display.panel, display.blocking, display.regulated,
                display.auto, display.interpolate, display.pacing, display.wakeDelay,
                updateMs, drawMs, extraMs, span, (ticks - before.services()) / span,
                (pictures - before.pictures()) / span, (after.discardedWallNanos() - before.discardedWallNanos()) / 1e6,
                extraUpdates, gaps[(int) (gapCount * .95)] / 1e6, gaps[gapCount - 1] / 1e6,
                before.cadence(), after.cadence(), after.reason());
    }
}
