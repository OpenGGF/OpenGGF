package com.openggf.stageplay;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/** Strict versioned JSON persistence with bounded reads and atomic staged publication. */
public final class StageplayStore {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final ObjectMapper JSON = createMapper();

    private StageplayStore() { }

    public static StageplayDocument read(Path path) throws IOException {
        return remember(readScene(path));
    }

    /** Reads a saved scene with its props and holds. */
    public static StageplayScene readScene(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_BYTES) {
            throw new IOException("Stageplay file must be a regular file no larger than 8 MiB");
        }
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            // The second bound also covers a file growing after its size was checked.
            return decodeScene(input.readNBytes(MAX_BYTES + 1));
        }
    }

    /** Writes a scene without props or holds. Scenes that have them must use {@link #write(Path, StageplayScene)}. */
    public static void write(Path path, StageplayDocument document) throws IOException {
        // Saving a document read from a scene with props through this call would silently drop them.
        if (leftStagingBehind(document))
            throw new IOException("This scene has picture props or holds; save it with its props (StageplayScene)");
        write(path, StageplayScene.of(document));
    }

    public static void write(Path path, StageplayScene scene) throws IOException {
        Objects.requireNonNull(path, "path");
        byte[] bytes = encode(scene);
        if (!scene.equals(decodeScene(bytes))) throw new IOException("Stageplay serialization did not round-trip");
        Path destination = path.toAbsolutePath().normalize();
        Path parent = destination.getParent();
        if (parent == null || !Files.isDirectory(parent)) throw new IOException("Stageplay destination directory is missing");
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Stageplay destination is not a regular file");
        }
        Path staged = Files.createTempFile(parent, ".stageplay-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(staged, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            if (!scene.equals(readScene(staged))) throw new IOException("Staged Stageplay scene did not validate");
            // Atomic rename is required: unsupported file systems fail with the original intact.
            Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    public static byte[] encode(StageplayDocument document) throws IOException {
        return encode(StageplayScene.of(document));
    }

    /**
     * Encodes a scene. Without props or holds the bytes are exactly the document's own encoding;
     * with them, {@code props} and {@code holds} follow the document's fields.
     */
    public static byte[] encode(StageplayScene scene) throws IOException {
        Objects.requireNonNull(scene, "scene");
        StageplayDocument document = scene.document();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(8192);
        try (OutputStream bounded = new OutputStream() {
            private int count;

            @Override
            public void write(int value) throws IOException {
                reserve(1);
                bytes.write(value);
            }

            @Override
            public void write(byte[] source, int offset, int length) throws IOException {
                reserve(length);
                bytes.write(source, offset, length);
            }

            private void reserve(int length) throws IOException {
                if (length > MAX_BYTES - count) throw new IOException("Stageplay document exceeds 8 MiB");
                count += length;
            }
        }) {
            if (scene.staging().isEmpty()) JSON.writeValue(bounded, document);
            else {
                ObjectNode tree = JSON.valueToTree(document);
                StageplayStagingJson.write(scene.staging(), tree);
                JSON.writeValue(bounded, tree);
            }
        }
        return bytes.toByteArray();
    }

    public static StageplayDocument decode(byte[] bytes) throws IOException {
        return remember(decodeScene(bytes));
    }

    /** Decodes a saved scene with its props and holds. */
    public static StageplayScene decodeScene(byte[] bytes) throws IOException {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Stageplay input must contain 1 byte to 8 MiB");
        try {
            var tree = JSON.readTree(bytes);
            if (!(tree instanceof ObjectNode object)) throw new IOException("Stageplay document must be an object");
            var version = object.get("version");
            if (version == null || !version.isIntegralNumber() || !version.canConvertToInt())
                throw new IOException("Stageplay version must be an integer");
            int sourceVersion = version.intValue();
            if (sourceVersion == StageplayDocument.PREVIOUS_VERSION) upgradePrevious(object);
            else if (sourceVersion != StageplayDocument.VERSION)
                throw new IOException("Unsupported Stageplay version: " + sourceVersion);
            defaultSkinFonts(object);
            StageplayStaging staging = StageplayStagingJson.take(object);
            return new StageplayScene(JSON.treeToValue(object, StageplayDocument.class), staging);
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid Stageplay document: " + error.getMessage(), error);
        }
    }

    /**
     * Documents decoded from a scene that carried props or holds, so a host that later plays only the
     * document can say what it left behind. Weak: forgetting a document never changes behaviour.
     */
    private static final java.util.List<java.lang.ref.WeakReference<StageplayDocument>> DOCUMENTS_WITHOUT_STAGING =
            new java.util.ArrayList<>();

    private static StageplayDocument remember(StageplayScene scene) {
        if (scene.staging().isEmpty()) return scene.document();
        synchronized (DOCUMENTS_WITHOUT_STAGING) {
            DOCUMENTS_WITHOUT_STAGING.removeIf(reference -> reference.get() == null);
            DOCUMENTS_WITHOUT_STAGING.add(new java.lang.ref.WeakReference<>(scene.document()));
        }
        return scene.document();
    }

    /**
     * True when this very document instance was read by a document-only call from a scene that has
     * props or holds. Identity, not equality: an equal document built or read another way is free to save.
     */
    public static boolean leftStagingBehind(StageplayDocument document) {
        if (document == null) return false;
        synchronized (DOCUMENTS_WITHOUT_STAGING) {
            for (var reference : DOCUMENTS_WITHOUT_STAGING) if (reference.get() == document) return true;
        }
        return false;
    }

    /**
     * v9 shipped in 0.7. v10 adds only {@code puppets[].modes}; a v9 Live player never switches
     * mode, so its empty list reproduces the v9 meaning exactly. Every other field is unchanged
     * and still read strictly. Writes always use the current version.
     */
    private static void upgradePrevious(ObjectNode document) throws IOException {
        var puppets = document.get("puppets");
        if (puppets != null && puppets.isArray()) {
            for (var puppet : puppets) {
                if (!(puppet instanceof ObjectNode track)) continue; // strict binding reports the shape
                if (track.has("modes")) throw new IOException("Stageplay v9 puppets have no modes");
                track.putArray("modes");
            }
        }
        document.put("version", StageplayDocument.VERSION);
    }

    /**
     * A skin's {@code font} is written only when it names a font other than the scene font, so
     * documents that never choose one keep their exact bytes; an absent field reads as the scene font.
     */
    private static void defaultSkinFonts(ObjectNode document) {
        var skins = document.get("dialogueSkins");
        if (skins == null || !skins.isArray()) return; // strict binding reports the shape
        for (var skin : skins) if (skin instanceof ObjectNode value && !value.has("font")) value.put("font", "");
    }

    /** Writes a skin's {@code font} only when it names one, so scenes that choose none keep their bytes. */
    private abstract static class SkinFontOmittedWhenEmpty {
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
        abstract String font();
    }

    private static ObjectMapper createMapper() {
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(16).maxStringLength(4096).maxNameLength(64)
                        .maxNumberLength(32).maxDocumentLength(MAX_BYTES).maxTokenCount(3_000_000).build())
                .build();
        ObjectMapper mapper = EngineMappers.jsonBuilder(factory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                        DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .addMixIn(StageplayDocument.DialogueSkin.class, SkinFontOmittedWhenEmpty.class)
                .build();
        mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        return mapper;
    }
}
