package com.openggf.stageplay;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Shared authoring session for the in-engine and desktop editors. Confined to the
 * editor thread; transport and selection are separate from document undo history.
 */
public final class StageplayController {
    private static final int HISTORY_LIMIT = 128;
    // Revisions are whole scenes, so props and holds share the document's undo, redo and dirty state.
    private final Deque<StageplayScene> undo = new ArrayDeque<>();
    private final Deque<StageplayScene> redo = new ArrayDeque<>();
    private StageplayScene scene;
    private StageplayScene savedScene;
    private StageplayDocument document;
    private int frame;
    private boolean playing;
    private String selectedActorId = "";
    private long generation;

    public StageplayController(StageplayDocument document) {
        replace(document);
    }

    public StageplayController(StageplayScene scene) {
        replace(scene);
    }

    public StageplayDocument document() { return document; }
    /** Picture props and holds of the current revision. */
    public StageplayStaging staging() { return scene.staging(); }
    public StageplayScene scene() { return scene; }

    /** Monotonic authoring/transport identity, including changes later undone. */
    long generation() { return generation; }

    /** Loads a document as saved and starts a fresh authoring/transport session. */
    public void replace(StageplayDocument value) {
        // Editing only the document of a scene with props would save it without them.
        if (StageplayStore.leftStagingBehind(value))
            throw new IllegalArgumentException("This scene has picture props or holds; open it with them (StageplayScene)");
        replace(StageplayScene.of(Objects.requireNonNull(value, "document")));
    }

    /** Loads a scene, with its props and holds, as saved and starts a fresh session. */
    public void replace(StageplayScene value) {
        scene = Objects.requireNonNull(value, "scene");
        document = value.document();
        savedScene = value;
        undo.clear();
        redo.clear();
        frame = 0;
        playing = false;
        selectedActorId = "";
        generation++;
    }

    /** One successful operation is one undo step; rejected/no-op edits preserve history. */
    public boolean edit(UnaryOperator<StageplayDocument> operation) {
        StageplayDocument next = Objects.requireNonNull(operation.apply(document), "edit result");
        if (next.equals(document)) return false;
        // Holds naming a removed cast member, and keys past a shortened end, go with them.
        return commit(new StageplayScene(next, scene.staging().reconciledWith(next)));
    }

    /** Edits props and holds (and the document, if needed) as one undo step. */
    public boolean editScene(UnaryOperator<StageplayScene> operation) {
        StageplayScene next = Objects.requireNonNull(operation.apply(scene), "edit result");
        if (next.equals(scene)) return false;
        return commit(next);
    }

    private boolean commit(StageplayScene next) {
        push(undo, scene);
        redo.clear();
        set(next);
        return true;
    }

    private void set(StageplayScene value) {
        scene = value;
        document = value.document();
        generation++;
        reconcile();
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        push(redo, scene);
        set(undo.removeLast());
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) return false;
        push(undo, scene);
        set(redo.removeLast());
        return true;
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public void markSaved() { savedScene = scene; }
    /** An imported source has no saved canonical counterpart; history and transport stay untouched. */
    public void markUnsaved() { savedScene = null; }
    public boolean dirty() { return !scene.equals(savedScene); }
    /** Host resource roots must remain valid for every reachable undo/redo revision. */
    public boolean anyRevision(java.util.function.Predicate<StageplayDocument> predicate) {
        Objects.requireNonNull(predicate);
        return predicate.test(document) || undo.stream().map(StageplayScene::document).anyMatch(predicate)
                || redo.stream().map(StageplayScene::document).anyMatch(predicate);
    }
    /** As {@link #anyRevision}, over whole scenes (prop pictures are relative assets too). */
    public boolean anySceneRevision(java.util.function.Predicate<StageplayScene> predicate) {
        Objects.requireNonNull(predicate);
        return predicate.test(scene) || undo.stream().anyMatch(predicate) || redo.stream().anyMatch(predicate);
    }
    public int frame() { return frame; }
    public void seek(int value) {
        int next = Math.clamp(value, 0, document.durationFrames() - 1);
        if (next != frame) { frame = next; generation++; }
    }

    /** Playing again at the end restarts from frame zero. */
    public void play() {
        int previousFrame = frame;
        boolean wasPlaying = playing;
        if (frame == document.durationFrames() - 1) frame = 0;
        playing = document.durationFrames() > 1;
        if (previousFrame != frame || wasPlaying != playing) generation++;
    }

    public void pause() { if (playing) { playing = false; generation++; } }
    public boolean playing() { return playing; }

    /** Advances one presentation frame; never mutates gameplay or commits outcomes. */
    public boolean advance() {
        if (!playing) return false;
        if (frame >= document.durationFrames() - 1) {
            playing = false;
            generation++;
            return false;
        }
        frame++;
        generation++;
        if (frame == document.durationFrames() - 1) playing = false;
        return true;
    }

    public String selectedActorId() { return selectedActorId; }

    /** Empty string clears selection. */
    public void selectActor(String id) {
        Objects.requireNonNull(id, "id");
        if (!id.isEmpty() && document.actors().stream().noneMatch(actor -> actor.id().equals(id))
                && document.objectActors().stream().noneMatch(actor -> actor.id().equals(id))) {
            throw new IllegalArgumentException("Unknown actor: " + id);
        }
        if (!selectedActorId.equals(id)) { selectedActorId = id; generation++; }
    }

    private void reconcile() {
        playing = false;
        seek(frame);
        if (document.actors().stream().noneMatch(actor -> actor.id().equals(selectedActorId))
                && document.objectActors().stream().noneMatch(actor -> actor.id().equals(selectedActorId))) selectedActorId = "";
    }

    private static void push(Deque<StageplayScene> history, StageplayScene value) {
        if (history.size() == HISTORY_LIMIT) history.removeFirst();
        history.addLast(value);
    }
}
