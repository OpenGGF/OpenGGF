package com.openggf.editor.hud;

import com.openggf.editor.EditorSpawnEditMode;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The level view in windows of every shape, with pictures: the level fills the window at whole pixels and
 * the pointer finds the level pixel it is on. Run by name; see {@link EditorCanvasScreen}.
 * Origin: creator studio canvas work, 2026-12-24.
 */
final class EditorFrameSurvey {
    static final int[][] WINDOWS = {{1920, 1080}, {1280, 720}, {640, 448}, {1024, 768}, {2560, 1080}, {800, 600}};

    @Test
    void levelFillsEveryWindowShape() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 2560, 1080, true, output)) {
            var controller = screen.controller;
            var level = controller.currentLevel();
            int right = level.getMap().getWidth() * level.getBlockPixelSize(), bottom = level.getMap().getHeight() * level.getBlockPixelSize();
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            for (int[] window : WINDOWS) {
                String name = "frame-" + window[0] + "x" + window[1] + "-";
                screen.resize(window[0], window[1]);
                screen.lookAt(1500, 600);
                var frame = controller.canvasView().frame();
                assertEquals(window[0], frame.width(), "the level reaches both sides");
                screen.pointAt(1520, 560);
                assertEquals(1520, controller.worldCursor().x());
                assertEquals(560, controller.worldCursor().y());
                screen.capture(name + "level");
                double[] before = screen.window(1520, 560);
                screen.key(GLFW_KEY_F);
                double[] after = screen.window(1520, 560);
                assertArrayEquals(before, after, .01, "hiding the bars leaves the level where it is");
                screen.capture(name + "full");
                screen.key(GLFW_KEY_F);
                controller.canvasView().zoomIn();
                screen.capture(name + "zoom-2");
                controller.canvasView().zoomOut();
                controller.canvasView().zoomOut();
                screen.capture(name + "zoom-half");
                controller.canvasView().zoomOut();
                screen.capture(name + "zoom-quarter");
                controller.canvasView().resetZoom();
            }
            screen.resize(1280, 720);
            screen.lookAt(1500, 600);
            // The wide view keeps its copy of the map between frames: an edit has to reach it and undo has to leave.
            controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
            controller.cancelPastePreview();
            screen.pointAt(1344, 576);
            screen.capture("frame-paint-before");
            controller.selectBlock(2);
            controller.placeBlock(0, 1344 / 128, 576 / 128, 2);
            screen.capture("frame-paint-after");
            controller.undo();
            screen.pointAt(1344, 576);
            screen.tick(200);
            screen.capture("frame-paint-undone");
            assertTrue(differs("frame-paint-before", "frame-paint-after", output), "the painted block is on screen");
            assertFalse(differs("frame-paint-before", "frame-paint-undone", output), "undo brings the old picture back");
            controller.toggleCollisionOverlay();
            controller.canvasView().zoomOut();
            screen.capture("frame-collision");
            controller.toggleCollisionOverlay();
            controller.canvasView().resetZoom();
            screen.key(GLFW_KEY_ENTER);
            screen.capture("frame-workbench-block");
            screen.key(GLFW_KEY_ENTER);
            screen.capture("frame-workbench-chunk");
            screen.key(GLFW_KEY_ESCAPE);
            screen.key(GLFW_KEY_ESCAPE);
            screen.capture("frame-back");
            screen.key(GLFW_KEY_F1);
            screen.tick(10);
            screen.capture("frame-menu");
            screen.key(GLFW_KEY_ESCAPE);
            screen.lookAt(right - 1, bottom - 1);
            screen.capture("frame-corner");
            controller.canvasView().zoomOut();
            controller.canvasView().zoomOut();
            screen.capture("frame-corner-quarter");
            controller.canvasView().resetZoom();
            controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
            screen.lookAt(1500, 600);
            screen.capture("frame-rings");
            screen.padConnected(true);
            screen.padPress(1);
            screen.capture("frame-pad");
        }
    }

    /** Windows as small as the game itself still show the level and every sheet over it. */
    @Test
    void smallestWindows() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 640, 448, true, output)) {
            var controller = screen.controller;
            for (int[] window : new int[][] {{320, 224}, {400, 224}, {200, 150}, {480, 360}}) {
                String name = "tiny-" + window[0] + "x" + window[1] + "-";
                screen.resize(window[0], window[1]);
                screen.padConnected(false);
                controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
                screen.lookAt(1500, 600);
                screen.capture(name + "terrain");
                controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
                screen.pointAt(1500, 600);
                screen.capture(name + "objects");
                for (int key : new int[] {GLFW_KEY_TAB, GLFW_KEY_F1, GLFW_KEY_F3, GLFW_KEY_Q}) {
                    screen.key(key);
                    screen.tick(10);
                    screen.capture(name + switch (key) { case GLFW_KEY_TAB -> "library"; case GLFW_KEY_F1 -> "menu"; case GLFW_KEY_F3 -> "settings"; default -> "tools"; });
                    screen.key(GLFW_KEY_ESCAPE);
                }
                controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
                screen.key(GLFW_KEY_2);
                screen.capture(name + "rings");
                screen.padConnected(true);
                screen.padPress(1);
                screen.capture(name + "pad");
                screen.padConnected(false);
                controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
                screen.key(GLFW_KEY_ENTER);
                screen.capture(name + "block");
                screen.key(GLFW_KEY_ESCAPE);
            }
        }
    }

    /** Every way from the level into the Sprite Studio: painting the ground, painting a block and changing a look. */
    @Test
    void studioEntries() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 1920, 1080, true, output)) {
            var controller = screen.controller;
            for (int[] window : new int[][] {{1920, 1080}, {1280, 720}, {640, 448}}) {
                String name = "studio-" + window[1] + "-";
                screen.resize(window[0], window[1]);
                controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
                screen.lookAt(1000, 600);
                screen.key(GLFW_KEY_TAB);
                screen.key(GLFW_KEY_RIGHT);
                screen.tick(20);
                screen.capture(name + "block");
                screen.key(GLFW_KEY_E);
                screen.tick(10);
                screen.capture(name + "block-opened");
                assertTrue(screen.studio().painting(), controller.statusText());
                screen.studio().deactivate();
                screen.tick(1);
                screen.key(GLFW_KEY_F1);
                screen.tick(10);
                screen.capture(name + "menu");
                screen.key(GLFW_KEY_ESCAPE);
                screen.key(GLFW_KEY_Q);
                screen.capture(name + "tools");
                screen.key(GLFW_KEY_ESCAPE);
                screen.key(GLFW_KEY_D);
                screen.tick(10);
                assertTrue(screen.studio().painting(), controller.statusText());
                screen.capture(name + "ground");
                screen.studio().deactivate();
                screen.tick(1);
                screen.key(GLFW_KEY_ENTER);
                screen.capture(name + "block-view");
                screen.key(GLFW_KEY_Q);
                screen.capture(name + "block-tools");
                screen.key(GLFW_KEY_ESCAPE);
                screen.key(GLFW_KEY_ESCAPE);
                controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
                var monitor = controller.currentLevel().getObjects().stream().filter(o -> o.objectId() == 0x26).findFirst().orElseThrow();
                screen.lookAt(monitor.x(), monitor.y());
                screen.click(monitor.x(), monitor.y());
                screen.capture(name + "object");
                screen.key(GLFW_KEY_Q);
                screen.capture(name + "object-tools");
                screen.key(GLFW_KEY_ESCAPE);
                screen.key(GLFW_KEY_ENTER);
                screen.tick(10);
                assertTrue(screen.studio().looksFirst() && screen.studio().direct(), controller.statusText());
                screen.capture(name + "look");
                screen.studio().deactivate();
                screen.tick(1);
                screen.key(GLFW_KEY_ESCAPE);
            }
        }
    }

    /** Whether the painted block's own area looks different in two pictures. */
    private static boolean differs(String one, String other, Path output) throws Exception {
        var a = javax.imageio.ImageIO.read(output.resolve(one + ".png").toFile());
        var b = javax.imageio.ImageIO.read(output.resolve(other + ".png").toFile());
        for (int y = 160; y < 380; y++) for (int x = 210; x < 450; x++) if (a.getRGB(x, y) != b.getRGB(x, y)) return true;
        return false;
    }
}
