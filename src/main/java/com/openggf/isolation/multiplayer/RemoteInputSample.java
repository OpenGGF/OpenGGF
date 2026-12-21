package com.openggf.isolation.multiplayer;

/**
 * Immutable host-sampled snapshot of the remote player's logical controller mask.
 *
 * <p>When {@code connected} is {@code false} or {@code fresh} is {@code false}, {@code mask} is
 * guaranteed to be {@link LogicalControllerMask#NEUTRAL} ({@code 0}).
 */
public record RemoteInputSample(
        int mask,
        long sequence,
        boolean connected,
        boolean fresh,
        long ageMillis) {

    public RemoteInputSample {
        mask = LogicalControllerMask.sanitize(mask);
        if (!connected || !fresh) {
            mask = LogicalControllerMask.NEUTRAL;
        }
        if (sequence < 0) {
            throw new IllegalArgumentException("sequence must be >= 0");
        }
    }

    public static RemoteInputSample disconnected() {
        return new RemoteInputSample(LogicalControllerMask.NEUTRAL, 0L, false, false, -1L);
    }

    public static RemoteInputSample stale(long sequence, long ageMillis) {
        return new RemoteInputSample(LogicalControllerMask.NEUTRAL, sequence, true, false, ageMillis);
    }

    public static RemoteInputSample fresh(int mask, long sequence, long ageMillis) {
        return new RemoteInputSample(
                LogicalControllerMask.sanitize(mask),
                sequence,
                true,
                true,
                Math.max(0L, ageMillis));
    }
}
