package com.openggf.editor.project;

import com.openggf.Engine;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomManager;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.editor.project.TestEditorProjectLifecycle.*;
import static org.junit.jupiter.api.Assertions.*;

/** What a creator has not saved outlives making a project, a disk that refuses, and commands that need a project. */
@Isolated
class TestUnsavedWorkIsKept {
    @TempDir Path temporary;
    private Fixture fixture;
    private Engine engine;
    private EditorProjectWorkspace projects;
    private SpriteStudioWorkspace studio;
    private final List<EditorProjectWorkspace.Adoption> made = new ArrayList<>();

    @AfterEach
    void cleanup() throws Exception {
        if (projects != null) projects.close();
        if (engine != null) engine.setInputHandler(null);
        SessionManager.clear();
        if (fixture != null) fixture.close();
        RomManager.getInstance().setRom(null);
        Engine.clearGlobalInstance();
        TestEnvironment.resetAll();
        SonicConfigurationService.getInstance().resetToDefaults();
        GameModuleRegistry.reset();
    }

    /** Green Hill has loops that only work in their own game, so a project made from it begins as a fresh level. */
    @Test
    void makingAProjectAsksBeforeItLeavesUnsavedLayoutEditsBehind() throws Exception {
        editGreenHill();
        MutableLevel edited = editor().currentLevel();
        studio.activate();

        makeProject();
        assertNull(projects.document(), "The edited act is still the level on screen");
        assertSame(edited, editor().currentLevel());
        assertEquals(UiMessages.text("editor.editor_project_workspace.unsaved_native_edits_1n39tqq"), projects.menu().title());

        projects.menu().runAction(0);
        assertNull(projects.document());
        assertTrue(edited.isModifiedSinceLastSave(), "Going back to the level changes nothing");
        assertTrue(editor().hasUndoHistory());

        Path saves = temporary.resolve("legacy-sidecars");
        Files.writeString(saves, "no folder can be made here");
        makeProject();
        projects.menu().runAction(1);
        assertNotNull(projects.menu().error());
        assertNull(projects.document(), "A failed save goes no further");

        Files.delete(saves);
        projects.menu().runAction(1);
        assertNotNull(projects.document());
        assertFalse(edited.isModifiedSinceLastSave());
        assertTrue(Files.isDirectory(saves));
        assertTrue(studio.active(), "The studio goes on with the project it asked for");
        assertEquals(List.of(EditorProjectWorkspace.Adoption.FRESH), made);
    }

    /** Another program has saved this act since it was opened here. */
    @Test
    void anActThatSomebodyElseHasSavedIsLeftAlone() throws Exception {
        editGreenHill();
        Path file = new EditorSaveManager(temporary.resolve("legacy-sidecars")).editPath(GameId.S1, 0, 0);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "somebody's work");
        String changed = UiMessages.text("editor.welcome.save.changed", java.util.Map.of("file", file.getFileName().toString()));

        projects.requestQuit(() -> fail("Nothing has been saved"));
        projects.menu().runAction(1);
        assertEquals(changed, projects.menu().error());
        projects.menu().close();
        studio.host().saveProject();
        assertEquals(changed, projects.menu().error(), "A save that did nothing says so");
        assertEquals("somebody's work", Files.readString(file));
        assertTrue(editor().currentLevel().isModifiedSinceLastSave());

        Files.delete(file);
        projects.menu().close();
        studio.host().saveProject();
        assertFalse(editor().currentLevel().isModifiedSinceLastSave());
        editor().placeBlock(0, 1, 0, 1);
        studio.host().saveProject();
        assertFalse(editor().currentLevel().isModifiedSinceLastSave(), "Its own file is no change from outside");
    }

    /** A copy of Emerald Hill is whole but for the objects that only work in another stage, which a creator can still place. */
    @Test
    void makingAProjectAsksBeforeItLeavesAPlacedObjectBehind() throws Exception {
        start(GameId.S2);
        engine.enterEditorFromCurrentPlayer(null, 400, 300);
        int cog = 0x70, held = count(editor().currentLevel(), cog);
        editor().setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        editor().objectPalette().setObjectId(cog);
        editor().placeObjectSpawnAtCursor();
        assertEquals(held + 1, count(editor().currentLevel(), cog));
        MutableLevel edited = editor().currentLevel();
        studio.activate();

        makeProject();
        assertNull(projects.document());
        assertEquals(UiMessages.text("editor.editor_project_workspace.unsaved_native_edits_1n39tqq"), projects.menu().title());
        assertEquals(UiMessages.text("editor.welcome.template.trimmed_copy_note"), projects.menu().helpText());
        projects.menu().runAction(0);
        assertSame(edited, editor().currentLevel());
        assertEquals(held + 1, count(edited, cog));
        assertEquals(List.of(), made);

        makeProject();
        projects.menu().runAction(2);
        assertEquals(List.of(EditorProjectWorkspace.Adoption.TRIMMED), made);
        assertEquals(0, count(projects.document().level(), cog));
    }

    private static int count(MutableLevel level, int object) {
        return (int) level.getObjects().stream().filter(spawn -> spawn.objectId() == object).count();
    }

    @Test
    void aProjectThatCannotBeMadeSaysWhy() throws Exception {
        start(GameId.S1);
        engine.enterEditorFromCurrentPlayer(null, 80, 900);
        studio.activate();
        assertDoesNotThrow(() -> studio.makeProject(adoption -> { throw new IllegalStateException("No room for this project"); }));
        assertEquals("No room for this project", editor().statusText());
        assertEquals(GameMode.EDITOR, engine.getCurrentGameMode());
    }

    @Test
    void aFailedSaveFromTheStudioKeepsTheWorkOpen() throws Exception {
        start(GameId.S2);
        createBlank(projects, fixture, "Hill");
        var document = projects.document();
        Path folder = Files.createDirectory(temporary.resolve("mine")), file = folder.resolve("hill.ogfproject");
        saveAs(projects, file);
        studio.activate();
        editor().placeBlock(0, 3, 2, 1);
        assertTrue(document.isModified());

        Path away = Files.move(folder, temporary.resolve("away"));
        Files.writeString(folder, "the disk refuses");
        assertDoesNotThrow(() -> studio.host().saveProject());
        assertEquals(UiMessages.text("editor.welcome.error.save_failed"), projects.menu().error());
        assertSame(document, projects.document());
        assertTrue(document.isModified());

        Files.delete(folder);
        Files.move(away, folder);
        projects.menu().close();
        studio.host().saveProject();
        assertFalse(document.isModified());
        assertEquals(1, Byte.toUnsignedInt(new EditorProjectStore().open(file).level().getMap().getValue(0, 3, 2)));
    }

    @Test
    void anActWithoutAProjectOffersNoCommandThatNeedsOne() throws Exception {
        editGreenHill();
        assertNull(projects.document());
        for (var command : projects.fileCommands()) {
            assertDoesNotThrow(command.action()::run, command.label());
            assertNull(projects.menu().error(), command.label());
            projects.menu().close();
        }
        assertEquals(GameMode.EDITOR, engine.getCurrentGameMode());
        int few = projects.fileCommands().size();
        projects.openProject(com.openggf.editor.welcome.EditorStarterTemplates.build(fixture.module, fixture.library, 0, 0, "test",
                com.openggf.editor.welcome.EditorStarterTemplates.Template.FLAT_GROUND, "Hill"));
        projects.menu().runAction(2);
        assertNotNull(projects.document());
        assertTrue(projects.fileCommands().size() > few, "With a project the rest is there");
    }

    private void makeProject() { studio.makeProject(made::add); }

    private LevelEditorController editor() { return engine.getLevelEditorController(); }

    private void editGreenHill() throws Exception {
        start(GameId.S1);
        engine.enterEditorFromCurrentPlayer(null, 80, 900);
        assertEquals(GameMode.EDITOR, engine.getCurrentGameMode());
        var map = editor().currentLevel().getMap();
        int block = Byte.toUnsignedInt(map.getValue(0, 0, 0));
        editor().placeBlock(0, 0, 0, block == 0 ? 1 : 0);
        assertTrue(editor().currentLevel().isModifiedSinceLastSave());
    }

    private void start(GameId game) throws Exception {
        fixture = Fixture.open(game);
        engine = new Engine();
        set("editorSaveManager", new EditorSaveManager(temporary.resolve("legacy-sidecars")));
        projects = engine.getEditorProjectWorkspace();
        var host = EditorProjectWorkspace.class.getDeclaredField("host");
        host.setAccessible(true);
        var real = (EditorProjectWorkspace.Host) host.get(projects);
        projects.close();
        projects = new EditorProjectWorkspace(real, temporary.resolve("projects"), temporary.resolve("hub"));
        set("editorProjects", projects);
        editor().setProjects(projects);
        var field = Engine.class.getDeclaredField("spriteStudio");
        field.setAccessible(true);
        studio = (SpriteStudioWorkspace) field.get(engine);
        engine.setInputHandler(fixture.input);
        engine.getGameLoop().setGameMode(GameMode.LEVEL);
    }

    private void set(String name, Object value) throws Exception {
        var field = Engine.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(engine, value);
    }
}
