package com.openggf.editor.hud;

import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.RingTool;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;

/** Pictures of level-view gestures while they are held. Run by name; see {@link EditorCanvasScreen}. */
final class EditorCanvasSurvey {
    @Test
    void pictures() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 1280, 720, true, output)) {
            gestures(screen, "720p-");
            screen.resize(640, 448);
            gestures(screen, "small-");
        }
    }

    private static void gestures(EditorCanvasScreen screen, String size) throws Exception {
        var controller = screen.controller;
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        screen.padConnected(false);
        screen.input.handleMouseMove(5, 5);
        screen.lookAt(700, 560);
        screen.pointAt(720, 580);
        screen.capture(size + "terrain");

        screen.key(GLFW_KEY_O);
        ObjectSpawn object = controller.currentLevel().getObjects().stream()
                .filter(o -> o.x() > 600 && o.x() < 1200 && o.objectId() != 0x25).findFirst().orElseThrow();
        screen.lookAt(object.x(), object.y());
        screen.pointAt(object.x() + 40, object.y() - 50);
        screen.capture(size + "objects-idle");
        screen.pointAt(object.x() + 2, object.y() + 2);
        screen.capture(size + "hover");
        screen.mouseDown(0);
        screen.pointAt(object.x() + 30, object.y() - 34);
        screen.capture(size + "drag-move");
        screen.key(GLFW_KEY_ESCAPE);
        screen.mouseUp(0);
        screen.pointAt(object.x() + 2, object.y() + 2);
        screen.keyDown(GLFW_KEY_LEFT_ALT);
        screen.mouseDown(0);
        screen.pointAt(object.x() + 50, object.y() - 20);
        screen.capture(size + "alt-drag-copy");
        screen.key(GLFW_KEY_ESCAPE);
        screen.mouseUp(0);
        screen.keyUp(GLFW_KEY_LEFT_ALT);

        screen.pointAt(object.x() - 140, object.y() - 90);
        screen.mouseDown(0);
        screen.pointAt(object.x() + 130, object.y() + 80);
        screen.capture(size + "box-select");
        screen.mouseUp(0);
        screen.capture(size + "selected-many");
        screen.key(GLFW_KEY_ESCAPE);

        controller.objectPalette().setObjectKey("openggf:camera-zone");
        screen.click(object.x() - 100, object.y() - 80);
        ObjectSpawn region = controller.selectedObjectSpawn();
        var area = region.authoredProperties();
        screen.pointAt(region.x() + area.width(), region.y() + area.height());
        screen.capture(size + "handles");
        screen.mouseDown(0);
        screen.pointAt(region.x() + area.width() + 60, region.y() + area.height() + 30);
        screen.capture(size + "resize");
        screen.mouseUp(0);
        screen.chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_Z);
        screen.chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_Z);

        var marks = controller.levelMarks();
        screen.lookAt(marks.startX(), marks.startY());
        screen.pointAt(marks.startX(), marks.startY());
        screen.capture(size + "start-hover");
        screen.mouseDown(0);
        screen.pointAt(marks.startX() + 60, marks.startY() - 40);
        screen.capture(size + "start-drag");
        screen.key(GLFW_KEY_ESCAPE);
        screen.mouseUp(0);
        screen.lookAt(marks.edges().right() - 60, marks.startY());
        screen.input.handleMouseMove(5, 5);
        screen.pointAt(marks.edges().right(), marks.startY());
        screen.mouseDown(0);
        screen.pointAt(marks.edges().right() - 50, marks.startY());
        screen.capture(size + "camera-limit-drag");
        screen.key(GLFW_KEY_ESCAPE);
        screen.mouseUp(0);

        screen.lookAt(object.x(), object.y() - 60);
        screen.key(GLFW_KEY_O);
        screen.capture(size + "rings-idle");
        for (RingTool tool : new RingTool[] {RingTool.LINE, RingTool.ARC, RingTool.CIRCLE}) {
            screen.key(GLFW_KEY_1 + tool.ordinal());
            int x = object.x() + (tool == RingTool.CIRCLE ? 0 : -110), y = object.y() - (tool == RingTool.CIRCLE ? 60 : 20);
            screen.pointAt(x, y);
            screen.mouseDown(0);
            screen.pointAt(tool == RingTool.CIRCLE ? x + 56 : x + 210, tool == RingTool.LINE ? y - 60 : y);
            screen.capture(size + "rings-" + tool.name().toLowerCase(java.util.Locale.ROOT));
            screen.key(GLFW_KEY_ESCAPE);
            screen.mouseUp(0);
        }
        screen.key(GLFW_KEY_1);
        screen.input.handleMouseMove(5, 5);
        screen.padConnected(true);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().eyedrop(object);
        screen.lookAt(object.x(), object.y());
        screen.padPress(GLFW_GAMEPAD_BUTTON_A);
        screen.padDown(GLFW_GAMEPAD_BUTTON_A);
        screen.buttons[GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = true;
        screen.tick(24);
        screen.buttons[GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = false;
        screen.capture(size + "pad-drag");
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padUp(GLFW_GAMEPAD_BUTTON_A);
        screen.capture(size + "pad-selected");
        screen.padDown(GLFW_GAMEPAD_BUTTON_BACK);
        screen.tick(10);
        screen.capture(size + "pad-tools");
        screen.padUp(GLFW_GAMEPAD_BUTTON_BACK);
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padConnected(false);
    }
}
