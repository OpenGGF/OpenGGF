package com.openggf.mods.marketplace;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;

/**
 * Immutable verified snapshot returned exactly once when a one-use staged trial is consumed.
 * Trial consumption never mutates the active installed profile.
 */
public record VerifiedTrialSnapshot(
        String trialId,
        VerifiedPackageSnapshot packageSnapshot,
        Instant consumedAt,
        Path trialRoot) {

    public VerifiedTrialSnapshot {
        trialId = MarketplaceSyntax.requireTrialId(trialId);
        packageSnapshot = Objects.requireNonNull(packageSnapshot, "packageSnapshot");
        consumedAt = Objects.requireNonNull(consumedAt, "consumedAt");
        Objects.requireNonNull(trialRoot, "trialRoot");
        if (!trialRoot.isAbsolute()) {
            throw new IllegalArgumentException("trialRoot must be absolute: " + trialRoot);
        }
        trialRoot = trialRoot.normalize();
    }
}
