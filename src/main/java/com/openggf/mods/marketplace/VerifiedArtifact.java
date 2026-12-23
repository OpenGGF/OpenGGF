package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.SemanticVersion;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Immutable reference to an on-disk isolated mod artifact verified against its expected SHA-256
 * digest and exact byte length. Readers should still reverify via {@link VerifiedArtifactReader}
 * before consuming bytes.
 */
public record VerifiedArtifact(
        String modId,
        SemanticVersion version,
        String fileName,
        String sha256,
        long sizeBytes,
        IsolationMode isolationMode,
        Path verifiedPath) {

    public VerifiedArtifact {
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        fileName = MarketplaceSyntax.requireArtifactFileName(fileName);
        sha256 = MarketplaceSyntax.requireSha256(sha256, "sha256");
        if (sizeBytes <= 0 || sizeBytes > ModInputLimits.DEFAULT_MAX_JAR_BYTES) {
            throw new IllegalArgumentException("Artifact sizeBytes out of bounds: " + sizeBytes);
        }
        isolationMode = Objects.requireNonNull(isolationMode, "isolationMode");
        Objects.requireNonNull(verifiedPath, "verifiedPath");
        if (!verifiedPath.isAbsolute()) {
            throw new IllegalArgumentException("verifiedPath must be absolute: " + verifiedPath);
        }
        verifiedPath = verifiedPath.normalize();
    }
}
