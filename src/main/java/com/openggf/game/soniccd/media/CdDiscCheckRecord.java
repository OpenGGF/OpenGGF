package com.openggf.game.soniccd.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.data.cd.ChdDiscImage;
import com.openggf.data.cd.DiscImage;
import com.openggf.data.cd.DiscTrack;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * A machine-local note that one Sonic CD CHD passed the whole-disc check, so a player's next start can
 * reuse the identity instead of hashing the disc again.
 *
 * <p>It is kept only for a CHD whose hunks all carry CRC-16s: every later read is still checked
 * against them, so damage that keeps the file's stamp is caught when the damaged hunk is read. A CUE/BIN
 * set or an uncompressed CHD has no such check and is never recorded. The note names what identifies
 * the file (resolved path, size, modification time at full precision, the file key where the platform
 * has one, and the CHD header's raw-data and overall SHA-1) plus the {@link CdObservedMediaIdentity}
 * the check observed. Recall requires every field to match and the record format and identity
 * definition to be this build's; anything missing, different, unreadable or malformed reads as no
 * record, and the caller runs the full check. Only an accepted disc is ever written, atomically.
 */
final class CdDiscCheckRecord {
    static final String FORMAT = "openggf-soniccd-disc-check";
    static final int VERSION = 1;
    private static final Logger LOGGER = Logger.getLogger(CdDiscCheckRecord.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();

    /** What identifies the checked file. */
    record Stamp(String path, long size, String modified, String fileKey, String rawSha1, String overallSha1) {
        Stamp {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(modified, "modified");
            Objects.requireNonNull(rawSha1, "rawSha1");
            Objects.requireNonNull(overallSha1, "overallSha1");
        }
    }

    private CdDiscCheckRecord() { }

    /** The disc's stamp now, or empty when this kind of disc is never recorded. */
    static Optional<Stamp> stampOf(DiscImage disc) throws IOException {
        if (!(disc instanceof ChdDiscImage chd) || !chd.hunksChecksummed()) return Optional.empty();
        Path real = chd.descriptorPath().toRealPath();
        BasicFileAttributes attributes = Files.readAttributes(real, BasicFileAttributes.class);
        Object key = attributes.fileKey();
        return Optional.of(new Stamp(real.toString(), attributes.size(),
                attributes.lastModifiedTime().toInstant().toString(), key == null ? null : key.toString(),
                chd.rawDataSha1Hex(), chd.overallSha1Hex()));
    }

    /** The recorded identity when {@code record} holds exactly {@code stamp}; empty for anything else. */
    static Optional<CdObservedMediaIdentity> recall(Path record, Stamp stamp) {
        if (!Files.isRegularFile(record)) return Optional.empty();
        try {
            JsonNode root = JSON.readTree(Files.readAllBytes(record));
            if (root == null || !FORMAT.equals(text(root, "format")) || root.path("version").asInt(-1) != VERSION
                    || !CdObservedMediaIdentity.DEFINITION.equals(text(root, "definition"))) {
                return Optional.empty();
            }
            Stamp recorded = new Stamp(text(root, "path"), number(root, "size"), text(root, "modified"),
                    root.path("fileKey").isNull() ? null : text(root, "fileKey"),
                    text(root, "rawSha1"), text(root, "overallSha1"));
            if (!recorded.equals(stamp)) return Optional.empty();
            return Optional.of(identity(root.path("identity")));
        } catch (IOException unreadable) {
            LOGGER.info("Sonic CD disc check record not used: " + unreadable.getMessage());
            return Optional.empty();
        }
    }

    /** Writes the note for an accepted disc, replacing any earlier one in a single move. */
    static void remember(Path record, Stamp stamp, CdObservedMediaIdentity identity) throws IOException {
        if (identity.originalContainer().isPresent()) {
            throw new IllegalArgumentException("A player's disc is checked without an original container");
        }
        ObjectNode root = JSON.createObjectNode();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("definition", identity.definition());
        root.put("path", stamp.path());
        root.put("size", stamp.size());
        root.put("modified", stamp.modified());
        if (stamp.fileKey() == null) root.putNull("fileKey");
        else root.put("fileKey", stamp.fileKey());
        root.put("rawSha1", stamp.rawSha1());
        root.put("overallSha1", stamp.overallSha1());
        ObjectNode observed = root.putObject("identity");
        observed.put("normalizedSha256", identity.normalizedSha256());
        fileHash(observed.putObject("cue"), identity.cue());
        ArrayNode files = observed.putArray("binaryFiles");
        for (var file : identity.binaryFiles()) fileHash(files.addObject(), file);
        ArrayNode tracks = observed.putArray("tracks");
        for (var track : identity.tracks()) {
            ObjectNode node = tracks.addObject();
            node.put("number", track.number());
            node.put("mode", track.mode().name());
            node.put("discIndex01Frame", track.discIndex01Frame());
            node.put("programFrames", track.programFrames());
            node.put("storedPregapFrames", track.storedPregapFrames());
            node.put("syntheticPregapFrames", track.syntheticPregapFrames());
            node.put("storedFramesSha256", track.storedFramesSha256());
        }
        Path parent = record.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, record.getFileName().toString(), ".tmp");
        try {
            Files.write(temporary, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(root));
            try {
                Files.move(temporary, record, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, record, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Removes the note, so the next start runs the full check. */
    static void forget(Path record) {
        try {
            Files.deleteIfExists(record);
        } catch (IOException failure) {
            LOGGER.warning("Could not remove the Sonic CD disc check record: " + failure.getMessage());
        }
    }

    private static CdObservedMediaIdentity identity(JsonNode node) throws IOException {
        List<CdObservedMediaIdentity.FileHash> files = new ArrayList<>();
        for (JsonNode file : array(node, "binaryFiles")) files.add(fileHash(file));
        List<CdObservedMediaIdentity.TrackContent> tracks = new ArrayList<>();
        for (JsonNode track : array(node, "tracks")) {
            tracks.add(new CdObservedMediaIdentity.TrackContent((int) number(track, "number"),
                    mode(text(track, "mode")), number(track, "discIndex01Frame"),
                    number(track, "programFrames"), number(track, "storedPregapFrames"),
                    number(track, "syntheticPregapFrames"), text(track, "storedFramesSha256")));
        }
        if (files.isEmpty() || tracks.isEmpty()) throw new IOException("record has no files or tracks");
        return new CdObservedMediaIdentity(CdObservedMediaIdentity.DEFINITION, text(node, "normalizedSha256"),
                fileHash(node.path("cue")), files, Optional.empty(), tracks);
    }

    private static void fileHash(ObjectNode node, CdObservedMediaIdentity.FileHash hash) {
        node.put("path", hash.path());
        node.put("bytes", hash.bytes());
        node.put("sha256", hash.sha256());
    }

    private static CdObservedMediaIdentity.FileHash fileHash(JsonNode node) throws IOException {
        return new CdObservedMediaIdentity.FileHash(text(node, "path"), number(node, "bytes"), text(node, "sha256"));
    }

    private static DiscTrack.Mode mode(String name) throws IOException {
        for (DiscTrack.Mode mode : DiscTrack.Mode.values()) {
            if (mode.name().equals(name)) return mode;
        }
        throw new IOException("record names an unknown track mode " + name);
    }

    private static JsonNode array(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isArray()) throw new IOException("record field " + field + " is not a list");
        return value;
    }

    private static String text(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isTextual()) throw new IOException("record field " + field + " is missing");
        return value.asText();
    }

    private static long number(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isIntegralNumber()) throw new IOException("record field " + field + " is missing");
        return value.asLong();
    }
}
