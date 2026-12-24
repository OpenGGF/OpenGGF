package com.openggf.editor.share;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MenuDetailsScreen;
import com.openggf.game.MenuTextEditor;
import com.openggf.game.audio.RomSoundCatalog;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Interactive editor menu flows for sharing a single level, sharing a multi-level campaign bundle,
 * picking stock or custom WAV/OGG music by name, and importing/exporting PNG pictures and
 * {@code .ogfsprite} files with live previews.
 *
 * <p>Drives the shared {@link EditorProjectMenu} so keyboard, mouse, gamepad, right-to-left text,
 * and 320x224-to-1280x720 scaling all stay consistent with the rest of the editor.
 */
public final class ShareMenuFlow {
    public interface Host {
        EditorProjectMenu menu();
        EditorProjectDocument requireDocument();
        GameModule currentModule();
        Path exportsDirectory();
        Path modsDirectory();
        SharePreferences preferences();
        void finishPendingEdits();
        void saveDocument(EditorProjectDocument document) throws IOException;
        void applyMusicAndMedia(EditorProjectDocument document,
                                FullLevelExporter.ExportMusic music,
                                EditorProjectMedia media);
        void importSpriteFile(SpriteFile spriteFile) throws IOException;
        default void importPicture(SpritePictures.ImportPreview preview, String suggestedName) throws IOException {
            throw new UnsupportedOperationException("Picture import is unavailable");
        }
        void status(String message);
        default void modInstalled(Path installedJar) { }
        default int[] currentViewCenter() { return null; }
        default void previewStockMusic(int engineId) { }
        default void previewCustomMusic(Path audioFile, boolean loop) throws IOException { }
        default void stopMusicPreview() { }
        default void saveProjectFirst(Runnable afterSaved) { afterSaved.run(); }
    }

    private final Host host;
    private final LevelShareService shareService;
    private final BooleanSupplier canShowFile;
    private final Predicate<Path> revealFile;

    public ShareMenuFlow(Host host) {
        this(host, new LevelShareService(), LevelShareService::canShowFile, LevelShareService::showFile);
    }

    ShareMenuFlow(Host host, LevelShareService shareService,
                  BooleanSupplier canShowFile, Predicate<Path> revealFile) {
        this.host = Objects.requireNonNull(host, "host");
        this.shareService = Objects.requireNonNull(shareService, "shareService");
        this.canShowFile = Objects.requireNonNull(canShowFile, "canShowFile");
        this.revealFile = Objects.requireNonNull(revealFile, "revealFile");
    }

    /** One-step "Share level": runs the level check first, then opens the share form with live cover preview. */
    public void openShareLevel() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        GameModule module = host.currentModule();
        LevelShareCheck.Report report = LevelShareCheck.check(document, module);
        if (!report.canShare()) {
            showCheckFailure(report);
            return;
        }
        showShareForm(document, null, report);
    }

    /** Multi-level "Share bundle": checks every level in the campaign sequence and opens the bundle share form. */
    public void openShareBundle() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        if (document.path() == null) {
            throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.save_project_1tfh0gm"));
        }
        try {
            host.saveDocument(document);
        } catch (IOException saveFailed) {
            throw new IllegalStateException(saveFailed.getMessage(), saveFailed);
        }
        List<Path> ordered = document.metadata().campaign().resolve(document.path());
        GameModule module = host.currentModule();
        var store = new EditorProjectStore();
        List<LevelShareCheck.Issue> combined = new ArrayList<>();
        for (Path projectPath : ordered) {
            try {
                EditorProjectDocument act = store.open(projectPath);
                LevelShareCheck.Report actReport = LevelShareCheck.check(act, module);
                for (LevelShareCheck.Issue issue : actReport.issues()) {
                    combined.add(LevelShareCheck.forBundleLevel(act.metadata().name(), issue));
                }
            } catch (IOException unreadable) {
                String name = projectPath.getFileName() == null
                        ? projectPath.toString() : projectPath.getFileName().toString();
                combined.add(LevelShareCheck.unreadableBundleProject(name, unreadable.getMessage()));
            }
        }
        LevelShareCheck.Report report = new LevelShareCheck.Report(combined);
        if (!report.canShare()) {
            showCheckFailure(report);
            return;
        }
        showShareForm(document, ordered, report);
    }

    /** Displays blocking check issues before sharing; kept reusable for menu-level checks. */
    public void showCheckFailure(LevelShareCheck.Report report) {
        EditorProjectMenu menu = host.menu();
        List<LevelShareCheck.Issue> errors = report.errors();
        List<EditorProjectMenu.Action> actions = List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.check.details"),
                        errors.getFirst().summary(),
                        menu::openDetails),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.check.back"),
                        UiMessages.text("share.check.back_note"),
                        menu::close));
        menu.showActions(UiMessages.text("share.check.title"), actions);
        menu.setSubtitle(UiMessages.text("share.check.subtitle", Map.of("count", errors.size())));
        menu.setStatusLine(errors.getFirst().nextStep(), EditorProjectMenu.Tone.ERROR);
        menu.setDetailsContent(buildChecklistDetails(report));
    }

    private void showShareForm(EditorProjectDocument document, List<Path> bundleProjects,
                               LevelShareCheck.Report report) {
        boolean bundle = bundleProjects != null;
        EditorProjectMenu menu = host.menu();
        String projectKey = projectKey(document, bundle);
        SharePreferences prefs = host.preferences();
        SharePreferences.Snapshot snapshot = prefs.load();
        SharePreferences.Entry defaults = snapshot.defaultsFor(projectKey, document.metadata().name());

        String yesValue = "yes";
        String noValue = "no";
        String coverStart = "start";
        String coverView = "view";
        String defaultDesc = defaults.description().equals(defaults.title()) ? "" : defaults.description();

        AtomicReference<PixelImage> coverRef = new AtomicReference<>(
                LevelCoverGenerator.render(document.level(),
                        document.metadata().startX(), document.metadata().startY()));

        List<EditorProjectMenu.Field> fields = List.of(
                new EditorProjectMenu.Field("title", UiMessages.text("share.form.field_title"),
                        defaults.title(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("author", UiMessages.text("share.form.field_author"),
                        defaults.author(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", UiMessages.text("share.form.field_description"),
                        defaultDesc, MenuTextEditor.Mode.TEXT, 240),
                new EditorProjectMenu.Field("remix", UiMessages.text("share.form.field_remix"),
                        defaults.allowRemix() ? yesValue : noValue, List.of(yesValue, noValue)),
                new EditorProjectMenu.Field("cover", UiMessages.text("share.form.field_cover"),
                        coverStart, List.of(coverStart, coverView)));

        String gameName = LevelShareCheck.localizedGameName(document.metadata().gameId());
        String formTitle = bundle ? UiMessages.text("share.form.bundle_title") : UiMessages.text("share.form.title");
        String submitLabel = bundle ? UiMessages.text("share.form.bundle_submit") : UiMessages.text("share.form.submit");
        menu.showForm(formTitle, fields, submitLabel, values -> {
            String title = values.get("title");
            String author = values.get("author");
            String description = values.get("description");
            boolean allowRemix = yesValue.equals(values.get("remix"));
            String fileName = LevelShareService.sanitiseFileName(title) + ".jar";
            Path outputJar = host.exportsDirectory().resolve(fileName);
            var request = new LevelShareService.ShareRequest(
                    title, author, description, allowRemix, outputJar, coverRef.get());
            try {
                LevelShareService.ShareResult result = bundle
                        ? shareService.shareBundle(bundleProjects, request, host.currentModule())
                        : shareService.shareLevel(document, request, host.currentModule());
                String savedSummary = description == null || description.isBlank() ? title.strip() : description.strip();
                prefs.save(snapshot.remember(projectKey,
                        new SharePreferences.Entry(title.strip(), author.strip(), savedSummary, allowRemix)));
                showShareResult(result, false);
            } catch (IOException failure) {
                throw new IllegalStateException(failure.getMessage(), failure);
            }
        });
        menu.setValueLabels("remix", Map.of(
                yesValue, UiMessages.text("share.form.yes"),
                noValue, UiMessages.text("share.form.no")));
        menu.setValueLabels("cover", Map.of(
                coverStart, UiMessages.text("share.form.cover_start"),
                coverView, UiMessages.text("share.form.cover_view")));
        menu.setPreviewImage(coverRef.get(), UiMessages.text("share.form.cover_caption"));
        menu.onValueChanged((key, value) -> {
            if (!"cover".equals(key)) return;
            int cx = document.metadata().startX();
            int cy = document.metadata().startY();
            if (coverView.equals(value)) {
                int[] view = host.currentViewCenter();
                if (view != null && view.length >= 2) {
                    cx = view[0];
                    cy = view[1];
                }
            }
            PixelImage retaken = LevelCoverGenerator.render(document.level(), cx, cy);
            coverRef.set(retaken);
            menu.setPreviewImage(retaken, UiMessages.text("share.form.cover_caption"));
        });
        String subtitle = bundle
                ? UiMessages.text("share.form.bundle_subtitle", Map.of("count", bundleProjects.size(), "game", gameName))
                : UiMessages.text("share.form.subtitle", Map.of("game", gameName));
        menu.setHelp(subtitle, UiMessages.text("share.form.help"));
        if (report.warnings().isEmpty()) {
            menu.setStatusLine(UiMessages.text("share.form.check_passed"), EditorProjectMenu.Tone.SUCCESS);
        } else {
            menu.setStatusLine(UiMessages.text("share.form.warnings_status",
                    Map.of("count", report.warnings().size())), EditorProjectMenu.Tone.WARNING);
        }
    }

    /** Shows the post-share result page with cover picture, friend hint, Add to my mods, Show file, and Done. */
    public void showShareResult(LevelShareService.ShareResult result, boolean installed) {
        EditorProjectMenu menu = host.menu();
        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.result.add_to_mods"),
                UiMessages.text("share.result.add_to_mods_note"),
                () -> installSharedResult(result, false)));
        if (canShowFile.getAsBoolean()) {
            actions.add(new EditorProjectMenu.Action(
                    UiMessages.text("share.result.show_file"),
                    UiMessages.text("share.result.show_file_note"),
                    () -> {
                        boolean shown = revealFile.test(result.outputJar());
                        if (!shown) {
                            menu.setStatusLine(UiMessages.text("share.result.show_unavailable",
                                    Map.of("path", result.outputJar().toString())), EditorProjectMenu.Tone.INFO);
                        }
                    }));
        }
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.result.done"),
                UiMessages.text("share.result.done_note"),
                menu::close));

        menu.showActions(UiMessages.text("share.result.title"), actions);
        menu.setPrimaryAction(0);
        if (result.coverImage() != null) {
            menu.setPreviewImage(result.coverImage(), UiMessages.text("share.form.cover_caption"));
        }
        String fileName = result.outputJar().getFileName() == null
                ? result.outputJar().toString() : result.outputJar().getFileName().toString();
        String sizeText = EditorCampaignExportService.formatBytes(result.jarBytes());
        menu.setSubtitle(UiMessages.text("share.result.subtitle", Map.of("file", fileName, "size", sizeText)));
        String gameName = LevelShareCheck.localizedGameName(result.info().game());
        if (installed) {
            menu.setStatusLine(UiMessages.text("share.result.status_installed"), EditorProjectMenu.Tone.SUCCESS);
        } else {
            menu.setStatusLine(UiMessages.text("share.result.friend_hint"), EditorProjectMenu.Tone.SUCCESS);
        }
        menu.setDetailsContent(buildResultDetails(result, gameName));
    }

    private void installSharedResult(LevelShareService.ShareResult result, boolean allowReplaceDifferent) {
        try {
            LevelShareService.InstallResult installResult = shareService.installToMods(
                    result.outputJar(), host.modsDirectory(), allowReplaceDifferent);
            host.modInstalled(installResult.installedJar());
            host.status(UiMessages.text("share.result.status_installed"));
            showShareResult(result, true);
        } catch (LevelShareService.InstallConflictException conflict) {
            showInstallConflict(result, conflict);
        } catch (IOException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        }
    }

    private void showInstallConflict(LevelShareService.ShareResult result,
                                     LevelShareService.InstallConflictException conflict) {
        EditorProjectMenu menu = host.menu();
        menu.showActions(UiMessages.text("share.conflict.title"), List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.conflict.keep"),
                        UiMessages.text("share.conflict.keep_note"),
                        () -> showShareResult(result, false)),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.conflict.replace"),
                        UiMessages.text("share.conflict.replace_note"),
                        () -> installSharedResult(result, true))));
        menu.setSubtitle(conflict.getMessage());
        menu.setStatusLine(conflict.getMessage(), EditorProjectMenu.Tone.WARNING);
    }

    /**
     * Opens the per-level music picker listing named stock tracks and attached custom tracks,
     * with instant preview on focus, stop on close, and a file browser to add custom WAV/OGG music.
     */
    public void openLevelMusic() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        EditorProjectMenu menu = host.menu();

        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        List<MusicRowTarget> targets = new ArrayList<>();
        int initialSelected = 0;

        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.music.add_own"),
                UiMessages.text("share.music.add_own_note"),
                () -> openAddOwnMusicBrowser(document)));
        targets.add(new MusicRowTarget.None());

        FullLevelExporter.ExportMusic activeMusic = document.metadata().music();

        for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
            int rowIndex = actions.size();
            if (activeMusic instanceof FullLevelExporter.ExportMusic.Track selected
                    && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(selected.owner())
                    && selected.localName().equals(track.localName())) {
                initialSelected = rowIndex;
            }
            actions.add(new EditorProjectMenu.Action(
                    track.localName(),
                    UiMessages.text("share.music.custom_note", Map.of("loop", Boolean.toString(track.loop()))),
                    () -> {
                        host.stopMusicPreview();
                        var music = new FullLevelExporter.ExportMusic.Track(
                                EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
                        host.applyMusicAndMedia(document, music, document.media());
                        host.status(UiMessages.text("share.music.updated", Map.of("music", track.localName())));
                        menu.close();
                    }));
            targets.add(new MusicRowTarget.Custom(track));
        }

        List<RomSoundCatalog.Entry> stockTracks = stockMusicEntries(document.metadata().gameId());
        for (RomSoundCatalog.Entry entry : stockTracks) {
            int rowIndex = actions.size();
            if (activeMusic instanceof FullLevelExporter.ExportMusic.Stock selected
                    && selected.id() == entry.engineId()) {
                initialSelected = rowIndex;
            }
            actions.add(new EditorProjectMenu.Action(
                    entry.title(),
                    UiMessages.text("share.music.stock_note"),
                    () -> {
                        host.stopMusicPreview();
                        var nextMusic = new FullLevelExporter.ExportMusic.Stock(entry.engineId());
                        host.applyMusicAndMedia(document, nextMusic, document.media());
                        host.status(UiMessages.text("share.music.updated", Map.of("music", entry.title())));
                        menu.close();
                    }));
            targets.add(new MusicRowTarget.Stock(entry.engineId()));
        }

        menu.showActions(UiMessages.text("share.music.title"), actions, initialSelected);
        menu.setSubtitle(UiMessages.text("share.music.subtitle",
                Map.of("music", describeMusic(activeMusic, document.metadata().gameId()))));
        menu.setStatusLine(UiMessages.text("share.music.preview_status"), EditorProjectMenu.Tone.INFO);
        menu.onSelectionChanged(index -> previewMusicRow(document, targets, index));
        menu.onClose(host::stopMusicPreview);
    }

    private void previewMusicRow(EditorProjectDocument document, List<MusicRowTarget> targets, int index) {
        if (index < 0 || index >= targets.size()) {
            host.stopMusicPreview();
            return;
        }
        MusicRowTarget target = targets.get(index);
        if (target instanceof MusicRowTarget.None) {
            host.stopMusicPreview();
        } else if (target instanceof MusicRowTarget.Stock stock) {
            host.previewStockMusic(stock.engineId());
        } else if (target instanceof MusicRowTarget.Custom custom) {
            if (document.path() == null) {
                host.stopMusicPreview();
                return;
            }
            Path file = document.path().toAbsolutePath().normalize().getParent()
                    .resolve(custom.track().assetPath()).normalize();
            try {
                host.previewCustomMusic(file, custom.track().loop());
            } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
                host.menu().report(failure);
            }
        }
    }

    private void openAddOwnMusicBrowser(EditorProjectDocument document) {
        host.stopMusicPreview();
        host.saveProjectFirst(() -> {
            EditorProjectDocument current = host.requireDocument();
            if (current.path() == null) {
                host.menu().report(new IllegalStateException(UiMessages.text("share.music.save_first")));
                return;
            }
            Path startDir = current.path().toAbsolutePath().normalize().getParent();
            host.menu().openPathBrowser(
                    startDir.toString(),
                    true,
                    UiMessages.text("share.music.browse_title"),
                    UiMessages.text("share.music.browse_hint"),
                    picked -> openConfirmCustomMusic(current, picked));
        });
    }

    /** Entry point for a WAV/OGG file picked in the browser or dropped onto the window. */
    public void openDroppedMusic(Path audioFile) {
        Objects.requireNonNull(audioFile, "audioFile");
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        if (document.path() == null) {
            host.saveProjectFirst(() -> openConfirmCustomMusic(host.requireDocument(), audioFile));
            return;
        }
        openConfirmCustomMusic(document, audioFile);
    }

    private void openConfirmCustomMusic(EditorProjectDocument document, Path sourceFile) {
        Path normalized = Objects.requireNonNull(sourceFile, "sourceFile").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException(UiMessages.text("share.music.missing_file",
                    Map.of("path", normalized.toString())));
        }
        String fileName = normalized.getFileName() == null ? "" : normalized.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        String ext;
        if (lower.endsWith(".wav")) ext = ".wav";
        else if (lower.endsWith(".ogg")) ext = ".ogg";
        else throw new IllegalArgumentException(UiMessages.text("share.music.unsupported_format"));

        String stem = fileName.substring(0, fileName.length() - ext.length());
        String defaultId = LevelShareService.sanitiseLocalKey(stem);
        String yes = "yes";
        String no = "no";

        EditorProjectMenu menu = host.menu();
        menu.showForm(UiMessages.text("share.music.confirm_title"), List.of(
                new EditorProjectMenu.Field("name", UiMessages.text("share.music.field_name"),
                        defaultId, MenuTextEditor.Mode.TEXT, 64),
                new EditorProjectMenu.Field("loop", UiMessages.text("share.music.field_loop"),
                        yes, List.of(yes, no))),
                UiMessages.text("share.music.confirm_submit"), values -> {
                    host.stopMusicPreview();
                    if (document.path() == null) {
                        throw new IllegalStateException(UiMessages.text("share.music.save_first"));
                    }
                    String localName = LevelShareService.sanitiseLocalKey(values.get("name"));
                    boolean loop = yes.equals(values.get("loop"));
                    String relativeAudioPath = "audio/" + localName + ext;
                    Path projectDir = document.path().toAbsolutePath().normalize().getParent();
                    Path destination = projectDir.resolve(relativeAudioPath).normalize();
                    try {
                        copyAudioIntoProject(normalized, destination);
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                    var track = new EditorProjectMedia.CustomTrack(localName, relativeAudioPath, loop);
                    EditorProjectMedia nextMedia = document.media().withTrack(track);
                    var nextMusic = new FullLevelExporter.ExportMusic.Track(
                            EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
                    host.applyMusicAndMedia(document, nextMusic, nextMedia);
                    host.status(UiMessages.text("share.music.updated", Map.of("music", track.localName())));
                    menu.close();
                });
        menu.setValueLabels("loop", Map.of(
                yes, UiMessages.text("share.form.yes"),
                no, UiMessages.text("share.form.no")));
        menu.setSubtitle(UiMessages.text("share.music.confirm_subtitle",
                Map.of("file", "audio/" + defaultId + ext)));
        menu.onClose(host::stopMusicPreview);
        try {
            host.previewCustomMusic(normalized, true);
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            menu.setStatusLine(failure.getMessage() == null ? "" : failure.getMessage(),
                    EditorProjectMenu.Tone.WARNING);
        }
    }

    /** Opens the sprite files menu with file browsers and previews for PNG and {@code .ogfsprite}. */
    public void openSpriteFiles() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        EditorProjectMenu menu = host.menu();
        String initialDir = document.path() != null
                ? document.path().toAbsolutePath().normalize().getParent().toString()
                : host.exportsDirectory().toAbsolutePath().normalize().toString();
        menu.showActions(UiMessages.text("share.sprites.title"), List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.import_png"),
                        UiMessages.text("share.sprites.import_png_note"),
                        () -> menu.openPathBrowser(initialDir, true,
                                UiMessages.text("share.sprites.browse_png_title"),
                                UiMessages.text("share.sprites.browse_png_hint"),
                                this::openPngImportPreview)),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.import"),
                        UiMessages.text("share.sprites.import_note"),
                        () -> menu.openPathBrowser(initialDir, true,
                                UiMessages.text("share.sprites.browse_sprite_title"),
                                UiMessages.text("share.sprites.browse_sprite_hint"),
                                this::openSpriteFilePreviewFromPath)),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.export"),
                        UiMessages.text("share.sprites.export_note"),
                        () -> openExportSpritesForm(document))));
    }

    /**
     * Opens the interactive PNG import preview showing live quantised pixels, frames found,
     * colours before and after, dither on/off, cell size, scale, and transparency before adding.
     */
    public void openPngImportPreview(Path pngFile) {
        Objects.requireNonNull(pngFile, "pngFile");
        host.finishPendingEdits();
        host.requireDocument();
        Path normalized = pngFile.toAbsolutePath().normalize();
        final byte[] pngBytes;
        final SpritePictures.ImportPreview initial;
        try {
            SpritePictures.inspectHeader(normalized);
            pngBytes = Files.readAllBytes(normalized);
            initial = SpritePictures.importPng(pngBytes, SpritePictures.ImportOptions.defaults());
        } catch (IOException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        }

        String rawName = normalized.getFileName() == null ? "Sprite" : normalized.getFileName().toString();
        String defaultName = rawName.toLowerCase(Locale.ROOT).endsWith(".png")
                ? rawName.substring(0, rawName.length() - 4) : rawName;
        if (defaultName.isBlank()) defaultName = "Sprite";

        AtomicReference<SpritePictures.ImportPreview> previewRef = new AtomicReference<>(initial);
        EditorProjectMenu menu = host.menu();

        List<String> cellChoices = List.of("auto", "single", "16", "24", "32", "48", "64");
        List<String> scaleChoices = List.of("1", "2", "3", "4");
        List<String> ditherChoices = List.of("off", "on");
        List<String> transChoices = List.of("alpha", "corner");

        menu.showForm(UiMessages.text("share.png.title"), List.of(
                new EditorProjectMenu.Field("name", UiMessages.text("share.png.field_name"),
                        defaultName, MenuTextEditor.Mode.TEXT, 64),
                new EditorProjectMenu.Field("cell", UiMessages.text("share.png.field_cell"),
                        "auto", cellChoices),
                new EditorProjectMenu.Field("scale", UiMessages.text("share.png.field_scale"),
                        "1", scaleChoices),
                new EditorProjectMenu.Field("dither", UiMessages.text("share.png.field_dither"),
                        "off", ditherChoices),
                new EditorProjectMenu.Field("trans", UiMessages.text("share.png.field_transparency"),
                        "alpha", transChoices)),
                UiMessages.text("share.png.submit"), values -> {
                    try {
                        host.importPicture(previewRef.get(), values.get("name"));
                        menu.close();
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                });

        menu.setValueLabels("cell", Map.of(
                "auto", UiMessages.text("share.png.cell_auto",
                        Map.of("width", initial.detectedCellWidth(), "height", initial.detectedCellHeight())),
                "single", UiMessages.text("share.png.cell_single"),
                "16", "16x16",
                "24", "24x24",
                "32", "32x32",
                "48", "48x48",
                "64", "64x64"));
        menu.setValueLabels("scale", Map.of("1", "1x", "2", "2x", "3", "3x", "4", "4x"));
        menu.setValueLabels("dither", Map.of(
                "off", UiMessages.text("share.png.dither_off"),
                "on", UiMessages.text("share.png.dither_on")));
        menu.setValueLabels("trans", Map.of(
                "alpha", UiMessages.text("share.png.trans_auto"),
                "corner", UiMessages.text("share.png.trans_corner")));

        applyPngPreviewToMenu(menu, initial);
        menu.onValueChanged((key, value) -> {
            if ("name".equals(key)) return;
            Map<String, String> current = menu.values();
            SpritePictures.ImportOptions nextOpts = buildPngOptions(current);
            try {
                SpritePictures.ImportPreview updated = SpritePictures.importPng(pngBytes, nextOpts);
                previewRef.set(updated);
                applyPngPreviewToMenu(menu, updated);
            } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
                menu.report(failure);
            }
        });
    }

    private static void applyPngPreviewToMenu(EditorProjectMenu menu, SpritePictures.ImportPreview preview) {
        menu.setSubtitle(UiMessages.text("share.png.subtitle", Map.of(
                "frames", preview.frames().size(),
                "width", preview.frameWidth(),
                "height", preview.frameHeight(),
                "before", preview.distinctSourceColors(),
                "after", preview.paletteColorsUsed())));
        menu.setStatusLine(UiMessages.text("share.png.status_ready"), EditorProjectMenu.Tone.SUCCESS);
        String caption = preview.frameWidth() + "x" + preview.frameHeight()
                + " · " + preview.paletteColorsUsed() + "/15";
        menu.setPreviewImage(preview.renderFrame(0), caption);
    }

    private static SpritePictures.ImportOptions buildPngOptions(Map<String, String> values) {
        String cell = values.getOrDefault("cell", "auto");
        SpritePictures.SheetMode sheetMode = switch (cell) {
            case "auto" -> new SpritePictures.SheetMode.AutoSheet();
            case "single" -> new SpritePictures.SheetMode.Single();
            default -> {
                int size = Integer.parseInt(cell);
                yield new SpritePictures.SheetMode.Grid(size, size);
            }
        };
        int scale = Integer.parseInt(values.getOrDefault("scale", "1"));
        boolean dither = "on".equals(values.get("dither"));
        SpritePictures.Transparency transparency = "corner".equals(values.get("trans"))
                ? new SpritePictures.Transparency.Corner(SpritePictures.CornerPosition.TOP_LEFT)
                : new SpritePictures.Transparency.Auto();
        return SpritePictures.ImportOptions.defaults()
                .withSheetMode(sheetMode)
                .withScale(scale)
                .withOrderedDither(dither)
                .withTransparency(transparency);
    }

    private void openSpriteFilePreviewFromPath(Path spritePath) {
        try {
            SpriteFile loaded = SpriteFile.read(spritePath);
            String fileName = spritePath.getFileName() == null
                    ? spritePath.toString() : spritePath.getFileName().toString();
            openSpriteFilePreview(loaded, fileName);
        } catch (IOException failure) {
            throw new IllegalStateException(failure.getMessage(), failure);
        }
    }

    /** Shows sprite thumbnails from a parsed {@code .ogfsprite} file before adding them to the project. */
    public void openSpriteFilePreview(SpriteFile spriteFile, String sourceName) {
        Objects.requireNonNull(spriteFile, "spriteFile");
        host.finishPendingEdits();
        host.requireDocument();
        EditorProjectMenu menu = host.menu();
        int count = spriteFile.library().creations().size();
        String label = (sourceName == null || sourceName.isBlank()) ? "sprites.ogfsprite" : sourceName;

        menu.showActions(UiMessages.text("share.sprites.preview_title"), List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.preview_add"),
                        UiMessages.text("share.sprites.preview_subtitle", Map.of("count", count, "file", label)),
                        () -> {
                            try {
                                host.importSpriteFile(spriteFile);
                                menu.close();
                            } catch (IOException failure) {
                                throw new IllegalStateException(failure.getMessage(), failure);
                            }
                        }),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.preview_cancel"),
                        UiMessages.text("share.result.done_note"),
                        menu::close)));
        menu.setPrimaryAction(0);
        menu.setSubtitle(UiMessages.text("share.sprites.preview_subtitle", Map.of("count", count, "file", label)));
        PixelImage thumbnails = SpriteFile.renderThumbnailSheet(spriteFile.library());
        menu.setPreviewImage(thumbnails, UiMessages.text("share.import.sprite_facts", Map.of("count", count)));
    }

    private void openExportSpritesForm(EditorProjectDocument document) {
        EditorProjectMenu menu = host.menu();
        if (document.creations().creations().isEmpty()) {
            menu.setStatusLine(UiMessages.text("share.sprites.none_to_export"), EditorProjectMenu.Tone.WARNING);
            return;
        }
        String defaultName = LevelShareService.sanitiseFileName(document.metadata().name());
        SharePreferences.Snapshot prefs = host.preferences().load();
        menu.showForm(UiMessages.text("share.sprites.export"), List.of(
                new EditorProjectMenu.Field("name", UiMessages.text("share.sprites.field_name"),
                        defaultName, MenuTextEditor.Mode.TEXT, 96),
                new EditorProjectMenu.Field("author", UiMessages.text("share.form.field_author"),
                        prefs.lastAuthor(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", UiMessages.text("share.form.field_description"),
                        "", MenuTextEditor.Mode.TEXT, 240)),
                UiMessages.text("share.sprites.export_submit"), values -> {
                    try {
                        String safeName = LevelShareService.sanitiseFileName(values.get("name"));
                        Path out = host.exportsDirectory().resolve(safeName + SpriteFile.EXTENSION);
                        String desc = values.get("description");
                        if (desc == null || desc.isBlank()) desc = safeName;
                        SpriteFile file = new SpriteFile(values.get("author"), desc, document.creations());
                        Path written = SpriteFile.write(out, file);
                        host.status(UiMessages.text("share.sprites.exported_status",
                                Map.of("file", written.getFileName().toString())));
                        menu.close();
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                });
        PixelImage thumbnails = SpriteFile.renderThumbnailSheet(document.creations());
        menu.setPreviewImage(thumbnails, UiMessages.text("share.import.sprite_facts",
                Map.of("count", document.creations().creations().size())));
    }

    private static void copyAudioIntoProject(Path source, Path destination) throws IOException {
        if (source.equals(destination)) return;
        Files.createDirectories(destination.getParent());
        Path temp = Files.createTempFile(destination.getParent(), ".audio-copy-", ".tmp");
        boolean moved = false;
        try {
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temp);
        }
    }

    private static MenuDetailsScreen.Content buildChecklistDetails(LevelShareCheck.Report report) {
        List<MenuDetailsScreen.Row> rows = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        for (LevelShareCheck.Issue issue : report.issues()) {
            String severity = issue.severity().displayLabel();
            rows.add(new MenuDetailsScreen.Row(severity, issue.summary() + " " + issue.nextStep()));
            body.append(severity).append(": ").append(issue.summary())
                    .append('\n').append(issue.nextStep()).append("\n\n");
        }
        return new MenuDetailsScreen.Content(
                UiMessages.text("share.check.title"),
                "",
                UiMessages.text("share.check.subtitle", Map.of("count", report.errors().size())),
                MenuDetailsScreen.Tone.ERROR,
                List.of(new MenuDetailsScreen.Section(UiMessages.text("share.check.title"), rows, false)),
                body.toString().strip(),
                List.of(),
                "");
    }

    private static MenuDetailsScreen.Content buildResultDetails(LevelShareService.ShareResult result, String gameName) {
        LevelShareService.ShareInfo info = result.info();
        List<MenuDetailsScreen.Row> rows = List.of(
                new MenuDetailsScreen.Row(UiMessages.text("share.form.field_title"), info.title()),
                new MenuDetailsScreen.Row(UiMessages.text("share.form.field_author"), info.author()),
                new MenuDetailsScreen.Row(UiMessages.text("share.form.field_description"), info.description()),
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_game"), gameName),
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_remix"),
                        info.remixAllowed()
                                ? UiMessages.text("share.result.remix_allowed")
                                : UiMessages.text("share.result.remix_locked")),
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_engine"), info.engineVersion()),
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_friend"),
                        UiMessages.text("share.result.friend_hint")),
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_file"), result.outputJar().toString()));
        return new MenuDetailsScreen.Content(
                UiMessages.text("share.result.title"),
                "",
                UiMessages.text("share.result.friend_hint"),
                MenuDetailsScreen.Tone.SUCCESS,
                List.of(new MenuDetailsScreen.Section(UiMessages.text("share.result.details_section"), rows, false)),
                UiMessages.text("share.result.friend_hint") + "\n\n" + result.outputJar(),
                List.of(),
                "");
    }

    private static String projectKey(EditorProjectDocument document, boolean bundle) {
        String base = document.path() != null
                ? document.path().getFileName().toString()
                : LevelShareService.sanitiseFileName(document.metadata().name());
        return bundle ? "bundle:" + base : "level:" + base;
    }

    /** Human-readable localized music name (never raw numeric {@code stock:129}). */
    static String describeMusic(FullLevelExporter.ExportMusic music, GameId gameId) {
        if (music instanceof FullLevelExporter.ExportMusic.Stock stock) {
            for (RomSoundCatalog.Entry entry : stockMusicEntries(gameId)) {
                if (entry.engineId() == stock.id()) {
                    return entry.title();
                }
            }
            return UiMessages.text("share.music.stock_fallback", Map.of("id", stock.id()));
        }
        var track = (FullLevelExporter.ExportMusic.Track) music;
        return EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner())
                ? track.localName()
                : track.owner() + ":" + track.localName();
    }

    private static List<RomSoundCatalog.Entry> stockMusicEntries(GameId gameId) {
        if (gameId == null) return List.of();
        try {
            return RomSoundCatalog.music(gameId.code());
        } catch (IllegalArgumentException unsupportedGame) {
            return List.of();
        }
    }

    private sealed interface MusicRowTarget permits MusicRowTarget.None, MusicRowTarget.Stock, MusicRowTarget.Custom {
        record None() implements MusicRowTarget { }
        record Stock(int engineId) implements MusicRowTarget { }
        record Custom(EditorProjectMedia.CustomTrack track) implements MusicRowTarget { }
    }
}
