package com.openggf;

import com.openggf.platform.HexBytes;
import com.openggf.StockMusicDomains;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.NativeEditorProjectPackage;
import com.openggf.editor.share.LevelShareCheck;
import com.openggf.editor.share.LevelShareService;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.editor.share.SpriteFile;
import com.openggf.editor.share.SpritePictures;
import com.openggf.game.GameId;
import com.openggf.i18n.LocaleView;
import com.openggf.i18n.UiMessages;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.ModLimitExceededException;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.isolation.SharedLevelCard;
import com.openggf.isolation.SharedLevels;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.RepositoryScanFailure;
import com.openggf.mods.code.BakedLevelRef;
import com.openggf.mods.code.ModCampaignDefinition;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.mods.code.ModLevelDefinitionParser;
import com.openggf.mods.validation.ModValidationFinding;
import com.openggf.mods.validation.ModValidator;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.jar.Manifest;
import java.util.zip.ZipInputStream;

/**
 * Host composition between editor documents and bounded mod packages.
 * Inspection never defines creator classes or enables mods.
 */
public final class ContentImportService {
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger(ContentImportService.class.getName());
    public enum Kind { PROJECT, LEVEL, MOD, SPRITE, PICTURE, AUDIO }
    public enum SharedInstallStatus { NEW, SAME_BYTES, UPDATE_AVAILABLE, CONFLICT_NON_EDITOR }

    /** Typed import failure carrying both diagnostic details for logs and a localized user message. */
    public static final class ImportException extends IOException implements ShareUserMessages.LocalizableFailure {
        public enum Kind {
            WRONG_FILE, SYMLINK, DAMAGED_ARCHIVE, MISSING_MANIFEST, INVALID_MANIFEST,
            ALREADY_INSTALLED, MOD_LIMIT_REACHED, TOO_BIG, AUDIO_DAMAGED, AUDIO_TOO_BIG, ZIPPED_MOD, WITHDRAWN,
            GAME_DOWNLOAD
        }

        private final Kind kind;

        public ImportException(Kind kind, String technicalMessage) {
            super(technicalMessage);
            this.kind = Objects.requireNonNull(kind, "kind");
        }

        public ImportException(Kind kind, String technicalMessage, Throwable cause) {
            super(technicalMessage, cause);
            this.kind = Objects.requireNonNull(kind, "kind");
        }

        public Kind kind() { return kind; }

        @Override
        public String userMessage(LocaleView messages) {
            return switch (kind) {
                case WRONG_FILE -> messages.text("share.error.import_wrong_file");
                case SYMLINK -> messages.text("share.error.import_symlink");
                case DAMAGED_ARCHIVE -> messages.text("share.error.import_damaged_archive");
                case MISSING_MANIFEST -> messages.text("share.error.import_missing_manifest");
                case INVALID_MANIFEST -> messages.text("share.error.import_invalid_manifest");
                case ALREADY_INSTALLED -> messages.text("share.error.import_already_installed");
                case MOD_LIMIT_REACHED -> messages.text("share.error.import_mod_limit");
                case TOO_BIG -> messages.text("share.error.import_too_big");
                case AUDIO_DAMAGED -> messages.text("share.error.audio_damaged");
                case AUDIO_TOO_BIG -> messages.text("share.error.audio_too_big");
                case ZIPPED_MOD -> messages.text("share.error.import_zipped_mod");
                case WITHDRAWN -> messages.text("menu.isolated.rejected");
                case GAME_DOWNLOAD -> messages.text("import.ui.player_jar");
            };
        }
    }

    private final Path modRoot;
    private final Supplier<Set<String>> reservedModIds;
    private final ModInputLimits limits;
    /** Reads and keeps packages in the player's own build, where this process must not open them. Null elsewhere. */
    private final SharedLevels isolated;

    public ContentImportService(Path modRoot) {
        this(modRoot, Set.of());
    }

    public ContentImportService(Path modRoot, Set<String> reservedModIds) {
        this(modRoot, () -> reservedModIds, ModInputLimits.production());
    }

    public ContentImportService(Path modRoot, Supplier<Set<String>> reservedModIds) {
        this(modRoot, reservedModIds, ModInputLimits.production());
    }

    public ContentImportService(Path modRoot, Set<String> reservedModIds, ModInputLimits limits) {
        this(modRoot, () -> reservedModIds, limits);
    }

    public ContentImportService(Path modRoot, Supplier<Set<String>> reservedModIds, ModInputLimits limits) {
        this(modRoot, reservedModIds, limits, null);
    }

    public ContentImportService(Path modRoot, Supplier<Set<String>> reservedModIds, ModInputLimits limits,
                                SharedLevels isolated) {
        this.isolated = isolated;
        this.modRoot = Objects.requireNonNull(modRoot, "modRoot").toAbsolutePath().normalize();
        this.reservedModIds = Objects.requireNonNull(reservedModIds, "reservedModIds");
        this.limits = Objects.requireNonNull(limits, "limits");
    }

    /** Prepares owned content; callers close it after confirmation, cancellation, or failure. */
    public PreparedImport inspect(Path supplied) throws IOException {
        Path source = Objects.requireNonNull(supplied, "supplied").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(source)) throw new ImportException(ImportException.Kind.SYMLINK,
                "Drop a regular file or directory, not a symbolic link");
        if (Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.NoSuchFileException(source.toString());
        }
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            try (var assets = ModAssetRoot.directory(source.getParent(), source, limits, DirectoryAccess.DEVELOPMENT)) {
                if (Files.exists(source.resolve(NativeEditorProjectPackage.ENTRY), LinkOption.NOFOLLOW_LINKS)) {
                    if (Files.exists(source.resolve("level.json"), LinkOption.NOFOLLOW_LINKS))
                        throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE,
                                "Folder contains both a native project and an exported level");
                    return prepareNativeProject(source, assets);
                }
                return PreparedImport.level(source, ModLevelDefinitionParser.read(assets, new BakedLevelRef("level.json")));
            }
        }
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new ImportException(ImportException.Kind.WRONG_FILE,
                    "Import source is not a regular file or level directory");
        }
        String name = source.getFileName().toString().toLowerCase(Locale.ROOT);
        if (isolated != null && (name.endsWith(".jar") || name.endsWith(".ggfmod"))) return inspectIsolated(source);
        if (name.endsWith(".ogfproject")) return PreparedImport.project(source, new EditorProjectStore().open(source));
        if (name.endsWith(SpriteFile.EXTENSION)) return PreparedImport.sprite(source, SpriteFile.read(source));
        if (name.endsWith(".png")) return PreparedImport.picture(source,
                SpritePictures.importPng(source, SpritePictures.ImportOptions.defaults()));
        if (name.endsWith(".wav") || name.endsWith(".ogg")) return prepareAudio(source, name);
        if (name.equals("level.json")) {
            Path directory = source.getParent();
            try (var assets = ModAssetRoot.directory(directory.getParent(), directory, limits, DirectoryAccess.DEVELOPMENT)) {
                return PreparedImport.level(source, ModLevelDefinitionParser.read(assets, new BakedLevelRef("level.json")));
            }
        }
        if (!name.endsWith(".jar") && !name.endsWith(".zip")) {
            throw new ImportException(ImportException.Kind.WRONG_FILE,
                    "Choose an .ogfproject, .ogfsprite, .png, .wav, .ogg, level directory, level.json, level ZIP, or mod/mutator JAR");
        }
        if (name.endsWith(".jar") && looksLikePlayer(source)) {
            throw new ImportException(ImportException.Kind.GAME_DOWNLOAD, UiMessages.text("import.ui.player_jar"));
        }
        PackedModAssetRoot assets = openPackedArchive(source.getParent(), source);
        boolean retained = false;
        try {
            List<String> names = assets.validatedEntryNames();
            boolean manifest = names.contains(DefaultModRepositoryScanner.MANIFEST_PATH);
            if (isolated != null && (manifest || names.stream().anyMatch(ContentImportService::isWrappedJarEntry)))
                throw new ImportException(ImportException.Kind.ZIPPED_MOD, "Packages are not unpacked outside a worker");
            // A root mod manifest owns its included level assets, just as it does in a JAR.
            if (name.endsWith(".jar") || manifest) {
                PreparedImport result = prepareMod(source, assets);
                retained = true;
                return result;
            }
            if (names.contains(NativeEditorProjectPackage.ENTRY)) {
                if (!names.equals(List.of(NativeEditorProjectPackage.ENTRY))) {
                    throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE,
                            "Native project ZIP must contain only " + NativeEditorProjectPackage.ENTRY
                            + " at its root");
                }
                return prepareNativeProject(source, assets);
            }
            List<String> levels = names.stream().filter(ContentImportService::isLevelEntry).toList();
            List<String> jars = names.stream().filter(ContentImportService::isWrappedJarEntry).toList();
            int choices = levels.size() + jars.size();
            if (choices != 1) throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE, choices == 0
                    ? "ZIP must contain one level.json at its root or in one folder, or one mod/mutator JAR"
                    : "ZIP contains several importable items; drop one level or mod package at a time");
            if (!levels.isEmpty()) return PreparedImport.level(source,
                    ModLevelDefinitionParser.read(assets, new BakedLevelRef(levels.getFirst())));
            // Only the selected bounded JAR is staged. Archive paths never become filesystem paths.
            Path temporary = Files.createTempFile("openggf-import-", ".jar");
            try {
                Files.write(temporary, assets.readBounded(jars.getFirst(), limits.maxAssetBytes()));
                PackedModAssetRoot inner = openPackedArchive(temporary.getParent(), temporary);
                try {
                    PreparedImport result = prepareMod(source, inner);
                    result.enclosingAssets = assets;
                    retained = true;
                    return result;
                } catch (IOException | RuntimeException failure) {
                    try { inner.close(); } catch (IOException cleanup) { failure.addSuppressed(cleanup); }
                    throw failure;
                }
            } finally { Files.deleteIfExists(temporary); }
        } finally {
            if (!retained) assets.close();
        }
    }

    private PreparedImport inspectIsolated(Path source) throws IOException {
        try {
            var found = isolated.inspect(source);
            return found.card() == null ? PreparedImport.otherMod(source)
                    : PreparedImport.sharedLevel(source, found.card(), found.status());
        } catch (SharedLevels.Unavailable refused) {
            LOGGER.log(java.util.logging.Level.WARNING, "Packages from others cannot be played on this system", refused);
            return PreparedImport.unplayable(source);
        }
    }

    private PackedModAssetRoot openPackedArchive(Path parent, Path archive) throws IOException {
        try {
            return ModAssetRoot.jar(parent, archive, limits);
        } catch (java.nio.file.NoSuchFileException | java.nio.file.AccessDeniedException passthrough) {
            throw passthrough;
        } catch (ModLimitExceededException tooBig) {
            throw new ImportException(ImportException.Kind.TOO_BIG, tooBig.getMessage(), tooBig);
        } catch (IOException | IllegalArgumentException archiveError) {
            throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE, archiveError.getMessage(), archiveError);
        }
    }

    // Both universal downloads put the manifest first. Bound the compressed and expanded
    // probe separately. This is a hint only, never a reason to trust or execute a file.
    private static boolean looksLikePlayer(Path source) {
        try (var file = Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
             var zip = new ZipInputStream(new ByteArrayInputStream(file.readNBytes(16384)))) {
            var first = zip.getNextEntry();
            if (first == null || !"META-INF/MANIFEST.MF".equals(first.getName())) return false;
            byte[] bytes = zip.readNBytes(8193);
            if (bytes.length > 8192) return false;
            var manifest = new Manifest(new ByteArrayInputStream(bytes));
            String mainClass = manifest.getMainAttributes().getValue("Main-Class");
            // Older downloads started Engine directly, before the Java version check.
            return "com.openggf.JarLauncher".equals(mainClass) || "com.openggf.Engine".equals(mainClass);
        } catch (IOException | IllegalArgumentException invalid) {
            return false; // Preserve the archive reader's diagnostic.
        }
    }

    private PreparedImport prepareMod(Path source, PackedModAssetRoot assets) throws IOException {
        List<String> names = assets.validatedEntryNames();
        if (!names.contains(DefaultModRepositoryScanner.MANIFEST_PATH)) {
            throw new ImportException(ImportException.Kind.MISSING_MANIFEST,
                    "Mod JAR is missing its manifest META-INF/openggf-mod.yaml");
        }
        final com.openggf.mods.ModManifest manifest;
        try { manifest = new ModManifestParser(limits).parse(assets.readBounded(
                DefaultModRepositoryScanner.MANIFEST_PATH, limits.maxMetadataBytes())); }
        catch (ModManifestException failure) {
            throw new ImportException(ImportException.Kind.INVALID_MANIFEST, failure.getMessage(), failure);
        }
        var read = readPackage(source, manifest, assets, limits);
        SharedInstallStatus sharedStatus = read.sharedLevel()
                ? inspectExistingSharedStatus(manifest.id(), read.descriptor().sha256()) : SharedInstallStatus.NEW;
        return PreparedImport.mod(source, read.descriptor(), assets, read.shareInfo(), read.cover(),
                read.campaignLocalKey(), read.campaignLevelCount(), sharedStatus);
    }

    /** Names the missing ROM and the folder that is searched for it. */
    public static String needsRom(GameId game) {
        return UiMessages.text("share.import.needs_rom", Map.of("game", LevelShareCheck.localizedGameName(game),
                "folder", com.openggf.data.RomImageCatalogue.scannedDirectory(
                        com.openggf.game.GameServices.configuration()).toString()));
    }

    /** A package that passed every check an import makes. The last three say something of a level without code only. */
    public record ReadPackage(ModDescriptor descriptor, LevelShareService.ShareInfo shareInfo,
                              com.openggf.platform.image.PixelImage cover,
                              String campaignLocalKey, int campaignLevelCount) {
        public boolean sharedLevel() { return campaignLocalKey != null; }

        /** What a player sees of a shared level. */
        public SharedLevelCard card() {
            var manifest = descriptor.manifest();
            return new SharedLevelCard(descriptor.sha256(), manifest.id(), GameId.fromCode(manifest.baseGame()),
                    shareInfo.title(), shareInfo.author(), shareInfo.description(), campaignLevelCount,
                    shareInfo.remixAllowed() && shareInfo.remixProjectEntry() != null, cover);
        }
    }

    /** Checks an opened package. Also runs in the worker that reads a shared level for a player. */
    public static ReadPackage readPackage(Path source, com.openggf.mods.ModManifest manifest,
                                          com.openggf.io.SnapshotModAssetRoot assets, ModInputLimits limits)
            throws IOException {
        List<String> names = assets.validatedEntryNames();
        boolean code = names.stream().anyMatch(entry -> entry.endsWith(".class"));
        var descriptor = new ModDescriptor(source, manifest, assets.immutableSha256(), code, List.of());
        var validated = new ModCatalogValidator(source.getParent(), limits, StockMusicDomains::containsSupported)
                .validatePacked(descriptor, assets);
        descriptor = (ModDescriptor) validated.eligibility().entries().getFirst();
        List<ModFinding> findings = new ArrayList<>(descriptor.findings());
        if (code && manifest.entrypoint() == null) findings.add(new ModFinding(ModFindingSeverity.ERROR,
                "ENTRYPOINT_MISSING", "A code-bearing mod requires a manifest entrypoint", DefaultModRepositoryScanner.MANIFEST_PATH));
        if (manifest.entrypoint() != null) {
            var report = new ModValidator().validate(assets.immutableContentPath(), manifest.entrypoint());
            for (var finding : report.findings()) findings.add(new ModFinding(
                    finding.severity() == ModValidationFinding.Severity.ERROR ? ModFindingSeverity.ERROR : ModFindingSeverity.WARNING,
                    finding.code(), finding.message(), finding.className()));
        }
        List<String> errors = findings.stream().filter(f -> f.severity() == ModFindingSeverity.ERROR)
                .map(ModFinding::message).toList();
        if (!errors.isEmpty()) throw new ImportException(ImportException.Kind.INVALID_MANIFEST, errors.getFirst());
        descriptor = descriptor.withFindings(findings);
        if (!code) {
            try { com.openggf.mods.code.ModCampaignRegistration.verify(manifest, assets); }
            catch (IOException refused) {
                throw new ImportException(ImportException.Kind.INVALID_MANIFEST, refused.getMessage(), refused);
            }
        }
        LevelShareService.ShareInfo shareInfo = null;
        com.openggf.platform.image.PixelImage cover = null;
        if (names.contains(LevelShareService.SHARE_INFO_ENTRY)) {
            var shareService = new LevelShareService();
            shareInfo = shareService.readShareInfo(assets);
            if (names.contains(LevelShareService.COVER_ENTRY)) cover = shareService.readCover(assets);
        }
        // Decide "no code" strictly from validated package contents and manifest entrypoint, never from share-info.
        if (code || manifest.entrypoint() != null || shareInfo == null || manifest.campaign() == null)
            return new ReadPackage(descriptor, shareInfo, cover, null, 0);
        ModCampaignDefinition campaign = ModCampaignDefinition.read(assets, manifest.campaign(), manifest.baseGame());
        return new ReadPackage(descriptor, shareInfo, cover, campaign.localKey(), campaign.levels().size());
    }

    private PreparedImport prepareAudio(Path source, String lowerName) throws IOException {
        long size = Files.size(source);
        if (size > limits.maxAssetBytes()) {
            throw new ImportException(ImportException.Kind.AUDIO_TOO_BIG,
                    com.openggf.editor.project.EditorCampaignExportService.formatSizeExceeded(
                            source.getFileName().toString(), size, limits.maxAssetBytes()));
        }
        byte[] bytes = Files.readAllBytes(source);
        String ext = lowerName.endsWith(".wav") ? ".wav" : ".ogg";
        var probe = new com.openggf.mods.ModAudioTrack(
                new com.openggf.mods.TrackKey("project", "probe"),
                "audio/probe" + ext,
                true, 0L, java.util.OptionalLong.empty(), 1.0f, false);
        try {
            com.openggf.mods.ModAudioAssetValidation.decodeAndValidate(probe, bytes, limits);
        } catch (ModLimitExceededException tooBig) {
            throw new ImportException(ImportException.Kind.AUDIO_TOO_BIG, tooBig.getMessage(), tooBig);
        } catch (IOException | IllegalArgumentException badAudio) {
            throw new ImportException(ImportException.Kind.AUDIO_DAMAGED, badAudio.getMessage(), badAudio);
        }
        return PreparedImport.audio(source, size);
    }

    private SharedInstallStatus inspectExistingSharedStatus(String id, String incomingSha256) {
        if (!Files.isSymbolicLink(modRoot) && Files.isDirectory(modRoot)) {
            var shareService = new LevelShareService();
            var catalog = new DefaultModRepositoryScanner(limits).scan(modRoot);
            for (var entry : catalog) {
                if (entry instanceof ModDescriptor existing && existing.manifest().id().equals(id)) {
                    if (existing.containsCode()
                            || existing.manifest().entrypoint() != null
                            || !shareService.isReplaceableSharedEditorJar(existing.jarPath())) {
                        return SharedInstallStatus.CONFLICT_NON_EDITOR;
                    }
                    return existing.sha256().equals(incomingSha256)
                            ? SharedInstallStatus.SAME_BYTES
                            : SharedInstallStatus.UPDATE_AVAILABLE;
                }
            }
            Path expectedTarget = modRoot.resolve(id + ".jar");
            if (Files.exists(expectedTarget, LinkOption.NOFOLLOW_LINKS)) {
                return SharedInstallStatus.CONFLICT_NON_EDITOR;
            }
        }
        // Only treat reservedModIds as a conflict when the id is NOT an installed replaceable editor level in modRoot
        // (Engine's reservedModIds supplier includes processCatalog().scanned() alongside bundled mods).
        if (reservedModIds.get().contains(id)) {
            return SharedInstallStatus.CONFLICT_NON_EDITOR;
        }
        return SharedInstallStatus.NEW;
    }

    /**
     * Installs or updates a validated, no-code shared editor level using {@link LevelShareService#installToMods},
     * preserving every security and repository-size check. Handles already-installed identical bytes
     * (enabling without rewriting), updating an existing data-only editor level safely via temp-file
     * replacement, refusing code/non-editor ID conflicts, and re-adding when saved preferences remain
     * after a deleted JAR.
     */
    public synchronized Path installSharedLevel(PreparedImport prepared) throws IOException {
        Objects.requireNonNull(prepared, "prepared").requireKind(Kind.MOD);
        checkInterrupted();
        if (isolated != null) return isolated.add(prepared.source(), prepared.card().orElseThrow());
        if (!prepared.isSharedEditorLevel()
                || prepared.modDescriptor().containsCode()
                || prepared.modDescriptor().manifest().entrypoint() != null) {
            throw new ImportException(ImportException.Kind.INVALID_MANIFEST,
                    "Only validated data-only shared editor levels may be enabled on import");
        }
        String id = prepared.modDescriptor().manifest().id();
        requireNonSymlinkParents(modRoot);
        Files.createDirectories(modRoot);
        BasicFileAttributes rootIdentity = Files.readAttributes(modRoot, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!rootIdentity.isDirectory() || Files.isSymbolicLink(modRoot)) {
            throw new ImportException(ImportException.Kind.SYMLINK,
                    "Mod repository is not a regular directory");
        }

        var shareService = new LevelShareService();
        var catalog = new DefaultModRepositoryScanner(limits).scan(modRoot);
        ModDescriptor existing = null;
        for (var entry : catalog) {
            if (entry instanceof RepositoryScanFailure) {
                throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE,
                        entry.findings().getFirst().message());
            }
            if (entry instanceof ModDescriptor descriptor && descriptor.manifest().id().equals(id)) {
                existing = descriptor;
            }
        }
        if (existing == null && reservedModIds.get().contains(id)) {
            throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                    "A mod with id " + id + " is already installed or bundled");
        }

        Path snapshotPath = prepared.assets.immutableContentPath();
        long incomingSize = Files.size(snapshotPath);
        if (incomingSize > limits.maxJarBytes()) {
            throw new ImportException(ImportException.Kind.TOO_BIG, "Mod exceeds the packed-file limit");
        }
        verifySnapshotSha256(snapshotPath, prepared.modDescriptor().sha256());

        if (existing != null) {
            if (existing.containsCode()
                    || existing.manifest().entrypoint() != null
                    || !shareService.isReplaceableSharedEditorJar(existing.jarPath())) {
                throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                        "A different mod with id " + id + " is already installed and cannot be replaced");
            }
            if (existing.sha256().equals(prepared.modDescriptor().sha256())) {
                enableDataOnlyInModState(id);
                return existing.jarPath();
            }
            long existingSize = Files.size(existing.jarPath());
            checkRepositoryByteBudget(catalog, incomingSize - existingSize);
            LevelShareService.InstallResult result = shareService.installToMods(snapshotPath, modRoot, true);
            Path existingNorm = existing.jarPath().toAbsolutePath().normalize();
            Path targetNorm = result.installedJar().toAbsolutePath().normalize();
            if (!existingNorm.equals(targetNorm)) {
                Files.deleteIfExists(existingNorm);
            }
            return result.installedJar();
        }

        if (catalog.size() >= limits.maxModJars()) {
            throw new ImportException(ImportException.Kind.MOD_LIMIT_REACHED,
                    "Mod repository has reached its JAR limit");
        }
        checkRepositoryByteBudget(catalog, incomingSize);
        Path target = modRoot.resolve(id + ".jar");
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                    "Import destination already exists: " + target.getFileName());
        }
        return shareService.installToMods(snapshotPath, modRoot, false).installedJar();
    }

    private void verifySnapshotSha256(Path snapshotPath, String expectedSha256) throws IOException {
        MessageDigest digest = sha256();
        long copied = 0;
        try (var input = Files.newInputStream(snapshotPath)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                checkInterrupted();
                copied += read;
                if (copied > limits.maxJarBytes()) {
                    throw new ImportException(ImportException.Kind.TOO_BIG, "Mod exceeds the packed-file limit");
                }
                digest.update(buffer, 0, read);
            }
        }
        if (!expectedSha256.equals(HexBytes.format(digest.digest()))) {
            throw new IOException("Inspected mod snapshot changed; drop the package again");
        }
    }

    private void checkRepositoryByteBudget(List<ModCatalogEntry> catalog, long deltaBytes) throws IOException {
        long repositoryBytes = Math.max(0L, deltaBytes);
        for (var entry : catalog) {
            BasicFileAttributes attributes = Files.readAttributes(
                    entry.jarPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isRegularFile()) {
                repositoryBytes += attributes.size();
            }
            if (repositoryBytes > limits.maxRepositoryValidationBytes()) {
                throw new ImportException(ImportException.Kind.TOO_BIG,
                        "Import would exceed the repository validation-byte limit");
            }
        }
        if (repositoryBytes > limits.maxRepositoryValidationBytes()) {
            throw new ImportException(ImportException.Kind.TOO_BIG,
                    "Import would exceed the repository validation-byte limit");
        }
    }

    private void enableDataOnlyInModState(String id) throws IOException {
        ModStateStore stateStore = new ModStateStore(modRoot, limits);
        ModState current = stateStore.load().state();
        List<ModState.Entry> entries = new ArrayList<>(current.entries().size() + 1);
        int maxOrder = -1;
        boolean updated = false;
        for (ModState.Entry entry : current.entries()) {
            maxOrder = Math.max(maxOrder, entry.order());
            if (entry.id().equals(id)) {
                entries.add(new ModState.Entry(id, true, entry.order(), false, null));
                updated = true;
            } else {
                entries.add(entry);
            }
        }
        if (!updated) {
            entries.add(new ModState.Entry(id, true, maxOrder + 1, false, null));
        }
        ModStateSaveResult saveResult = stateStore.save(new ModState(ModState.CURRENT_FORMAT_VERSION, entries));
        if (saveResult instanceof ModStateSaveResult.Failed failed) {
            throw new IOException("Could not enable " + id + " in modstate.json: " + failed.message());
        }
    }

    /** Installs the inspected immutable bytes under their manifest id. No enablement or trust is changed. */
    public synchronized Path installMod(PreparedImport prepared) throws IOException {
        Objects.requireNonNull(prepared, "prepared").requireKind(Kind.MOD);
        checkInterrupted();
        String id = prepared.modDescriptor().manifest().id();
        if (reservedModIds.get().contains(id)) throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                "A mod with id " + id + " is already installed or bundled");
        requireNonSymlinkParents(modRoot);
        Files.createDirectories(modRoot);
        BasicFileAttributes rootIdentity = Files.readAttributes(modRoot, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!rootIdentity.isDirectory() || Files.isSymbolicLink(modRoot)) throw new ImportException(ImportException.Kind.SYMLINK,
                "Mod repository is not a regular directory");
        var catalog = new DefaultModRepositoryScanner(limits).scan(modRoot);
        for (var entry : catalog) {
            if (entry instanceof RepositoryScanFailure) throw new ImportException(ImportException.Kind.DAMAGED_ARCHIVE,
                    entry.findings().getFirst().message());
            if (entry instanceof ModDescriptor existing && existing.manifest().id().equals(id)) {
                throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                        "A mod with id " + id + " is already installed; existing files are preserved");
            }
        }
        if (catalog.size() >= limits.maxModJars()) throw new ImportException(ImportException.Kind.MOD_LIMIT_REACHED,
                "Mod repository has reached its JAR limit");
        long repositoryBytes = Files.size(prepared.assets.immutableContentPath());
        for (var entry : catalog) {
            BasicFileAttributes attributes = Files.readAttributes(entry.jarPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isRegularFile()) repositoryBytes += attributes.size();
            if (repositoryBytes > limits.maxRepositoryValidationBytes()) throw new ImportException(ImportException.Kind.TOO_BIG,
                    "Import would exceed the repository validation-byte limit");
        }
        if (repositoryBytes > limits.maxRepositoryValidationBytes()) throw new ImportException(ImportException.Kind.TOO_BIG,
                "Import would exceed the repository validation-byte limit");
        ModState state = readPreferencesWithoutMutation();
        if (state.entries().stream().anyMatch(entry -> entry.id().equals(id))) {
            throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                    "Saved preferences already exist for " + id + "; importing it could restore an old enablement choice");
        }
        Path target = modRoot.resolve(id + ".jar");
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new ImportException(ImportException.Kind.ALREADY_INSTALLED,
                "Import destination already exists: " + target.getFileName());
        Path temporary = Files.createTempFile(modRoot, ".content-import-", ".tmp");
        boolean published = false;
        try {
            MessageDigest digest = sha256();
            long copied = 0;
            try (var input = Files.newInputStream(prepared.assets.immutableContentPath());
                 var output = Files.newOutputStream(temporary, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    checkInterrupted();
                    copied += read;
                    if (copied > limits.maxJarBytes()) throw new IOException("Mod exceeds the packed-file limit");
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                }
            }
            if (!prepared.modDescriptor().sha256().equals(HexBytes.format(digest.digest()))) {
                throw new IOException("Inspected mod snapshot changed; drop the package again");
            }
            requireNonSymlinkParents(modRoot);
            BasicFileAttributes current = Files.readAttributes(modRoot, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!current.isDirectory() || !Objects.equals(rootIdentity.fileKey(), current.fileKey())) {
                throw new IOException("Mod repository changed during import");
            }
            // No ATOMIC_MOVE: its existing-target behavior is provider-dependent. The default
            // no-replacement move contract preserves a target created after our precheck.
            checkInterrupted();
            Files.move(temporary, target);
            published = true;
            return target;
        } finally { if (!published) Files.deleteIfExists(temporary); }
    }

    private static boolean isLevelEntry(String entry) {
        return entry.equals("level.json") || entry.matches("[^/]+/level\\.json");
    }

    private ModState readPreferencesWithoutMutation() throws IOException {
        Path source = modRoot.resolve("modstate.json");
        if (Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) return ModState.EMPTY;
        BasicFileAttributes before = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!before.isRegularFile() || Files.isSymbolicLink(source) || before.size() > limits.maxMetadataBytes()) {
            throw new IOException("Cannot verify mod preferences: expected a bounded regular non-symlink file");
        }
        byte[] bytes;
        try (var input = Files.newInputStream(source, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(Math.toIntExact(limits.maxMetadataBytes() + 1));
        }
        BasicFileAttributes after = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (bytes.length > limits.maxMetadataBytes() || !after.isRegularFile()
                || !Objects.equals(before.fileKey(), after.fileKey()) || before.size() != after.size()
                || bytes.length != after.size() || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !before.creationTime().equals(after.creationTime())) {
            throw new IOException("Mod preferences changed during import; try again");
        }
        // The existing strict reader quarantines invalid files. Give it only an owned copy:
        // refusing an import must leave the live preferences and existing packages untouched.
        Path isolated = Files.createTempDirectory("openggf-import-state-");
        Path copy = isolated.resolve("modstate.json");
        Path quarantined = null;
        try {
            Files.write(copy, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            var loaded = new ModStateStore(isolated.toAbsolutePath().normalize(), limits).load();
            quarantined = loaded.quarantinedPath().orElse(null);
            if (loaded.message().isPresent()) throw new IOException("Cannot verify mod preferences: " + loaded.message().orElseThrow());
            return loaded.state();
        } finally {
            Files.deleteIfExists(copy);
            if (quarantined != null && quarantined.getParent().equals(isolated)) Files.deleteIfExists(quarantined);
            Files.deleteIfExists(isolated.resolve(".modstate.lock")); // Taken to set an invalid file aside.
            Files.deleteIfExists(isolated);
        }
    }

    private static boolean isWrappedJarEntry(String entry) {
        return entry.toLowerCase(Locale.ROOT).endsWith(".jar") && entry.split("/").length <= 2;
    }

    private static void requireNonSymlinkParents(Path path) throws IOException {
        for (Path current = path; current != null; current = current.getParent()) {
            if (Files.isSymbolicLink(current)) throw new IOException("Mod repository path contains a symbolic link");
        }
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static void checkInterrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Content installation cancelled");
    }

    /** Validated payload and owned archive lease, kept alive until the user chooses an action. */
    private static PreparedImport prepareNativeProject(Path source, ModAssetRoot assets) throws IOException {
        var data = assets.readBounded(NativeEditorProjectPackage.ENTRY, NativeEditorProjectPackage.MAX_BYTES);
        return PreparedImport.nativeProject(source, NativeEditorProjectPackage.decode(data));
    }

    public static final class PreparedImport implements AutoCloseable {
        private final Kind kind;
        private final Path source;
        private final String displayName;
        private final String facts;
        private final String detail;
        private final GameId suggestedGame;
        private final EditorProjectDocument project;
        private final NativeEditorProjectPackage nativeProject;
        private final ModLevelDefinition level;
        private final ModDescriptor descriptor;
        private final SpriteFile spriteFile;
        private final SpritePictures.ImportPreview picturePreview;
        private final LevelShareService.ShareInfo shareInfo;
        private final String campaignLocalKey;
        private final int campaignLevelCount;
        private final SharedInstallStatus sharedInstallStatus;
        private final com.openggf.platform.image.PixelImage previewImage;
        private final PackedModAssetRoot assets;
        private PackedModAssetRoot enclosingAssets;
        private boolean closed;
        /** Set instead of a descriptor when a worker read the package. */
        private SharedLevelCard card;
        private boolean unplayable;

        private PreparedImport(Kind kind, Path source, String displayName, String facts, String detail, GameId game,
                               EditorProjectDocument project, NativeEditorProjectPackage nativeProject,
                               ModLevelDefinition level, ModDescriptor descriptor,
                               SpriteFile spriteFile, SpritePictures.ImportPreview picturePreview,
                               LevelShareService.ShareInfo shareInfo,
                               String campaignLocalKey, int campaignLevelCount,
                               SharedInstallStatus sharedInstallStatus,
                               com.openggf.platform.image.PixelImage previewImage,
                               PackedModAssetRoot assets) {
            this.kind = kind; this.source = source; this.displayName = displayName; this.facts = facts; this.detail = detail;
            this.suggestedGame = game; this.project = project; this.nativeProject = nativeProject;
            this.level = level; this.descriptor = descriptor; this.spriteFile = spriteFile;
            this.picturePreview = picturePreview; this.shareInfo = shareInfo;
            this.campaignLocalKey = campaignLocalKey; this.campaignLevelCount = campaignLevelCount;
            this.sharedInstallStatus = sharedInstallStatus == null ? SharedInstallStatus.NEW : sharedInstallStatus;
            this.previewImage = previewImage; this.assets = assets;
        }

        static PreparedImport project(Path source, EditorProjectDocument project) {
            return new PreparedImport(Kind.PROJECT, source, project.metadata().name(), "",
                    UiMessages.text("import.ui.project_detail"),
                    project.metadata().gameId(), project, null, null, null, null, null, null, null, 0,
                    SharedInstallStatus.NEW, null, null);
        }

        static PreparedImport nativeProject(Path source, NativeEditorProjectPackage project) {
            return new PreparedImport(Kind.PROJECT, source, project.metadata().name(), project.source().stage(),
                    UiMessages.text("import.ui.native_project_disc_required"),
                    project.metadata().gameId(), null, project, null, null, null, null, null, null, 0,
                    SharedInstallStatus.NEW, null, null);
        }

        static PreparedImport level(Path source, ModLevelDefinition level) {
            GameId game = level.formatVersion() == 2 ? GameId.S3K : level.blockGridSide() == 16 ? GameId.S1 : GameId.S2;
            return new PreparedImport(Kind.LEVEL, source, level.zoneName(),
                    UiMessages.text("import.ui.level_size", Map.of("width", level.width(), "height", level.height())),
                    UiMessages.text("import.ui.level_detail"),
                    game, null, null, level, null, null, null, null, null, 0,
                    SharedInstallStatus.NEW, null, null);
        }

        static PreparedImport sprite(Path source, SpriteFile spriteFile) {
            String title = spriteFile.library().creations().size() == 1
                    ? spriteFile.library().creations().getFirst().name()
                    : (source.getFileName() == null ? "Sprites" : source.getFileName().toString());
            return new PreparedImport(Kind.SPRITE, source, title,
                    UiMessages.text("share.import.sprite_facts", Map.of("count", spriteFile.library().creations().size())),
                    UiMessages.text("share.import.sprite_detail"),
                    null, null, null, null, null, spriteFile, null, null, null, 0,
                    SharedInstallStatus.NEW, SpriteFile.renderThumbnailSheet(spriteFile.library()), null);
        }

        static PreparedImport picture(Path source, SpritePictures.ImportPreview preview) {
            String fileName = source.getFileName() == null ? "Picture" : source.getFileName().toString();
            String title = fileName.toLowerCase(Locale.ROOT).endsWith(".png")
                    ? fileName.substring(0, fileName.length() - 4) : fileName;
            return new PreparedImport(Kind.PICTURE, source, title,
                    preview.distinctSourceColors() == preview.paletteColorsUsed()
                            ? UiMessages.text("share.import.picture_facts_same", Map.of(
                                    "width", preview.frameWidth(), "height", preview.frameHeight(),
                                    "frames", preview.frames().size(), "colors", preview.paletteColorsUsed()))
                            : UiMessages.text("share.import.picture_facts", Map.of(
                                    "width", preview.frameWidth(), "height", preview.frameHeight(),
                                    "frames", preview.frames().size(),
                                    "before", preview.distinctSourceColors(),
                                    "after", preview.paletteColorsUsed())),
                    UiMessages.text("share.import.picture_detail"),
                    null, null, null, null, null, null, preview, null, null, 0,
                    SharedInstallStatus.NEW, preview.renderFrame(0), null);
        }

        static PreparedImport audio(Path source, long sizeBytes) {
            String fileName = source.getFileName() == null ? "Track" : source.getFileName().toString();
            String title = fileName.replaceFirst("(?i)\\.(wav|ogg)$", "");
            return new PreparedImport(Kind.AUDIO, source, title,
                    com.openggf.editor.project.EditorCampaignExportService.formatBytes(sizeBytes),
                    UiMessages.text("share.import.audio_detail"),
                    null, null, null, null, null, null, null, null, null, 0,
                    SharedInstallStatus.NEW, null, null);
        }

        static PreparedImport mod(Path source, ModDescriptor descriptor, PackedModAssetRoot assets,
                                  LevelShareService.ShareInfo shareInfo,
                                  com.openggf.platform.image.PixelImage cover,
                                  String campaignLocalKey, int campaignLevelCount,
                                  SharedInstallStatus sharedInstallStatus) {
            boolean editorLevel = !descriptor.containsCode()
                    && descriptor.manifest().entrypoint() == null
                    && shareInfo != null
                    && campaignLocalKey != null
                    && campaignLevelCount > 0;
            if (editorLevel) {
                String facts = UiMessages.text("share.import.shared_by", Map.of("author", shareInfo.author()));
                String summary = shareInfo.description() != null && !shareInfo.description().isBlank()
                        && !shareInfo.description().equals(shareInfo.title())
                        ? shareInfo.description()
                        : UiMessages.text("share.import.shared_for_game",
                                Map.of("game", LevelShareCheck.localizedGameName(shareInfo.game())));
                return new PreparedImport(Kind.MOD, source, shareInfo.title(), facts, summary,
                        shareInfo.game(), null, null, null, descriptor, null, null, shareInfo,
                        campaignLocalKey, campaignLevelCount, sharedInstallStatus, cover, assets);
            }
            // Code-bearing mods and non-editor mods keep existing wording and disabled-by-default install.
            String detail = UiMessages.text("import.ui.mod_next_step", Map.of("code", descriptor.containsCode() ? "yes" : "no"));
            return new PreparedImport(Kind.MOD, source, descriptor.displayName(),
                    descriptor.manifest().id() + " " + descriptor.manifest().version(), detail,
                    null, null, null, null, descriptor, null, null, null, null, 0,
                    SharedInstallStatus.NEW, cover, assets);
        }

        /** A shared level as a worker described it. This process has not opened the file. */
        static PreparedImport sharedLevel(Path source, SharedLevelCard card, SharedInstallStatus status) {
            var prepared = new PreparedImport(Kind.MOD, source, card.title(),
                    UiMessages.text("share.import.shared_by", Map.of("author", card.author())),
                    card.description().isBlank() || card.description().equals(card.title())
                            ? UiMessages.text("share.import.shared_for_game", Map.of("game", LevelShareCheck.localizedGameName(card.game())))
                            : card.description(),
                    card.game(), null, null, null, null, null, null, null, null, card.levels(), status, card.cover(), null);
            prepared.card = card;
            return prepared;
        }

        /** A package of another kind, which the mod manager runs. */
        static PreparedImport otherMod(Path source) {
            return new PreparedImport(Kind.MOD, source, source.getFileName().toString(), "", "",
                    null, null, null, null, null, null, null, null, null, 0, SharedInstallStatus.NEW, null, null);
        }

        /** A package of unknown contents on a system that cannot run a worker. */
        static PreparedImport unplayable(Path source) {
            var prepared = new PreparedImport(Kind.MOD, source, source.getFileName().toString(), "",
                    UiMessages.text("share.import.no_isolation_detail"),
                    null, null, null, null, null, null, null, null, null, 0, SharedInstallStatus.NEW, null, null);
            prepared.unplayable = true;
            return prepared;
        }

        public Optional<SharedLevelCard> card() { return Optional.ofNullable(card); }
        public boolean isUnplayable() { return unplayable; }
        public boolean isOtherMod() { return kind == Kind.MOD && descriptor == null && card == null && !unplayable; }
        /** The mod id of a shared level. */
        public String sharedModId() { return card != null ? card.modId() : modDescriptor().manifest().id(); }

        public com.openggf.platform.image.PixelImage previewImage() { return previewImage; }

        /**
         * True only for validated data-only levels/bundles made in the editor (verified from archive
         * contents to contain no {@code .class} files and no code entrypoint).
         */
        public boolean isSharedEditorLevel() {
            return card != null || kind == Kind.MOD && descriptor != null
                    && !descriptor.containsCode()
                    && descriptor.manifest().entrypoint() == null
                    && shareInfo != null
                    && campaignLocalKey != null
                    && campaignLevelCount > 0;
        }

        public String campaignLocalKey() { return campaignLocalKey; }
        public int campaignLevelCount() { return campaignLevelCount; }
        public SharedInstallStatus sharedInstallStatus() { return sharedInstallStatus; }

        public Kind kind() { return kind; }
        public Path source() { return source; }
        public String displayName() { return displayName; }
        /** Identifying facts (mod id and version, level size); empty when the name says enough. */
        public String facts() { return facts; }
        /** What confirming does, in one sentence. */
        public String detail() { return detail; }
        public Optional<GameId> suggestedGame() { return Optional.ofNullable(suggestedGame); }
        public EditorProjectDocument project() {
            requireKind(Kind.PROJECT);
            if (project == null) throw new IllegalStateException("Native project requires its source stage");
            return project;
        }
        public Optional<NativeEditorProjectPackage> nativeProject() {
            requireKind(Kind.PROJECT);
            return Optional.ofNullable(nativeProject);
        }
        public ModLevelDefinition level() { requireKind(Kind.LEVEL); return level; }
        public ModDescriptor modDescriptor() { requireKind(Kind.MOD); return descriptor; }
        public SpriteFile spriteFile() { requireKind(Kind.SPRITE); return spriteFile; }
        public SpritePictures.ImportPreview picturePreview() { requireKind(Kind.PICTURE); return picturePreview; }
        public Optional<LevelShareService.ShareInfo> shareInfo() { return Optional.ofNullable(shareInfo); }
        public boolean canRemix() {
            return unplayable || card != null && card.remix() || kind == Kind.MOD && shareInfo != null && shareInfo.remixAllowed() && shareInfo.remixProjectEntry() != null;
        }
        public LevelShareService.RemixResult openRemix(Path remixWorkspaceRoot) throws IOException {
            requireKind(Kind.MOD);
            // Without a snapshot this is the first look into the file, asked for by whoever wants to edit it.
            return assets == null ? new LevelShareService().openRemix(source, remixWorkspaceRoot)
                    : new LevelShareService().openRemix(assets, remixWorkspaceRoot);
        }
        public List<ModFinding> findings() { return descriptor == null ? List.of() : descriptor.findings(); }

        private void requireKind(Kind expected) {
            if (closed) throw new IllegalStateException("Prepared import is closed");
            if (kind != expected) throw new IllegalStateException("Import is " + kind + ", expected " + expected);
        }

        @Override public void close() throws IOException {
            if (closed) return;
            closed = true;
            IOException failure = null;
            try { if (assets != null) assets.close(); }
            catch (IOException cleanup) { failure = cleanup; }
            try { if (enclosingAssets != null) enclosingAssets.close(); }
            catch (IOException cleanup) {
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
            if (failure != null) throw failure;
        }
    }
}
