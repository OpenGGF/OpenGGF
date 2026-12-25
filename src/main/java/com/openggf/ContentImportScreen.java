package com.openggf;

import com.openggf.platform.EngineThreads;

import com.openggf.i18n.UiMessages;
import com.openggf.ContentImportService.PreparedImport;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.share.LevelShareService;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.game.GameId;
import com.openggf.game.MasterTitleScreen.ModManagerView;
import com.openggf.game.MenuDetailsScreen;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuStyle;
import com.openggf.game.MenuTextEditor;
import com.openggf.graphics.PixelFont;
import com.openggf.isolation.SharedLevelCard;
import com.openggf.isolation.SharedLevels;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.openggf.platform.Keys.GLFW_KEY_DOWN;
import static com.openggf.platform.Keys.GLFW_KEY_LEFT;
import static com.openggf.platform.Keys.GLFW_KEY_RIGHT;
import static com.openggf.platform.Keys.GLFW_KEY_UP;

/**
 * Shared import landing page. The host queues GLFW drops and calls this screen on
 * its update thread; bounded file inspection runs on an owned virtual task.
 */
public final class ContentImportScreen implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(ContentImportScreen.class.getName());
    private static final int ACTION_TOP = 138;
    private static final int ROW_HEIGHT = 18;
    private static int rowHeight() { return Math.max(ROW_HEIGHT, MenuChrome.compactLineHeight() + 8); }
    private static final int BROWSE_TOP = 165;
    private static int statusY() { return Math.min(193, MenuStyle.footerTop() - MenuChrome.compactLineHeight() - 3); }
    private static int actionTop() { return Math.min(ACTION_TOP, statusY() - 4 - 3 * rowHeight()); }
    private static int browseTop() { return Math.min(BROWSE_TOP, statusY() - rowHeight() - 4); }

    /** The host retains its normal unsaved-project and mod activation boundaries. */
    public interface Host {
        void openProject(EditorProjectDocument candidate);
        default void openNativeProject(com.openggf.editor.project.NativeEditorProjectPackage candidate) {
            throw new UnsupportedOperationException("This editor cannot open native projects");
        }
        void importLevel(ModLevelDefinition level, GameId game);
        void modInstalled(Path installedPath);
        default void importSprites(com.openggf.editor.share.SpriteFile spriteFile) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.import.needs_project"));
        }
        default void importSprites(com.openggf.editor.share.SpriteFile spriteFile, Path source) {
            importSprites(spriteFile);
        }
        default void importPicture(com.openggf.editor.share.SpritePictures.ImportPreview preview, Path source) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.import.needs_project"));
        }
        default void importAudio(Path source) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.import.needs_project"));
        }
        default boolean allowedToInstallMods() { return true; }
        default boolean isGameMediaAvailable(GameId game) { return true; }
        default void playSharedLevel(Path installedPath, String modId, String localKey, GameId game) {
            modInstalled(installedPath);
        }
        default void sharedLevelAdded(Path installedPath) {
            modInstalled(installedPath);
        }
        /** Shows a package that is not a shared level where mods are run. */
        default void openMod(Path source) { throw new UnsupportedOperationException("This host reads packages itself"); }
        /** Plays a level that this process never opened. */
        default void playIsolated(Path file, SharedLevelCard card) {
            throw new UnsupportedOperationException("This host reads packages itself");
        }
        default void closed() { }
    }

    private enum InstallMode { REGULAR_MOD, SHARED_PLAY_NOW, SHARED_ADD_ONLY }

    @FunctionalInterface interface Inspection { PreparedImport inspect(Path path) throws Exception; }
    @FunctionalInterface interface Installation { Path install(PreparedImport candidate) throws IOException; }

    private final Inspection inspection;
    private final Installation installation;
    private final Installation sharedLevelInstallation;
    private final Host host;
    private final Executor worker;
    private final EditorProjectMenu menu = new EditorProjectMenu();
    private PendingInspection pending;
    private PendingInstallation installing;
    private PreparedImport candidate;
    private GameId selectedGame;
    private MenuDetailsScreen details;
    private String error;
    private String lastPath = "";
    private int selected;
    private int width = 320;
    private int ticks;
    private boolean open;
    /** What to do with a shared level as soon as it is read, when the player asked for that already. */
    private InstallMode wish;
    private boolean mediaAvailable;
    private int mediaChecked;
    /** The game that this page was opened for, in a process of its own. */
    private ModManagerView session;
    private int pointerX = -1, pointerY = -1;
    /** A game was over with the player still running, which is not meant for the page behind it. */
    private boolean leaving;
    private String directions = UiMessages.text("menu.contentimportscreen.arrows"), accept = UiMessages.text("menu.contentimportscreen.enter"), back = UiMessages.text("menu.contentimportscreen.esc"), detailsHint = "F1";
    private boolean controller;

    public ContentImportScreen(ContentImportService service, Host host) {
        this(Objects.requireNonNull(service, "service")::inspect, service::installMod,
                service::installSharedLevel, host,
                command -> EngineThreads.start("content-import-worker", command));
    }

    ContentImportScreen(Inspection inspection, Installation installation, Host host, Executor worker) {
        this(inspection, installation, installation, host, worker);
    }

    ContentImportScreen(Inspection inspection, Installation installation, Installation sharedLevelInstallation,
                        Host host, Executor worker) {
        this.inspection = Objects.requireNonNull(inspection, "inspection");
        this.installation = Objects.requireNonNull(installation, "installation");
        this.sharedLevelInstallation = Objects.requireNonNull(sharedLevelInstallation, "sharedLevelInstallation");
        this.host = Objects.requireNonNull(host, "host");
        this.worker = Objects.requireNonNull(worker, "worker");
    }

    public void open() {
        if (installing != null) { open = true; return; }
        discardPrepared();
        menu.close(); details = null; error = null; selected = 0; ticks = 0; open = true;
        wish = null;
    }

    /** Plays a finished file, or adds it to the mods, the way a friend's copy would be. */
    public void openShared(Path file, boolean play) {
        drop(List.of(file));
        wish = play ? InstallMode.SHARED_PLAY_NOW : InstallMode.SHARED_ADD_ONLY;
    }

    /** Shows this game until it is over. The page closes with it. */
    public void show(ModManagerView game) {
        session = game;
        session.suppressInputUntilNeutral();
        open = true;
    }

    /** The game shown by {@link #show}, or null. */
    public ModManagerView session() { return session; }

    private void updateSession(InputHandler input) {
        var pointer = MenuInput.pointer(input, width, 224);
        int x = pointer.inside() ? pointer.x() - sessionMargin(width) : -1, y = pointer.inside() ? pointer.y() : -1;
        session.pointer(x, y, x != pointerX || y != pointerY, pointer.leftPressed(), pointer.rightPressed(), pointer.wheel());
        pointerX = x;
        pointerY = y;
        session.update(input);
        if (session.consumeCloseRequested()) {
            close();
            leaving = true;
        }
    }

    private static boolean directionHeld(InputHandler input) {
        return java.util.stream.IntStream.of(GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_UP, GLFW_KEY_DOWN).anyMatch(input::isKeyDown)
                || (input.logical().player1().heldMask() & (AbstractPlayableSprite.INPUT_LEFT | AbstractPlayableSprite.INPUT_RIGHT
                | AbstractPlayableSprite.INPUT_UP | AbstractPlayableSprite.INPUT_DOWN)) != 0;
    }

    static int sessionMargin(int width) { return Math.max(0, (width - 320) / 2); }

    public boolean isOpen() { return open; }
    /** Whether {@link #update} must see the input before anything else does. */
    public boolean takesInput() { return open || leaving; }
    public boolean busy() { return pending != null || installing != null; }
    public boolean installing() { return installing != null; }
    public boolean capturesText() { return open && menu.capturesText(); }
    public String error() { return error; }

    record PreviewBox(int x, int y, int width, int height) { }

    com.openggf.platform.image.PixelImage previewImage() {
        if (!open || menu.isOpen() || details != null || candidate == null) return null;
        return candidate.previewImage();
    }

    private boolean canPlaySharedLevelNow() {
        return candidate != null && candidate.isSharedEditorLevel()
                && candidate.sharedInstallStatus() != ContentImportService.SharedInstallStatus.CONFLICT_NON_EDITOR
                && mediaAvailable;
    }

    /** Looks for the ROM again every half second, so that putting it in its folder is enough. */
    private void checkMedia(boolean now) {
        if (candidate == null || !now && ticks - mediaChecked < 30) return;
        mediaChecked = ticks;
        mediaAvailable = candidate.suggestedGame().map(host::isGameMediaAvailable).orElse(true);
    }

    /** Whether the reviewed file is of no use before its game's ROM is there. */
    private boolean needsMedia() {
        return candidate != null && !mediaAvailable && (candidate.isSharedEditorLevel() || candidate.isUnplayable()
                || candidate.kind() == ContentImportService.Kind.PROJECT);
    }

    private record Action(String label, Runnable run) { }

    /** What the reviewed file can be used for, the first being the suggestion. */
    private List<Action> candidateActions() {
        var actions = new java.util.ArrayList<Action>(4);
        // The editor reads the ROM of the level's game, as the game itself does.
        boolean remixable = candidate.canRemix() && mediaAvailable;
        var remix = new Action(UiMessages.text("share.import.action_remix"), this::confirmRemix);
        if (candidate.isUnplayable()) {
            if (mediaAvailable) actions.add(remix);
        } else if (candidate.isSharedEditorLevel()) {
            var status = candidate.sharedInstallStatus();
            if (status != ContentImportService.SharedInstallStatus.CONFLICT_NON_EDITOR) {
                boolean update = status == ContentImportService.SharedInstallStatus.UPDATE_AVAILABLE;
                if (canPlaySharedLevelNow()) actions.add(new Action(
                        UiMessages.text(update ? "share.import.update_and_play" : "share.import.play_now"),
                        () -> confirmSharedLevel(InstallMode.SHARED_PLAY_NOW)));
                actions.add(new Action(UiMessages.text(update ? "share.import.update_only"
                        : status == ContentImportService.SharedInstallStatus.SAME_BYTES ? "share.import.already_in_mods"
                        : "share.result.add_to_mods"), () -> confirmSharedLevel(InstallMode.SHARED_ADD_ONLY)));
            }
            if (remixable) actions.add(remix);
        } else {
            if (!needsMedia()) actions.add(new Action(actionLabel(), this::confirm));
            if (remixable) actions.add(remix);
            actions.add(new Action(UiMessages.text("import.ui.browse_another_file"), this::browse));
        }
        actions.add(new Action(UiMessages.text("import.ui.cancel"), () -> {
            close();
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
        }));
        return actions;
    }

    private int candidateActionCount() { return candidate == null ? 1 : candidateActions().size(); }

    private boolean compactCandidateLayout() {
        return candidate != null && (candidate.isSharedEditorLevel() || candidateActionCount() >= 4);
    }

    private int candidateButtonPitch() {
        if (compactCandidateLayout()) {
            return Math.max(15, MenuChrome.compactLineHeight() + 2);
        }
        return rowHeight();
    }

    private int candidateButtonHeight() {
        if (compactCandidateLayout()) {
            return candidateButtonPitch() - 1;
        }
        return rowHeight() - 3;
    }

    private int candidateActionTop() {
        if (compactCandidateLayout()) {
            return statusY() - 2 - candidateActionCount() * candidateButtonPitch();
        }
        return actionTop();
    }

    private int candidateCardTop() {
        return Math.max(compactCandidateLayout() ? 45 : 49, 34 + MenuChrome.compactLineHeight() + 2);
    }

    PreviewBox previewBox(int renderWidth) {
        com.openggf.platform.image.PixelImage img = previewImage();
        if (img == null) return null;
        int w = Math.max(320, renderWidth);
        int topBase = candidateActionTop();
        int cardTop = candidateCardTop();
        int boxH = Math.max(24, (topBase - 2) - cardTop - 8);
        int boxW = Math.min(w >= 360 ? 96 : 76, Math.max(36, boxH * 4 / 3));
        int boxX = w - 16 - boxW;
        int boxY = cardTop + 4;
        double scale = Math.min((double) boxW / Math.max(1, img.getWidth()),
                (double) boxH / Math.max(1, img.getHeight()));
        int fitW = Math.max(1, (int) Math.round(img.getWidth() * scale));
        int fitH = Math.max(1, (int) Math.round(img.getHeight() * scale));
        return new PreviewBox(boxX + (boxW - fitW) / 2, boxY + (boxH - fitH) / 2, fitW, fitH);
    }

    /** Update-thread entry point, including replacement drops while a candidate is open. */
    public void drop(List<Path> paths) {
        if (installing != null) {
            report(new ShareUserMessages.UserFacingException(UiMessages.text("import.ui.an_installation_is_in_progress_wait_before_dropping_another_file")));
            return;
        }
        open();
        if (paths == null || paths.size() != 1 || paths.getFirst() == null) {
            report(new ShareUserMessages.UserFacingException(UiMessages.text("import.ui.drop_one_file_or_level_folder_at_a_time")));
            return;
        }
        Path source = paths.getFirst();
        lastPath = source.toString();
        var request = new PendingInspection(source, inspection);
        pending = request;
        try { worker.execute(request); }
        catch (RuntimeException failure) {
            request.cancel(); pending = null; report(failure);
        }
    }

    /** Owns every open frame, including the frame that closes or hands off this screen. */
    public boolean update(InputHandler input) {
        if (!open) return leaving = leaving && directionHeld(input);
        leaving = false;
        Objects.requireNonNull(input, "input");
        ticks++;
        if (session != null) { updateSession(input); return true; }
        checkMedia(false);
        directions = MenuInput.directionLabel(input); accept = MenuInput.confirmLabel(input);
        back = MenuInput.backLabel(input); detailsHint = MenuInput.detailsLabel(input);
        controller = MenuInput.controller(input);
        // A drop or Browse confirmation cannot also activate a just-prepared payload.
        if (publishInspection() || publishInstallation()) { MenuInput.consumeText(input); return true; }
        if (menu.isOpen()) { menu.update(input); return true; }
        if (details != null) {
            if (details.update(input)) details = null;
            return true;
        }
        MenuInput.consumeText(input);
        if (installing != null) {
            if (MenuInput.details(input)) details = new MenuDetailsScreen(UiMessages.text("import.ui.import_details"), fullDetails());
            return true;
        }
        if (MenuInput.back(input)) {
            if (pending != null || candidate != null) {
                discardPrepared(); error = null; selected = 0;
            } else close();
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return true;
        }
        if (MenuInput.details(input)) {
            details = new MenuDetailsScreen(UiMessages.text("import.ui.import_details"), fullDetails());
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            return true;
        }
        if (pending != null) return true;
        int previous = selected;
        int count = candidateActionCount();
        selected = Math.min(selected, count - 1);
        if (MenuInput.up(input)) selected = Math.floorMod(selected - 1, count);
        if (MenuInput.down(input)) selected = (selected + 1) % count;
        var pointer = MenuInput.pointer(input, width, 224);
        if (pointer.inside()) selected = Math.clamp(selected - pointer.wheel(), 0, count - 1);
        boolean clicked = false;
        int topBase = candidateActionTop();
        int pitch = candidateButtonPitch();
        int btnHeight = candidateButtonHeight();
        for (int i = 0; i < count; i++) {
            int top = candidate == null ? browseTop() : topBase + i * pitch;
            if (pointer.over(12, top, width - 24, candidate == null ? rowHeight() - 1 : btnHeight) && pointer.leftPressed()) {
                selected = i; clicked = true;
            }
        }
        if (previous != selected) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        if (MenuInput.accept(input) || clicked) {
            if (candidate == null) browse();
            else candidateActions().get(selected).run().run();
        }
        return true;
    }

    private boolean publishInspection() {
        if (pending == null) return false;
        Finished result = pending.take();
        if (result == null) return false;
        pending = null;
        if (result.failure() != null) report(result.failure());
        else {
            candidate = result.candidate();
            selectedGame = candidate.suggestedGame().orElse(null);
            selected = 0;
            checkMedia(true);
            if (candidate.isOtherMod()) { openOtherMod(); return true; }
            var asked = wish;
            wish = null;
            // Anything unexpected about the file stays on this page and says so.
            if (asked == InstallMode.SHARED_PLAY_NOW && canPlaySharedLevelNow()) { playFile(); return true; }
            if (asked == InstallMode.SHARED_ADD_ONLY && candidate.isSharedEditorLevel()
                    && candidate.sharedInstallStatus() != ContentImportService.SharedInstallStatus.CONFLICT_NON_EDITOR) {
                confirmSharedLevel(InstallMode.SHARED_ADD_ONLY);
                return true;
            }
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        }
        return true;
    }

    private void openOtherMod() {
        PreparedImport other = candidate;
        candidate = null;
        open = false;
        try {
            host.openMod(other.source());
            host.closed();
        } catch (IllegalArgumentException | IllegalStateException failure) {
            open = true;
            report(failure);
        } finally {
            closeLease(other);
        }
    }

    /** Plays the file itself, without keeping it. */
    private void playFile() {
        PreparedImport chosen = candidate;
        candidate = null;
        try {
            host.playIsolated(chosen.source(), chosen.card().orElseThrow());
        } catch (IllegalArgumentException | IllegalStateException failure) {
            report(failure);
        } finally {
            closeLease(chosen);
        }
    }

    private boolean publishInstallation() {
        if (installing == null) return false;
        Installed result = installing.take();
        if (result == null) return false;
        installing = null;
        if (result.failure() != null) { report(result.failure()); return true; }
        if (result.mode() != InstallMode.REGULAR_MOD) {
            open = false;
            try {
                var level = result.level();
                if (result.mode() != InstallMode.SHARED_PLAY_NOW) host.sharedLevelAdded(result.path());
                else if (level.card() != null) host.playIsolated(result.path(), level.card());
                else host.playSharedLevel(result.path(), level.modId(), level.localKey(), level.game());
                if (!open) host.closed();
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            } catch (IllegalArgumentException | IllegalStateException | java.io.UncheckedIOException
                     | com.openggf.game.modzone.ModZoneRegistrationException | com.openggf.mods.code.ModRegistrationException failure) {
                open = true;
                report(failure);
            }
            return true;
        }
        open = false;
        try { host.modInstalled(result.path()); host.closed(); MenuFeedback.emit(MenuFeedback.Cue.CONFIRM); }
        catch (RuntimeException failure) {
            open = true;
            report(new IllegalStateException(UiMessages.text("import.installed_followup_error", java.util.Map.of("file", result.path().getFileName().toString(), "error", String.valueOf(failure.getMessage()))), failure));
        }
        return true;
    }

    private void browse() {
        menu.showForm(UiMessages.text("import.ui.browse_import_content"), List.of(new EditorProjectMenu.Field("path", UiMessages.text("import.ui.file_or_folder"),
                lastPath, MenuTextEditor.Mode.PATH)), UiMessages.text("import.ui.inspect_content"), values -> {
            String path = values.get("path");
            if (path.isBlank()) throw new IllegalArgumentException(UiMessages.text("import.ui.choose_a_file_or_level_folder"));
            drop(List.of(Path.of(path)));
        });
        menu.setSubtitle(UiMessages.text("import.ui.projects_level_json_level_zips_mod_jars"));
        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
    }

    private void confirmSharedLevel(InstallMode mode) {
        if (!host.allowedToInstallMods()) {
            report(new ShareUserMessages.UserFacingException(UiMessages.text("import.ui.install_mods_and_mutators_from_the_title_screen_this_editor_session_stays_open")));
            return;
        }
        PreparedImport accepted = candidate;
        candidate = null;
        selectedGame = null;
        error = null;
        var request = new PendingInstallation(accepted, sharedLevelInstallation, mode,
                new SharedLevel(accepted.sharedModId(), accepted.campaignLocalKey(),
                        accepted.suggestedGame().orElse(null), accepted.card().orElse(null)));
        installing = request;
        try { worker.execute(request); }
        catch (java.util.concurrent.RejectedExecutionException failure) {
            installing = null; closeLease(accepted); report(failure);
        }
    }

    private void confirm() {
        if (candidate.kind() == ContentImportService.Kind.MOD && !host.allowedToInstallMods()) {
            report(new ShareUserMessages.UserFacingException(UiMessages.text("import.ui.install_mods_and_mutators_from_the_title_screen_this_editor_session_stays_open")));
            return;
        }
        if (candidate.kind() == ContentImportService.Kind.LEVEL && selectedGame == null) {
            menu.showActions(UiMessages.text("import.ui.choose_level_game"), List.of(gameAction(UiMessages.text("editor.editor_project_workspace.sonic_1_1t0f5st"), GameId.S1),
                    gameAction(UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su"), GameId.S2), gameAction(UiMessages.text("editor.editor_project_workspace.sonic_3_knuckles_138eayj"), GameId.S3K)));
            menu.setSubtitle(UiMessages.text("import.ui.choose_the_rom_host_for_this_level"));
            return;
        }
        PreparedImport accepted = candidate;
        candidate = null;
        if (accepted.kind() == ContentImportService.Kind.MOD) {
            var request = new PendingInstallation(accepted, installation, InstallMode.REGULAR_MOD, null);
            installing = request;
            error = null;
            try { worker.execute(request); }
            catch (RuntimeException failure) {
                installing = null; closeLease(accepted); report(failure);
            }
            return;
        }
        if (accepted.kind() == ContentImportService.Kind.PROJECT && accepted.nativeProject().isPresent()) {
            openNativeProject(accepted);
            return;
        }
        if (accepted.kind() == ContentImportService.Kind.SPRITE
                || accepted.kind() == ContentImportService.Kind.PICTURE
                || accepted.kind() == ContentImportService.Kind.AUDIO) {
            importShareContent(accepted);
            return;
        }
        open = false;
        try {
            switch (accepted.kind()) {
                case PROJECT -> host.openProject(accepted.project());
                case LEVEL -> host.importLevel(accepted.level(), selectedGame);
                case MOD -> throw new IllegalStateException(UiMessages.text("menu.contentimportscreen.mod_installation_was_not_scheduled"));
            }
            host.closed();
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } catch (RuntimeException failure) {
            open = true; selected = 0; report(failure);
        } finally { closeLease(accepted); }
    }

    private void importShareContent(PreparedImport accepted) {
        open = false;
        try {
            if (accepted.kind() == ContentImportService.Kind.SPRITE) {
                host.importSprites(accepted.spriteFile(), accepted.source());
            } else if (accepted.kind() == ContentImportService.Kind.AUDIO) {
                host.importAudio(accepted.source());
            } else {
                host.importPicture(accepted.picturePreview(), accepted.source());
            }
            host.closed();
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException
                 | java.io.UncheckedIOException failure) {
            open = true;
            selected = 0;
            report(failure);
        } finally {
            closeLease(accepted);
        }
    }

    private void confirmRemix() {
        PreparedImport accepted = candidate;
        candidate = null;
        open = false;
        LevelShareService.RemixResult remix = null;
        try {
            Path remixDir = com.openggf.platform.PlatformRuntime.storage().runtimePath("projects/remixes");
            remix = accepted.openRemix(remixDir);
            host.openProject(remix.document());
            host.closed();
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } catch (IOException | IllegalArgumentException | IllegalStateException
                 | UnsupportedOperationException | java.io.UncheckedIOException failure) {
            open = true; selected = 0;
            if (remix != null) remix.discard();
            report(accepted.isUnplayable() && failure instanceof LevelShareService.RemixRefusedException refused
                    && !refused.disallowedByAuthor()
                    ? new ShareUserMessages.UserFacingException(UiMessages.text("share.import.nothing_to_edit")) : failure);
        } finally { closeLease(accepted); }
    }

    private void openNativeProject(PreparedImport accepted) {
        open = false;
        try {
            host.openNativeProject(accepted.nativeProject().orElseThrow());
            host.closed();
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException
                 | java.io.UncheckedIOException failure) {
            open = true;
            selected = 0;
            report(failure);
        } finally {
            closeLease(accepted);
        }
    }

    private EditorProjectMenu.Action gameAction(String label, GameId game) {
        return new EditorProjectMenu.Action(label, () -> { selectedGame = game; confirm(); });
    }

    public void report(Throwable failure) {
        Objects.requireNonNull(failure, "failure");
        if (failure instanceof ShareUserMessages.LocalizableFailure
                || failure instanceof IOException
                || failure instanceof SecurityException
                || failure.getCause() instanceof IOException
                || failure.getMessage() == null
                || failure.getMessage().isBlank()) {
            error = ShareUserMessages.toUserMessage(failure);
        } else {
            error = failure.getMessage();
        }
        MenuFeedback.emit(MenuFeedback.Cue.ERROR);
    }

    @Override public void close() {
        boolean wasOpen = open;
        open = false; menu.close(); details = null; discardPrepared();
        if (session != null) { session.close(); session = null; }
        if (installing != null) { installing.detach(); installing = null; }
        if (wasOpen) host.closed();
    }

    private void discardPrepared() {
        if (pending != null) { pending.cancel(); pending = null; }
        PreparedImport old = candidate; candidate = null; selectedGame = null;
        if (old != null) closeLease(old);
    }

    private static void closeLease(PreparedImport prepared) {
        try { prepared.close(); }
        catch (IOException | RuntimeException failure) {
            LOGGER.log(Level.WARNING, UiMessages.text("menu.contentimportscreen.unable_to_remove_prepared_import_resources"), failure);
        }
    }

    public void render(PixelFont font, int width) {
        if (!open || font == null) return;
        this.width = Math.max(320, width);
        if (menu.isOpen()) { menu.render(font, this.width); return; }
        if (details != null) { details.render(font, this.width); return; }
        boolean sharedLevel = candidate != null && candidate.isSharedEditorLevel();
        MenuChrome.page(font, this.width, UiMessages.text(sharedLevel ? candidate.campaignLevelCount() > 1
                        ? "share.import.levels_heading" : "share.import.level_heading" : "menu.contentimportscreen.import_content"), null,
                sharedLevel ? canPlaySharedLevelNow() ? UiMessages.text("share.import.level_subtitle") : null
                        : candidate != null && candidate.isUnplayable() ? UiMessages.text("share.import.no_isolation")
                        : candidate != null && error == null && installing == null ? UiMessages.text("import.ui.review_this_content_before_applying")
                        : UiMessages.text("import.ui.levels_projects_mods_and_mutators"));
        if (candidate != null) renderCandidate(font);
        else renderLanding(font);
        boolean conflictNonEditor = error == null && installing == null && pending == null
                && candidate != null && candidate.isSharedEditorLevel()
                && candidate.sharedInstallStatus() == ContentImportService.SharedInstallStatus.CONFLICT_NON_EDITOR;
        boolean missingMedia = !conflictNonEditor && error == null && installing == null && pending == null
                && needsMedia();
        boolean updateAvailable = !conflictNonEditor && error == null && installing == null && pending == null
                && candidate != null && candidate.isSharedEditorLevel()
                && candidate.sharedInstallStatus() == ContentImportService.SharedInstallStatus.UPDATE_AVAILABLE;
        boolean sameBytes = !conflictNonEditor && error == null && installing == null && pending == null
                && candidate != null && candidate.isSharedEditorLevel()
                && candidate.sharedInstallStatus() == ContentImportService.SharedInstallStatus.SAME_BYTES;
        boolean unplayable = error == null && candidate != null && candidate.isUnplayable();
        boolean warnStatus = conflictNonEditor || missingMedia || unplayable;
        String status = error != null ? UiMessages.text("menu.contentimportscreen.error") + singleLine(error)
                : installing != null ? UiMessages.text(installing.mode == InstallMode.REGULAR_MOD
                        ? "import.ui.installing_disabled_please_wait" : "share.import.adding_please_wait")
                : pending != null ? UiMessages.text("menu.contentimportscreen.inspecting_content")
                : conflictNonEditor ? UiMessages.text("share.import.conflict_non_editor")
                : missingMedia ? ContentImportService.needsRom(selectedGame)
                : unplayable ? UiMessages.text("share.import.no_isolation")
                : updateAvailable ? UiMessages.text("share.import.replaces_older")
                : sameBytes ? UiMessages.text("share.import.already_in_mods")
                : candidate != null ? UiMessages.text("menu.contentimportscreen.from") + singleLine(candidate.source().getFileName() == null
                        ? candidate.source().toString() : candidate.source().getFileName().toString())
                : UiMessages.text("import.ui.drop_one_file_or_level_folder_onto_the_window");
        if (error != null) MenuChrome.icon(font, MenuChrome.Icon.WARNING, 9, statusY(), MenuChrome.RED);
        else if (warnStatus) MenuChrome.icon(font, MenuChrome.Icon.WARNING, 9, statusY(), MenuChrome.AMBER);
        MenuChrome.compact(font, MenuStyle.pageText(status, this.width - 30, MenuStyle.COMPACT, ticks),
                (error != null || warnStatus) ? 20 : 9, statusY(),
                error != null ? MenuChrome.RED : warnStatus ? MenuChrome.AMBER : MenuChrome.MUTED);
        String vertical = controller ? directions : MenuChrome.ARROWS_UD;
        List<MenuChrome.Hint> hints = installing != null ? List.of(MenuChrome.hint(detailsHint, UiMessages.text("menu.path.details_caps")))
                : pending != null ? List.of(MenuChrome.hint(detailsHint, UiMessages.text("menu.path.details_caps")), MenuChrome.hint(back, UiMessages.text("menu.onboarding.cancel_caps")))
                : candidate != null ? List.of(MenuChrome.hint(detailsHint, UiMessages.text("menu.path.details_caps")), MenuChrome.hint(vertical, UiMessages.text("hub.ui.select_caps")), MenuChrome.hint(accept, UiMessages.text("editor.menu.editor_project_menu.apply")),
                        MenuChrome.hint(back, UiMessages.text("language.picker.back")))
                : List.of(MenuChrome.hint(detailsHint, UiMessages.text("hub.ui.help_caps")), MenuChrome.hint(accept, UiMessages.text("menu.contentimportscreen.browse")), MenuChrome.hint(back, UiMessages.text("editor.menu.editor_project_menu.close")));
        MenuChrome.footer(font, this.width, null, hints, controller, ticks);
    }

    private void renderLanding(PixelFont font) {
        MenuChrome.fill(font, 12, 50, width - 24, 98, MenuChrome.NAVY, .96f);
        // A dashed drop zone, so the page reads as a target before any text.
        for (int x = 12; x < width - 12; x += 8) {
            MenuChrome.fill(font, x, 50, Math.min(5, width - 12 - x), 1, MenuChrome.EDGE);
            MenuChrome.fill(font, x, 147, Math.min(5, width - 12 - x), 1, MenuChrome.EDGE);
        }
        for (int y = 50; y < 148; y += 8) {
            MenuChrome.fill(font, 12, y, 1, Math.min(5, 148 - y), MenuChrome.EDGE);
            MenuChrome.fill(font, width - 13, y, 1, Math.min(5, 148 - y), MenuChrome.EDGE);
        }
        if (!busy()) {
            // One complete sentence, wrapped by measured width over the two prompt rows.
            List<String> prompt = MenuStyle.wrap(UiMessages.text("import.ui.drop_here"), width - 40, MenuStyle.COMPACT);
            centered(font, prompt.isEmpty() ? "" : prompt.getFirst(), 63, MenuChrome.WHITE);
            if (prompt.size() > 1) centered(font, com.openggf.graphics.text.HostText.joinWrapped(prompt.subList(1, prompt.size())), 75, MenuChrome.WHITE);
            int center = width / 2;
            MenuChrome.fill(font, center - 2, 95, 4, 15, MenuChrome.CYAN);
            MenuChrome.fill(font, center - 5, 105, 10, 3, MenuChrome.CYAN);
            MenuChrome.fill(font, center - 8, 102, 16, 3, MenuChrome.CYAN);
            MenuChrome.fill(font, center - 13, 116, 26, 2, MenuChrome.CYAN);
            MenuChrome.fill(font, center - 13, 110, 2, 8, MenuChrome.CYAN);
            MenuChrome.fill(font, center + 11, 110, 2, 8, MenuChrome.CYAN);
            String[] kinds = {".OGFPROJECT", UiMessages.text("share.import.tag_sprite"),
                    UiMessages.text("share.import.tag_png"), UiMessages.text("menu.contentimportscreen.mod_jar")};
            int total = -6;
            for (String kind : kinds) total += MenuChrome.tagWidth(kind) + 6;
            int x = (width - total) / 2;
            for (String kind : kinds) x += MenuChrome.tag(font, x, 130, kind, MenuChrome.MUTED) + 6;
            MenuChrome.button(font, 12, browseTop(), width - 24, rowHeight() - 1, MenuStyle.pageText(UiMessages.text("import.ui.browse_files"), width - 40, MenuStyle.COMPACT, ticks), true, true, ticks);
        } else {
            centered(font, (installing == null ? UiMessages.text("menu.contentimportscreen.inspecting") : UiMessages.text("menu.contentimportscreen.installing"))
                    + ".".repeat(1 + ticks / 20 % 3), 79, MenuChrome.CYAN);
            centered(font, singleLine(lastPath), 103, MenuChrome.TEXT);
            centered(font, installing == null ? UiMessages.text("import.ui.checking_the_package_before_import")
                    : UiMessages.text("import.ui.keep_this_screen_open_while_it_finishes"), 121, MenuChrome.MUTED);
        }
    }

    private void renderCandidate(PixelFont font) {
        int topBase = candidateActionTop();
        int pitch = candidateButtonPitch();
        int btnHeight = candidateButtonHeight();
        boolean compact = compactCandidateLayout();
        int cardTop = candidateCardTop();
        int bottom = topBase - 2;
        MenuChrome.descriptionBox(font, 12, cardTop, width - 24, Math.max(1, bottom - cardTop), List.of(), List.of());
        PreviewBox preview = previewBox(width);
        if (preview != null) {
            MenuChrome.panel(font, preview.x() - 2, preview.y() - 2, preview.width() + 4, preview.height() + 4);
        }
        int textMaxWidth = preview == null ? width - 40 : Math.max(80, preview.x() - 28);
        int lineH = MenuChrome.compactLineHeight();
        int y = compact ? cardTop + 2 : 55;
        if (y + MenuChrome.labelLineHeight() <= bottom) {
            MenuChrome.label(font, MenuStyle.pageText(singleLine(candidate.displayName()), textMaxWidth, 1f, ticks), 20, y, MenuChrome.WHITE);
            y += MenuChrome.labelLineHeight() + (compact ? 1 : 4);
        }
        String kind = candidateKindTag();
        if (y + lineH + 2 <= bottom) {
            int x = 20 + MenuChrome.tag(font, 20, y, kind, MenuChrome.CYAN) + 4;
            if (selectedGame != null) MenuChrome.tag(font, x, y, gameLabel(selectedGame).toUpperCase(java.util.Locale.ROOT), MenuChrome.MUTED);
            y += lineH + (compact ? 3 : 8);
        }
        if (!candidate.facts().isEmpty() && y + lineH <= bottom) {
            MenuChrome.compact(font, MenuStyle.pageText(singleLine(candidate.facts()), textMaxWidth, MenuStyle.COMPACT, ticks), 20, y, MenuChrome.MUTED);
            y += lineH + (compact ? 1 : 8);
        }
        for (String line : MenuStyle.wrap(singleLine(candidate.detail()), textMaxWidth, MenuStyle.COMPACT)) {
            if (y + lineH > bottom) break;
            MenuChrome.compact(font, line, 20, y, MenuChrome.TEXT);
            y += compact ? lineH + 1 : Math.max(MenuChrome.DESCRIPTION_PITCH, lineH);
        }
        List<Action> actions = candidateActions();
        for (int i = 0; i < actions.size(); i++) {
            MenuChrome.button(font, 12, topBase + i * pitch, width - 24, btnHeight,
                    MenuStyle.pageText(actions.get(i).label(), width - 48, MenuStyle.COMPACT, ticks), i == selected, i == 0, ticks);
        }
    }

    private String candidateKindTag() {
        if (candidate.isSharedEditorLevel()) {
            return candidate.campaignLevelCount() > 1
                    ? UiMessages.text("share.import.levels_caps", java.util.Map.of("count", candidate.campaignLevelCount()))
                    : UiMessages.text("share.import.level_caps");
        }
        if (candidate.isUnplayable()) return UiMessages.text("share.import.package_caps");
        return switch (candidate.kind()) {
            case PROJECT -> UiMessages.text("import.ui.editor_project_caps");
            case LEVEL -> UiMessages.text("import.ui.level_export_caps");
            case MOD -> UiMessages.text("menu.contentimportscreen.mod_mutator");
            case SPRITE -> UiMessages.text("share.import.sprite_caps");
            case PICTURE -> UiMessages.text("share.import.picture_caps");
            case AUDIO -> UiMessages.text("share.import.audio_caps");
        };
    }

    private String actionLabel() {
        if (candidate.isSharedEditorLevel() || candidate.isUnplayable()) return candidateActions().getFirst().label();
        return switch (candidate.kind()) {
            case MOD -> UiMessages.text("import.ui.install_disabled");
            case PROJECT -> UiMessages.text("import.ui.open_project_in_editor");
            case LEVEL -> UiMessages.text("import.ui.import_level_into_editor");
            case SPRITE -> UiMessages.text("share.import.action_sprites");
            case PICTURE -> UiMessages.text("share.import.action_picture");
            case AUDIO -> UiMessages.text("share.import.action_audio");
        };
    }

    String fullDetails() {
        if (error != null) return error;
        if (pending != null) return UiMessages.text("import.details.checking_source", java.util.Map.of("path", lastPath));
        if (installing != null) return UiMessages.text("import.details.installing_source", java.util.Map.of("path", lastPath));
        if (candidate != null) return UiMessages.text("import.details.candidate", java.util.Map.of(
                "name", candidate.displayName(), "type", candidateKindTag(),
                "source", candidate.source().toString(), "action", actionLabel()))
                + (candidate.facts().isEmpty() ? "" : "\n" + UiMessages.text("import.details.identity", java.util.Map.of("identity", candidate.facts())))
                + (selectedGame == null ? "" : "\n" + UiMessages.text("import.details.game", java.util.Map.of("game", gameLabel(selectedGame))))
                + (needsMedia() ? "\n" + ContentImportService.needsRom(selectedGame) : "")
                + "\n\n" + candidate.detail() + "\n" + candidate.findings().stream()
                .map(finding -> finding.message()).reduce("", (a, b) -> a + "\n" + b);
        return UiMessages.text("import.details.guide");
    }

    private void centered(PixelFont font, String text, int y, float[] color) {
        String fitted = MenuStyle.pageText(text, width - 40, MenuStyle.COMPACT, ticks);
        MenuChrome.compact(font, fitted, (width - MenuChrome.compactWidth(fitted)) / 2, y, color);
    }

    private static String singleLine(String text) { return MenuDetailsScreen.readable(text).replaceAll("\\s+", " ").trim(); }
    private static String gameLabel(GameId game) {
        return switch (game) {
            case S1 -> UiMessages.text("editor.editor_project_workspace.sonic_1_1t0f5st");
            case S2 -> UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su");
            case S3K -> UiMessages.text("launch.value.sonic_3_k");
            case SCD -> "Sonic CD";
            case STANDALONE -> UiMessages.text("import.ui.standalone");
        };
    }

    private record Finished(PreparedImport candidate, Exception failure) { }
    private record SharedLevel(String modId, String localKey, GameId game, SharedLevelCard card) { }
    private record Installed(Path path, Exception failure, InstallMode mode, SharedLevel level) { }

    /** A confirmed installation owns its lease until publication finishes; Back cannot interrupt a file move. */
    private static final class PendingInstallation implements Runnable {
        private final PreparedImport prepared;
        private final Installation installation;
        private final InstallMode mode;
        private final SharedLevel level;
        private boolean detached;
        private Installed result;

        PendingInstallation(PreparedImport prepared, Installation installation, InstallMode mode, SharedLevel level) {
            this.prepared = prepared; this.installation = installation;
            this.mode = mode; this.level = level;
        }

        @Override public void run() {
            Path installed = null;
            Exception failure = null;
            try { installed = installation.install(prepared); }
            catch (IOException | RuntimeException error) { failure = error; }
            finally { closeLease(prepared); }
            var completed = new Installed(installed, failure, mode, level);
            synchronized (this) {
                if (!detached) { result = completed; return; }
            }
            logDetached(completed);
        }

        synchronized Installed take() { var completed = result; result = null; return completed; }

        void detach() {
            Installed completed;
            synchronized (this) { detached = true; completed = result; result = null; }
            if (completed != null) logDetached(completed);
        }

        private static void logDetached(Installed completed) {
            if (completed.failure() != null) LOGGER.log(Level.WARNING, UiMessages.text("menu.contentimportscreen.content_installation_failed_after_screen_cleanup"), completed.failure());
            else LOGGER.info(UiMessages.text("menu.contentimportscreen.content_installation_completed_disabled_after_screen_cl") + completed.path());
        }
    }

    /** Synchronization transfers the archive lease to exactly one owner, even after cancellation. */
    private static final class PendingInspection implements Runnable {
        private final Path source;
        private final Inspection inspection;
        private boolean canceled;
        private boolean finished;
        private PreparedImport candidate;
        private Exception failure;

        PendingInspection(Path source, Inspection inspection) { this.source = source; this.inspection = inspection; }

        @Override public void run() {
            synchronized (this) { if (canceled) return; }
            PreparedImport prepared = null;
            Exception failed = null;
            try { prepared = Objects.requireNonNull(inspection.inspect(source), UiMessages.text("menu.contentimportscreen.prepared_import")); }
            catch (Exception error) { failed = error; }
            synchronized (this) {
                if (!canceled) {
                    candidate = prepared; failure = failed; finished = true; return;
                }
            }
            if (prepared != null) closeLease(prepared);
        }

        synchronized Finished take() {
            if (!finished) return null;
            var result = new Finished(candidate, failure);
            candidate = null; failure = null; finished = false;
            return result;
        }

        void cancel() {
            PreparedImport abandoned;
            synchronized (this) { canceled = true; abandoned = candidate; candidate = null; }
            if (abandoned != null) closeLease(abandoned);
        }
    }
}
