package com.openggf.editor.share;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.editor.project.EditorCampaign;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorCampaignResources;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.ModKeySyntax;
import com.openggf.i18n.LocaleView;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.serialization.EngineMappers;
import com.openggf.tools.modsdk.ModJarValidator;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One-step level and campaign sharing: runs {@link LevelShareCheck}, renders a cover picture,
 * writes one data-only mod JAR with credits, engine version and optional remix project, installs
 * locally to the mods folder without clobbering another creator's mod, reveals the output file,
 * and reopens remixable shared JARs.
 */
public final class LevelShareService {
    private static final Logger LOG = Logger.getLogger(LevelShareService.class.getName());
    public static final String COVER_ENTRY = "cover.png";
    public static final String CREDITS_ENTRY = "CREDITS.txt";
    public static final String SHARE_INFO_ENTRY = "share-info.json";
    public static final String REMIX_PROJECT_ENTRY = "remix/project.ogfproject";
    public static final String REMIX_PREFIX = "remix/";
    /** What a project can refer to. Anything else in a stranger's file stays in it. */
    private static final java.util.regex.Pattern REMIX_FILE = java.util.regex.Pattern.compile("\\.(ogfproject|stageplay|ggfs|png|wav|ogg)$",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final String DEFAULT_VERSION = "1.0.0";
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");
    private static final ObjectMapper JSON = strictMapper();

    /** Typed exception thrown when installing a shared JAR would overwrite a different creator's mod. */
    public static final class InstallConflictException extends IOException implements ShareUserMessages.LocalizableFailure {
        private final Path existingJar;
        private final String existingTitle;
        private final String existingAuthor;
        private final boolean replaceable;

        public InstallConflictException(Path existingJar, String existingTitle, String existingAuthor, boolean replaceable) {
            super(UiMessages.text("share.error.install_conflict", Map.of(
                    "existingTitle", existingTitle,
                    "existingAuthor", existingAuthor)));
            this.existingJar = existingJar;
            this.existingTitle = existingTitle;
            this.existingAuthor = existingAuthor;
            this.replaceable = replaceable;
        }

        public Path existingJar() { return existingJar; }
        public String existingTitle() { return existingTitle; }
        public String existingAuthor() { return existingAuthor; }
        /** Whether it is a shared level, which another may take the place of; a mod is not. */
        public boolean replaceable() { return replaceable; }

        @Override
        public String userMessage(LocaleView messages) {
            return messages.text("share.error.install_conflict", Map.of(
                    "existingTitle", existingTitle,
                    "existingAuthor", existingAuthor));
        }
    }

    /** Typed exception thrown when remixing is disallowed or unavailable on a shared file. */
    public static final class RemixRefusedException extends IOException implements ShareUserMessages.LocalizableFailure {
        private final boolean disallowedByAuthor;
        private final String title;

        public RemixRefusedException(boolean disallowedByAuthor, String message) {
            this(disallowedByAuthor, "", message);
        }

        public RemixRefusedException(boolean disallowedByAuthor, String title, String message) {
            super(message);
            this.disallowedByAuthor = disallowedByAuthor;
            this.title = title == null ? "" : title;
        }

        public boolean disallowedByAuthor() { return disallowedByAuthor; }
        public String title() { return title; }

        @Override
        public String userMessage(LocaleView messages) {
            return disallowedByAuthor
                    ? messages.text("share.error.remix_disallowed", Map.of("title", title))
                    : messages.text("share.error.remix_missing");
        }
    }

    public record ShareRequest(
            String title,
            String author,
            String description,
            boolean allowRemix,
            Path outputJar,
            ModInputLimits limits,
            PixelImage coverOverride) {
        public ShareRequest(String title, String author, String description, boolean allowRemix, Path outputJar) {
            this(title, author, description, allowRemix, outputJar, ModInputLimits.production(), null);
        }

        public ShareRequest(String title, String author, String description, boolean allowRemix,
                            Path outputJar, ModInputLimits limits) {
            this(title, author, description, allowRemix, outputJar, limits, null);
        }

        public ShareRequest(String title, String author, String description, boolean allowRemix,
                            Path outputJar, PixelImage coverOverride) {
            this(title, author, description, allowRemix, outputJar, ModInputLimits.production(), coverOverride);
        }

        public ShareRequest {
            title = requireLine(title, 128, UiMessages.text("share.error.title_required"));
            author = requireLine(author, 128, UiMessages.text("share.error.author_required"));
            description = optionalLine(description, 240, title);
            Objects.requireNonNull(outputJar, "outputJar");
            limits = limits == null ? ModInputLimits.production() : limits;
        }
    }

    public record ShareInfo(
            int formatVersion,
            String modId,
            String title,
            String author,
            String description,
            GameId game,
            String engineVersion,
            String engineApiVersion,
            String coverEntry,
            boolean remixAllowed,
            String remixProjectEntry,
            List<String> levels) {
        public ShareInfo {
            levels = List.copyOf(Objects.requireNonNull(levels, "levels"));
        }
    }

    public record ShareResult(
            Path outputJar,
            ShareInfo info,
            int levelCount,
            int customTrackCount,
            int artOverrideCount,
            long jarBytes,
            LevelShareCheck.Report checkReport,
            PixelImage coverImage,
            String localKey) {
        public ShareResult(Path outputJar, ShareInfo info, int levelCount, int customTrackCount,
                           int artOverrideCount, long jarBytes, LevelShareCheck.Report checkReport) {
            this(outputJar, info, levelCount, customTrackCount, artOverrideCount, jarBytes, checkReport, null,
                    sanitiseLocalKey(info.title(), info.author()));
        }

        public ShareResult(Path outputJar, ShareInfo info, int levelCount, int customTrackCount,
                           int artOverrideCount, long jarBytes, LevelShareCheck.Report checkReport,
                           PixelImage coverImage) {
            this(outputJar, info, levelCount, customTrackCount, artOverrideCount, jarBytes, checkReport, coverImage,
                    sanitiseLocalKey(info.title(), info.author()));
        }
    }

    public record InstallResult(Path installedJar, String modId, boolean enabled) { }

    public record RemixResult(EditorProjectDocument document, ShareInfo info, Path extractedMediaRoot) {
        /** Removes the unpacked files again when the project couldn't be opened. */
        public void discard() { deleteTreeQuietly(extractedMediaRoot); }
    }

    private final EditorCampaignExportService exporter = new EditorCampaignExportService();
    private final EditorProjectStore projectStore = new EditorProjectStore();

    /** Shares one open project (saved or unsaved) as a single playable data-only mod JAR. */
    public ShareResult shareLevel(EditorProjectDocument document, ShareRequest request, GameModule host)
            throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(host, "host");
        Path assetRoot = document.assetDirectory();
        LevelShareCheck.Report report = LevelShareCheck.check(document, assetRoot, host, request.limits());
        if (!report.canShare()) {
            LevelShareCheck.Issue first = report.errors().getFirst();
            throw new ShareUserMessages.UserFacingIOException(first.summary() + " " + first.nextStep());
        }
        return packageProjects(List.of(new EditorCampaignExportService.StagedProject(document, assetRoot)),
                request, host, report);
    }

    /** Shares several saved projects in chosen order as one playable campaign mod JAR. */
    public ShareResult shareBundle(List<Path> orderedProjects, ShareRequest request, GameModule host)
            throws IOException {
        Objects.requireNonNull(orderedProjects, "orderedProjects");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(host, "host");
        if (orderedProjects.isEmpty()) {
            throw new IOException("Add at least one saved level to share a campaign bundle.");
        }
        List<EditorCampaignExportService.StagedProject> staged = new ArrayList<>(orderedProjects.size());
        List<EditorProjectDocument> documents = new ArrayList<>(orderedProjects.size());
        List<LevelShareCheck.Issue> allIssues = new ArrayList<>();
        for (Path projectPath : orderedProjects) {
            if (Files.isSymbolicLink(projectPath) || !Files.isRegularFile(projectPath, LinkOption.NOFOLLOW_LINKS)) {
                allIssues.add(LevelShareCheck.unreadableBundleProject(
                        projectPath.getFileName() == null ? projectPath.toString() : projectPath.getFileName().toString(),
                        "not a regular file"));
                continue;
            }
            EditorProjectDocument doc = projectStore.open(projectPath);
            Path root = doc.path().getParent();
            LevelShareCheck.Report report = LevelShareCheck.check(doc, root, host, request.limits());
            for (LevelShareCheck.Issue issue : report.issues()) {
                allIssues.add(LevelShareCheck.forBundleLevel(doc.metadata().name(), issue));
            }
            documents.add(doc);
            staged.add(new EditorCampaignExportService.StagedProject(doc, root));
        }
        LevelShareCheck.Report combined = LevelShareCheck.bundleReport(documents, allIssues);
        if (!combined.canShare()) {
            LevelShareCheck.Issue first = combined.errors().getFirst();
            throw new ShareUserMessages.UserFacingIOException(first.summary() + " " + first.nextStep());
        }
        return packageProjects(staged, request, host, combined);
    }

    private ShareResult packageProjects(List<EditorCampaignExportService.StagedProject> staged,
                                        ShareRequest request, GameModule host,
                                        LevelShareCheck.Report report) throws IOException {
        String modId = sanitiseModId(request.title(), request.author());
        String localKey = sanitiseLocalKey(request.title(), request.author());
        List<String> levelTitles = staged.stream().map(s -> s.document().metadata().name()).toList();
        String engineVersion = readEngineVersion();
        String apiVersion = ModApiVersion.CURRENT.toString();

        EditorProjectDocument firstDoc = staged.getFirst().document();
        PixelImage coverImage = request.coverOverride() != null
                ? request.coverOverride()
                : LevelCoverGenerator.render(firstDoc.level(), firstDoc.metadata().startX(),
                        firstDoc.metadata().startY(), host);
        byte[] coverPng = PngCodec.encode(coverImage);

        ShareInfo info = new ShareInfo(1, modId, request.title(), request.author(), request.description(),
                host.getGameId(), engineVersion, apiVersion, COVER_ENTRY,
                request.allowRemix(), request.allowRemix() ? REMIX_PROJECT_ENTRY : null, levelTitles);

        Map<String, byte[]> extras = new LinkedHashMap<>();
        extras.put(COVER_ENTRY, coverPng);
        extras.put(CREDITS_ENTRY, buildCreditsText(info).getBytes(StandardCharsets.UTF_8));
        extras.put(SHARE_INFO_ENTRY, encodeShareInfo(info));

        if (request.allowRemix()) {
            attachRemixEntries(staged, extras, request.limits());
        }

        Path outputJar = sanitiseOutputJar(request.outputJar());
        var campaignRequest = new EditorCampaignExportService.Request(
                outputJar, modId, request.title(), DEFAULT_VERSION, request.author(), localKey);
        var options = new EditorCampaignExportService.ExportOptions(
                request.description(), extras, true, request.limits());
        EditorCampaignExportService.Result exported = exporter.exportDocuments(staged, campaignRequest, host, options);
        return new ShareResult(exported.outputJar(), info, exported.levels(),
                exported.customTracks(), exported.artOverrides(), exported.jarBytes(), report, coverImage, localKey);
    }

    /**
     * Embeds editable project copies and every attached media asset under {@code remix/}.
     * When two acts in different folders reference the same relative path (for example
     * {@code audio/theme.wav}) with different bytes, each distinct copy is stored under a unique
     * act-prefixed path and that act's remixed {@link EditorProjectMedia} is rewritten to match.
     */
    private void attachRemixEntries(List<EditorCampaignExportService.StagedProject> staged,
                                    Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        if (staged.size() == 1) {
            var only = staged.getFirst();
            EditorProjectDocument remixedDoc = stageRemixMediaAndRewrite(only.document(), only.assetRoot(),
                    1, extras, limits);
            extras.put(REMIX_PROJECT_ENTRY, projectStore.encode(remixedDoc));
            attachScenes(only, extras);
            return;
        }
        List<String> actFileNames = new ArrayList<>(staged.size());
        for (int i = 0; i < staged.size(); i++) {
            actFileNames.add(i == 0 ? "project.ogfproject" : "act-" + (i + 1) + ".ogfproject");
        }
        var campaign = new EditorCampaign(actFileNames);
        for (int i = 0; i < staged.size(); i++) {
            var item = staged.get(i);
            EditorProjectDocument doc = stageRemixMediaAndRewrite(item.document(), item.assetRoot(),
                    i + 1, extras, limits);
            if (i == 0) {
                doc = doc.duplicate(doc.metadata().withCampaign(campaign));
            }
            extras.put(REMIX_PREFIX + actFileNames.get(i), projectStore.encode(doc));
            attachScenes(item, extras);
        }
    }

    /** The scenes a level plays. Levels that disagree about a scene can't be packed together, which the export reports. */
    private static void attachScenes(EditorCampaignExportService.StagedProject staged, Map<String, byte[]> extras) throws IOException {
        List<String> scenes = staged.document().level().getObjects().stream()
                .map(object -> object.authoredProperties() instanceof AuthoredObjectProperties.StageplayTrigger trigger ? trigger.resource() : null)
                .filter(Objects::nonNull).distinct().toList();
        if (!scenes.isEmpty() && staged.assetRoot() != null)
            EditorCampaignResources.collect(staged.assetRoot(), scenes).forEach((path, bytes) -> extras.putIfAbsent(REMIX_PREFIX + path, bytes));
    }

    private static EditorProjectDocument stageRemixMediaAndRewrite(
            EditorProjectDocument document, Path assetRoot, int actNumber,
            Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        if (document.media().isEmpty() || assetRoot == null) {
            return document;
        }
        boolean rewritten = false;
        List<EditorProjectMedia.CustomTrack> updatedTracks = new ArrayList<>(document.media().tracks().size());
        for (var track : document.media().tracks()) {
            String placedRel = stageRemixAsset(assetRoot, track.assetPath(), actNumber, extras, limits);
            if (!placedRel.equals(track.assetPath())) {
                rewritten = true;
                updatedTracks.add(new EditorProjectMedia.CustomTrack(
                        track.localName(), placedRel, track.loop(), track.loopStartFrame(),
                        track.loopEndFrame(), track.gain(), track.tempoEffects(),
                        track.overrideStockMusicId(), track.displayName()));
            } else {
                updatedTracks.add(track);
            }
        }
        Map<String, String> updatedArt = new LinkedHashMap<>();
        for (Map.Entry<String, String> art : document.media().artOverrides().entrySet()) {
            String placedRel = stageRemixAsset(assetRoot, art.getValue(), actNumber, extras, limits);
            if (!placedRel.equals(art.getValue())) {
                rewritten = true;
            }
            updatedArt.put(art.getKey(), placedRel);
        }
        Map<String, String> updatedSounds = new LinkedHashMap<>();
        for (var clip : document.media().effectClips(actNumber)) {
            String placed = stageRemixAsset(assetRoot, clip.path(), actNumber, extras, limits);
            if (!placed.equals(clip.path())) rewritten = true;
            for (var target : clip.targets()) updatedSounds.put(target.cue(), placed);
        }
        if (!rewritten) {
            return document;
        }
        EditorProjectDocument copy = document.duplicate(document.metadata());
        copy.setMedia(new EditorProjectMedia(updatedTracks, updatedArt, updatedSounds));
        return copy;
    }

    private static String stageRemixAsset(Path assetRoot, String relativePath, int actNumber,
                                          Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        String normalized = ModAssetRoot.requireNormalizedEntry(relativePath);
        Path resolved = assetRoot.resolve(normalized).normalize();
        if (!resolved.startsWith(assetRoot) || Files.isSymbolicLink(resolved)
                || !Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            return normalized;
        }
        long size = Files.size(resolved);
        if (size > limits.maxAssetBytes()) {
            throw new IOException(EditorCampaignExportService.formatSizeExceeded(relativePath, size, limits.maxAssetBytes()));
        }
        byte[] bytes = EditorCampaignResources.read(assetRoot, normalized, limits.maxAssetBytes(), "media");

        String candidateRel = normalized;
        byte[] existing = extras.get(REMIX_PREFIX + candidateRel);
        if (existing != null) {
            if (Arrays.equals(existing, bytes)) {
                return candidateRel;
            }
            // Different content at the same relative path: keep both under an act-scoped subfolder.
            candidateRel = "act-" + actNumber + "/" + normalized;
            for (int n = 2; ; n++) {
                byte[] prior = extras.get(REMIX_PREFIX + candidateRel);
                if (prior == null) break;
                if (Arrays.equals(prior, bytes)) return candidateRel;
                candidateRel = "act-" + actNumber + "-" + n + "/" + normalized;
            }
        }
        extras.put(REMIX_PREFIX + candidateRel, bytes);
        return candidateRel;
    }

    /**
     * Installs a validated data-only shared mod JAR into {@code modsDirectory} and enables it in
     * {@code modstate.json}. Refuses with {@link InstallConflictException} if an existing mod at
     * that destination belongs to a different author or title.
     */
    public InstallResult installToMods(Path sharedJar, Path modsDirectory) throws IOException {
        return installToMods(sharedJar, modsDirectory, false);
    }

    /**
     * Installs a validated data-only shared mod JAR into {@code modsDirectory}.
     * When {@code allowReplaceDifferent} is false, never silently replaces an existing mod whose
     * title or author differs.
     */
    public InstallResult installToMods(Path sharedJar, Path modsDirectory, boolean allowReplaceDifferent)
            throws IOException {
        Path source = Objects.requireNonNull(sharedJar, "sharedJar").toAbsolutePath().normalize();
        Path mods = Objects.requireNonNull(modsDirectory, "modsDirectory").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(source) || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Shared mod file does not exist: " + source);
        }
        ModJarValidator.Report report = new ModJarValidator().validate(source);
        if (!report.valid()) {
            throw new IOException("Shared mod failed validation: " + report.findings().getFirst().message());
        }
        ModManifest manifest;
        Optional<ShareInfo> incomingInfo;
        try (PackedModAssetRoot assets = ModAssetRoot.jar(source.getParent(), source, ModInputLimits.production())) {
            if (assets.validatedEntryNames().stream().anyMatch(e -> e.endsWith(".class"))) {
                throw new IOException("Only data-only shared levels can be installed directly from the editor.");
            }
            manifest = new ModManifestParser(ModInputLimits.production())
                    .parse(assets.readBounded("META-INF/openggf-mod.yaml", ModInputLimits.production().maxMetadataBytes()));
            incomingInfo = inspectShareInfo(assets);
        } catch (ModManifestException invalid) {
            throw new IOException("Invalid mod manifest: " + invalid.getMessage(), invalid);
        }

        Files.createDirectories(mods);
        Path target = mods.resolve(manifest.id() + ".jar").normalize();
        if (!target.getParent().equals(mods)) {
            throw new IOException("Refusing unsafe mod destination: " + target);
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            if (!isReplaceableSharedEditorJar(target)) {
                checkExistingTargetConflict(target, manifest, incomingInfo.orElse(null));
                throw new InstallConflictException(target, target.getFileName().toString(), "?", false);
            }
            if (!allowReplaceDifferent) {
                checkExistingTargetConflict(target, manifest, incomingInfo.orElse(null));
            }
        }

        // Validate modstate.json BEFORE writing or replacing any JAR so a half-way failure leaves nothing behind.
        ModStateStore stateStore = new ModStateStore(mods);
        ModState current = loadStrictModState(stateStore);

        Path temp = Files.createTempFile(mods, ".share-install-", ".jar");
        Path backup = null;
        boolean targetReplaced = false;
        boolean committed = false;
        try {
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                backup = Files.createTempFile(mods, ".share-backup-", ".jar");
                Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            moveReplacing(temp, target);
            targetReplaced = true;

            // Enable this data-only mod in modstate.json without granting code trust.
            List<ModState.Entry> entries = new ArrayList<>(current.entries().size() + 1);
            int maxOrder = -1;
            boolean updated = false;
            for (ModState.Entry entry : current.entries()) {
                maxOrder = Math.max(maxOrder, entry.order());
                if (entry.id().equals(manifest.id())) {
                    entries.add(new ModState.Entry(manifest.id(), true, entry.order(), false, null));
                    updated = true;
                } else {
                    entries.add(entry);
                }
            }
            if (!updated) {
                entries.add(new ModState.Entry(manifest.id(), true, maxOrder + 1, false, null));
            }
            ModStateSaveResult saveResult = stateStore.save(new ModState(ModState.CURRENT_FORMAT_VERSION, entries));
            if (saveResult instanceof ModStateSaveResult.Failed failed) {
                throw new IOException("Installed " + target.getFileName()
                        + " but could not enable it in modstate.json: " + failed.message());
            }
            committed = true;
        } finally {
            if (!committed && targetReplaced) {
                try {
                    if (backup != null && Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) {
                        moveReplacing(backup, target);
                    } else {
                        Files.deleteIfExists(target);
                    }
                } catch (IOException rollbackFailure) {
                    LOG.log(Level.WARNING, "Failed to roll back mod install target: " + target, rollbackFailure);
                }
            }
            try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            if (backup != null) {
                try { Files.deleteIfExists(backup); } catch (IOException ignored) { }
            }
        }
        return new InstallResult(target, manifest.id(), true);
    }

    private static ModState loadStrictModState(ModStateStore stateStore) throws IOException {
        Path statePath = stateStore.statePath();
        if (Files.exists(statePath, LinkOption.NOFOLLOW_LINKS)
                && (Files.isSymbolicLink(statePath) || !Files.isRegularFile(statePath, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Cannot read modstate.json: expected a regular file");
        }
        var loaded = stateStore.load();
        if (loaded.message().isPresent()) {
            throw new IOException("Could not read modstate.json: " + loaded.message().get());
        }
        return loaded.state();
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void checkExistingTargetConflict(Path existingJar, ModManifest incomingManifest,
                                             ShareInfo incomingInfo) throws IOException {
        String incomingTitle = incomingInfo != null ? incomingInfo.title() : incomingManifest.name();
        String incomingAuthor = incomingInfo != null ? incomingInfo.author()
                : String.join(", ", incomingManifest.authors());
        String existingTitle = existingJar.getFileName().toString();
        String existingAuthor = "?";
        try (PackedModAssetRoot existingAssets = ModAssetRoot.jar(
                existingJar.getParent(), existingJar, ModInputLimits.production())) {
            Optional<ShareInfo> existingInfo = inspectShareInfo(existingAssets);
            if (existingInfo.isPresent()) {
                existingTitle = existingInfo.get().title();
                existingAuthor = existingInfo.get().author();
                if (existingTitle.equals(incomingTitle) && existingAuthor.equals(incomingAuthor)) {
                    return; // Re-sharing the same author's same level updates cleanly.
                }
            } else if (existingAssets.validatedEntryNames().contains("META-INF/openggf-mod.yaml")) {
                ModManifest existingManifest = new ModManifestParser(ModInputLimits.production())
                        .parse(existingAssets.readBounded("META-INF/openggf-mod.yaml",
                                ModInputLimits.production().maxMetadataBytes()));
                existingTitle = existingManifest.name();
                existingAuthor = String.join(", ", existingManifest.authors());
                if (existingTitle.equals(incomingTitle) && existingAuthor.equals(incomingAuthor)) {
                    return;
                }
            }
        } catch (IOException | ModManifestException unreadable) {
            LOG.log(Level.FINE, "Existing mod JAR could not be inspected; refusing silent overwrite", unreadable);
        }
        throw new InstallConflictException(existingJar, existingTitle, existingAuthor, isReplaceableSharedEditorJar(existingJar));
    }

    /**
     * Returns true only when {@code jarPath} is a validated data-only editor-shared JAR (no
     * {@code .class} entries, no code entrypoint, and a valid {@code share-info.json}).
     */
    public boolean isReplaceableSharedEditorJar(Path jarPath) {
        if (jarPath == null || Files.isSymbolicLink(jarPath) || !Files.isRegularFile(jarPath, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (PackedModAssetRoot assets = ModAssetRoot.jar(
                jarPath.toAbsolutePath().normalize().getParent(),
                jarPath.toAbsolutePath().normalize(),
                ModInputLimits.production())) {
            if (assets.validatedEntryNames().stream().anyMatch(e -> e.endsWith(".class"))) {
                return false;
            }
            if (!assets.validatedEntryNames().contains("META-INF/openggf-mod.yaml")) {
                return false;
            }
            ModManifest manifest = new ModManifestParser(ModInputLimits.production())
                    .parse(assets.readBounded("META-INF/openggf-mod.yaml",
                            ModInputLimits.production().maxMetadataBytes()));
            if (manifest.entrypoint() != null) {
                return false;
            }
            return inspectShareInfo(assets).isPresent();
        } catch (IOException | ModManifestException unreadable) {
            LOG.log(Level.FINE, "Existing mod JAR is not a replaceable editor level", unreadable);
            return false;
        }
    }

    /** Inspects {@code share-info.json} inside a JAR if present, rejecting traversal or hostile entries. */
    public Optional<ShareInfo> inspectShareInfo(Path jarPath) throws IOException {
        Path source = Objects.requireNonNull(jarPath, "jarPath").toAbsolutePath().normalize();
        try (PackedModAssetRoot assets = ModAssetRoot.jar(source.getParent(), source, ModInputLimits.production())) {
            return inspectShareInfo(assets);
        }
    }

    /** Inspects {@code share-info.json} from an already-validated {@link PackedModAssetRoot}. */
    public Optional<ShareInfo> inspectShareInfo(PackedModAssetRoot assets) throws IOException {
        Objects.requireNonNull(assets, "assets");
        return assets.validatedEntryNames().contains(SHARE_INFO_ENTRY) ? Optional.of(readShareInfo(assets)) : Optional.empty();
    }

    /** Reads the {@code share-info.json} that the package holds. */
    public ShareInfo readShareInfo(ModAssetRoot assets) throws IOException {
        return parseShareInfo(assets.readBounded(SHARE_INFO_ENTRY, ModInputLimits.production().maxMetadataBytes()));
    }

    /** Reads the {@code cover.png} that the package holds. */
    public PixelImage readCover(ModAssetRoot assets) throws IOException {
        byte[] bytes = assets.readBounded(COVER_ENTRY, SpritePictures.MAX_PNG_BYTES);
        SpritePictures.inspectHeader(bytes);
        return PngCodec.decode(bytes);
    }

    /**
     * Reopens a remixable shared mod JAR as an editable project.
     * Refuses clearly with {@link RemixRefusedException} when the author disabled remixing, and
     * validates all ZIP entries against path traversal and size limits before reading.
     */
    public RemixResult openRemix(Path jarPath, Path remixWorkspaceRoot) throws IOException {
        Path source = Objects.requireNonNull(jarPath, "jarPath").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(source) || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Shared level file must be a regular .jar file: " + source);
        }
        var limits = ModInputLimits.production();
        try (PackedModAssetRoot assets = ModAssetRoot.jar(source.getParent(), source, limits)) {
            return openRemix(assets, remixWorkspaceRoot);
        }
    }

    /** Reopens a remixable shared mod from an already-validated {@link PackedModAssetRoot}. */
    public RemixResult openRemix(PackedModAssetRoot assets, Path remixWorkspaceRoot) throws IOException {
        Objects.requireNonNull(assets, "assets");
        var limits = ModInputLimits.production();
        Optional<ShareInfo> maybeInfo = inspectShareInfo(assets);
        if (maybeInfo.isEmpty()) {
            throw new RemixRefusedException(false, UiMessages.text("share.error.remix_missing"));
        }
        ShareInfo info = maybeInfo.get();
        if (!info.remixAllowed() || info.remixProjectEntry() == null) {
            throw new RemixRefusedException(true, info.title(),
                    UiMessages.text("share.error.remix_disallowed", Map.of("title", info.title())));
        }
        String projectEntry = ModAssetRoot.requireNormalizedEntry(info.remixProjectEntry());
        if (!assets.validatedEntryNames().contains(projectEntry)) {
            throw new RemixRefusedException(false, UiMessages.text("share.error.remix_missing"));
        }
        byte[] projectBytes = assets.readBounded(projectEntry, limits.maxAssetBytes());
        EditorProjectDocument decoded = projectStore.decode(projectBytes);

        // If the package contains extra remix files (bundle acts or custom music/art), unpack them safely.
        List<String> remixEntries = assets.validatedEntryNames().stream()
                .filter(name -> name.startsWith(REMIX_PREFIX) && !name.equals(projectEntry))
                .toList();
        Path extractedRoot = null;
        if (!remixEntries.isEmpty() && remixWorkspaceRoot != null) {
            boolean opened = false;
            try {
                extractedRoot = extractRemixTree(assets, info.modId(), remixWorkspaceRoot, limits);
                Path projectPath = resolveExtractedProjectPath(extractedRoot, projectEntry, projectBytes);
                decoded = projectStore.open(projectPath);
                opened = true;
            } finally {
                if (!opened && extractedRoot != null) {
                    deleteTreeQuietly(extractedRoot);
                }
            }
        }
        return new RemixResult(decoded, info, extractedRoot);
    }

    private Path resolveExtractedProjectPath(Path extractedRoot, String projectEntry, byte[] projectBytes)
            throws IOException {
        if (projectEntry.startsWith(REMIX_PREFIX)) {
            String relative = projectEntry.substring(REMIX_PREFIX.length());
            String safeRel = ModAssetRoot.requireNormalizedEntry(relative);
            Path resolved = extractedRoot.resolve(safeRel).normalize();
            if (!resolved.startsWith(extractedRoot)) {
                throw new IOException("Unsafe remix project path: " + projectEntry);
            }
            return resolved;
        }
        Path fileName = Path.of(projectEntry).getFileName();
        String safeName = fileName == null ? "project.ogfproject" : ModAssetRoot.requireNormalizedEntry(fileName.toString());
        Path resolved = extractedRoot.resolve(safeName).normalize();
        if (!resolved.startsWith(extractedRoot)) {
            throw new IOException("Unsafe remix project path: " + projectEntry);
        }
        if (!Files.exists(resolved, LinkOption.NOFOLLOW_LINKS)) {
            Files.write(resolved, projectBytes, StandardOpenOption.CREATE_NEW);
        }
        return resolved;
    }

    private Path extractRemixTree(PackedModAssetRoot assets, String modId, Path workspaceRoot,
                                  ModInputLimits limits) throws IOException {
        Path base = workspaceRoot.toAbsolutePath().normalize();
        Files.createDirectories(base);
        Path targetDir = Files.createTempDirectory(base, asciiSlug(modId) + "-remix-");
        boolean succeeded = false;
        try {
            long total = 0L;
            for (String name : assets.validatedEntryNames()) {
                if (!name.startsWith(REMIX_PREFIX)) continue;
                String relative = name.substring(REMIX_PREFIX.length());
                if (relative.isEmpty() || !REMIX_FILE.matcher(relative).find()) continue;
                String safeRel = ModAssetRoot.requireNormalizedEntry(relative);
                Path dest = targetDir.resolve(safeRel).normalize();
                if (!dest.startsWith(targetDir)) {
                    throw new IOException("Unsafe remix entry path: " + name);
                }
                byte[] bytes = assets.readBounded(name, limits.maxAssetBytes());
                total += bytes.length;
                if (total > limits.maxModValidationBytes()) {
                    throw new IOException(EditorCampaignExportService.formatSizeExceeded(
                            UiMessages.text("share.error.exported_package"), total, limits.maxModValidationBytes()));
                }
                Files.createDirectories(dest.getParent());
                Files.write(dest, bytes, StandardOpenOption.CREATE_NEW);
            }
            succeeded = true;
            return targetDir;
        } finally {
            if (!succeeded) {
                deleteTreeQuietly(targetDir);
            }
        }
    }

    private static void deleteTreeQuietly(Path root) {
        if (root == null || !Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        try (var stream = Files.walk(root)) {
            List<Path> paths = stream.sorted(java.util.Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        } catch (IOException cleanupFailure) {
            LOG.log(Level.FINE, "Could not clean up partial remix folder: " + root, cleanupFailure);
        }
    }

    /** Returns true if the current platform can open a file manager to reveal a shared file. */
    public static boolean canShowFile() {
        if ("true".equalsIgnoreCase(System.getProperty("java.awt.headless"))) {
            return false;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") || os.contains("win")) {
            return true;
        }
        if (os.contains("nux") || os.contains("nix")) {
            String display = System.getenv("DISPLAY");
            String wayland = System.getenv("WAYLAND_DISPLAY");
            return (display != null && !display.isBlank()) || (wayland != null && !wayland.isBlank());
        }
        return false;
    }

    /** Reveals the shared file in the OS file manager where supported; returns false if unavailable. */
    public static boolean showFile(Path file) {
        if (file == null || !canShowFile()) return false;
        Path normalized = file.toAbsolutePath().normalize();
        if (!Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) return false;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command;
        if (os.contains("mac")) {
            command = List.of("open", "-R", normalized.toString());
        } else if (os.contains("win")) {
            command = List.of("explorer.exe", "/select," + normalized);
        } else {
            Path folder = Files.isDirectory(normalized) ? normalized : normalized.getParent();
            if (folder == null) return false;
            command = List.of("xdg-open", folder.toString());
        }
        try {
            new ProcessBuilder(command).start();
            return true;
        } catch (IOException launchFailed) {
            LOG.log(Level.FINE, "Could not reveal shared file " + normalized, launchFailed);
            return false;
        }
    }

    /**
     * Builds a stable, non-colliding manifest mod id from title and author:
     * {@code level-<ascii-slug>-<hash8>} when the title has ASCII letters/digits, or
     * {@code level-<hash8>} for non-Latin titles (Japanese, Arabic, Russian, Thai, etc.).
     * Two authors sharing the same title always receive distinct stable ids.
     */
    public static String sanitiseModId(String title, String author) {
        String safeTitle = title == null ? "" : title.strip();
        String safeAuthor = author == null ? "" : author.strip();
        String hash = shortHash(safeTitle + "\n" + safeAuthor);
        String slug = asciiSlug(safeTitle);
        if (slug.equals("openggf") || WINDOWS_RESERVED.contains(slug)) {
            slug = "";
        }
        String candidate;
        if (slug.isEmpty()) {
            candidate = "level-" + hash;
        } else {
            int maxSlug = 64 - "level-".length() - 1 - hash.length();
            if (slug.length() > maxSlug) {
                slug = slug.substring(0, maxSlug).replaceAll("-+$", "");
            }
            candidate = slug.isEmpty() ? "level-" + hash : "level-" + slug + "-" + hash;
        }
        return ModKeySyntax.requireManifestId(candidate);
    }

    /** Builds a valid local key for {@code campaign.json}. */
    public static String sanitiseLocalKey(String title) {
        return sanitiseLocalKey(title, "");
    }

    /** Builds a valid, non-colliding local key for {@code campaign.json}. */
    public static String sanitiseLocalKey(String title, String author) {
        String slug = asciiSlug(title);
        if (slug.isEmpty()) {
            slug = "level-" + shortHash((title == null ? "" : title.strip()) + "\n" + (author == null ? "" : author.strip()));
        }
        if (slug.length() > 48) {
            slug = slug.substring(0, 48).replaceAll("-+$", "");
        }
        return ModKeySyntax.requireLocalName(slug.isEmpty() ? "level" : slug);
    }

    /**
     * Sanitises a file name stem while keeping letters and digits of any Unicode script
     * (Japanese, Arabic, Cyrillic, Thai, Latin, etc.), stripping path separators, Windows-forbidden
     * punctuation, control characters, trailing dots/spaces, and Windows device names.
     */
    public static String sanitiseFileName(String text) {
        if (text == null) return "shared-level";
        StringBuilder out = new StringBuilder();
        boolean lastDash = true;
        int codePoints = 0;
        for (int i = 0; i < text.length() && codePoints < 64; ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || isForbiddenFileChar(cp)) {
                if (!lastDash && out.length() > 0) {
                    out.append('-');
                    lastDash = true;
                    codePoints++;
                }
                continue;
            }
            // Vowel signs and other marks are part of the word in Hindi, Thai, Bengali and Arabic.
            if (Character.isLetterOrDigit(cp) || out.length() > 0 && !lastDash && isMark(cp)) {
                out.appendCodePoint(cp);
                lastDash = false;
                codePoints++;
            } else if (cp == '_' || cp == '-' || Character.isWhitespace(cp)) {
                if (!lastDash && out.length() > 0) {
                    out.append('-');
                    lastDash = true;
                    codePoints++;
                }
            }
        }
        String stem = out.toString().replaceAll("^[.-]+|[.-]+$", "");
        if (stem.isEmpty() || WINDOWS_RESERVED.contains(stem.toLowerCase(Locale.ROOT))) {
            return stem.isEmpty() ? "shared-level" : "shared-" + stem;
        }
        return stem;
    }

    private static boolean isMark(int cp) {
        return switch (Character.getType(cp)) {
            case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true;
            default -> false;
        };
    }

    private static boolean isForbiddenFileChar(int cp) {
        return cp == '/' || cp == '\\' || cp == ':' || cp == '*' || cp == '?'
                || cp == '"' || cp == '<' || cp == '>' || cp == '|' || cp == '\0';
    }

    private static Path sanitiseOutputJar(Path outputJar) throws IOException {
        Path normalized = outputJar.toAbsolutePath().normalize();
        Path fileName = normalized.getFileName();
        if (fileName == null) {
            throw new IOException("Choose an output .jar filename");
        }
        String rawName = fileName.toString();
        if (!rawName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            rawName = rawName + ".jar";
        }
        String stem = rawName.substring(0, rawName.length() - 4);
        // Dots inside a chosen name are the player's own, as in "my.level.v2".
        String cleanStem = java.util.Arrays.stream(stem.split("\\.+")).filter(part -> !part.isBlank()).map(LevelShareService::sanitiseFileName)
                .collect(java.util.stream.Collectors.joining("."));
        if (cleanStem.isEmpty()) cleanStem = sanitiseFileName(stem);
        return normalized.resolveSibling(cleanStem + ".jar");
    }

    private static String asciiSlug(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    private static String shortHash(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexBytes.format(digest).substring(0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String requireLine(String value, int maxCodePoints, String missingMessage) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(missingMessage);
        }
        String trimmed = value.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > maxCodePoints
                || trimmed.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(missingMessage);
        }
        return trimmed;
    }

    private static String optionalLine(String value, int maxCodePoints, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > maxCodePoints
                || trimmed.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(UiMessages.text("share.error.summary_length", Map.of("limit", maxCodePoints)));
        }
        return trimmed;
    }

    private static String buildCreditsText(ShareInfo info) {
        StringBuilder out = new StringBuilder();
        out.append(info.title()).append('\n');
        out.append(UiMessages.text("share.credits.author", Map.of("author", info.author()))).append('\n');
        if (!info.description().equals(info.title())) {
            out.append(info.description()).append('\n');
        }
        out.append(UiMessages.text("share.credits.game",
                Map.of("game", LevelShareCheck.localizedGameName(info.game())))).append('\n');
        out.append(UiMessages.text("share.credits.engine", Map.of("version", info.engineVersion()))).append('\n');
        out.append(UiMessages.text("share.credits.remix", Map.of("status",
                info.remixAllowed()
                        ? UiMessages.text("share.result.remix_allowed")
                        : UiMessages.text("share.result.remix_locked")))).append('\n');
        out.append(UiMessages.text("share.credits.levels")).append('\n');
        for (int i = 0; i < info.levels().size(); i++) {
            out.append("  ").append(i + 1).append(". ").append(info.levels().get(i)).append('\n');
        }
        return out.toString();
    }

    private static String readEngineVersion() {
        String releaseName = System.getProperty("openggf.releaseName");
        if (releaseName != null && !releaseName.isBlank()) {
            return releaseName.strip();
        }
        try (InputStream stream = LevelShareService.class.getResourceAsStream("/version.properties")) {
            if (stream != null) {
                Properties props = new Properties();
                props.load(stream);
                for (String key : List.of("app.baseVersion", "app.version")) {
                    String value = props.getProperty(key);
                    if (value != null && !value.isBlank() && !(value.startsWith("${") && value.endsWith("}"))) {
                        return value.strip();
                    }
                }
            }
        } catch (IOException unreadable) {
            LOG.log(Level.FINE, "Could not read /version.properties", unreadable);
        }
        return ModApiVersion.CURRENT.toString();
    }

    private static byte[] encodeShareInfo(ShareInfo info) throws IOException {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("formatVersion", info.formatVersion());
        root.put("modId", info.modId());
        root.put("title", info.title());
        root.put("author", info.author());
        root.put("description", info.description());
        root.put("game", info.game().code());
        root.put("engineVersion", info.engineVersion());
        root.put("engineApiVersion", info.engineApiVersion());
        root.put("cover", info.coverEntry());
        root.put("remixAllowed", info.remixAllowed());
        if (info.remixProjectEntry() != null) {
            root.put("remixProject", info.remixProjectEntry());
        } else {
            root.putNull("remixProject");
        }
        ArrayNode levels = root.putArray("levels");
        for (String level : info.levels()) {
            levels.add(level);
        }
        return JSON.writeValueAsBytes(root);
    }

    private static ShareInfo parseShareInfo(byte[] bytes) throws IOException {
        try (JsonParser parser = JSON.createParser(bytes)) {
            JsonNode root = JSON.readTree(parser);
            if (root == null || !root.isObject() || parser.nextToken() != null) {
                throw new IOException("share-info.json must be a single JSON object");
            }
            Set<String> expected = Set.of("formatVersion", "modId", "title", "author", "description",
                    "game", "engineVersion", "engineApiVersion", "cover", "remixAllowed", "remixProject", "levels");
            if (root.size() != expected.size()) {
                throw new IOException("share-info.json has unexpected fields");
            }
            for (String field : expected) {
                if (!root.has(field)) throw new IOException("Missing share-info.json field: " + field);
            }
            int version = root.get("formatVersion").asInt(-1);
            if (version != 1) throw new IOException("Unsupported share-info.json version: " + version);
            boolean remixAllowed = root.get("remixAllowed").isBoolean() && root.get("remixAllowed").booleanValue();
            JsonNode remixNode = root.get("remixProject");
            String remixEntry = remixNode.isNull() ? null : requireText(remixNode, "remixProject");
            if (remixEntry != null) ModAssetRoot.requireNormalizedEntry(remixEntry);
            JsonNode levelsNode = root.get("levels");
            if (!levelsNode.isArray() || levelsNode.isEmpty() || levelsNode.size() > 256) {
                throw new IOException("share-info.json levels must be a bounded list");
            }
            List<String> levels = new ArrayList<>(levelsNode.size());
            for (JsonNode item : levelsNode) {
                levels.add(requireText(item, "level"));
            }
            return new ShareInfo(version,
                    ModKeySyntax.requireManifestId(requireText(root.get("modId"), "modId")),
                    requireText(root.get("title"), "title"),
                    requireText(root.get("author"), "author"),
                    requireText(root.get("description"), "description"),
                    GameId.fromCode(requireText(root.get("game"), "game")),
                    requireText(root.get("engineVersion"), "engineVersion"),
                    requireText(root.get("engineApiVersion"), "engineApiVersion"),
                    ModAssetRoot.requireNormalizedEntry(requireText(root.get("cover"), "cover")),
                    remixAllowed, remixEntry, levels);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid share-info.json: " + invalid.getMessage(), invalid);
        }
    }

    private static String requireText(JsonNode node, String field) throws IOException {
        if (node == null || !node.isTextual() || node.textValue().isBlank()) {
            throw new IOException("share-info.json " + field + " must be nonblank text");
        }
        return node.textValue();
    }

    private static ObjectMapper strictMapper() {
        StreamReadConstraints limits = StreamReadConstraints.builder()
                .maxDocumentLength(1 << 20)
                .maxNestingDepth(8)
                .maxTokenCount(4096)
                .maxStringLength(1024)
                .maxNameLength(64)
                .build();
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(limits)
                .build();
        return EngineMappers.json(factory);
    }
}
