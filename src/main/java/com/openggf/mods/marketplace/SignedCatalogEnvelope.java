package com.openggf.mods.marketplace;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Signed transport envelope carrying exact raw UTF-8 catalog payload bytes (encoded in canonical
 * Base64) alongside one or more Ed25519 signatures. Signatures are always verified over the exact
 * decoded payload bytes rather than re-serialized JSON.
 */
public final class SignedCatalogEnvelope {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_SIGNATURES = 32;
    private static final int ENVELOPE_OVERHEAD_BYTES = 16 * 1024;
    private static final Set<String> ROOT_FIELDS = Set.of("formatVersion", "payloadBase64", "signatures");
    private static final Set<String> SIGNATURE_FIELDS = Set.of("keyId", "algorithm", "signatureBase64");

    private final int formatVersion;
    private final byte[] payloadBytes;
    private final List<CatalogSignature> signatures;

    public SignedCatalogEnvelope(int formatVersion, byte[] payloadBytes, List<CatalogSignature> signatures) {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported signed envelope formatVersion: " + formatVersion);
        }
        Objects.requireNonNull(payloadBytes, "payloadBytes");
        if (payloadBytes.length == 0) {
            throw new IllegalArgumentException("Signed catalog payload must not be empty");
        }
        Objects.requireNonNull(signatures, "signatures");
        if (signatures.isEmpty() || signatures.size() > MAX_SIGNATURES) {
            throw new IllegalArgumentException(
                    "Signed catalog envelope must carry between 1 and " + MAX_SIGNATURES + " signatures");
        }
        Set<String> seenKeyIds = new HashSet<>();
        List<CatalogSignature> copy = new ArrayList<>(signatures.size());
        for (CatalogSignature signature : signatures) {
            Objects.requireNonNull(signature, "signature");
            if (!seenKeyIds.add(signature.keyId())) {
                throw new IllegalArgumentException("Duplicate signature keyId in envelope: " + signature.keyId());
            }
            copy.add(signature);
        }
        this.formatVersion = formatVersion;
        this.payloadBytes = payloadBytes.clone();
        this.signatures = List.copyOf(copy);
    }

    public static SignedCatalogEnvelope v1(byte[] exactPayloadBytes, List<CatalogSignature> signatures) {
        return new SignedCatalogEnvelope(FORMAT_VERSION, exactPayloadBytes, signatures);
    }

    public int formatVersion() {
        return formatVersion;
    }

    public byte[] payloadBytes() {
        return payloadBytes.clone();
    }

    public List<CatalogSignature> signatures() {
        return signatures;
    }

    /** Computes the maximum accepted serialized JSON envelope byte size for a given payload cap. */
    public static int maxEnvelopeBytesForPayloadLimit(int maxPayloadBytes) {
        long base64Bytes = ((long) maxPayloadBytes + 2L) / 3L * 4L;
        long total = base64Bytes + ENVELOPE_OVERHEAD_BYTES;
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Strict bounded parse rejecting duplicate fields, unknown fields, non-canonical Base64, and trailing data. */
    public static SignedCatalogEnvelope parse(byte[] envelopeJson, int maxPayloadBytes)
            throws PackageIntegrityException {
        Objects.requireNonNull(envelopeJson, "envelopeJson");
        if (maxPayloadBytes <= 0) {
            throw new IllegalArgumentException("maxPayloadBytes must be positive");
        }
        int maxEnvelopeBytes = maxEnvelopeBytesForPayloadLimit(maxPayloadBytes);
        if (envelopeJson.length == 0) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.INVALID_METADATA,
                    "Signed catalog envelope is empty");
        }
        if (envelopeJson.length > maxEnvelopeBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Signed catalog envelope exceeds maximum byte limit (" + maxEnvelopeBytes + ")");
        }
        int maxBase64Chars = (int) Math.min(Integer.MAX_VALUE, ((long) maxPayloadBytes + 2L) / 3L * 4L);
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(8)
                        .maxDocumentLength(maxEnvelopeBytes)
                        .maxStringLength(Math.max(1024, maxBase64Chars))
                        .maxNameLength(64)
                        .maxNumberLength(12)
                        .maxTokenCount(512)
                        .build())
                .build();
        try (JsonParser parser = factory.createParser(envelopeJson)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Signed catalog envelope must be a JSON object");
            Integer formatVersion = null;
            byte[] payloadBytes = null;
            List<CatalogSignature> signatures = null;
            Set<String> seen = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!ROOT_FIELDS.contains(field) || !seen.add(field)) {
                    throw invalidMetadata("Unexpected or duplicate envelope field: " + field);
                }
                JsonToken token = parser.nextToken();
                switch (field) {
                    case "formatVersion" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "envelope.formatVersion must be an integer");
                        formatVersion = parser.getIntValue();
                    }
                    case "payloadBase64" -> {
                        expect(token, JsonToken.VALUE_STRING, "envelope.payloadBase64 must be a string");
                        payloadBytes = MarketplaceSyntax.decodeStrictBase64(
                                parser.getText(), "payloadBase64", maxPayloadBytes);
                    }
                    case "signatures" -> {
                        expect(token, JsonToken.START_ARRAY, "envelope.signatures must be an array");
                        signatures = new ArrayList<>();
                        while (parser.nextToken() == JsonToken.START_OBJECT) {
                            if (signatures.size() >= MAX_SIGNATURES) {
                                throw invalidMetadata("Signed catalog envelope exceeds " + MAX_SIGNATURES + " signatures");
                            }
                            signatures.add(parseSignature(parser));
                        }
                        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of signatures array");
                    }
                    default -> throw invalidMetadata("Unexpected envelope field: " + field);
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of envelope object");
            if (parser.nextToken() != null) {
                throw invalidMetadata("Trailing content after signed catalog envelope");
            }
            if (formatVersion == null || payloadBytes == null || signatures == null) {
                throw invalidMetadata("Signed catalog envelope requires formatVersion, payloadBase64, and signatures");
            }
            return new SignedCatalogEnvelope(formatVersion, payloadBytes, signatures);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            String message = ex.getMessage() == null ? "Invalid signed catalog envelope" : ex.getMessage();
            PackageIntegrityException.ErrorCode code = message.contains("size limit")
                    ? PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE
                    : message.contains("signature") || message.contains("algorithm") || message.contains("keyId")
                            ? PackageIntegrityException.ErrorCode.SIGNATURE_INVALID
                            : PackageIntegrityException.ErrorCode.INVALID_METADATA;
            throw new PackageIntegrityException(code, message, ex);
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.INVALID_METADATA,
                    "Signed catalog envelope is not valid JSON: " + ex.getMessage(), ex);
        }
    }

    private static CatalogSignature parseSignature(JsonParser parser) throws IOException, PackageIntegrityException {
        String keyId = null;
        String algorithm = null;
        byte[] sigBytes = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!SIGNATURE_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate signature field: " + field);
            }
            JsonToken token = parser.nextToken();
            expect(token, JsonToken.VALUE_STRING, "signature." + field + " must be a string");
            switch (field) {
                case "keyId" -> keyId = parser.getText();
                case "algorithm" -> algorithm = parser.getText();
                case "signatureBase64" -> sigBytes = MarketplaceSyntax.decodeStrictBase64(
                        parser.getText(), "signatureBase64", Ed25519SignatureProvider.SIGNATURE_BYTES);
                default -> throw invalidMetadata("Unexpected signature field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of signature object");
        if (keyId == null || algorithm == null || sigBytes == null) {
            throw invalidMetadata("Signature entry requires keyId, algorithm, and signatureBase64");
        }
        return new CatalogSignature(keyId, algorithm, sigBytes);
    }

    public byte[] toJson() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", formatVersion);
            gen.writeStringField("payloadBase64", MarketplaceSyntax.encodeBase64(payloadBytes));
            gen.writeArrayFieldStart("signatures");
            for (CatalogSignature signature : signatures) {
                gen.writeStartObject();
                gen.writeStringField("keyId", signature.keyId());
                gen.writeStringField("algorithm", signature.algorithm());
                gen.writeStringField("signatureBase64", MarketplaceSyntax.encodeBase64(signature.signatureBytes()));
                gen.writeEndObject();
            }
            gen.writeEndArray();
            gen.writeEndObject();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        out.write('\n');
        return out.toByteArray();
    }

    private static void expect(JsonToken actual, JsonToken expected, String message) throws PackageIntegrityException {
        if (actual != expected) {
            throw invalidMetadata(message);
        }
    }

    private static PackageIntegrityException invalidMetadata(String message) {
        return new PackageIntegrityException(PackageIntegrityException.ErrorCode.INVALID_METADATA, message);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SignedCatalogEnvelope that)) {
            return false;
        }
        return formatVersion == that.formatVersion
                && Arrays.equals(payloadBytes, that.payloadBytes)
                && signatures.equals(that.signatures);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(formatVersion, signatures);
        return 31 * result + Arrays.hashCode(payloadBytes);
    }
}
