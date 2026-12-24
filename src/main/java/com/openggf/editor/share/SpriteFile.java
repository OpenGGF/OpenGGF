package com.openggf.editor.share;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationLibraryJson;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Strict, bounded {@code .ogfsprite} files carrying one or more custom sprites and their palettes.
 *
 * <p>Uses {@link CreationLibraryJson} unchanged inside a versioned envelope, writes atomically
 * via a temporary file, and merges cleanly into a project's library with fresh ids, palette reuse
 * and clear capacity errors.
 */
public record SpriteFile(String author, String description, CreationLibrary library) {
    public static final String EXTENSION = ".ogfsprite";
    public static final String FORMAT = "OpenGGFSpriteFile";
    public static final int VERSION = 1;
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int MAX_AUTHOR = 128;
    public static final int MAX_DESCRIPTION = 256;

    private static final ObjectMapper MAPPER = strictMapper();

    public SpriteFile {
        author = cleanText(author, MAX_AUTHOR, "author");
        description = cleanText(description, MAX_DESCRIPTION, "description");
        Objects.requireNonNull(library, "library");
        if (library.creations().isEmpty()) {
            throw new IllegalArgumentException("A sprite file must contain at least one sprite");
        }
    }

    /** Result of merging an imported sprite file into a project's creation library. */
    public record MergeResult(
            CreationLibrary library,
            List<String> addedIds,
            int reusedPalettes,
            int addedPalettes) {
        public MergeResult {
            Objects.requireNonNull(library, "library");
            addedIds = List.copyOf(Objects.requireNonNull(addedIds, "addedIds"));
        }
    }

    /** Extracts a chosen subset of creations from a library, compacting only the palettes they use. */
    public static SpriteFile extract(CreationLibrary source, List<String> creationIds,
                                     String author, String description) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(creationIds, "creationIds");
        if (creationIds.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one sprite to export");
        }
        List<CreationPalette> palettes = new ArrayList<>();
        Map<Integer, Integer> paletteRemap = new HashMap<>();
        List<CreationDefinition> selected = new ArrayList<>(creationIds.size());
        Set<String> seen = new HashSet<>();
        for (String id : creationIds) {
            if (!seen.add(id)) continue;
            CreationDefinition creation = source.find(id);
            if (creation == null) {
                throw new IllegalArgumentException("Sprite not found in project: " + id);
            }
            int paletteSlot = creation.palette();
            if (creation.usesCustomPalette()) {
                int oldIndex = paletteSlot - CreationDefinition.CUSTOM_PALETTE;
                int newIndex = paletteRemap.computeIfAbsent(oldIndex, idx -> {
                    palettes.add(source.palettes().get(idx));
                    return palettes.size() - 1;
                });
                paletteSlot = CreationDefinition.CUSTOM_PALETTE + newIndex;
            }
            selected.add(new CreationDefinition(
                    creation.id(), creation.name(), creation.width(), creation.height(), paletteSlot,
                    creation.frames(), creation.animations(), creation.hitbox(), creation.behaviour()));
        }
        return new SpriteFile(author, description, new CreationLibrary(palettes, selected));
    }

    /** Encodes this sprite file to strict UTF-8 JSON using {@link CreationLibraryJson} unchanged. */
    public byte[] encode() throws IOException {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("author", author);
        root.put("description", description);
        root.set("library", CreationLibraryJson.toJson(library));
        byte[] bytes = MAPPER.writeValueAsBytes(root);
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
        }
        return bytes;
    }

    /** Writes a {@code .ogfsprite} file atomically; a failure leaves any existing file intact. */
    public static Path write(Path file, SpriteFile spriteFile) throws IOException {
        Objects.requireNonNull(spriteFile, "spriteFile");
        Path target = spritePath(file);
        byte[] bytes = spriteFile.encode();
        // Verify strict decode before publishing.
        decode(bytes);
        Path parent = Objects.requireNonNull(target.getParent(), "sprite output parent");
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, "." + target.getFileName() + "-", ".tmp");
        boolean published = false;
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            published = true;
            return target;
        } finally {
            if (!published) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    /** Reads and validates a bounded {@code .ogfsprite} file from disk. */
    public static SpriteFile read(Path file) throws IOException {
        Path source = spritePath(file);
        if (Files.isSymbolicLink(source) || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Sprite file must be a regular file: " + source.getFileName());
        }
        long size = Files.size(source);
        if (size > MAX_BYTES) {
            throw new IOException("Sprite file " + source.getFileName() + " is "
                    + formatMiB(size) + ", which is " + formatMiB(size - MAX_BYTES)
                    + " over the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
        }
        try (InputStream input = Files.newInputStream(source, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new IOException("Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
            }
            return decode(bytes);
        }
    }

    /** Decodes and strictly validates an encoded {@code .ogfsprite} payload. */
    public static SpriteFile decode(byte[] bytes) throws IOException {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
        } catch (IOException badUtf8) {
            throw new IOException("Sprite file is not valid UTF-8 text", badUtf8);
        }
        try (JsonParser parser = MAPPER.createParser(bytes)) {
            JsonNode root = MAPPER.readTree(parser);
            if (root == null || !root.isObject() || parser.nextToken() != null) {
                throw new IOException("Sprite file must contain exactly one JSON object");
            }
            Set<String> expected = Set.of("format", "version", "author", "description", "library");
            if (root.size() != expected.size()) {
                throw new IOException("Sprite file fields must be exactly " + new java.util.TreeSet<>(expected));
            }
            for (String field : expected) {
                if (!root.hasNonNull(field)) {
                    throw new IOException("Missing sprite file field: " + field);
                }
            }
            if (!root.get("format").isTextual() || !FORMAT.equals(root.get("format").textValue())) {
                throw new IOException("Unsupported sprite file format");
            }
            JsonNode version = root.get("version");
            if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != VERSION) {
                throw new IOException("Unsupported sprite file version");
            }
            JsonNode authorNode = root.get("author");
            JsonNode descriptionNode = root.get("description");
            if (!authorNode.isTextual() || !descriptionNode.isTextual()) {
                throw new IOException("Sprite file author and description must be text");
            }
            CreationLibrary parsed = CreationLibraryJson.parse(root.get("library"));
            return new SpriteFile(authorNode.textValue(), descriptionNode.textValue(), parsed);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid sprite file: " + invalid.getMessage(), invalid);
        }
    }

    /**
     * Merges {@code incoming} into {@code target}: assigns fresh ids on collision, reuses any
     * identical Genesis palette already in the project, and reports a clear error if palette,
     * sprite, or tile budgets have no room.
     */
    public static MergeResult mergeInto(CreationLibrary target, CreationLibrary incoming) throws IOException {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(incoming, "incoming");
        if (incoming.creations().isEmpty()) {
            throw new IOException("The sprite file contains no sprites to import");
        }

        int neededCreations = incoming.creations().size();
        int availableCreations = CreationLibrary.MAX_CREATIONS - target.creations().size();
        if (neededCreations > availableCreations) {
            throw new IOException("Not enough room for " + neededCreations + " sprite(s): this project has "
                    + target.creations().size() + " of " + CreationLibrary.MAX_CREATIONS
                    + " sprites (" + availableCreations + " free). Delete unused sprites first.");
        }

        int existingTiles = countTiles(target.creations());
        int incomingTiles = countTiles(incoming.creations());
        if (existingTiles + incomingTiles > CreationLibrary.MAX_TILES) {
            int over = (existingTiles + incomingTiles) - CreationLibrary.MAX_TILES;
            throw new IOException("Not enough tile room for these sprites: they need " + incomingTiles
                    + " tiles, which is " + over + " tiles over the " + CreationLibrary.MAX_TILES
                    + "-tile limit (" + (CreationLibrary.MAX_TILES - existingTiles) + " free).");
        }

        List<CreationPalette> mergedPalettes = new ArrayList<>(target.palettes());
        Map<Integer, Integer> paletteSlotRemap = new HashMap<>();
        int reusedPalettes = 0;
        int addedPalettes = 0;

        // Only bring in palettes actually referenced by incoming creations.
        for (CreationDefinition creation : incoming.creations()) {
            if (!creation.usesCustomPalette()) continue;
            int incomingIdx = creation.palette() - CreationDefinition.CUSTOM_PALETTE;
            if (paletteSlotRemap.containsKey(incomingIdx)) continue;
            CreationPalette candidate = incoming.palettes().get(incomingIdx);
            int existingMatch = findMatchingPalette(mergedPalettes, candidate);
            if (existingMatch >= 0) {
                paletteSlotRemap.put(incomingIdx, existingMatch);
                reusedPalettes++;
            } else {
                if (mergedPalettes.size() >= CreationLibrary.MAX_PALETTES) {
                    int stillNeeded = countUnmatchedPalettes(incoming, mergedPalettes, paletteSlotRemap);
                    throw new IOException("Not enough palette room: this project already uses "
                            + target.palettes().size() + " of " + CreationLibrary.MAX_PALETTES
                            + " custom palettes and needs " + stillNeeded
                            + " more. Remove an unused palette or re-import using an existing palette.");
                }
                int newIdx = mergedPalettes.size();
                mergedPalettes.add(candidate);
                paletteSlotRemap.put(incomingIdx, newIdx);
                addedPalettes++;
            }
        }

        CreationLibrary working = target.withPalettes(mergedPalettes);
        List<String> addedIds = new ArrayList<>(incoming.creations().size());
        for (CreationDefinition creation : incoming.creations()) {
            String freshId = working.freshId(creation.id());
            int mappedPalette = creation.usesCustomPalette()
                    ? CreationDefinition.CUSTOM_PALETTE
                            + paletteSlotRemap.get(creation.palette() - CreationDefinition.CUSTOM_PALETTE)
                    : creation.palette();
            CreationDefinition remapped = new CreationDefinition(
                    freshId, creation.name(), creation.width(), creation.height(), mappedPalette,
                    creation.frames(), creation.animations(), creation.hitbox(), creation.behaviour());
            working = working.with(remapped);
            addedIds.add(freshId);
        }
        return new MergeResult(working, addedIds, reusedPalettes, addedPalettes);
    }

    private static int findMatchingPalette(List<CreationPalette> existing, CreationPalette candidate) {
        int[] targetColors = candidate.colors();
        for (int i = 0; i < existing.size(); i++) {
            if (Arrays.equals(existing.get(i).colors(), targetColors)) {
                return i;
            }
        }
        return -1;
    }

    private static int countUnmatchedPalettes(CreationLibrary incoming, List<CreationPalette> mergedPalettes,
                                              Map<Integer, Integer> alreadyMapped) {
        Set<Integer> unmatched = new HashSet<>();
        for (CreationDefinition creation : incoming.creations()) {
            if (!creation.usesCustomPalette()) continue;
            int idx = creation.palette() - CreationDefinition.CUSTOM_PALETTE;
            if (alreadyMapped.containsKey(idx) || unmatched.contains(idx)) continue;
            if (findMatchingPalette(mergedPalettes, incoming.palettes().get(idx)) < 0) {
                unmatched.add(idx);
            }
        }
        return Math.max(1, unmatched.size());
    }

    private static int countTiles(List<CreationDefinition> creations) {
        int tiles = 0;
        for (CreationDefinition creation : creations) {
            tiles += creation.frames().size() * (creation.width() / 8) * (creation.height() / 8);
        }
        return tiles;
    }

    private static Path spritePath(Path file) {
        Path normalized = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (normalized.getFileName() == null
                || !normalized.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            throw new IllegalArgumentException("Sprite files must use the " + EXTENSION + " extension");
        }
        return normalized;
    }

    private static String cleanText(String value, int maxCodePoints, String field) {
        if (value == null) return "";
        if (value.codePointCount(0, value.length()) > maxCodePoints
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Sprite " + field + " must be printable text of at most "
                    + maxCodePoints + " characters");
        }
        return value.strip();
    }

    private static String formatMiB(long bytes) {
        return String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0));
    }

    private static ObjectMapper strictMapper() {
        StreamReadConstraints limits = StreamReadConstraints.builder()
                .maxDocumentLength(MAX_BYTES)
                .maxNestingDepth(16)
                .maxTokenCount(500_000)
                .maxStringLength(MAX_BYTES)
                .maxNameLength(64)
                .maxNumberLength(10)
                .build();
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(limits)
                .build();
        return EngineMappers.json(factory);
    }
}
