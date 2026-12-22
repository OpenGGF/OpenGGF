package com.openggf.tools.modsdk;

import com.openggf.game.MusicReference;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.mods.ModAudioManifestParser;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModType;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.code.ModCampaignDefinition;
import com.openggf.mods.code.ModLevelDefinition;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

import static com.openggf.mods.DefaultModRepositoryScanner.MANIFEST_PATH;

/** Catalogue admission is deliberately narrower than local JAR import. Both ends check the inventory. */
final class CataloguePack {
    static final ModInputLimits LIMITS = ModInputLimits.loweringBuilder()
            .maxJarBytes(ModCatalogue.MAX_PACKAGE_BYTES).maxModValidationBytes(128L * 1024 * 1024).build();
    private static final Set<String> LEVEL_FILES = LevelConverter.exportFiles(1, true);

    private CataloguePack() { }

    static Release inspect(PackedModAssetRoot assets) throws IOException {
        try {
            ModManifest manifest = new ModManifestParser(LIMITS).parse(
                    assets.readBounded(MANIFEST_PATH, LIMITS.maxMetadataBytes()));
            if (manifest.type() != ModType.PATCH || manifest.entrypoint() != null
                    || manifest.insertAfter() != null || !manifest.dependencies().isEmpty())
                throw new IOException("Catalogue packs must be self-contained data-only patches");

            var allowed = new HashSet<>(Set.of(MANIFEST_PATH, "LICENSE", "README.md"));
            Kind kind = inventory(assets, manifest, allowed);
            Set<String> entries = Set.copyOf(assets.validatedEntryNames());
            for (String entry : entries) {
                if (!allowed.contains(entry)) throw new IOException("Unexpected catalogue package entry " + entry);
            }

            // Validate the same retained bytes we will publish or pass to the importer. In
            // particular the SDK decodes declared art, audio and every level in a campaign.
            var validation = new ModJarValidator(LIMITS).validateSnapshot(assets, manifest,
                    (path, level) -> checkExport(path, level, entries, manifest.id()));
            if (!validation.findings().isEmpty())
                throw new IOException("Catalogue package failed validation: " + validation.numberedLines().getFirst());
            return new Release(manifest.id(), manifest.version().toString(), manifest.name(), manifest.authors(),
                    manifest.description(), manifest.baseGame(), manifest.engineApiRange().toString(), kind,
                    Files.size(assets.immutableContentPath()), assets.immutableSha256());
        } catch (ModManifestException | IllegalArgumentException invalid) {
            throw new IOException("Invalid catalogue package: " + invalid.getMessage(), invalid);
        }
    }

    private static void checkExport(String path, ModLevelDefinition level, Set<String> entries, String id) {
        String folder = path.substring(0, path.lastIndexOf('/') + 1);
        var expected = LevelConverter.exportFiles(level.formatVersion(), level.backgroundMap().isPresent());
        for (String file : LEVEL_FILES) {
            if (entries.contains(folder + file) != expected.contains(file))
                throw new IllegalArgumentException("Unexpected editor level inventory in " + folder);
        }
        if (!(level.music() instanceof ModLevelDefinition.StockMusic))
            throw new IllegalArgumentException("Catalogue campaigns require stock music");
        for (var object : level.objects()) {
            if (object instanceof ModLevelDefinition.KeyedObjectSpawn keyed && keyed.objectKey().startsWith(id + ":"))
                throw new IllegalArgumentException("Catalogue campaigns require host-owned objects");
            if (object.authoredProperties() instanceof AuthoredObjectProperties.MusicZone music
                    && music.music() instanceof MusicReference.Namespaced)
                throw new IllegalArgumentException("Catalogue music zones require stock music");
        }
    }

    private static Kind inventory(PackedModAssetRoot assets, ModManifest manifest, Set<String> allowed)
            throws IOException, ModManifestException {
        boolean music = !manifest.audioOverrides().isEmpty();
        boolean art = !manifest.artOverrides().isEmpty();
        if (manifest.campaign() != null) {
            if (music || art || !manifest.campaign().equals("campaign.json"))
                throw new IOException("Expected a standalone editor campaign export");
            allowed.add(manifest.campaign());
            var campaign = ModCampaignDefinition.read(assets, manifest.campaign(), manifest.baseGame());
            for (var level : campaign.levels()) {
                String path = level.level().levelJsonEntry();
                if (!path.startsWith("levels/") || !path.endsWith("/level.json"))
                    throw new IOException("Expected exported levels under levels/");
                String folder = path.substring(0, path.lastIndexOf('/') + 1);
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
