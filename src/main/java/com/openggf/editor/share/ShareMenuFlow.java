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
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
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
    /** Source sample rate and frame count of a decoded custom audio track. */
    public record AudioTiming(int sourceRate, int sourceFrames) {
        public double durationSeconds() {
            return sourceRate <= 0 ? 0.0 : (double) sourceFrames / sourceRate;
        }
    }

    /** Stock music grouping for the Level music list. */
    public enum MusicGroup { ZONES, BOSSES, JINGLES }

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
        /** A playable file was written. */
        default void levelShared() { }
        default boolean canPlayAsFriend() { return false; }
        default void playAsFriend(Path installedJar, String modId, String localKey) throws IOException {
            throw new UnsupportedOperationException("Play as friend is unavailable");
        }
        default int[] currentViewCenter() { return null; }
        default void previewStockMusic(int engineId) { }
        default void previewCustomMusic(Path audioFile, boolean loop) throws IOException { }
        default boolean previewCustomMusic(Path audioFile, boolean loop, long loopStartFrame,
                                           OptionalLong loopEndFrame, boolean joinPreview,
                                           Consumer<String> onError, Runnable onReady) {
            try {
                previewCustomMusic(audioFile, loop);
                if (onReady != null) onReady.run();
                return true;
            } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
                if (onError != null) onError.accept(ShareUserMessages.toUserMessage(failure));
                return true;
            }
        }
        default Optional<AudioTiming> probeAudioTiming(Path audioFile) { return Optional.empty(); }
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
            throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(saveFailed), saveFailed);
        }
        List<Path> ordered = document.metadata().campaign().resolve(document.path());
        GameModule module = host.currentModule();
        var store = new EditorProjectStore();
        List<LevelShareCheck.Issue> combined = new ArrayList<>();
        List<EditorProjectDocument> acts = new ArrayList<>(ordered.size());
        for (Path projectPath : ordered) {
            try {
                EditorProjectDocument act = store.open(projectPath);
                acts.add(act);
                LevelShareCheck.Report actReport = LevelShareCheck.check(act, module);
                for (LevelShareCheck.Issue issue : actReport.issues()) {
                    combined.add(LevelShareCheck.forBundleLevel(act.metadata().name(), issue));
                }
            } catch (IOException unreadable) {
                String name = projectPath.getFileName() == null
                        ? projectPath.toString() : projectPath.getFileName().toString();
                combined.add(LevelShareCheck.unreadableBundleProject(name, ShareUserMessages.toUserMessage(unreadable)));
            }
        }
        LevelShareCheck.Report report = LevelShareCheck.bundleReport(acts, combined);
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
                        document.metadata().startX(), document.metadata().startY(), host.currentModule()));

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
                host.levelShared();
                String savedSummary = description == null || description.isBlank() ? title.strip() : description.strip();
                prefs.save(snapshot.remember(projectKey,
                        new SharePreferences.Entry(title.strip(), author.strip(), savedSummary, allowRemix)));
                showShareResult(result, false);
            } catch (IOException failure) {
                throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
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
            PixelImage retaken;
            if (coverView.equals(value)) {
                int[] view = host.currentViewCenter();
                if (view != null && view.length >= 2) {
                    retaken = LevelCoverGenerator.renderAtView(document.level(), view[0], view[1], host.currentModule());
                } else {
                    retaken = LevelCoverGenerator.render(document.level(), cx, cy, host.currentModule());
                }
            } else {
                retaken = LevelCoverGenerator.render(document.level(), cx, cy, host.currentModule());
            }
            coverRef.set(retaken);
            menu.setPreviewImage(retaken, UiMessages.text("share.form.cover_caption"));
        });
        String subtitle = bundle
                ? UiMessages.text("share.form.bundle_subtitle", Map.of("count", bundleProjects.size(), "game", gameName))
                : UiMessages.text("share.form.subtitle", Map.of("game", gameName));
        String artSummary = report.travelsSummary();
        String helpText = artSummary.isEmpty()
                ? UiMessages.text("share.form.help")
                : UiMessages.text("share.form.help") + "\n"
                        + UiMessages.text("share.result.details_travels") + ": " + artSummary;
        menu.setHelp(subtitle, helpText);
        if (report.warnings().isEmpty()) {
            menu.setStatusLine(artSummary.isEmpty()
                    ? UiMessages.text("share.form.check_passed")
                    : UiMessages.text("share.form.check_passed_with_art", Map.of("art", artSummary)),
                    EditorProjectMenu.Tone.SUCCESS);
        } else {
            menu.setStatusLine(artSummary.isEmpty()
                    ? UiMessages.text("share.form.warnings_status", Map.of("count", report.warnings().size()))
                    : UiMessages.text("share.form.warnings_with_art",
                            Map.of("count", report.warnings().size(), "art", artSummary)),
                    EditorProjectMenu.Tone.WARNING);
        }
    }

    /** Shows the post-share result page with cover picture, Play as a friend, Add to my mods, Show file, and Done. */
    public void showShareResult(LevelShareService.ShareResult result, boolean installed) {
        EditorProjectMenu menu = host.menu();
        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        if (host.canPlayAsFriend()) {
            actions.add(new EditorProjectMenu.Action(
                    UiMessages.text("share.result.play_as_friend"),
                    UiMessages.text("share.result.play_as_friend_note"),
                    () -> installSharedResult(result, false, true)));
        }
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.result.add_to_mods"),
                UiMessages.text("share.result.add_to_mods_note"),
                () -> installSharedResult(result, false, false)));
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

    private void installSharedResult(LevelShareService.ShareResult result, boolean allowReplaceDifferent,
                                     boolean playAfterInstall) {
        try {
            LevelShareService.InstallResult installResult = shareService.installToMods(
                    result.outputJar(), host.modsDirectory(), allowReplaceDifferent);
            host.modInstalled(installResult.installedJar());
            if (playAfterInstall) {
                host.menu().close();
                host.playAsFriend(installResult.installedJar(), installResult.modId(), result.localKey());
                return;
            }
            host.status(UiMessages.text("share.result.status_installed"));
            showShareResult(result, true);
        } catch (LevelShareService.InstallConflictException conflict) {
            showInstallConflict(result, conflict, playAfterInstall);
        } catch (IOException failure) {
            throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
        }
    }

    private void showInstallConflict(LevelShareService.ShareResult result,
                                     LevelShareService.InstallConflictException conflict,
                                     boolean playAfterInstall) {
        EditorProjectMenu menu = host.menu();
        menu.showActions(UiMessages.text("share.conflict.title"), List.of(
                new EditorProjectMenu.Action(
                        UiMessages.text("share.conflict.keep"),
                        UiMessages.text("share.conflict.keep_note"),
                        () -> showShareResult(result, false)),
                new EditorProjectMenu.Action(
                        UiMessages.text("share.conflict.replace"),
                        UiMessages.text("share.conflict.replace_note"),
                        () -> installSharedResult(result, true, playAfterInstall))));
        menu.setSubtitle(conflict.getMessage());
        menu.setStatusLine(conflict.getMessage(), EditorProjectMenu.Tone.WARNING);
    }

    /**
     * Opens the per-level music picker grouped into Your music, Zones and acts, Bosses, and
     * Jingles and menus, marking the current choice, offering "Same as the original level", and
     * decoding custom track previews off the main thread.
     */
    public void openLevelMusic() {
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        EditorProjectMenu menu = host.menu();

        List<EditorProjectMenu.Action> actions = new ArrayList<>();
        List<MusicRowTarget> targets = new ArrayList<>();
        Map<Integer, String> headings = new java.util.LinkedHashMap<>();
        int currentRowIndex = -1;
        int initialSelected = 0;

        FullLevelExporter.ExportMusic activeMusic = document.metadata().music();
        GameId gameId = document.metadata().gameId();
        int originalStockId = resolveOriginalLevelMusicId(document, host.currentModule());

        headings.put(0, UiMessages.text("share.music.group.custom"));
        actions.add(new EditorProjectMenu.Action(
                UiMessages.text("share.music.add_own"),
                UiMessages.text("share.music.add_own_note"),
                () -> openAddOwnMusicBrowser(document)));
        targets.add(new MusicRowTarget.None());

        if (originalStockId >= 0) {
            String origName = describeMusic(new FullLevelExporter.ExportMusic.Stock(originalStockId), gameId);
            actions.add(new EditorProjectMenu.Action(
                    UiMessages.text("share.music.same_as_original"),
                    UiMessages.text("share.music.same_as_original_note", Map.of("track", origName)),
                    () -> {
                        host.stopMusicPreview();
                        var nextMusic = new FullLevelExporter.ExportMusic.Stock(originalStockId);
                        host.applyMusicAndMedia(document, nextMusic, document.media());
                        host.status(UiMessages.text("share.music.updated", Map.of("music", origName)));
                        menu.close();
                    }));
            targets.add(new MusicRowTarget.Stock(originalStockId));
        }

        for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
            int rowIndex = actions.size();
            boolean isCurrent = activeMusic instanceof FullLevelExporter.ExportMusic.Track selected
                    && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(selected.owner())
                    && selected.localName().equals(track.localName());
            if (isCurrent) {
                currentRowIndex = rowIndex;
                initialSelected = rowIndex;
            }
            Path trackFile = resolveProjectTrackPath(document, track);
            int timingRate = trackFile == null ? 44_100
                    : host.probeAudioTiming(trackFile).map(AudioTiming::sourceRate).orElse(44_100);
            String note = describeCustomTrackNote(track, timingRate,
                    trackFile == null ? Optional.empty() : host.probeAudioTiming(trackFile));
            actions.add(new EditorProjectMenu.Action(
                    track.label(),
                    note,
                    () -> {
                        if (trackFile != null && Files.isRegularFile(trackFile, LinkOption.NOFOLLOW_LINKS)) {
                            openCustomTrackOptions(document, trackFile, track);
                        } else {
                            host.stopMusicPreview();
                            var music = new FullLevelExporter.ExportMusic.Track(
                                    EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
                            host.applyMusicAndMedia(document, music, document.media());
                            host.status(UiMessages.text("share.music.updated", Map.of("music", track.label())));
                            menu.close();
                        }
                    }));
            targets.add(new MusicRowTarget.Custom(track));
        }

        List<RomSoundCatalog.Entry> zones = new ArrayList<>();
        List<RomSoundCatalog.Entry> bosses = new ArrayList<>();
        List<RomSoundCatalog.Entry> jingles = new ArrayList<>();
        for (RomSoundCatalog.Entry entry : stockMusicEntries(gameId)) {
            switch (classifyStockTrack(entry)) {
                case ZONES -> zones.add(entry);
                case BOSSES -> bosses.add(entry);
                case JINGLES -> jingles.add(entry);
            }
        }

        int foundZone = appendStockGroup(actions, targets, headings, document, menu,
                UiMessages.text("share.music.group.zones"), zones, activeMusic);
        if (foundZone >= 0 && currentRowIndex < 0) {
            currentRowIndex = foundZone;
            initialSelected = foundZone;
        }
        int foundBoss = appendStockGroup(actions, targets, headings, document, menu,
                UiMessages.text("share.music.group.bosses"), bosses, activeMusic);
        if (foundBoss >= 0 && currentRowIndex < 0) {
            currentRowIndex = foundBoss;
            initialSelected = foundBoss;
        }
        int foundJingle = appendStockGroup(actions, targets, headings, document, menu,
                UiMessages.text("share.music.group.jingles"), jingles, activeMusic);
        if (foundJingle >= 0 && currentRowIndex < 0) {
            currentRowIndex = foundJingle;
            initialSelected = foundJingle;
        }

        menu.showActions(UiMessages.text("share.music.title"), actions, initialSelected);
        headings.forEach(menu::setActionHeading);
        if (currentRowIndex >= 0) {
            menu.setActionBadge(currentRowIndex, UiMessages.text("share.music.current_tag"));
        }
        menu.setSubtitle(UiMessages.text("share.music.subtitle",
                Map.of("music", describeMusic(activeMusic, gameId, document.media()))));
        menu.setStatusLine(UiMessages.text("share.music.preview_status"), EditorProjectMenu.Tone.INFO);
        menu.onSelectionChanged(index -> previewMusicRow(document, targets, index));
        menu.onClose(host::stopMusicPreview);
    }

    private int appendStockGroup(List<EditorProjectMenu.Action> actions,
                                 List<MusicRowTarget> targets,
                                 Map<Integer, String> headings,
                                 EditorProjectDocument document,
                                 EditorProjectMenu menu,
                                 String heading,
                                 List<RomSoundCatalog.Entry> entries,
                                 FullLevelExporter.ExportMusic activeMusic) {
        if (entries.isEmpty()) return -1;
        headings.put(actions.size(), heading);
        int matched = -1;
        for (RomSoundCatalog.Entry entry : entries) {
            int rowIndex = actions.size();
            if (activeMusic instanceof FullLevelExporter.ExportMusic.Stock selected
                    && selected.id() == entry.engineId()) {
                matched = rowIndex;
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
        return matched;
    }

    private void previewMusicRow(EditorProjectDocument document, List<MusicRowTarget> targets, int index) {
        if (index < 0 || index >= targets.size()) {
            host.stopMusicPreview();
            return;
        }
        MusicRowTarget target = targets.get(index);
        if (target instanceof MusicRowTarget.None) {
            host.stopMusicPreview();
            host.menu().setStatusLine(UiMessages.text("share.music.preview_status"), EditorProjectMenu.Tone.INFO);
        } else if (target instanceof MusicRowTarget.Stock stock) {
            host.previewStockMusic(stock.engineId());
            host.menu().setStatusLine(UiMessages.text("share.music.preview_status"), EditorProjectMenu.Tone.INFO);
        } else if (target instanceof MusicRowTarget.Custom custom) {
            Path file = resolveProjectTrackPath(document, custom.track());
            if (file == null) {
                host.stopMusicPreview();
                return;
            }
            EditorProjectMenu menu = host.menu();
            long gen = menu.generation();
            boolean readyNow = host.previewCustomMusic(
                    file,
                    custom.track().loop(),
                    custom.track().loopStartFrame(),
                    custom.track().loopEndFrame(),
                    false,
                    err -> {
                        if (menu.isOpen() && menu.generation() == gen) {
                            menu.setStatusLine(err, EditorProjectMenu.Tone.WARNING);
                        }
                    },
                    () -> {
                        if (menu.isOpen() && menu.generation() == gen) {
                            menu.setStatusLine(UiMessages.text("share.music.preview_status"), EditorProjectMenu.Tone.INFO);
                        }
                    });
            if (!readyNow) {
                menu.setStatusLine(UiMessages.text("share.music.loading_preview"), EditorProjectMenu.Tone.INFO);
            }
        }
    }

    private void openAddOwnMusicBrowser(EditorProjectDocument document) {
        host.stopMusicPreview();
        host.saveProjectFirst(() -> {
            EditorProjectDocument current = host.requireDocument();
            if (current.path() == null) {
                host.menu().report(new ShareUserMessages.UserFacingException(UiMessages.text("share.music.save_first")));
                return;
            }
            Path startDir = current.path().toAbsolutePath().normalize().getParent();
            host.menu().openPathBrowser(
                    startDir.toString(),
                    true,
                    UiMessages.text("share.music.browse_title"),
                    UiMessages.text("share.music.browse_hint"),
                    picked -> openCustomTrackOptions(current, picked, null));
        });
    }

    /** Entry point for a WAV/OGG file picked in the browser or dropped onto the window. */
    public void openDroppedMusic(Path audioFile) {
        Objects.requireNonNull(audioFile, "audioFile");
        host.finishPendingEdits();
        EditorProjectDocument document = host.requireDocument();
        if (document.path() == null) {
            host.saveProjectFirst(() -> openCustomTrackOptions(host.requireDocument(), audioFile, null));
            return;
        }
        openCustomTrackOptions(document, audioFile, null);
    }

    /** Opens the custom track options form with Track name, Loop, Loop from, Loop to, and Hear the join. */
    public void openCustomTrackOptions(EditorProjectDocument document, Path sourceFile,
                                       EditorProjectMedia.CustomTrack existing) {
        Path normalized = Objects.requireNonNull(sourceFile, "sourceFile").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.missing_file",
                    Map.of("path", normalized.getFileName() == null ? normalized.toString() : normalized.getFileName().toString())));
        }
        String fileName = normalized.getFileName() == null ? "" : normalized.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        String ext;
        if (lower.endsWith(".wav")) ext = ".wav";
        else if (lower.endsWith(".ogg")) ext = ".ogg";
        else throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.unsupported_format"));

        String stem = fileName.substring(0, fileName.length() - ext.length());
        String defaultDisplay = existing != null
                ? existing.label()
                : EditorProjectMedia.CustomTrack.suggestDisplayName(stem);
        String defaultId = existing != null ? existing.localName() : LevelShareService.sanitiseLocalKey(stem);
        boolean defaultLoop = existing == null || existing.loop();
        String yes = "yes";
        String no = "no";

        AtomicReference<AudioTiming> timingRef = new AtomicReference<>(
                host.probeAudioTiming(normalized).orElse(null));
        int initialRate = timingRef.get() == null ? 44_100 : timingRef.get().sourceRate();
        String initialFrom = existing != null && existing.loopStartFrame() > 0
                ? formatLoopTime(existing.loopStartFrame(), initialRate)
                : "0:00.00";
        String initialTo = existing != null && existing.loopEndFrame().isPresent()
                ? formatLoopTime(existing.loopEndFrame().getAsLong(), initialRate)
                : "";

        EditorProjectMenu menu = host.menu();
        menu.showForm(UiMessages.text("share.music.confirm_title"), List.of(
                new EditorProjectMenu.Field("name", UiMessages.text("share.music.field_name"),
                        defaultDisplay, MenuTextEditor.Mode.TEXT, 64),
                new EditorProjectMenu.Field("loop", UiMessages.text("share.music.field_loop"),
                        defaultLoop ? yes : no, List.of(yes, no)),
                new EditorProjectMenu.Field("loopFrom", UiMessages.text("share.music.field_loop_from"),
                        initialFrom, MenuTextEditor.Mode.TEXT, 16),
                new EditorProjectMenu.Field("loopTo", UiMessages.text("share.music.field_loop_to"),
                        initialTo, MenuTextEditor.Mode.TEXT, 16),
                new EditorProjectMenu.Field("hearJoin", UiMessages.text("share.music.hear_join"),
                        UiMessages.text("share.music.hear_join_hint"), MenuTextEditor.Mode.TEXT, 32)),
                UiMessages.text("share.music.confirm_submit"), values -> {
                    host.stopMusicPreview();
                    if (document.path() == null) {
                        throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.save_first"));
                    }
                    String editedName = values.get("name");
                    String friendlyName = (editedName == null || editedName.isBlank())
                            ? defaultDisplay : editedName.strip();
                    String localName = existing != null
                            ? existing.localName()
                            : LevelShareService.sanitiseLocalKey(friendlyName);
                    boolean loop = yes.equals(values.get("loop"));
                    AudioTiming currentTiming = host.probeAudioTiming(normalized).orElse(timingRef.get());
                    int rate = currentTiming == null ? 44_100 : currentTiming.sourceRate();
                    int totalFrames = currentTiming == null ? Integer.MAX_VALUE : currentTiming.sourceFrames();
                    long loopStartFrame = 0L;
                    OptionalLong loopEndFrame = OptionalLong.empty();
                    if (loop) {
                        loopStartFrame = parseLoopTimeToFrames(values.get("loopFrom"), rate);
                        String rawTo = values.get("loopTo");
                        if (rawTo != null && !rawTo.isBlank()) {
                            long parsedEnd = parseLoopTimeToFrames(rawTo, rate);
                            if (currentTiming != null) {
                                parsedEnd = Math.min(parsedEnd, totalFrames);
                            }
                            if (parsedEnd <= loopStartFrame) {
                                throw new ShareUserMessages.UserFacingException(
                                        UiMessages.text("share.music.invalid_loop_order"));
                            }
                            loopEndFrame = OptionalLong.of(parsedEnd);
                        } else if (currentTiming != null && loopStartFrame >= totalFrames) {
                            throw new ShareUserMessages.UserFacingException(
                                    UiMessages.text("share.music.invalid_loop_order"));
                        }
                    }
                    String relativeAudioPath = "audio/" + localName + ext;
                    Path projectDir = document.path().toAbsolutePath().normalize().getParent();
                    Path destination = projectDir.resolve(relativeAudioPath).normalize();
                    try {
                        copyAudioIntoProject(normalized, destination);
                    } catch (IOException failure) {
                        throw new ShareUserMessages.UserFacingException(
                                ShareUserMessages.toUserMessage(failure), failure);
                    }
                    var track = new EditorProjectMedia.CustomTrack(
                            localName, relativeAudioPath, loop, loopStartFrame, loopEndFrame,
                            1.0f, false, existing == null ? null : existing.overrideStockMusicId(),
                            friendlyName);
                    EditorProjectMedia nextMedia = document.media().withTrack(track);
                    var nextMusic = new FullLevelExporter.ExportMusic.Track(
                            EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
                    host.applyMusicAndMedia(document, nextMusic, nextMedia);
                    host.status(UiMessages.text("share.music.updated", Map.of("music", track.label())));
                    menu.close();
                });

        menu.setValueLabels("loop", Map.of(
                yes, UiMessages.text("share.form.yes"),
                no, UiMessages.text("share.form.no")));
        updateLoopEndLabel(menu, timingRef.get());

        menu.setFieldStepper("loopFrom", (cur, dir) -> {
            AudioTiming t = host.probeAudioTiming(normalized).orElse(timingRef.get());
            int rate = t == null ? 44_100 : t.sourceRate();
            int total = t == null ? 600 * rate : t.sourceFrames();
            return stepLoopTime(cur, dir, rate, total, false);
        });
        menu.setFieldStepper("loopTo", (cur, dir) -> {
            AudioTiming t = host.probeAudioTiming(normalized).orElse(timingRef.get());
            int rate = t == null ? 44_100 : t.sourceRate();
            int total = t == null ? 600 * rate : t.sourceFrames();
            return stepLoopTime(cur, dir, rate, total, true);
        });

        long formGen = menu.generation();
        menu.setFieldAction("hearJoin", () -> {
            Map<String, String> current = menu.values();
            if (!yes.equals(current.get("loop"))) {
                menu.setStatusLine(UiMessages.text("share.music.no_loop_join"), EditorProjectMenu.Tone.WARNING);
                return;
            }
            AudioTiming t = host.probeAudioTiming(normalized).orElse(timingRef.get());
            int rate = t == null ? 44_100 : t.sourceRate();
            long startFrame = parseLoopTimeToFrames(current.get("loopFrom"), rate);
            String rawTo = current.get("loopTo");
            OptionalLong endFrame = OptionalLong.empty();
            if (rawTo != null && !rawTo.isBlank()) {
                long parsedEnd = parseLoopTimeToFrames(rawTo, rate);
                if (parsedEnd <= startFrame) {
                    throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_loop_order"));
                }
                endFrame = OptionalLong.of(parsedEnd);
            } else if (t != null && startFrame >= t.sourceFrames()) {
                throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_loop_order"));
            }
            boolean ready = host.previewCustomMusic(normalized, true, startFrame, endFrame, true,
                    err -> {
                        if (menu.isOpen() && menu.generation() == formGen) {
                            menu.setStatusLine(err, EditorProjectMenu.Tone.WARNING);
                        }
                    },
                    () -> {
                        if (menu.isOpen() && menu.generation() == formGen) {
                            AudioTiming loaded = host.probeAudioTiming(normalized).orElse(null);
                            if (loaded != null) {
                                timingRef.set(loaded);
                                updateLoopEndLabel(menu, loaded);
                            }
                            menu.setStatusLine(UiMessages.text("share.music.hear_join_hint"), EditorProjectMenu.Tone.INFO);
                        }
                    });
            if (!ready) {
                menu.setStatusLine(UiMessages.text("share.music.loading_preview"), EditorProjectMenu.Tone.INFO);
            }
        });

        menu.setSubtitle(UiMessages.text("share.music.confirm_subtitle",
                Map.of("file", "audio/" + defaultId + ext)));
        menu.onClose(host::stopMusicPreview);

        long initialStart = existing != null ? existing.loopStartFrame() : 0L;
        OptionalLong initialEnd = existing != null ? existing.loopEndFrame() : OptionalLong.empty();
        boolean readyNow = host.previewCustomMusic(normalized, defaultLoop, initialStart, initialEnd, false,
                err -> {
                    if (menu.isOpen() && menu.generation() == formGen) {
                        menu.setStatusLine(err, EditorProjectMenu.Tone.WARNING);
                    }
                },
                () -> {
                    if (menu.isOpen() && menu.generation() == formGen) {
                        AudioTiming loaded = host.probeAudioTiming(normalized).orElse(null);
                        if (loaded != null) {
                            timingRef.set(loaded);
                            updateLoopEndLabel(menu, loaded);
                        }
                    }
                });
        if (!readyNow) {
            menu.setStatusLine(UiMessages.text("share.music.loading_preview"), EditorProjectMenu.Tone.INFO);
        }
    }

    private static void updateLoopEndLabel(EditorProjectMenu menu, AudioTiming timing) {
        if (timing != null && timing.sourceRate() > 0 && timing.sourceFrames() > 0) {
            menu.setValueLabels("loopTo", Map.of("",
                    UiMessages.text("share.music.loop_end_full",
                            Map.of("time", formatLoopTime(timing.sourceFrames(), timing.sourceRate())))));
        }
    }

    private static Path resolveProjectTrackPath(EditorProjectDocument document, EditorProjectMedia.CustomTrack track) {
        if (document.path() == null) return null;
        return document.path().toAbsolutePath().normalize().getParent()
                .resolve(track.assetPath()).normalize();
    }

    private static String describeCustomTrackNote(EditorProjectMedia.CustomTrack track, int rate,
                                                  Optional<AudioTiming> timing) {
        if (track.loop() && (track.loopStartFrame() > 0 || track.loopEndFrame().isPresent())) {
            String start = formatLoopTime(track.loopStartFrame(), rate);
            String end = track.loopEndFrame().isPresent()
                    ? formatLoopTime(track.loopEndFrame().getAsLong(), rate)
                    : timing.map(t -> formatLoopTime(t.sourceFrames(), t.sourceRate())).orElse("--:--.--");
            return UiMessages.text("share.music.custom_loop_range", Map.of("start", start, "end", end));
        }
        return UiMessages.text("share.music.custom_note", Map.of("loop", Boolean.toString(track.loop())));
    }

    private static int resolveOriginalLevelMusicId(EditorProjectDocument document, GameModule module) {
        if (module != null && module.getZoneRegistry() != null && module.getZoneRegistry().getZoneCount() > 0) {
            int zone = Math.clamp(document.metadata().sourceZone(), 0, module.getZoneRegistry().getZoneCount() - 1);
            int actCount = module.getZoneRegistry().getActCount(zone);
            if (actCount > 0) {
                int act = Math.clamp(document.metadata().sourceAct(), 0, actCount - 1);
                var ref = module.getZoneRegistry().getMusicReference(zone, act);
                if (ref instanceof com.openggf.game.MusicReference.Stock stock && stock.musicId() >= 0) {
                    return stock.musicId();
                }
            }
        }
        List<RomSoundCatalog.Entry> entries = stockMusicEntries(document.metadata().gameId());
        for (RomSoundCatalog.Entry entry : entries) {
            if (classifyStockTrack(entry) == MusicGroup.ZONES) {
                return entry.engineId();
            }
        }
        return entries.isEmpty() ? -1 : entries.getFirst().engineId();
    }

    /** Formats a source frame offset as {@code m:ss.hh} (minutes:seconds.hundredths). */
    public static String formatLoopTime(long frames, int sampleRate) {
        if (sampleRate <= 0 || frames <= 0) return "0:00.00";
        long hundredths = Math.round((frames * 100.0) / sampleRate);
        long minutes = hundredths / 6000;
        long seconds = (hundredths % 6000) / 100;
        long centis = hundredths % 100;
        return String.format(Locale.ROOT, "%d:%02d.%02d", minutes, seconds, centis);
    }

    /** Parses {@code m:ss.hh} (or {@code m:ss} / {@code ss.hh}) into source sample frames. */
    public static long parseLoopTimeToFrames(String text, int sampleRate) {
        if (text == null || text.isBlank()) return 0L;
        String trimmed = text.strip();
        double seconds;
        try {
            int colon = trimmed.indexOf(':');
            if (colon >= 0) {
                String minPart = trimmed.substring(0, colon);
                String secPart = trimmed.substring(colon + 1);
                if (secPart.indexOf(':') >= 0) {
                    throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_time"));
                }
                int mins = Integer.parseInt(minPart);
                double secs = Double.parseDouble(secPart);
                if (mins < 0 || !Double.isFinite(secs) || secs < 0.0 || secs >= 60.0) {
                    throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_time"));
                }
                seconds = mins * 60.0 + secs;
            } else {
                seconds = Double.parseDouble(trimmed);
                if (!Double.isFinite(seconds) || seconds < 0.0) {
                    throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_time"));
                }
            }
        } catch (NumberFormatException bad) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.music.invalid_time"), bad);
        }
        return Math.max(0L, Math.round(seconds * sampleRate));
    }

    /** Steps a {@code m:ss.hh} loop time by ±0.25 seconds, clamped within {@code [0, totalFrames]}. */
    public static String stepLoopTime(String current, int direction, int sampleRate,
                                      int totalFrames, boolean allowBlank) {
        int rate = Math.max(8_000, sampleRate);
        long stepFrames = Math.max(1L, rate / 4L);
        long currentFrames;
        if (current == null || current.isBlank()) {
            currentFrames = allowBlank ? totalFrames : 0L;
        } else {
            currentFrames = parseLoopTimeToFrames(current, rate);
        }
        long next = currentFrames + direction * stepFrames;
        if (allowBlank && next >= totalFrames) {
            return "";
        }
        long clamped = Math.clamp(next, 0L, Math.max(0L, totalFrames));
        return formatLoopTime(clamped, rate);
    }

    /** Classifies a stock ROM music entry into Zones &amp; acts, Bosses, or Jingles &amp; menus. */
    public static MusicGroup classifyStockTrack(RomSoundCatalog.Entry entry) {
        String name = entry.name().toUpperCase(Locale.ROOT);
        if (name.contains("BOSS") || name.contains("KNUCKLES") || name.contains("SUPER_SONIC")
                || name.equals("FZ") || name.equals("DDZ")) {
            return MusicGroup.BOSSES;
        }
        if (name.contains("TITLE") || name.contains("OPTIONS") || name.contains("ENDING")
                || name.contains("CREDITS") || name.contains("GOT_THROUGH") || name.contains("ACT_CLEAR")
                || name.contains("EXTRA_LIFE") || name.contains("GAME_OVER") || name.contains("CONTINUE")
                || name.contains("DROWNING") || name.contains("UNDERWATER")
                || name.equals("EMERALD") || name.equals("CHAOS_EMERALD") || name.equals("GOT_EMERALD")
                || name.contains("INVINC") || name.contains("RESULTS") || name.contains("MENU")
                || name.contains("DATA_SELECT") || name.contains("CLEAR") || name.contains("SPEED")
                || name.contains("TIMEOVER") || name.contains("FANFARE") || name.contains("LOGO")
                || name.contains("INTRO") || name.contains("OUTRO") || name.contains("WARP")
                || name.contains("JINGLE") || name.contains("VOICE")) {
            return MusicGroup.JINGLES;
        }
        return MusicGroup.ZONES;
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
            throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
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
                        throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
                    }
                });

        menu.setValueLabels("cell", Map.of(
                "auto", UiMessages.text("share.png.cell_auto"),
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
                menu.report(new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure));
            }
        });
    }

    private static void applyPngPreviewToMenu(EditorProjectMenu menu, SpritePictures.ImportPreview preview) {
        int scale = Math.max(1, preview.scale());
        int foundW = Math.max(1, (preview.detectedCellWidth() + scale - 1) / scale);
        int foundH = Math.max(1, (preview.detectedCellHeight() + scale - 1) / scale);
        String subtitle = (foundW == preview.frameWidth() && foundH == preview.frameHeight())
                ? UiMessages.text("share.png.subtitle", Map.of(
                        "frames", preview.frames().size(),
                        "foundWidth", foundW,
                        "foundHeight", foundH,
                        "before", preview.distinctSourceColors(),
                        "after", preview.paletteColorsUsed()))
                : UiMessages.text("share.png.subtitle_padded", Map.of(
                        "frames", preview.frames().size(),
                        "foundWidth", foundW,
                        "foundHeight", foundH,
                        "spriteWidth", preview.frameWidth(),
                        "spriteHeight", preview.frameHeight(),
                        "before", preview.distinctSourceColors(),
                        "after", preview.paletteColorsUsed()));
        menu.setSubtitle(subtitle);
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
            throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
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
                                throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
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
                        throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(failure), failure);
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
        String artSummary = report.travelsSummary();
        if (!artSummary.isEmpty()) {
            String artLabel = UiMessages.text("share.result.details_travels");
            rows.add(new MenuDetailsScreen.Row(artLabel, artSummary));
            body.append(artLabel).append(": ").append(artSummary).append("\n\n");
        }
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
        List<MenuDetailsScreen.Row> rows = new ArrayList<>();
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.form.field_title"), info.title()));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.form.field_author"), info.author()));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.form.field_description"), info.description()));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_game"), gameName));
        String artSummary = result.checkReport().travelsSummary();
        if (!artSummary.isEmpty()) {
            rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_travels"), artSummary));
        }
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_remix"),
                info.remixAllowed()
                        ? UiMessages.text("share.result.remix_allowed")
                        : UiMessages.text("share.result.remix_locked")));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_engine"), info.engineVersion()));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_friend"),
                UiMessages.text("share.result.friend_hint")));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("share.result.details_file"), result.outputJar().toString()));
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
        return describeMusic(music, gameId, EditorProjectMedia.EMPTY);
    }

    static String describeMusic(FullLevelExporter.ExportMusic music, GameId gameId, EditorProjectMedia media) {
        if (music instanceof FullLevelExporter.ExportMusic.Stock stock) {
            for (RomSoundCatalog.Entry entry : stockMusicEntries(gameId)) {
                if (entry.engineId() == stock.id()) {
                    return entry.title();
                }
            }
            return UiMessages.text("share.music.stock_fallback", Map.of("id", stock.id()));
        }
        var track = (FullLevelExporter.ExportMusic.Track) music;
        if (EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner())) {
            EditorProjectMedia.CustomTrack found = media == null ? null : media.findTrack(track.localName());
            return found != null ? found.label() : EditorProjectMedia.CustomTrack.suggestDisplayName(track.localName());
        }
        return track.owner() + ":" + track.localName();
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
