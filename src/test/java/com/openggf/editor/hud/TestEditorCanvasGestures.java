package com.openggf.editor.hud;

import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.Block;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Direct manipulation in the level view, driven by pointer, key and pad events through the input
 * handler and HUD that own them. Every finished gesture must be exactly one undo step.
 */
class TestEditorCanvasGestures extends EditorCanvasTestBase {
    @Test
    void draggingAnObjectPreviewsOnTheGridAndLandsAsOneStep() {
        ObjectSpawn monitor = place(MONITOR, 100, 100);
        int steps = undoSteps();
        point(101, 101);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(130, 85);
        assertEquals(EditorCanvas.Gesture.MOVE, controller.canvas().gesture());
        assertEquals(List.of(monitor), objects(), "The level is untouched while the drag is held");
        assertEquals(128, controller.canvas().landingX(), "The preview lines up with the 8 pixel grid");
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertAt(128, 88, objects().getFirst());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(List.of(monitor), objects());

        point(100, 100);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        key(GLFW_KEY_LEFT_CONTROL, true);
        point(131, 87);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        key(GLFW_KEY_LEFT_CONTROL, false);
        assertAt(131, 87, objects().getFirst());
        controller.undo();
        assertEquals(List.of(monitor), objects());
    }

    @Test
    void altDragLeavesTheOriginalAndDropsOneCopy() {
        ObjectSpawn monitor = place(MONITOR, 96, 96);
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.EMPTY);
        int steps = undoSteps();
        point(96, 96);
        key(GLFW_KEY_LEFT_ALT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(160, 96);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        key(GLFW_KEY_LEFT_ALT, false);
        assertEquals(2, objects().size());
        assertTrue(objects().contains(monitor));
        assertAt(160, 96, controller.selectedObjectSpawn());
        assertNotEquals(monitor.layoutIndex(), controller.selectedObjectSpawn().layoutIndex());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(List.of(monitor), objects());
    }

    @Test
    void aBoxSelectsObjectsAndRingsThatEditTogetherOneStepAtATime() {
        place(MONITOR, 96, 96);
        place(MONITOR, 160, 96);
        ring(128, 128);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        var before = document.level().snapshotObjectBackedRingState();
        // Clear of the start marker at (64, 64), which would be dragged instead.
        point(80, 60);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(200, 150);
        assertEquals(3, controller.canvas().boxedCount());
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(3, controller.placementSelection().size());

        int steps = undoSteps();
        press(GLFW_KEY_G);
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_ENTER);
        assertEquals(steps + 1, undoSteps());
        assertEquals(List.of(104, 168), objects().stream().map(ObjectSpawn::x).toList());
        assertEquals(new RingAt(136, 136), at(rings().getFirst()));
        controller.undo();
        assertEquals(before, document.level().snapshotObjectBackedRingState());
        controller.redo();
        controller.undo();

        controller.selectAllPlacements();
        press(GLFW_KEY_H);
        assertEquals(List.of(1, 1), objects().stream().map(o -> o.renderFlags() & 3).toList());
        assertEquals(steps + 1, undoSteps());
        controller.undo();

        // Both monitors share their fields, so one settings change reaches both.
        controller.selectPlacements(new com.openggf.editor.selection.PlacementSelection(
                objects().stream().map(ObjectSpawn::layoutIndex).collect(java.util.stream.Collectors.toSet()), java.util.Set.of()));
        controller.setSelectedObjectProperty(controller.selectedObjectProperties().editableFields().getFirst().id(), 4);
        assertEquals(1, objects().stream().map(ObjectSpawn::subtype).distinct().count());
        assertNotEquals(0, objects().getFirst().subtype());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(before, document.level().snapshotObjectBackedRingState());

        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_A);
        press(GLFW_KEY_DELETE);
        assertTrue(objects().isEmpty() && rings().isEmpty());
        controller.undo();
        assertEquals(before, document.level().snapshotObjectBackedRingState());

        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_A);
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_C);
        point(200, 180);
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_V);
        press(GLFW_KEY_ENTER);
        assertEquals(4, objects().size());
        assertEquals(2, rings().size());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(before, document.level().snapshotObjectBackedRingState());
    }

    @Test
    void handlesResizeATriggerAreaByMouseAndByPad() {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectKey("openggf:camera-zone");
        controller.setWorldCursor(new EditorCursorState(64, 64));
        controller.placeSpawnAtCursor();
        ObjectSpawn area = objects().getFirst();
        int width = area.authoredProperties().width(), height = area.authoredProperties().height();
        int right = area.x() + width, bottom = area.y() + height;
        int steps = undoSteps();
        point(right, bottom);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(right + 32, bottom + 17);
        assertEquals(EditorCanvas.Gesture.RESIZE, controller.canvas().gesture());
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(width + 32, objects().getFirst().authoredProperties().width());
        assertEquals(height + 16, objects().getFirst().authoredProperties().height());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(area, objects().getFirst());

        controller.setWorldCursor(new EditorCursorState(area.x(), area.y() + height / 2));
        buttons[BUTTON_A] = true;
        tick();
        press(() -> buttons[BUTTON_DPAD_LEFT] = true, () -> buttons[BUTTON_DPAD_LEFT] = false);
        buttons[BUTTON_A] = false;
        tick();
        assertEquals(area.x() - 8, objects().getFirst().x(), "The left grip moves only the left side");
        assertEquals(right, objects().getFirst().x() + objects().getFirst().authoredProperties().width());
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertEquals(area, objects().getFirst());
    }

    @Test
    void startAndCameraLimitsDragWithoutLosingTheUndoHistory() {
        place(MONITOR, 200, 100);
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.EMPTY);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        var before = document.metadata();
        MutableLevel level = document.level();
        int steps = undoSteps();
        point(64, 64);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(120, 80);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(120, document.metadata().startX());
        assertEquals(80, document.metadata().startY());
        assertEquals(steps + 1, undoSteps());

        point(0, 180);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(48, 180);
        assertEquals(EditorCanvas.Gesture.LEVEL_MARK, controller.canvas().gesture());
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(48, document.metadata().minX());
        assertEquals(48, document.level().getMinX());
        assertSame(level, document.level(), "Changing the camera limits keeps the level being edited");
        assertEquals(steps + 2, undoSteps());
        controller.undo();
        controller.undo();
        assertEquals(before, document.metadata());
        assertEquals(0, document.level().getMinX());
        controller.undo();
        assertTrue(objects().isEmpty(), "Edits made before the marks moved are still undoable");
    }

    @Test
    void aStartBelowTheLastCameraCornerStaysPutWhileItIsStillInView() {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        // As in Green Hill 1: the camera stops higher up than the player stands, and still shows them.
        document.setMetadata(document.metadata().withStart(64, 400));
        assertTrue(document.metadata().startY() > document.metadata().maxY());
        point(0, 180);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(48, 180);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(48, document.metadata().minX());
        assertEquals(List.of(64, 400), start(), "Another edge leaves the start alone");

        drag(64, 400, 120, 400);
        assertEquals(List.of(120, 400), start(), "Sideways means sideways");

        drag(300, 511, 300, 320);
        assertEquals(96, document.metadata().maxY());
        assertEquals(List.of(120, 319), start(), "A start that would be out of sight comes just into view");
        document.metadata().validateAgainst(document.level());
        controller.undo();
        assertEquals(List.of(120, 400), start());
    }

    private List<Integer> start() { return List.of(document.metadata().startX(), document.metadata().startY()); }

    /** A drag between points of the level, wherever the window is looking. */
    private void drag(int fromX, int fromY, int toX, int toY) {
        controller.setWorldCursor(new EditorCursorState(fromX, fromY));
        controller.canvas().press(fromX, fromY, false);
        controller.setWorldCursor(new EditorCursorState(toX, toY));
        controller.canvas().follow();
        controller.canvas().release();
    }

    @Test
    void controlKeepsALetterFromRunningItsPlainCommand() {
        place(MONITOR, 96, 96);
        var before = List.copyOf(objects());
        var ran = new java.util.ArrayList<com.openggf.editor.EditorInputHandler.Action>();
        editor.setDispatchListener(ran::add);
        for (int letter : new int[] {GLFW_KEY_B, GLFW_KEY_E, GLFW_KEY_F, GLFW_KEY_G, GLFW_KEY_H, GLFW_KEY_I, GLFW_KEY_J, GLFW_KEY_K,
                GLFW_KEY_M, GLFW_KEY_N, GLFW_KEY_O, GLFW_KEY_P, GLFW_KEY_Q, GLFW_KEY_R, GLFW_KEY_T, GLFW_KEY_U}) chord(GLFW_KEY_LEFT_CONTROL, letter);
        assertEquals(List.of(), ran);
        assertEquals(EditorHud.Modal.NONE, hud.modal);
        assertEquals(before, objects());

        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_Z);
        assertTrue(objects().isEmpty());
        key(GLFW_KEY_LEFT_SHIFT, true);
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_Z);
        key(GLFW_KEY_LEFT_SHIFT, false);
        assertEquals(before, objects(), "Ctrl+Shift+Z is redo");
    }

    @Test
    void ringArcIsDrawnBentRespacedAndPlacedAsOneStepByMouseAndByPad() {
        controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
        press(GLFW_KEY_3);
        assertEquals(RingTool.ARC, controller.canvas().ringTool());
        int steps = undoSteps();
        point(40, 160);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(200, 160);
        int wide = controller.canvas().ringPoints().size();
        press(GLFW_KEY_LEFT_BRACKET);
        int close = controller.canvas().ringPoints().size();
        assertTrue(close > wide, "Closer spacing fits more rings in the same arc");
        assertTrue(rings().isEmpty());
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(close, rings().size());
        assertEquals(new RingAt(40, 160), at(rings().getFirst()));
        assertTrue(rings().stream().anyMatch(ring -> ring.y() < 140), "The middle of an arc rises above its ends");
        assertEquals(close, controller.placementSelection().size(), "New rings stay selected so they can be nudged together");
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertTrue(rings().isEmpty());

        controller.setWorldCursor(new EditorCursorState(40, 160));
        buttons[BUTTON_A] = true;
        tick();
        axes[AXIS_LEFT_X] = 1;
        for (int i = 0; i < 40; i++) tick();
        axes[AXIS_LEFT_X] = 0;
        tick();
        assertTrue(controller.canvas().ringPoints().size() > 3);
        buttons[BUTTON_A] = false;
        tick();
        assertTrue(rings().size() > 3);
        assertEquals(steps + 1, undoSteps());
        controller.undo();
        assertTrue(rings().isEmpty());
    }

    @Test
    void padDragsPicksAndCancelsWithoutTouchingTheLevelUntilRelease() {
        ObjectSpawn monitor = place(MONITOR, 96, 96);
        ObjectSpawn spring = place(SPRING, 160, 96);
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.EMPTY);
        int steps = undoSteps();
        controller.setWorldCursor(new EditorCursorState(96, 96));
        buttons[BUTTON_A] = true;
        tick();
        press(() -> buttons[BUTTON_DPAD_DOWN] = true, () -> buttons[BUTTON_DPAD_DOWN] = false);
        assertEquals(EditorCanvas.Gesture.MOVE, controller.canvas().gesture());
        press(() -> buttons[BUTTON_B] = true, () -> buttons[BUTTON_B] = false);
        buttons[BUTTON_A] = false;
        tick();
        assertEquals(List.of(monitor, spring), objects(), "East puts everything back");
        assertEquals(steps, undoSteps());

        controller.setWorldCursor(new EditorCursorState(160, 96));
        press(() -> axes[AXIS_RIGHT_TRIGGER] = 1, () -> axes[AXIS_RIGHT_TRIGGER] = -1);
        assertEquals(2, controller.placementSelection().size(), "The right trigger adds to the selection");
        buttons[BUTTON_A] = true;
        tick();
        press(() -> buttons[BUTTON_DPAD_DOWN] = true, () -> buttons[BUTTON_DPAD_DOWN] = false);
        buttons[BUTTON_A] = false;
        tick();
        assertEquals(List.of(104, 104), objects().stream().map(ObjectSpawn::y).toList());
        assertEquals(steps + 1, undoSteps());
    }

    @Test
    void oneButtonPicksWhateverIsUnderThePointerAndItsTool() {
        place(SPRING, 96, 96);
        ring(200, 60);
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        point(96, 96);
        mouse(GLFW_MOUSE_BUTTON_MIDDLE, true);
        mouse(GLFW_MOUSE_BUTTON_MIDDLE, false);
        assertEquals(EditorSpawnEditMode.OBJECTS, controller.spawnEditMode());
        assertEquals(SPRING, controller.objectPalette().selectedObjectId());
        point(200, 60);
        press(GLFW_KEY_I);
        assertEquals(EditorSpawnEditMode.RINGS, controller.spawnEditMode());
        // Block 1 fills the second cell of the map.
        controller.setWorldCursor(new EditorCursorState(180, 200));
        press(() -> axes[AXIS_LEFT_TRIGGER] = 1, () -> axes[AXIS_LEFT_TRIGGER] = -1);
        assertEquals(EditorSpawnEditMode.TILES, controller.spawnEditMode());
        assertEquals(1, controller.selectedBlockIndex());
    }

    @Test
    void theHelpLineSaysWhatIsHappeningWhatIsHereAndWhatIsNext() {
        ObjectSpawn monitor = place(MONITOR, 96, 96);
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.EMPTY);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        hud.toastFrames = 0;
        hud.controllerPrompts = false;
        point(250, 180);
        assertEquals(EditorCanvasInfo.Tone.HINT, EditorCanvasInfo.line(hud).tone());
        point(96, 96);
        var line = EditorCanvasInfo.line(hud);
        assertEquals(EditorCanvasInfo.Tone.THING, line.tone());
        assertTrue(line.text().startsWith(controller.objectName(monitor)), line.text());
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(128, 96);
        line = EditorCanvasInfo.line(hud);
        assertEquals(EditorCanvasInfo.Tone.BUSY, line.tone());
        assertTrue(line.text().contains("128"), line.text());
        press(GLFW_KEY_ESCAPE);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(List.of(monitor), objects());
    }

    @Test
    void lockedThingsStayPutWhateverIsDoneAroundThem(@TempDir Path folder) throws Exception {
        ObjectSpawn wall = place(MONITOR, 200, 60);
        int steps = undoSteps();
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_L);
        assertEquals(steps + 1, undoSteps());
        assertTrue(controller.placementSelection().isEmpty());
        ObjectSpawn spring = place(SPRING, 204, 64);
        ring(220, 60);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectId(SPRING);

        // The spring stands on the locked wall and is what a drag takes hold of, from anywhere on the two.
        point(200, 60);
        assertEquals(spring.layoutIndex(), controller.canvas().hover().id());
        point(140, 20);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(250, 110);
        assertEquals(2, controller.canvas().boxedCount());
        assertFalse(controller.canvas().boxes(wall));
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(2, controller.placementSelection().size());
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_A);
        assertEquals(2, controller.placementSelection().size());
        press(GLFW_KEY_DELETE);
        assertEquals(List.of(wall), objects());
        assertTrue(rings().isEmpty());

        // Nothing but the locked wall is left here: no command takes it, and the help line says why.
        point(201, 61);
        press(GLFW_KEY_DELETE);
        press(GLFW_KEY_G);
        press(GLFW_KEY_I);
        assertEquals(List.of(wall), objects());
        assertEquals(EditorCanvas.Gesture.NONE, controller.canvas().gesture());
        assertTrue(controller.placementSelection().isEmpty());
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        hud.toastFrames = 0;
        assertTrue(EditorCanvasInfo.line(hud).text().startsWith(controller.objectName(wall)), EditorCanvasInfo.line(hud).text());

        // The terrain below it can go without it.
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        controller.setWorldCursor(new EditorCursorState(140, 20));
        press(GLFW_KEY_F6);
        press(GLFW_KEY_F6);
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_X);
        assertEquals(0, document.level().getMap().getValue(0, 1, 0));
        assertEquals(List.of(wall), objects());
        controller.undo();

        Path file = folder.resolve("locks.ogfproject");
        new EditorProjectStore().save(file, document);
        assertFalse(document.isModified());
        assertEquals(document.shelf().locked(), new EditorProjectStore().open(file).shelf().locked());

        // The same keys unlock it again and leave it selected.
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        point(200, 60);
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_L);
        assertTrue(document.isModified());
        assertEquals(wall, controller.selectedObjectSpawn());
        press(GLFW_KEY_DELETE);
        assertTrue(objects().isEmpty());
    }

    @Test
    void theLockedEndOfAWarpKeepsItsDirection() {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectKey("openggf:warp");
        for (int x = 160; x <= 320; x += 160) {
            controller.setWorldCursor(new EditorCursorState(x, 96));
            controller.placeSpawnAtCursor();
        }
        var before = List.copyOf(objects());
        assertEquals(2, before.size());
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_L);
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.ofObject(before.getFirst().layoutIndex()));
        assertThrows(IllegalArgumentException.class, () -> controller.setSelectedGizmoProperty("twoWay", false));
        assertEquals(before, objects());
        controller.reach().bringBack();
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.ofObject(before.getFirst().layoutIndex()));
        controller.setSelectedGizmoProperty("twoWay", false);
        assertNotEquals(before, objects());
    }

    @Test
    void aMenuEndsADragThatDoesNotGoOnWhenItCloses() {
        place(MONITOR, 200, 100);
        point(200, 100);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(232, 100);
        press(GLFW_KEY_F1);
        assertEquals(EditorHud.Modal.MENU, hud.modal);
        assertEquals(EditorCanvas.Gesture.NONE, controller.canvas().gesture());
        assertAt(232, 100, objects().getFirst());
        press(GLFW_KEY_ESCAPE);
        assertEquals(EditorHud.Modal.NONE, hud.modal);
        point(280, 100);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertAt(232, 100, objects().getFirst());
        assertEquals(1, objects().size());
    }

    @Test
    void theKeyboardMovesMarksToo() {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.setWorldCursor(new EditorCursorState(64, 64));
        press(GLFW_KEY_G);
        assertEquals(EditorCanvas.Gesture.LEVEL_MARK, controller.canvas().gesture());
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_ENTER);
        assertEquals(List.of(72, 64), start());
        press(GLFW_KEY_G);
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_ESCAPE);
        assertEquals(List.of(72, 64), start());
    }

    @Test
    void aStampThatWasPutAwayBringsNoDrawingBack() {
        var crab = com.openggf.level.objects.creation.CreationDefinition.blank("crab", "Crab", 16, 16, 0,
                new com.openggf.level.objects.creation.CreationBehaviour.Hazard());
        document.setCreations(com.openggf.level.objects.creation.CreationLibrary.EMPTY.with(crab));
        controller.selectCreationBrush("crab");
        controller.setWorldCursor(new EditorCursorState(96, 96));
        controller.placeSpawnAtCursor();
        var stamp = controller.selectionAsStamp("Crab");
        press(GLFW_KEY_DELETE);
        document.setCreations(document.creations().without("crab"));
        controller.beginStamp(stamp);
        assertEquals(stamp, controller.placingStamp());
        place(MONITOR, 200, 100);
        assertNull(controller.placingStamp());
        controller.moveSelectedSpawn(232, 100);
        assertNull(document.creations().find("crab"));
        controller.beginStamp(stamp);
        controller.dropGesture();
        assertEquals(crab, document.creations().find("crab"), "Placing it does");
        assertEquals(stamp, controller.placingStamp(), "and the next one follows");
    }

    @Test
    void aHiddenKindIsOutOfReachUntilItIsPlacedOrBroughtBackByPad() {
        ObjectSpawn monitor = place(MONITOR, 200, 60);
        ring(200, 60);
        var objects = List.copyOf(document.level().getObjects());
        var rings = List.copyOf(document.level().getRings());
        controller.reach().toggle(EditorReach.Kind.RINGS);
        controller.reach().toggle(EditorReach.Kind.MARKS);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.selectAllPlacements();
        assertEquals(com.openggf.editor.selection.PlacementSelection.ofObject(monitor.layoutIndex()), controller.placementSelection());
        controller.setWorldCursor(new EditorCursorState(64, 64));
        assertNull(controller.canvas().hover(), "The start is hidden too");
        assertEquals(objects, document.level().getObjects(), "Hiding changes nothing in the level");
        assertEquals(rings, document.level().getRings());
        ring(240, 60);
        assertTrue(controller.reach().shows(EditorReach.Kind.RINGS));
        assertEquals(1, controller.placementSelection().size());

        // Tools, then Hide or lock, which comes just before Playtest; the lock is at the top of that wheel.
        press(() -> buttons[BUTTON_BACK] = true, () -> buttons[BUTTON_BACK] = false);
        for (int i = 0; i < 2; i++) press(() -> buttons[BUTTON_DPAD_LEFT] = true, () -> buttons[BUTTON_DPAD_LEFT] = false);
        press(() -> buttons[BUTTON_A] = true, () -> buttons[BUTTON_A] = false);
        assertTrue(hud.reachWheel);
        press(() -> buttons[BUTTON_DPAD_UP] = true, () -> buttons[BUTTON_DPAD_UP] = false);
        press(() -> buttons[BUTTON_A] = true, () -> buttons[BUTTON_A] = false);
        assertEquals(1, controller.reach().lockedCount());
        assertEquals(EditorHud.Modal.NONE, hud.modal);
        chordWithShift(GLFW_KEY_L);
        assertFalse(controller.reach().limited());
        assertNotNull(controller.canvas().hover());
    }

    private void chordWithShift(int key) {
        key(GLFW_KEY_LEFT_SHIFT, true);
        chord(GLFW_KEY_LEFT_CONTROL, key);
        key(GLFW_KEY_LEFT_SHIFT, false);
    }

    @Test
    void ownSpritesMoveLikeObjectsAndUndoBringsBackADeletedDrawing() {
        var crab = com.openggf.level.objects.creation.CreationDefinition.blank("crab", "Crab", 16, 16, 0,
                new com.openggf.level.objects.creation.CreationBehaviour.Hazard());
        document.setCreations(com.openggf.level.objects.creation.CreationLibrary.EMPTY.with(crab));
        controller.selectCreationBrush("crab");
        controller.setWorldCursor(new EditorCursorState(96, 96));
        controller.placeSpawnAtCursor();
        ObjectSpawn placed = controller.selectedObjectSpawn();
        assertEquals("Crab", controller.objectName(placed));
        controller.moveSelectedSpawn(128, 104);
        assertAt(128, 104, objects().getFirst());

        document.setCreations(document.creations().with(crab = com.openggf.level.objects.creation.CreationDefinition.blank(
                "crab", "Crab", 32, 24, 0, new com.openggf.level.objects.creation.CreationBehaviour.Hazard())));
        controller.undo();
        assertAt(96, 96, objects().getFirst());
        assertEquals(32, objects().getFirst().authoredProperties().width(), "Undo keeps the size of the drawing as it is now");
        controller.redo();
        assertAt(128, 104, objects().getFirst());

        press(GLFW_KEY_DELETE);
        assertTrue(objects().isEmpty());
        document.setCreations(document.creations().without("crab"));
        controller.undo();
        assertAt(128, 104, objects().getFirst());
        assertEquals(crab, document.creations().find("crab"), "A sprite back in the level needs its drawing");
    }
}
