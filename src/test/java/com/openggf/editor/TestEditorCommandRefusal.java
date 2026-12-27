package com.openggf.editor;

import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.junit.jupiter.api.Assertions.*;

/** Both editors run what the creator chooses through this: a refusal becomes a message, a fault in the engine does not. */
class TestEditorCommandRefusal {
    private final LevelEditorController editor = new LevelEditorController();

    @Test
    void aRefusalSaysWhyAndAFaultIsNotHidden() {
        for (RuntimeException refusal : new RuntimeException[] {new IllegalStateException("Open a project first"),
                new IllegalArgumentException("Open a project first"), new UnsupportedOperationException("Open a project first"),
                new UncheckedIOException("Open a project first", new IOException()), new ModZoneRegistrationException("a-mod", "Open a project first")}) {
            editor.setStatus("");
            editor.attempt(() -> { throw refusal; });
            assertEquals(refusal.getMessage(), editor.statusText());
        }
        editor.attempt(() -> { throw new IllegalStateException(); });
        assertEquals(UiMessages.text("editor.hud.command_failed"), editor.statusText());
        assertThrows(NullPointerException.class, () -> editor.attempt(() -> { throw new NullPointerException(); }));
    }
}
