package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;

import java.util.List;
import java.util.Objects;

/**
 * Immutable verified snapshot of one package and its entire pinned transitive dependency closure.
 * {@link #orderedArtifacts()} is in topological dependency order (dependencies first, primary last).
 */
public record VerifiedPackageSnapshot(
        String modId,
        SemanticVersion version,
        VersionRange modApiRange,
        VerifiedArtifact primaryArtifact,
        List<VerifiedArtifact> dependencyArtifacts,
        List<VerifiedArtifact> orderedArtifacts) {

    public VerifiedPackageSnapshot {
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        modApiRange = Objects.requireNonNull(modApiRange, "modApiRange");
        primaryArtifact = Objects.requireNonNull(primaryArtifact, "primaryArtifact");
        dependencyArtifacts = List.copyOf(Objects.requireNonNull(dependencyArtifacts, "dependencyArtifacts"));
        orderedArtifacts = List.copyOf(Objects.requireNonNull(orderedArtifacts, "orderedArtifacts"));
        if (!primaryArtifact.modId().equals(modId) || !primaryArtifact.version().equals(version)) {
            throw new IllegalArgumentException("Primary artifact does not match snapshot modId/version");
        }
        if (orderedArtifacts.isEmpty()
                || !orderedArtifacts.get(orderedArtifacts.size() - 1).equals(primaryArtifact)) {
            throw new IllegalArgumentException("orderedArtifacts must end with primaryArtifact");
        }
    }
}
