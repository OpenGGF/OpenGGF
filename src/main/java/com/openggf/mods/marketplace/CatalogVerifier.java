package com.openggf.mods.marketplace;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Verifier for signed isolated mod catalogs.
 *
 * <h2>Security Scope and TUF Limitations</h2>
 * <ul>
 *   <li><b>Covered:</b> Exact raw-byte Ed25519 signature verification via an established JCA
 *       provider, domain separation ({@link #SIGNATURE_DOMAIN}), caller-pinned public keys with
 *       M-of-N threshold and key revocation, strict bounded JSON parsing, catalog expiry and
 *       validity-window bounds, monotonic catalog version rollback and equivocation protection
 *       against a persisted watermark, SHA-256 digest revocation, and exact pinned dependency
 *       graph verification.</li>
 *   <li><b>Not covered (compared to full TUF):</b> Single-role catalog metadata without separate
 *       Root / Timestamp / Snapshot / Targets role hierarchy, no automated signed root-key
 *       rotation chain, no delegated per-creator target roles, no consistent-snapshot mirror
 *       protocol, and no network transport/TLS guarantees (owned by parent downloader). Local
 *       rollback protection depends on persisted local watermark state.</li>
 * </ul>
 */
public final class CatalogVerifier {
    /** Domain separation prefix prepended to exact catalog payload bytes before Ed25519 signing/verification. */
    public static final String SIGNATURE_DOMAIN = "openggf-isolated-catalog-v1\0";
    private static final byte[] DOMAIN_BYTES = SIGNATURE_DOMAIN.getBytes(StandardCharsets.UTF_8);

    private CatalogVerifier() {
    }

    /** Returns the exact byte sequence signed and verified for {@code exactPayloadBytes}. */
    public static byte[] signingInput(byte[] exactPayloadBytes) {
        Objects.requireNonNull(exactPayloadBytes, "exactPayloadBytes");
        byte[] message = new byte[DOMAIN_BYTES.length + exactPayloadBytes.length];
        System.arraycopy(DOMAIN_BYTES, 0, message, 0, DOMAIN_BYTES.length);
        System.arraycopy(exactPayloadBytes, 0, message, DOMAIN_BYTES.length, exactPayloadBytes.length);
        return message;
    }

    /**
     * Signs exact UTF-8 catalog payload bytes with a caller-supplied Ed25519 private key.
     * Provided for offline tooling and tests; this class holds no private keys or trust anchors.
     */
    public static CatalogSignature signPayload(String keyId, PrivateKey ed25519PrivateKey, byte[] exactPayloadBytes)
            throws GeneralSecurityException {
        MarketplaceSyntax.requireKeyId(keyId);
        Objects.requireNonNull(ed25519PrivateKey, "ed25519PrivateKey");
        Objects.requireNonNull(exactPayloadBytes, "exactPayloadBytes");
        if (exactPayloadBytes.length == 0) {
            throw new IllegalArgumentException("exactPayloadBytes must not be empty");
        }
        Signature signer = Signature.getInstance(Ed25519SignatureProvider.ALGORITHM);
        signer.initSign(ed25519PrivateKey);
        signer.update(signingInput(exactPayloadBytes));
        return CatalogSignature.ed25519(keyId, signer.sign());
    }

    /** Parses a JSON {@link SignedCatalogEnvelope} and verifies signatures, expiry, watermark, and dependencies. */
    public static VerifiedCatalog verifyEnvelopeJson(
            byte[] envelopeJson,
            CatalogTrustPolicy policy,
            Instant now,
            Optional<CatalogWatermark> priorWatermark) throws PackageIntegrityException {
        Objects.requireNonNull(priorWatermark, "priorWatermark");
        return verifyEnvelopeJson(envelopeJson, policy, now, ignoredCatalogId -> priorWatermark);
    }

    /** Parses and verifies a JSON {@link SignedCatalogEnvelope}, looking up the prior watermark by verified catalogId. */
    public static VerifiedCatalog verifyEnvelopeJson(
            byte[] envelopeJson,
            CatalogTrustPolicy policy,
            Instant now,
            Function<String, Optional<CatalogWatermark>> watermarkLookup) throws PackageIntegrityException {
        Objects.requireNonNull(policy, "policy");
        SignedCatalogEnvelope envelope = SignedCatalogEnvelope.parse(envelopeJson, policy.maxCatalogBytes());
        return verify(envelope, policy, now, watermarkLookup);
    }

    /** Verifies a parsed {@link SignedCatalogEnvelope}. */
    public static VerifiedCatalog verify(
            SignedCatalogEnvelope envelope,
            CatalogTrustPolicy policy,
            Instant now,
            Optional<CatalogWatermark> priorWatermark) throws PackageIntegrityException {
        Objects.requireNonNull(priorWatermark, "priorWatermark");
        return verify(envelope, policy, now, ignoredCatalogId -> priorWatermark);
    }

    /** Verifies a parsed {@link SignedCatalogEnvelope}, looking up the prior watermark by verified catalogId. */
    public static VerifiedCatalog verify(
            SignedCatalogEnvelope envelope,
            CatalogTrustPolicy policy,
            Instant now,
            Function<String, Optional<CatalogWatermark>> watermarkLookup) throws PackageIntegrityException {
        Objects.requireNonNull(envelope, "envelope");
        return verifyDetached(envelope.payloadBytes(), envelope.signatures(), policy, now, watermarkLookup);
    }

    /**
     * Verifies detached Ed25519 signature(s) over exact UTF-8 catalog payload bytes before parsing
     * and validating timestamps, rollback watermark, and pinned dependency consistency.
     */
    public static VerifiedCatalog verifyDetached(
            byte[] exactPayloadBytes,
            List<CatalogSignature> signatures,
            CatalogTrustPolicy policy,
            Instant now,
            Optional<CatalogWatermark> priorWatermark) throws PackageIntegrityException {
        Objects.requireNonNull(priorWatermark, "priorWatermark");
        return verifyDetached(exactPayloadBytes, signatures, policy, now, ignoredCatalogId -> priorWatermark);
    }

    /**
     * Verifies detached Ed25519 signature(s) over exact UTF-8 catalog payload bytes before parsing
     * and validating timestamps, rollback watermark (looked up by verified {@code catalogId}), and
     * pinned dependency consistency.
     */
    public static VerifiedCatalog verifyDetached(
            byte[] exactPayloadBytes,
            List<CatalogSignature> signatures,
            CatalogTrustPolicy policy,
            Instant now,
            Function<String, Optional<CatalogWatermark>> watermarkLookup) throws PackageIntegrityException {
        Objects.requireNonNull(exactPayloadBytes, "exactPayloadBytes");
        Objects.requireNonNull(signatures, "signatures");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(watermarkLookup, "watermarkLookup");

        if (exactPayloadBytes.length == 0) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.INVALID_METADATA,
                    "Catalog payload bytes must not be empty");
        }
        if (exactPayloadBytes.length > policy.maxCatalogBytes()) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Catalog payload exceeds policy maxCatalogBytes (" + policy.maxCatalogBytes() + ")");
        }
        if (signatures.isEmpty() || signatures.size() > SignedCatalogEnvelope.MAX_SIGNATURES) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.SIGNATURE_INVALID,
                    "Catalog must include between 1 and " + SignedCatalogEnvelope.MAX_SIGNATURES + " signatures");
        }

        byte[] signedMessage = signingInput(exactPayloadBytes);
        Set<String> seenKeyIds = new HashSet<>();
        Set<String> verifiedKeyIds = new LinkedHashSet<>();
        for (CatalogSignature signature : signatures) {
            if (signature == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.SIGNATURE_INVALID,
                        "Catalog signature entry must not be null");
            }
            String keyId = signature.keyId();
            if (!seenKeyIds.add(keyId)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.SIGNATURE_INVALID,
                        "Duplicate signature keyId: " + keyId);
            }
            if (policy.isKeyRevoked(keyId)) {
                continue;
            }
            TrustedCatalogKey trustedKey = policy.trustedKeys().get(keyId);
            if (trustedKey == null) {
                continue;
            }
            boolean valid = policy.signatureProvider().verify(
                    trustedKey.x509SpkiPublicKey(),
                    signedMessage,
                    signature.signatureBytes());
            if (!valid) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.SIGNATURE_INVALID,
                        "Invalid Ed25519 signature for pinned keyId: " + keyId);
            }
            verifiedKeyIds.add(keyId);
        }

        if (verifiedKeyIds.size() < policy.signatureThreshold()) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.SIGNATURE_INVALID,
                    "Verified pinned signatures (" + verifiedKeyIds.size()
                            + ") below required threshold (" + policy.signatureThreshold() + ")");
        }

        ModCatalogDocument document = ModCatalogDocument.parse(
                exactPayloadBytes, policy.maxCatalogBytes(), policy.maxArtifactBytes());

        Duration validity = Duration.between(document.publishedAt(), document.expiresAt());
        if (validity.compareTo(policy.maxValidityWindow()) > 0) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.CATALOG_VALIDITY_EXCEEDED,
                    "Catalog validity window (" + validity + ") exceeds policy maximum ("
                            + policy.maxValidityWindow() + ")");
        }
        if (now.isAfter(document.expiresAt())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.CATALOG_EXPIRED,
                    "Catalog " + document.catalogId() + " v" + document.catalogVersion()
                            + " expired at " + document.expiresAt());
        }
        if (document.publishedAt().isAfter(now.plus(policy.maxClockSkew()))) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.CATALOG_NOT_YET_VALID,
                    "Catalog publishedAt " + document.publishedAt()
                            + " is too far in the future for current time " + now);
        }

        String payloadSha256 = MarketplaceSyntax.sha256Hex(exactPayloadBytes);
        Optional<CatalogWatermark> priorWatermark = Objects.requireNonNull(
                watermarkLookup.apply(document.catalogId()), "watermarkLookup result");
        requireWatermark(document, payloadSha256, priorWatermark);
        document.validateDependencyIntegrity();
        return new VerifiedCatalog(document, payloadSha256, verifiedKeyIds, now);
    }

    static void requireWatermark(ModCatalogDocument document, String payloadSha256,
                                 Optional<CatalogWatermark> priorWatermark) throws PackageIntegrityException {
        if (priorWatermark.isPresent()) {
            CatalogWatermark watermark = priorWatermark.get();
            if (!watermark.catalogId().equals(document.catalogId())) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK,
                        "Catalog id mismatch against watermark: expected " + watermark.catalogId()
                                + " but got " + document.catalogId());
            }
            if (document.catalogVersion() < watermark.catalogVersion()) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK,
                        "Catalog rollback rejected for " + document.catalogId()
                                + ": version " + document.catalogVersion()
                                + " < watermark " + watermark.catalogVersion());
            }
            if (document.catalogVersion() == watermark.catalogVersion()
                    && !MarketplaceSyntax.sha256Equals(watermark.payloadSha256(), payloadSha256)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK,
                        "Catalog equivocation rejected: version " + document.catalogVersion()
                                + " has different payload SHA-256 than persisted watermark");
            }
            if (document.catalogVersion() > watermark.catalogVersion()
                    && document.publishedAt().isBefore(watermark.publishedAt())) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK,
                        "Catalog rollback rejected: newer version " + document.catalogVersion()
                                + " has publishedAt earlier than watermark " + watermark.publishedAt());
            }
        }
    }
}
