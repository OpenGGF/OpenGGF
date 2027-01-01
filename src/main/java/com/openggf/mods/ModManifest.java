package com.openggf.mods;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.SfxTarget;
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
                          String campaign, Map<SfxTarget, String> sfxOverrides) {
    private static final Pattern ENTRYPOINT = Pattern.compile(
            "[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+");
    private static final Pattern INSERT_AFTER = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");

    public ModManifest {
        composition = Objects.requireNonNull(composition, "composition");
        composition.requireDistinctOwner(id);
        if (formatVersion != 1) throw new IllegalArgumentException("formatVersion must be 1");
        id = ModKeySyntax.requireManifestId(id);
        if(com.openggf.level.objects.HostObjectKeyRegistry.RESERVED_OWNER.equals(id))
            throw new IllegalArgumentException("The openggf owner is reserved for engine-provided content");
        name = requireDisplayText(name, "name");
        Objects.requireNonNull(version, "version");
        authors = List.copyOf(Objects.requireNonNull(authors, "authors"));
        if (authors.isEmpty() || authors.size() > 32) {
            throw new IllegalArgumentException("authors must contain 1 through 32 entries");
        }
        authors.forEach(author -> requireDisplayText(author, "author"));
        description = requireDisplayText(description, "description");
        Objects.requireNonNull(engineApiRange, "engineApiRange");
        Objects.requireNonNull(type, "type");
        requireBaseGame(type, baseGame);
        entrypoint = requireEntrypoint(entrypoint);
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
        sfxOverrides = Map.copyOf(sfxOverrides);
        for (var binding : sfxOverrides.entrySet()) {
            var target = binding.getKey();
            if (target.act() > com.openggf.mods.code.ModCampaignDefinition.MAX_LEVELS) {
                throw new IllegalArgumentException("Invalid sound effect act " + target.act());
            }
            if (type != ModType.PATCH || "any".equals(baseGame)
                    || (campaign != null) != (target.act() > 0)
                    || (campaign == null && target.cue().startsWith("sprite/"))) {
                throw new IllegalArgumentException("sfxOverrides require one stock host and act scope only in campaigns: "
                        + target.key());
            }
            ModKeySyntax.requireOwnedKey(id, binding.getValue());
        }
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

    public ModManifest(int formatVersion, String id, String name, SemanticVersion version,
            List<String> authors, String description, VersionRange engineApiRange, ModType type,
            String baseGame, String entrypoint, List<ModDependency> dependencies,
            Map<Integer,String> audioOverrides, Map<String,String> artOverrides,
            String insertAfter, OptionalInt patternWindows, ModCompositionMetadata composition, String campaign) {
        this(formatVersion, id, name, version, authors, description, engineApiRange, type,
                baseGame, entrypoint, dependencies, audioOverrides, artOverrides,
                insertAfter, patternWindows, composition, campaign, Map.of());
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

    /**
     * A campaign without code is a set of levels played beside the stock game. What it replaces, it
     * replaces in its own zones; other mods go on replacing stock music and art wherever it is used.
     */
    public boolean overridesOnlyItsOwnZones() { return campaign != null; }

    private static String requireDisplayText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank() || value.length() > ModInputLimits.DEFAULT_MAX_STRING_CHARS) {
            throw new IllegalArgumentException(field + " must be nonblank and bounded");
        }
        return value;
    }

    static void requireBaseGame(ModType type, String baseGame) {
        if (type == ModType.PATCH && !"any".equals(baseGame) && !StockGameCatalog.isStockCode(baseGame)) {
            throw new IllegalArgumentException("patch manifests require baseGame " + String.join(", ", StockGameCatalog.stockCodes()) + ", or any");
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
