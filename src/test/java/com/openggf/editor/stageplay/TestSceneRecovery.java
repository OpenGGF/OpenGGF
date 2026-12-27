package com.openggf.editor.stageplay;

import com.openggf.control.InputHandler;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.editor.stageplay.StageplayWorkspace.Action.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Scenes that were not saved when the program ended come back in the next session. */
class TestSceneRecovery {
    @TempDir Path directory;
    private Path copies, projects;

    @BeforeEach
    void folders() throws IOException {
        copies = directory.resolve("copies");
        projects = Files.createDirectories(directory.resolve("projects"));
    }

    /** A new session of the program over the same folders. */
    private StageplayWorkspace session() {
        var workspace = new StageplayWorkspace(new StageplayWorkspace.Host() {
            public StageplayDocument initialDocument() { return StageplayDocument.empty("s2", 0, 0, 100, 200, 320, 224); }
            public Path initialAssetRoot() { return projects; }
            public Path recoveryFolder() { return copies; }
        });
        workspace.activate();
        return workspace;
    }

    private static void rename(StageplayWorkspace workspace, String name) { workspace.controller().edit(document -> document.withName(name)); }

    private List<SceneRecovery.Copy> kept() { return new SceneRecovery(copies).list(); }

    /** Waits for what the workspace is still writing. */
    private List<SceneRecovery.Copy> eventually(int count) throws InterruptedException {
        for (int wait = 0; wait < 500 && kept().size() != count; wait++) Thread.sleep(10);
        assertEquals(count, kept().size());
        return kept();
    }

    private static void choose(StageplayWorkspace workspace, int row) {
        var input = new InputHandler();
        for (int i = 0; i < row; i++) press(workspace, input, GLFW_KEY_DOWN);
        press(workspace, input, GLFW_KEY_ENTER);
    }

    private static void press(StageplayWorkspace workspace, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        workspace.menu().update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
    }

    @Test
    void unsavedWorkIsKeptAtOnceAndThenEveryTwoMinutes() throws Exception {
        var workspace = session();
        workspace.keepCopy(1_000);
        assertTrue(kept().isEmpty(), "Nothing to lose yet");
        rename(workspace, "First");
        workspace.keepCopy(2_000);
        assertEquals("First", eventually(1).getFirst().name());
        rename(workspace, "Second");
        workspace.keepCopy(3_000);
        workspace.keepCopy(2_000 + StageplayWorkspace.RECOVERY_INTERVAL);
        for (int wait = 0; wait < 500 && !kept().getFirst().name().equals("Second"); wait++) Thread.sleep(10);
        assertEquals("Second", kept().getFirst().name());
        assertEquals(2_000 + StageplayWorkspace.RECOVERY_INTERVAL, kept().getFirst().savedAtMillis(), "Not again a second later");
    }

    @Test
    void aSceneThatWasNotSavedIsOfferedAndSavesWhereItCameFrom() throws Exception {
        var first = session();
        rename(first, "Finale");
        Path file = projects.resolve("finale.stageplay");
        first.saveTo(file);
        byte[] saved = Files.readAllBytes(file);
        rename(first, "Finale, longer");
        assertTrue(first.rescue());
        assertArrayEquals(saved, Files.readAllBytes(file), "The creator's own file is left alone");

        var second = session();
        assertEquals("Finale, longer", second.menu().actionEntries().getFirst().label());
        choose(second, 0);
        assertFalse(second.menu().isOpen());
        assertEquals("Finale, longer", second.controller().document().name());
        assertTrue(second.controller().dirty());
        assertNull(second.path());
        second.invoke(SAVE);
        assertEquals(file.toString(), second.menu().values().get("path"));
        second.menu().submit();
        choose(second, 0); // Replace the older one.
        assertEquals("Finale, longer", StageplayStore.read(file).name());
        eventually(0);
        assertFalse(session().menu().isOpen(), "Nothing left to offer");
    }

    @Test
    void copiesCanWaitOrBeDeleted() throws Exception {
        var first = session();
        rename(first, "Chase");
        assertTrue(first.rescue());

        var second = session();
        choose(second, 1); // A new scene.
        assertFalse(second.menu().isOpen());
        assertEquals(1, kept().size());

        var third = session();
        choose(third, 2); // Delete.
        eventually(0);
    }

    @Test
    void lettingChangesGoOrSavingThemRemovesTheCopy() throws Exception {
        var workspace = session();
        rename(workspace, "Sketch");
        workspace.keepCopy(1_000);
        eventually(1);
        workspace.invoke(NEW);
        choose(workspace, 1); // Discard.
        eventually(0);

        rename(workspace, "Keeper");
        workspace.keepCopy(2_000);
        eventually(1);
        workspace.saveTo(projects.resolve("keeper.stageplay"));
        eventually(0);
        workspace.keepCopy(3_000);
        assertTrue(workspace.rescue(), "Nothing unsaved");
        assertTrue(kept().isEmpty());
    }

    @Test
    void aTakeThatIsBeingRecordedIsRescuedToo() throws Exception {
        var workspace = session();
        workspace.invoke(ADD_ACTOR);
        workspace.menu().setValue("name", "Tails");
        workspace.menu().setValue("character", "tails");
        workspace.menu().setValue("mode", "POSER");
        workspace.menu().submit();
        workspace.controller().markSaved();
        workspace.invoke(RECORD);
        assertTrue(workspace.recording());
        for (int step = 0; step < 8; step++) workspace.recordStep(true, false, false, false);
        assertTrue(workspace.rescue());
        assertTrue(workspace.recording(), "Rescuing changes nothing in the editor");
        assertEquals(workspace.previewDocument(), new SceneRecovery(copies).read(kept().getFirst()).document());
    }

    @Test
    void anUnreadableCopyIsNotOffered() throws Exception {
        Files.createDirectories(copies);
        Files.writeString(copies.resolve("broken.json"), "{not about a scene");
        Files.writeString(copies.resolve("broken.stageplay"), "");
        assertFalse(session().menu().isOpen());
        assertTrue(Files.exists(copies.resolve("broken.stageplay")), "Left alone for someone to look at");
    }
}
