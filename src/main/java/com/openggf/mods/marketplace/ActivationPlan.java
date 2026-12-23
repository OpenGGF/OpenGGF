package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Immutable activation snapshot produced after reverifying every enabled isolated package and its
 * pinned transitive dependency closure on disk. Revoked, tampered, missing, or API-incompatible
 * packages are never included in {@link #activePackages()} or {@link #orderedArtifacts()}.
 */
public record ActivationPlan(
        long profileGeneration,
        Instant verifiedAt,
        List<VerifiedPackageSnapshot> activePackages,
        List<VerifiedArtifact> orderedArtifacts,
        List<ActivationRejection> rejectedPackages) {

    public ActivationPlan {
        if (profileGeneration < 0) {
            throw new IllegalArgumentException("profileGeneration must be non-negative");
        }
        verifiedAt = Objects.requireNonNull(verifiedAt, "verifiedAt");
        activePackages = List.copyOf(Objects.requireNonNull(activePackages, "activePackages"));
        orderedArtifacts = List.copyOf(Objects.requireNonNull(orderedArtifacts, "orderedArtifacts"));
        rejectedPackages = List.copyOf(Objects.requireNonNull(rejectedPackages, "rejectedPackages"));
    }

    public boolean isHealthy() {
        return rejectedPackages.isEmpty();
    }

    public record ActivationRejection(
            String modId,
            SemanticVersion version,
            PackageHealthStatus reason,
            String detail) {
        public ActivationRejection {
            modId = ModKeySyntax.requireManifestId(modId);
            version = Objects.requireNonNull(version, "version");
            reason = Objects.requireNonNull(reason, "reason");
            detail = Objects.requireNonNull(detail, "detail");
        }
    }
}
