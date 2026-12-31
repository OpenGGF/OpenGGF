package com.openggf.editor.welcome;

import com.openggf.ContentImportService;
import com.openggf.editor.FileWindowsForTests;
import com.openggf.editor.project.AtomicFiles;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.project.ProjectChangedException;
import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Two editors at once, such as the game's own and the desktop one. Neither loses the other's work, whether or not they
 * know of each other.
 */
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
            assertEquals(1, b.listRecoveries().size(), "The second only sees its own");
            b.clearRecoverySlot(inA.recoverySlotId());
            assertEquals(3, block(a.restoreRecovery()));
            assertEquals(2, block(b.restoreRecovery()));
        }
    }

    @Test
    void aCopyLeftInASlotThatWasEmptiedIsNotWrittenOver() throws Exception {
        try (var a = new ProjectSafetyService(hub, 1_000L)) {
            var store = new EditorProjectStore();
            var inA = store.open(file);
            edit(inA, 1);
            assertTrue(a.maybeAutosave(inA, 1, 5_000L));
            a.flush();
            a.clearRecoverySlot(inA.recoverySlotId());
            try (var b = new ProjectSafetyService(hub, 1_000L)) {
                var inB = store.open(file);
                edit(inB, 2);
                assertTrue(b.maybeAutosave(inB, 1, 10_000L));
            }
            edit(inA, 3);
            assertTrue(a.maybeAutosave(inA, 2, 10_000L));
            a.flush();
            assertEquals(Set.of(2, 3), blocks(a.listRecoveries()));
            assertEquals(Set.of(2), blocks(a.leftBehind()), "An editor does not offer what it has open itself");
        }
    }

    /** Two editors that cannot tell each other what they work on, as where a folder takes no locks. */
    @Test
    void aCopyThatIsClearedWhileItsLevelIsOpenIsWrittenAgain() throws Exception {
        try (var a = new ProjectSafetyService(hub, 1_000L)) {
            var inA = new EditorProjectStore().open(file);
            edit(inA, 1);
            assertTrue(a.maybeAutosave(inA, 1, 5_000L));
            a.flush();
            var copy = a.listRecoveries().getFirst();
            try (var files = Files.list(copy.projectFile().getParent())) { for (var each : files.toList()) Files.delete(each); }
            assertFalse(a.maybeAutosave(inA, 1, 5_500L));
            assertTrue(a.maybeAutosave(inA, 1, 7_000L), "Nothing has changed, but the copy is gone");
            a.flush();
            assertEquals(Set.of(1), blocks(a.listRecoveries()));
        }
    }

    /** Copies used to be named after their project, and before that there was a single one. */
    @Test
    void copiesOfEarlierVersionsAreFoundAndGiveWayToTheNextOne() throws Exception {
        Path recovery = hub.resolve("recovery"), named = recovery.resolve(ProjectSafetyService.hashPath(file));
        olderCopy(named, ProjectSafetyService.hashPath(file), 1);
        olderCopy(recovery, "", 2);
        try (var a = new ProjectSafetyService(hub, 1_000L)) {
            assertEquals(Set.of(1, 2), blocks(a.leftBehind()));
            var found = a.findRecoveryForPath(file).orElseThrow();
            var restored = a.restoreRecovery(found);
            assertEquals(Set.of(1, 2), blocks(a.listRecoveries()), "It stays until there is another");
            assertTrue(a.maybeAutosave(restored, 0, 5_000L));
            a.flush();
            assertEquals(2, a.listRecoveries().size());
            assertEquals(1, a.leftBehind().size());
            assertFalse(Files.exists(found.projectFile()));
            a.discard(a.leftBehind().getFirst());
            assertTrue(a.leftBehind().isEmpty());
            a.clearRecoveryFor(restored);
            assertTrue(a.listRecoveries().isEmpty());
        }
    }

    private void olderCopy(Path folder, String slot, int block) throws Exception {
        var document = new EditorProjectStore().open(file);
        edit(document, block);
        new EditorProjectStore().saveSnapshot(folder.resolve("recovery.ogfproject"), EditorProjectStore.captureSnapshot(document));
        Files.write(folder.resolve("recovery.json"), new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(java.util.Map.of(
                "slotId", slot, "projectName", "Hill", "gameCode", GameId.S2.code(), "originalPath", file.toString(),
                "savedAtMillis", 4_000L + block, "reason", "PERIODIC")));
    }

    private static Set<Integer> blocks(List<ProjectSafetyService.RecoveryInfo> copies) throws Exception {
        var blocks = new HashSet<Integer>();
        for (var copy : copies) assertTrue(blocks.add(block(new EditorProjectStore().openAsUnsaved(copy.projectFile()))));
        return blocks;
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
        assertTrue(second.safety().isOpenElsewhere(file));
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
        assertFalse(second.safety().isOpenElsewhere(file));
        open(second, other);
        assertTrue(second.safety().isOpenElsewhere(other));
        assertTrue(first.safety().claim(file), "The second has gone on to another project");
    }

    /** The second has looked at the project before the first saves it, and saves when the first is long gone. */
    @Test
    void aPreviewThatWentStaleDoesNotUndoASave() throws Exception {
        open(first, file);
        try (var preview = new ContentImportService(temp.resolve("mods")).inspect(file)) {
            edit(first.document(), 1);
            first.save();
            first.requestClose();
            byte[] saved = Files.readAllBytes(file);

            second.openProject(preview.project());
            second.document().setMetadata(second.document().metadata().withName("Hill two"));
            second.save();
            assertArrayEquals(saved, Files.readAllBytes(file));
            assertChangedPage(second);

            Path offered = saveUnderNewName(second);
            assertEquals("Hill two", new EditorProjectStore().open(offered).metadata().name());
            assertArrayEquals(saved, Files.readAllBytes(file));
        }
    }

    @Test
    void workThatCannotBeSavedStaysOpenOrGivesWayToTheChangedFile() throws Exception {
        open(first, file);
        changeBehind(file, 1);
        edit(first.document(), 2);
        var open = first.document();
        first.requestClose();
        first.menu().runAction(1);
        assertSame(open, first.document(), "Save and continue does not go on without having saved");
        assertChangedPage(first);
        assertTrue(first.safety().listVersions(file).isEmpty(), "Nothing was replaced, so there is no earlier version");
        first.menu().close();
        first.save();
        assertChangedPage(first);
        first.menu().runAction(1);
        assertEquals(1, block(first.document()));
        edit(first.document(), 3);
        first.save();
        assertFalse(first.menu().isOpen());
        assertEquals(3, block(new EditorProjectStore().open(file)));
    }

    /** The folder of the project has a second name, and the first editor goes on under that one. */
    @Test
    void anotherWayToTheSameFileStillTellsTheOthers() throws Exception {
        Path way = temp.resolve("way");
        try { Files.createSymbolicLink(way, folder); }
        catch (java.io.IOException | UnsupportedOperationException noLinks) { org.junit.jupiter.api.Assumptions.abort("no symbolic links here"); }
        open(first, file);
        saveAs(first, way.resolve("hill.ogfproject"));
        if (first.menu().isOpen()) first.menu().runAction(1);
        assertEquals(way.resolve("hill.ogfproject"), first.document().path());
        open(second, file);
        assertTrue(second.safety().isOpenElsewhere(file));
        edit(first.document(), 1);
        first.save();
        assertFalse(first.menu().isOpen(), "It is still its own file");
        byte[] saved = Files.readAllBytes(file);
        edit(second.document(), 2);
        second.save();
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertTrue(second.menu().isOpen());
    }

    @Test
    void restoredWorkIsSavedBeforeItGoesAnywhere() throws Exception {
        olderCopy(hub.resolve("recovery").resolve("left"), "left", 1);
        String saveAs = UiMessages.text("editor.editor_project_workspace.save_project_as_1nvrvuk");
        first.openProject(first.safety().restoreRecovery());
        first.exportCampaign();
        assertEquals(saveAs, first.menu().title());
        first.menu().close();
        first.shareBundle();
        assertEquals(saveAs, first.menu().title());
        first.menu().close();
        first.save();
        assertEquals(UiMessages.text("editor.welcome.save.recovered_title"), first.menu().title());
        first.menu().runAction(0);
        assertEquals(1, block(new EditorProjectStore().open(file)));
        assertTrue(first.safety().listRecoveries().isEmpty());
    }

    /** Between the question and the answer, somebody else saves. */
    @Test
    void anAnswerOnlyHoldsForTheFileItWasGivenFor() throws Exception {
        Path other = folder.resolve("valley.ogfproject");
        Files.copy(file, other);
        open(first, file);
        edit(first.document(), 1);
        saveAs(first, other);
        assertEquals(UiMessages.text("editor.editor_project_workspace.replace_existing_project_1euwzan"), first.menu().title());
        changeBehind(other, 2);
        first.menu().runAction(1);
        assertEquals(2, block(new EditorProjectStore().open(other)));
        assertEquals(UiMessages.text("editor.editor_project_workspace.replace_existing_project_1euwzan"), first.menu().title(), "It is asked again");
        first.menu().runAction(1);
        assertEquals(1, block(new EditorProjectStore().open(other)));
        first.requestClose();

        // Trash asks as well.
        first.openHub();
        var options = EditorProjectWorkspace.class.getDeclaredMethod("confirmDeleteHubProject", ProjectHubIndex.ProjectEntry.class);
        options.setAccessible(true);
        options.invoke(first, first.hubIndex().listProjects().stream().filter(entry -> entry.path().equals(file)).findFirst().orElseThrow());
        changeBehind(file, 3);
        var refused = assertThrows(IllegalStateException.class, () -> first.menu().actionEntries().get(1).callback().run());
        assertEquals(changed(file), refused.getMessage());
        assertEquals(3, block(new EditorProjectStore().open(file)));
        assertTrue(first.hubIndex().listTrash().isEmpty());
    }

    @Test
    void trashChecksTheFileItActuallyTook() throws Exception {
        String confirmed = EditorProjectStore.revision(file);
        Path target = temp.resolve("trash.ogfproject");
        // A sync program replaces the file after the hub checked the answer and prepared the receipt.
        changeBehind(file, 2);
        byte[] replacement = Files.readAllBytes(file);
        Path taken = Files.move(file, folder.resolve("Recovered-1.ogfproject"));
        var refused = assertThrows(ProjectChangedException.class,
                () -> ProjectHubIndex.finishTrash(file, taken, target, confirmed));
        assertEquals(changed(file), refused.getMessage());
        assertArrayEquals(replacement, Files.readAllBytes(file));
        assertFalse(Files.exists(target));
        assertEquals(List.of(file), first.hubIndex().listProjects().stream().map(ProjectHubIndex.ProjectEntry::path).toList());
    }

    @Test
    void aSecondSaveDuringRollbackLeavesBothProjectsInTheHub() throws Exception {
        String confirmed = EditorProjectStore.revision(file);
        changeBehind(file, 2);
        Path taken = Files.move(file, folder.resolve("Recovered-2.ogfproject"));
        byte[] earlierSave = Files.readAllBytes(taken);
        new EditorProjectStore().save(file, TestProjectSafetyAndHub.samplePlayableDocument("Later save", GameId.S2));
        byte[] laterSave = Files.readAllBytes(file);
        Path target = temp.resolve("trash.ogfproject");
        var refused = assertThrows(ProjectChangedException.class,
                () -> ProjectHubIndex.finishTrash(file, taken, target, confirmed));
        assertEquals(1, refused.getSuppressed().length);
        assertInstanceOf(java.nio.file.FileAlreadyExistsException.class, refused.getSuppressed()[0]);
        assertArrayEquals(earlierSave, Files.readAllBytes(taken));
        assertArrayEquals(laterSave, Files.readAllBytes(file));
        assertFalse(Files.exists(target));
        assertEquals(Set.of(file, taken), new HashSet<>(first.hubIndex().listProjects().stream()
                .map(ProjectHubIndex.ProjectEntry::path).toList()));
    }

    @Test
    void aFailedMovePutsTheProjectBackWithoutReplacingAnythingInTrash() throws Exception {
        String confirmed = EditorProjectStore.revision(file);
        Path target = Files.writeString(temp.resolve("trash.ogfproject"), "someone else's project");
        Path taken = Files.move(file, folder.resolve("Recovered-3.ogfproject"));
        assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> ProjectHubIndex.finishTrash(file, taken, target, confirmed));
        assertEquals(confirmed, EditorProjectStore.revision(file));
        assertEquals("someone else's project", Files.readString(target));

        var index = first.hubIndex();
        var moved = index.moveToTrash(index.listProjects().getFirst(), confirmed);
        new EditorProjectStore().save(file, TestProjectSafetyAndHub.samplePlayableDocument("New hill", GameId.S2));
        var restored = index.restoreFromTrash(moved);
        assertNotEquals(file, restored.path());
        assertEquals(confirmed, EditorProjectStore.revision(restored.path()));
        assertEquals("New hill", new EditorProjectStore().open(file).metadata().name());
    }

    /** The computer's window has asked about a file, but it is open in another editor. That one saves before the next try. */
    @Test
    void aYesInTheFileWindowOnlyHoldsForTheFileAsItWas() throws Exception {
        Path other = folder.resolve("valley.ogfproject");
        Files.copy(file, other);
        open(first, other);
        open(second, file);
        edit(second.document(), 2);
        var windows = new FileWindowsForTests();
        second.menu().useFileDialogs(() -> windows);
        second.saveAs();
        windows.choose(other);
        assertEquals(UiMessages.text("editor.welcome.save.open_elsewhere"), second.menu().error());
        edit(first.document(), 1);
        first.save();
        first.requestClose();

        second.menu().submit();
        assertEquals(1, block(new EditorProjectStore().open(other)));
        assertEquals(UiMessages.text("editor.editor_project_workspace.replace_existing_project_1euwzan"), second.menu().title(), "It is asked again");
        second.menu().runAction(1);
        assertEquals(2, block(new EditorProjectStore().open(other)));
        assertFalse(second.menu().isOpen());
    }

    /** Replacing a file says that the old one stays under Saved versions. */
    @Test
    void aFileThatCannotBeKeptIsNotReplaced() throws Exception {
        olderCopy(hub.resolve("recovery").resolve("left"), "left", 1);
        first.openProject(first.safety().restoreRecovery());
        Path versions = Files.writeString(hub.resolve("versions"), "no folder can be made here");
        byte[] saved = Files.readAllBytes(file);
        first.requestClose();
        first.menu().runAction(1);
        assertEquals(UiMessages.text("editor.welcome.save.recovered_title"), first.menu().title());
        first.menu().runAction(0);
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertNotNull(first.document(), "Save and continue does not go on without having saved");
        assertTrue(first.document().isModified());
        assertEquals(1, first.safety().listRecoveries().size());
        assertEquals(UiMessages.text("editor.welcome.save.no_version", java.util.Map.of("file", "hill.ogfproject")), first.menu().error());

        Files.delete(versions);
        first.menu().runAction(0);
        assertNull(first.document());
        assertEquals(1, block(new EditorProjectStore().open(file)));
        var kept = first.safety().listVersions(file);
        assertEquals(1, kept.size());
        assertArrayEquals(saved, Files.readAllBytes(kept.getFirst().file()));
        assertTrue(first.safety().listRecoveries().isEmpty());
    }

    /** The hub has listed a copy that another editor went on writing, unheard, and then left. */
    @Test
    void anOldCardDoesNotDiscardANewerCopy() throws Exception {
        try (var b = new ProjectSafetyService(hub, 1_000L)) {
            var store = new EditorProjectStore();
            var inA = store.open(file);
            ProjectSafetyService.RecoveryInfo card;
            try (var a = new ProjectSafetyService(hub, 1_000L)) {
                edit(inA, 1);
                assertTrue(a.maybeAutosave(inA, 1, 5_000L));
                a.flush();
                card = a.listRecoveries().getFirst();
                edit(inA, 2);
                assertTrue(a.rescue(inA, 9_000L));
            }
            b.discard(card);
            assertEquals(Set.of(2), blocks(b.leftBehind()));

            // The other editor ended between the project of a copy and what is said about it.
            card = b.leftBehind().getFirst();
            edit(inA, 3);
            store.saveSnapshot(card.projectFile(), EditorProjectStore.captureSnapshot(inA));
            b.discard(card);
            assertEquals(Set.of(3), blocks(b.leftBehind()));
            b.discard(b.leftBehind().getFirst());
            assertTrue(b.leftBehind().isEmpty());
        }
    }

    @Test
    void whatHasAppearedAtANewPlaceStays() throws Exception {
        Path finished = Files.writeString(folder.resolve("finished"), "new"), taken = Files.writeString(folder.resolve("taken"), "old");
        assertThrows(java.nio.file.FileAlreadyExistsException.class, () -> AtomicFiles.create(finished, taken));
        assertEquals("old", Files.readString(taken));
        assertEquals("new", Files.readString(finished));
        AtomicFiles.create(finished, folder.resolve("free"));
        assertEquals("new", Files.readString(folder.resolve("free")));
        assertFalse(Files.exists(finished));

        var store = new EditorProjectStore();
        var unrelated = TestProjectSafetyAndHub.samplePlayableDocument("Valley", GameId.S2);
        byte[] hill = Files.readAllBytes(file);
        assertThrows(ProjectChangedException.class, () -> store.save(file, unrelated));
        assertArrayEquals(hill, Files.readAllBytes(file));
        assertNull(unrelated.path());
    }

    @Test
    void renamingTheOpenProjectKeepsWhatIsUnsavedAndWhatOthersSaved() throws Exception {
        open(first, file);
        edit(first.document(), 1);
        rename("Hill one");
        assertEquals("Hill one", first.document().metadata().name());
        var renamed = new EditorProjectStore().open(file);
        assertEquals("Hill one", renamed.metadata().name());
        assertEquals(0, block(renamed), "A rename saves nothing else");
        first.menu().close();
        first.save();
        assertFalse(first.menu().isOpen(), "Its own rename is no change from outside");
        assertEquals(1, block(new EditorProjectStore().open(file)));

        changeBehind(file, 2);
        rename("Hill two");
        assertEquals(changed(file), first.menu().error());
        assertEquals("Hill one", first.document().metadata().name());
        assertEquals("Hill one", new EditorProjectStore().open(file).metadata().name());
    }

    private void rename(String name) throws Exception {
        var form = EditorProjectWorkspace.class.getDeclaredMethod("renameHubProject", ProjectHubIndex.ProjectEntry.class);
        form.setAccessible(true);
        form.invoke(first, first.hubIndex().listProjects().getFirst());
        first.menu().setValue("name", name);
        first.menu().submit();
    }

    /** Somebody the editors know nothing of, such as a folder that is kept the same on two computers. */
    private static void changeBehind(Path project, int block) throws Exception {
        var store = new EditorProjectStore();
        var document = store.open(project);
        edit(document, block);
        store.save(project, document);
    }

    private static String changed(Path project) {
        return UiMessages.text("editor.welcome.save.changed", java.util.Map.of("file", project.getFileName().toString()));
    }

    private void assertChangedPage(EditorProjectWorkspace editor) {
        assertEquals(UiMessages.text("editor.welcome.save.changed_title"), editor.menu().title());
        assertEquals(changed(file), editor.menu().helpText());
        assertTrue(editor.document().isModified());
    }

    private static void saveAs(EditorProjectWorkspace editor, Path target) {
        editor.saveAs();
        editor.menu().setValue("path", target.toString());
        editor.menu().submit();
        assertNull(editor.menu().error());
    }

    /** From the page that says the file has changed. */
    private static Path saveUnderNewName(EditorProjectWorkspace editor) {
        editor.menu().runAction(0);
        Path offered = Path.of(editor.menu().values().get("path"));
        if (Files.exists(offered)) offered = offered.resolveSibling("mine.ogfproject");
        editor.menu().setValue("path", offered.toString());
        editor.menu().submit();
        assertNull(editor.menu().error());
        assertEquals(offered.toAbsolutePath(), editor.document().path());
        assertFalse(editor.document().isModified());
        return offered;
    }

    @Test
    void anEditorThatEndsLetsGoOfItsWork() throws Exception {
        try (var other = new OtherProgram(file); var here = new WorkInUse()) {
            assertEquals('1', other.next());
            assertTrue(here.elsewhere(file));
            assertFalse(here.take(file));
            assertTrue(here.take(folder.resolve("valley.ogfproject")), "Another project in the same folder is free");
            assertTrue(here.elsewhere(file));
            other.end();
            assertFalse(here.elsewhere(file));
            assertTrue(here.take(file));
        }
    }

    /** A system may drop all locks of a program on a file as soon as the program closes that file once. */
    @Test
    void aSecondEditorInTheSameProgramDoesNotEndTheFirstOnesHold() throws Exception {
        try (var here = new WorkInUse()) {
            assertTrue(here.take(file));
            try (var alongside = new WorkInUse()) {
                assertFalse(alongside.take(file));
                assertTrue(alongside.elsewhere(file));
                assertTrue(alongside.take(folder.resolve("valley.ogfproject")));
            }
            try (var other = new OtherProgram(file)) { assertEquals('0', other.next()); }
            assertTrue(here.take(file));
        }
        try (var other = new OtherProgram(file)) { assertEquals('1', other.next()); }
    }

    @Test
    void theFileThatTellsTheOthersIsLeftAsItIs() throws Exception {
        Path marker = Files.writeString(folder.resolve(WorkInUse.FILE), "somebody's own");
        try (var here = new WorkInUse()) {
            assertFalse(here.elsewhere(file));
            assertTrue(here.take(file));
        }
        assertEquals("somebody's own", Files.readString(marker));
    }

    /** As in a shared folder where the file that tells the others belongs to another user. */
    @Test
    void whenTheOthersCannotBeHeardNothingIsLost() throws Exception {
        try (var other = new OtherProgram(file)) {
            assertEquals('1', other.next());
            assertTrue(folder.resolve(WorkInUse.FILE).toFile().setWritable(false));
            open(second, file);
            other.save();
            assertEquals('s', other.next());
            byte[] saved = Files.readAllBytes(file);
            edit(second.document(), 2);
            second.save();
            assertArrayEquals(saved, Files.readAllBytes(file));
            assertTrue(second.document().isModified());
            assertTrue(second.menu().isOpen(), "It is offered another name");
        }
    }

    /** An editor in a program of its own, which works on one project and saves a change to it when it is told to. */
    private static final class OtherProgram implements AutoCloseable {
        private final Process process;

        OtherProgram(Path project) throws Exception {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            String classes = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
            process = new ProcessBuilder(java, "-Xmx128m", "-cp", classes, OtherProgram.class.getName(), project.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        }

        public static void main(String[] project) throws Exception {
            Path file = Path.of(project[0]);
            System.out.print(new WorkInUse().take(file) ? '1' : '0');
            System.out.flush();
            while (System.in.read() == 's') {
                changeBehind(file, 1);
                System.out.print('s');
                System.out.flush();
            }
        }

        int next() throws Exception { return process.getInputStream().read(); }
        void save() throws Exception { process.getOutputStream().write('s'); process.getOutputStream().flush(); }
        void end() throws Exception { process.destroyForcibly().waitFor(); }
        @Override public void close() throws Exception { end(); }
    }
}
