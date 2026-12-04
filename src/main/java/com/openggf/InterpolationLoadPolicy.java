package com.openggf;

/**
 * Pure host-load policy for optional interpolation in the {@code Exact} cadence.
 * It reads no clock and touches no GL, configuration, gameplay, audio or rewind state.
 *
 * <p>Required service pictures are never governed here. The runtime asks two questions:
 * whether one more window picture fits before the next service is due, and whether
 * interpolation is currently suspended. Repeated late services suspend it. Restoration
 * needs a sustained hold in which every service left room for one window picture.
 * A suspension during the probation that follows a restoration doubles the next hold.
 */
final class InterpolationLoadPolicy {
    private static final long SECOND = 1_000_000_000L;
    /** Repeated late services within one window suspend interpolation. */
    static final int MISSES_TO_SUSPEND = 3;
    static final long MISS_WINDOW_NANOS = SECOND;
    static final long FIRST_HOLD_NANOS = 2 * SECOND;
    static final long MAX_HOLD_NANOS = 32 * SECOND;
    static final long PROBATION_NANOS = 2 * SECOND;

    /** Recent miss times, oldest first; only the last {@link #MISSES_TO_SUSPEND} matter. */
    private final long[] misses = new long[MISSES_TO_SUSPEND];
    private int missCount;
    private boolean suspended;
    private long holdNanos = FIRST_HOLD_NANOS;
    private long quietSince;
    private long probationUntil;
    private boolean probation;
    private long pictureCostNanos;

    boolean suspended() { return suspended; }

    long holdNanos() { return holdNanos; }

    /** Draw-plus-swap time of a window picture; required pictures measure the same path. */
    void observePicture(long costNanos) {
        if (costNanos < 0) return;
        pictureCostNanos = pictureCostNanos == 0 ? costNanos : pictureCostNanos + (costNanos - pictureCostNanos) / 4;
    }

    /** An optional picture may start only if its measured cost ends before the next service is due. */
    boolean optionalFits(long nanosUntilService) {
        return pictureCostNanos < nanosUntilService;
    }

    /** One admitted service while the host permits interpolation; {@code late} is a missed service deadline. */
    void observeService(long now, boolean late) {
        if (probation && now - probationUntil >= 0) {
            probation = false;
            holdNanos = FIRST_HOLD_NANOS;
        }
        if (!late) return;
        if (suspended) {
            quietSince = now;
            return;
        }
        System.arraycopy(misses, 1, misses, 0, misses.length - 1);
        misses[misses.length - 1] = now;
        missCount = Math.min(missCount + 1, misses.length);
        if (missCount < misses.length || now - misses[0] > MISS_WINDOW_NANOS) return;
        if (probation) holdNanos = Math.min(holdNanos * 2, MAX_HOLD_NANOS);
        probation = false;
        suspended = true;
        quietSince = now;
        missCount = 0;
    }

    /** Idle time after a suspended service's picture, before the next service is due. */
    void observeHeadroom(long now, long idleNanos) {
        if (!suspended) return;
        if (idleNanos <= pictureCostNanos) {
            quietSince = now;
        } else if (now - quietSince >= holdNanos) {
            suspended = false;
            probation = true;
            probationUntil = now + PROBATION_NANOS;
        }
    }

    /** Interpolation is off or the output changed; the next session starts without history. */
    void reset() {
        missCount = 0;
        suspended = false;
        probation = false;
        holdNanos = FIRST_HOLD_NANOS;
        pictureCostNanos = 0;
    }
}
