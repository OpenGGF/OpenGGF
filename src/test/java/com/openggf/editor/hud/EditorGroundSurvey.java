package com.openggf.editor.hud;

import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Pictures of the ground brush, the whole-level page and the ready-made pieces in a new project, as large and as
 * small as a window gets. Run by name; they go to {@code -Dopenggf.survey.dir} and are never committed.
 */
final class EditorGroundSurvey {
    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aNewProject(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "needs the " + game.code() + " ROM");
        Path output = Path.of(System.getProperty("openggf.survey.dir", "target/ground-survey"), "editor").toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom.toPath(), 0, 0, 1280, 720, false, output)) {
            var create = EditorProjectWorkspace.class.getDeclaredMethod("createFromStarter", GameId.class, com.openggf.game.internal.StockActs.Act.class, EditorStarterTemplates.Template.class, String.class,
                    java.util.function.Consumer.class);
            create.setAccessible(true);
            create.invoke(screen.engine.getEditorProjectWorkspace(), game, null, EditorStarterTemplates.Template.FLAT_GROUND, "Ground",
                    (java.util.function.Consumer<String>) org.junit.jupiter.api.Assertions::fail);
            screen.engine.getEditorProjectWorkspace().tour().pause();
            assertNotNull(screen.engine.getEditorProjectWorkspace().document(), screen.controller.statusText());
            for (int[] window : new int[][] {{1280, 720}, {640, 448}, {320, 224}}) {
                screen.resize(window[0], window[1]);
                brush(screen, game.code() + "-" + window[1] + "-");
                overview(screen, game.code() + "-" + window[1] + "-");
                pieces(screen, game.code() + "-" + window[1] + "-");
            }
        }
    }

    private static void brush(EditorCanvasScreen screen, String name) throws Exception {
        var controller = screen.controller;
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        int x = 520, y = 420;
        screen.lookAt(x, y);
        screen.capture(name + "blocks");
        screen.key(GLFW_KEY_G);
        assertTrue(controller.groundBrush().active(), controller.statusText());
        screen.pointAt(x - 60, y - 20);
        screen.capture(name + "ground-ready");
        screen.mouseDown(0);
        screen.pointAt(x + 70, y - 20);
        screen.capture(name + "ground-drag");
        screen.pointAt(x + 70, y + 60);
        screen.mouseUp(0);
        screen.capture(name + "ground-done");
        screen.pointAt(x - 10, y - 10);
        screen.mouseDown(1);
        screen.pointAt(x + 10, y + 20);
        screen.capture(name + "ground-erase");
        screen.mouseUp(1);
        screen.key(GLFW_KEY_Q);
        screen.tick(10);
        screen.capture(name + "ground-wheel");
        screen.key(GLFW_KEY_ESCAPE);
        screen.padConnected(true);
        screen.padDown(GLFW_GAMEPAD_BUTTON_A);
        screen.capture(name + "ground-pad");
        screen.padUp(GLFW_GAMEPAD_BUTTON_A);
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        assertFalse(controller.groundBrush().active());
        screen.padDown(GLFW_GAMEPAD_BUTTON_BACK);
        screen.tick(10);
        screen.capture(name + "tools-pad");
        screen.padUp(GLFW_GAMEPAD_BUTTON_BACK);
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padConnected(false);
        while (controller.hasUndoHistory()) controller.undo();
    }

    private static void overview(EditorCanvasScreen screen, String name) throws Exception {
        screen.input.handleMouseMove(5, 5);
        screen.editor.handleAction(EditorInputHandler.Action.SHOW_OVERVIEW);
        screen.tick(2);
        screen.capture(name + "overview");
        screen.key(GLFW_KEY_END);
        screen.capture(name + "overview-goal");
        screen.key(GLFW_KEY_ENTER);
        screen.tick(2);
        screen.capture(name + "overview-gone-there");
    }

    private static void pieces(EditorCanvasScreen screen, String name) throws Exception {
        screen.lookAt(600, 400);
        screen.key(GLFW_KEY_U);
        screen.tick(20);
        screen.capture(name + "pieces");
        screen.key(GLFW_KEY_RIGHT);
        screen.capture(name + "pieces-second");
        screen.key(GLFW_KEY_ENTER);
        screen.pointAt(620, 380);
        screen.capture(name + "piece-in-hand");
        screen.key(GLFW_KEY_ESCAPE);
        screen.key(GLFW_KEY_ESCAPE);
    }
}
