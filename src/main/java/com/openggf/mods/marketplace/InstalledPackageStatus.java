package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable listing record for an installed isolated package, including its live on-disk
 * verification health status.
 */
public record InstalledPackageStatus(
        String modId,
        SemanticVersion version,
        VersionRange modApiRange,
        ArtifactDescriptor artifact,
        List<PinnedDependency> dependencies,
        boolean explicitlyInstalled,
        Instant installedAt,
        List<String> orderedDigests,
        PackageHealthStatus healthStatus,
        Optional<String> diagnostic) {

    public InstalledPackageStatus {
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        modApiRange = Objects.requireNonNull(modApiRange, "modApiRange");
        artifact = Objects.requireNonNull(artifact, "artifact");
        dependencies = List.copyOf(Objects.requireNonNull(dependencies, "dependencies"));
        installedAt = Objects.requireNonNull(installedAt, "installedAt");
        orderedDigests = List.copyOf(orderedDigests);
        healthStatus = Objects.requireNonNull(healthStatus, "healthStatus");
        diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
    }
}
