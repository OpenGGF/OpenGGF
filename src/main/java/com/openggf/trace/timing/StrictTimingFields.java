package com.openggf.trace.timing;

import com.fasterxml.jackson.databind.JsonNode;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkKind;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

/** Strict field mechanics only; record schemas and stream identity belong to each loader. */
final class StrictTimingFields {
    private StrictTimingFields() {
    }

    static String requireText(Path path, int line, JsonNode node, String field, String exact)
            throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || (exact != null && !exact.equals(value.textValue()))) {
            throw rejected(path, "line " + line + " has invalid " + field);
        }
        return value.textValue();
    }

    static int requireInt(Path path, int line, JsonNode node, String field) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isInt()) {
            throw rejected(path, "line " + line + " has invalid " + field);
        }
        return value.intValue();
    }

    static long requireOrdinal(Path path, int line, JsonNode node) throws IOException {
        JsonNode value = node.get("ordinal");
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw rejected(path, "line " + line + " has invalid ordinal");
        }
        return value.longValue();
    }

    static HardwareServiceBoundary parseBoundary(Path path, int line, String wireName)
            throws IOException {
        return parseBoundary(path, line, wireName, false);
    }

    static HardwareServiceBoundary parseBoundary(Path path, int line, String wireName, boolean stageEntries)
            throws IOException {
        try {
            var boundary = HardwareServiceBoundary.fromWireName(wireName);
            if (boundary == HardwareServiceBoundary.STAGE_LOAD_ENTRY && !stageEntries) {
                throw rejected(path, "line " + line + " has invalid boundary");
            }
            return boundary;
        } catch (IllegalArgumentException e) {
            throw rejected(path, "line " + line + " has invalid boundary");
        }
    }

    static HardwareWorkKind parseKind(Path path, int line, String wireName) throws IOException {
        return parseKind(path, line, wireName, false);
    }

    static HardwareWorkKind parseKind(Path path, int line, String wireName, boolean stageEntries)
            throws IOException {
        HardwareWorkKind kind;
        try {
            kind = HardwareWorkKind.fromWireName(wireName);
        } catch (IllegalArgumentException e) {
            throw rejected(path, "line " + line + " has invalid kind");
        }
        if (!kind.recordable() || kind == HardwareWorkKind.SCD_STAGE_LOAD && !stageEntries) {
            throw rejected(path, "line " + line + " has invalid kind");
        }
        return kind;
    }

    static String decodeUtf8(Path path, String fileName) throws IOException {
        byte[] bytes;
        if (path.getFileName().toString().endsWith(".gz")) {
            try (InputStream input = Files.newInputStream(path);
                    GZIPInputStream gzip = new GZIPInputStream(input)) {
                bytes = gzip.readAllBytes();
            } catch (IOException e) {
                throw new IOException(path.getFileName() + ": invalid gzip stream", e);
            }
        } else {
            bytes = Files.readAllBytes(path);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw rejected(path, fileName + " must be valid UTF-8");
        }
    }

    static IOException rejected(Path path, String reason) {
        return new IOException(path.getFileName() + ": " + reason);
    }

}
