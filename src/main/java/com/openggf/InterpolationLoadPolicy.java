package com.openggf;

/**
 * Pure host-load policy for optional interpolation in the {@code Exact} cadence.
 * It reads no clock and touches no GL, configuration, gameplay, audio or rewind state.
 *
 * <p>Required service pictures are never governed here. The runtime asks two questions:
 * whether one more window picture fits before the next service is due, and whether
 * interpolation is currently suspended. Repeated late services suspend it. Restoration
 * needs a sustained hold in which every service left room for one more draw.
 * A suspension during the probation that follows a restoration doubles the next hold.
 *
 * <p>Holds, probation and the miss window run on eligible time: host time between
 * consecutive governed observations. {@link #interrupt()} marks a gap (unfocused, paused,
 * capture, stepping, probing or a boundary) that neither counts as headroom nor ages it.
 */
final class InterpolationLoadPolicy {
    private static final long SECOND = 1_000_000_000L;
    private static final long NONE = Long.MIN_VALUE;
    /** Repeated late services within one window suspend interpolation. */
    static final int MISSES_TO_SUSPEND = 3;
    static final long MISS_WINDOW_NANOS = SECOND;
    static final long FIRST_HOLD_NANOS = 2 * SECOND;
    static final long MAX_HOLD_NANOS = 32 * SECOND;
    static final long PROBATION_NANOS = 2 * SECOND;
    /** Swap holds observed before an unknown refresh trusts its learned bound. */
    static final int LEARN_SWAPS = 8;

    /** Recent miss times in eligible time, oldest first; only the last {@link #MISSES_TO_SUSPEND} matter. */
    private final long[] misses = new long[MISSES_TO_SUSPEND];
    private int missCount;
    private boolean suspended;
    private long holdNanos = FIRST_HOLD_NANOS;
    /** Eligible time at which the current headroom streak began, or {@link #NONE} after a gap. */
    private long headroomSince = NONE;
    private long probationUntil;
    private boolean probation;
    private long eligibleNanos;
    private long lastObserved = NONE;
    private long drawNanos, swapNanos;
    /** Longest swap hold seen at this output, clamped to one region period; it never decays. */
    private long longestHoldNanos;
    private int holds;

    boolean suspended() { return suspended; }

    long holdNanos() { return holdNanos; }

    /** Host draw time of one window picture, excluding the swap. */
    void observeDraw(long nanos) { drawNanos = peak(drawNanos, nanos); }

    /** Time a window swap held after its draw completed; {@code regionPeriodNanos} separates a vblank wait from a stall. */
    void observeSwap(long nanos, long regionPeriodNanos) {
        if (nanos < 0) return;
        swapNanos = peak(swapNanos, nanos);
        longestHoldNanos = Math.max(longestHoldNanos, Math.min(nanos, regionPeriodNanos));
        holds++;
    }

    /**
     * An optional picture may start only if its draw and its swap end before the next service
     * is due. The live window always requests a swap interval of one, so a swap may hold until
     * the next vblank. With a known refresh that is at most one refresh period after the draw.
     * An unknown refresh uses the longest hold seen at this output: until {@link #LEARN_SWAPS}
     * holds are seen it assumes a whole region period, the slowest output Exact preserves
     * pictures for. Required pictures land at varying vblank phases, and any longer hold an
     * optional picture meets raises the bound for good. A recent longer hold (a compositor
     * queue or stall) replaces either bound while it decays.
     */
    boolean optionalFits(long nanosUntilService, long refreshPeriodNanos, long regionPeriodNanos) {
        long vblank = refreshPeriodNanos > 0 ? refreshPeriodNanos
                : holds < LEARN_SWAPS ? regionPeriodNanos : longestHoldNanos;
        return drawNanos + Math.max(vblank, swapNanos) < nanosUntilService;
    }

    /** One admitted service while the host permits interpolation; {@code late} is a missed service deadline. */
    void observeService(long now, boolean late) {
        long t = eligible(now);
        if (probation && t - probationUntil >= 0) {
            probation = false;
            holdNanos = FIRST_HOLD_NANOS;
        }
        if (!late) return;
        if (suspended) {
            headroomSince = t;
            return;
        }
        System.arraycopy(misses, 1, misses, 0, misses.length - 1);
        misses[misses.length - 1] = t;
        missCount = Math.min(missCount + 1, misses.length);
        if (missCount < misses.length || t - misses[0] > MISS_WINDOW_NANOS) return;
        if (probation) holdNanos = Math.min(holdNanos * 2, MAX_HOLD_NANOS);
        probation = false;
        suspended = true;
        headroomSince = t;
        missCount = 0;
    }

    /**
     * Idle time after a suspended service's picture, before the next service is due. A blocking
     * swap's wait is already outside this idle time, so the test compares host draw work only.
     */
    void observeHeadroom(long now, long idleNanos) {
        long t = eligible(now);
        if (!suspended) return;
        if (idleNanos <= drawNanos || headroomSince == NONE) {
            headroomSince = t;
        } else if (t - headroomSince >= holdNanos) {
            suspended = false;
            probation = true;
            probationUntil = t + PROBATION_NANOS;
            headroomSince = NONE;
        }
    }

    /** An ineligible interval: it breaks the headroom streak and does not advance eligible time. */
    void interrupt() {
        lastObserved = NONE;
        headroomSince = NONE;
    }

    /** Interpolation is off or the output changed; the next session starts without history. */
    void reset() {
        interrupt();
        missCount = 0;
        suspended = false;
        probation = false;
        holdNanos = FIRST_HOLD_NANOS;
        eligibleNanos = 0;
        drawNanos = swapNanos = longestHoldNanos = 0;
        holds = 0;
    }

    /** Advances eligible time by the host time since the previous governed observation. */
    private long eligible(long now) {
        if (lastObserved != NONE && now > lastObserved) eligibleNanos += now - lastObserved;
        if (lastObserved == NONE || now > lastObserved) lastObserved = now;
        return eligibleNanos;
    }

    /** Rises at once to a larger sample and decays an eighth of the way toward a smaller one. */
    private static long peak(long peak, long sample) {
        if (sample < 0) return peak;
        return sample >= peak ? sample : peak - (peak - sample) / 8;
    }
}
