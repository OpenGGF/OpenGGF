package com.openggf.isolation.multiplayer;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Immutable 32-byte SHA-256 content hash used to bind a restricted multiplayer session
 * to an identical mod/content package on both hosts.
 */
public final class ContentHash {
    public static final int BYTE_LENGTH = 32;
    public static final int HEX_LENGTH = BYTE_LENGTH * 2;
    private static final HexFormat HEX = HexFormat.of();

    private final byte[] bytes;

    private ContentHash(byte[] bytes) {
        this.bytes = bytes;
    }

    /** Creates a {@code ContentHash} from an exact 32-byte SHA-256 digest. */
    public static ContentHash ofBytes(byte[] sha256Bytes) {
        Objects.requireNonNull(sha256Bytes, "sha256Bytes");
        if (sha256Bytes.length != BYTE_LENGTH) {
            throw new IllegalArgumentException(
                    "Content hash must be exactly " + BYTE_LENGTH + " bytes, got " + sha256Bytes.length);
        }
        return new ContentHash(sha256Bytes.clone());
    }

    /** Parses a 64-character hexadecimal SHA-256 digest (case-insensitive). */
    public static ContentHash parseHex(String hex) {
        Objects.requireNonNull(hex, "hex");
        String trimmed = hex.trim();
        if (trimmed.length() != HEX_LENGTH) {
            throw new IllegalArgumentException(
                    "Content hash hex must be " + HEX_LENGTH + " characters, got " + trimmed.length());
        }
        byte[] decoded = HEX.parseHex(trimmed);
        return new ContentHash(decoded);
    }

    /** Computes the SHA-256 content hash of the supplied bytes. */
    public static ContentHash sha256(byte[] content) {
        Objects.requireNonNull(content, "content");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return new ContentHash(md.digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable in JDK", e);
        }
    }

    /** Returns a defensive copy of the 32-byte digest. */
    public byte[] toByteArray() {
        return bytes.clone();
    }

    /** Returns the canonical 64-character lowercase hexadecimal representation. */
    public String toHex() {
        return HEX.formatHex(bytes);
    }

    /** Returns the first 12 hex characters for compact host UI/CLI display. */
    public String shortHex() {
        return HEX.formatHex(bytes, 0, 6);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ContentHash that)) {
            return false;
        }
        return MessageDigest.isEqual(this.bytes, that.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
        return "ContentHash[" + shortHex() + "...]";
    }
}
