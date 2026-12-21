package com.openggf.isolation.multiplayer;

import java.time.Instant;
import java.util.Objects;

/**
 * Host-only representation of a cryptographically authenticated peer waiting for explicit host
 * user consent before entering the session.
 *
 * <p>Contains no peer-supplied strings, display names, paths, or arbitrary bytes.
 */
public record PendingJoinRequest(
        String requestId,
        String sessionIdHex,
        ContentHash contentHash,
        MultiplayerMode mode,
        Instant requestedAt,
        Instant expiresAt) {

    public PendingJoinRequest {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(sessionIdHex, "sessionIdHex");
        Objects.requireNonNull(contentHash, "contentHash");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(requestedAt, "requestedAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}
