package com.openggf.mods.marketplace;

import java.security.PublicKey;
import java.util.Arrays;
import java.util.Objects;

/**
 * Caller-supplied pinned Ed25519 public key used to verify signed isolated mod catalogs.
 * OpenGGF never hardcodes trust anchors or distribution keys in this package; callers construct
 * trusted keys explicitly.
 */
public final class TrustedCatalogKey {
    /** RFC 8410 DER SubjectPublicKeyInfo prefix for a 32-byte Ed25519 public key (OID 1.3.101.112). */
    private static final byte[] ED25519_SPKI_PREFIX = new byte[]{
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
    };
    public static final int RAW_KEY_BYTES = 32;
    public static final int SPKI_KEY_BYTES = ED25519_SPKI_PREFIX.length + RAW_KEY_BYTES;

    private final String keyId;
    private final byte[] x509SpkiPublicKey;
    private final String fingerprintSha256;

    private TrustedCatalogKey(String keyId, byte[] x509SpkiPublicKey) {
        this.keyId = MarketplaceSyntax.requireKeyId(keyId);
        if (!isValidEd25519Spki(x509SpkiPublicKey)) {
            throw new IllegalArgumentException("Public key must be a 44-byte RFC 8410 Ed25519 X.509 SPKI encoding");
        }
        this.x509SpkiPublicKey = x509SpkiPublicKey.clone();
        this.fingerprintSha256 = MarketplaceSyntax.sha256Hex(this.x509SpkiPublicKey);
    }

    /** Creates a pinned key from a 44-byte RFC 8410 X.509 SubjectPublicKeyInfo Ed25519 encoding. */
    public static TrustedCatalogKey fromX509Spki(String keyId, byte[] x509SpkiPublicKey) {
        Objects.requireNonNull(x509SpkiPublicKey, "x509SpkiPublicKey");
        return new TrustedCatalogKey(keyId, x509SpkiPublicKey);
    }

    /** Creates a pinned key from a raw 32-byte Ed25519 public key by prepending the RFC 8410 SPKI prefix. */
    public static TrustedCatalogKey fromRawEd25519(String keyId, byte[] rawPublicKey) {
        Objects.requireNonNull(rawPublicKey, "rawPublicKey");
        if (rawPublicKey.length != RAW_KEY_BYTES) {
            throw new IllegalArgumentException("Raw Ed25519 public key must be exactly 32 bytes");
        }
        byte[] spki = new byte[SPKI_KEY_BYTES];
        System.arraycopy(ED25519_SPKI_PREFIX, 0, spki, 0, ED25519_SPKI_PREFIX.length);
        System.arraycopy(rawPublicKey, 0, spki, ED25519_SPKI_PREFIX.length, RAW_KEY_BYTES);
        return new TrustedCatalogKey(keyId, spki);
    }

    /** Creates a pinned key from a JCA Ed25519 {@link PublicKey}. */
    public static TrustedCatalogKey fromPublicKey(String keyId, PublicKey publicKey) {
        Objects.requireNonNull(publicKey, "publicKey");
        byte[] encoded = publicKey.getEncoded();
        if (encoded == null) {
            throw new IllegalArgumentException("PublicKey has no X.509 SPKI encoding");
        }
        return new TrustedCatalogKey(keyId, encoded);
    }

    /** Returns true iff {@code encoded} is a 44-byte RFC 8410 Ed25519 X.509 SPKI key. */
    public static boolean isValidEd25519Spki(byte[] encoded) {
        if (encoded == null || encoded.length != SPKI_KEY_BYTES) {
            return false;
        }
        for (int i = 0; i < ED25519_SPKI_PREFIX.length; i++) {
            if (encoded[i] != ED25519_SPKI_PREFIX[i]) {
                return false;
            }
        }
        return true;
    }

    public String keyId() {
        return keyId;
    }

    public byte[] x509SpkiPublicKey() {
        return x509SpkiPublicKey.clone();
    }

    public byte[] rawPublicKey() {
        return Arrays.copyOfRange(x509SpkiPublicKey, ED25519_SPKI_PREFIX.length, SPKI_KEY_BYTES);
    }

    public String fingerprintSha256() {
        return fingerprintSha256;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TrustedCatalogKey that)) {
            return false;
        }
        return keyId.equals(that.keyId) && Arrays.equals(x509SpkiPublicKey, that.x509SpkiPublicKey);
    }

    @Override
    public int hashCode() {
        return 31 * keyId.hashCode() + Arrays.hashCode(x509SpkiPublicKey);
    }

    @Override
    public String toString() {
        return "TrustedCatalogKey[keyId=" + keyId + ", fingerprintSha256=" + fingerprintSha256 + "]";
    }
}
