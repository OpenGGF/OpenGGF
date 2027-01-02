package com.openggf.mods.catalogue;

import com.openggf.StockMusicDomains;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModAudioAssetValidation;
import com.openggf.mods.ModDescriptor;

import com.openggf.game.MusicReference;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.mods.ModAudioManifestParser;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.ModType;
import com.openggf.mods.VersionOperator;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.code.ModCampaignDefinition;
import com.openggf.mods.code.ModLevelDefinition;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static com.openggf.mods.DefaultModRepositoryScanner.MANIFEST_PATH;

/** Catalogue admission is deliberately narrower than local JAR import. Both ends check the inventory. */
public final class CataloguePack {
    public static final ModInputLimits LIMITS = ModInputLimits.loweringBuilder()
            .maxJarBytes(ModCatalogue.MAX_PACKAGE_BYTES).maxModValidationBytes(128L * 1024 * 1024).build();
    private static final Set<String> LEVEL_FILES = exportFiles(1, true);

    private CataloguePack() { }

    /** Also used by the editor export converter, which owns the exact binary file set. */
    public static Set<String> exportFiles(int formatVersion, boolean background) {
        var files = new HashSet<>(Set.of("level.json", "patterns.bin", "chunks.bin", "blocks.bin",
                "fg-map.bin", "solid-heights.bin", "solid-widths.bin", "solid-angles.bin",
                "collision-primary.bin", "collision-secondary.bin"));
        if (formatVersion == 1) files.add("palettes.bin");
        if (background) files.add("bg-map.bin");
        return Set.copyOf(files);
    }

    public static Release inspect(PackedModAssetRoot assets) throws IOException {
        return validate(assets, Check.INSTALL).release();
    }

    /** Our own mods may contain code, so nothing in the package says what kind it is. */
    public static Release inspectOfficial(PackedModAssetRoot assets, Kind kind) throws IOException {
        return validate(assets, Check.INSTALL, java.util.Objects.requireNonNull(kind)).release();
    }

    enum Check { INSTALL, BOOT }
    record Validated(Release release, ModManifest manifest) { }

    static Validated validate(PackedModAssetRoot assets, Check check) throws IOException {
        return validate(assets, check, null);
    }

    /** @param official the signed kind when the package may contain code, otherwise null */
    static Validated validate(PackedModAssetRoot assets, Check check, Kind official) throws IOException {
        return validate(assets, check, official, Files.size(assets.immutableContentPath()));
    }

    /** The worker may hold the verified archive entirely in memory. Its label is not a file. */
    public static ModManifest verifySessionPack(SnapshotModAssetRoot assets, long byteCount, Release expected,
                                                boolean installing) throws IOException {
        var checked = validate(assets, installing ? Check.INSTALL : Check.BOOT, null, byteCount);
        if (!checked.release().equals(expected)) throw new IOException("Data pack differs from its signed listing");
        return checked.manifest();
    }

    private static Validated validate(SnapshotModAssetRoot assets, Check check, Kind official, long byteCount)
            throws IOException {
        try {
            ModManifest manifest = new ModManifestParser(LIMITS).parse(
                    assets.readBounded(MANIFEST_PATH, LIMITS.maxMetadataBytes()));
            if (manifest.type() != ModType.PATCH || official == null && manifest.entrypoint() != null
                    || manifest.insertAfter() != null || official == null && !manifest.dependencies().isEmpty())
                throw new IOException(official == null ? "Catalogue packs must be self-contained data-only patches"
                        : "Official mods must be patches");
            requires(manifest);

            var allowed = new HashSet<>(Set.of(MANIFEST_PATH, "LICENSE", "README.md"));
            Kind kind = official == null ? inventory(assets, manifest, allowed) : official;
            Set<String> entries = Set.copyOf(assets.validatedEntryNames());
            for (String entry : official == null ? entries : Set.<String>of()) {
                // Validation below reads translations and rejects a pack with any finding.
                if (!allowed.contains(entry) && !ModMessageCatalog.isDocument(entry)) throw new IOException("Unexpected catalogue package entry " + entry);
            }

            if (!ModApiVersion.supports(manifest.engineApiRange())
                    || manifest.patternWindows().orElse(1) < 1 || manifest.patternWindows().orElse(1) > 16)
                throw new IOException("Incompatible engine API or pattern window budget");
            for (String text : java.util.List.of("README.md", "LICENSE")) {
                if (!entries.contains(text)) continue;
                var content = java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(
                        java.nio.ByteBuffer.wrap(assets.readBounded(text, LIMITS.maxMetadataBytes())));
                if (content.chars().anyMatch(c -> Character.isISOControl(c) && !Character.isWhitespace(c)))
                    throw new IOException("Expected plain text in " + text);
            }
            var jar = assets.immutableContentPath();
            var descriptor = new ModDescriptor(jar, manifest, assets.immutableSha256(), false, java.util.List.of());
            var checked = new ModCatalogValidator(jar.getParent(), LIMITS, StockMusicDomains::containsSupported)
                    .validatePacked(descriptor, assets);
            for (var entry : checked.eligibility().entries()) {
                if (!entry.findings().isEmpty())
                    throw new IOException("Catalogue package failed validation: " + entry.findings().getFirst().message());
            }
            // At boot the signed receipt and exact bytes have already been checked. Keep the
            // manifest and inventory gates above, but leave decoding to enabled content owners.
            if (check == Check.INSTALL) {
                for (String path : manifest.artOverrides().values())
                    BakedSheetReader.read(assets.readBounded(path, LIMITS.maxAssetBytes()), LIMITS);
                for (var track : checked.declaredTracks())
                    // Only our own mods may use sound-driver songs. The engine checks those when it loads them.
                    if (!track.isSmpsPackage()) ModAudioAssetValidation.decodeAndValidate(track, assets.readBounded(track.assetPath(), LIMITS.maxAssetBytes()), LIMITS);
                for (var sfx : checked.declaredSfx())
                    ModAudioAssetValidation.decodeAndValidate(sfx, assets.readBounded(sfx.assetPath(), LIMITS.maxAssetBytes()), LIMITS);
            }

            return new Validated(new Release(manifest.id(), manifest.version().toString(), manifest.name(), manifest.authors(),
                    manifest.description(), manifest.baseGame(), manifest.engineApiRange().toString(), kind,
                    byteCount, descriptor.sha256()), manifest);
        } catch (ModManifestException | IllegalArgumentException | ArithmeticException invalid) {
            throw new IOException("Invalid catalogue package: " + invalid.getMessage(), invalid);
        }
    }

    /** The mods this one needs. The signed list holds only a lowest version, so nothing else may be asked for. */
    public static Map<String, String> requires(ModManifest manifest) throws IOException {
        var requires = new TreeMap<String, String>();
        for (var dependency : manifest.dependencies()) {
            var wanted = dependency.versionRange().constraints();
            if (wanted.size() != 1 || wanted.getFirst().operator() != VersionOperator.GTE)
                throw new IOException("Ask for " + dependency.id() + " by its lowest version only, such as >=1.0.0");
            requires.put(dependency.id(), wanted.getFirst().version().toString());
        }
        return requires;
    }

    private static void checkExport(String path, ModLevelDefinition level, Set<String> entries, HostObjectKeyRegistry keys) {
        String folder = path.substring(0, path.lastIndexOf('/') + 1);
        var expected = exportFiles(level.formatVersion(), level.backgroundMap().isPresent());
        for (String file : LEVEL_FILES) {
            if (entries.contains(folder + file) != expected.contains(file))
                throw new IllegalArgumentException("Unexpected editor level inventory in " + folder);
        }
        if (!(level.music() instanceof ModLevelDefinition.StockMusic))
            throw new IllegalArgumentException("Catalogue campaigns require stock music");
        for (var object : level.objects()) {
            if (object instanceof ModLevelDefinition.KeyedObjectSpawn keyed && !keys.hasHostObjectKey(keyed.objectKey()))
                throw new IllegalArgumentException("Catalogue campaigns require host-owned objects");
            if (object.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger)
                throw new IllegalArgumentException("Catalogue campaigns cannot load external scenes");
            if (object.authoredProperties() instanceof AuthoredObjectProperties.MusicZone music
                    && music.music() instanceof MusicReference.Namespaced)
                throw new IllegalArgumentException("Catalogue music zones require stock music");
        }
    }

    private static Kind inventory(SnapshotModAssetRoot assets, ModManifest manifest, Set<String> allowed)
            throws IOException, ModManifestException {
        boolean music = !manifest.audioOverrides().isEmpty() || !manifest.sfxOverrides().isEmpty();
        boolean art = !manifest.artOverrides().isEmpty();
        if (manifest.campaign() != null) {
            if (music || art || !manifest.campaign().equals("campaign.json"))
                throw new IOException("Expected a standalone editor campaign export");
            allowed.add(manifest.campaign());
            var campaign = ModCampaignDefinition.read(assets, manifest.campaign(), manifest.baseGame());
            var levels = campaign.validateLevels(assets);
            var host = GameModuleRegistry.createStockModule(GameId.fromCode(manifest.baseGame()));
            var keys = HostObjectKeyRegistry.trusted(host.createObjectRegistry());
            var entries = Set.copyOf(assets.validatedEntryNames());
            int index = 0;
            for (var level : campaign.levels()) {
                String path = level.level().levelJsonEntry();
                if (!path.startsWith("levels/") || !path.endsWith("/level.json"))
                    throw new IOException("Expected exported levels under levels/");
                String folder = path.substring(0, path.lastIndexOf('/') + 1);
                checkExport(path, levels.get(index++), entries, keys);
                for (String file : LEVEL_FILES) allowed.add(folder + file);
            }
            return Kind.CAMPAIGN;
        }
        if (music == art) throw new IOException("Expected a music pack, reskin or exported campaign");
        if (art) {
            for (String path : manifest.artOverrides().values()) {
                if (!path.endsWith(".ggfs")) throw new IOException("Catalogue reskins require baked .ggfs sheets");
                allowed.add(path);
            }
            return Kind.RESKIN;
        }
        allowed.add(ModCatalogValidator.AUDIO_MANIFEST_PATH);
        var audio = new ModAudioManifestParser(manifest.id(), LIMITS).parse(
                assets.readBounded(ModCatalogValidator.AUDIO_MANIFEST_PATH, LIMITS.maxMetadataBytes()));
        for (var track : audio.tracks()) {
            if (track.isSmpsPackage()) throw new IOException("Catalogue music requires WAV or Ogg tracks");
            allowed.add(track.assetPath());
        }
        for (var effect : audio.sfx()) allowed.add(effect.assetPath());
        return Kind.MUSIC;
    }
}
