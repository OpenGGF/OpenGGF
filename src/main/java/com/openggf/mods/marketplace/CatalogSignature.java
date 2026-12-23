package com.openggf.mods.marketplace;

import java.util.Arrays;
import java.util.Objects;

/**
 * One Ed25519 signature over the domain-separated exact UTF-8 bytes of a catalog payload.
 */
public final class CatalogSignature {
    private final String keyId;
    private final String algorithm;
    private final byte[] signatureBytes;

    public CatalogSignature(String keyId, String algorithm, byte[] signatureBytes) {
        this.keyId = MarketplaceSyntax.requireKeyId(keyId);
        Objects.requireNonNull(algorithm, "algorithm");
        if (!Ed25519SignatureProvider.ALGORITHM.equals(algorithm)) {
            throw new IllegalArgumentException("Unsupported signature algorithm: " + algorithm);
        }
        this.algorithm = algorithm;
        Objects.requireNonNull(signatureBytes, "signatureBytes");
        if (signatureBytes.length != Ed25519SignatureProvider.SIGNATURE_BYTES) {
            throw new IllegalArgumentException(
                    "Ed25519 signature must be exactly " + Ed25519SignatureProvider.SIGNATURE_BYTES + " bytes");
        }
        this.signatureBytes = signatureBytes.clone();
    }

    public static CatalogSignature ed25519(String keyId, byte[] signatureBytes) {
        return new CatalogSignature(keyId, Ed25519SignatureProvider.ALGORITHM, signatureBytes);
    }

    public String keyId() {
        return keyId;
    }

    public String algorithm() {
        return algorithm;
    }

    public byte[] signatureBytes() {
        return signatureBytes.clone();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CatalogSignature that)) {
            return false;
        }
        return keyId.equals(that.keyId)
                && algorithm.equals(that.algorithm)
                && Arrays.equals(signatureBytes, that.signatureBytes);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(keyId, algorithm);
        return 31 * result + Arrays.hashCode(signatureBytes);
    }
}
