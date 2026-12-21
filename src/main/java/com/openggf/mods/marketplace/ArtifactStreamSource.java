package com.openggf.mods.marketplace;

import java.io.IOException;
import java.io.InputStream;

/**
 * Caller-supplied stream provider for artifact bytes (for example backed by the parent's
 * downloader or local test fixtures). The package manager never initiates live network requests
 * and never parses mod JAR contents in the host.
 */
@FunctionalInterface
public interface ArtifactStreamSource {
    /**
     * Opens a stream supplying the raw bytes for {@code release}. The caller owns transport; the
     * package manager consumes the stream strictly bounded by exact expected length and SHA-256.
     */
    InputStream openStream(CatalogRelease release) throws IOException;
}
