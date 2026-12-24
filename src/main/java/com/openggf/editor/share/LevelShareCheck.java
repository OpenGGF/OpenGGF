package com.openggf.editor.share;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.editor.project.EditorProjectSpawnValidator;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.PlayableArtOverrideKey;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.game.modzone.ModLevelSettingsValidation;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.mods.ModAudioAssetValidation;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.TrackKey;
import com.openggf.mods.code.ModLevelExportStagingValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Runs a fast pre-share level check before packaging, separating blocking errors (with what to fix
 * next) from advisory warnings (such as a level with no objects or rings yet).
 */
public final class LevelShareCheck {
    private LevelShareCheck() { }

    public enum Severity { ERROR, WARNING }

    public record Issue(Severity severity, String summary, String nextStep) {
        public Issue {
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(summary, "summary");
            Objects.requireNonNull(nextStep, "nextStep");
        }
    }

    public record Report(List<Issue> issues) {
        public Report { issues = List.copyOf(Objects.requireNonNull(issues, "issues")); }

        public boolean canShare() {
            return issues.stream().noneMatch(i -> i.severity() == Severity.ERROR);
        }

        public List<Issue> errors() {
            return issues.stream().filter(i -> i.severity() == Severity.ERROR).toList();
        }

        public List<Issue> warnings() {
            return issues.stream().filter(i -> i.severity() == Severity.WARNING).toList();
        }
    }

    /** Checks a single project document before sharing. */
    public static Report check(EditorProjectDocument document, GameModule host) {
        return check(document, document.path() == null ? null : document.path().getParent(),
                host, ModInputLimits.production());
    }

    /** Checks a project document using explicit asset root and size limits. */
    public static Report check(EditorProjectDocument document, Path assetRoot, GameModule host,
                               ModInputLimits limits) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(limits, "limits");
        List<Issue> issues = new ArrayList<>();
        EditorProjectMetadata metadata = document.metadata();

        if (document.nativeSource() != null) {
            issues.add(new Issue(Severity.ERROR,
                    "Native-stage projects cannot be shared as standalone mod JARs.",
                    "Use Export native project from the Project menu instead."));
            return new Report(issues);
        }

        if (metadata.gameId() != host.getGameId()) {
            issues.add(new Issue(Severity.ERROR,
                    "Project game (" + metadata.gameId().code() + ") does not match the active game ("
                            + host.getGameId().code() + ").",
                    "Switch to " + metadata.gameId().code() + " before sharing this level."));
        }

        // Check spawn clearance and bounds.
        try {
            EditorProjectSpawnValidator.validate(document.level(), metadata.startX(), metadata.startY());
        } catch (IllegalArgumentException invalidSpawn) {
            issues.add(new Issue(Severity.ERROR,
                    invalidSpawn.getMessage(),
                    "Move the player start into open space inside the level bounds."));
        }

        // Check level settings (background, water, allowed team).
        try {
            ModLevelSettingsValidation.validate(host, metadata.settings());
        } catch (IllegalArgumentException invalidSettings) {
            issues.add(new Issue(Severity.ERROR,
                    invalidSettings.getMessage(),
                    "Adjust background, liquid or team in Level settings."));
        }

        // Check host-owned objects and blocking Stageplay triggers.
        var hostKeys = HostObjectKeyRegistry.trusted(host.createObjectRegistry());
        boolean hasStageplay = false;
        for (ObjectSpawn spawn : document.level().getObjects()) {
            if (spawn.objectKey() != null && (hostKeys == null || !hostKeys.hasHostObjectKey(spawn.objectKey()))) {
                issues.add(new Issue(Severity.ERROR,
                        "Object " + spawn.objectKey() + " belongs to an external mod.",
                        "Remove external mod objects so the shared level works on a clean install."));
                break;
            }
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger trigger) {
                hasStageplay = true;
                if (!trigger.blocking()) {
                    issues.add(new Issue(Severity.ERROR,
                            "Stageplay trigger '" + trigger.resource() + "' is not blocking.",
                            "Enable blocking playback on the Stageplay trigger before sharing."));
                }
            }
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.MusicZone mz
                    && mz.music() instanceof MusicReference.Namespaced namespaced) {
                if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(namespaced.owner())
                        || document.media().findTrack(namespaced.localName()) == null) {
                    issues.add(new Issue(Severity.ERROR,
                            "Music zone references missing or external track " + namespaced.owner()
                                    + ":" + namespaced.localName() + ".",
                            "Attach a project WAV/OGG track or switch the music zone to stock music."));
                }
            }
        }
        if (hasStageplay && assetRoot == null) {
            issues.add(new Issue(Severity.ERROR,
                    "This level uses a Stageplay cutscene and has not been saved yet.",
                    "Save the project first so its Stageplay files can be bundled."));
        }

        // Check custom music selection and attached WAV/OGG tracks.
        if (metadata.music() instanceof FullLevelExporter.ExportMusic.Track trackRef) {
            if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(trackRef.owner())) {
                issues.add(new Issue(Severity.ERROR,
                        "Level music " + trackRef.owner() + ":" + trackRef.localName()
                                + " belongs to an external mod.",
                        "Pick a stock track or attach a project WAV/OGG file under Level music."));
            } else if (document.media().findTrack(trackRef.localName()) == null) {
                issues.add(new Issue(Severity.ERROR,
                        "Selected custom music '" + trackRef.localName() + "' is not attached.",
                        "Attach the WAV/OGG file in Level music or switch to a stock track."));
            }
        }

        long mediaBytes = 0L;
        for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
            mediaBytes += checkCustomTrack(track, assetRoot, limits, issues);
        }
        for (Map.Entry<String, String> art : document.media().artOverrides().entrySet()) {
            mediaBytes += checkArtOverride(art.getKey(), art.getValue(), metadata.gameId().code(),
                    assetRoot, limits, issues);
        }
        if (mediaBytes > limits.maxModValidationBytes()) {
            issues.add(new Issue(Severity.ERROR,
                    EditorCampaignExportService.formatSizeExceeded("Attached custom media", mediaBytes,
                            limits.maxModValidationBytes()) + ".",
                    "Trim or remove large audio/art files to fit within the package limit."));
        }

        // Run FullLevelExporter host-data preflight (catches S1 loop flags, S3K palette line 0, bounds, etc.).
        if (issues.stream().noneMatch(i -> i.severity() == Severity.ERROR)) {
            try {
                var exporter = new FullLevelExporter(new ModLevelExportStagingValidator(host));
                var dummyMusic = new FullLevelExporter.ExportMusic.Stock(0);
                var req = new FullLevelExporter.ExportRequest(
                        Path.of("check"), metadata.name(),
                        EditorProjectRuntimeModule.DATA_ZONE_INDEX, EditorProjectRuntimeModule.LEVEL_INDEX,
                        metadata.startX(), metadata.startY(), dummyMusic,
                        metadata.gameId(), metadata.objectZoneSet(), metadata.settings());
                exporter.prepareHostData(MutableLevel.snapshot(document.snapshot()), req);
            } catch (IOException | IllegalArgumentException preflightFailure) {
                issues.add(new Issue(Severity.ERROR,
                        preflightFailure.getMessage() == null ? "Level data failed validation." : preflightFailure.getMessage(),
                        "Fix the reported level issue and run Share level again."));
            }
        }

        // Advisory warnings (never block sharing).
        if (document.level().getObjects().isEmpty() && document.level().getRings().isEmpty()) {
            issues.add(new Issue(Severity.WARNING,
                    "This level has no objects or rings placed yet.",
                    "Players can still explore the terrain, or you can place objects before sharing."));
        }
        return new Report(issues);
    }

    private static long checkCustomTrack(EditorProjectMedia.CustomTrack track, Path assetRoot,
                                         ModInputLimits limits, List<Issue> issues) {
        if (assetRoot == null) {
            issues.add(new Issue(Severity.ERROR,
                    "Custom music '" + track.assetPath() + "' requires a saved project folder.",
                    "Save the project first so attached music files can be found."));
            return 0L;
        }
        Path resolved = resolveSafe(assetRoot, track.assetPath(), "Custom music", issues);
        if (resolved == null) return 0L;
        try {
            long size = Files.size(resolved);
            if (size > limits.maxAssetBytes()) {
                issues.add(new Issue(Severity.ERROR,
                        EditorCampaignExportService.formatSizeExceeded(track.assetPath(), size, limits.maxAssetBytes()) + ".",
                        "Compress the track to OGG Vorbis or shorten it so it fits under the limit."));
                return size;
            }
            byte[] bytes = Files.readAllBytes(resolved);
            String ext = track.assetPath().toLowerCase(Locale.ROOT).endsWith(".ogg") ? ".ogg" : ".wav";
            var modTrack = new ModAudioTrack(new TrackKey("check-mod", track.localName()),
                    "audio/" + track.localName() + ext,
                    track.loop(), track.loopStartFrame(), track.loopEndFrame(),
                    track.gain(), track.tempoEffects());
            ModAudioAssetValidation.decodeAndValidate(modTrack, bytes, limits);
            return size;
        } catch (IOException | IllegalArgumentException invalid) {
            issues.add(new Issue(Severity.ERROR,
                    "Custom music '" + track.assetPath() + "' cannot be loaded: " + invalid.getMessage(),
                    "Use a valid 16-bit PCM WAV or OGG Vorbis file (8..192 kHz, mono or stereo)."));
            return 0L;
        }
    }

    private static long checkArtOverride(String key, String relativePath, String gameCode,
                                         Path assetRoot, ModInputLimits limits, List<Issue> issues) {
        if (assetRoot == null) {
            issues.add(new Issue(Severity.ERROR,
                    "Art override '" + relativePath + "' requires a saved project folder.",
                    "Save the project first so attached art sheets can be found."));
            return 0L;
        }
        Path resolved = resolveSafe(assetRoot, relativePath, "Art override", issues);
        if (resolved == null) return 0L;
        try {
            long size = Files.size(resolved);
            if (size > limits.maxAssetBytes()) {
                issues.add(new Issue(Severity.ERROR,
                        EditorCampaignExportService.formatSizeExceeded(relativePath, size, limits.maxAssetBytes()) + ".",
                        "Reduce the number of tiles or frames in the baked sheet."));
                return size;
            }
            byte[] bytes = Files.readAllBytes(resolved);
            var sheet = BakedSheetReader.read(bytes, limits);
            if (PlayableArtOverrideKey.isPlayableKey(key)) {
                PlayableSkinValidation.validateKey(gameCode, key);
                PlayableSkinValidation.validateSheet(sheet);
            }
            return size;
        } catch (IOException | IllegalArgumentException invalid) {
            issues.add(new Issue(Severity.ERROR,
                    "Art override '" + relativePath + "' is invalid: " + invalid.getMessage(),
                    "Rebuild the .ggfs art sheet or remove the override."));
            return 0L;
        }
    }

    private static Path resolveSafe(Path assetRoot, String relativePath, String label, List<Issue> issues) {
        try {
            String normalized = ModAssetRoot.requireNormalizedEntry(relativePath);
            Path resolved = assetRoot.resolve(normalized).normalize();
            if (!resolved.startsWith(assetRoot) || Files.isSymbolicLink(resolved)) {
                issues.add(new Issue(Severity.ERROR,
                        label + " path '" + relativePath + "' escapes the project folder.",
                        "Keep attached media inside the project folder."));
                return null;
            }
            if (!Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
                issues.add(new Issue(Severity.ERROR,
                        "Missing " + label.toLowerCase(Locale.ROOT) + " file: " + relativePath,
                        "Copy the file into the project folder or remove the attachment."));
                return null;
            }
            return resolved;
        } catch (IllegalArgumentException invalid) {
            issues.add(new Issue(Severity.ERROR,
                    "Invalid " + label.toLowerCase(Locale.ROOT) + " path: " + relativePath,
                    "Use a relative path inside the project folder."));
            return null;
        }
    }
}
