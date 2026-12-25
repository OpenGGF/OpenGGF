package com.openggf.editor.stamp;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.game.MenuTextEditor;
import com.openggf.i18n.UiMessages;

import java.util.List;
import java.util.Map;

/**
 * Stamps, favourites, recently used things and locks of the level being edited. They live in the open
 * project; without one, all but the stamps last until another level is opened and stamps are not
 * available. Changes to stamps and locks are undo steps.
 */
public final class EditorShelf {
    private final LevelEditorController controller;
    private ProjectShelf session = ProjectShelf.EMPTY;

    public EditorShelf(LevelEditorController controller) { this.controller = controller; }

    /** Another level is being edited; what was kept for the last one means nothing here. */
    public void forget() { session = ProjectShelf.EMPTY; }

    private EditorProjectDocument document() { return controller.projects() == null ? null : controller.projects().document(); }
    public boolean keepsStamps() { return document() != null; }
    public ProjectShelf contents() { return document() == null ? session : document().shelf(); }

    private void keep(ProjectShelf value) {
        if (document() == null) session = value;
        else document().setShelf(value);
    }

    // ------------------------------------------------------------------ favourites and recents

    public boolean isFavourite(EditorStockObjectPalette.Entry entry) { return contents().favouriteObjects().contains(entry.id()); }
    public boolean isFavouriteBlock(int block) { return contents().favouriteBlocks().contains(block); }
    public void toggleFavourite(EditorStockObjectPalette.Entry entry) { keep(contents().togglingObject(entry.id())); }
    public void toggleFavouriteBlock(int block) { keep(contents().togglingBlock(block)); }
    public void used(EditorStockObjectPalette.Entry entry) { keep(contents().usedObject(entry.id())); }
    public void usedBlock(int block) { if (block >= 0 && block < 256) keep(contents().usedBlock(block)); }

    // ------------------------------------------------------------------ locks

    /** From now on exactly these placements are locked. */
    public void lock(PlacementSelection locked) {
        var before = contents().locked();
        controller.executeCommand(new EditorCommand() {
            @Override public void apply() { keep(contents().withLocked(locked)); }
            @Override public void undo() { keep(contents().withLocked(before)); }
        });
    }

    // ------------------------------------------------------------------ stamps

    /** Asks for a name, then keeps the current selection as a stamp. */
    public void save() {
        requireProject();
        Stamp copied = controller.selectionAsStamp(freeName());
        ask(UiMessages.text("editor.canvas.stamp.save_title"), copied.name(), UiMessages.text("editor.canvas.stamp.save"), name -> add(copied.named(name)));
    }

    public void rename(Stamp stamp) {
        requireProject();
        ask(UiMessages.text("editor.canvas.stamp.rename_title"), stamp.name(), UiMessages.text("editor.canvas.stamp.rename"), name -> {
            if (!name.equals(stamp.name())) change(contents().replacing(stamp, stamp.named(name)));
        });
    }

    public void delete(Stamp stamp) {
        change(contents().replacing(stamp, null));
        controller.setStatus(UiMessages.text("editor.canvas.status.stamp_deleted", Map.of("name", stamp.name())));
    }

    public void place(Stamp stamp) { controller.beginStamp(stamp); }

    // ------------------------------------------------------------------ ready-made pieces

    private ReadyPieces pieces() { return controller.projects() == null ? ReadyPieces.NONE : controller.projects().readyPieces(); }

    /** Pieces of the game's own acts that fit the open project as it is now. */
    public List<Stamp> ready() {
        return document() == null ? List.of() : pieces().fitting(document().level(), controller::createsObject);
    }

    /** The act a ready-made piece comes from, counted from 1; 0 for a stamp of the creator's own. */
    public int act(Stamp stamp) { return pieces().act(stamp); }

    private void add(Stamp stamp) {
        if (contents().stamps().size() >= ProjectShelf.MAX_STAMPS)
            throw new IllegalStateException(UiMessages.text("editor.canvas.error.too_many_stamps", Map.of("limit", ProjectShelf.MAX_STAMPS)));
        change(contents().withStamp(stamp));
        controller.setStatus(UiMessages.text("editor.canvas.status.stamp_saved", Map.of("name", stamp.name())));
    }

    /** The first "Stamp 1", "Stamp 2"... nobody has taken. */
    private String freeName() {
        for (int number = 1; ; number++) {
            String name = UiMessages.text("editor.canvas.stamp.default_name", Map.of("number", number));
            if (contents().stamp(name) == null) return name;
        }
    }

    private void ask(String title, String value, String submit, java.util.function.Consumer<String> named) {
        controller.projects().menu().showForm(title, List.of(new EditorProjectMenu.Field("name", UiMessages.text("editor.canvas.stamp.name"),
                value, MenuTextEditor.Mode.TEXT, Stamp.MAX_NAME)), submit, values -> {
            String name = values.get("name").strip();
            if (name.isEmpty()) throw new IllegalArgumentException(UiMessages.text("editor.canvas.error.stamp_needs_name"));
            Stamp taken = contents().stamp(name);
            if (taken != null && !taken.name().equals(value)) throw new IllegalArgumentException(UiMessages.text("editor.canvas.error.stamp_name_taken", Map.of("name", name)));
            named.accept(name);
        });
    }

    private void requireProject() {
        if (!keepsStamps()) throw new IllegalStateException(UiMessages.text("editor.canvas.error.stamps_need_project"));
    }

    private void change(ProjectShelf after) {
        requireProject();
        var target = document();
        var before = target.shelf().stamps();
        // Favourites and recents change without an undo step, so undoing leaves them as they are now.
        controller.executeCommand(new EditorCommand() {
            @Override public void apply() { target.setShelf(target.shelf().withStamps(after.stamps())); }
            @Override public void undo() { target.setShelf(target.shelf().withStamps(before)); }
        });
    }
}
