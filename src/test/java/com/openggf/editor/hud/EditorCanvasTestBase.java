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
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** A ROM-free project in the level editor, driven by the pointer, key and pad events a player produces. */
abstract class EditorCanvasTestBase {
    static final int MONITOR = 0x26, SPRING = 0x41;
    final boolean[] buttons = new boolean[15];
    final float[] axes = {0, 0, 0, 0, -1, -1};
    LevelEditorController controller;
    EditorProjectWorkspace projects;
    EditorProjectDocument document;
    EditorInputHandler editor;
    EditorHud hud;
    InputHandler input;
    /** Projects and the progress of the tour: what an earlier run left behind must not be on screen here. */
    @TempDir Path home;

    /** Waits for the copies that are still being written, so their folder can go. */
    @AfterEach
    void finishCopies() { projects.close(); }

    @BeforeEach
    void setUp() {
        TestEnvironment.resetAll();
        var graphics = GraphicsManager.getInstance();
        graphics.setViewport(0, 0, 320, 224);
        var camera = new Camera(SonicConfigurationService.getInstance());
        controller = new LevelEditorController();
        // As in the engine: the cursor goes anywhere on the map, not only where the camera's corner does.
        controller.setCanvasNavigationSupplier(() -> true);
        projects = new EditorProjectWorkspace(new Host(controller), home);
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
            public boolean showStamps() { hud.openStamps(); return true; }
            public boolean showOverview() { hud.openOverview(); return true; }
        });
        GamepadStateSource source = () -> List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Controller", buttons, axes));
        input = new InputHandler(InputBindingFactory.standaloneSupplier(), source);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        tick();
    }

    record RingAt(int x, int y) { }
    static RingAt at(RingSpawn ring) { return new RingAt(ring.x(), ring.y()); }
    List<ObjectSpawn> objects() { return document.level().getObjects(); }
    List<RingSpawn> rings() { return document.level().getRings(); }

    static void assertAt(int x, int y, ObjectSpawn object) {
        assertEquals(x, object.x());
        assertEquals(y, object.y());
    }

    ObjectSpawn place(int id, int x, int y) {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectId(id);
        controller.setWorldCursor(new EditorCursorState(x, y));
        controller.placeSpawnAtCursor();
        return controller.selectedObjectSpawn();
    }

    void ring(int x, int y) {
        controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
        controller.setWorldCursor(new EditorCursorState(x, y));
        controller.placeSpawnAtCursor();
    }

    /** Steps on the undo stack, counted by walking it and back. */
    int undoSteps() {
        int steps = 0;
        var selected = controller.placementSelection();
        while (controller.hasUndoHistory()) { controller.undo(); steps++; }
        for (int i = 0; i < steps; i++) controller.redo();
        controller.selectPlacements(selected);
        return steps;
    }

    void tick() {
        input.refreshLogicalSnapshot();
        // As in the engine, an open project form has the input to itself.
        if (!projects.update(input)) editor.update(input);
        input.update();
    }

    /** Types into whatever has claimed the keyboard. */
    void type(String text) {
        text.codePoints().forEach(letter -> { com.openggf.control.MenuInput.handleCharEvent(input, letter); tick(); });
    }

    void point(int x, int y) { input.handleMouseMove(x + .5, y + .5); tick(); }
    void mouse(int button, boolean down) { input.handleMouseButton(button, down ? GLFW_PRESS : GLFW_RELEASE); tick(); }
    void key(int key, boolean down) { input.handleKeyEvent(key, down ? GLFW_PRESS : GLFW_RELEASE); tick(); }
    void press(int key) { key(key, true); key(key, false); }
    void chord(int modifier, int key) { key(modifier, true); press(key); key(modifier, false); }
    void press(Runnable down, Runnable up) { down.run(); tick(); up.run(); tick(); }

    static final class Host implements EditorProjectWorkspace.Host {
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
        CanvasLevel() {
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
