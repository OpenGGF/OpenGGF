package com.openggf.mods.marketplace;

import java.time.Instant;
import java.util.Objects;

/**
 * Signed revocation entry blocking installation, update, rollback, trial, or activation of any
 * artifact matching {@code sha256}.
 */
public record RevokedDigest(
        String sha256,
        String reason,
        Instant revokedAt) {

    public static final int MAX_REASON_CHARS = 256;

    public RevokedDigest {
        sha256 = MarketplaceSyntax.requireSha256(sha256, "revocation.sha256");
        reason = MarketplaceSyntax.requireSafeText(reason, "revocation.reason", MAX_REASON_CHARS, false);
        revokedAt = Objects.requireNonNull(revokedAt, "revokedAt");
    }
}
