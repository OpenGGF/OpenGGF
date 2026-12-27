package com.openggf.editor.project;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.platform.HexBytes;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.stamp.ProjectShelf;
import com.openggf.editor.stamp.ProjectShelfJson;
import com.openggf.game.GameId;
import com.openggf.game.modzone.ModObjectZoneSet;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.Set;

/** Bounded complete .ogfproject files; failure never replaces the preceding project. */
public final class EditorProjectStore {
    private static final String FORMAT = "OpenGGFEditorProject";
    private static final int VERSION = 1;
    static final int MAX_BYTES = 64 * 1024 * 1024;
    private final ObjectMapper mapper;
    private final AtomicPublisher publisher;

    public EditorProjectStore() {
        this(AtomicFiles::replace);
    }

    EditorProjectStore(AtomicPublisher publisher) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        mapper = projectMapper();
    }

    static ObjectMapper projectMapper() {
        StreamReadConstraints limits = StreamReadConstraints.builder().maxDocumentLength(MAX_BYTES)
                .maxNestingDepth(24).maxTokenCount(4_000_000).maxStringLength(MAX_BYTES)
                .maxNameLength(64).maxNumberLength(10).build();
        JsonFactory factory = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(limits).build();
        return EngineMappers.json(factory).enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    /** Everything a project file holds, captured so a background thread can write or draw it. */
    public record Snapshot(
            EditorProjectMetadata metadata,
            /* The stage it was made from as it is played, with the colours that stay as they are; null for none. */
            com.openggf.game.modzone.ModLevelSettings.SourceStage stage,
            EditorProjectLevel level,
            EditorProjectAssets assets,
            com.openggf.game.internal.NativeProjectSource nativeSource,
            EditorProjectMedia media,
            com.openggf.level.objects.creation.CreationLibrary creations,
            com.openggf.level.objects.creation.LookSet looks,
            ProjectShelf shelf,
            Path originalPath
    ) {
        public Snapshot {
            Objects.requireNonNull(metadata, "metadata");
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(assets, "assets");
            Objects.requireNonNull(media, "media");
            Objects.requireNonNull(creations, "creations");
            Objects.requireNonNull(looks, "looks");
            Objects.requireNonNull(shelf, "shelf");
        }
    }

    /** Captures an immutable snapshot on the calling thread without altering the document's save state. */
    public static Snapshot captureSnapshot(EditorProjectDocument document) {
        Objects.requireNonNull(document, "document");
        return new Snapshot(document.metadata(), document.playSettings().source(), document.snapshot(), document.assets(),
                document.nativeSource(), document.media(), document.creations(), document.looks(), document.shelf(), document.originPath());
    }

    /** Encodes a complete bounded project envelope without writing to disk. */
    public byte[] encode(EditorProjectDocument document) throws IOException {
        return encode(captureSnapshot(document));
    }

    private byte[] encode(Snapshot snapshot) throws IOException {
        com.openggf.level.objects.authored.AuthoredGizmos.validateSprites(snapshot.level().getObjects(), snapshot.creations());
        // The colours that stay as they are go along: a project that is shared from its file has nothing to compare its own with.
        var stage = snapshot.stage();
        var metadata = stage == null || !stage.movingTiles() ? snapshot.metadata()
                : snapshot.metadata().withSettings(snapshot.metadata().settings().withSource(stage));
        Payload payload = new Payload(MetadataState.capture(metadata), EditorProjectState.capture(snapshot.level()),
                snapshot.assets(), snapshot.nativeSource(),
                snapshot.media().isEmpty() ? null : EditorProjectMedia.toJson(snapshot.media()),
                snapshot.creations().isEmpty() ? null
                        : com.openggf.level.objects.creation.CreationLibraryJson.toJson(snapshot.creations()),
                snapshot.looks().entries().isEmpty() ? null : com.openggf.level.objects.creation.LookJson.write(snapshot.looks()),
                snapshot.shelf().equals(ProjectShelf.EMPTY) ? null : ProjectShelfJson.toJson(snapshot.shelf()));
        byte[] payloadBytes = mapper.writeValueAsBytes(payload);
        byte[] bytes = mapper.writeValueAsBytes(new Envelope(FORMAT, VERSION, payload, checksum(payloadBytes)));
        if (bytes.length > MAX_BYTES) throw new IOException("Project exceeds the 64 MiB storage limit");
        return bytes;
    }

    /** Writes an immutable snapshot over {@code file}, whatever is there, without touching any document savepoint. */
    public void saveSnapshot(Path file, Snapshot snapshot) throws IOException {
        writeAtomic(projectPath(file), encode(Objects.requireNonNull(snapshot, "snapshot")), publisher);
    }

    /**
     * Saves to a new file, or to the document's own file while that still holds what this document read from it or last
     * saved to it. Any other file stays as it is ({@link ProjectChangedException}).
     */
    public void save(Path file, EditorProjectDocument document) throws IOException {
        save(file, document, document.ownsFile(file) ? document.revision() : null);
    }

    /** Saves over {@code file} only while it holds {@code replacing}, the {@link #revision} its creator agreed to replace. */
    public void save(Path file, EditorProjectDocument document, String replacing) throws IOException {
        Path target = projectPath(file);
        Snapshot snapshot = captureSnapshot(document);
        byte[] bytes = encode(snapshot);
        writeAtomic(target, bytes, (temporary, to) -> {
            if (requireUnchanged(to, replacing)) publisher.publish(temporary, to);
            else try { AtomicFiles.create(temporary, to); }
            catch (FileAlreadyExistsException appeared) { throw new ProjectChangedException(to); }
        });
        document.markSaved(target, checksum(bytes), snapshot.metadata(), snapshot.level());
    }

    /** Tells what is in {@code file} right now from anything else that could be; null when there is no file. */
    public static String revision(Path file) throws IOException {
        try (var input = new DigestInputStream(Files.newInputStream(file), sha256())) {
            input.transferTo(java.io.OutputStream.nullOutputStream());
            return HexBytes.format(input.getMessageDigest().digest());
        } catch (NoSuchFileException nothing) {
            return null;
        }
    }

    /** Refuses when {@code file} holds anything but {@code revision}. Returns false when there is no file, so nothing to lose. */
    public static boolean requireUnchanged(Path file, String revision) throws IOException {
        String now = revision(file);
        if (now != null && !now.equals(revision)) throw new ProjectChangedException(file);
        return now != null;
    }

    private void writeAtomic(Path target, byte[] bytes, AtomicPublisher publisher) throws IOException {
        Path parent = target.getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, "." + target.getFileName() + "-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            // Read back the actual staged bytes, not only the in-memory snapshot.
            decode(readBounded(temporary));
            publisher.publish(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Opens a project file as an unsaved working document (used when restoring recovery or an old version). */
    public EditorProjectDocument openAsUnsaved(Path file) throws IOException {
        return openAsUnsaved(file, null);
    }

    /**
     * Opens a recovery or backup project file as an unsaved working document while remembering
     * {@code originalProjectFile} so project-relative custom music/art stay reachable and Save can
     * offer overwriting the original or saving a new copy.
     */
    public EditorProjectDocument openAsUnsaved(Path file, Path originalProjectFile) throws IOException {
        Path source = projectPath(file);
        EditorProjectDocument doc = decode(readBounded(source));
        if (originalProjectFile != null) doc.setOriginPath(originalProjectFile);
        return doc;
    }

    public EditorProjectDocument open(Path file) throws IOException {
        Path source = projectPath(file);
        byte[] bytes = readBounded(source);
        EditorProjectDocument document = decode(bytes);
        document.markSaved(source, checksum(bytes), document.metadata(), document.snapshot());
        return document;
    }

    /** Decodes a bounded owned asset without retaining a filesystem path. */
    public EditorProjectDocument decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Project exceeds the 64 MiB storage limit");
        try (JsonParser parser = mapper.createParser(bytes)) {
            JsonNode node = mapper.readTree(parser);
            if (node == null || !node.isObject() || parser.nextToken() != null) throw new IOException("Project must contain exactly one JSON object");
            Set<String> allowed = Set.of("format", "version", "payload", "checksum");
            var fields = node.fieldNames();
            while (fields.hasNext()) if (!allowed.contains(fields.next())) throw new IOException("Unknown project envelope field");
            if (!node.path("format").isTextual() || !FORMAT.equals(node.path("format").textValue())
                    || !node.path("version").isIntegralNumber() || !node.path("version").canConvertToInt()
                    || node.path("version").intValue() != VERSION) throw new IOException("Unsupported project format or version");
            JsonNode rawPayload = node.get("payload");
            if (rawPayload == null || !rawPayload.isObject() || !node.path("checksum").isTextual()
                    || !checksum(mapper.writeValueAsBytes(rawPayload)).equals(node.path("checksum").textValue())) {
                throw new IOException("Project checksum does not match its complete payload");
            }
            EditorProjectAssets.validateJson(rawPayload.get("assets"));
            // Version-one flat projects predate the optional native source and media fields.
            var decodedPayload = rawPayload.deepCopy();
            if (!decodedPayload.has("nativeSource")) ((com.fasterxml.jackson.databind.node.ObjectNode) decodedPayload).putNull("nativeSource");
            if (!decodedPayload.has("looks")) ((com.fasterxml.jackson.databind.node.ObjectNode) decodedPayload).putNull("looks");
            if (!decodedPayload.has("creations")) ((com.fasterxml.jackson.databind.node.ObjectNode) decodedPayload).putNull("creations");
            if (!decodedPayload.has("media")) ((com.fasterxml.jackson.databind.node.ObjectNode) decodedPayload).putNull("media");
            // Stamps and favourites, absent until there are any.
            if (!decodedPayload.has("shelf")) ((com.fasterxml.jackson.databind.node.ObjectNode) decodedPayload).putNull("shelf");
            Payload payload = mapper.treeToValue(decodedPayload, Payload.class);
            payload.level().validate();
            EditorProjectMedia media = EditorProjectMedia.parse(payload.media());
            EditorProjectMetadata metadata = payload.metadata().metadata();
            EditorProjectLevel level = new EditorProjectLevel(payload.level(), null);
            if (metadata.minX() != level.getMinX() || metadata.maxX() != level.getMaxX()
                    || metadata.minY() != level.getMinY() || metadata.maxY() != level.getMaxY()) {
                throw new IOException("Project metadata and level bounds disagree");
            }
            var document = EditorProjectDocument.restore(metadata, level, payload.nativeSource());
            if (rawPayload.has("looks")) document.setLooks(com.openggf.level.objects.creation.LookJson.parse(rawPayload.get("looks")));
            if (rawPayload.has("creations")) document.setCreations(com.openggf.level.objects.creation.CreationLibraryJson.parse(rawPayload.get("creations")));
            com.openggf.level.objects.authored.AuthoredGizmos.validateSprites(level.getObjects(), document.creations());
            document.restoreAssets(payload.assets());
            document.setMedia(media);
            if (payload.shelf() != null && !payload.shelf().isNull()) document.setShelf(ProjectShelfJson.parse(payload.shelf()));
            document.requireObjectPreviewLibrary();
            return document;
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new IOException("Invalid project data: " + error.getMessage(), error);
        }
    }

    private static Path projectPath(Path file) {
        Path path = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (path.getFileName() == null || !path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".ogfproject")) {
            throw new IllegalArgumentException("Project files must use the .ogfproject extension");
        }
        return path;
    }

    static byte[] readBounded(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) throw new IOException("Project exceeds the 64 MiB storage limit");
        try (var input = Files.newInputStream(file)) {
            return readBounded(input);
        }
    }

    static byte[] readBounded(java.io.InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw new IOException("Project exceeds the 64 MiB storage limit");
        return bytes;
    }

    static String checksum(byte[] bytes) { return HexBytes.format(sha256().digest(bytes)); }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    record Envelope(String format, int version, Payload payload, String checksum) {}
    record Payload(MetadataState metadata, EditorProjectState level, EditorProjectAssets assets,
            com.openggf.game.internal.NativeProjectSource nativeSource, JsonNode media,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) JsonNode creations,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) JsonNode looks,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) JsonNode shelf) {}
    record MetadataState(String gameCode, String name, int sourceZone, int sourceAct, String sourceFingerprint,
            int startX, int startY, int minX, int maxX, int minY, int maxY, MusicState music, String objectZoneSet, JsonNode settings, java.util.List<String> campaign) {
        static MetadataState capture(EditorProjectMetadata value) {
            return new MetadataState(value.gameId().code(), value.name(), value.sourceZone(), value.sourceAct(), value.sourceFingerprint(),
                    value.startX(), value.startY(), value.minX(), value.maxX(), value.minY(), value.maxY(), MusicState.capture(value.music()),
                    value.objectZoneSet() == null ? null : value.objectZoneSet().name(),
                    com.openggf.game.modzone.ModLevelSettingsJson.toJson(value.settings()), value.campaign().projectPaths());
        }
        EditorProjectMetadata metadata() throws IOException {
            return new EditorProjectMetadata(GameId.fromCode(gameCode), name, sourceZone, sourceAct, sourceFingerprint,
                    startX, startY, minX, maxX, minY, maxY, music.music(), objectZoneSet == null ? null : ModObjectZoneSet.valueOf(objectZoneSet),
                    com.openggf.game.modzone.ModLevelSettingsJson.parse(settings), new EditorCampaign(campaign));
        }
    }
    record MusicState(Integer stockId, String owner, String localName) {
        static MusicState capture(FullLevelExporter.ExportMusic value) {
            return value instanceof FullLevelExporter.ExportMusic.Stock stock ? new MusicState(stock.id(), null, null)
                    : new MusicState(null, ((FullLevelExporter.ExportMusic.Track) value).owner(), ((FullLevelExporter.ExportMusic.Track) value).localName());
        }
        FullLevelExporter.ExportMusic music() {
            if (stockId != null && owner == null && localName == null) return new FullLevelExporter.ExportMusic.Stock(stockId);
            if (stockId == null && owner != null && localName != null) return new FullLevelExporter.ExportMusic.Track(owner, localName);
            throw new IllegalArgumentException("Project music requires exactly one stock id or owned track key");
        }
    }
    @FunctionalInterface interface AtomicPublisher { void publish(Path temporary, Path target) throws IOException; }
}
