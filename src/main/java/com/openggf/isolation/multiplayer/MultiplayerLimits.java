package com.openggf.isolation.multiplayer;

import java.time.Duration;
import java.util.Objects;

/**
 * Bounded timeouts, sequence rules, rate limits, and staleness thresholds for restricted
 * multiplayer sessions.
 */
public record MultiplayerLimits(
        Duration handshakeTimeout,
        Duration consentTimeout,
        Duration idleTimeout,
        Duration keepaliveInterval,
        Duration inputStaleTimeout,
        Duration defaultInvitationTtl,
        int maxSequenceGap,
        long maxSessionFrames,
        int maxInboundFramesPerSecond,
        int maxInboundBurstFrames,
        int maxConnectionAttemptsPerWindow,
        Duration connectionRateWindow) {

    public static final Duration MIN_TIMEOUT = Duration.ofMillis(50);
    public static final Duration MAX_HANDSHAKE_TIMEOUT = Duration.ofSeconds(60);
    public static final Duration MAX_CONSENT_TIMEOUT = Duration.ofSeconds(120);
    public static final Duration MAX_IDLE_TIMEOUT = Duration.ofSeconds(60);
    public static final Duration MAX_STALE_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration MAX_INVITATION_TTL = Duration.ofHours(1);
    public static final Duration MAX_CONNECTION_WINDOW = Duration.ofMinutes(5);
    public static final int MAX_ALLOWED_SEQUENCE_GAP = 1024;
    public static final long MAX_ALLOWED_SESSION_FRAMES = 100_000_000L;
    public static final int MAX_ALLOWED_FPS = 1000;
    public static final int MAX_ALLOWED_BURST = 2000;
    public static final int MAX_ALLOWED_CONN_ATTEMPTS = 100;

    public MultiplayerLimits {
        requireDurationInRange(handshakeTimeout, "handshakeTimeout", MIN_TIMEOUT, MAX_HANDSHAKE_TIMEOUT);
        requireDurationInRange(consentTimeout, "consentTimeout", MIN_TIMEOUT, MAX_CONSENT_TIMEOUT);
        requireDurationInRange(idleTimeout, "idleTimeout", Duration.ofMillis(100), MAX_IDLE_TIMEOUT);
        requireDurationInRange(keepaliveInterval, "keepaliveInterval", MIN_TIMEOUT, MAX_IDLE_TIMEOUT);
        if (keepaliveInterval.compareTo(idleTimeout) >= 0) {
            throw new IllegalArgumentException("keepaliveInterval must be strictly less than idleTimeout");
        }
        requireDurationInRange(inputStaleTimeout, "inputStaleTimeout", MIN_TIMEOUT, MAX_STALE_TIMEOUT);
        requireDurationInRange(defaultInvitationTtl, "defaultInvitationTtl", Duration.ofMillis(100), MAX_INVITATION_TTL);
        requireIntInRange(maxSequenceGap, "maxSequenceGap", 1, MAX_ALLOWED_SEQUENCE_GAP);
        if (maxSessionFrames < 1 || maxSessionFrames > MAX_ALLOWED_SESSION_FRAMES) {
            throw new IllegalArgumentException("maxSessionFrames out of range: " + maxSessionFrames);
        }
        requireIntInRange(maxInboundFramesPerSecond, "maxInboundFramesPerSecond", 1, MAX_ALLOWED_FPS);
        requireIntInRange(maxInboundBurstFrames, "maxInboundBurstFrames", 1, MAX_ALLOWED_BURST);
        requireIntInRange(maxConnectionAttemptsPerWindow, "maxConnectionAttemptsPerWindow", 1, MAX_ALLOWED_CONN_ATTEMPTS);
        requireDurationInRange(connectionRateWindow, "connectionRateWindow", MIN_TIMEOUT, MAX_CONNECTION_WINDOW);
    }

    public static MultiplayerLimits defaults() {
        return new MultiplayerLimits(
                Duration.ofSeconds(5),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(1),
                Duration.ofMillis(500),
                Duration.ofMinutes(5),
                64,
                1_000_000L,
                240,
                120,
                8,
                Duration.ofSeconds(10));
    }

    public static Builder builder() {
        return new Builder(defaults());
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    private static void requireDurationInRange(Duration value, String name, Duration min, Duration max) {
        Objects.requireNonNull(value, name);
        if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
            throw new IllegalArgumentException(name + " must be in [" + min + ", " + max + "], got " + value);
        }
    }

    private static void requireIntInRange(int value, String name, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " must be in [" + min + ", " + max + "], got " + value);
        }
    }

    public static final class Builder {
        private Duration handshakeTimeout;
        private Duration consentTimeout;
        private Duration idleTimeout;
        private Duration keepaliveInterval;
        private Duration inputStaleTimeout;
        private Duration defaultInvitationTtl;
        private int maxSequenceGap;
        private long maxSessionFrames;
        private int maxInboundFramesPerSecond;
        private int maxInboundBurstFrames;
        private int maxConnectionAttemptsPerWindow;
        private Duration connectionRateWindow;

        private Builder(MultiplayerLimits base) {
            this.handshakeTimeout = base.handshakeTimeout;
            this.consentTimeout = base.consentTimeout;
            this.idleTimeout = base.idleTimeout;
            this.keepaliveInterval = base.keepaliveInterval;
            this.inputStaleTimeout = base.inputStaleTimeout;
            this.defaultInvitationTtl = base.defaultInvitationTtl;
            this.maxSequenceGap = base.maxSequenceGap;
            this.maxSessionFrames = base.maxSessionFrames;
            this.maxInboundFramesPerSecond = base.maxInboundFramesPerSecond;
            this.maxInboundBurstFrames = base.maxInboundBurstFrames;
            this.maxConnectionAttemptsPerWindow = base.maxConnectionAttemptsPerWindow;
            this.connectionRateWindow = base.connectionRateWindow;
        }

        public Builder handshakeTimeout(Duration value) { this.handshakeTimeout = value; return this; }
        public Builder consentTimeout(Duration value) { this.consentTimeout = value; return this; }
        public Builder idleTimeout(Duration value) { this.idleTimeout = value; return this; }
        public Builder keepaliveInterval(Duration value) { this.keepaliveInterval = value; return this; }
        public Builder inputStaleTimeout(Duration value) { this.inputStaleTimeout = value; return this; }
        public Builder defaultInvitationTtl(Duration value) { this.defaultInvitationTtl = value; return this; }
        public Builder maxSequenceGap(int value) { this.maxSequenceGap = value; return this; }
        public Builder maxSessionFrames(long value) { this.maxSessionFrames = value; return this; }
        public Builder maxInboundFramesPerSecond(int value) { this.maxInboundFramesPerSecond = value; return this; }
        public Builder maxInboundBurstFrames(int value) { this.maxInboundBurstFrames = value; return this; }
        public Builder maxConnectionAttemptsPerWindow(int value) { this.maxConnectionAttemptsPerWindow = value; return this; }
        public Builder connectionRateWindow(Duration value) { this.connectionRateWindow = value; return this; }

        public MultiplayerLimits build() {
            return new MultiplayerLimits(
                    handshakeTimeout,
                    consentTimeout,
                    idleTimeout,
                    keepaliveInterval,
                    inputStaleTimeout,
                    defaultInvitationTtl,
                    maxSequenceGap,
                    maxSessionFrames,
                    maxInboundFramesPerSecond,
                    maxInboundBurstFrames,
                    maxConnectionAttemptsPerWindow,
                    connectionRateWindow);
        }
    }
}
