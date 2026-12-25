package com.openggf.editor.hud;

import com.openggf.control.MenuInput;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.editor.stamp.ProjectShelf;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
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
            library(screen, "720p-");
            reach(screen, "720p-");
            screen.resize(640, 448);
            gestures(screen, "small-");
            library(screen, "small-");
            reach(screen, "small-");
            screen.resize(320, 224);
            reach(screen, "tiny-");
        }
    }

    /** Gestures and library in long, dense and right-to-left languages: {@code -Dopenggf.survey.languages=de,ar}. */
    @Test
    void languages() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        var shortened = new java.util.TreeMap<String, java.util.Set<String>>();
        for (String language : System.getProperty("openggf.survey.languages", "de,ru,ja,ar").split(",")) {
            try (var screen = new EditorCanvasScreen(rom, 0, 0, 1280, 720, true, output)) {
                screen.speak(language);
                for (int[] window : new int[][] {{1280, 720}, {640, 448}}) {
                    screen.resize(window[0], window[1]);
                    gestures(screen, window[1] == 448 ? "small-" : "720p-");
                    library(screen, window[1] == 448 ? "small-" : "720p-");
                    sheets(screen, window[1] == 448 ? "small-" : "720p-");
                    reach(screen, window[1] == 448 ? "small-" : "720p-");
                }
                screen.resize(320, 224);
                reach(screen, "tiny-");
                shortened.putAll(screen.shortened);
            }
        }
        shortened.remove("");
        shortened.forEach((picture, texts) -> System.out.println("SHORTENED " + picture + ": " + texts));
    }

    /** The commands, an object's settings and the block and chunk views, whose words sit in fixed rows. */
    private static void sheets(EditorCanvasScreen screen, String size) throws Exception {
        var controller = screen.controller;
        screen.padConnected(false);
        screen.key(GLFW_KEY_ESCAPE);
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        screen.lookAt(960, 700);
        screen.key(GLFW_KEY_F1);
        screen.tick(30);
        screen.capture(size + "sheet-menu");
        screen.key(GLFW_KEY_ESCAPE);
        controller.descend();
        screen.tick(2);
        screen.capture(size + "sheet-block");
        screen.key(GLFW_KEY_ENTER);
        screen.tick(2);
        screen.capture(size + "sheet-chunk");
        controller.ascend();
        controller.ascend();
    }

    /** What an edit looks like while it settles. */
    @Test
    void motion() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 1280, 720, true, output)) {
            var controller = screen.controller;
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            controller.objectPalette().setObjectId(0x26);
            screen.lookAt(700, 560);
            screen.pointAt(704, 540);
            // The clock runs while pictures are saved, so each moment is caught from a fresh edit.
            for (int wait : new int[] {0, 45, 90, 200}) {
                screen.mouseDown(0);
                screen.input.handleMouseButton(0, GLFW_RELEASE);
                screen.tick(1);
                Thread.sleep(wait);
                screen.capture("motion-pop-" + wait);
                // Away from the brush, which would stand where the deleted thing was.
                screen.pointAt(860, 640);
                controller.deletePlacements();
                screen.tick(1);
                Thread.sleep(wait);
                screen.capture("motion-puff-" + wait);
                Thread.sleep(200);
                screen.pointAt(704, 540);
            }
            controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
            controller.setRingTool(RingTool.LINE);
            for (int wait : new int[] {0, 45, 90, 200}) {
                screen.pointAt(620, 540);
                screen.mouseDown(0);
                screen.pointAt(800, 500);
                screen.input.handleMouseButton(0, GLFW_RELEASE);
                screen.tick(1);
                Thread.sleep(wait);
                screen.capture("motion-rings-" + wait);
                controller.undo();
                screen.tick(1);
                Thread.sleep(200);
            }
        }
    }

    /** The creator's own sprites: their page, one in the level and one that only a stamp still knows. */
    @Test
    void ownSprites() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "sonic2.rom.path");
        Path output = Path.of(System.getProperty("openggf.editor.canvasPictures", "target/editor-canvas")).toAbsolutePath();
        try (var screen = new EditorCanvasScreen(rom, 0, 0, 1920, 1080, true, output)) {
            var controller = screen.controller;
            var document = screen.engine.getEditorProjectWorkspace().document();
            controller.pictures().joinSpriteStudio(id -> { }, () -> { });
            controller.pictures().joinLooks(() -> { });
            for (int[] window : new int[][] {{1920, 1080}, {1280, 720}, {640, 448}}) {
                String size = window[1] == 448 ? "small-" : window[1] + "p-";
                screen.resize(window[0], window[1]);
                document.setCreations(com.openggf.level.objects.creation.CreationLibrary.EMPTY);
                controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
                screen.lookAt(700, 560);
                screen.key(GLFW_KEY_TAB);
                // The page is the last one until there is a sprite; after that the library remembers it.
                if (window[0] == 1920) screen.key(GLFW_KEY_LEFT_BRACKET);
                screen.tick(20);
                screen.capture(size + "sprites-none");
                document.setCreations(com.openggf.editor.sprite.SpriteStudioStarters.library());
                screen.tick(20);
                screen.capture(size + "sprites");
                screen.key(GLFW_KEY_RIGHT);
                screen.key(GLFW_KEY_RIGHT);
                screen.padConnected(true);
                screen.padPress(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                screen.tick(20);
                screen.capture(size + "sprites-pad");
                screen.padConnected(false);
                screen.key(GLFW_KEY_ENTER);
                screen.lookAt(700, 560);
                screen.click(720, 540);
                screen.pointAt(720, 540);
                screen.capture(size + "sprite-placed");
                screen.key(GLFW_KEY_Q);
                screen.capture(size + "sprite-tools");
                screen.key(GLFW_KEY_ESCAPE);
                document.setShelf(ProjectShelf.EMPTY.withStamp(controller.selectionAsStamp("Lonely")));
                controller.deletePlacements();
                document.setCreations(com.openggf.level.objects.creation.CreationLibrary.EMPTY);
                screen.key(GLFW_KEY_U);
                screen.tick(10);
                screen.capture(size + "sprite-stamp");
                screen.key(GLFW_KEY_ENTER);
                screen.pointAt(760, 560);
                screen.capture(size + "sprite-stamp-held");
                screen.key(GLFW_KEY_ESCAPE);
                ObjectSpawn monitor = controller.currentLevel().getObjects().stream().filter(o -> o.objectId() == 0x26).findFirst().orElseThrow();
                screen.lookAt(monitor.x(), monitor.y());
                screen.click(monitor.x(), monitor.y());
                screen.capture(size + "monitor-look");
                screen.key(GLFW_KEY_ESCAPE);
            }
        }
    }

    /** Things locked among others, kinds hidden, the wheel for both and the sign that stays while anything is. */
    private static void reach(EditorCanvasScreen screen, String size) throws Exception {
        var controller = screen.controller;
        screen.padConnected(false);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        ObjectSpawn object = controller.currentLevel().getObjects().stream()
                .filter(o -> o.x() > 600 && o.x() < 1200 && o.objectId() != 0x25).findFirst().orElseThrow();
        screen.lookAt(object.x(), object.y());
        screen.pointAt(object.x() - 60, object.y() - 40);
        screen.mouseDown(0);
        screen.pointAt(object.x() + 60, object.y() + 40);
        screen.mouseUp(0);
        screen.chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_L);
        screen.capture(size + "locked-news");
        screen.tick(240);
        screen.pointAt(object.x() + 2, object.y() + 2);
        screen.capture(size + "locked");
        screen.key(GLFW_KEY_W);
        screen.key(GLFW_KEY_DOWN);
        screen.capture(size + "hide-or-lock");
        screen.key(GLFW_KEY_ESCAPE);
        controller.reach().toggle(com.openggf.editor.canvas.EditorReach.Kind.RINGS);
        controller.reach().toggle(com.openggf.editor.canvas.EditorReach.Kind.MARKS);
        screen.tick(240);
        screen.capture(size + "hidden-and-locked");
        screen.key(GLFW_KEY_F);
        screen.tick(240);
        screen.capture(size + "hidden-full-view");
        screen.key(GLFW_KEY_F);
        screen.padConnected(true);
        screen.click(object.x() - 80, object.y() - 60);
        screen.padDown(GLFW_GAMEPAD_BUTTON_BACK);
        screen.tick(10);
        screen.capture(size + "pad-tools-with-reach");
        screen.padUp(GLFW_GAMEPAD_BUTTON_BACK);
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padConnected(false);
        controller.reach().bringBack();
        controller.undo();
        controller.undo();
        controller.undo();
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

    /** The library reopens on the page used last; looking for something and stopping shows everything again. */
    private static void firstPage(EditorCanvasScreen screen) {
        screen.key(GLFW_KEY_F);
        screen.key(GLFW_KEY_ESCAPE);
        screen.tick(20);
    }

    private static void library(EditorCanvasScreen screen, String size) throws Exception {
        var controller = screen.controller;
        var document = screen.engine.getEditorProjectWorkspace().document();
        screen.input.handleMouseMove(5, 5);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectId(0x26);
        ObjectSpawn object = controller.currentLevel().getObjects().stream()
                .filter(o -> o.x() > 600 && o.x() < 1200 && o.objectId() != 0x25).findFirst().orElseThrow();
        document.setShelf(ProjectShelf.EMPTY);
        for (int id : new int[] {0x41, 0x5C, 0x26, 0x36}) controller.shelf().toggleFavourite(controller.objectPalette().entries().get(id));
        screen.lookAt(object.x(), object.y());
        screen.key(GLFW_KEY_TAB);
        firstPage(screen);
        screen.capture(size + "library-objects");
        for (var filter : new EditorLibrary.Filter[] {EditorLibrary.Filter.HERE, EditorLibrary.Filter.ENEMIES, EditorLibrary.Filter.AREAS,
                EditorLibrary.Filter.RECENT, EditorLibrary.Filter.FAVOURITES}) {
            screen.key(GLFW_KEY_RIGHT_BRACKET);
            screen.tick(20);
            screen.capture(size + "library-" + filter.name().toLowerCase(java.util.Locale.ROOT));
        }
        screen.key(GLFW_KEY_F);
        for (char letter : "plat".toCharArray()) { MenuInput.handleCharEvent(screen.input, letter); screen.tick(1); }
        screen.tick(20);
        screen.capture(size + "library-search");
        screen.key(GLFW_KEY_ESCAPE);
        screen.key(GLFW_KEY_3);
        screen.capture(size + "library-no-stamps");
        screen.key(GLFW_KEY_1);
        firstPage(screen);
        screen.capture(size + "library-blocks");
        screen.key(GLFW_KEY_RIGHT_BRACKET);
        screen.key(GLFW_KEY_RIGHT_BRACKET);
        screen.tick(20);
        screen.capture(size + "library-beside");
        screen.key(GLFW_KEY_ESCAPE);

        int block = controller.currentLevel().getBlockPixelSize(), column = object.x() / block, row = object.y() / block;
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        for (int[] area : new int[][] {{0, 0, 2, 1}, {-2, -1, 3, 2}, {0, 1, 1, 0}}) {
            controller.setWorldCursor(new EditorCursorState((column + area[0]) * block + 4, (row + area[1]) * block + 4));
            controller.toggleRegionCorner();
            controller.setWorldCursor(new EditorCursorState((column + area[0] + area[2]) * block + 4, (row + area[1] + area[3]) * block + 4));
            controller.toggleRegionCorner();
            String name = area[2] == 2 ? "Springboard ledge" : area[2] == 3 ? "Hill with palms and a long name" : "Step";
            document.setShelf(document.shelf().withStamp(controller.selectionAsStamp(name)));
        }
        controller.clearRegionSelection();
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        screen.lookAt(object.x(), object.y());
        controller.selectPlacements(new PlacementSelection(java.util.Set.of(object.layoutIndex()), controller.currentLevel().getRings().stream()
                .sorted(java.util.Comparator.comparingInt(ring -> Math.abs(ring.x() - object.x()) + Math.abs(ring.y() - object.y()))).limit(3).map(RingSpawn::placementId).collect(java.util.stream.Collectors.toSet())));
        document.setShelf(document.shelf().withStamp(controller.selectionAsStamp("Platform and rings")));
        controller.selectPlacements(PlacementSelection.EMPTY);
        screen.key(GLFW_KEY_U);
        screen.key(GLFW_KEY_RIGHT);
        screen.tick(10);
        screen.capture(size + "library-stamps");
        screen.key(GLFW_KEY_LEFT);
        screen.key(GLFW_KEY_ENTER);
        controller.canvasView().zoomOut();
        screen.tick(2);
        screen.pointAt(object.x() - 200, object.y() - 120);
        screen.capture(size + "stamp-terrain");
        controller.canvasView().resetZoom();
        screen.tick(2);
        screen.key(GLFW_KEY_ESCAPE);
        controller.shelf().place(document.shelf().stamps().getLast());
        screen.pointAt(object.x() - 60, object.y() - 40);
        screen.capture(size + "stamp-objects");
        screen.key(GLFW_KEY_ESCAPE);

        screen.input.handleMouseMove(5, 5);
        controller.selectPlacements(PlacementSelection.ofObject(object.layoutIndex()));
        screen.padConnected(true);
        screen.padPress(GLFW_GAMEPAD_BUTTON_Y);
        screen.tick(20);
        screen.capture(size + "pad-library");
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padDown(GLFW_GAMEPAD_BUTTON_BACK);
        screen.tick(10);
        screen.capture(size + "pad-tools-selected");
        screen.padUp(GLFW_GAMEPAD_BUTTON_BACK);
        screen.padPress(GLFW_GAMEPAD_BUTTON_B);
        screen.padConnected(false);
        controller.selectPlacements(PlacementSelection.EMPTY);
    }
}
