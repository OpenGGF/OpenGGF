package com.openggf.platform;

import java.util.Arrays;

/** Optional live-thread measurements. Samples never feed back into engine pacing. */
public abstract class FrameDiagnostics {
    public enum Phase {
        UPDATE, AUDIO, CAPTURE, DORMANT, DRAW, SWAP, SWAP_GAP, CPU, GPU,
        DRAW_TEXTURE, DRAW_BUFFER, DRAW_SUBMIT, DRAW_OVERLAY, DRAW_OTHER, CPU_ONE_UPDATE, SWAP_WALL,
        SWAP_OFF_CPU, ENGINE_WAIT, UPDATE_WALL, DRAW_WALL
    }

    // 100 us upper bounds through 250 ms, then an explicit overflow bucket.
    private static final int OVERFLOW = 2501;
    private static final Phase[] PHASES = Phase.values();
    private final int[][] buckets = new int[PHASES.length][OVERFLOW + 1];
    private final int[] counts = new int[PHASES.length];
    private final Thread owner = Thread.currentThread();
    private long windowStart;
    private long previousSwap;

    public static FrameDiagnostics current() {
        PlatformHost host = PlatformRuntime.host();
        return host == null ? null : host.diagnostics();
    }

    public void startup(String phase) { }

    public final void sample(Phase phase, long nanos) {
        if (Thread.currentThread() != owner) return;
        int index = phase.ordinal();
        int bin = nanos > 250_000_000L ? OVERFLOW : (int) ((Math.max(0, nanos) + 99_999) / 100_000);
        buckets[index][bin]++;
        counts[index]++;
        if (phase == Phase.UPDATE || phase == Phase.DRAW) work(nanos);
    }

    public void iteration(int hz) { }

    protected void work(long nanos) { }

    public final void swapCompleted(long now) {
        if (previousSwap != 0) sample(Phase.SWAP_GAP, now - previousSwap);
        previousSwap = now;
    }

    public final void restart(long now) {
        previousSwap = 0;
        windowStart = now;
        Arrays.fill(counts, 0);
        for (int[] histogram : buckets) Arrays.fill(histogram, 0);
    }

    public final boolean due(long now) { return now - windowStart >= 5_000_000_000L; }

    final int sampleCount(Phase phase) { return counts[phase.ordinal()]; }

    final int upperMicros(Phase phase, int percent) {
        int index = phase.ordinal();
        if (counts[index] == 0) return 0;
        long remaining = (counts[index] * (long) percent + 99) / 100;
        for (int i = 0; i < OVERFLOW; i++) {
            remaining -= buckets[index][i];
            if (remaining <= 0) return i * 100;
        }
        return OVERFLOW * 100;
    }

    final String percentile(int index, int percent) {
        int value = upperMicros(PHASES[index], percent);
        return value == OVERFLOW * 100 ? ">250000" : Integer.toString(value);
    }

    /** Allocation is confined to the periodic report, never individual samples. */
    public final void report(long now, String context) {
        StringBuilder line = new StringBuilder(context).append(" spanMs=").append((now - windowStart) / 1_000_000)
                .append(" n:p50/p95/p99(us)");
        for (Phase phase : PHASES) {
            int i = phase.ordinal();
            if (counts[i] == 0) continue;
            line.append(' ').append(phase).append('=').append(counts[i]).append(':')
                    .append(percentile(i, 50)).append('/').append(percentile(i, 95))
                    .append('/').append(percentile(i, 99));
            counts[i] = 0;
            Arrays.fill(buckets[i], 0);
        }
        windowStart = now;
        publish(line.toString());
    }

    protected abstract void publish(String summary);
}
