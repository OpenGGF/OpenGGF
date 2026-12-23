package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.SemanticVersion;

import java.util.Objects;

/**
 * Immutable exact-pinned dependency reference from one catalog release to another.
 * Pins exact mod ID, semantic version, artifact SHA-256 digest, and exact byte length.
 */
public record PinnedDependency(
        String modId,
        SemanticVersion version,
        String sha256,
        long sizeBytes) {

    public PinnedDependency {
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        sha256 = MarketplaceSyntax.requireSha256(sha256, "dependency.sha256");
        if (sizeBytes <= 0 || sizeBytes > ModInputLimits.DEFAULT_MAX_JAR_BYTES) {
            throw new IllegalArgumentException(
                    "Pinned dependency sizeBytes must be between 1 and " + ModInputLimits.DEFAULT_MAX_JAR_BYTES);
        }
    }

    /** Returns true iff {@code release} matches this dependency's exact pinned identity and digest. */
    public boolean matchesRelease(CatalogRelease release) {
        Objects.requireNonNull(release, "release");
        return modId.equals(release.modId())
                && version.equals(release.version())
                && sizeBytes == release.artifact().sizeBytes()
                && MarketplaceSyntax.sha256Equals(sha256, release.artifact().sha256());
    }
}
