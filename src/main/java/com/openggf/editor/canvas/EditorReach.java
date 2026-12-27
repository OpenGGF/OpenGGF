package com.openggf.editor.canvas;

import com.openggf.editor.LevelEditorController;
import com.openggf.editor.selection.EditorPlacementOperations;
import com.openggf.editor.selection.PlacementFilter;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.util.BitSet;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What the level view shows and lets a creator touch. Locked things stay in sight but no click, box or
 * command takes hold of them; locks belong to the project and are undo steps. A hidden kind is only out of
 * sight in this view, and out of reach with it: the level itself, and so playtests and files, never change.
 */
public final class EditorReach implements PlacementFilter {
    public enum Kind { OBJECTS, RINGS, MARKS }

    private final LevelEditorController controller;
    private final Set<Kind> hidden = EnumSet.noneOf(Kind.class);
    // Asked for every placement on screen in every frame, so the locks are kept as bits.
    private final BitSet objects = new BitSet(), rings = new BitSet();
    private PlacementSelection known = PlacementSelection.EMPTY;
    private int revision, count;

    /** Only what is locked, to say so under the cursor. */
    private final PlacementFilter lockedOnly = new PlacementFilter() {
        @Override public boolean reaches(ObjectSpawn object) { return locked(object); }
        @Override public boolean reaches(RingSpawn ring) { return locked(ring); }
    };

    public EditorReach(LevelEditorController controller) { this.controller = controller; }

    public boolean shows(Kind kind) { return !hidden.contains(kind); }
    public Set<Kind> hidden() { return java.util.Collections.unmodifiableSet(hidden); }
    public boolean locked(ObjectSpawn object) { refresh(); return objects.get(object.layoutIndex()); }
    public boolean locked(RingSpawn ring) { refresh(); return rings.get(ring.placementId()); }
    /** How many things in the level are locked. */
    public int lockedCount() { refresh(); return count; }
    /** Whether anything is hidden or locked. */
    public boolean limited() { return !hidden.isEmpty() || lockedCount() > 0; }
    PlacementFilter lockedOnly() { return lockedOnly; }

    @Override public boolean reaches(ObjectSpawn object) { return shows(Kind.OBJECTS) && !locked(object); }
    @Override public boolean reaches(RingSpawn ring) { return shows(Kind.RINGS) && !locked(ring); }

    /** The part of a selection that can be touched. */
    public PlacementSelection of(PlacementSelection selection) {
        refresh();
        if (selection.isEmpty() || !limited()) return selection;
        var rest = selection.minus(known);
        return shows(Kind.OBJECTS) && shows(Kind.RINGS) ? rest : new PlacementSelection(
                shows(Kind.OBJECTS) ? rest.objects() : Set.of(), shows(Kind.RINGS) ? rest.rings() : Set.of());
    }

    /** Every change of the locks is a step in the history, so nothing is compared until there is one. */
    private void refresh() {
        var locked = controller.shelf().contents().locked();
        if (locked == known && (locked.isEmpty() || revision == controller.historyRevision())) return;
        known = locked;
        revision = controller.historyRevision();
        objects.clear();
        rings.clear();
        count = 0;
        var level = controller.currentLevel();
        if (level == null || locked.isEmpty()) return;
        for (ObjectSpawn object : level.getObjects()) if (locked.objects().contains(object.layoutIndex())) { objects.set(object.layoutIndex()); count++; }
        for (RingSpawn ring : level.getRings()) if (locked.rings().contains(ring.placementId())) { rings.set(ring.placementId()); count++; }
    }

    // ------------------------------------------------------------------ commands

    /** Locks what is selected or pointed at. With nothing selected, a locked thing under the cursor is unlocked and selected instead. */
    public void toggleLock() {
        var chosen = controller.placementSelection();
        if (chosen.isEmpty()) {
            CanvasHit locked = controller.canvas().lockedHere();
            if (locked != null) { unlock(controller.canvas().selectionOf(locked)); return; }
            CanvasHit here = controller.canvas().hover();
            if (here == null || !here.placement()) throw new IllegalStateException(UiMessages.text("editor.canvas.error.nothing_to_lock"));
            chosen = controller.canvas().selectionOf(here);
        }
        controller.shelf().lock(EditorPlacementOperations.normalize(controller.currentLevel(), controller.shelf().contents().locked().plus(chosen)));
        controller.selectPlacements(PlacementSelection.EMPTY);
        controller.setStatus(UiMessages.text("editor.canvas.status.locked", Map.of("count", chosen.size())));
    }

    private void unlock(PlacementSelection chosen) {
        controller.shelf().lock(controller.shelf().contents().locked().minus(chosen));
        controller.selectPlacements(chosen);
        controller.setStatus(UiMessages.text("editor.canvas.status.unlocked", Map.of("count", chosen.size())));
    }

    /** Hides a kind of thing, or shows it again. */
    public void toggle(Kind kind) {
        boolean back = hidden.remove(kind);
        if (!back) hidden.add(kind);
        controller.selectPlacements(controller.placementSelection());
        controller.setStatus(UiMessages.text(back ? "editor.canvas.status.shown_again" : "editor.canvas.status.hidden"));
    }

    /** What a creator puts down is always seen, so its kind comes back into sight. */
    public void reveal(boolean anyObject, boolean anyRing) {
        if (anyObject) hidden.remove(Kind.OBJECTS);
        if (anyRing) hidden.remove(Kind.RINGS);
    }

    /** Shows and unlocks everything. */
    public void bringBack() {
        if (!limited()) { controller.setStatus(UiMessages.text("editor.canvas.status.nothing_put_away")); return; }
        hidden.clear();
        if (lockedCount() > 0) controller.shelf().lock(PlacementSelection.EMPTY);
        controller.setStatus(UiMessages.text("editor.canvas.status.everything_back"));
    }

    /** Another level is shown, with all there is in it. */
    public void reset() { hidden.clear(); }
}
