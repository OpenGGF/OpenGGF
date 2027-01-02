package com.openggf.editor.project;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.game.GameModule;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.MusicReference;
import com.openggf.game.PlayableArtOverrideKey;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModAudioAssetValidation;
import com.openggf.mods.ModAudioManifest;
import com.openggf.mods.ModAudioManifestParser;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.TrackKey;
import com.openggf.mods.code.ModCampaignDefinition;
import com.openggf.mods.code.ModLevelExportStagingValidator;
import com.openggf.serialization.EngineMappers;
import com.openggf.tools.modsdk.JarPackager;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Packages one or more editor projects as a bounded data-only mod JAR through the existing
 * {@code ggfmod} publisher, carrying custom WAV/OGG music, {@code audioOverrides},
 * {@code artOverrides}, Stageplay scenes, and optional share metadata/remix attachments.
 */
public final class EditorCampaignExportService {
    private static final ObjectMapper JSON = EngineMappers.json();

    public record Request(Path outputJar, String modId, String name, String version, String author, String localKey) {
        public Request {
            Objects.requireNonNull(outputJar, "outputJar");
            modId = ModKeySyntax.requireManifestId(modId);
            localKey = ModKeySyntax.requireLocalName(localKey);
            SemanticVersion.parse(version);
            if (name == null || name.isBlank() || name.length() > 256
                    || author == null || author.isBlank() || author.length() > 256) {
                throw new IllegalArgumentException("Campaign name and author must contain 1..256 characters");
            }
            if (outputJar.getFileName() == null || !outputJar.getFileName().toString().endsWith(".jar")) {
                throw new IllegalArgumentException("Campaign output must be a mod .jar");
            }
        }
    }

    /** Optional packaging settings used by Share Level / Share Bundle flows. */
    public record ExportOptions(
            String description,
            Map<String, byte[]> extraEntries,
            boolean replaceExisting,
            ModInputLimits limits) {
        public static final ExportOptions DEFAULT = new ExportOptions(null, Map.of(), false, ModInputLimits.production());

        public ExportOptions {
            Objects.requireNonNull(extraEntries, "extraEntries");
            Map<String, byte[]> copy = new LinkedHashMap<>();
            for (Map.Entry<String, byte[]> entry : extraEntries.entrySet()) {
                String normalized = ModAssetRoot.requireNormalizedEntry(entry.getKey());
                copy.put(normalized, Objects.requireNonNull(entry.getValue(), "entry bytes").clone());
            }
            extraEntries = Collections.unmodifiableMap(copy);
            limits = limits == null ? ModInputLimits.production() : limits;
        }
    }

    /** One project document paired with its asset root directory (nullable if unsaved with no external media). */
    public record StagedProject(EditorProjectDocument document, Path assetRoot) {
        public StagedProject {
            Objects.requireNonNull(document, "document");
            assetRoot = assetRoot == null ? null : assetRoot.toAbsolutePath().normalize();
        }
    }

    public record Result(Path outputJar, int levels, int customTracks, int artOverrides, long jarBytes) {
        public Result(Path outputJar, int levels) {
            this(outputJar, levels, 0, 0, 0L);
        }
    }

    /** Reopens the supplied saved files; callers save pending editor changes before invoking this. */
    public Result export(List<Path> orderedProjects, Request request, GameModule host) throws IOException {
        return export(orderedProjects, request, host, ExportOptions.DEFAULT);
    }

    /** Reopens the supplied saved files and packages them with the given export options. */
    public Result export(List<Path> orderedProjects, Request request, GameModule host, ExportOptions options)
            throws IOException {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(options, "options");
        List<Path> inputs = List.copyOf(orderedProjects);
        if (inputs.isEmpty() || inputs.size() > ModCampaignDefinition.MAX_LEVELS) {
            throw new IllegalArgumentException("Campaign needs 1..256 saved projects");
        }
        var unique = new HashSet<Path>();
        for (Path input : inputs) {
            if (Files.isSymbolicLink(input) || !Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Campaign project must be a regular saved file: " + input);
            }
            if (!unique.add(input.toRealPath())) {
                throw new IOException("Duplicate campaign project: " + input);
            }
        }
        var store = new EditorProjectStore();
        List<StagedProject> projects = new ArrayList<>(inputs.size());
        for (Path input : inputs) {
            EditorProjectDocument doc = store.open(input);
            projects.add(new StagedProject(doc, doc.path().getParent()));
        }
        return exportDocuments(projects, request, host, options);
    }

    /**
     * Packages already-loaded project documents into a playable data-only mod JAR.
     * Everything is built in a staging directory, validated into a temporary JAR, and moved
     * atomically into place so a failed export leaves any previous file untouched.
     */
    public Result exportDocuments(List<StagedProject> orderedProjects, Request request, GameModule host,
                                  ExportOptions options) throws IOException {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(options, "options");
        List<StagedProject> inputs = List.copyOf(orderedProjects);
        // One wardrobe for the campaign. The first act defining each subject wins.
        var subjects = new java.util.TreeMap<String, com.openggf.level.objects.creation.LookSet.Look>();
        for (var staged : inputs) staged.document().looks().entries().forEach(subjects::putIfAbsent);
        var looks = new com.openggf.level.objects.creation.LookSet(subjects);
        if (inputs.isEmpty() || inputs.size() > ModCampaignDefinition.MAX_LEVELS) {
            throw new IllegalArgumentException("Campaign needs 1..256 projects");
        }
        Path output = request.outputJar().toAbsolutePath().normalize();
        if (!options.replaceExisting() && Files.exists(output, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Campaign output already exists: " + output);
        }
        Path parent = Objects.requireNonNull(output.getParent(), "Campaign output parent");
        Files.createDirectories(parent);
        Path staging = Files.createTempDirectory(parent, ".editor-campaign-");
        Path tempJar = parent.resolve(".editor-campaign-pkg-" + UUID.randomUUID() + ".jar");
        Throwable failure = null;
        try {
            var limits = options.limits();
            var campaign = JSON.createObjectNode();
            campaign.put("name", request.name());
            campaign.put("game", host.getGameId().code());
            campaign.put("localKey", request.localKey());
            var levels = campaign.putArray("levels");
            var exporter = new FullLevelExporter(new ModLevelExportStagingValidator(host));
            var hostKeys = HostObjectKeyRegistry.trusted(host.createObjectRegistry());

            var trackPlanner = new TrackPlanner(request.modId(), limits);
            var artPlanner = new ArtPlanner(host.getGameId().code(), limits);

            GameplayLaunchTeam requiredTeam = null;
            for (int index = 0; index < inputs.size(); index++) {
                StagedProject staged = inputs.get(index);
                EditorProjectDocument document = staged.document();
                EditorProjectMetadata metadata = document.metadata();
                if (document.nativeSource() != null) {
                    throw new IOException("Native-source project '" + metadata.name()
                            + "' cannot be exported as a flat mod JAR");
                }
                if (metadata.gameId() != host.getGameId()) {
                    throw new IOException("Campaign projects must all use " + host.getGameId().code()
                            + ": " + metadata.name());
                }
                if (index > 0 && !Objects.equals(requiredTeam, metadata.settings().team())) {
                    throw new IOException("Campaign acts must have the same required team (or all be unrestricted)");
                }
                requiredTeam = metadata.settings().team();
                com.openggf.game.modzone.ModLevelSettingsValidation.validate(host, metadata.settings());

                for (ObjectSpawn object : document.level().getObjects()) {
                    if (object.objectKey() != null
                            && !com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(object.objectKey())
                            && (hostKeys == null || !hostKeys.hasHostObjectKey(object.objectKey()))) {
                        throw new IOException("Data-only campaign export supports host-owned objects; "
                                + object.objectKey() + " requires its owning mod package");
                    }
                    if (object.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger trigger
                            && !trigger.blocking()) {
                        throw new IOException("Authored Stageplay triggers require blocking playback before campaign export");
                    }
                }

                // Stage custom music tracks referenced by this level's music, MusicZones, or audioOverrides.
                FullLevelExporter.ExportMusic exportedMusic = resolveLevelMusic(
                        document, staged.assetRoot(), index + 1, request.modId(), trackPlanner, staging);
                MutableLevel exportLevel = rebindMusicZones(
                        document, staged.assetRoot(), index + 1, request.modId(), trackPlanner, staging);
                if (index > 0) preserveLoneSignpost(document, exportLevel);

                // Stage any additional tracks attached to this project that override a stock music id.
                for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
                    if (track.overrideStockMusicId() != null) {
                        trackPlanner.stageTrack(track, staged.assetRoot(), index + 1, staging);
                    }
                }
                // Stage any artOverrides carried by this project.
                for (Map.Entry<String, String> artEntry : document.media().artOverrides().entrySet()) {
                    artPlanner.stageArt(artEntry.getKey(), artEntry.getValue(), staged.assetRoot(), staging);
                }

                String id = "act-" + (index + 1);
                String directory = "levels/" + id;
                FullLevelExporter.ExportRequest levelRequest = new FullLevelExporter.ExportRequest(
                        staging.resolve(directory), metadata.name(),
                        EditorProjectRuntimeModule.DATA_ZONE_INDEX, EditorProjectRuntimeModule.LEVEL_INDEX,
                        metadata.startX(), metadata.startY(), exportedMusic,
                        metadata.gameId(), metadata.objectZoneSet(), document.playSettings());
                com.openggf.level.LevelCreations.installLooks(exportLevel, looks);
                exporter.export(exportLevel, levelRequest);

                var scenes = document.level().getObjects().stream()
                        .map(ObjectSpawn::authoredProperties)
                        .filter(AuthoredObjectProperties.StageplayTrigger.class::isInstance)
                        .map(AuthoredObjectProperties.StageplayTrigger.class::cast)
                        .map(AuthoredObjectProperties.StageplayTrigger::resource)
                        .distinct().toList();
                if (!scenes.isEmpty()) {
                    if (staged.assetRoot() == null) {
                        throw new IOException("Save the project before exporting levels with Stageplay cutscenes");
                    }
                    EditorCampaignResources.copy(staged.assetRoot(), staging, scenes);
                }

                checkStagedBudget(staging, limits.maxModValidationBytes());
                var entry = levels.addObject();
                entry.put("id", id);
                entry.put("level", directory + "/level.json");
                if (index + 1 < inputs.size()) entry.put("next", "act-" + (index + 2));
                else entry.putNull("next");
            }

            // Match launch order across acts. Tracks use the budget before any one-shot is decoded.
            for (int index = 0; index < inputs.size(); index++) {
                var staged = inputs.get(index);
                for (var clip : staged.document().media().effectClips(index + 1)) {
                    trackPlanner.stageEffect(clip, staged.assetRoot(), staging);
                }
            }
            if (!trackPlanner.tracks().isEmpty() || !trackPlanner.effectPaths.isEmpty()) {
                ModAudioManifest audioManifest = ModAudioManifest.forCampaign(request.modId(),
                        trackPlanner.tracks(), trackPlanner.effectPaths);
                byte[] yamlBytes = new ModAudioManifestParser(request.modId(), limits).writeCanonical(audioManifest);
                Path audioManifestPath = staging.resolve("audio/audio-manifest.yaml");
                Files.createDirectories(audioManifestPath.getParent());
                Files.write(audioManifestPath, yamlBytes, StandardOpenOption.CREATE_NEW);
            }

            // Write optional extra entries (cover.png, CREDITS.txt, share-info.json, remix/...).
            for (Map.Entry<String, byte[]> extra : options.extraEntries().entrySet()) {
                Path target = staging.resolve(extra.getKey());
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Extra export entry collides with package content: " + extra.getKey());
                }
                Files.createDirectories(target.getParent());
                Files.write(target, extra.getValue(), StandardOpenOption.CREATE_NEW);
            }

            Files.write(staging.resolve("campaign.json"), JSON.writeValueAsBytes(campaign));
            var manifest = JSON.createObjectNode();
            manifest.put("formatVersion", 1);
            manifest.put("id", request.modId());
            manifest.put("name", request.name());
            manifest.put("version", request.version());
            manifest.putArray("authors").add(request.author());
            String description = options.description() != null && !options.description().isBlank()
                    ? options.description().strip()
                    : "Ordered authored campaign: " + request.name();
            manifest.put("description", description);
            manifest.put("engineApiRange", ModApiVersion.CURRENT.toString());
            manifest.put("type", "patch");
            manifest.put("baseGame", host.getGameId().code());
            manifest.putArray("dependencies");
            var audioOverridesNode = manifest.putObject("audioOverrides");
            for (Map.Entry<Integer, String> override : trackPlanner.audioOverrides().entrySet()) {
                audioOverridesNode.put(Integer.toString(override.getKey()), override.getValue());
            }
            if (!trackPlanner.sfxOverrides.isEmpty()) {
                var sounds = manifest.putObject("sfxOverrides");
                trackPlanner.sfxOverrides.forEach(sounds::put);
            }
            var artOverridesNode = manifest.putObject("artOverrides");
            for (Map.Entry<String, String> override : artPlanner.artOverrides().entrySet()) {
                artOverridesNode.put(override.getKey(), override.getValue());
            }
            manifest.put("campaign", "campaign.json");
            Path metadataPath = staging.resolve("META-INF/openggf-mod.yaml");
            Files.createDirectories(metadataPath.getParent());
            // JSON is a strict YAML subset; the existing bounded manifest reader remains authoritative.
            Files.write(metadataPath, JSON.writeValueAsBytes(manifest));

            checkStagedBudget(staging, limits.maxModValidationBytes());

            // Package and validate into tempJar first, then move into place so existing files survive failure.
            JarPackager.packageDirectory(staging, tempJar);
            long jarBytes = Files.size(tempJar);
            if (options.replaceExisting()) {
                try {
                    Files.move(tempJar, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(tempJar, output, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(tempJar, output);
            }
            return new Result(output, inputs.size(), trackPlanner.tracks().size(),
                    artPlanner.artOverrides().size(), jarBytes);
        } catch (IOException | RuntimeException | Error rejected) {
            failure = rejected;
            throw rejected;
        } finally {
            try {
                Files.deleteIfExists(tempJar);
            } catch (IOException cleanup) {
                if (failure != null) failure.addSuppressed(cleanup);
                else failure = cleanup;
            }
            try (var files = Files.walk(staging)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            } catch (IOException cleanup) {
                if (failure != null) failure.addSuppressed(cleanup);
                else throw cleanup;
            }
        }
    }

    private static FullLevelExporter.ExportMusic resolveLevelMusic(
            EditorProjectDocument document, Path assetRoot, int actNumber, String modId,
            TrackPlanner planner, Path staging) throws IOException {
        FullLevelExporter.ExportMusic music = document.metadata().music();
        if (music instanceof FullLevelExporter.ExportMusic.Stock) {
            return music;
        }
        FullLevelExporter.ExportMusic.Track trackRef = (FullLevelExporter.ExportMusic.Track) music;
        if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(trackRef.owner())
                && !modId.equals(trackRef.owner())) {
            throw new IOException("Data-only export supports stock music and this project's own custom music; "
                    + trackRef.owner() + ":" + trackRef.localName() + " needs its owning mod package");
        }
        EditorProjectMedia.CustomTrack custom = document.media().findTrack(trackRef.localName());
        if (custom == null) {
            throw new IOException("Level '" + document.metadata().name()
                    + "' selects custom track '" + trackRef.localName()
                    + "', which is not attached to the project. Re-attach the WAV/OGG file or switch to stock music.");
        }
        String exportedLocalName = planner.stageTrack(custom, assetRoot, actNumber, staging);
        return new FullLevelExporter.ExportMusic.Track(modId, exportedLocalName);
    }

    // Older Sonic 1 and 2 starters used the stock sign. In a later campaign
    // slot the game can retire it before the player arrives. Only upgrade a
    // sole, plain sign on the export copy. Keep deliberate multi-goal setups.
    private static void preserveLoneSignpost(EditorProjectDocument document, MutableLevel copy) {
        var goals = EditorLevelCheck.findGoals(document);
        if (goals.size() != 1) return;
        var sign = goals.getFirst();
        if (sign.objectKey() != null || sign.objectId() != 0x0D || sign.subtype() != 0
                || sign.renderFlags() != 0 || sign.respawnTracked()) return;
        var objects = new ArrayList<>(copy.getObjects());
        objects.set(objects.indexOf(sign), new ObjectSpawn(sign.x(), sign.y(), 0, 0, 0, false,
                sign.rawYWord(), sign.layoutIndex(), "openggf", EditorLevelCheck.GOAL_SIGN));
        copy.replaceObjectSpawnsPersisted(objects);
    }

    private static MutableLevel rebindMusicZones(
            EditorProjectDocument document, Path assetRoot, int actNumber, String modId,
            TrackPlanner planner, Path staging) throws IOException {
        // The open level keeps its own looks and music zones.
        MutableLevel copy = MutableLevel.snapshot(document.snapshot());
        List<ObjectSpawn> objects = new ArrayList<>(copy.getObjects());
        for (int i = 0; i < objects.size(); i++) {
            ObjectSpawn spawn = objects.get(i);
            if (!(spawn.authoredProperties() instanceof AuthoredObjectProperties.MusicZone mz)
                    || !(mz.music() instanceof MusicReference.Namespaced namespaced)) {
                continue;
            }
            if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(namespaced.owner())
                    && !modId.equals(namespaced.owner())) {
                throw new IOException("Data-only export supports stock music and this project's own custom music; "
                        + namespaced.owner() + ":" + namespaced.localName() + " needs its owning mod package");
            }
            EditorProjectMedia.CustomTrack custom = document.media().findTrack(namespaced.localName());
            if (custom == null) {
                throw new IOException("Music zone references missing custom track '" + namespaced.localName()
                        + "'. Attach the WAV/OGG file or switch the zone to stock music.");
            }
            String exportedLocalName = planner.stageTrack(custom, assetRoot, actNumber, staging);
            var rebound = new AuthoredObjectProperties.MusicZone(
                    mz.width(), mz.height(), MusicReference.namespaced(modId, exportedLocalName), mz.once());
            ObjectSpawn updated = new ObjectSpawn(
                    spawn.x(), spawn.y(), spawn.objectId(), spawn.subtype(), spawn.renderFlags(),
                    spawn.respawnTracked(), spawn.rawYWord(), spawn.layoutIndex(),
                    spawn.ownerModId(), spawn.objectKey(), rebound);
            copy.removeObjectSpawn(spawn);
            copy.addObjectSpawn(updated);
        }
        return copy;
    }

    /** Formats a localized creator-facing over-limit message naming what is too big and by how much. */
    public static String formatSizeExceeded(String assetLabel, long actualBytes, long maxBytes) {
        return formatSizeExceeded(assetLabel, actualBytes, maxBytes, UiMessages.current());
    }

    public static String formatSizeExceeded(String assetLabel, long actualBytes, long maxBytes,
                                            com.openggf.i18n.LocaleView messages) {
        long over = Math.max(1L, actualBytes - maxBytes);
        return messages.text("share.error.size_exceeded", Map.of(
                "item", assetLabel,
                "actual", formatBytes(actualBytes),
                "over", formatBytes(over),
                "limit", formatBytes(maxBytes)));
    }

    public static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2f MiB", bytes / (1024.0 * 1024.0));
        }
        if (bytes >= 1024L) {
            return String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0);
        }
        return bytes + " B";
    }

    private static void checkStagedBudget(Path staging, long maxBytes) throws IOException {
        long stagedBytes = 0;
        try (var files = Files.walk(staging)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                stagedBytes += Files.size(file);
            }
        }
        if (stagedBytes > maxBytes) {
            throw new IOException(formatSizeExceeded(UiMessages.text("share.error.exported_package"), stagedBytes, maxBytes)
                    + " " + UiMessages.text("share.check.issue.package_too_large.next"));
        }
    }

    /** Collects and validates the music and effects used across all acts. */
    private static final class TrackPlanner {
        private final String modId;
        private final ModInputLimits limits;
        private final Map<String, StagedTrack> byExportedName = new LinkedHashMap<>();
        private final Map<String, String> dedupBySourceKey = new HashMap<>();
        private final Map<Integer, String> audioOverrides = new LinkedHashMap<>();
        private final Map<String, String> sfxOverrides = new LinkedHashMap<>();
        private final Map<String, String> effectPaths = new LinkedHashMap<>();
        private final ModAudioAssetValidation audio;
        private Path stagingRoot;

        TrackPlanner(String modId, ModInputLimits limits) {
            this.modId = modId;
            this.limits = limits;
            this.audio = new ModAudioAssetValidation(limits);
        }

        void stageEffect(EditorProjectMedia.EffectClip clip, Path assetRoot, Path staging) throws IOException {
            byte[] bytes = EditorCampaignResources.read(assetRoot, clip.path(), limits.maxAssetBytes(), "sound effect");
            audio.checkEffect(clip.assetPath(), bytes);
            Path target = staging.resolve(clip.assetPath());
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            effectPaths.put(clip.localName(), clip.assetPath());
            for (var cue : clip.targets()) sfxOverrides.put(cue.key(), clip.localName());
        }

        String stageTrack(EditorProjectMedia.CustomTrack track, Path assetRoot, int actNumber, Path staging)
                throws IOException {
            if (staging != null) {
                this.stagingRoot = staging;
            }
            String sourceKey = (assetRoot == null ? "" : assetRoot.toString()) + "|" + track.localName()
                    + "|" + track.assetPath() + "|" + track.loop() + "|" + track.loopStartFrame()
                    + "|" + track.loopEndFrame() + "|" + track.gain() + "|" + track.tempoEffects();
            String existing = dedupBySourceKey.get(sourceKey);
            if (existing != null) {
                registerOverride(track, existing);
                writeIfPending(existing);
                return existing;
            }

            byte[] bytes = EditorCampaignResources.read(assetRoot, track.assetPath(),
                    limits.maxAssetBytes(), "custom music");
            String lower = track.assetPath().toLowerCase(Locale.ROOT);
            String ext = lower.endsWith(".ogg") ? ".ogg" : ".wav";

            // Reuse an already-staged track if bytes and playback settings match identically.
            for (StagedTrack prior : byExportedName.values()) {
                if (Arrays.equals(prior.bytes, bytes) && prior.matchesPlayback(track)) {
                    dedupBySourceKey.put(sourceKey, prior.exportedName);
                    registerOverride(track, prior.exportedName);
                    writeIfPending(prior.exportedName);
                    return prior.exportedName;
                }
            }

            String exportedName = allocateName(track.localName(), actNumber);
            String jarEntry = "audio/" + exportedName + ext;
            ModAudioTrack modTrack = new ModAudioTrack(
                    new TrackKey(modId, exportedName), jarEntry,
                    track.loop(), track.loopStartFrame(), track.loopEndFrame(),
                    track.gain(), track.tempoEffects());
            try {
                audio.checkTrack(modTrack, bytes);
            } catch (IOException | IllegalArgumentException invalid) {
                throw new IOException("Custom music '" + track.assetPath() + "' is invalid: "
                        + invalid.getMessage(), invalid);
            }
            byExportedName.put(exportedName, new StagedTrack(exportedName, modTrack, bytes, false));
            dedupBySourceKey.put(sourceKey, exportedName);
            registerOverride(track, exportedName);
            writeIfPending(exportedName);
            return exportedName;
        }

        private void registerOverride(EditorProjectMedia.CustomTrack track, String exportedName) throws IOException {
            if (track.overrideStockMusicId() == null) return;
            String previous = audioOverrides.putIfAbsent(track.overrideStockMusicId(), exportedName);
            if (previous != null && !previous.equals(exportedName)) {
                throw new IOException("Conflicting custom music overrides for stock music id "
                        + track.overrideStockMusicId() + ": " + previous + " vs " + exportedName);
            }
        }

        private String allocateName(String preferred, int actNumber) {
            if (!byExportedName.containsKey(preferred)) {
                return preferred;
            }
            String prefixed = "act-" + actNumber + "-" + preferred;
            if (prefixed.length() <= 64 && !byExportedName.containsKey(prefixed)) {
                return prefixed;
            }
            String stem = preferred.length() > 54 ? preferred.substring(0, 54) : preferred;
            for (int n = 2; ; n++) {
                String candidate = stem + "-" + n;
                if (!byExportedName.containsKey(candidate)) {
                    return candidate;
                }
            }
        }

        private void writeIfPending(String exportedName) throws IOException {
            if (stagingRoot == null) return;
            for (StagedTrack entry : byExportedName.values()) {
                if (entry.written) continue;
                Path target = stagingRoot.resolve(entry.track.assetPath());
                Files.createDirectories(target.getParent());
                Files.write(target, entry.bytes, StandardOpenOption.CREATE_NEW);
                entry.written = true;
            }
        }

        List<ModAudioTrack> tracks() {
            return byExportedName.values().stream().map(s -> s.track).toList();
        }

        Map<Integer, String> audioOverrides() {
            return audioOverrides;
        }

        private static final class StagedTrack {
            final String exportedName;
            final ModAudioTrack track;
            final byte[] bytes;
            boolean written;

            StagedTrack(String exportedName, ModAudioTrack track, byte[] bytes, boolean written) {
                this.exportedName = exportedName;
                this.track = track;
                this.bytes = bytes;
                this.written = written;
            }

            boolean matchesPlayback(EditorProjectMedia.CustomTrack other) {
                return track.loop() == other.loop()
                        && track.loopStartFrame() == other.loopStartFrame()
                        && track.loopEndFrame().equals(other.loopEndFrame())
                        && Float.compare(track.gain(), other.gain()) == 0
                        && track.tempoEffects() == other.tempoEffects();
            }
        }
    }

    /** Collects, validates and stages baked .ggfs artOverrides across all acts. */
    private static final class ArtPlanner {
        private final String baseGame;
        private final ModInputLimits limits;
        private final Map<String, String> artOverrides = new LinkedHashMap<>();
        private final Map<String, byte[]> bytesByKey = new HashMap<>();
        private final Set<String> usedPaths = new HashSet<>();

        ArtPlanner(String baseGame, ModInputLimits limits) {
            this.baseGame = baseGame;
            this.limits = limits;
        }

        void stageArt(String artKey, String relativePath, Path assetRoot, Path staging) throws IOException {
            byte[] bytes = EditorCampaignResources.read(assetRoot, relativePath,
                    limits.maxAssetBytes(), "art override");
            try {
                var sheet = BakedSheetReader.read(bytes, limits);
                if (PlayableArtOverrideKey.isPlayableKey(artKey)) {
                    PlayableSkinValidation.validateKey(baseGame, artKey);
                    PlayableSkinValidation.validateSheet(sheet);
                }
            } catch (IOException | IllegalArgumentException invalid) {
                throw new IOException("Art override '" + relativePath + "' for key '" + artKey
                        + "' is invalid: " + invalid.getMessage(), invalid);
            }
            byte[] existing = bytesByKey.get(artKey);
            if (existing != null) {
                if (!Arrays.equals(existing, bytes)) {
                    throw new IOException("Different campaign acts provide conflicting art overrides for '"
                            + artKey + "'");
                }
                return;
            }
            String slug = artKey.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-")
                    .replaceAll("^-+|-+$", "");
            if (slug.isEmpty()) slug = "art";
            if (slug.length() > 48) slug = slug.substring(0, 48);
            String candidate = "art/" + slug + ".ggfs";
            for (int n = 2; !usedPaths.add(candidate); n++) {
                candidate = "art/" + slug + "-" + n + ".ggfs";
            }
            Path target = staging.resolve(candidate);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            bytesByKey.put(artKey, bytes);
            artOverrides.put(artKey, candidate);
        }

        Map<String, String> artOverrides() {
            return artOverrides;
        }
    }
}
