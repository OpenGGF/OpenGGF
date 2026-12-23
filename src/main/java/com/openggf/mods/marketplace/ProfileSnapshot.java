package com.openggf.mods.marketplace;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Immutable view of the local isolated profile state at one committed generation. */
public record ProfileSnapshot(
        long generation,
        Instant updatedAt,
        List<InstalledPackageStatus> packages) {

    public ProfileSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        packages = List.copyOf(Objects.requireNonNull(packages, "packages"));
    }
}
