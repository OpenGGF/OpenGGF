package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable release entry inside a signed isolated mod catalog.
 * Carries exact artifact pin, host Mod API compatibility range, and immutable pinned dependencies.
 */
public record CatalogRelease(
        String modId,
        SemanticVersion version,
        VersionRange modApiRange,
        ArtifactDescriptor artifact,
        List<PinnedDependency> dependencies) {

    public static final int MAX_DEPENDENCIES = 64;

    public CatalogRelease {
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        modApiRange = Objects.requireNonNull(modApiRange, "modApiRange");
        artifact = Objects.requireNonNull(artifact, "artifact");
        dependencies = List.copyOf(Objects.requireNonNull(dependencies, "dependencies"));
        if (dependencies.size() > MAX_DEPENDENCIES) {
            throw new IllegalArgumentException(
                    "Release " + modId + "@" + version + " exceeds " + MAX_DEPENDENCIES + " dependencies");
        }
        Set<String> seen = new HashSet<>();
        for (PinnedDependency dependency : dependencies) {
            Objects.requireNonNull(dependency, "dependency");
            if (dependency.modId().equals(modId)) {
                throw new IllegalArgumentException("Release cannot depend on itself: " + modId);
            }
            if (!seen.add(dependency.modId())) {
                throw new IllegalArgumentException(
                        "Duplicate pinned dependency " + dependency.modId() + " on " + modId + "@" + version);
            }
        }
    }
}
