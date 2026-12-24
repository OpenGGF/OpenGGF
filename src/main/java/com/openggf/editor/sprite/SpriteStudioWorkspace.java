package com.openggf.editor.sprite;

import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.level.Palette;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.List;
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
        /** Called whenever a finished Sprite Studio edit is published to the project. */
        default void spriteEdited() { }
        /** Offers to make a project from the level on screen; called after the studio has closed. */
        default void makeProject() { }
        /** One of the level's four palette lines, or null when there is no level to ask. */
        default Palette levelPalette(int line) { return null; }
    }

    /** A host command shown in the studio's menu, such as importing a picture. */
    public record Command(String label, Runnable run) {
        public Command { Objects.requireNonNull(label); Objects.requireNonNull(run); }
    }

    private final Host host;
    private EditorProjectDocument document;
    private SpriteStudioSession session;
    private boolean active;
    private int visits;
    private List<Command> pictureCommands = List.of();

    public SpriteStudioWorkspace(Host host) { this.host = Objects.requireNonNull(host, "host"); }

    public boolean active() { return active; }

    /** Counts openings, so a front end can start each visit on its first page. */
    public int visits() { return visits; }

    /** Where a visit starts when the level or its library asked for one sprite or for a new one. */
    public enum Start { USUAL, SPRITE, NEW }
    private Start start = Start.USUAL;

    /** Opens the studio on one of the project's sprites. */
    public void activateOn(String id) {
        activate();
        if (session == null || session.library().find(id) == null) return;
        session.open(id);
        start = Start.SPRITE;
    }

    /** Opens the studio where a new sprite is started. */
    public void activateNew() {
        activate();
        if (session != null) start = Start.NEW;
    }

    /** Where this visit starts, told once. */
    public Start takeStart() {
        Start asked = start;
        start = Start.USUAL;
        return asked;
    }

    public Host host() { return host; }

    /** Commands that bring pictures in or take them out; the first also appears where a new sprite starts. */
    public void setPictureCommands(List<Command> commands) { pictureCommands = List.copyOf(commands); }

    public List<Command> pictureCommands() { return pictureCommands; }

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

    /** The session for the open project; a new one starts when the project or its library is replaced. */
    public SpriteStudioSession session() {
        EditorProjectDocument open = host.document();
        if (open == null) { session = null; document = null; return null; }
        if (session == null || document != open || session.library() != open.creations()) {
            document = open;
            session = new SpriteStudioSession(open.creations(), this::publish, this::levelColors);
        }
        return session;
    }

    private void publish(CreationLibrary library) {
        document.setCreations(library);
        host.spriteEdited();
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

    public void makeProject() {
        deactivate();
        host.makeProject();
    }

    /** Leaves the studio with the open creation ready to place in the level. */
    public void placeInLevel() {
        if (session == null || session.creation() == null) return;
        String id = session.creation().id();
        deactivate();
        host.selectBrush(id);
    }
}
