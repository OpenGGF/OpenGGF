package com.openggf.mods.marketplace;

import com.openggf.io.ModInputLimits;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable pinned metadata for one catalog mod artifact.
 * Treated strictly as an opaque byte blob by the host package manager; never parsed as a JAR.
 */
public record ArtifactDescriptor(
        String fileName,
        String sha256,
        long sizeBytes,
        Optional<String> downloadUri,
        IsolationMode isolationMode) {

    public ArtifactDescriptor {
        fileName = MarketplaceSyntax.requireArtifactFileName(fileName);
        sha256 = MarketplaceSyntax.requireSha256(sha256, "sha256");
        if (sizeBytes <= 0 || sizeBytes > ModInputLimits.DEFAULT_MAX_JAR_BYTES) {
            throw new IllegalArgumentException(
                    "Artifact sizeBytes must be between 1 and " + ModInputLimits.DEFAULT_MAX_JAR_BYTES);
        }
        downloadUri = Objects.requireNonNull(downloadUri, "downloadUri");
        if (downloadUri.isPresent()) {
            downloadUri = Optional.of(MarketplaceSyntax.requireSafeDownloadUri(downloadUri.get()));
        }
        isolationMode = Objects.requireNonNull(isolationMode, "isolationMode");
    }
}
