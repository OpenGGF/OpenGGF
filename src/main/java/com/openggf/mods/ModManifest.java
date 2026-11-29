package com.openggf.mods;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.game.ModKeySyntax;
import com.openggf.catalog.StockGameCatalog;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;

public record ModManifest(int formatVersion, String id, String name,
                          SemanticVersion version, List<String> authors, String description,
                          VersionRange engineApiRange, ModType type,
                          String baseGame, String entrypoint, List<ModDependency> dependencies,
                          Map<Integer, String> audioOverrides, Map<String, String> artOverrides,
                          String insertAfter, OptionalInt patternWindows, ModCompositionMetadata composition,
                          String campaign, List<ModCard> cards, String art) {
    static final int CURRENT_FORMAT_VERSION = 1;
    private static final Pattern ENTRYPOINT = Pattern.compile(
            "[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+");
    private static final Pattern INSERT_AFTER = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");

    public ModManifest {
        composition = Objects.requireNonNull(composition, "composition");
        composition.requireDistinctOwner(id);
        if (formatVersion != CURRENT_FORMAT_VERSION) throw new IllegalArgumentException("formatVersion must be 1");
        id = ModKeySyntax.requireManifestId(id);
        if(com.openggf.level.objects.HostObjectKeyRegistry.RESERVED_OWNER.equals(id))
            throw new IllegalArgumentException("The openggf owner is reserved for engine-provided content");
        name = requireDisplayText(name, "name");
        Objects.requireNonNull(version, "version");
        authors = List.copyOf(Objects.requireNonNull(authors, "authors"));
        if (authors.size() > 32) {
            throw new IllegalArgumentException("authors must contain at most 32 entries");
        }
        authors.forEach(author -> requireDisplayText(author, "author"));
        if (!Objects.requireNonNull(description, "description").isEmpty()) {
            description = requireDisplayText(description, "description");
        }
        Objects.requireNonNull(engineApiRange, "engineApiRange");
        Objects.requireNonNull(type, "type");
        requireBaseGame(type, baseGame);
        entrypoint = requireEntrypoint(entrypoint);
        cards = List.copyOf(cards);
        if (art != null) {
            if (type != ModType.PATCH)
                throw new IllegalArgumentException("Only patch mods may declare top-level art; use cards.art for games");
            art = ModCard.requirePngPath(art, "art");
        }
        if (type == ModType.PATCH && !cards.isEmpty())
            throw new IllegalArgumentException("Only game and standalone mods may declare cards");
        if (cards.size() > 16) throw new IllegalArgumentException("cards must contain at most 16 entries");
        Set<String> cardIds = new HashSet<>();
        for (ModCard card : cards) {
            ModKeySyntax.requireOwnedKey(id, card.id());
            if (!cardIds.add(card.id())) throw new IllegalArgumentException("Duplicate card id: " + card.id());
        }
        if (campaign != null) {
            campaign = requireArtPath(campaign, ModInputLimits.DEFAULT_MAX_ENTRY_NAME_BYTES);
            if (type != ModType.PATCH || "any".equals(baseGame) || entrypoint != null || insertAfter != null)
                throw new IllegalArgumentException("Data-only campaigns require an explicit stock patch host, no Java entrypoint and no stock insertion anchor");
        }
        dependencies = List.copyOf(Objects.requireNonNull(dependencies, "dependencies"));
        Set<String> dependencyIds = new HashSet<>();
        for (ModDependency dependency : dependencies) {
            if (!dependencyIds.add(dependency.id())) {
                throw new IllegalArgumentException("Duplicate dependency id: " + dependency.id());
            }
        }
        audioOverrides = Map.copyOf(Objects.requireNonNull(audioOverrides, "audioOverrides"));
        artOverrides = Map.copyOf(Objects.requireNonNull(artOverrides, "artOverrides"));
        audioOverrides.forEach((musicId, localName) -> {
            if (musicId == null || musicId < 0) {
                throw new IllegalArgumentException("audio override ids must be nonnegative");
            }
            ModKeySyntax.requireLocalName(localName);
        });
        artOverrides.forEach((stockKey, path) -> {
            requireArtOverrideKey(stockKey);
            requireArtPath(path, ModInputLimits.DEFAULT_MAX_ENTRY_NAME_BYTES);
        });
        insertAfter = requireInsertAfter(insertAfter);
        Objects.requireNonNull(patternWindows, "patternWindows");
        if (patternWindows.isPresent()
                && (patternWindows.getAsInt() < 1 || patternWindows.getAsInt() > 16)) {
            throw new IllegalArgumentException("patternWindows must be in 1..16");
        }
        if ("any".equals(baseGame) && (entrypoint == null || !audioOverrides.isEmpty()
                || !artOverrides.isEmpty() || insertAfter != null || patternWindows.isPresent())) {
            throw new IllegalArgumentException(
                    "baseGame any requires a compiled entrypoint without stock overrides, progression or pattern windows");
        }
    }

    public Set<String> cardEntryKeys() {
        return cards.stream().map(ModCard::entry).filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public ModManifest(int formatVersion, String id, String name, SemanticVersion version,
            List<String> authors, String description, VersionRange engineApiRange, ModType type,
            String baseGame, String entrypoint, List<ModDependency> dependencies,
            Map<Integer,String> audioOverrides, Map<String,String> artOverrides,
            String insertAfter, OptionalInt patternWindows, ModCompositionMetadata composition,
            String campaign) {
        this(formatVersion, id, name, version, authors, description, engineApiRange, type,
                baseGame, entrypoint, dependencies, audioOverrides, artOverrides, insertAfter,
                patternWindows, composition, campaign, List.of(), null);
    }

    public ModManifest(int formatVersion, String id, String name, SemanticVersion version,
            List<String> authors, String description, VersionRange engineApiRange, ModType type,
            String baseGame, String entrypoint, List<ModDependency> dependencies,
            Map<Integer,String> audioOverrides, Map<String,String> artOverrides,
            String insertAfter, OptionalInt patternWindows, ModCompositionMetadata composition) {
        this(formatVersion, id, name, version, authors, description, engineApiRange, type,
                baseGame, entrypoint, dependencies, audioOverrides, artOverrides,
                insertAfter, patternWindows, composition, null);
    }

    /** Compatibility constructor: existing manifests carry no optional composition declarations. */
    public ModManifest(int formatVersion, String id, String name, SemanticVersion version,
            List<String> authors, String description, VersionRange engineApiRange, ModType type,
            String baseGame, String entrypoint, List<ModDependency> dependencies,
            Map<Integer,String> audioOverrides, Map<String,String> artOverrides,
            String insertAfter, OptionalInt patternWindows) {
        this(formatVersion, id, name, version, authors, description, engineApiRange, type,
                baseGame, entrypoint, dependencies, audioOverrides, artOverrides,
                insertAfter, patternWindows, ModCompositionMetadata.EMPTY);
    }

    static String requireDisplayText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank() || value.length() > ModInputLimits.DEFAULT_MAX_STRING_CHARS) {
            throw new IllegalArgumentException(field + " must be nonblank and bounded");
        }
        return value;
    }

    static void requireBaseGame(ModType type, String baseGame) {
        if (type != ModType.STANDALONE && !"any".equals(baseGame) && !StockGameCatalog.isStockCode(baseGame)) {
            throw new IllegalArgumentException("patch and game manifests require baseGame " + String.join(", ", StockGameCatalog.stockCodes()) + ", or any");
        }
        if (type == ModType.STANDALONE && baseGame != null) {
            throw new IllegalArgumentException("standalone manifests forbid baseGame");
        }
    }

    static String requireEntrypoint(String entrypoint) {
        if (entrypoint != null && (entrypoint.length() > ModInputLimits.DEFAULT_MAX_STRING_CHARS
                || !ENTRYPOINT.matcher(entrypoint).matches())) {
            throw new IllegalArgumentException("Invalid entrypoint binary class name");
        }
        return entrypoint;
    }

    static String requireInsertAfter(String insertAfter) {
        if (insertAfter != null && !INSERT_AFTER.matcher(insertAfter).matches()) {
            throw new IllegalArgumentException("Invalid insertAfter stock key");
        }
        return insertAfter;
    }

    static String requireArtPath(String path, int maxUtf8Bytes) {
        String normalized = ModAssetRoot.requireNormalizedEntry(path);
        if (normalized.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes) {
            throw new IllegalArgumentException("art override path exceeds entry-name byte limit");
        }
        return normalized;
    }

    /** Validates a case-preserving stock provider key from {@code artOverrides}. */
    public static String requireArtOverrideKey(String key) {
        return requireDisplayText(key, "art override key");
    }
}
