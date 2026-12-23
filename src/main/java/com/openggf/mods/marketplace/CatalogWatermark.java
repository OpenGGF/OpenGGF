package com.openggf.mods.marketplace;

import java.time.Instant;
import java.util.Objects;

/**
 * Persisted monotonic catalog high-water mark used for rollback and equivocation protection.
 */
public record CatalogWatermark(
        String catalogId,
        long catalogVersion,
        Instant publishedAt,
        String payloadSha256) {

    public CatalogWatermark {
        catalogId = MarketplaceSyntax.requireCatalogId(catalogId);
        if (catalogVersion < 1) {
            throw new IllegalArgumentException("catalogVersion must be >= 1");
        }
        publishedAt = Objects.requireNonNull(publishedAt, "publishedAt");
        payloadSha256 = MarketplaceSyntax.requireSha256(payloadSha256, "payloadSha256");
    }
}
