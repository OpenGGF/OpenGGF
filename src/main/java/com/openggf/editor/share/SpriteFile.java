package com.openggf.editor.share;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.i18n.LocaleView;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationLibraryJson;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.image.PixelImage;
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

    /** Typed sprite-file failure carrying a localized creator-facing explanation. */
    public static final class SpriteFileException extends IOException implements ShareUserMessages.LocalizableFailure {
        public enum Kind { TOO_BIG, DAMAGED, EMPTY, UNSUPPORTED_VERSION, SPRITES_FULL, TILES_FULL, PALETTES_FULL }

        private final Kind kind;
        private final int needed;
        private final int used;
        private final int max;
        private final int free;
        private final int over;

        public SpriteFileException(Kind kind, String technicalMessage) {
            this(kind, technicalMessage, null, 0, 0, 0, 0, 0);
        }

        public SpriteFileException(Kind kind, String technicalMessage, Throwable cause) {
            this(kind, technicalMessage, cause, 0, 0, 0, 0, 0);
        }

        private SpriteFileException(Kind kind, String message, Throwable cause,
                                    int needed, int used, int max, int free, int over) {
            super(message, cause);
            this.kind = Objects.requireNonNull(kind, "kind");
            this.needed = needed;
            this.used = used;
            this.max = max;
            this.free = free;
            this.over = over;
        }

        static SpriteFileException spritesFull(int needed, int used, int max, int free) {
            String msg = UiMessages.text("share.error.sprites_full",
                    Map.of("needed", needed, "used", used, "max", max, "free", free));
            return new SpriteFileException(Kind.SPRITES_FULL, msg, null, needed, used, max, free, 0);
        }

        static SpriteFileException tilesFull(int needed, int over, int max, int free) {
            String msg = UiMessages.text("share.error.tiles_full",
                    Map.of("needed", needed, "over", over, "max", max, "free", free));
            return new SpriteFileException(Kind.TILES_FULL, msg, null, needed, 0, max, free, over);
        }

        static SpriteFileException palettesFull(int needed, int used, int max) {
            String msg = UiMessages.text("share.error.palettes_full",
                    Map.of("needed", needed, "used", used, "max", max));
            return new SpriteFileException(Kind.PALETTES_FULL, msg, null, needed, used, max, 0, 0);
        }

        public Kind kind() { return kind; }

        @Override
        public String userMessage(LocaleView messages) {
            return switch (kind) {
                case TOO_BIG -> messages.text("share.error.sprite_too_big");
                case DAMAGED -> messages.text("share.error.sprite_damaged");
                case EMPTY -> messages.text("share.error.sprite_empty");
                case UNSUPPORTED_VERSION -> messages.text("share.error.sprite_unsupported_version");
                case SPRITES_FULL -> messages.text("share.error.sprites_full",
                        Map.of("needed", needed, "used", used, "max", max, "free", free));
                case TILES_FULL -> messages.text("share.error.tiles_full",
                        Map.of("needed", needed, "over", over, "max", max, "free", free));
                case PALETTES_FULL -> messages.text("share.error.palettes_full",
                        Map.of("needed", needed, "used", used, "max", max));
            };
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
            throw new SpriteFileException(SpriteFileException.Kind.TOO_BIG,
                    "Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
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
        if (Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.NoSuchFileException(source.toString());
        }
        if (Files.isSymbolicLink(source) || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                    "Sprite file must be a regular file: " + source.getFileName());
        }
        long size = Files.size(source);
        if (size > MAX_BYTES) {
            throw new SpriteFileException(SpriteFileException.Kind.TOO_BIG,
                    "Sprite file " + source.getFileName() + " is "
                    + formatMiB(size) + ", which is " + formatMiB(size - MAX_BYTES)
                    + " over the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
        }
        try (InputStream input = Files.newInputStream(source, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new SpriteFileException(SpriteFileException.Kind.TOO_BIG,
                        "Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
            }
            return decode(bytes);
        }
    }

    /** Decodes and strictly validates an encoded {@code .ogfsprite} payload. */
    public static SpriteFile decode(byte[] bytes) throws IOException {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length > MAX_BYTES) {
            throw new SpriteFileException(SpriteFileException.Kind.TOO_BIG,
                    "Sprite file exceeds the " + (MAX_BYTES / (1024 * 1024)) + " MiB limit");
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
        } catch (IOException badUtf8) {
            throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                    "Sprite file is not valid UTF-8 text", badUtf8);
        }
        try (JsonParser parser = MAPPER.createParser(bytes)) {
            JsonNode root = MAPPER.readTree(parser);
            if (root == null || !root.isObject() || parser.nextToken() != null) {
                throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                        "Sprite file must contain exactly one JSON object");
            }
            Set<String> expected = Set.of("format", "version", "author", "description", "library");
            if (root.size() != expected.size()) {
                throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                        "Sprite file fields must be exactly " + new java.util.TreeSet<>(expected));
            }
            for (String field : expected) {
                if (!root.hasNonNull(field)) {
                    throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                            "Missing sprite file field: " + field);
                }
            }
            if (!root.get("format").isTextual() || !FORMAT.equals(root.get("format").textValue())) {
                throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                        "Unsupported sprite file format");
            }
            JsonNode version = root.get("version");
            if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != VERSION) {
                throw new SpriteFileException(SpriteFileException.Kind.UNSUPPORTED_VERSION,
                        "Unsupported sprite file version");
            }
            JsonNode authorNode = root.get("author");
            JsonNode descriptionNode = root.get("description");
            if (!authorNode.isTextual() || !descriptionNode.isTextual()) {
                throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                        "Sprite file author and description must be text");
            }
            CreationLibrary parsed = CreationLibraryJson.parse(root.get("library"));
            if (parsed.creations().isEmpty()) {
                throw new SpriteFileException(SpriteFileException.Kind.EMPTY,
                        "Sprite file contains no sprites");
            }
            return new SpriteFile(authorNode.textValue(), descriptionNode.textValue(), parsed);
        } catch (SpriteFileException typed) {
            throw typed;
        } catch (IOException | IllegalArgumentException invalid) {
            throw new SpriteFileException(SpriteFileException.Kind.DAMAGED,
                    "Invalid sprite file: " + invalid.getMessage(), invalid);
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
            throw new SpriteFileException(SpriteFileException.Kind.EMPTY,
                    "The sprite file contains no sprites to import");
        }

        int neededCreations = incoming.creations().size();
        int availableCreations = CreationLibrary.MAX_CREATIONS - target.creations().size();
        if (neededCreations > availableCreations) {
            throw SpriteFileException.spritesFull(neededCreations, target.creations().size(),
                    CreationLibrary.MAX_CREATIONS, availableCreations);
        }

        int existingTiles = countTiles(target.creations());
        int incomingTiles = countTiles(incoming.creations());
        if (existingTiles + incomingTiles > CreationLibrary.MAX_TILES) {
            int over = (existingTiles + incomingTiles) - CreationLibrary.MAX_TILES;
            throw SpriteFileException.tilesFull(incomingTiles, over,
                    CreationLibrary.MAX_TILES, CreationLibrary.MAX_TILES - existingTiles);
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
                    throw SpriteFileException.palettesFull(stillNeeded, target.palettes().size(),
                            CreationLibrary.MAX_PALETTES);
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

    /**
     * Renders a compact thumbnail sheet of up to 6 sprites from {@code library} for previewing a
     * {@code .ogfsprite} file before merging it into a project.
     */
    public static PixelImage renderThumbnailSheet(CreationLibrary library) {
        Objects.requireNonNull(library, "library");
        int count = Math.min(6, library.creations().size());
        if (count == 0) {
            return PixelImage.blank(32, 32);
        }
        int cols = Math.min(3, count);
        int rows = (count + cols - 1) / cols;
        int cell = 32;
        int pad = 4;
        int width = cols * cell + (cols + 1) * pad;
        int height = rows * cell + (rows + 1) * pad;
        int[] argb = new int[width * height];
        // Subtle dark checkerboard behind transparent sprite pixels so light & dark ink both read clearly.
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean light = (((x / 4) + (y / 4)) & 1) == 0;
                argb[y * width + x] = light ? 0xFF1A2540 : 0xFF131B30;
            }
        }
        CreationPalette fallbackPalette = defaultPreviewPalette();
        for (int i = 0; i < count; i++) {
            CreationDefinition creation = library.creations().get(i);
            CreationPalette palette = creation.usesCustomPalette()
                    ? library.palettes().get(creation.palette() - CreationDefinition.CUSTOM_PALETTE)
                    : fallbackPalette;
            PixelImage frame = SpritePictures.renderFrame(creation.frames().getFirst(),
                    creation.width(), creation.height(), palette);
            int col = i % cols;
            int row = i / cols;
            int dstX = pad + col * (cell + pad);
            int dstY = pad + row * (cell + pad);
            blitFitted(frame, argb, width, dstX, dstY, cell, cell);
        }
        return new PixelImage(width, height, argb);
    }

    private static void blitFitted(PixelImage src, int[] dst, int dstStride, int dstX, int dstY, int boxW, int boxH) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        double scale = Math.min((double) boxW / sw, (double) boxH / sh);
        int drawW = Math.max(1, (int) Math.round(sw * scale));
        int drawH = Math.max(1, (int) Math.round(sh * scale));
        int ox = dstX + (boxW - drawW) / 2;
        int oy = dstY + (boxH - drawH) / 2;
        for (int y = 0; y < drawH; y++) {
            int sy = Math.min(sh - 1, (y * sh) / drawH);
            for (int x = 0; x < drawW; x++) {
                int sx = Math.min(sw - 1, (x * sw) / drawW);
                int pixel = src.getRGB(sx, sy);
                if ((pixel >>> 24) >= 128) {
                    dst[(oy + y) * dstStride + (ox + x)] = pixel;
                }
            }
        }
    }

    private static CreationPalette defaultPreviewPalette() {
        int[] colors = {0, 0x0EEE, 0x0CCC, 0x0888, 0x0444, 0x000E, 0x00AE, 0x00EE,
                0x00E0, 0x0080, 0x0EE0, 0x0E80, 0x0E00, 0x0E0E, 0x080E, 0x0222};
        return new CreationPalette("Preview", colors);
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
