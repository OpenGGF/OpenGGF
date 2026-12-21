package com.openggf.isolation.multiplayer;

/**
 * Deterministic token-bucket rate limiter driven by nanosecond timestamps.
 */
final class FrameRateLimiter {
    private final long capacity;
    private final long refillTokensPerPeriod;
    private final long periodNanos;

    private long availableTokens;
    private long lastRefillNanos;
    private long accumulatedRemainderNanos;

    FrameRateLimiter(long capacity, long refillTokensPerPeriod, long periodNanos, long initialNanos) {
        if (capacity < 1 || refillTokensPerPeriod < 1 || periodNanos < 1) {
            throw new IllegalArgumentException("Rate limiter parameters must be positive");
        }
        this.capacity = capacity;
        this.refillTokensPerPeriod = refillTokensPerPeriod;
        this.periodNanos = periodNanos;
        this.availableTokens = capacity;
        this.lastRefillNanos = initialNanos;
        this.accumulatedRemainderNanos = 0L;
    }

    static FrameRateLimiter perSecond(int maxPerSecond, int burstCapacity, long initialNanos) {
        return new FrameRateLimiter(burstCapacity, maxPerSecond, 1_000_000_000L, initialNanos);
    }

    synchronized boolean tryAcquire(long nowNanos) {
        refill(nowNanos);
        if (availableTokens <= 0) {
            return false;
        }
        availableTokens--;
        return true;
    }

    private void refill(long nowNanos) {
        long elapsed = nowNanos - lastRefillNanos;
        if (elapsed <= 0) {
            return;
        }
        lastRefillNanos = nowNanos;
        if (availableTokens >= capacity) {
            accumulatedRemainderNanos = 0L;
            return;
        }
        // Compute (elapsed * refillTokensPerPeriod) / periodNanos without overflow.
        long wholePeriods = elapsed / periodNanos;
        long partialNanos = elapsed % periodNanos;
        long totalRemainder = accumulatedRemainderNanos + partialNanos;
        if (totalRemainder >= periodNanos) {
            wholePeriods += totalRemainder / periodNanos;
            totalRemainder = totalRemainder % periodNanos;
        }
        long gained;
        if (wholePeriods >= capacity) {
            gained = capacity;
        } else {
            // wholePeriods < capacity <= 2000 and refillTokensPerPeriod <= 1000 -> safe from overflow.
            long fromWhole = wholePeriods * refillTokensPerPeriod;
            long scaledPartial = (totalRemainder * refillTokensPerPeriod) / periodNanos;
            // Track exact remainder in token-scaled nanos by consuming only whole tokens.
            long consumedPartialNanos = (scaledPartial * periodNanos) / refillTokensPerPeriod;
            totalRemainder -= consumedPartialNanos;
            gained = fromWhole + scaledPartial;
        }
        if (gained > 0) {
            availableTokens = Math.min(capacity, availableTokens + gained);
        }
        accumulatedRemainderNanos = (availableTokens >= capacity) ? 0L : totalRemainder;
    }
}
