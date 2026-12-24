package com.openggf.editor.sprite;

import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationLibrary;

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
    }

    private final Host host;
    private EditorProjectDocument document;
    private SpriteStudioSession session;
    private boolean active;

    public SpriteStudioWorkspace(Host host) { this.host = Objects.requireNonNull(host, "host"); }

    public boolean active() { return active; }

    public Host host() { return host; }

    public void activate() {
        host.finishPendingEdits();
        if (host.document() == null) {
            host.status(UiMessages.text("editor.sprite_studio.needs_project"));
            return;
        }
        active = true;
        session();
    }

    public void deactivate() {
        if (session != null) session.cancelStroke();
        active = false;
    }

    /** The session for the open project; a new one starts when the project or its library is replaced. */
    public SpriteStudioSession session() {
        EditorProjectDocument open = host.document();
        if (open == null) { session = null; document = null; return null; }
        if (session == null || document != open || session.library() != open.creations()) {
            document = open;
            session = new SpriteStudioSession(open.creations(), this::publish);
        }
        return session;
    }

    private void publish(CreationLibrary library) {
        document.setCreations(library);
        host.spriteEdited();
    }

    /** Leaves the studio with the open creation ready to place in the level. */
    public void placeInLevel() {
        if (session == null || session.creation() == null) return;
        String id = session.creation().id();
        deactivate();
        host.selectBrush(id);
    }
}
