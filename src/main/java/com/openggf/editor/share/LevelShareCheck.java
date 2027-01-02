package com.openggf.editor.share;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.persistence.LevelExportValidationException;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorCampaignResources;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.editor.project.EditorProjectSpawnValidator;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.PlayableArtOverrideKey;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettingsException;
import com.openggf.game.modzone.ModLevelSettingsValidation;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.i18n.LocaleView;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.mods.ModAudioAssetValidation;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.TrackKey;
import com.openggf.mods.code.ModLevelExportStagingValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reusable pre-share level check separating blocking errors from advisory warnings.
 *
 * <p>Every issue carries a stable {@link IssueCode} and fully localized {@link LocaleView} copy so
 * callers (including both Share flows and the welcome lane's level-check UI) never parse text.
 */
public final class LevelShareCheck {
    private static final Logger LOG = Logger.getLogger(LevelShareCheck.class.getName());

    private LevelShareCheck() { }

    public enum Severity {
        ERROR, WARNING;

        public String displayLabel() {
            return displayLabel(UiMessages.current());
        }

        public String displayLabel(LocaleView messages) {
            Objects.requireNonNull(messages, "messages");
            return this == ERROR
                    ? messages.text("share.check.severity.error")
                    : messages.text("share.check.severity.warning");
        }
    }

    /** Stable machine-readable issue identity for UI grouping and automated callers. */
    public enum IssueCode {
        NATIVE_PROJECT,
        WRONG_GAME,
        INVALID_SPAWN,
        INVALID_SETTINGS,
        EXTERNAL_OBJECT,
        NON_BLOCKING_STAGEPLAY,
        STAGEPLAY_UNSAVED,
        MUSIC_ZONE_MISSING,
        EXTERNAL_MUSIC,
        MISSING_LEVEL_MUSIC,
        MEDIA_UNSAVED,
        MEDIA_OUTSIDE_PROJECT,
        MEDIA_MISSING,
        MEDIA_INVALID_PATH,
        MEDIA_TOO_LARGE,
        AUDIO_INVALID,
        ART_INVALID,
        PACKAGE_TOO_LARGE,
        PREFLIGHT_FAILED,
        EMPTY_LEVEL,
        BUNDLE_PROJECT_UNREADABLE,
        BUNDLE_TEAMS_DIFFER,
        BUNDLE_MEDIA_DIFFERS,
        BUNDLE_LOOKS_DIFFER
    }

    public record Issue(IssueCode code, Severity severity, String summary, String nextStep) {
        public Issue(Severity severity, String summary, String nextStep) {
            this(IssueCode.PREFLIGHT_FAILED, severity, summary, nextStep);
        }

        public Issue {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(summary, "summary");
            Objects.requireNonNull(nextStep, "nextStep");
        }
    }

    public record Report(List<Issue> issues, int spriteCount, int lookCount) {
        public Report(List<Issue> issues) {
            this(issues, 0, 0);
        }

        public Report {
            issues = List.copyOf(Objects.requireNonNull(issues, "issues"));
            spriteCount = Math.max(0, spriteCount);
            lookCount = Math.max(0, lookCount);
        }

        public boolean canShare() {
            return issues.stream().noneMatch(i -> i.severity() == Severity.ERROR);
        }

        public List<Issue> errors() {
            return issues.stream().filter(i -> i.severity() == Severity.ERROR).toList();
        }

        public List<Issue> warnings() {
            return issues.stream().filter(i -> i.severity() == Severity.WARNING).toList();
        }

        /** Localized count of custom sprites and redrawn looks that travel with the shared file, or empty if none. */
        public String travelsSummary() {
            return travelsSummary(UiMessages.current());
        }

        public String travelsSummary(LocaleView messages) {
            Objects.requireNonNull(messages, "messages");
            if (spriteCount > 0 && lookCount > 0) {
                return messages.text("share.check.travels_both",
                        Map.of("sprites", spriteCount, "looks", lookCount));
            }
            if (spriteCount > 0) {
                return messages.text("share.check.travels_sprites", Map.of("sprites", spriteCount));
            }
            if (lookCount > 0) {
                return messages.text("share.check.travels_looks", Map.of("looks", lookCount));
            }
            return "";
        }
    }

    /** Checks a single project document before sharing. */
    public static Report check(EditorProjectDocument document, GameModule host) {
        return check(document, document.assetDirectory(),
                host, ModInputLimits.production(), UiMessages.current());
    }

    /** Checks a project document using explicit asset root and size limits. */
    public static Report check(EditorProjectDocument document, Path assetRoot, GameModule host,
                               ModInputLimits limits) {
        return check(document, assetRoot, host, limits, UiMessages.current());
    }

    /** Checks a project document using explicit asset root, size limits, and message catalogue. */
    public static Report check(EditorProjectDocument document, Path assetRoot, GameModule host,
                               ModInputLimits limits, LocaleView messages) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(limits, "limits");
        Objects.requireNonNull(messages, "messages");
        List<Issue> issues = new ArrayList<>();
        EditorProjectMetadata metadata = document.metadata();
        int spriteCount = document.creations().creations().size();
        int lookCount = document.looks().entries().size();

        if (document.nativeSource() != null) {
            issues.add(new Issue(IssueCode.NATIVE_PROJECT, Severity.ERROR,
                    messages.text("share.check.issue.native_project.summary"),
                    messages.text("share.check.issue.native_project.next")));
            return new Report(issues, spriteCount, lookCount);
        }

        if (metadata.gameId() != host.getGameId()) {
            String projectGame = localizedGameName(metadata.gameId(), messages);
            String activeGame = localizedGameName(host.getGameId(), messages);
            issues.add(new Issue(IssueCode.WRONG_GAME, Severity.ERROR,
                    messages.text("share.check.issue.wrong_game.summary",
                            Map.of("projectGame", projectGame, "activeGame", activeGame)),
                    messages.text("share.check.issue.wrong_game.next",
                            Map.of("projectGame", projectGame))));
        }

        // Check spawn clearance and bounds.
        try {
            EditorProjectSpawnValidator.validate(document.level(), metadata.startX(), metadata.startY());
        } catch (IllegalArgumentException invalidSpawn) {
            issues.add(new Issue(IssueCode.INVALID_SPAWN, Severity.ERROR,
                    messages.text("share.check.issue.invalid_spawn.summary"),
                    messages.text("share.check.issue.invalid_spawn.next")));
        }

        // Check level settings (background, water, allowed team, weather, rules).
        try {
            ModLevelSettingsValidation.validate(host, metadata.settings());
        } catch (ModLevelSettingsException invalidSettings) {
            issues.add(new Issue(IssueCode.INVALID_SETTINGS, Severity.ERROR,
                    localizedSettingsReason(invalidSettings, messages),
                    messages.text("share.check.issue.invalid_settings.next")));
        } catch (com.openggf.game.session.GameplayTeamBootstrap.UnavailableRequiredCharacter missingTeam) {
            issues.add(new Issue(IssueCode.INVALID_SETTINGS, Severity.ERROR,
                    messages.text("share.check.issue.invalid_settings.team_unsupported"),
                    messages.text("share.check.issue.invalid_settings.next")));
        } catch (IllegalArgumentException invalidSettings) {
            LOG.log(Level.WARNING, "Level settings validation failed", invalidSettings);
            issues.add(new Issue(IssueCode.INVALID_SETTINGS, Severity.ERROR,
                    messages.text("share.check.issue.invalid_settings.general"),
                    messages.text("share.check.issue.invalid_settings.next")));
        }

        // Check host-owned objects and blocking Stageplay triggers.
        var hostKeys = HostObjectKeyRegistry.trusted(host.createObjectRegistry());
        boolean hasStageplay = false;
        for (ObjectSpawn spawn : document.level().getObjects()) {
            if (spawn.objectKey() != null && (hostKeys == null || !hostKeys.hasHostObjectKey(spawn.objectKey()))) {
                issues.add(new Issue(IssueCode.EXTERNAL_OBJECT, Severity.ERROR,
                        messages.text("share.check.issue.external_object.summary",
                                Map.of("objectKey", spawn.objectKey())),
                        messages.text("share.check.issue.external_object.next")));
                break;
            }
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger trigger) {
                hasStageplay = true;
                if (!trigger.blocking()) {
                    issues.add(new Issue(IssueCode.NON_BLOCKING_STAGEPLAY, Severity.ERROR,
                            messages.text("share.check.issue.non_blocking_stageplay.summary",
                                    Map.of("resource", trigger.resource())),
                            messages.text("share.check.issue.non_blocking_stageplay.next")));
                }
            }
            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.MusicZone mz
                    && mz.music() instanceof MusicReference.Namespaced namespaced) {
                if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(namespaced.owner())
                        || document.media().findTrack(namespaced.localName()) == null) {
                    String trackLabel = namespaced.owner() + ":" + namespaced.localName();
                    issues.add(new Issue(IssueCode.MUSIC_ZONE_MISSING, Severity.ERROR,
                            messages.text("share.check.issue.music_zone_missing.summary",
                                    Map.of("track", trackLabel)),
                            messages.text("share.check.issue.music_zone_missing.next")));
                }
            }
        }
        if (hasStageplay && assetRoot == null) {
            issues.add(new Issue(IssueCode.STAGEPLAY_UNSAVED, Severity.ERROR,
                    messages.text("share.check.issue.stageplay_unsaved.summary"),
                    messages.text("share.check.issue.stageplay_unsaved.next")));
        }

        // Check custom music selection and attached WAV/OGG tracks.
        if (metadata.music() instanceof FullLevelExporter.ExportMusic.Track trackRef) {
            if (!EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(trackRef.owner())) {
                String trackLabel = trackRef.owner() + ":" + trackRef.localName();
                issues.add(new Issue(IssueCode.EXTERNAL_MUSIC, Severity.ERROR,
                        messages.text("share.check.issue.external_music.summary",
                                Map.of("track", trackLabel)),
                        messages.text("share.check.issue.external_music.next")));
            } else if (document.media().findTrack(trackRef.localName()) == null) {
                issues.add(new Issue(IssueCode.MISSING_LEVEL_MUSIC, Severity.ERROR,
                        messages.text("share.check.issue.missing_level_music.summary",
                                Map.of("track", trackRef.localName())),
                        messages.text("share.check.issue.missing_level_music.next")));
            }
        }

        long mediaBytes = 0L;
        var audio = new ModAudioAssetValidation(limits);
        for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
            mediaBytes += checkAudio(track.assetPath(), assetRoot, limits, messages, issues, bytes -> {
                String ext = track.assetPath().toLowerCase(Locale.ROOT).endsWith(".ogg") ? ".ogg" : ".wav";
                var modTrack = new ModAudioTrack(new TrackKey("check-mod", track.localName()),
                        "audio/" + track.localName() + ext, track.loop(), track.loopStartFrame(),
                        track.loopEndFrame(), track.gain(), track.tempoEffects());
                audio.checkTrack(modTrack, bytes);
            });
        }
        for (var clip : document.media().effectClips(1)) {
            mediaBytes += checkAudio(clip.path(), assetRoot, limits, messages, issues,
                    bytes -> audio.checkEffect(clip.assetPath(), bytes));
        }
        for (Map.Entry<String, String> art : document.media().artOverrides().entrySet()) {
            mediaBytes += checkArtOverride(art.getKey(), art.getValue(), metadata.gameId().code(),
                    assetRoot, limits, messages, issues);
        }
        if (mediaBytes > limits.maxModValidationBytes()) {
            issues.add(new Issue(IssueCode.PACKAGE_TOO_LARGE, Severity.ERROR,
                    EditorCampaignExportService.formatSizeExceeded(
                            messages.text("share.error.attached_media"),
                            mediaBytes, limits.maxModValidationBytes(), messages),
                    messages.text("share.check.issue.package_too_large.next")));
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
                        metadata.gameId(), metadata.objectZoneSet(), document.playSettings());
                exporter.prepareHostData(MutableLevel.snapshot(document.snapshot()), req);
            } catch (LevelExportValidationException preflightFailure) {
                issues.add(new Issue(IssueCode.PREFLIGHT_FAILED, Severity.ERROR,
                        localizedPreflightReason(preflightFailure, messages),
                        messages.text("share.check.issue.preflight.next")));
            } catch (IOException | IllegalArgumentException preflightFailure) {
                LOG.log(Level.WARNING, "Level export preflight failed", preflightFailure);
                issues.add(new Issue(IssueCode.PREFLIGHT_FAILED, Severity.ERROR,
                        messages.text("share.check.issue.preflight.general"),
                        messages.text("share.check.issue.preflight.next")));
            } catch (ModZoneRegistrationException refused) {
                LOG.log(Level.WARNING, "The game refuses this level", refused);
                issues.add(new Issue(IssueCode.PREFLIGHT_FAILED, Severity.ERROR,
                        messages.text("share.check.issue.preflight.general"),
                        messages.text("share.check.issue.preflight.next")));
            }
        }

        // Advisory warnings (never block sharing).
        if (document.level().getObjects().isEmpty() && document.level().getRings().isEmpty()) {
            issues.add(new Issue(IssueCode.EMPTY_LEVEL, Severity.WARNING,
                    messages.text("share.check.issue.empty_level.summary"),
                    messages.text("share.check.issue.empty_level.next")));
        }
        return new Report(issues, spriteCount, lookCount);
    }

    /** Combines per-act issues, distinct custom sprites, and merged campaign looks for a bundle report. */
    public static Report bundleReport(List<EditorProjectDocument> documents, List<Issue> issues) {
        return bundleReport(documents, issues, UiMessages.current());
    }

    public static Report bundleReport(List<EditorProjectDocument> documents, List<Issue> issues, LocaleView messages) {
        Objects.requireNonNull(documents, "documents");
        Objects.requireNonNull(issues, "issues");
        Objects.requireNonNull(messages, "messages");
        List<Issue> combined = new ArrayList<>(issues);
        LinkedHashSet<CreationDefinition> distinctSprites = new LinkedHashSet<>();
        TreeMap<String, LookSet.Look> mergedLooks = new TreeMap<>();
        boolean looksDiffer = false, mediaDiffers = false;
        Map<Object, Object> replaced = new HashMap<>();
        for (EditorProjectDocument doc : documents) {
            distinctSprites.addAll(doc.creations().creations());
            for (var look : doc.looks().entries().entrySet()) {
                var first = mergedLooks.putIfAbsent(look.getKey(), look.getValue());
                looksDiffer |= first != null && !first.equals(look.getValue());
            }
            // The same music or picture of the game can be replaced only once in a file.
            for (var track : doc.media().tracks()) if (track.overrideStockMusicId() != null) {
                var first = replaced.putIfAbsent(track.overrideStockMusicId(), replacement(doc, track.assetPath()));
                mediaDiffers |= first != null && !first.equals(replacement(doc, track.assetPath()));
            }
            for (var art : doc.media().artOverrides().entrySet()) {
                var first = replaced.putIfAbsent(art.getKey(), replacement(doc, art.getValue()));
                mediaDiffers |= first != null && !first.equals(replacement(doc, art.getValue()));
            }
        }
        if (documents.stream().map(doc -> doc.metadata().settings().team()).distinct().count() > 1) {
            combined.add(new Issue(IssueCode.BUNDLE_TEAMS_DIFFER, Severity.ERROR,
                    messages.text("share.check.issue.bundle_teams.summary"),
                    messages.text("share.check.issue.bundle_teams.next")));
        }
        if (mediaDiffers) {
            combined.add(new Issue(IssueCode.BUNDLE_MEDIA_DIFFERS, Severity.ERROR,
                    messages.text("share.check.issue.bundle_media.summary"),
                    messages.text("share.check.issue.bundle_media.next")));
        }
        if (looksDiffer) {
            combined.add(new Issue(IssueCode.BUNDLE_LOOKS_DIFFER, Severity.WARNING,
                    messages.text("share.check.issue.bundle_looks.summary"),
                    messages.text("share.check.issue.bundle_looks.next")));
        }
        try {
            new LookSet(mergedLooks);
        } catch (IllegalArgumentException tooManyLooks) {
            combined.add(new Issue(IssueCode.PREFLIGHT_FAILED, Severity.ERROR,
                    messages.text("share.check.issue.looks_too_large.summary"),
                    messages.text("share.check.issue.looks_too_large.next")));
        }
        return new Report(combined, distinctSprites.size(), mergedLooks.size());
    }

    /** What replaces something of the game: the file's contents, or its place when it can't be read. */
    private static Object replacement(EditorProjectDocument document, String path) {
        Path folder = document.assetDirectory();
        if (folder == null) return path;
        try { return java.nio.ByteBuffer.wrap(Files.readAllBytes(folder.resolve(path))); }
        catch (IOException | SecurityException unreadable) { return folder.resolve(path); }
    }

    /** Builds a localized issue when a campaign bundle level file cannot be opened. */
    public static Issue unreadableBundleProject(String fileName, String reason) {
        return unreadableBundleProject(fileName, reason, UiMessages.current());
    }

    public static Issue unreadableBundleProject(String fileName, String reason, LocaleView messages) {
        Objects.requireNonNull(messages, "messages");
        return new Issue(IssueCode.BUNDLE_PROJECT_UNREADABLE, Severity.ERROR,
                messages.text("share.check.issue.bundle_project_unreadable.summary",
                        Map.of("file", fileName)),
                messages.text("share.check.issue.bundle_project_unreadable.next"));
    }

    /** Prefixes a single-level issue with its level name for multi-act bundle reports. */
    public static Issue forBundleLevel(String levelName, Issue issue) {
        return forBundleLevel(levelName, issue, UiMessages.current());
    }

    public static Issue forBundleLevel(String levelName, Issue issue, LocaleView messages) {
        Objects.requireNonNull(messages, "messages");
        return new Issue(issue.code(), issue.severity(),
                messages.text("share.check.issue.bundle_prefix",
                        Map.of("level", levelName, "summary", issue.summary())),
                issue.nextStep());
    }

    /** Localized display name for a game id. */
    public static String localizedGameName(GameId game) {
        return localizedGameName(game, UiMessages.current());
    }

    public static String localizedGameName(GameId game, LocaleView messages) {
        Objects.requireNonNull(messages, "messages");
        return switch (game.code()) {
            case "s1" -> messages.text("editor.editor_project_workspace.sonic_1_1t0f5st");
            case "s2" -> messages.text("editor.editor_project_workspace.sonic_2_1t0f5su");
            case "s3k" -> messages.text("launch.value.sonic_3_k");
            case "scd" -> messages.text("editor.project.sonic_cd");
            default -> messages.text("import.ui.standalone");
        };
    }

    @FunctionalInterface
    private interface AudioCheck { void validate(byte[] bytes) throws IOException; }

    private static long checkAudio(String path, Path assetRoot, ModInputLimits limits, LocaleView messages,
                                   List<Issue> issues, AudioCheck check) {
        if (assetRoot == null) {
            issues.add(new Issue(IssueCode.MEDIA_UNSAVED, Severity.ERROR,
                    messages.text("share.check.issue.media_unsaved.summary",
                            Map.of("file", path)),
                    messages.text("share.check.issue.media_unsaved.next")));
            return 0L;
        }
        Path resolved = resolveSafe(assetRoot, path, messages, issues);
        if (resolved == null) return 0L;
        try {
            long size = Files.size(resolved);
            if (size > limits.maxAssetBytes()) {
                issues.add(new Issue(IssueCode.MEDIA_TOO_LARGE, Severity.ERROR,
                        EditorCampaignExportService.formatSizeExceeded(
                                path, size, limits.maxAssetBytes(), messages),
                        messages.text("share.check.issue.media_too_large.next")));
                return size;
            }
            check.validate(EditorCampaignResources.read(assetRoot, path, limits.maxAssetBytes(), "audio"));
            return size;
        } catch (IOException | IllegalArgumentException invalid) {
            LOG.log(Level.WARNING, "Audio validation failed for " + path, invalid);
            issues.add(new Issue(IssueCode.AUDIO_INVALID, Severity.ERROR,
                    messages.text("share.check.issue.audio_invalid.summary",
                            Map.of("file", path)),
                    messages.text("share.check.issue.audio_invalid.next")));
            return 0L;
        }
    }

    private static long checkArtOverride(String key, String relativePath, String gameCode,
                                         Path assetRoot, ModInputLimits limits, LocaleView messages, List<Issue> issues) {
        if (assetRoot == null) {
            issues.add(new Issue(IssueCode.MEDIA_UNSAVED, Severity.ERROR,
                    messages.text("share.check.issue.media_unsaved.summary",
                            Map.of("file", relativePath)),
                    messages.text("share.check.issue.media_unsaved.next")));
            return 0L;
        }
        Path resolved = resolveSafe(assetRoot, relativePath, messages, issues);
        if (resolved == null) return 0L;
        try {
            long size = Files.size(resolved);
            if (size > limits.maxAssetBytes()) {
                issues.add(new Issue(IssueCode.MEDIA_TOO_LARGE, Severity.ERROR,
                        EditorCampaignExportService.formatSizeExceeded(
                                relativePath, size, limits.maxAssetBytes(), messages),
                        messages.text("share.check.issue.media_too_large.next")));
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
            LOG.log(Level.WARNING, "Art override validation failed for " + relativePath, invalid);
            issues.add(new Issue(IssueCode.ART_INVALID, Severity.ERROR,
                    messages.text("share.check.issue.art_invalid.summary",
                            Map.of("file", relativePath)),
                    messages.text("share.check.issue.art_invalid.next")));
            return 0L;
        }
    }

    private static Path resolveSafe(Path assetRoot, String relativePath, LocaleView messages, List<Issue> issues) {
        try {
            String normalized = ModAssetRoot.requireNormalizedEntry(relativePath);
            Path resolved = assetRoot.resolve(normalized).normalize();
            if (!resolved.startsWith(assetRoot) || Files.isSymbolicLink(resolved)) {
                issues.add(new Issue(IssueCode.MEDIA_OUTSIDE_PROJECT, Severity.ERROR,
                        messages.text("share.check.issue.media_outside.summary",
                                Map.of("file", relativePath)),
                        messages.text("share.check.issue.media_outside.next")));
                return null;
            }
            if (!Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
                issues.add(new Issue(IssueCode.MEDIA_MISSING, Severity.ERROR,
                        messages.text("share.check.issue.media_missing.summary",
                                Map.of("file", relativePath)),
                        messages.text("share.check.issue.media_missing.next")));
                return null;
            }
            return resolved;
        } catch (IllegalArgumentException invalid) {
            issues.add(new Issue(IssueCode.MEDIA_INVALID_PATH, Severity.ERROR,
                    messages.text("share.check.issue.media_invalid_path.summary",
                            Map.of("file", relativePath)),
                    messages.text("share.check.issue.media_invalid_path.next")));
            return null;
        }
    }

    private static String localizedSettingsReason(ModLevelSettingsException failure, LocaleView messages) {
        return switch (failure.reason()) {
            case RULES_UNSUPPORTED -> messages.text("share.check.issue.settings.rules_unsupported");
            case WIND_REQUIRES_PRECIPITATION -> messages.text("share.check.issue.settings.wind_requires_precipitation");
            case RULE_UNSUPPORTED -> messages.text("share.check.issue.settings.rule_unsupported",
                    Map.of("rule", localizedRuleName(failure.rule(), messages)));
            case BACKGROUND_UNSUPPORTED -> messages.text("share.check.issue.settings.background_unsupported");
            case WATER_UNSUPPORTED -> messages.text("share.check.issue.settings.water_unsupported");
            case SIDEKICKS_UNSUPPORTED -> messages.text("share.check.issue.settings.sidekicks_unsupported");
            case TEAM_UNSUPPORTED -> messages.text("share.check.issue.settings.team_unsupported");
        };
    }

    private static String localizedRuleName(ModLevelSettings.Rule rule, LocaleView messages) {
        if (rule == null) return messages.text("share.check.rule.other");
        return switch (rule) {
            case SPIN_DASH -> messages.text("share.check.rule.spin_dash");
            case FLIGHT -> messages.text("share.check.rule.flight");
            case GLIDE -> messages.text("share.check.rule.glide");
            case SHIELD_MOVES -> messages.text("share.check.rule.shield_moves");
            case SUPER -> messages.text("share.check.rule.super");
            default -> messages.text("share.check.rule.other");
        };
    }

    private static String localizedPreflightReason(LevelExportValidationException failure, LocaleView messages) {
        return switch (failure.reason()) {
            case S1_NATIVE_LOOP_FLAG -> messages.text("share.check.issue.preflight.s1_loop_flag",
                    Map.of("x", failure.detailX(), "y", failure.detailY()));
            case S3K_PALETTE_LINE_ZERO -> messages.text("share.check.issue.preflight.s3k_palette_zero");
            case ASSET_LIMIT_EXCEEDED -> messages.text("share.check.issue.preflight.asset_limit");
            case SPAWN_LIMIT_EXCEEDED -> messages.text("share.check.issue.preflight.spawn_limit");
            case START_OUT_OF_BOUNDS -> messages.text("share.check.issue.preflight.start_bounds");
            case PALETTE_COLOR_INVALID -> messages.text("share.check.issue.preflight.palette_color");
        };
    }
}
