package com.openggf.mods;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.settings.GroupedSettingsSchema;
import com.openggf.mods.settings.SettingsDeclaration;
import com.openggf.mods.settings.ModSettingsSchemaException;
import com.openggf.mods.settings.ModSettingsSchemaParser;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Validates packed mod data before eligibility freezes. */
public final class ModCatalogValidator {
    public static final String AUDIO_MANIFEST_PATH = "audio/audio-manifest.yaml";
    private final Path root;
    private final ModInputLimits limits;
    private final StockMusicDomain stockMusicDomain;
    private final PreflightHook preflightHook;

    public ModCatalogValidator(Path normalizedModRoot, ModInputLimits limits,
                               StockMusicDomain stockMusicDomain) {
        this(normalizedModRoot, limits, stockMusicDomain, PreflightHook.NONE);
    }

    ModCatalogValidator(Path normalizedModRoot, ModInputLimits limits,
                        StockMusicDomain stockMusicDomain, PreflightHook preflightHook) {
        Objects.requireNonNull(normalizedModRoot, "normalizedModRoot");
        Path normalized = normalizedModRoot.toAbsolutePath().normalize();
        if (!normalizedModRoot.equals(normalized)) {
            throw new IllegalArgumentException("Mod root must be absolute and normalized");
        }
        this.root = normalizedModRoot;
        this.limits = Objects.requireNonNull(limits, "limits");
        this.stockMusicDomain = Objects.requireNonNull(stockMusicDomain, "stockMusicDomain");
        this.preflightHook = Objects.requireNonNull(preflightHook, "preflightHook");
    }

    public ValidationResult validate(List<? extends ModCatalogEntry> catalog) {
        return validate(catalog, null);
    }

    /**
     * Validates descriptors in {@code catalog}. When {@code eagerIds} is non-null, only descriptors
     * whose manifest id is in {@code eagerIds} undergo full asset/catalog/audio validation now;
     * switched-off descriptors keep their discovery metadata and preflight failures until opened in
     * the mod manager or enabled on reload.
     */
    public ValidationResult validate(List<? extends ModCatalogEntry> catalog, Set<String> eagerIds) {
        List<ModCatalogEntry> entries = new ArrayList<>(Objects.requireNonNull(catalog, "catalog"));
        Preflight preflight = preflight(entries);
        if (preflight.globalFailure() != null) {
            return globalFailure(entries, preflight.globalFailure());
        }
        try {
            preflightHook.afterPreflight(preflight.expectedSizes());
        } catch (IOException | SecurityException error) {
            ModFinding failure = error("REPOSITORY_PREFLIGHT_FAILED", safeMessage(error), null);
            return globalFailure(entries, failure);
        }
        List<ModAudioManifest> parsed = new ArrayList<>(java.util.Collections.nCopies(entries.size(), null));
        for (int index = 0; index < entries.size(); index++) {
            if (!(entries.get(index) instanceof ModDescriptor descriptor)) continue;
            List<ModFinding> findings = new ArrayList<>(descriptor.findings());
            var metadata = new Metadata();
            ModFinding pathFailure = preflight.pathFailures().get(descriptor.jarPath());
            boolean validateNow = eagerIds == null || eagerIds.contains(descriptor.manifest().id());
            ModAudioManifest audio = pathFailure == null && validateNow
                    ? validateDescriptor(descriptor, findings,
                    preflight.expectedSizes().get(descriptor.jarPath()), metadata) : null;
            if (pathFailure != null) findings.add(pathFailure);
            parsed.set(index, audio);
            entries.set(index, copy(descriptor, findings, metadata));
        }
        addOverrideCollisions(entries);
        List<ModAudioTrack> tracks = new ArrayList<>();
        List<ModAudioSfx> sfx = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            if (entries.get(index) instanceof ModDescriptor descriptor
                    && !descriptor.hasErrors() && parsed.get(index) != null) {
                tracks.addAll(parsed.get(index).tracks());
                sfx.addAll(parsed.get(index).sfx());
            }
        }
        return new ValidationResult(entries, tracks.isEmpty()
                ? ModTrackRegistry.EMPTY : new ModTrackRegistry(tracks), sfx.isEmpty()
                ? ModSfxRegistry.EMPTY : new ModSfxRegistry(sfx));
    }

    /** Validates one descriptor against an already-retained immutable packed snapshot. */
    public PackedValidation validatePacked(ModDescriptor descriptor, SnapshotModAssetRoot assets) {
        Objects.requireNonNull(descriptor, "descriptor");
        Objects.requireNonNull(assets, "assets");
        List<ModFinding> findings = new ArrayList<>(descriptor.findings());
        var metadata = new Metadata();
        ModAudioManifest audio;
        try {
            audio = validateDescriptorContents(descriptor, findings, assets, metadata);
        } catch (ModManifestException error) {
            findings.add(error("AUDIO_MANIFEST_INVALID", safeMessage(error), AUDIO_MANIFEST_PATH));
            audio = null;
        } catch (IOException | SecurityException error) {
            findings.add(error("MOD_JAR_CHANGED", safeMessage(error),
                    descriptor.jarPath().getFileName().toString()));
            audio = null;
        }
        ModDescriptor validated = copy(descriptor, findings, metadata);
        List<ModAudioTrack> tracks = !validated.hasErrors() && audio != null ? audio.tracks() : List.of();
        List<ModAudioSfx> sfx = !validated.hasErrors() && audio != null ? audio.sfx() : List.of();
        ValidationResult eligible = new ValidationResult(List.of(validated), tracks.isEmpty()
                ? ModTrackRegistry.EMPTY : new ModTrackRegistry(tracks), sfx.isEmpty()
                ? ModSfxRegistry.EMPTY : new ModSfxRegistry(sfx));
        return new PackedValidation(eligible, audio == null ? List.of() : audio.tracks(),
                audio == null ? List.of() : audio.sfx());
    }

    private ValidationResult globalFailure(List<ModCatalogEntry> entries, ModFinding failure) {
        for (int index = 0; index < entries.size(); index++) {
            if (entries.get(index) instanceof ModDescriptor descriptor) {
                List<ModFinding> findings = new ArrayList<>(descriptor.findings());
                findings.add(failure);
                entries.set(index, copy(descriptor, findings));
            }
        }
        entries.add(new RepositoryScanFailure(root, List.of(failure)));
        return new ValidationResult(entries, ModTrackRegistry.EMPTY);
    }

    private ModAudioManifest validateDescriptor(ModDescriptor descriptor, List<ModFinding> findings,
                                                long expectedBytes, Metadata metadata) {
        if (descriptor.retainedSource() != null) {
            try {
                return validateDescriptorContents(descriptor, findings, descriptor.retainedSource(), metadata);
            } catch (ModManifestException error) {
                findings.add(error("AUDIO_MANIFEST_INVALID", safeMessage(error), AUDIO_MANIFEST_PATH));
            } catch (IOException | SecurityException error) {
                findings.add(error("MOD_JAR_CHANGED", safeMessage(error), descriptor.jarPath().getFileName().toString()));
            }
            return null;
        }
        try (PackedModAssetRoot assets = ModAssetRoot.jar(
                root, descriptor.jarPath(), limits, expectedBytes)) {
            return validateDescriptorContents(descriptor, findings, assets, metadata);
        } catch (ModManifestException error) {
            findings.add(error("AUDIO_MANIFEST_INVALID", safeMessage(error), AUDIO_MANIFEST_PATH));
            return null;
        } catch (IOException | SecurityException error) {
            findings.add(error("MOD_JAR_CHANGED", safeMessage(error), descriptor.jarPath().getFileName().toString()));
            return null;
        }
    }

    private ModAudioManifest validateDescriptorContents(ModDescriptor descriptor,
                                                         List<ModFinding> findings,
                                                         SnapshotModAssetRoot assets,
                                                         Metadata metadata)
            throws IOException, ModManifestException {
        if (!assets.immutableSha256().equals(descriptor.sha256())) {
            findings.add(error("MOD_JAR_CHANGED", "Packed mod digest changed after discovery", null));
            return null;
        }
        List<String> names = assets.validatedEntryNames();
        String artGame = descriptor.manifest().baseGame() == null ? "any" : descriptor.manifest().baseGame();
        for (String key : descriptor.manifest().artOverrides().keySet().stream().sorted().toList()) {
            if (com.openggf.game.PlayableArtOverrideKey.isPlayableKey(key)) {
                try {
                    com.openggf.game.PlayableSkinValidation.validateKey(descriptor.manifest().baseGame(), key);
                } catch (IllegalArgumentException invalid) {
                    findings.add(error("PLAYABLE_SKIN_KEY_INVALID", safeMessage(invalid),
                            "META-INF/openggf-mod.yaml"));
                }
                String path = descriptor.manifest().artOverrides().get(key);
                if (!names.contains(path)) {
                    findings.add(error("ASSET_MISSING", "Declared art asset is missing", path));
                } else {
                    try {
                        var sheet = com.openggf.level.objects.BakedSheetReader.read(
                                assets.readBounded(path, limits.maxAssetBytes()), limits);
                        com.openggf.game.PlayableSkinValidation.validateSheet(sheet);
                    } catch (IOException | IllegalArgumentException | SecurityException failure) {
                        findings.add(error("ASSET_FORMAT_INVALID", safeMessage(failure), path));
                    }
                }
            } else if (!StockArtOverrideCatalog.contains(artGame, key)) {
                findings.add(new ModFinding(ModFindingSeverity.WARNING, "UNKNOWN_ART_OVERRIDE_KEY",
                        "Unknown stock art key '" + key + "' for " + artGame
                                + "; override may never be requested. Use ggfmod art-keys --game " + artGame + ".",
                        "META-INF/openggf-mod.yaml"));
            }
        }
        // The mod's own text catalog: problems are warnings and fall back to English.
        metadata.messages = ModMessageCatalog.load(descriptor.manifest().id(), assets, names, limits);
        findings.addAll(metadata.messages.findings());
        boolean grouped = names.contains(GroupedSettingsSchema.PATH);
        boolean options = names.contains(ModSettingsSchemaParser.SETTINGS_PATH);
        if (grouped && options) {
            // Neither editor can safely interpret a file written by the other.
            findings.add(new ModFinding(ModFindingSeverity.WARNING, "MOD_SETTINGS_CONFLICT",
                    "Choose either openggf-settings.json or openggf-settings.yaml. Both menus are disabled.",
                    GroupedSettingsSchema.PATH));
        } else if (grouped) {
            try {
                metadata.settings = GroupedSettingsSchema.read(assets, limits);
            } catch (IOException invalid) {
                findings.add(new ModFinding(ModFindingSeverity.WARNING, "MOD_SETTINGS_INVALID",
                        safeMessage(invalid), GroupedSettingsSchema.PATH));
            }
        } else if (options) {
            try {
                var bytes = assets.readBounded(ModSettingsSchemaParser.SETTINGS_PATH, limits.maxMetadataBytes());
                metadata.settings = new ModSettingsSchemaParser(limits).parse(bytes);
            } catch (ModSettingsSchemaException | IOException invalid) {
                findings.add(new ModFinding(ModFindingSeverity.WARNING, "MOD_SETTINGS_SCHEMA_INVALID",
                        safeMessage(invalid), ModSettingsSchemaParser.SETTINGS_PATH));
            }
        }
        if (!names.contains(AUDIO_MANIFEST_PATH)) {
            if (!descriptor.manifest().audioOverrides().isEmpty() || !descriptor.manifest().sfxOverrides().isEmpty()) {
                findings.add(error("AUDIO_MANIFEST_MISSING",
                        "Sound and music overrides require audio/audio-manifest.yaml", AUDIO_MANIFEST_PATH));
            }
            return null;
        }
        byte[] bytes = assets.readBounded(AUDIO_MANIFEST_PATH, limits.maxMetadataBytes());
        ModAudioManifest audio = new ModAudioManifestParser(
                descriptor.manifest().id(), limits).parse(bytes);
        Set<String> inventory = new HashSet<>(names);
        Map<String, List<String>> missingAssets = new LinkedHashMap<>();
        for (ModAudioTrack track : audio.tracks()) {
            if (track.isSmpsPackage()) {
                var warnings = new java.util.LinkedHashSet<String>();
                try {
                    String baseGame = descriptor.manifest().type() == ModType.PATCH
                            ? descriptor.manifest().baseGame() : null;
                    new SmpsPackageReader(assets, inventory, track.smpsPackage(), limits, null, warnings::add)
                            .read(track.packageDriver(baseGame));
                } catch (IOException failure) {
                    findings.add(new ModFinding(ModFindingSeverity.WARNING, "SMPS_PACKAGE_DISABLED",
                            track.key() + ": " + safeMessage(failure), track.smpsPackage()));
                }
                for (String warning : warnings) {
                    findings.add(new ModFinding(ModFindingSeverity.WARNING, "SMPS_PACKAGE_PROVENANCE",
                            track.key() + ": " + warning, track.smpsPackage()));
                }
            } else if (!inventory.contains(track.assetPath())) {
                missingAssets.computeIfAbsent(track.assetPath(), ignored -> new ArrayList<>())
                        .add("track " + track.key().modId() + ":" + track.key().localName());
            }
        }
        for (ModAudioSfx sfx : audio.sfx()) {
            if (!inventory.contains(sfx.assetPath())) {
                missingAssets.computeIfAbsent(sfx.assetPath(), ignored -> new ArrayList<>())
                        .add("sound effect " + sfx.key().modId() + ":" + sfx.key().localName());
            }
        }
        for (Map.Entry<String, List<String>> missing : missingAssets.entrySet()) {
            findings.add(error("AUDIO_ASSET_MISSING",
                    "Missing audio asset '" + missing.getKey() + "' referenced by "
                            + String.join(", ", missing.getValue()) + " in " + AUDIO_MANIFEST_PATH,
                    missing.getKey()));
        }
        validateOverrides(descriptor, audio, findings);
        return audio;
    }

    private Preflight preflight(List<ModCatalogEntry> entries) {
        List<ModDescriptor> descriptors = entries.stream().filter(ModDescriptor.class::isInstance)
                .map(ModDescriptor.class::cast).toList();
        if (descriptors.size() > limits.maxModJars()) {
            return Preflight.global(error("REPOSITORY_JAR_LIMIT_EXCEEDED",
                    "Catalog contains more than " + limits.maxModJars() + " mod jars", null));
        }
        Map<Path, Long> sizes = new LinkedHashMap<>();
        Map<Path, ModFinding> failures = new HashMap<>();
        long total = 0;
        for (ModDescriptor descriptor : descriptors) {
            Path path = descriptor.jarPath();
            if (descriptor.retainedSource() != null) { sizes.put(path,0L); continue; }
            try {
                BasicFileAttributes attributes = Files.readAttributes(
                        path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (Files.isSymbolicLink(path) || !attributes.isRegularFile()) {
                    failures.put(path, error("MOD_JAR_INVALID",
                            "Mod jar is not a regular non-symlink file", path.getFileName().toString()));
                    continue;
                }
                if (attributes.size() > limits.maxJarBytes()) {
                    failures.put(path, error("MOD_JAR_INVALID",
                            "Mod jar exceeds packed-file byte limit", path.getFileName().toString()));
                    continue;
                }
                total = Math.addExact(total, attributes.size());
                sizes.put(path, attributes.size());
            } catch (IOException | SecurityException error) {
                failures.put(path, error("MOD_JAR_INVALID", safeMessage(error),
                        path.getFileName().toString()));
                continue;
            } catch (ArithmeticException error) {
                return Preflight.global(error("REPOSITORY_VALIDATION_BYTES_EXCEEDED",
                        "Repository byte count overflow", null));
            }
            if (total > limits.maxRepositoryValidationBytes()) {
                return Preflight.global(error("REPOSITORY_VALIDATION_BYTES_EXCEEDED",
                        "Repository exceeds validation byte budget", null));
            }
        }
        return new Preflight(Map.copyOf(sizes), Map.copyOf(failures), null);
    }

    private void validateOverrides(ModDescriptor descriptor, ModAudioManifest audio,
                                   List<ModFinding> findings) {
        Set<String> effects = new HashSet<>();
        audio.sfx().forEach(effect -> effects.add(effect.key().localName()));
        descriptor.manifest().sfxOverrides().values().stream().distinct().sorted()
                .filter(name -> !effects.contains(name)).forEach(name -> findings.add(error(
                        "SFX_OVERRIDE_TARGET_MISSING", "Undeclared sound effect: " + name, AUDIO_MANIFEST_PATH)));
        Map<Integer, String> overrides = descriptor.manifest().audioOverrides();
        if (!overrides.isEmpty() && descriptor.manifest().type() != ModType.PATCH) {
            findings.add(error("STANDALONE_AUDIO_OVERRIDE",
                    "Standalone manifests cannot override stock music ids", AUDIO_MANIFEST_PATH));
        }
        Set<String> tracks = new HashSet<>();
        audio.tracks().forEach(track -> tracks.add(track.key().localName()));
        for (Map.Entry<Integer, String> override : overrides.entrySet()) {
            if (!tracks.contains(override.getValue())) {
                findings.add(error("AUDIO_OVERRIDE_TRACK_MISSING",
                        "Override references undeclared track: " + override.getValue(), AUDIO_MANIFEST_PATH));
            }
            if (!validMusicId(descriptor.manifest().baseGame(), override.getKey())) {
                String baseGame = descriptor.manifest().baseGame();
                String detail = baseGame == null
                        ? "audioOverrides stock music id " + override.getKey()
                                + " is outside the declared base-game music domain"
                        : "audioOverrides stock music id " + override.getKey()
                                + " is outside the declared baseGame '" + baseGame
                                + "' music domain. Run ggfmod music-tracks --game " + baseGame + " for valid ids";
                findings.add(error("AUDIO_OVERRIDE_ID_INVALID", detail,
                        DefaultModRepositoryScanner.MANIFEST_PATH));
            }
        }
    }

    private boolean validMusicId(String baseGame, int id) {
        return baseGame != null && stockMusicDomain.contains(baseGame, id);
    }

    private static void addOverrideCollisions(List<ModCatalogEntry> entries) {
        // Campaign bindings are private to an owner's act. Only game-wide patches can collide.
        Map<String, List<Integer>> effects = new java.util.TreeMap<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i) instanceof ModDescriptor descriptor)) continue;
            var manifest = descriptor.manifest();
            if (manifest.overridesOnlyItsOwnZones() || descriptor.hasErrors()) continue;
            for (var target : manifest.sfxOverrides().keySet()) {
                effects.computeIfAbsent(manifest.baseGame() + "/" + target.cue(), ignored -> new ArrayList<>()).add(i);
            }
        }
        effects.forEach((target, indices) -> {
            if (indices.size() < 2) return;
            var ids = indices.stream().map(i -> ((ModDescriptor) entries.get(i)).manifest().id()).sorted().toList();
            var finding = new ModFinding(ModFindingSeverity.WARNING, "SFX_OVERRIDE_CONFLICT",
                    "Several mods replace " + target + " (" + String.join(", ", ids)
                            + "). The last enabled mod that loads the sound wins.", AUDIO_MANIFEST_PATH);
            for (int index : indices) {
                var descriptor = (ModDescriptor) entries.get(index);
                var findings = new ArrayList<>(descriptor.findings());
                findings.add(finding);
                entries.set(index, copy(descriptor, findings));
            }
        });
        Map<OverrideKey, List<String>> owners = new LinkedHashMap<>();
        for (ModCatalogEntry entry : entries) {
            if (entry instanceof ModDescriptor descriptor && descriptor.manifest().baseGame() != null) {
                descriptor.manifest().audioOverrides().keySet().forEach(id -> owners
                        .computeIfAbsent(new OverrideKey(descriptor.manifest().baseGame(), id), ignored -> new ArrayList<>())
                        .add(descriptor.manifest().id()));
            }
        }
        for (Map.Entry<OverrideKey, List<String>> collision : owners.entrySet()) {
            if (collision.getValue().size() < 2) continue;
            String message = "Audio override conflict between owners " + String.join(", ", collision.getValue())
                    + "; later eligible order wins";
            for (int index = 0; index < entries.size(); index++) {
                if (entries.get(index) instanceof ModDescriptor descriptor
                        && collision.getValue().contains(descriptor.manifest().id())
                        && descriptor.manifest().baseGame().equals(collision.getKey().baseGame)
                        && descriptor.manifest().audioOverrides().containsKey(collision.getKey().musicId)) {
                    List<ModFinding> findings = new ArrayList<>(descriptor.findings());
                    findings.add(new ModFinding(ModFindingSeverity.WARNING,
                            "AUDIO_OVERRIDE_CONFLICT", message, AUDIO_MANIFEST_PATH));
                    entries.set(index, copy(descriptor, findings));
                }
            }
        }
    }

    private static ModDescriptor copy(ModDescriptor descriptor, List<ModFinding> findings) {
        return descriptor.withFindings(findings);
    }

    private static ModDescriptor copy(ModDescriptor descriptor, List<ModFinding> findings,
                                      Metadata metadata) {
        return new ModDescriptor(descriptor.jarPath(), descriptor.manifest(), descriptor.sha256(),
                descriptor.containsCode(), findings, descriptor.retainedSource(),
                metadata.messages == null ? descriptor.messages() : metadata.messages, metadata.settings);
    }

    /** Keep validated optional metadata even when an independent audio declaration is invalid. */
    private static final class Metadata {
        private ModMessageCatalog messages;
        private SettingsDeclaration settings;
    }
    private static ModFinding error(String code,String message,String path){return new ModFinding(ModFindingSeverity.ERROR,code,message,path);}
    private static String safeMessage(Throwable error){String message=error.getMessage();return message==null||message.isBlank()?error.getClass().getSimpleName():message;}
    private record OverrideKey(String baseGame,int musicId){}
    private record Preflight(Map<Path, Long> expectedSizes, Map<Path, ModFinding> pathFailures,
                             ModFinding globalFailure) {
        private static Preflight global(ModFinding finding) {
            return new Preflight(Map.of(), Map.of(), finding);
        }
    }

    @FunctionalInterface
    public interface StockMusicDomain {
        boolean contains(String baseGame, int musicId);
    }

    @FunctionalInterface
    interface PreflightHook {
        PreflightHook NONE = ignored -> { };
        void afterPreflight(Map<Path, Long> expectedSizes) throws IOException;
    }

    public record ValidationResult(List<ModCatalogEntry> entries, ModTrackRegistry registry,
                                   ModSfxRegistry sfxRegistry) {
        public ValidationResult(List<ModCatalogEntry> entries, ModTrackRegistry registry) {
            this(entries, registry, ModSfxRegistry.EMPTY);
        }
        public ValidationResult {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            Objects.requireNonNull(registry, "registry");
            Objects.requireNonNull(sfxRegistry, "sfxRegistry");
        }
    }

    /** CLI-facing packed result: parsed declarations remain available even when eligibility has errors. */
    public record PackedValidation(ValidationResult eligibility, List<ModAudioTrack> declaredTracks,
                                   List<ModAudioSfx> declaredSfx) {
        public PackedValidation(ValidationResult eligibility, List<ModAudioTrack> declaredTracks) {
            this(eligibility, declaredTracks, List.of());
        }
        public PackedValidation {
            Objects.requireNonNull(eligibility, "eligibility");
            declaredTracks = List.copyOf(Objects.requireNonNull(declaredTracks, "declaredTracks"));
            declaredSfx = List.copyOf(Objects.requireNonNull(declaredSfx, "declaredSfx"));
        }
    }
}
