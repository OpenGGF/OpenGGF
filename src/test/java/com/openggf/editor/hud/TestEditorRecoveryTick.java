package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Recovery copies must not depend on which editor window, page or studio has the tick. */
class TestEditorRecoveryTick extends EditorCanvasTestBase {
    @Test
    void unsavedWorkIsKeptWhileAnotherFrontEndOwnsEveryTick(@TempDir Path folder) {
        // setUp's first tick can still be writing a recovery under home.
        // finishCopies closes only the workspace currently installed here.
        projects.close();
        projects = new EditorProjectWorkspace(new Host(controller), folder);
        controller.setProjects(projects);
        projects.openProject(document);
        editor.setFrontEnd(new EditorInputHandler.FrontEnd() {
            public boolean update(InputHandler in) { return true; }
            public void finishPendingEdits() { }
        });
        assertEquals(0, projects.safety().listRecoveries().size());
        place(MONITOR, 128, 128);
        tick();
        projects.safety().flush();
        assertEquals(1, projects.safety().listRecoveries().size());
    }

    /** The copy is written on another thread, so it can finish while a creator is reading why something was refused. */
    @Test
    void aSavedBackupIsAnnouncedOnlyWhenNoOtherMessageIsShowing() {
        String saved = UiMessages.text("editor.welcome.autosave.done");
        place(MONITOR, 128, 128);
        projects.safety().flush();
        for (int i = 0; i < 400; i++) tick();

        controller.setStatus("That does not fit here");
        projects.safety().autosaveBeforePlaytest(document, 0, projects.safety().lastCompletedAutosaveMillis() + 1);
        projects.safety().flush();
        for (int i = 0; i < 100; i++) tick();
        assertEquals("That does not fit here", controller.statusText());
        for (int i = 0; i < 100; i++) tick();
        assertEquals(saved, controller.statusText(), "It follows once the message has gone");
        assertEquals(1, projects.safety().listRecoveries().size());
    }
}
