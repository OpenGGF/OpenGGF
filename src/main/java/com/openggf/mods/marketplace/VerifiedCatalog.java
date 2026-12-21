package com.openggf.mods.marketplace;

import com.openggf.mods.SemanticVersion;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable catalog proven authentic, unexpired, non-rolled-back, and dependency-consistent by
 * {@link CatalogVerifier}. Cannot be instantiated directly outside this package.
 */
public final class VerifiedCatalog {
    private final ModCatalogDocument document;
    private final String payloadSha256;
    private final Set<String> verifiedKeyIds;
    private final Instant verifiedAt;

    VerifiedCatalog(
            ModCatalogDocument document,
            String payloadSha256,
            Set<String> verifiedKeyIds,
            Instant verifiedAt) {
        this.document = Objects.requireNonNull(document, "document");
        this.payloadSha256 = MarketplaceSyntax.requireSha256(payloadSha256, "payloadSha256");
        this.verifiedKeyIds = Set.copyOf(Objects.requireNonNull(verifiedKeyIds, "verifiedKeyIds"));
        this.verifiedAt = Objects.requireNonNull(verifiedAt, "verifiedAt");
    }

    public ModCatalogDocument document() {
        return document;
    }

    public String payloadSha256() {
        return payloadSha256;
    }

    public Set<String> verifiedKeyIds() {
        return verifiedKeyIds;
    }

    public Instant verifiedAt() {
        return verifiedAt;
    }

    public CatalogWatermark watermark() {
        return new CatalogWatermark(
                document.catalogId(),
                document.catalogVersion(),
                document.publishedAt(),
                payloadSha256);
    }

    public Optional<CatalogRelease> findRelease(String modId, SemanticVersion version) {
        return document.findRelease(modId, version);
    }

    public boolean isDigestRevoked(String sha256) {
        return document.isDigestRevoked(sha256);
    }

    /**
     * Resolves the full transitive dependency closure for {@code modId@version} in deterministic
     * topological order (dependencies first, target release last).
     */
    public List<CatalogRelease> resolveDependencyClosure(String modId, SemanticVersion version)
            throws PackageIntegrityException {
        CatalogRelease root = document.findRelease(modId, version)
                .orElseThrow(() -> new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.PACKAGE_NOT_FOUND,
                        "Catalog does not contain release " + modId + "@" + version));
        return document.resolveClosure(root);
    }
}
