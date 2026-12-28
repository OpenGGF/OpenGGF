package com.openggf;

/**
 * A slow producer can still wait for the next refresh on every submission.
 * Compare one second of paced returns with one second at interval zero.
 * This only selects the window interval. The exact service clock still owns
 * every deadline, including when EGL returns immediately.
 */
final class MobileSwapPolicy {
    enum Decision { PACED, TRIAL, KEPT, SLOW_SWAPS, NO_GAIN, RECOVERED }

    private static final long WINDOW = 1_000_000_000L;
    private long start, pacedGap;
    private int pictures, services, slowSwaps, spare;
    private Decision decision = Decision.PACED;

    Decision decision() { return decision; }

    boolean asynchronous() { return pacedGap != 0; }

    void reset() {
        clearWindow(0);
        pacedGap = 0;
        decision = Decision.PACED;
    }

    void observe(long returned, long started, long swapTime, long period, int completed) {
        if (decision == Decision.SLOW_SWAPS || decision == Decision.NO_GAIN) return;
        if (start == 0 || returned <= start || swapTime > LiveFrameRuntime.MAX_DEBT_NANOS) {
            clearWindow(returned);
            return;
        }
        pictures++;
        services += completed;
        if (swapTime >= period / 4) slowSwaps++;
        if (returned - started < period * 9 / 10) spare++;
        long span = returned - start;
        if (span < WINDOW) return;

        long gap = span / pictures;
        // Require shared pictures and repeated waits, so neither a healthy
        // blocking display nor slow CPU work alone can start a trial.
        boolean blocked = slowSwaps * 2 >= pictures;
        if (!asynchronous()) {
            if (blocked && services * 3 >= pictures * 4) {
                pacedGap = gap;
                decision = Decision.TRIAL;
            }
        } else if (blocked || gap * 10 > pacedGap * 9) {
            // A driver can clamp the interval or move the stall to drawing.
            // Don't keep trying a losing mode in the same scene.
            pacedGap = 0;
            decision = blocked ? Decision.SLOW_SWAPS : Decision.NO_GAIN;
        } else if (spare * 10 >= pictures * 9) {
            // Require headroom to avoid flapping on pictures that just miss a refresh.
            pacedGap = 0;
            decision = Decision.RECOVERED;
        } else {
            decision = Decision.KEPT;
        }
        clearWindow(returned);
    }

    private void clearWindow(long now) {
        start = now;
        pictures = services = slowSwaps = spare = 0;
    }
}
