package com.openggf.editor.project;

import com.openggf.control.InputHandler;
import com.openggf.editor.FileDialogs.Kind;
import com.openggf.editor.FileDialogs.None;
import com.openggf.editor.FileDialogs.Request;
import com.openggf.editor.FileWindowsForTests;
import com.openggf.game.MenuTextEditor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** The pages that ask for a file, with the computer's own windows and without them. */
class TestFileWindowsInMenus {
    @TempDir Path folder;
    private final EditorProjectMenu menu = new EditorProjectMenu();
    private final FileWindowsForTests windows = new FileWindowsForTests();
    private final List<String> submitted = new ArrayList<>();
    private final AtomicInteger backs = new AtomicInteger();

    @BeforeEach
    void form() {
        menu.useFileDialogs(() -> windows);
        menu.showForm("Open", List.of(
                new EditorProjectMenu.Field("path", "File", folder.toString(), MenuTextEditor.Mode.PATH, 4096),
                new EditorProjectMenu.Field("name", "Name", "Hill", MenuTextEditor.Mode.TEXT)), "Open", values -> submitted.add(values.get("path")));
        menu.onBack(backs::incrementAndGet);
        menu.setFileChoice("path", Kind.OPEN, "Editor projects", "ogfproject");
    }

    @Test
    void aPathComesFromTheWindowAndOtherTextIsTyped() {
        menu.editField("path");
        assertEquals(new Request(Kind.OPEN, folder.toAbsolutePath().normalize(), true, "", "Editor projects", List.of("ogfproject")), windows.last());
        assertFalse(menu.capturesText());
        windows.choose(folder.resolve("hill.ogfproject"));
        assertEquals(folder.resolve("hill.ogfproject").toString(), menu.values().get("path"));
        assertTrue(submitted.isEmpty());

        menu.editField("name");
        assertTrue(menu.capturesText());
        assertEquals(1, windows.asked.size());
    }

    @Test
    void whatCannotBeAskedInAWindowIsTyped() {
        windows.available = false;
        menu.editField("path");
        assertTrue(menu.capturesText());

        form();
        windows.available = true;
        menu.editField("path");
        windows.none(None.LEFT);
        assertFalse(menu.capturesText());
        menu.editField("path");
        windows.none(None.FAILED);
        assertTrue(menu.capturesText());

        form();
        press(GLFW_KEY_F2);
        assertTrue(menu.capturesText());
        assertFalse(windows.waiting());
    }

    @Test
    void aPageThatOnlyNeedsAFileAsksAtOnce() {
        menu.chooseNow("path");
        windows.choose(folder.resolve("hill.ogfproject"));
        assertEquals(List.of(folder.resolve("hill.ogfproject").toString()), submitted);

        form();
        menu.chooseNow("path");
        windows.none(None.LEFT);
        assertTrue(menu.isOpen(), "The page is still there to type in");
        menu.chooseNow("path");
        windows.none(None.CANCELLED);
        assertFalse(menu.isOpen());
        assertEquals(1, backs.get());
    }

    @Test
    void anAnswerForAPageThatIsGoneIsDropped() {
        menu.chooseNow("path");
        menu.showActions("Something else", List.of(new EditorProjectMenu.Action("Go on", "", () -> { })));
        windows.choose(folder.resolve("late.ogfproject"));
        assertTrue(submitted.isEmpty());
        assertEquals("Something else", menu.title());
    }

    @Test
    void aFileThatCannotBeUsedIsReportedOnThePage() {
        menu.showForm("Open", List.of(new EditorProjectMenu.Field("path", "File", folder.toString(), MenuTextEditor.Mode.PATH)), "Open",
                values -> { throw new IllegalArgumentException("Not a project"); });
        menu.chooseNow("path");
        windows.choose(folder.resolve("bad.ogfproject"));
        assertEquals("Not a project", menu.error());
        assertTrue(menu.isOpen());
    }

    @Test
    void theWindowBeginsWhereTheFileIs() throws Exception {
        Path saved = Files.writeString(folder.resolve("hill.ogfproject"), "");
        menu.setValue("path", saved.toString());
        menu.setFileChoice("path", Kind.SAVE, "Editor projects", "ogfproject");
        menu.editField("path");
        assertEquals("hill.ogfproject", windows.last().fileName());
        assertFalse(windows.last().usual());
        assertFalse(menu.mayReplace(saved));
        windows.choose(saved);
        assertTrue(menu.mayReplace(saved), "The window has already asked");
        Files.writeString(saved, "somebody's new work");
        assertFalse(menu.mayReplace(saved), "It asked about something else");
        menu.editField("path");
        windows.choose(saved, false);
        assertFalse(menu.mayReplace(saved), "This file has appeared since the window closed");

        // A folder that is not there yet: its nearest neighbour is.
        assertEquals(folder.toAbsolutePath().normalize(), Request.at(Kind.SAVE, folder.resolve("a/b/c.jar"), true, "", List.of()).folder());
    }

    @Test
    void levelsOfACampaignAreNamedFromTheProjectsFolder() {
        menu.setFileChoiceFrom(folder, "path", "Editor projects", "ogfproject");
        menu.editField("path");
        windows.choose(folder.resolve("acts").resolve("two.ogfproject"));
        assertEquals("acts/two.ogfproject", menu.values().get("path"));

        menu.setNewFolderChoice("path", "hill");
        menu.editField("path");
        assertEquals(Kind.FOLDER, windows.last().kind());
        windows.choose(folder);
        assertEquals(folder.resolve("hill").toString(), menu.values().get("path"));
    }

    @Test
    void aFileOfAKnownKindFallsBackToTheSharedBrowser() {
        var picked = new ArrayList<Path>();
        menu.openPathBrowser(folder.toString(), "Music", "Pick a track", "Sound files", List.of("wav", "ogg"), picked::add);
        assertEquals(List.of("wav", "ogg"), windows.last().endings());
        windows.choose(folder.resolve("theme.ogg"));
        assertEquals(List.of(folder.resolve("theme.ogg")), picked);
        assertTrue(menu.isOpen());

        windows.available = false;
        menu.openPathBrowser(folder.toString(), "Music", "Pick a track", "Sound files", List.of("wav", "ogg"), picked::add);
        assertEquals(1, picked.size());
        assertTrue(menu.showingPathBrowser());
    }

    private void press(int key) {
        var input = new InputHandler();
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        menu.update(input);
    }
}
