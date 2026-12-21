package com.openggf.mods.marketplace;

import com.openggf.io.ModInputLimits;

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Caller-supplied trust and verification policy for signed isolated mod catalogs.
 * Contains pinned Ed25519 public keys, signature threshold, revoked key IDs, clock-skew bounds,
 * maximum catalog validity window, and bounded input size limits.
 */
public final class CatalogTrustPolicy {
    public static final int DEFAULT_MAX_CATALOG_BYTES = (int) ModInputLimits.DEFAULT_MAX_METADATA_BYTES;
    public static final long DEFAULT_MAX_ARTIFACT_BYTES = ModInputLimits.DEFAULT_MAX_JAR_BYTES;
    public static final Duration DEFAULT_MAX_CLOCK_SKEW = Duration.ofMinutes(5);
    public static final Duration DEFAULT_MAX_VALIDITY_WINDOW = Duration.ofDays(90);
    public static final Duration HARD_MAX_CLOCK_SKEW = Duration.ofHours(24);
    public static final Duration HARD_MAX_VALIDITY_WINDOW = Duration.ofDays(3650);

    private final Map<String, TrustedCatalogKey> trustedKeys;
    private final Set<String> revokedKeyIds;
    private final int signatureThreshold;
    private final Duration maxClockSkew;
    private final Duration maxValidityWindow;
    private final int maxCatalogBytes;
    private final long maxArtifactBytes;
    private final Ed25519SignatureProvider signatureProvider;

    private CatalogTrustPolicy(Builder builder) {
        Map<String, TrustedCatalogKey> keys = new LinkedHashMap<>();
        Set<String> fingerprints = new LinkedHashSet<>();
        for (TrustedCatalogKey key : builder.trustedKeys) {
            Objects.requireNonNull(key, "trustedKey");
            if (keys.putIfAbsent(key.keyId(), key) != null) {
                throw new IllegalArgumentException("Duplicate trusted catalog keyId: " + key.keyId());
            }
            // Count independent public keys. Reject aliases even if one of the IDs is revoked.
            if (!fingerprints.add(key.fingerprintSha256())) {
                throw new IllegalArgumentException("Duplicate trusted catalog public key");
            }
        }
        Set<String> revoked = new LinkedHashSet<>();
        for (String revokedId : builder.revokedKeyIds) {
            revoked.add(MarketplaceSyntax.requireKeyId(revokedId));
        }
        long activeKeys = keys.keySet().stream().filter(id -> !revoked.contains(id)).count();
        if (activeKeys == 0) {
            throw new IllegalArgumentException("CatalogTrustPolicy requires at least one non-revoked trusted key");
        }
        if (builder.signatureThreshold < 1 || builder.signatureThreshold > activeKeys) {
            throw new IllegalArgumentException(
                    "signatureThreshold must be between 1 and active trusted key count (" + activeKeys + ")");
        }
        Objects.requireNonNull(builder.maxClockSkew, "maxClockSkew");
        if (builder.maxClockSkew.isNegative() || builder.maxClockSkew.compareTo(HARD_MAX_CLOCK_SKEW) > 0) {
            throw new IllegalArgumentException("maxClockSkew must be between 0 and 24 hours");
        }
        Objects.requireNonNull(builder.maxValidityWindow, "maxValidityWindow");
        if (builder.maxValidityWindow.isNegative() || builder.maxValidityWindow.isZero()
                || builder.maxValidityWindow.compareTo(HARD_MAX_VALIDITY_WINDOW) > 0) {
            throw new IllegalArgumentException("maxValidityWindow must be positive and at most 3650 days");
        }
        if (builder.maxCatalogBytes <= 0 || builder.maxCatalogBytes > DEFAULT_MAX_CATALOG_BYTES) {
            throw new IllegalArgumentException(
                    "maxCatalogBytes must be between 1 and " + DEFAULT_MAX_CATALOG_BYTES);
        }
        if (builder.maxArtifactBytes <= 0 || builder.maxArtifactBytes > DEFAULT_MAX_ARTIFACT_BYTES) {
            throw new IllegalArgumentException(
                    "maxArtifactBytes must be between 1 and " + DEFAULT_MAX_ARTIFACT_BYTES);
        }
        this.trustedKeys = Collections.unmodifiableMap(keys);
        this.revokedKeyIds = Collections.unmodifiableSet(revoked);
        this.signatureThreshold = builder.signatureThreshold;
        this.maxClockSkew = builder.maxClockSkew;
        this.maxValidityWindow = builder.maxValidityWindow;
        this.maxCatalogBytes = builder.maxCatalogBytes;
        this.maxArtifactBytes = builder.maxArtifactBytes;
        this.signatureProvider = Objects.requireNonNull(builder.signatureProvider, "signatureProvider");
    }

    public static Builder builder() {
        return new Builder();
    }

    public Map<String, TrustedCatalogKey> trustedKeys() {
        return trustedKeys;
    }

    public Set<String> revokedKeyIds() {
        return revokedKeyIds;
    }

    public int signatureThreshold() {
        return signatureThreshold;
    }

    public Duration maxClockSkew() {
        return maxClockSkew;
    }

    public Duration maxValidityWindow() {
        return maxValidityWindow;
    }

    public int maxCatalogBytes() {
        return maxCatalogBytes;
    }

    public long maxArtifactBytes() {
        return maxArtifactBytes;
    }

    public Ed25519SignatureProvider signatureProvider() {
        return signatureProvider;
    }

    public boolean isKeyRevoked(String keyId) {
        return revokedKeyIds.contains(keyId);
    }

    public static final class Builder {
        private final java.util.List<TrustedCatalogKey> trustedKeys = new java.util.ArrayList<>();
        private final java.util.List<String> revokedKeyIds = new java.util.ArrayList<>();
        private int signatureThreshold = 1;
        private Duration maxClockSkew = DEFAULT_MAX_CLOCK_SKEW;
        private Duration maxValidityWindow = DEFAULT_MAX_VALIDITY_WINDOW;
        private int maxCatalogBytes = DEFAULT_MAX_CATALOG_BYTES;
        private long maxArtifactBytes = DEFAULT_MAX_ARTIFACT_BYTES;
        private Ed25519SignatureProvider signatureProvider = Ed25519SignatureProvider.jdkDefault();

        private Builder() {
        }

        public Builder addTrustedKey(TrustedCatalogKey key) {
            trustedKeys.add(Objects.requireNonNull(key, "key"));
            return this;
        }

        public Builder addTrustedKeys(Collection<TrustedCatalogKey> keys) {
            Objects.requireNonNull(keys, "keys");
            for (TrustedCatalogKey key : keys) {
                addTrustedKey(key);
            }
            return this;
        }

        public Builder revokeKeyId(String keyId) {
            revokedKeyIds.add(Objects.requireNonNull(keyId, "keyId"));
            return this;
        }

        public Builder signatureThreshold(int threshold) {
            this.signatureThreshold = threshold;
            return this;
        }

        public Builder maxClockSkew(Duration skew) {
            this.maxClockSkew = Objects.requireNonNull(skew, "skew");
            return this;
        }

        public Builder maxValidityWindow(Duration window) {
            this.maxValidityWindow = Objects.requireNonNull(window, "window");
            return this;
        }

        public Builder maxCatalogBytes(int maxBytes) {
            this.maxCatalogBytes = maxBytes;
            return this;
        }

        public Builder maxArtifactBytes(long maxBytes) {
            this.maxArtifactBytes = maxBytes;
            return this;
        }

        public Builder signatureProvider(Ed25519SignatureProvider provider) {
            this.signatureProvider = Objects.requireNonNull(provider, "provider");
            return this;
        }

        public CatalogTrustPolicy build() {
            return new CatalogTrustPolicy(this);
        }
    }
}
