package com.openggf.mods.marketplace;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Objects;
import java.util.regex.Pattern;

/** Strict syntax, hex, Base64, timestamp, and digest helpers shared inside the marketplace package. */
final class MarketplaceSyntax {
    private static final String HEX_DIGITS = "0123456789abcdef";
    private static final Pattern SHA256_HEX = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9][a-z0-9._-]{0,123}\\.jar");
    private static final Pattern CATALOG_ID = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");
    private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,63}");
    private static final Pattern TRIAL_ID = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern STRICT_BASE64 = Pattern.compile("[A-Za-z0-9+/]+={0,2}");
    private static final int MAX_DOWNLOAD_URI_LENGTH = 512;

    private MarketplaceSyntax() {
    }

    static String requireSha256(String sha256, String fieldName) {
        Objects.requireNonNull(sha256, fieldName);
        if (!SHA256_HEX.matcher(sha256).matches()) {
            throw new IllegalArgumentException(fieldName + " must be 64 lowercase hexadecimal characters");
        }
        return sha256;
    }

    static String requireArtifactFileName(String fileName) {
        Objects.requireNonNull(fileName, "fileName");
        if (!FILE_NAME.matcher(fileName).matches() || fileName.contains("..")) {
            throw new IllegalArgumentException("Artifact fileName must be a safe lowercase .jar name: " + fileName);
        }
        return fileName;
    }

    static String requireCatalogId(String catalogId) {
        Objects.requireNonNull(catalogId, "catalogId");
        if (!CATALOG_ID.matcher(catalogId).matches() || catalogId.contains("..")) {
            throw new IllegalArgumentException("Invalid catalogId: " + catalogId);
        }
        return catalogId;
    }

    static String requireKeyId(String keyId) {
        Objects.requireNonNull(keyId, "keyId");
        if (!KEY_ID.matcher(keyId).matches() || keyId.contains("..")) {
            throw new IllegalArgumentException("Invalid keyId: " + keyId);
        }
        return keyId;
    }

    static String requireTrialId(String trialId) {
        Objects.requireNonNull(trialId, "trialId");
        if (!TRIAL_ID.matcher(trialId).matches()) {
            throw new IllegalArgumentException("Invalid trialId: " + trialId);
        }
        return trialId;
    }

    static String requireSafeText(String value, String fieldName, int maxChars, boolean allowEmpty) {
        Objects.requireNonNull(value, fieldName);
        if (!allowEmpty && value.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        if (value.length() > maxChars) {
            throw new IllegalArgumentException(fieldName + " exceeds " + maxChars + " characters");
        }
        rejectMalformedUnicodeOrControl(value, fieldName);
        return value;
    }

    static String requireSafeDownloadUri(String uri) {
        Objects.requireNonNull(uri, "downloadUri");
        if (uri.isEmpty() || uri.length() > MAX_DOWNLOAD_URI_LENGTH) {
            throw new IllegalArgumentException("downloadUri length must be between 1 and " + MAX_DOWNLOAD_URI_LENGTH);
        }
        rejectMalformedUnicodeOrControl(uri, "downloadUri");
        for (int i = 0; i < uri.length(); i++) {
            char c = uri.charAt(i);
            if (Character.isWhitespace(c) || c == '\\') {
                throw new IllegalArgumentException("downloadUri contains disallowed character");
            }
        }
        if (uri.startsWith("https://")) {
            String remainder = uri.substring("https://".length());
            if (remainder.isEmpty() || remainder.startsWith("/") || remainder.contains("..")) {
                throw new IllegalArgumentException("Invalid https downloadUri");
            }
            return uri;
        }
        // Relative catalog path: must not be absolute, scheme-like, or contain dot segments.
        if (uri.startsWith("/") || uri.contains("://") || uri.contains(":")) {
            throw new IllegalArgumentException("downloadUri must be an https:// URL or relative path");
        }
        String[] segments = uri.split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException("downloadUri contains unsafe path segment");
            }
        }
        return uri;
    }

    static Instant parseStrictUtcInstant(String text, String fieldName) {
        Objects.requireNonNull(text, fieldName);
        if (!text.endsWith("Z")) {
            throw new IllegalArgumentException(fieldName + " must be a UTC ISO-8601 instant ending in 'Z'");
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldName + " is not a valid ISO-8601 UTC instant: " + text, ex);
        }
    }

    static byte[] decodeStrictBase64(String encoded, String fieldName, int maxDecodedBytes) {
        Objects.requireNonNull(encoded, fieldName);
        if (encoded.isEmpty() || (encoded.length() & 3) != 0 || !STRICT_BASE64.matcher(encoded).matches()) {
            throw new IllegalArgumentException(fieldName + " is not valid canonical Base64");
        }
        int estimatedMax = (encoded.length() / 4) * 3;
        if (estimatedMax - 2 > maxDecodedBytes) {
            throw new IllegalArgumentException(fieldName + " exceeds decoded size limit");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(fieldName + " is not valid Base64", ex);
        }
        if (decoded.length > maxDecodedBytes) {
            throw new IllegalArgumentException(fieldName + " exceeds decoded size limit");
        }
        // Reject non-canonical trailing bits by verifying round-trip canonical Base64 encoding.
        if (!Base64.getEncoder().encodeToString(decoded).equals(encoded)) {
            throw new IllegalArgumentException(fieldName + " is not canonical Base64");
        }
        return decoded;
    }

    static String encodeBase64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(Objects.requireNonNull(bytes, "bytes"));
    }

    static String sha256Hex(byte[] data) {
        Objects.requireNonNull(data, "data");
        return toLowerHex(newSha256().digest(data));
    }

    static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", impossible);
        }
    }

    static boolean sha256Equals(String expectedHex, String actualHex) {
        if (expectedHex == null || actualHex == null
                || expectedHex.length() != 64 || actualHex.length() != 64) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.US_ASCII),
                actualHex.getBytes(StandardCharsets.US_ASCII));
    }

    static String toLowerHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0, o = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            out[o++] = HEX_DIGITS.charAt(value >>> 4);
            out[o++] = HEX_DIGITS.charAt(value & 0x0F);
        }
        return new String(out);
    }

    private static void rejectMalformedUnicodeOrControl(String value, String fieldName) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters");
            }
            if (Character.isHighSurrogate(c)) {
                if (++i == value.length() || !Character.isLowSurrogate(value.charAt(i))) {
                    throw new IllegalArgumentException(fieldName + " contains an unpaired Unicode surrogate");
                }
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException(fieldName + " contains an unpaired Unicode surrogate");
            }
        }
    }
}
