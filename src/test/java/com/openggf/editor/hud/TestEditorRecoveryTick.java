package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.project.EditorProjectWorkspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Recovery copies must not depend on which editor window, page or studio has the tick. */
class TestEditorRecoveryTick extends EditorCanvasTestBase {
    @Test
    void unsavedWorkIsKeptWhileAnotherFrontEndOwnsEveryTick(@TempDir Path folder) {
        projects = new EditorProjectWorkspace(new Host(controller), folder);
        controller.setProjects(projects);
        try {
            projects.openProject(document);
            editor.setFrontEnd(new EditorInputHandler.FrontEnd() {
                public boolean update(InputHandler in) { return true; }
                public void finishPendingEdits() { }
            });
            place(MONITOR, 128, 128);
            tick();
            projects.safety().flush();
            assertEquals(1, projects.safety().listRecoveries().size());
        } finally {
            projects.close();
        }
    }
}
