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
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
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
import java.util.ArrayList;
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
 * locally to the mods folder, reveals the output file, and reopens remixable shared JARs.
 */
public final class LevelShareService {
    private static final Logger LOG = Logger.getLogger(LevelShareService.class.getName());
    public static final String COVER_ENTRY = "cover.png";
    public static final String CREDITS_ENTRY = "CREDITS.txt";
    public static final String SHARE_INFO_ENTRY = "share-info.json";
    public static final String REMIX_PROJECT_ENTRY = "remix/project.ogfproject";
    public static final String REMIX_PREFIX = "remix/";
    private static final String DEFAULT_VERSION = "1.0.0";
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");
    private static final ObjectMapper JSON = strictMapper();

    public record ShareRequest(
            String title,
            String author,
            String description,
            boolean allowRemix,
            Path outputJar,
            ModInputLimits limits) {
        public ShareRequest(String title, String author, String description, boolean allowRemix, Path outputJar) {
            this(title, author, description, allowRemix, outputJar, ModInputLimits.production());
        }

        public ShareRequest {
            title = requireLine(title, 128, "Title");
            author = requireLine(author, 128, "Author");
            description = requireLine(description, 240, "Description");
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
            LevelShareCheck.Report checkReport) { }

    public record InstallResult(Path installedJar, String modId, boolean enabled) { }

    public record RemixResult(EditorProjectDocument document, ShareInfo info, Path extractedMediaRoot) { }

    private final EditorCampaignExportService exporter = new EditorCampaignExportService();
    private final EditorProjectStore projectStore = new EditorProjectStore();

    /** Shares one open project (saved or unsaved) as a single playable data-only mod JAR. */
    public ShareResult shareLevel(EditorProjectDocument document, ShareRequest request, GameModule host)
            throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(host, "host");
        Path assetRoot = document.path() == null ? null : document.path().getParent();
        LevelShareCheck.Report report = LevelShareCheck.check(document, assetRoot, host, request.limits());
        if (!report.canShare()) {
            LevelShareCheck.Issue first = report.errors().getFirst();
            throw new IOException(first.summary() + " " + first.nextStep());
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
        List<LevelShareCheck.Issue> allIssues = new ArrayList<>();
        for (Path projectPath : orderedProjects) {
            if (Files.isSymbolicLink(projectPath) || !Files.isRegularFile(projectPath, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Bundle level must be a regular saved .ogfproject file: " + projectPath);
            }
            EditorProjectDocument doc = projectStore.open(projectPath);
            Path root = doc.path().getParent();
            LevelShareCheck.Report report = LevelShareCheck.check(doc, root, host, request.limits());
            for (LevelShareCheck.Issue issue : report.issues()) {
                allIssues.add(new LevelShareCheck.Issue(issue.severity(),
                        doc.metadata().name() + ": " + issue.summary(), issue.nextStep()));
            }
            staged.add(new EditorCampaignExportService.StagedProject(doc, root));
        }
        LevelShareCheck.Report combined = new LevelShareCheck.Report(allIssues);
        if (!combined.canShare()) {
            LevelShareCheck.Issue first = combined.errors().getFirst();
            throw new IOException(first.summary() + " " + first.nextStep());
        }
        return packageProjects(staged, request, host, combined);
    }

    private ShareResult packageProjects(List<EditorCampaignExportService.StagedProject> staged,
                                        ShareRequest request, GameModule host,
                                        LevelShareCheck.Report report) throws IOException {
        String modId = sanitiseModId(request.title(), request.author());
        String localKey = sanitiseLocalKey(request.title());
        List<String> levelTitles = staged.stream().map(s -> s.document().metadata().name()).toList();
        String engineVersion = readEngineVersion();
        String apiVersion = ModApiVersion.CURRENT.toString();

        EditorProjectDocument firstDoc = staged.getFirst().document();
        byte[] coverPng = LevelCoverGenerator.renderPng(
                firstDoc.level(), firstDoc.metadata().startX(), firstDoc.metadata().startY());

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
                exported.customTracks(), exported.artOverrides(), exported.jarBytes(), report);
    }

    private void attachRemixEntries(List<EditorCampaignExportService.StagedProject> staged,
                                    Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        if (staged.size() == 1) {
            var only = staged.getFirst();
            extras.put(REMIX_PROJECT_ENTRY, projectStore.encode(only.document()));
            copyRemixMedia(only.document(), only.assetRoot(), REMIX_PREFIX, extras, limits);
            return;
        }
        // Multi-act bundle: store each act under remix/act-N.ogfproject and point remix/project.ogfproject
        // (Act 1 with updated relative campaign links) at all acts so opening the remix preserves the bundle.
        List<String> actFileNames = new ArrayList<>(staged.size());
        for (int i = 0; i < staged.size(); i++) {
            actFileNames.add(i == 0 ? "project.ogfproject" : "act-" + (i + 1) + ".ogfproject");
        }
        var campaign = new com.openggf.editor.project.EditorCampaign(actFileNames);
        for (int i = 0; i < staged.size(); i++) {
            var item = staged.get(i);
            EditorProjectDocument doc = item.document();
            if (i == 0) {
                doc = doc.duplicate(doc.metadata().withCampaign(campaign));
            }
            extras.put(REMIX_PREFIX + actFileNames.get(i), projectStore.encode(doc));
            copyRemixMedia(item.document(), item.assetRoot(), REMIX_PREFIX, extras, limits);
        }
    }

    private static void copyRemixMedia(EditorProjectDocument document, Path assetRoot, String prefix,
                                       Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        if (document.media().isEmpty() || assetRoot == null) return;
        for (var track : document.media().tracks()) {
            stageRemixAsset(assetRoot, track.assetPath(), prefix, extras, limits);
        }
        for (String artPath : document.media().artOverrides().values()) {
            stageRemixAsset(assetRoot, artPath, prefix, extras, limits);
        }
    }

    private static void stageRemixAsset(Path assetRoot, String relativePath, String prefix,
                                        Map<String, byte[]> extras, ModInputLimits limits) throws IOException {
        String normalized = ModAssetRoot.requireNormalizedEntry(relativePath);
        String entry = prefix + normalized;
        if (extras.containsKey(entry)) return;
        Path resolved = assetRoot.resolve(normalized).normalize();
        if (!resolved.startsWith(assetRoot) || Files.isSymbolicLink(resolved)
                || !Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        long size = Files.size(resolved);
        if (size > limits.maxAssetBytes()) {
            throw new IOException(EditorCampaignExportService.formatSizeExceeded(relativePath, size, limits.maxAssetBytes()));
        }
        extras.put(entry, Files.readAllBytes(resolved));
    }

    /**
     * Installs a validated data-only shared mod JAR into {@code modsDirectory} and enables it in
     * {@code modstate.json} so the player can play it immediately from the normal menu.
     */
    public InstallResult installToMods(Path sharedJar, Path modsDirectory) throws IOException {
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
        try (PackedModAssetRoot assets = ModAssetRoot.jar(source.getParent(), source, ModInputLimits.production())) {
            if (assets.validatedEntryNames().stream().anyMatch(e -> e.endsWith(".class"))) {
                throw new IOException("Only data-only shared levels can be installed directly from the editor.");
            }
            manifest = new ModManifestParser(ModInputLimits.production())
                    .parse(assets.readBounded("META-INF/openggf-mod.yaml", ModInputLimits.production().maxMetadataBytes()));
        } catch (ModManifestException invalid) {
            throw new IOException("Invalid mod manifest: " + invalid.getMessage(), invalid);
        }

        Files.createDirectories(mods);
        Path target = mods.resolve(manifest.id() + ".jar").normalize();
        if (!target.getParent().equals(mods)) {
            throw new IOException("Refusing unsafe mod destination: " + target);
        }
        Path temp = Files.createTempFile(mods, ".share-install-", ".jar");
        boolean installed = false;
        try {
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            installed = true;
        } finally {
            if (!installed) {
                Files.deleteIfExists(temp);
            }
        }

        // Enable this data-only mod in modstate.json without granting code trust.
        ModStateStore stateStore = new ModStateStore(mods);
        ModState current = stateStore.load().state();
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
        return new InstallResult(target, manifest.id(), true);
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
        if (!assets.validatedEntryNames().contains(SHARE_INFO_ENTRY)) {
            return Optional.empty();
        }
        byte[] bytes = assets.readBounded(SHARE_INFO_ENTRY, ModInputLimits.production().maxMetadataBytes());
        return Optional.of(parseShareInfo(bytes));
    }

    /**
     * Reopens a remixable shared mod JAR as an editable project.
     * Refuses clearly when the author disabled remixing, and validates all ZIP entries against
     * path traversal and size limits before reading.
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
            throw new IOException("This mod does not include remix information.");
        }
        ShareInfo info = maybeInfo.get();
        if (!info.remixAllowed() || info.remixProjectEntry() == null) {
            throw new IOException("The author did not allow remixing '" + info.title() + "'.");
        }
        String projectEntry = ModAssetRoot.requireNormalizedEntry(info.remixProjectEntry());
        if (!assets.validatedEntryNames().contains(projectEntry)) {
            throw new IOException("Remix project file is missing from the shared package.");
        }
        byte[] projectBytes = assets.readBounded(projectEntry, limits.maxAssetBytes());
        EditorProjectDocument decoded = projectStore.decode(projectBytes);

        // If the package contains extra remix files (bundle acts or custom music/art), unpack them safely.
        List<String> remixEntries = assets.validatedEntryNames().stream()
                .filter(name -> name.startsWith(REMIX_PREFIX) && !name.equals(projectEntry))
                .toList();
        Path extractedRoot = null;
        if (!remixEntries.isEmpty() && remixWorkspaceRoot != null) {
            extractedRoot = extractRemixTree(assets, info.modId(), remixWorkspaceRoot, limits);
            decoded = projectStore.open(extractedRoot.resolve("project.ogfproject"));
        }
        return new RemixResult(decoded, info, extractedRoot);
    }

    private Path extractRemixTree(PackedModAssetRoot assets, String modId, Path workspaceRoot,
                                  ModInputLimits limits) throws IOException {
        Path base = workspaceRoot.toAbsolutePath().normalize();
        Files.createDirectories(base);
        Path targetDir = Files.createTempDirectory(base, sanitiseFileName(modId) + "-remix-");
        long total = 0L;
        for (String name : assets.validatedEntryNames()) {
            if (!name.startsWith(REMIX_PREFIX)) continue;
            String relative = name.substring(REMIX_PREFIX.length());
            if (relative.isEmpty()) continue;
            String safeRel = ModAssetRoot.requireNormalizedEntry(relative);
            Path dest = targetDir.resolve(safeRel).normalize();
            if (!dest.startsWith(targetDir)) {
                throw new IOException("Unsafe remix entry path: " + name);
            }
            byte[] bytes = assets.readBounded(name, limits.maxAssetBytes());
            total += bytes.length;
            if (total > limits.maxModValidationBytes()) {
                throw new IOException("Remix contents exceed the package size limit");
            }
            Files.createDirectories(dest.getParent());
            Files.write(dest, bytes, StandardOpenOption.CREATE_NEW);
        }
        return targetDir;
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

    /** Builds a valid, deterministic manifest mod id from a level title (and author fallback). */
    public static String sanitiseModId(String title, String author) {
        String base = slug(title);
        if (base.isEmpty()) base = slug(author);
        if (base.isEmpty()) base = "shared-level";
        if (base.equals("openggf") || WINDOWS_RESERVED.contains(base)) {
            base = "level-" + base;
        }
        if (!base.startsWith("level-") && base.length() <= 57) {
            base = "level-" + base;
        }
        if (base.length() > 64) {
            base = base.substring(0, 64).replaceAll("-+$", "");
        }
        return ModKeySyntax.requireManifestId(base.isEmpty() ? "level-shared" : base);
    }

    /** Builds a valid local key for {@code campaign.json}. */
    public static String sanitiseLocalKey(String title) {
        String s = slug(title);
        if (s.isEmpty()) s = "level";
        if (s.length() > 48) s = s.substring(0, 48).replaceAll("-+$", "");
        return ModKeySyntax.requireLocalName(s.isEmpty() ? "level" : s);
    }

    /** Sanitises a filename stem (no path separators, traversal, control chars, or Windows device names). */
    public static String sanitiseFileName(String text) {
        String s = slug(text);
        if (s.isEmpty() || WINDOWS_RESERVED.contains(s)) {
            s = "shared-" + (s.isEmpty() ? "level" : s);
        }
        return s.length() > 64 ? s.substring(0, 64).replaceAll("-+$", "") : s;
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
        String cleanStem = sanitiseFileName(stem);
        return normalized.resolveSibling(cleanStem + ".jar");
    }

    private static String slug(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    private static String requireLine(String value, int maxCodePoints, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String trimmed = value.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > maxCodePoints
                || trimmed.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(field + " must be one line of at most " + maxCodePoints + " characters");
        }
        return trimmed;
    }

    private static String buildCreditsText(ShareInfo info) {
        StringBuilder out = new StringBuilder();
        out.append("Title: ").append(info.title()).append('\n');
        out.append("Author: ").append(info.author()).append('\n');
        out.append("Description: ").append(info.description()).append('\n');
        out.append("Required Game: ").append(gameDisplayName(info.game()))
                .append(" (").append(info.game().code()).append(")\n");
        out.append("Made With: OpenGGF ").append(info.engineVersion())
                .append(" (Mod API ").append(info.engineApiVersion()).append(")\n");
        out.append("Remix: ").append(info.remixAllowed() ? "Allowed" : "Not allowed").append('\n');
        out.append("Levels:\n");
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

    private static String gameDisplayName(GameId game) {
        return switch (game.code()) {
            case "s1" -> "Sonic the Hedgehog";
            case "s2" -> "Sonic the Hedgehog 2";
            case "s3k" -> "Sonic 3 & Knuckles";
            case "scd" -> "Sonic CD";
            default -> "Standalone";
        };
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
