package com.openggf.editor.sprite;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace.Adoption;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The Sprite Studio: draws custom sprites for the open project. Both editors present this one
 * model. It has its own undo history; every finished edit goes straight into the project, so
 * saving, playtesting and exporting always see the current pictures.
 */
public final class SpriteStudioWorkspace {
    /** Engine services the studio needs. */
    public interface Host {
        /** The open project, or null while a stock level is being edited. */
        EditorProjectDocument document();
        void finishPendingEdits();
        /** Makes this creation the brush for placing objects in the level. */
        void selectBrush(String creationId);
        void status(String message);
        /** Runs a change to the level as a step of the level's own undo history. */
        void execute(EditorCommand command);
        /** Called whenever a finished Sprite Studio edit is published to the project. */
        default void spriteEdited() { }
        /** Makes a project from the level on screen; after {@code NONE} the host has taken over. */
        default Adoption makeProject() { return Adoption.NONE; }
        /** Saves the project as the editor's own save command does. */
        default void saveProject() { }
        /** One of the level's four palette lines, or null when there is no level to ask. */
        default Palette levelPalette(int line) { return null; }
    }

    private final Host host;
    private EditorProjectDocument document;
    private SpriteStudioSubject subject;
    private SpriteStudioSession session;
    private boolean active;
    private int visits;
    /** Where deleted sprites stood in the level, so that undoing the deletion brings those back too. */
    private final Map<String, List<ObjectSpawn>> stood = new HashMap<>();
    /** What the project made of the last edit; it keeps a sprite that still stands in the level. */
    private CreationLibrary completed;
    private Path dropped;

    public SpriteStudioWorkspace(Host host) { this.host = Objects.requireNonNull(host, "host"); }

    public boolean active() { return active; }

    /** Counts openings, so a front end can start each visit on its first page. */
    public int visits() { return visits; }

    public Host host() { return host; }

    /** Opens the studio. Without a project it opens on an offer to make one. */
    public void activate() {
        host.finishPendingEdits();
        if (!active) visits++;
        active = true;
        session();
    }

    public void deactivate() {
        if (session != null) { session.settle(); session.endChange(); }
        active = false;
    }

    /** The session for the open project. It carries on when something else changes the project's sprites. */
    public SpriteStudioSession session() {
        EditorProjectDocument open = host.document();
        if (open == null) { session = null; subject = null; document = null; stood.clear(); return null; }
        if (session == null || document != open) {
            document = open;
            stood.clear();
            subject = new Sprites();
            session = new SpriteStudioSession(subject.library(), subject::publish, this::levelColors);
        } else session.follow(subject.library(), subject.library() == completed);
        return session;
    }

    /** What the session edits; null without a project. */
    public SpriteStudioSubject subject() { return subject; }

    /** The project's own sprites. */
    private final class Sprites implements SpriteStudioSubject {
        @Override public String title() { return UiMessages.text("editor.sprite_studio.gallery"); }
        @Override public CreationLibrary library() { return document.creations(); }
        @Override public void publish(CreationLibrary edited) {
            document.setCreations(edited);
            completed = document.creations();
            host.spriteEdited();
        }
    }

    private int[] levelColors(int line) {
        Palette palette = host.levelPalette(line);
        if (palette == null) return SpriteStudioPalettes.Preset.TOYBOX.words();
        int[] words = new int[CreationPalette.SIZE];
        for (int i = 1; i < words.length; i++) {
            Palette.Color color = palette.getColor(i);
            words[i] = CreationPalette.nearest((color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255);
        }
        return words;
    }

    // ------------------------------------------------------------------ sprites that stand in the level

    /** How many copies of a sprite stand in the level. */
    public int placed(String id) { return document == null ? 0 : document.placedCreations(id); }

    /** The sprites that stand in the level and would be gone with {@code target}, such as after an undo. */
    public List<CreationDefinition> stranded(CreationLibrary target) {
        return target == null ? List.of() : session.library().creations().stream()
                .filter(creation -> target.find(creation.id()) == null && placed(creation.id()) > 0).toList();
    }

    /** Takes a sprite out of the level before it is deleted. */
    public void removeFromLevel(String id) {
        List<ObjectSpawn> standing = document.creationPlacements(id);
        if (standing.isEmpty()) return;
        host.execute(document.removePlacedCreations(id));
        stood.put(id, standing);
    }

    public void undo() { session.undo(); returnToLevel(); }

    public void redo() { session.redo(); returnToLevel(); }

    private void returnToLevel() {
        stood.entrySet().removeIf(entry -> {
            if (session.library().find(entry.getKey()) == null) return false;
            // The level's own undo may already have put them back.
            if (placed(entry.getKey()) == 0) host.execute(document.returnPlacedCreations(entry.getValue()));
            return true;
        });
    }

    // ------------------------------------------------------------------ the way in and out

    /** Makes a project from the level on screen and carries on with the first sprite. */
    public Adoption makeProject() {
        host.finishPendingEdits();
        active = false;
        Adoption made = host.makeProject();
        if (made != Adoption.NONE) activate();
        return made;
    }

    /** Leaves the studio with the open creation ready to place in the level. */
    public void placeInLevel() {
        if (session == null || session.creation() == null) return;
        String id = session.creation().id();
        deactivate();
        host.selectBrush(id);
    }

    /** Takes a file dropped on the window while the studio is open; false when it is not for the studio. */
    public boolean drop(List<Path> files) {
        if (!active || host.document() == null || files.size() != 1 || !SpriteStudioFiles.readable(files.getFirst())) return false;
        dropped = files.getFirst();
        return true;
    }

    /** The dropped file, once. */
    public Path takeDropped() {
        Path file = dropped;
        dropped = null;
        return file;
    }
}
