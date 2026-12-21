package com.openggf.mods.marketplace;

import java.time.Instant;
import java.util.Objects;

/** Summary of a historical profile generation retained for atomic rollback. */
public record RollbackGenerationSummary(
        long generation,
        Instant recordedAt,
        int packageCount,
        String reason) {

    public RollbackGenerationSummary {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
        if (packageCount < 0) {
            throw new IllegalArgumentException("packageCount must be non-negative");
        }
        reason = Objects.requireNonNull(reason, "reason");
    }
}
