package com.openggf.editor.hud;

import com.ibm.icu.text.ListFormatter;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.MouseWheel;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioCommands.Command;
import com.openggf.editor.hud.SpriteStudioCommands.Extra;
import com.openggf.editor.hud.SpriteStudioCommands.Tab;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.editor.hud.SpriteStudioPictures.Strip;
import com.openggf.editor.hud.SpriteStudioUi.Widget;
import com.openggf.editor.project.EditorProjectWorkspace.Adoption;
import com.openggf.editor.share.SpriteFile;
import com.openggf.editor.sprite.SpriteStudioAnimations;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioCanvas;
import com.openggf.editor.sprite.SpriteStudioFiles;
import com.openggf.editor.sprite.SpriteStudioImport;
import com.openggf.editor.sprite.SpriteStudioLook;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.editor.sprite.SpriteStudioSubject;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.MasterTitlePointer;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuPathBrowser;
import com.openggf.game.MenuTextEditor;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static com.openggf.editor.hud.EditorHudTheme.*;
import static com.openggf.platform.Keys.*;

/**
 * The Sprite Studio drawn by the engine's own editor HUD. This class owns which page is open and
 * turns mouse, keyboard and pad input into session edits; the pages only lay themselves out.
 */
final class SpriteStudioHud implements SpriteStudioCommands.Front {
    enum Page { OFFER, GALLERY, NEW, LOOKS, STUDIO, GROUND, SIZE, PALETTES, HELP, MENU, WHEEL, IMPORT, CONFIRM, SOUND }
    /** What the held button is doing. */
    private enum Held { NONE, STROKE, PAN, WIDGET, KEY, PAD, SHOW }

    private static final int TOAST = 170, TIP_DELAY = 20;

    private final SpriteStudioWorkspace workspace;
    private final EditorHudPad pad = new EditorHudPad();
    private final SpriteStudioUi ui = new SpriteStudioUi();
    private final SpriteStudioPictures pictures = new SpriteStudioPictures();
    private final SpriteStudioCommands commands = new SpriteStudioCommands(this);
    final SpriteStudioView view = new SpriteStudioView();
    final SpriteStudioScreen screen = new SpriteStudioScreen(this);
    final SpriteStudioPages pages = new SpriteStudioPages(this);
    final SpriteStudioGround ground = new SpriteStudioGround(this);

    private EditorHudLayout layout;
    private double pointerScale = Double.NaN;
    private int visit = -1;
    Page page = Page.GALLERY;
    Tab tab = Tab.DRAW;
    /** The page a sheet lies over, and where focus was before it opened. */
    private Page under = Page.STUDIO;
    private String returnFocus;
    boolean playing = true;
    long tick, playTick;

    private double mouseX = -1, mouseY = -1;
    private boolean pointer;
    private boolean controller;
    private Held held = Held.NONE;
    private int heldButton;
    private boolean secondary, heldShift;
    private IntConsumer heldDrag;
    private long hoverSince;
    /** The canvas pixel under the pointer, or the key and pad cursor. */
    int cellX, cellY;
    private int cursorX = -1, cursorY = -1;
    private float stickX, stickY;

    private String toast = "";
    private long toastUntil;
    private MenuTextEditor dialog;
    private Predicate<String> dialogAccept;
    private MenuPathBrowser browser;
    /** What the import page shows: a picture with its choices, or the sprites of a shared file. */
    SpriteStudioImport picture;
    SpriteFile sharedFile;
    /** A question with two answers, of which {@code no} is the safe one. Leaving it answers neither. */
    record Question(String title, String text, String yes, String no, Icon icon, Runnable run, Runnable otherwise) { }
    Question question;
    /** The game's own picture is on show for as long as this holds. */
    private Predicate<InputHandler> showing;
    private CreationDefinition comparison;

    SpriteStudioHud(SpriteStudioWorkspace workspace) { this.workspace = workspace; }

    /** The frame's layout and how many of its units one window pixel is. */
    void setLayout(EditorHudLayout value, double unitsPerWindowPixel) {
        layout = value;
        pointerScale = unitsPerWindowPixel;
    }

    /** Another screen read the pads meanwhile; buttons still held belong to it. */
    void reactivated() { pad.resync(); letGo(); }

    private void letGo() { held = Held.NONE; showing = null; comparison = null; }

    void finishPendingEdits() {
        var session = workspace.session();
        if (session == null) return;
        session.settle();
        session.endChange();
        if (ground() != null) ground().settle();
        letGo();
    }

    void close() { pictures.close(); }

    // ------------------------------------------------------------------ what the pages read

    @Override public SpriteStudioSession session() { return workspace.session(); }
    @Override public SpriteStudioView view() { return view; }
    @Override public Tab tab() { return tab; }
    @Override public boolean playing() { return playing; }
    @Override public void playing(boolean value) { playing = value; }
    SpriteStudioSubject subject() { return workspace.subject(); }
    /** The ground that is being painted, or null while sprites are. */
    @Override public GroundSession ground() { return workspace.ground(); }
    /** What the canvas and its tools draw on. */
    SpriteStudioCanvas canvas() { return ground() != null ? ground() : session(); }
    SpriteStudioWorkspace workspace() { return workspace; }
    /** The look that is open, or null for the project's own sprites. */
    @Override public SpriteStudioLook look() { return workspace.look(); }
    EditorHudPad pad() { return pad; }
    boolean controller() { return controller; }
    List<Command> commands() { return commands.all(); }
    boolean offered(String id) { return commands.offered(id); }
    Command command(String id) { return commands.find(id); }
    int frames() { return session().creation().frames().size(); }
    SpriteStudioUi ui() { return ui; }
    String toast() { return tick < toastUntil ? toast : ""; }

    /** Whether the canvas has something to point at, and whether that is the key or pad cursor. */
    boolean pointed() { return held == Held.STROKE || cursorShown() || pointer && view.area().contains(mouseX, mouseY) && ui.at(mouseX, mouseY) == null; }
    boolean cursorShown() { return !pointer && onCanvas() && ui.focus == null; }
    private boolean onCanvas() { return page == Page.GROUND || page == Page.STUDIO && tab != Tab.BEHAVIOUR; }

    /** A sprite's filmstrip, or null while only the controls are being laid out. */
    Strip strip(CreationDefinition creation) { return !ui.drawing() ? null : pictures.sprite(session(), creation); }

    /** Whether the game's own picture is on show instead of the creator's. */
    boolean original() { return showing != null && (look() != null || session().linkedFrame()); }

    private CreationDefinition originalPicture() {
        if (comparison == null) {
            comparison = look() == null ? session().restoredPoses(true) : look().original(session().creation().id());
        }
        return comparison;
    }

    /** The open set of poses as the game draws it. */
    Strip originalStrip() {
        var original = originalPicture();
        return !ui.drawing() ? null : pictures.strip("original", original, session().colors(original.palette()));
    }

    /** What a character or object on the list of looks is like now; null until it has been read. */
    Strip lookStrip(String key) {
        if (!ui.drawing() || !workspace.read(key)) return null;
        var picture = workspace.look(key).pictures().getFirst();
        return pictures.strip("subject:" + key, picture, picture.usesCustomPalette()
                ? workspace.look(key).library().palettes().get(picture.palette() - CreationDefinition.CUSTOM_PALETTE).colors() : session().colors(picture.palette()));
    }

    /** A sprite's own name, or what a set of poses of the open look is called. */
    String name(CreationDefinition creation) { return look() == null ? creation.name() : look().name(creation.id()); }

    /** The name over the canvas; a character's poses say whose they are. */
    String heading(CreationDefinition creation) {
        String name = name(creation);
        return look() == null || name.startsWith(look().title()) ? name
                : UiMessages.text("editor.sprite_studio.look.heading", Map.of("name", look().title(), "pose", name));
    }
    Strip starterStrip(CreationDefinition starter) {
        return !ui.drawing() ? null : pictures.strip("starter:" + starter.id(), starter, SpriteStudioStarters.colors(SpriteStudioStarters.library(), starter));
    }

    /** A picture or shared sprite on the import page, which is not part of the project yet. */
    Strip importStrip(CreationLibrary library, CreationDefinition creation) {
        return !ui.drawing() ? null : pictures.strip("import:" + creation.id(), creation, creation.usesCustomPalette()
                ? library.palettes().get(creation.palette() - CreationDefinition.CUSTOM_PALETTE).colors() : session().colors(creation.palette()));
    }

    /** The name a level line's colours get when the sprite takes its own copy. */
    String paletteName() { return SpriteStudioText.paletteName(session().creation().name()); }

    // ------------------------------------------------------------------ pages

    /** Chooses the first page: an offer without a project, a start without sprites, else the sprite or the gallery. */
    private void enter() {
        visit = workspace.visits();
        dialog = null;
        browser = null;
        toast = "";
        blendOff();
        tab = Tab.DRAW;
        SpriteStudioSession session = session();
        int count = session == null ? 0 : session.shown().creations().size();
        page = session == null ? Page.OFFER : ground() != null ? Page.GROUND : look() != null ? lookPage() : workspace.looksFirst() ? Page.LOOKS
                : count == 0 ? Page.NEW : count == 1 || workspace.direct() ? Page.STUDIO : Page.GALLERY;
        if (page == Page.GROUND) ground.enter();
        focusPage();
        var asked = workspace.takeStart();
        if (asked != SpriteStudioWorkspace.Start.USUAL) open(asked == SpriteStudioWorkspace.Start.NEW ? Page.NEW : Page.STUDIO);
    }

    void open(Page next) {
        finishPendingEdits();
        blendOff();
        toastUntil = 0;
        if (sheet(next)) {
            if (!sheet(page)) { under = page; returnFocus = ui.focus; }
        } else if (next == Page.LOOKS) workspace.openSprites();
        else if (next == Page.STUDIO && session().creation() == null) next = Page.NEW;
        page = next;
        focusPage();
    }

    private static boolean sheet(Page page) {
        return switch (page) {
            case SIZE, PALETTES, HELP, MENU, WHEEL, IMPORT, CONFIRM, SOUND -> true;
            case OFFER, GALLERY, NEW, LOOKS, STUDIO, GROUND -> false;
        };
    }

    /** True while the creator is mid-stroke on the sprite/ground canvas; autosave waits until release. */
    boolean isStroking() {
        var g = ground();
        var s = session();
        return held != Held.NONE || (g != null && g.stroking()) || (s != null && s.stroking());
    }

    private void focusPage() {
        var creation = session() == null ? null : session().creation();
        ui.focus = switch (page) {
            case OFFER -> "offer.project";
            case GALLERY -> creation == null ? "gallery.new" : "sprite." + creation.id();
            case NEW -> "starter.snail";
            case LOOKS -> workspace.lookables().isEmpty() ? "page.back" : "subject." + workspace.lookables().getFirst().key();
            case STUDIO -> tab == Tab.BEHAVIOUR ? "choice." + SpriteStudioBehaviours.of(creation.behaviour()) : null;
            case SIZE -> "size.width";
            case PALETTES -> "palette.keep";
            case MENU -> ground() != null ? "menu.sprite.save_project" : look() == null ? "menu.sprite.place" : "menu.sprite.looks";
            case WHEEL -> "wheel." + canvas().tool();
            case IMPORT -> "import.add";
            case CONFIRM -> "confirm.no";
            case SOUND -> "sound." + heard;
            case HELP, GROUND -> null;
        };
        if (page == Page.STUDIO || page == Page.GROUND) homeCursor();
    }

    private void closeSheet() {
        page = under;
        ui.focus = returnFocus;
        picture = null;
        sharedFile = null;
        question = null;
        if (page == Page.STUDIO && session().creation() == null) open(Page.NEW);
    }

    /** Runs a command chosen in a sheet on the page beneath it. */
    void fromSheet(Runnable run) { closeSheet(); run.run(); }

    @Override public void tab(Tab next) {
        finishPendingEdits();
        blendOff();
        if (page != Page.STUDIO) page = Page.STUDIO;
        boolean fromPanel = ui.focus != null && tab != Tab.BEHAVIOUR;
        tab = next;
        ui.focus = next == Tab.BEHAVIOUR ? "choice." + SpriteStudioBehaviours.of(session().creation().behaviour()) : null;
        if (next != Tab.DRAW && next != Tab.BEHAVIOUR && fromPanel) focusPanel();
        else if (next == Tab.DRAW) homeCursor();
    }

    /** One level back: put things down, then the canvas, the Draw tab, the gallery, and only then the level editor. */
    void back() {
        SpriteStudioSession session = session();
        MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
        if (sheet(page)) { closeSheet(); return; }
        if (page == Page.GROUND) {
            if (ground().stroking()) { ground().cancelStroke(); letGo(); }
            else if (ground().carriedArea() != null) ground().deselect();
            else if (ui.focus != null && ui.focusShown) ui.focus = null;
            else leave();
            return;
        }
        if (page != Page.STUDIO) {
            boolean sprites = session != null && !session.shown().creations().isEmpty();
            if (page == Page.GALLERY && look() != null) leaveLook();
            else if (page == Page.LOOKS && !workspace.looksFirst()) open(sprites ? Page.GALLERY : Page.NEW);
            else if (page == Page.NEW && sprites) open(Page.GALLERY);
            else leave();
            return;
        }
        if (session.stroking() || session.floating()) finishPendingEdits();
        else if (screen.blend != SpriteStudioScreen.Blend.NONE) blendOff();
        else if (session.carriedArea() != null) session.deselect();
        else if (tab != Tab.BEHAVIOUR && ui.focus != null && ui.focusShown) ui.focus = null;
        else if (tab != Tab.DRAW) tab(Tab.DRAW);
        else if (look() != null && lookPage() == Page.STUDIO) leaveLook();
        else open(Page.GALLERY);
    }

    /** A thing with one picture needs no gallery. */
    private Page lookPage() { return look().pictures().size() == 1 ? Page.STUDIO : Page.GALLERY; }

    /** Back to the list of looks, or to the level when the look was opened from there. */
    private void leaveLook() {
        if (workspace.direct()) leave();
        else open(Page.LOOKS);
    }

    void leave() { finishPendingEdits(); workspace.deactivate(); }

    private void blendOff() { screen.blend = SpriteStudioScreen.Blend.NONE; }

    // ------------------------------------------------------------------ commands the pages run

    @Override public void say(String text) { toast = text; toastUntil = tick + TOAST; }

    @Override public void tool(Tool tool) { canvas().tool(tool); homeCursor(); }
    @Override public void groundMode(GroundSession.Mode mode) { finishPendingEdits(); ground().mode(mode); ui.focus = null; ground.restart(); }

    @Override public void chooseColor(int index) {
        if (screen.blendWith(index)) return;
        session().color(index);
        // Choosing a colour means to use it.
        if (index != 0 && session().tool() == Tool.ERASER) session().tool(Tool.PENCIL);
    }

    @Override public void newSprite() { open(Page.NEW); }
    @Override public void gallery() { open(Page.GALLERY); }
    @Override public void help() { open(Page.HELP); }
    @Override public void showFrame(int frame) { session().frame(frame); playing &= frames() > 1; }
    void role(Role role) { session().role(role); playTick = 0; screen.step = 0; playing = true; }

    @Override public void paste() { if (session().paste()) homeCursor(); }
    /** Where the pointer or cursor is, or else in the middle. */
    @Override public void pasteOnGround() {
        boolean here = pointed();
        ground().paste(here ? cellX : view.middleX(), here ? cellY : view.middleY());
    }
    @Override public String keyName(int key) { return workspace.host().keyName(key); }
    @Override public void place() { finishPendingEdits(); workspace.placeInLevel(); }

    void makeProject() {
        workspace.makeProject(made -> {
            boolean fresh = made == Adoption.FRESH;
            enter();
            say(UiMessages.text(workspace.painting() ? fresh ? "editor.sprite_studio.ground.fresh" : "editor.sprite_studio.ground.ready"
                    : fresh ? "editor.sprite_studio.toast.fresh_project"
                    : made == Adoption.TRIMMED ? "editor.sprite_studio.toast.trimmed_project" : "editor.sprite_studio.toast.project"));
            MenuFeedback.emit(MenuFeedback.Cue.START);
        });
    }

    @Override public boolean has(Extra extra) { return true; }
    @Override public void run(Extra extra) {
        switch (extra) {
            case LOOKS -> open(Page.LOOKS);
            case IMPORT -> browse();
            case SAVE_PICTURE -> save(SpriteStudioFiles.Kind.PICTURE);
            case SAVE_SHEET -> save(SpriteStudioFiles.Kind.SHEET);
            case SHARE -> save(SpriteStudioFiles.Kind.SPRITE);
            case SAVE_PROJECT -> { finishPendingEdits(); workspace.host().saveProject(); }
        }
    }

    @Override public boolean canUndo() { return ground() != null ? ground().canUndo() : session().canUndo(); }
    @Override public boolean canRedo() { return ground() != null ? ground().canRedo() : session().canRedo(); }
    /** The ground's steps belong to the level editor, which makes its own sound. */
    @Override public void undo() { if (ground() != null) ground().undo(); else step(session().undoTarget(), workspace::undo); }
    @Override public void redo() { if (ground() != null) ground().redo(); else step(session().redoTarget(), workspace::redo); }

    /** Goes through the history; a sprite that stands in the level only leaves it when the creator says so. */
    private void step(CreationLibrary target, Runnable run) {
        var stranded = workspace.stranded(target);
        Runnable now = () -> {
            for (var creation : stranded) workspace.removeFromLevel(creation.id());
            run.run();
            MenuFeedback.emit(MenuFeedback.Cue.UNDO);
        };
        for (var creation : stranded.reversed()) {
            Runnable next = now;
            now = () -> askToDelete(creation, List.of(), next);
        }
        now.run();
    }

    private void askToDelete(CreationDefinition creation, List<CreationDefinition> users, Runnable run) {
        String name = creation.name();
        int placed = workspace.placed(creation.id());
        var text = new ArrayList<String>();
        if (!users.isEmpty()) {
            // A long list says no more than its beginning.
            var named = new ArrayList<>(users.stream().limit(3).map(CreationDefinition::name).toList());
            if (users.size() > 3) named.add(UiMessages.text("editor.sprite_studio.delete.more", Map.of("count", users.size() - 3)));
            String names = ListFormatter.getInstance(UiMessages.locale()).format(named);
            text.add(UiMessages.text("editor.sprite_studio.delete.used", Map.of("names", names, "name", name, "count", users.size())));
        }
        if (placed > 0) text.add(UiMessages.text("editor.sprite_studio.delete.placed", Map.of("name", name, "count", placed)));
        if (workspace.locked(creation.id())) text.add(UiMessages.text("editor.sprite_studio.delete.locked"));
        question = new Question(UiMessages.text("editor.sprite_studio.delete.title", Map.of("name", name)), String.join(" ", text),
                placed > 0 ? UiMessages.text("editor.sprite_studio.delete.yes") : UiMessages.text("editor.sprite_studio.command.delete"), UiMessages.text("editor.sprite_studio.delete.no"), Icon.DELETE, run, () -> { });
        open(Page.CONFIRM);
    }

    /** Changes colours. When other sprites have the same ones, the creator says first which sprites are meant. */
    void recolour(Runnable edit) {
        var others = session().sharers();
        if (others.isEmpty()) { edit.run(); return; }
        var count = Map.of("count", others.size());
        Runnable all = () -> { session().changeTogether(); edit.run(); session().endChange(); };
        String title = UiMessages.text("editor.sprite_studio.shared.title"), every = UiMessages.text("editor.sprite_studio.shared.all");
        question = session().canSeparate()
                ? new Question(title, UiMessages.text("editor.sprite_studio.shared.text", count), every, UiMessages.text("editor.sprite_studio.shared.only"), Icon.COLORS,
                        all, () -> session().changeSeparately(paletteName(), edit))
                : new Question(title, UiMessages.text("editor.sprite_studio.shared.full", count), every, UiMessages.text("editor.sprite_studio.shared.leave"), Icon.COLORS, all, () -> { });
        open(Page.CONFIRM);
    }

    void answer(boolean yes) {
        Runnable run = yes ? question.run() : question.otherwise();
        closeSheet();
        run.run();
    }

    @Override public void sizes() {
        var creation = session().creation();
        pages.sizeWidth = creation.width();
        pages.sizeHeight = creation.height();
        open(Page.SIZE);
    }

    void resize() {
        if (session().resize(pages.sizeWidth, pages.sizeHeight, pages.anchorX, pages.anchorY)) closeSheet();
        homeCursor();
    }

    @Override public void duplicate() {
        if (session().duplicate(SpriteStudioText.copyName(session().creation().name()))) { say(UiMessages.text("editor.sprite_studio.toast.duplicated")); focusSprite(); }
    }

    @Override public void delete() {
        var creation = session().creation();
        var users = session().library().usersOf(creation.id());
        if (workspace.placed(creation.id()) == 0 && users.isEmpty()) deleteNow();
        else askToDelete(creation, users, () -> { workspace.removeFromLevel(creation.id()); deleteNow(); });
    }

    private void deleteNow() {
        String name = session().creation().name();
        session().delete();
        if (session().creation() == null) open(Page.NEW);
        else if (page == Page.STUDIO) open(Page.GALLERY);
        else focusSprite();
        say(UiMessages.text("editor.sprite_studio.toast.deleted", Map.of("name", name)));
    }

    private void focusSprite() { if (page == Page.GALLERY) ui.focus = "sprite." + session().creation().id(); }

    /** The first press chooses a sprite, a press on the chosen one opens it. */
    void chooseSprite(String id) {
        if (id.equals(session().creation().id())) open(Page.STUDIO);
        else workspace.open(id);
    }

    void openLook(String key) {
        workspace.openLook(key);
        tab = Tab.DRAW;
        open(lookPage());
    }

    /** Has every pose drawn in the level's colours again. */
    void levelColors() {
        finishPendingEdits();
        session().change(look().inLevelColors(session().library()));
    }

    void startFromGame(com.openggf.game.internal.GamePoseSource.Sheet sheet) {
        try {
            if (session().startFromGame(sheet.title(), workspace.gamePoses(), sheet.id()) == null) return;
            MenuFeedback.emit(MenuFeedback.Cue.START);
            tab = Tab.DRAW;
            session().tool(Tool.PENCIL);
            open(Page.STUDIO);
            say(UiMessages.text("editor.pose.started"));
        } catch (IOException failure) {
            say(com.openggf.editor.share.ShareUserMessages.toUserMessage(failure));
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
        }
    }

    void start(CreationDefinition starter) {
        if (SpriteStudioStarters.create(session(), starter) == null) return;
        MenuFeedback.emit(MenuFeedback.Cue.START);
        tab = Tab.DRAW;
        open(Page.STUDIO);
        say(UiMessages.text("editor.sprite_studio.toast.started"));
    }

    void start(SpriteStudioStarters.Kind kind, int width, int height) {
        if (SpriteStudioStarters.create(session(), kind, width, height) == null) return;
        MenuFeedback.emit(MenuFeedback.Cue.START);
        tab = Tab.DRAW;
        session().tool(Tool.PENCIL);
        open(Page.STUDIO);
    }

    /** Whether the rarer settings of a behaviour are on show. */
    boolean moreSettings;

    void choose(SpriteStudioBehaviours.Choice choice) {
        session().behaviour(SpriteStudioBehaviours.choose(session().creation().behaviour(), choice));
    }

    /** The moment in the sprite's life whose sound is being chosen, and the sound heard last. */
    CreationBehaviour.Option moment;
    CreationSound heard;

    void chooseSound(CreationBehaviour.Option at) {
        moment = at;
        heard = CreationSounds.chosen(session().creation().behaviour(), at);
        // "No sound" stands there once, under the first of its two names.
        if (heard == CreationSound.NONE && !SpriteStudioBehaviours.sounds(session().creation().behaviour(), at).contains(heard)) heard = CreationSound.USUAL;
        open(Page.SOUND);
    }

    void hear(CreationSound sound) {
        heard = sound;
        workspace.host().hear(SpriteStudioBehaviours.withSound(session().creation().behaviour(), moment, sound), moment);
    }

    void takeSound() {
        session().behaviour(SpriteStudioBehaviours.withSound(session().creation().behaviour(), moment, heard));
        closeSheet();
    }

    @Override public void rename() {
        ask(UiMessages.text("editor.sprite_studio.command.rename"), session().creation().name(), CreationDefinition.MAX_NAME, name -> session().rename(name));
    }

    void renamePalette() {
        ask(UiMessages.text("editor.sprite_studio.rename_palette"), session().ownPalette().name(), CreationDefinition.MAX_NAME, name -> session().renamePalette(name));
    }

    void editMessage() {
        if (!(session().creation().behaviour() instanceof CreationBehaviour.Talker talker)) return;
        ask(UiMessages.text("editor.sprite_studio.setting.says"), talker.message(), CreationBehaviour.MAX_MESSAGE,
                message -> session().behaviour(new CreationBehaviour.Talker(message, talker.pressUp()).withActions(talker.actions())));
    }

    private void ask(String title, String initial, int most, Consumer<String> accept) {
        ask(title, initial, most, MenuTextEditor.Mode.TEXT, value -> { accept.accept(value); return true; });
    }

    /** {@code accept} returns false after rejecting a value, which keeps the dialog open. */
    private void ask(String title, String initial, int most, MenuTextEditor.Mode mode, Predicate<String> accept) {
        finishPendingEdits();
        dialog = new MenuTextEditor(title, initial, most, null, mode);
        dialogAccept = accept;
    }

    // ------------------------------------------------------------------ pictures in and out

    void browse() {
        finishPendingEdits();
        browser = new MenuPathBrowser("", true, UiMessages.text("editor.sprite_studio.command.import"), UiMessages.text("editor.sprite_studio.import.choose"));
    }

    /** Opens a file on the import page, or says in plain words why it cannot. */
    void open(Path file) {
        picture = null;
        sharedFile = null;
        try {
            if (SpriteStudioFiles.isSprite(file)) {
                var incoming = SpriteFile.read(file);
                try {
                    sharedFile = new SpriteFile(incoming.author(), incoming.description(),
                            workspace.gamePoses().bind(incoming.library()));
                } catch (IOException missing) {
                    say(com.openggf.editor.share.ShareUserMessages.toUserMessage(missing));
                    MenuFeedback.emit(MenuFeedback.Cue.ERROR);
                    return;
                }
                // Sprites join the project's own, whatever is open.
                if (look() != null) { finishPendingEdits(); workspace.openSprites(); page = Page.GALLERY; }
            }
            else picture = SpriteStudioFiles.picture(file);
            open(Page.IMPORT);
        } catch (IOException | IllegalArgumentException unusable) {
            say(UiMessages.text("editor.sprite_studio.import.unusable"));
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
        }
    }

    /** Adds what the import page shows as new sprites, or puts a picture into the open one. */
    void addImport(boolean intoOpen) {
        var sprites = sharedFile;
        var chosen = picture;
        boolean added = sprites != null ? SpriteStudioFiles.add(session(), sprites)
                : intoOpen ? chosen.addToOpen(session()) : chosen.addTo(session()) != null;
        if (!added) return;
        closeSheet();
        tab = Tab.DRAW;
        open(Page.STUDIO);
        if (intoOpen && session().floating()) return;
        MenuFeedback.emit(MenuFeedback.Cue.START);
        say(sprites != null ? UiMessages.text("editor.sprite_studio.toast.sprites", Map.of("count", sprites.library().creations().size()))
                : UiMessages.text("editor.sprite_studio.toast.imported"));
    }

    void save(SpriteStudioFiles.Kind kind) {
        if (kind != SpriteStudioFiles.Kind.SPRITE && session().creation().usesGameArt()) {
            say(UiMessages.text("editor.pose.share"));
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
            return;
        }
        String title = switch (kind) {
            case PICTURE -> UiMessages.text("editor.sprite_studio.command.save_picture");
            case SHEET -> UiMessages.text("editor.sprite_studio.command.save_sheet");
            case SPRITE -> UiMessages.text("editor.sprite_studio.command.share");
        };
        ask(title, SpriteStudioFiles.suggest(session().creation().name(), kind).toString(), 1024, MenuTextEditor.Mode.PATH, value -> {
            try {
                Path file = SpriteStudioFiles.save(session(), kind, Path.of(value));
                say(UiMessages.text("editor.sprite_studio.toast.saved", Map.of("file", String.valueOf(file.getFileName()), "folder", String.valueOf(file.getParent().getFileName()))));
                return true;
            } catch (FileAlreadyExistsException taken) {
                dialog.reject(UiMessages.text("editor.sprite_studio.save.taken"));
            } catch (IOException | InvalidPathException unusable) {
                dialog.reject(UiMessages.text("editor.sprite_studio.save.failed"));
            }
            return false;
        });
    }

    // ------------------------------------------------------------------ input

    boolean update(InputHandler input) {
        pad.sample(input.capturePhysicalInput().gamepads());
        tick++;
        playTick++;
        SpriteStudioSession session = session();
        if (visit != workspace.visits() || session == null && page != Page.OFFER) enter();
        else if (session != null && page == Page.OFFER) enter();
        else if (session != null && session.creation() == null && !starting(sheet(page) ? under : page)) { page = Page.NEW; focusPage(); }
        device(input);
        if (showing != null) {
            if (!showing.test(input)) letGo();
            return true;
        }
        if (page == Page.LOOKS) {
            // One at a time, so the list is there at once and fills up as you look.
            for (var each : workspace.lookables()) if (!workspace.read(each.key())) { workspace.look(each.key()); break; }
        }
        if (browser != null) { browse(input); return true; }
        if (dialog != null) { dialog(input); return true; }
        Path dropped = workspace.takeDropped();
        if (dropped != null && session != null) { if (sheet(page)) closeSheet(); open(dropped); return true; }
        if (layout == null) return true;
        build(null);
        if (page == Page.GROUND) ground.update();
        Page before = page;
        boolean acted = pointer(input);
        // A press that changed the page leaves the rest of this tick's input to nobody.
        if (!acted && page == before && workspace.active() && dialog == null && browser == null) keys(input);
        if (workspace.active() && session() != null) {
            var refusal = session().consumeRefusal();
            if (refusal != null) { say(SpriteStudioText.refusal(refusal, look() != null)); if (!refusal.done()) MenuFeedback.emit(MenuFeedback.Cue.ERROR); }
            var unfit = ground() == null ? null : ground().consumeRefusal();
            if (unfit != null) { say(SpriteStudioText.refusal(unfit)); if (!unfit.done()) MenuFeedback.emit(MenuFeedback.Cue.ERROR); }
        }
        return true;
    }

    /** Pages that make sense before there is a sprite. */
    private static boolean starting(Page page) { return page == Page.NEW || page == Page.LOOKS || page == Page.GROUND; }

    /** Remembers which device is in use, which decides the prompts and whether focus is drawn. */
    private void device(InputHandler input) {
        double x = input.getMouseX() * pointerScale, y = input.getMouseY() * pointerScale;
        boolean button = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT) || input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT)
                || input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_MIDDLE) || MouseWheel.of(input).notches() != 0;
        boolean moved = input.hasMouseInputSeen() && !Double.isNaN(x) && (x != mouseX || y != mouseY);
        if (moved || button) {
            mouseX = x;
            mouseY = y;
            if (!pointer) hoverSince = tick;
            pointer = true;
            controller = false;
        } else if (pad.activity()) { pointer = false; controller = true; }
        else if (input.isAnyKeyJustPressed()) {
            controller = false;
            for (int key : new int[] {GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_TAB, GLFW_KEY_ENTER})
                if (MenuInput.textKeyPressed(input, key)) pointer = false;
        }
        ui.focusShown = !pointer;
    }

    private void browse(InputHandler input) {
        float[] at = dialogOrigin();
        if (pointer) browser.pointer((int) Math.floor(mouseX - at[0]), (int) Math.floor(mouseY - at[1]), true, input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT),
                input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT), MouseWheel.of(input).notches());
        browser.update(input);
        String chosen = browser.selected();
        if (chosen == null && !browser.cancelled()) return;
        browser = null;
        pad.consumeHeld();
        if (chosen != null) open(Path.of(chosen));
    }

    private void dialog(InputHandler input) {
        float[] at = dialogOrigin();
        int x = (int) Math.floor(mouseX - at[0]), y = (int) Math.floor(mouseY - at[1]);
        var mouse = new MasterTitlePointer(x, y, pointer, input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT),
                input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT), MouseWheel.of(input).notches());
        dialog.update(input, pointer ? mouse : null);
        switch (dialog.consumeResult()) {
            case ACCEPTED -> {
                String value = dialog.value().strip();
                if (value.isEmpty()) { dialog.reject(UiMessages.text("editor.sprite_studio.needs_text")); return; }
                if (dialogAccept.test(value)) dialog = null;
                pad.consumeHeld();
            }
            case CANCELLED -> { dialog = null; pad.consumeHeld(); }
            case NONE -> { }
        }
    }

    private float[] dialogOrigin() {
        return layout == null ? new float[] {0, 0} : new float[] {Math.round((layout.width() - 320) / 2f), Math.round((layout.height() - 224) / 2f)};
    }

    /** Handles the mouse; true when a press acted. */
    private boolean pointer(InputHandler input) {
        String hover = null;
        Widget over = pointer ? ui.at(mouseX, mouseY) : null;
        if (over != null && held != Held.STROKE && held != Held.PAN) hover = over.id;
        if (hover == null ? ui.hover != null : !hover.equals(ui.hover)) { ui.hover = hover; hoverSince = tick; }
        boolean shift = input.isShiftDown();
        if (onCanvas() && pointer) { cellX = view.cellX(mouseX); cellY = view.cellY(mouseY); }

        if (held == Held.STROKE || held == Held.PAN || held == Held.WIDGET) {
            if (dropped(input)) return true;
            if (!input.isMouseButtonDown(heldButton)) {
                if (held == Held.STROKE) canvas().release();
                if (held == Held.WIDGET) session().endChange();
                held = Held.NONE;
            } else if (held == Held.PAN) { view.pan(mouseX - panX, mouseY - panY); panX = mouseX; panY = mouseY; }
            else if (held == Held.WIDGET) {
                Page before = page;
                heldDrag.accept((int) Math.floor(mouseX));
                // The first real change may bring up a question, which ends the drag.
                if (page != before) held = Held.NONE;
            }
            else dragTo(cellX, cellY, shift);
            return true;
        }
        int wheel = MouseWheel.of(input).notches();
        if (wheel != 0) {
            if (over == null && onCanvas() && view.area().contains(mouseX, mouseY)) view.zoom(wheel, mouseX, mouseY);
            else if (over != null && over.id.startsWith("film.")) screen.scrollFilm(wheel);
            else ui.wheel(mouseX, mouseY, wheel);
        }
        boolean left = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT), right = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT);
        boolean middle = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_MIDDLE);
        if (!left && !right && !middle || held != Held.NONE) return false;
        if (over != null) {
            if (left) press(over, true);
            else if (right && over.secondary != null && over.enabled) { MenuFeedback.emit(MenuFeedback.Cue.CONFIRM); over.secondary.run(); }
            else if (right && !onCanvas()) back();
            return true;
        }
        if (!onCanvas()) { if (right) back(); return true; }
        if (!view.area().contains(mouseX, mouseY)) return true;
        ui.focus = null;
        if (middle || left && input.isKeyDown(GLFW_KEY_SPACE)) {
            hold(Held.PAN, middle ? GLFW_MOUSE_BUTTON_MIDDLE : GLFW_MOUSE_BUTTON_LEFT);
            panX = mouseX;
            panY = mouseY;
        } else if (input.isAltDown()) canvas().pick(cellX, cellY);
        else {
            hold(Held.STROKE, left ? GLFW_MOUSE_BUTTON_LEFT : GLFW_MOUSE_BUTTON_RIGHT);
            stroke(!left, shift);
        }
        return true;
    }

    /** Escape or East while a button is held takes back what it is doing. Letting go afterwards does nothing. */
    private boolean dropped(InputHandler input) {
        if (!MenuInput.textKeyPressed(input, GLFW_KEY_ESCAPE) && !pad.pressed(EAST)) return false;
        if (held == Held.WIDGET) session().cancelChange();
        else if (held != Held.PAN) canvas().cancel();
        held = Held.NONE;
        MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
        return true;
    }

    private double panX, panY;

    /** The ground's window moved; the cursor and a stroke under way stay on their spot of the level. */
    int scrollX(int pixels) { int moved = ground().scrollX(pixels); cellX -= moved; cursorX -= moved; ground.scrolled(moved, 0); return moved; }
    int scrollY(int pixels) { int moved = ground().scrollY(pixels); cellY -= moved; cursorY -= moved; ground.scrolled(0, moved); return moved; }
    /** Puts the key and pad cursor on a pixel. */
    void aim(int x, int y) { if (!pointer) { cellX = x; cellY = y; } }

    private void hold(Held kind, int button) { held = kind; heldButton = button; }

    private void stroke(boolean erases, boolean shift) {
        secondary = erases;
        heldShift = shift;
        cursorX = cellX;
        cursorY = cellY;
        canvas().press(cellX, cellY, erases, shift);
    }

    private void dragTo(int x, int y, boolean shift) {
        if (x == cursorX && y == cursorY && shift == heldShift) return;
        cursorX = x;
        cursorY = y;
        heldShift = shift;
        canvas().drag(x, y, secondary, shift);
    }

    private void press(Widget widget, boolean mouse) {
        if (!widget.enabled) return;
        if (widget.shows) {
            showing = mouse ? input -> input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT)
                    : input -> input.isKeyDown(GLFW_KEY_ENTER) || pad.held(SOUTH);
            return;
        }
        // Whoever pressed it knows what it is; its name need not cover the result.
        hoverSince = Long.MAX_VALUE / 2;
        if (widget.drag != null && mouse) {
            Page before = page;
            if (widget.run != null) widget.run.run();
            else widget.drag.accept((int) Math.floor(mouseX));
            // It may have brought up a question first.
            if (page != before) return;
            heldDrag = widget.drag;
            hold(Held.WIDGET, GLFW_MOUSE_BUTTON_LEFT);
            return;
        }
        if (widget.run == null) return;
        if (!widget.heard) MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        widget.run.run();
    }

    // ------------------------------------------------------------------ keyboard and pad

    private void keys(InputHandler input) {
        SpriteStudioSession session = session();
        if (held == Held.KEY || held == Held.PAD) {
            if (dropped(input)) return;
            boolean down = held == Held.PAD ? pad.held(SOUTH) : input.isKeyDown(heldButton);
            moveCursor(input);
            if (down) dragTo(cellX, cellY, input.isShiftDown());
            else { canvas().release(); held = Held.NONE; }
            return;
        }
        if (MenuInput.textKeyPressed(input, GLFW_KEY_ESCAPE) || pad.pressed(EAST)) { back(); return; }
        String typed = MenuInput.consumeText(input);
        if (page != Page.OFFER && page != Page.HELP && page != Page.CONFIRM && page != Page.IMPORT && (typed.contains("?") || pad.pressed(VIEW))) { open(Page.HELP); return; }
        if (page == Page.HELP && pad.pressed(VIEW)) { back(); return; }
        if (page == Page.WHEEL) { wheel(input); return; }
        if (page == Page.HELP) {
            int down = arrow(input, GLFW_KEY_DOWN) - arrow(input, GLFW_KEY_UP) + pad.navY();
            if (down != 0) { ui.scrollBy("help", 24 * down); return; }
        }
        if (session != null && shortcuts(input)) return;
        if (page == Page.STUDIO) {
            int show = commands.key(GLFW_KEY_A);
            if ((look() != null || session.linkedFrame()) && MenuInput.textKeyPressed(input, show) && !input.isAnyModifierDown()) { showing = held -> held.isKeyDown(show); return; }
            if (pad.pressed(MENU)) { open(Page.MENU); return; }
            if (pad.pressed(LT)) run("frame.previous");
            if (pad.pressed(RT)) run("frame.next");
        } else if (page == Page.GROUND) {
            if (pad.pressed(MENU)) { open(Page.MENU); return; }
            if (pad.pressed(LT)) command("ground.picture").run().run();
            if (pad.pressed(RT) && offered("ground.shape")) command("ground.shape").run().run();
        } else if (page == Page.MENU && pad.pressed(MENU)) { back(); return; }
        if (onCanvas() && ui.focus == null) canvasKeys(input);
        else pageKeys(input);
    }

    private boolean shortcuts(InputHandler input) {
        Page shown = page == Page.MENU || page == Page.HELP ? under : page;
        boolean drawing = shown == Page.STUDIO || shown == Page.GROUND;
        for (Command command : commands()) {
            boolean here = drawing || page == Page.GALLERY && session().creation() != null && command.group() == SpriteStudioCommands.Group.SPRITE
                    || !sheet(page) && page != Page.LOOKS && (command.id().equals("edit.undo") || command.id().equals("edit.redo")
                    || command.id().equals("sprite.import") || command.id().equals("sprite.looks"));
            if (!here || !command.pressed(input)) continue;
            if (commands.outOfSight(command)) { outOfSight(); return true; }
            if (!command.enabled().getAsBoolean()) continue;
            if (sheet(page)) fromSheet(command.run());
            else command.run().run();
            return true;
        }
        if (drawing && !input.isAnyModifierDown()) for (int digit = 0; digit <= 9; digit++)
            if (MenuInput.textKeyPressed(input, GLFW_KEY_0 + digit)) {
                if (ground() != null) ground.digit(digit);
                else if (tab == Tab.BEHAVIOUR) outOfSight();
                else chooseColor(digit);
                return true;
            }
        return false;
    }

    private void outOfSight() {
        say(UiMessages.text("editor.sprite_studio.toast.no_picture"));
        MenuFeedback.emit(MenuFeedback.Cue.ERROR);
    }

    private void canvasKeys(InputHandler input) {
        if (MenuInput.textKeyPressed(input, GLFW_KEY_TAB) || pad.pressed(L3)) { focusPanel(); return; }
        if (pad.pressed(NORTH)) {
            if (pages.wheel().isEmpty()) ui.focus = "piece." + ground().piece();
            else open(Page.WHEEL);
            return;
        }
        run(WEST, "edit.undo");
        run(R3, "edit.redo");
        if (pad.repeated(LB)) run("color.previous");
        if (pad.repeated(RB)) run("color.next");
        float zoom = pad.rightStick()[1];
        if (Math.abs(zoom) > .5f && tick % 8 == 0) view.zoom(zoom < 0 ? 1 : -1);

        int dx = arrow(input, GLFW_KEY_RIGHT) - arrow(input, GLFW_KEY_LEFT), dy = arrow(input, GLFW_KEY_DOWN) - arrow(input, GLFW_KEY_UP);
        if ((dx != 0 || dy != 0) && (ground() == null && input.isShiftDown() || canvas().carriedArea() != null)) { canvas().nudge(dx, dy); return; }
        moveCursor(input);
        boolean enter = MenuInput.textKeyPressed(input, GLFW_KEY_ENTER);
        if (enter && canvas().floating()) { canvas().deselect(); return; }
        if (enter || pad.pressed(SOUTH)) {
            hold(enter ? Held.KEY : Held.PAD, GLFW_KEY_ENTER);
            stroke(false, input.isShiftDown());
        }
    }

    private void run(EditorHudPad.Button button, String id) { if (pad.repeated(button)) run(id); }

    private void run(String id) {
        Command command = command(id);
        if (commands.outOfSight(command)) outOfSight();
        else if (command.enabled().getAsBoolean()) command.run().run();
    }

    private static int arrow(InputHandler input, int key) { return MenuInput.textKeyRepeated(input, key) ? 1 : 0; }

    /** Arrows and the d-pad move one pixel at a time; the stick glides. */
    private void moveCursor(InputHandler input) {
        if (pointer && held == Held.NONE) return;
        int dx = arrow(input, GLFW_KEY_RIGHT) - arrow(input, GLFW_KEY_LEFT), dy = arrow(input, GLFW_KEY_DOWN) - arrow(input, GLFW_KEY_UP);
        dx += (pad.repeated(DPAD_RIGHT) ? 1 : 0) - (pad.repeated(DPAD_LEFT) ? 1 : 0);
        dy += (pad.repeated(DPAD_DOWN) ? 1 : 0) - (pad.repeated(DPAD_UP) ? 1 : 0);
        // Whatever goes cell by cell moves that way too.
        if (ground() != null && ground().byCell()) { dx *= GroundSession.CELL; dy *= GroundSession.CELL; }
        float[] stick = pad.leftStick();
        float reach = ground() != null ? 2 : Math.max(canvas().width(), canvas().height()) / 90f;
        stickX = stick[0] == 0 ? 0 : stickX + stick[0] * Math.abs(stick[0]) * reach;
        stickY = stick[1] == 0 ? 0 : stickY + stick[1] * Math.abs(stick[1]) * reach;
        dx += (int) stickX;
        dy += (int) stickY;
        stickX -= (int) stickX;
        stickY -= (int) stickY;
        if (dx == 0 && dy == 0) return;
        cellX = Math.clamp(cellX + dx, 0, canvas().width() - 1);
        cellY = Math.clamp(cellY + dy, 0, canvas().height() - 1);
        view.reveal(cellX, cellY);
    }

    /** Keeps the cursor on the picture; a new sprite starts it in the middle. */
    private void homeCursor() {
        if (pointer || session() == null || ground() == null && session().creation() == null) return;
        var canvas = canvas();
        if (cellX < 0 || cellY < 0 || cellX >= canvas.width() || cellY >= canvas.height() || cursorX < 0) {
            cellX = canvas.width() / 2;
            cellY = canvas.height() / 2;
        }
    }

    private void focusPanel() {
        for (Widget widget : ui.widgets) if (widget.id.startsWith("panel.") && widget.focusable) {
            ui.focus = ground() != null ? ground.panelFocus(widget.id) : tab == Tab.ANIMATE ? "panel.role." + session().role() : "panel.color." + session().color();
            ui.focusShown = true;
            pointer = false;
            return;
        }
    }

    private void pageKeys(InputHandler input) {
        if (page == Page.STUDIO) {
            if ((MenuInput.textKeyPressed(input, GLFW_KEY_TAB) || pad.pressed(L3)) && tab != Tab.BEHAVIOUR) { ui.focus = null; homeCursor(); return; }
            int turn = (pad.pressed(RB) ? 1 : 0) - (pad.pressed(LB) ? 1 : 0);
            if (turn != 0) {
                Tab next = tab;
                do next = Tab.values()[Math.floorMod(next.ordinal() + turn, Tab.values().length)]; while (!offered("tab." + next.name().toLowerCase(Locale.ROOT)));
                tab(next);
                if (next != Tab.BEHAVIOUR) { build(null); focusPanel(); }
                return;
            }
        }
        if (page == Page.GROUND && (MenuInput.textKeyPressed(input, GLFW_KEY_TAB) || pad.pressed(L3))) { ui.focus = null; homeCursor(); return; }
        int dx = arrow(input, GLFW_KEY_RIGHT) - arrow(input, GLFW_KEY_LEFT) + pad.navX();
        int dy = arrow(input, GLFW_KEY_DOWN) - arrow(input, GLFW_KEY_UP) + pad.navY();
        Widget focused = ui.find(ui.focus);
        if (focused == null && ui.focus != null) { ui.focus = null; if (!onCanvas()) ui.move(0, 1); focused = ui.find(ui.focus); }
        if (dx != 0 && focused != null && focused.adjust != null && focused.enabled) focused.adjust.accept(Integer.signum(dx));
        else if ((dx != 0 || dy != 0) && ui.move(dy != 0 ? 0 : Integer.signum(dx), Integer.signum(dy))) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        focused = ui.find(ui.focus);
        if (focused == null) return;
        if (MenuInput.textKeyPressed(input, GLFW_KEY_ENTER) || pad.pressed(SOUTH)) press(focused, false);
        else if (pad.pressed(WEST) && focused.secondary != null) focused.secondary.run();
        else if (!sheet(page) && session() != null) run(WEST, "edit.undo");
    }

    /** Push the stick towards a tool and let go of the wheel button, or step round it and confirm. */
    private void wheel(InputHandler input) {
        float[] stick = pad.leftStick();
        List<Tool> tools = pages.wheel();
        int count = tools.size(), at = 0;
        for (int i = 0; i < count; i++) if (("wheel." + tools.get(i)).equals(ui.focus)) at = i;
        if (Math.hypot(stick[0], stick[1]) > .5) {
            at = Math.floorMod(Math.round((float) ((Math.atan2(stick[1], stick[0]) + Math.PI / 2) / (2 * Math.PI) * count)), count);
        } else {
            int step = arrow(input, GLFW_KEY_RIGHT) + arrow(input, GLFW_KEY_DOWN) - arrow(input, GLFW_KEY_LEFT) - arrow(input, GLFW_KEY_UP)
                    + (pad.repeated(DPAD_RIGHT) || pad.repeated(DPAD_DOWN) ? 1 : 0) - (pad.repeated(DPAD_LEFT) || pad.repeated(DPAD_UP) ? 1 : 0);
            at = Math.floorMod(at + step, count);
        }
        String next = "wheel." + tools.get(at);
        if (!next.equals(ui.focus)) { ui.focus = next; MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); }
        boolean moved = tools.get(at) != canvas().tool();
        if (pad.pressed(SOUTH) || MenuInput.textKeyPressed(input, GLFW_KEY_ENTER) || pad.released(NORTH) && moved) {
            tool(tools.get(at));
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            closeSheet();
            pad.consumeHeld();
        } else if (pad.pressed(NORTH)) back();
    }

    // ------------------------------------------------------------------ drawing

    private void build(EditorHudCanvas canvas) {
        ui.tick = tick;
        ui.begin(canvas, pictures, layout.uiScale());
        ui.forgetScrolls();
        Page ground = sheet(page) ? under : page;
        if (ground == Page.STUDIO && session() != null && session().creation() != null) screen.build(ui, layout);
        else if (ground == Page.GROUND && ground() != null) this.ground.build(ui, layout);
        else if (ground != page) {
            Page shown = page;
            page = ground;
            pages.build(ui, layout);
            page = shown;
        }
        if (page != Page.STUDIO && page != Page.GROUND) pages.build(ui, layout);
    }

    void draw(EditorHudCanvas canvas, EditorHudLayout shown) {
        layout = shown;
        canvas.rect(0, 0, layout.width(), layout.height(), BACKDROP, 1);
        SpriteStudioSession session = session();
        if (visit != workspace.visits() || (session == null) != (page == Page.OFFER)) enter();
        if (session != null) {
            pictures.retainSprites(look() == null ? session.shown().creations() : look().pictures());
            if (page != Page.LOOKS) pictures.forget("subject:");
            if (page != Page.IMPORT) pictures.forget("import:");
            if (!original()) pictures.forget("original");
            if (ground() != null) pictures.refresh(ground());
            else if (session.creation() != null) pictures.refresh(session, original() ? originalPicture() : session.creation());
        }
        build(canvas);
        toast(canvas);
        tip(canvas);
        EditorHudPainter.promptBar(canvas, layout.promptBar(), prompts(layout.width()), controller, pad, 0, (int) tick);
        if (dialog == null && browser == null) return;
        canvas.rect(0, 0, layout.width(), layout.height(), SHADOW, .6f);
        float[] at = dialogOrigin();
        canvas.menuPage(at[0], at[1], font -> { if (browser != null) browser.render(font, 320); else dialog.render(font, 320); });
    }

    private void toast(EditorHudCanvas canvas) {
        long left = toastUntil - tick;
        if (toast.isEmpty() || left <= 0) return;
        float alpha = Math.min(1, left / 20f), w = Math.min(layout.width() - 24, SpriteStudioUi.width(toast) + 20);
        int rows = SpriteStudioUi.rows(toast, w - 20);
        float h = rows * (SpriteStudioUi.line() + 2) + 9, x = Math.round((layout.width() - w) / 2);
        float y = layout.promptBar().y() - h - (!SpriteStudioScreen.compact(layout) ? onCanvas() ? 62 : 8 : onCanvas() ? 40 : page == Page.GALLERY ? Math.max(44, 2 * SpriteStudioUi.line() + 22) : 6);
        canvas.panel(x, y, w, h, PANEL_HIGHLIGHT, alpha);
        canvas.rect(x + 1, y + 1, 2, h - 2, GOLD, alpha);
        if (alpha == 1) ui.wrappedCentred(toast, x + 10, y + 5, w - 20, TEXT);
    }

    /** Names the control under the pointer after a moment, and the focused one at once. */
    private void tip(EditorHudCanvas canvas) {
        Widget widget = pointer ? tick - hoverSince >= TIP_DELAY && held == Held.NONE ? ui.find(ui.hover) : null : ui.find(ui.focus);
        if (widget == null || widget.tip.isEmpty() || dialog != null || browser != null) return;
        float cap = widget.key.isEmpty() || controller ? 0 : EditorHudPainter.keycapWidth(widget.key) + 5;
        float w = Math.min(layout.width() - 8, SpriteStudioUi.width(widget.tip) + cap + 12), h = Math.max(16, SpriteStudioUi.line() + 8);
        Rect r = widget.rect;
        float x = Math.clamp(Math.round(r.x() + (r.w() - w) / 2), 4, Math.max(4, layout.width() - w - 4));
        float y = r.bottom() + 4 + h < layout.promptBar().y() ? r.bottom() + 4 : r.y() - h - 4;
        // Beside the tool rail, so the tip never covers the next tool down.
        if (r.x() < 60 && onCanvas() && r.y() > 24 && r.w() < 30) { x = Math.min(r.right() + 24, layout.width() - w - 4); y = Math.round(r.y() + (r.h() - h) / 2); }
        canvas.panel(x, y, w, h, PANEL, 1);
        canvas.frame(x, y, w, h, 1, LINE, 1);
        canvas.text(widget.tip, x + 6, Math.round(y + (h - SpriteStudioUi.line()) / 2), EditorHudCanvas.Size.SMALL, TEXT, 1);
        if (cap > 0) EditorHudPainter.keycap(canvas, widget.key, x + w - cap, y + h / 2);
    }

    /** As many prompts as fit side by side; the way back and the help come first, and the help page has the rest. */
    List<EditorHud.Prompt> prompts(float width) {
        var fitting = new ArrayList<>(prompts());
        while (fitting.size() > 2 && EditorHudPainter.promptFit(fitting, controller, width).total() > width - 12) fitting.remove(fitting.size() - 3);
        return fitting;
    }

    private List<EditorHud.Prompt> prompts() {
        var back = new EditorHud.Prompt(Glyph.EAST, "Esc", page == Page.GALLERY && look() == null || page == Page.OFFER || page == Page.GROUND ? UiMessages.text("editor.sprite_studio.leave")
                : UiMessages.text("editor.sprite_studio.back"));
        var help = new EditorHud.Prompt(Glyph.VIEW, "?", UiMessages.text("editor.sprite_studio.prompt.help"));
        var choose = new EditorHud.Prompt(Glyph.SOUTH, "Enter", UiMessages.text("editor.sprite_studio.prompt.choose"));
        if (page == Page.OFFER) return List.of(choose, back);
        if (page == Page.HELP) return List.of(back);
        if (onCanvas() && ui.focus == null && canvas().floating())
            return List.of(new EditorHud.Prompt(Glyph.EAST, "Enter", UiMessages.text("editor.sprite_studio.prompt.put_down")), help);
        if (page == Page.GROUND) return ground.prompts(back, help, choose, pointer);
        if (page != Page.STUDIO) return List.of(choose, back, help);
        if (!onCanvas() || ui.focus != null) {
            if (tab == Tab.BEHAVIOUR && !controller) return List.of(choose, new EditorHud.Prompt(null, "Ctrl+Enter", UiMessages.text("editor.sprite_studio.command.place")), back, help);
            var tabs = new EditorHud.Prompt(Glyph.BUMPERS, look() == null ? "Shift+1-4" : "Shift+1 3", UiMessages.text("editor.sprite_studio.prompt.tabs"));
            return tab == Tab.BEHAVIOUR ? List.of(choose, tabs, back, help)
                    : List.of(choose, tabs, new EditorHud.Prompt(null, controller ? "L3" : "Tab", UiMessages.text("editor.sprite_studio.prompt.canvas")), back, help);
        }
        if (controller) return List.of(new EditorHud.Prompt(Glyph.SOUTH, "", SpriteStudioText.tool(session().tool())),
                new EditorHud.Prompt(Glyph.NORTH, "", UiMessages.text("editor.sprite_studio.prompt.tools")),
                new EditorHud.Prompt(Glyph.WEST, "", UiMessages.text("editor.sprite_studio.command.undo")),
                new EditorHud.Prompt(Glyph.BUMPERS, "", UiMessages.text("editor.sprite_studio.prompt.color")),
                new EditorHud.Prompt(null, "L3", UiMessages.text("editor.sprite_studio.prompt.panel")), back, help);
        if (!pointer) return List.of(new EditorHud.Prompt(null, "Enter", SpriteStudioText.tool(session().tool())),
                new EditorHud.Prompt(null, "Tab", UiMessages.text("editor.sprite_studio.prompt.panel")), back, help);
        return List.of(new EditorHud.Prompt(null, UiMessages.text("editor.sprite_studio.help.right"), session().tool() == Tool.PENCIL || session().tool() == Tool.LINE
                        || session().tool() == Tool.RECTANGLE || session().tool() == Tool.ELLIPSE ? UiMessages.text("editor.sprite_studio.tool.eraser") : UiMessages.text("editor.sprite_studio.tool.pick")),
                new EditorHud.Prompt(null, UiMessages.text("editor.sprite_studio.help.wheel"), UiMessages.text("editor.sprite_studio.help.zoom")), back, help);
    }
}
