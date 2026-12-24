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
import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Interactive editor menu flows for sharing a single level, sharing a multi-level campaign bundle,
 * picking custom WAV/OGG music for a level, and importing/exporting {@code .ogfsprite} files.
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
        void status(String message);
        default void modInstalled(Path installedJar) { }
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

    /** One-step "Share level": runs the level check first, then asks only for title, author, summary and remix. */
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
                    combined.add(new LevelShareCheck.Issue(issue.severity(),
                            act.metadata().name() + ": " + issue.summary(), issue.nextStep()));
                }
            } catch (IOException unreadable) {
                combined.add(new LevelShareCheck.Issue(LevelShareCheck.Severity.ERROR,
                        projectPath.getFileName() + ": " + unreadable.getMessage(),
                        "Save a valid project file at that path or remove it from the campaign order."));
            }
        }
        LevelShareCheck.Report report = new LevelShareCheck.Report(combined);
        if (!report.canShare()) {
            showCheckFailure(report);
            return;
        }
        showShareForm(document, ordered, report);
    }

    private void showCheckFailure(LevelShareCheck.Report report) {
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
        List<EditorProjectMenu.Field> fields = List.of(
                new EditorProjectMenu.Field("title", UiMessages.text("share.form.field_title"),
                        defaults.title(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("author", UiMessages.text("share.form.field_author"),
                        defaults.author(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", UiMessages.text("share.form.field_description"),
                        defaults.description(), MenuTextEditor.Mode.TEXT, 240),
                new EditorProjectMenu.Field("remix", UiMessages.text("share.form.field_remix"),
                        defaults.allowRemix() ? yesValue : noValue, List.of(yesValue, noValue)));

        String gameName = gameLabel(document.metadata().gameId());
        String formTitle = bundle ? UiMessages.text("share.form.bundle_title") : UiMessages.text("share.form.title");
        String submitLabel = bundle ? UiMessages.text("share.form.bundle_submit") : UiMessages.text("share.form.submit");
        menu.showForm(formTitle, fields, submitLabel, values -> {
            String title = values.get("title");
            String author = values.get("author");
            String description = values.get("description");
            boolean allowRemix = yesValue.equals(values.get("remix"));
            String fileName = LevelShareService.sanitiseFileName(title) + ".jar";
            Path outputJar = host.exportsDirectory().resolve(fileName);
            var request = new LevelShareService.ShareRequest(title, author, description, allowRemix, outputJar);
            try {
                LevelShareService.ShareResult result = bundle
                        ? shareService.shareBundle(bundleProjects, request, host.currentModule())
                        : shareService.shareLevel(document, request, host.currentModule());
                prefs.save(snapshot.remember(projectKey,
                        new SharePreferences.Entry(title, author, description, allowRemix)));
                showShareResult(result, false);
            } catch (IOException failure) {
                throw new IllegalStateException(failure.getMessage(), failure);
            }
        });
        menu.setValueLabels("remix", Map.of(
                yesValue, UiMessages.text("share.form.yes"),
                noValue, UiMessages.text("share.form.no")));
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

    /** Shows the post-share result page with Add to my mods, Show file (when supported), and Done. */
    public void showShareResult(LevelShareService.ShareResult result, boolean installed) {
        EditorProjectMenu menu = host.menu();
        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.result.add_to_mods"),
                UiMessages.text("share.result.add_to_mods_note"),
                () -> {
                    try {
                        LevelShareService.InstallResult installResult =
                                shareService.installToMods(result.outputJar(), host.modsDirectory());
                        host.modInstalled(installResult.installedJar());
                        host.status(UiMessages.text("share.result.status_installed"));
                        showShareResult(result, true);
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                }));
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
        String fileName = result.outputJar().getFileName() == null
                ? result.outputJar().toString() : result.outputJar().getFileName().toString();
        String sizeText = EditorCampaignExportService.formatBytes(result.jarBytes());
        menu.setSubtitle(UiMessages.text("share.result.subtitle", Map.of("file", fileName, "size", sizeText)));
        String gameName = gameLabel(result.info().game());
        if (installed) {
            menu.setStatusLine(UiMessages.text("share.result.status_installed"), EditorProjectMenu.Tone.SUCCESS);
        } else {
            menu.setStatusLine(UiMessages.text("share.result.status", Map.of("game", gameName)),
                    EditorProjectMenu.Tone.SUCCESS);
        }
        menu.setDetailsContent(buildResultDetails(result, gameName));
    }

    /** Opens the per-level music picker (stock track or custom WAV/OGG file inside the project folder). */
    public void openLevelMusic() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        EditorProjectMenu menu = host.menu();
        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.music.attach"),
                UiMessages.text("share.music.attach_note"),
                () -> openAttachMusicForm(document)));
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.music.use_stock"),
                UiMessages.text("share.music.use_stock_note"),
                () -> openStockMusicForm(document)));
        for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
            actions.add(new EditorProjectMenu.Action(
                    track.localName(),
                    track.assetPath(),
                    () -> {
                        var music = new FullLevelExporter.ExportMusic.Track(
                                EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
                        host.applyMusicAndMedia(document, music, document.media());
                        host.status(UiMessages.text("share.music.updated", Map.of("music", track.localName())));
                        menu.close();
                    }));
        }
        menu.showActions(UiMessages.text("share.music.title"), actions);
        menu.setSubtitle(UiMessages.text("share.music.subtitle",
                Map.of("music", describeMusic(document.metadata().music()))));
    }

    private void openAttachMusicForm(EditorProjectDocument document) {
        EditorProjectMenu menu = host.menu();
        String yes = "yes";
        String no = "no";
        menu.showForm(UiMessages.text("share.music.attach_title"), List.of(
                new EditorProjectMenu.Field("id", UiMessages.text("share.music.field_id"),
                        "theme", MenuTextEditor.Mode.TEXT, 64),
                new EditorProjectMenu.Field("path", UiMessages.text("share.music.field_path"),
                        "audio/theme.ogg", MenuTextEditor.Mode.PATH, 512),
                new EditorProjectMenu.Field("loop", UiMessages.text("share.music.field_loop"),
                        yes, List.of(yes, no))),
                UiMessages.text("share.music.attach_submit"), values -> {
                    String id = values.get("id").strip().toLowerCase(Locale.ROOT);
                    String path = values.get("path").strip().replace('\\', '/');
                    boolean loop = yes.equals(values.get("loop"));
                    var track = new EditorProjectMedia.CustomTrack(id, path, loop);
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
    }

    private void openStockMusicForm(EditorProjectDocument document) {
        EditorProjectMenu menu = host.menu();
        int initial = document.metadata().music() instanceof FullLevelExporter.ExportMusic.Stock stock
                ? stock.id() : 0x81;
        menu.showForm(UiMessages.text("share.music.stock_title"), List.of(
                new EditorProjectMenu.Field("stockId", UiMessages.text("share.music.field_stock_id"),
                        Integer.toString(initial), MenuTextEditor.Mode.INTEGER, 10)),
                UiMessages.text("share.music.stock_submit"), values -> {
                    int id;
                    try {
                        id = Integer.parseInt(values.get("stockId").strip());
                    } catch (NumberFormatException invalid) {
                        throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.invalid_integer_for_1r56zj9",
                                Map.of("value0", "stockId")));
                    }
                    var nextMusic = new FullLevelExporter.ExportMusic.Stock(id);
                    host.applyMusicAndMedia(document, nextMusic, document.media());
                    host.status(UiMessages.text("share.music.updated", Map.of("music", "stock:" + id)));
                    menu.close();
                });
    }

    /** Opens the .ogfsprite import/export submenu. */
    public void openSpriteFiles() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        EditorProjectMenu menu = host.menu();
        menu.showActions(UiMessages.text("share.sprites.title"), List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.import"),
                        UiMessages.text("share.sprites.import_note"),
                        this::openImportSpritesForm),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.sprites.export"),
                        UiMessages.text("share.sprites.export_note"),
                        () -> openExportSpritesForm(document))));
    }

    private void openImportSpritesForm() {
        EditorProjectMenu menu = host.menu();
        menu.showForm(UiMessages.text("share.sprites.import"), List.of(
                new EditorProjectMenu.Field("path", UiMessages.text("share.sprites.field_path"),
                        "sprites/custom.ogfsprite", MenuTextEditor.Mode.PATH)),
                UiMessages.text("share.sprites.import_submit"), values -> {
                    try {
                        SpriteFile loaded = SpriteFile.read(Path.of(values.get("path").strip()));
                        host.importSpriteFile(loaded);
                        host.status(UiMessages.text("share.sprites.imported_status",
                                Map.of("count", loaded.library().creations().size())));
                        menu.close();
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                });
    }

    private void openExportSpritesForm(EditorProjectDocument document) {
        EditorProjectMenu menu = host.menu();
        if (document.creations().creations().isEmpty()) {
            menu.setStatusLine(UiMessages.text("share.sprites.none_to_export"), EditorProjectMenu.Tone.WARNING);
            return;
        }
        String suggested = host.exportsDirectory()
                .resolve(LevelShareService.sanitiseFileName(document.metadata().name()) + SpriteFile.EXTENSION)
                .toString();
        SharePreferences.Snapshot prefs = host.preferences().load();
        menu.showForm(UiMessages.text("share.sprites.export"), List.of(
                new EditorProjectMenu.Field("path", UiMessages.text("share.sprites.field_path"),
                        suggested, MenuTextEditor.Mode.PATH),
                new EditorProjectMenu.Field("author", UiMessages.text("share.form.field_author"),
                        prefs.lastAuthor(), MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", UiMessages.text("share.form.field_description"),
                        document.metadata().name(), MenuTextEditor.Mode.TEXT, 240)),
                UiMessages.text("share.sprites.export_submit"), values -> {
                    try {
                        SpriteFile file = new SpriteFile(values.get("author"), values.get("description"),
                                document.creations());
                        Path written = SpriteFile.write(Path.of(values.get("path").strip()), file);
                        host.status(UiMessages.text("share.sprites.exported_status",
                                Map.of("file", written.getFileName().toString())));
                        menu.close();
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure.getMessage(), failure);
                    }
                });
    }

    private static MenuDetailsScreen.Content buildChecklistDetails(LevelShareCheck.Report report) {
        List<MenuDetailsScreen.Row> rows = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        for (LevelShareCheck.Issue issue : report.issues()) {
            rows.add(new MenuDetailsScreen.Row(issue.severity().name(), issue.summary() + " " + issue.nextStep()));
            body.append(issue.severity().name()).append(": ").append(issue.summary())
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
                new MenuDetailsScreen.Row(UiMessages.text("share.result.details_file"), result.outputJar().toString()));
        return new MenuDetailsScreen.Content(
                UiMessages.text("share.result.title"),
                "",
                result.outputJar().toString(),
                MenuDetailsScreen.Tone.SUCCESS,
                List.of(new MenuDetailsScreen.Section(UiMessages.text("share.result.details_section"), rows, false)),
                result.outputJar().toString(),
                List.of(),
                "");
    }

    private static String projectKey(EditorProjectDocument document, boolean bundle) {
        String base = document.path() != null
                ? document.path().getFileName().toString()
                : LevelShareService.sanitiseFileName(document.metadata().name());
        return bundle ? "bundle:" + base : "level:" + base;
    }

    private static String describeMusic(FullLevelExporter.ExportMusic music) {
        if (music instanceof FullLevelExporter.ExportMusic.Stock stock) {
            return "stock:" + stock.id();
        }
        var track = (FullLevelExporter.ExportMusic.Track) music;
        return EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner())
                ? track.localName()
                : track.owner() + ":" + track.localName();
    }

    private static String gameLabel(GameId game) {
        return switch (game.code()) {
            case "s1" -> UiMessages.text("editor.editor_project_workspace.sonic_1_1t0f5st");
            case "s2" -> UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su");
            case "s3k" -> UiMessages.text("launch.value.sonic_3_k");
            case "scd" -> UiMessages.text("editor.project.sonic_cd");
            default -> UiMessages.text("import.ui.standalone");
        };
    }
}
