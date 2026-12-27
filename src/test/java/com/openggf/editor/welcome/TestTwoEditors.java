package com.openggf.editor.welcome;

import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Two editors at once, such as the game's own and the desktop one: neither can lose the other's work. */
class TestTwoEditors {
    @TempDir Path temp;
    private Path folder, hub, file;
    private EditorProjectWorkspace first, second;

    @BeforeEach
    void open() throws Exception {
        folder = Files.createDirectories(temp.resolve("projects"));
        hub = temp.resolve("hub");
        file = folder.resolve("hill.ogfproject");
        new EditorProjectStore().save(file, TestProjectSafetyAndHub.samplePlayableDocument("Hill", GameId.S2));
        first = TestProjectSafetyAndHub.dummyWorkspace(folder, hub);
        second = TestProjectSafetyAndHub.dummyWorkspace(folder, hub);
    }

    @AfterEach
    void close() { first.close(); second.close(); }

    @Test
    void eachKeepsItsOwnRecoveryCopy() throws Exception {
        try (var a = new ProjectSafetyService(hub, 1_000L); var b = new ProjectSafetyService(hub, 1_000L)) {
            var store = new EditorProjectStore();
            var inA = store.open(file);
            var inB = store.open(file);
            // Both have looked at the project before either changes it.
            assertFalse(a.maybeAutosave(inA, 0, 5_000L));
            assertFalse(b.maybeAutosave(inB, 0, 5_000L));
            edit(inA, 1);
            edit(inB, 2);
            assertTrue(a.maybeAutosave(inA, 1, 10_000L));
            a.flush();
            assertTrue(b.maybeAutosave(inB, 1, 10_000L));
            b.flush();
            a.clearRecoveryFor(inA);
            var left = b.listRecoveries();
            assertEquals(1, left.size(), "Saving in one editor leaves the other's copy alone");
            assertEquals(2, block(store.openAsUnsaved(left.getFirst().projectFile())));

            assertTrue(a.listRecoveries().isEmpty(), "Work that is still open elsewhere is not lost, so it is not offered");
            a.clearRecoverySlot(left.getFirst().slotId());
            assertThrows(java.io.IOException.class, () -> a.restoreRecovery(left.getFirst()));
            assertEquals(1, b.listRecoveries().size());
        }
        try (var next = new ProjectSafetyService(hub, 1_000L)) {
            assertEquals(2, block(next.restoreRecovery()), "Once that editor is gone the next one finds what it left");
        }
    }

    @Test
    void aSlotThatWasEmptiedAndTakenIsNotSharedAgain() throws Exception {
        try (var a = new ProjectSafetyService(hub, 1_000L); var b = new ProjectSafetyService(hub, 1_000L)) {
            var store = new EditorProjectStore();
            var inA = store.open(file);
            var inB = store.open(file);
            edit(inA, 1);
            assertTrue(a.maybeAutosave(inA, 1, 5_000L));
            a.flush();
            a.clearRecoverySlot(inA.recoverySlotId());
            edit(inB, 2);
            assertTrue(b.maybeAutosave(inB, 1, 10_000L));
            b.flush();
            edit(inA, 3);
            assertTrue(a.maybeAutosave(inA, 2, 10_000L));
            a.flush();
            assertNotEquals(inA.recoverySlotId(), inB.recoverySlotId());
            assertEquals(3, block(a.restoreRecovery()));
            assertEquals(2, block(b.restoreRecovery()));
        }
    }

    private static void open(EditorProjectWorkspace editor, Path project) {
        editor.openMenu();
        String command = UiMessages.text("editor.editor_project_workspace.open_project_10m6ezn");
        editor.menu().runAction(editor.menu().actionEntries().stream().map(entry -> entry.label()).toList().indexOf(command));
        editor.menu().setValue("path", project.toString());
        editor.menu().submit();
        assertNull(editor.menu().error());
        assertNotNull(editor.document());
    }

    private static void edit(EditorProjectDocument document, int block) { document.level().setBlockInMap(0, 2, 1, block); }
    private static int block(EditorProjectDocument document) { return Byte.toUnsignedInt(document.level().getMap().getValue(0, 2, 1)); }

    @Test
    void onlyTheFirstWritesTheProject() throws Exception {
        open(first, file);
        open(second, file);
        edit(first.document(), 1);
        first.save();
        assertFalse(first.menu().isOpen());
        byte[] saved = Files.readAllBytes(file);
        edit(second.document(), 2);
        second.save();
        assertArrayEquals(saved, Files.readAllBytes(file), "The second editor does not write over what the first has saved");

        Path offered = Path.of(second.menu().values().get("path"));
        assertEquals(folder, offered.getParent());
        assertFalse(Files.exists(offered), "It is asked for a file of its own");
        second.menu().setValue("path", file.toString());
        second.menu().submit();
        if (second.menu().error() == null) second.menu().runAction(1);
        assertEquals(UiMessages.text("editor.welcome.save.open_elsewhere"), second.menu().error());
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertTrue(second.document().isModified());

        second.saveAs();
        second.menu().setValue("path", offered.toString());
        second.menu().submit();
        assertNull(second.menu().error());
        assertEquals(offered, second.document().path());
        assertEquals(2, block(new EditorProjectStore().open(offered)));

        // The first still writes its own, and leaves it when it is done.
        edit(first.document(), 3);
        first.save();
        assertEquals(3, block(new EditorProjectStore().open(file)));
        first.requestClose();
        open(second, file);
        assertEquals(file, second.document().path());
    }

    @Test
    void lookingAtAProjectThatIsOpenElsewhereLeavesNothingToSave() throws Exception {
        open(first, file);
        open(second, file);
        assertNull(second.document().path());
        assertFalse(second.document().isModified());
        assertEquals(folder, second.document().assetDirectory(), "Its music and pictures are still found");
        second.requestClose();
        assertNull(second.document());
        assertFalse(second.menu().isOpen(), "There is nothing to ask");
    }

    @Test
    void savingUnderAnotherNameLeavesTheFirstFileToOthers() throws Exception {
        open(first, file);
        Path other = folder.resolve("Other.OGFPROJECT");
        first.saveAs();
        first.menu().setValue("path", other.toString());
        first.menu().submit();
        assertNull(first.menu().error());
        assertEquals(other, first.document().path(), "The ending may be in capitals");
        open(second, file);
        assertEquals(file, second.document().path());
        open(second, other);
        assertNull(second.document().path());
        assertTrue(first.safety().claim(file), "The second has gone on to another project");
    }

    @Test
    void anEditorThatEndsLetsGoOfItsWork() throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classes = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var other = new ProcessBuilder(java, "-Xmx64m", "-cp", classes, OtherEditor.class.getName(), file.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var here = new WorkInUse()) {
            assertEquals('1', other.getInputStream().read());
            assertTrue(here.elsewhere(file));
            assertFalse(here.take(file));
            assertTrue(here.take(folder.resolve("valley.ogfproject")), "Another project in the same folder is free");
            assertTrue(here.elsewhere(file));
            other.destroyForcibly().waitFor();
            assertFalse(here.elsewhere(file));
            assertTrue(here.take(file));
        } finally { other.destroyForcibly(); }
        assertFalse(Files.exists(folder.resolve(WorkInUse.FILE)), "The last one to leave cleans up");
    }

    static final class OtherEditor {
        public static void main(String[] project) throws Exception {
            System.out.print(new WorkInUse().take(Path.of(project[0])) ? '1' : '0');
            System.out.flush();
            System.in.read();
        }
    }
}
