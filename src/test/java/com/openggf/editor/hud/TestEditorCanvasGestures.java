package com.openggf.editor.hud;

import com.openggf.InputBindingFactory;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.Map;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Direct manipulation in the level view, driven by pointer, key and pad events through the input
 * handler and HUD that own them. Every finished gesture must be exactly one undo step.
 */
class TestEditorCanvasGestures {
    private static final int MONITOR = 0x26, SPRING = 0x41;
    private final boolean[] buttons = new boolean[15];
    private final float[] axes = {0, 0, 0, 0, -1, -1};
    private LevelEditorController controller;
    private EditorProjectWorkspace projects;
    private EditorProjectDocument document;
    private EditorInputHandler editor;
    private EditorHud hud;
    private InputHandler input;

    @BeforeEach
    void setUp() {
        TestEnvironment.resetAll();
        var graphics = GraphicsManager.getInstance();
        graphics.setViewport(0, 0, 320, 224);
        var camera = new Camera(SonicConfigurationService.getInstance());
        controller = new LevelEditorController();
        projects = new EditorProjectWorkspace(new Host(controller));
        controller.setProjects(projects);
        var level = new CanvasLevel();
        document = EditorProjectDocument.create(new EditorProjectMetadata(GameId.S2, "Canvas", 0, 0, "canvas-test", 64, 64,
                0, 704, 0, 288, new FullLevelExporter.ExportMusic.Stock(0x81), null), level);
        projects.openProject(document);
        editor = new EditorInputHandler(controller, () -> camera, () -> graphics);
        hud = new EditorHud(controller);
        editor.setFrontEnd(new EditorInputHandler.FrontEnd() {
            public boolean update(InputHandler in) { return hud.update(in, editor::handleAction); }
            public void finishPendingEdits() { hud.finishPendingEdits(); }
        });
        GamepadStateSource source = () -> List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Controller", buttons, axes));
        input = new InputHandler(InputBindingFactory.standaloneSupplier(), source);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        tick();
    }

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

    // ------------------------------------------------------------------ driving

    private record RingAt(int x, int y) { }
    private static RingAt at(RingSpawn ring) { return new RingAt(ring.x(), ring.y()); }
    private List<ObjectSpawn> objects() { return document.level().getObjects(); }
    private List<RingSpawn> rings() { return document.level().getRings(); }

    private static void assertAt(int x, int y, ObjectSpawn object) {
        assertEquals(x, object.x());
        assertEquals(y, object.y());
    }

    private ObjectSpawn place(int id, int x, int y) {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectId(id);
        controller.setWorldCursor(new EditorCursorState(x, y));
        controller.placeSpawnAtCursor();
        return controller.selectedObjectSpawn();
    }

    private void ring(int x, int y) {
        controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
        controller.setWorldCursor(new EditorCursorState(x, y));
        controller.placeSpawnAtCursor();
    }

    /** Steps on the undo stack, counted by walking it and back. */
    private int undoSteps() {
        int steps = 0;
        var selected = controller.placementSelection();
        while (controller.hasUndoHistory()) { controller.undo(); steps++; }
        for (int i = 0; i < steps; i++) controller.redo();
        controller.selectPlacements(selected);
        return steps;
    }

    private void tick() {
        input.refreshLogicalSnapshot();
        editor.update(input);
        input.update();
    }

    private void point(int x, int y) { input.handleMouseMove(x + .5, y + .5); tick(); }
    private void mouse(int button, boolean down) { input.handleMouseButton(button, down ? GLFW_PRESS : GLFW_RELEASE); tick(); }
    private void key(int key, boolean down) { input.handleKeyEvent(key, down ? GLFW_PRESS : GLFW_RELEASE); tick(); }
    private void press(int key) { key(key, true); key(key, false); }
    private void chord(int modifier, int key) { key(modifier, true); press(key); key(modifier, false); }
    private void press(Runnable down, Runnable up) { down.run(); tick(); up.run(); tick(); }

    private static final class Host implements EditorProjectWorkspace.Host {
        final LevelEditorController controller;
        final GameModule module = new Sonic2GameModule();
        Host(LevelEditorController controller) { this.controller = controller; }
        @Override public GameModule selectGame(GameId game) { return module; }
        @Override public GameModule currentModule() { return module; }
        @Override public Level loadLibrary(int zone, int act) { throw new AssertionError("no ROM library here"); }
        @Override public String sourceFingerprint() { return "canvas-test"; }
        @Override public EditorCursorState cursor() { return controller.worldCursor(); }
        @Override public void finishPendingEdits() { controller.finishPendingEdits(); }
        @Override public void showDocument(EditorProjectDocument document) {
            controller.attachLevel(document.level());
            controller.configureSpawnEditing(module.createObjectRegistry(), module.getObjectPlacementEncoding());
        }
        @Override public void playtest(EditorProjectDocument document, boolean fromCursor) { throw new AssertionError("no playtest here"); }
        @Override public void closeDocument() { }
        @Override public void menuClosed(EditorProjectDocument document) { }
        @Override public void execute(EditorCommand command) { controller.executeCommand(command); }
        @Override public void status(String message) { controller.setStatus(message); }
    }

    /** Eight by four blocks of 128 pixels: block 1 stands in column 1, everything else is empty. */
    private static final class CanvasLevel extends AbstractLevel {
        private CanvasLevel() {
            super(0);
            patternCount = 2;
            patterns = new Pattern[] {new Pattern(), new Pattern()};
            patterns[1].setPixel(3, 3, (byte) 13);
            chunkCount = 8;
            chunks = new Chunk[chunkCount];
            for (int i = 0; i < chunkCount; i++) chunks[i] = new Chunk();
            chunks[1].restoreState(new int[] {1, 1, 1, 1, 0, 0});
            blockCount = 8;
            blocks = new Block[blockCount];
            for (int i = 0; i < blockCount; i++) blocks[i] = new Block(8);
            blocks[1].setChunkDesc(0, 0, new ChunkDesc(1));
            solidTileCount = 1;
            solidTiles = new SolidTile[] {new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
            map = new Map(2, 8, 4);
            for (int y = 0; y < 4; y++) map.setValue(0, 1, y, (byte) 1);
            palettes = new Palette[] {new Palette(), new Palette(), new Palette(), new Palette()};
            objects = List.of();
            rings = List.of();
            maxX = 704;
            maxY = 288;
        }

        @Override public int getChunksPerBlockSide() { return 8; }
        @Override public int getBlockPixelSize() { return 128; }
        @Override public int getPaletteCount() { return palettes.length; }
        @Override public Palette getPalette(int index) { return palettes[index]; }
        @Override public int getPatternCount() { return patternCount; }
        @Override public Pattern getPattern(int index) { return patterns[index]; }
        @Override public int getChunkCount() { return chunkCount; }
        @Override public Chunk getChunk(int index) { return chunks[index]; }
        @Override public int getBlockCount() { return blockCount; }
        @Override public Block getBlock(int index) { return blocks[index]; }
        @Override public SolidTile getSolidTile(int index) { return solidTiles[index]; }
        @Override public Map getMap() { return map; }
        @Override public List<ObjectSpawn> getObjects() { return objects; }
        @Override public List<RingSpawn> getRings() { return rings; }
        @Override public RingSpriteSheet getRingSpriteSheet() { return null; }
        @Override public int getMinX() { return minX; }
        @Override public int getMaxX() { return maxX; }
        @Override public int getMinY() { return minY; }
        @Override public int getMaxY() { return maxY; }
        @Override public int getZoneIndex() { return 0; }
    }
}
