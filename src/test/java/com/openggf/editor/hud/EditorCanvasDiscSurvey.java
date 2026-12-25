package com.openggf.editor.hud;

import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.control.MenuInput;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Level-view gestures on a native Sonic CD stage, with pictures. Run by name; see {@link EditorCanvasScreen}. */
final class EditorCanvasDiscSurvey {
    @Test
    void nativeStageEditsInOneStepAndSaysWhatNeedsAProject() throws Exception {
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var screen = new EditorCanvasScreen(boot -> boot.boot(disc, new SonicCdGameModule(), 0, 0), 0, 0, 1280, 720, false, output)) {
            var controller = screen.controller;
            var level = controller.currentLevel();
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            List<ObjectSpawn> objects = List.copyOf(level.getObjects());
            List<RingSpawn> rings = List.copyOf(level.getRings());
            ObjectSpawn object = objects.stream().filter(o -> o.x() > 400 && o.y() > 200).findFirst().orElseThrow();
            screen.lookAt(object.x(), object.y());
            screen.pointAt(object.x(), object.y());
            screen.capture("cd-hover");
            screen.mouseDown(0);
            screen.pointAt(object.x() + 40, object.y() - 24);
            assertEquals(EditorCanvas.Gesture.MOVE, controller.canvas().gesture());
            screen.capture("cd-drag");
            screen.mouseUp(0);
            assertNotEquals(objects, level.getObjects());
            controller.undo();
            assertEquals(objects, level.getObjects());
            assertFalse(controller.hasUndoHistory());

            if (!rings.isEmpty()) {
                RingSpawn ring = rings.get(rings.size() / 2);
                controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
                screen.lookAt(ring.x(), ring.y());
                screen.pointAt(ring.x(), ring.y());
                screen.mouseDown(0);
                screen.pointAt(ring.x() + 32, ring.y() - 32);
                screen.capture("cd-ring-drag");
                screen.mouseUp(0);
                assertNotEquals(rings, level.getRings());
                controller.undo();
                assertEquals(rings, level.getRings());
                assertEquals(objects, level.getObjects());
            }

            screen.input.handleMouseMove(5, 5);
            screen.key(GLFW_KEY_TAB);
            screen.tick(20);
            screen.capture("cd-library-objects");
            screen.key(GLFW_KEY_RIGHT_BRACKET);
            screen.tick(20);
            screen.capture("cd-library-here");
            // What the stage holds can be found by name and placed again.
            screen.key(GLFW_KEY_F);
            for (char letter : "mosqui".toCharArray()) { MenuInput.handleCharEvent(screen.input, letter); screen.tick(1); }
            screen.tick(20);
            screen.capture("cd-library-search");
            screen.key(GLFW_KEY_ENTER);
            screen.tick(2);
            assertTrue(controller.objectPalette().selectedLabel().endsWith("Mosqui"), controller.objectPalette().selectedLabel());
            screen.key(GLFW_KEY_TAB);
            screen.tick(2);
            screen.key(GLFW_KEY_1);
            screen.tick(20);
            screen.capture("cd-library-blocks");
            screen.key(GLFW_KEY_3);
            screen.capture("cd-library-stamps");
            screen.key(GLFW_KEY_ESCAPE);
            controller.selectAllPlacements();
            screen.key(GLFW_KEY_K);
            assertTrue(controller.statusText().contains("project"), controller.statusText());
            assertFalse(controller.hasUndoHistory(), "Looking around changes nothing");
        }
    }

    /** The library's objects and the enemies of one stage per zone, and the level with its objects shown. */
    @ParameterizedTest
    @CsvSource({"0,0,ppz", "0,8,ppz3", "1,1,ccz", "2,2,ttz", "3,3,qqz", "4,0,wwz", "5,1,ssz", "6,2,mmz"})
    void everyZoneShowsItsObjects(int zone, int act, String name) throws Exception {
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var screen = new EditorCanvasScreen(boot -> boot.boot(disc, new SonicCdGameModule(), zone, act), zone, act, 1920, 1080, false, output)) {
            var controller = screen.controller;
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            var objects = List.copyOf(controller.currentLevel().getObjects());
            var middle = objects.get(objects.size() / 2);
            screen.lookAt(middle.x(), middle.y());
            screen.input.handleMouseMove(5, 5);
            screen.tick(4);
            screen.capture("cd-" + name + "-level");
            screen.key(GLFW_KEY_TAB);
            screen.tick(20);
            screen.capture("cd-" + name + "-objects");
            screen.key(GLFW_KEY_RIGHT_BRACKET);
            screen.key(GLFW_KEY_RIGHT_BRACKET);
            screen.tick(20);
            screen.capture("cd-" + name + "-enemies");
        }
    }
}
