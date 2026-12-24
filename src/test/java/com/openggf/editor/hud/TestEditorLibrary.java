package com.openggf.editor.hud;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.hud.EditorHud.LibraryKind;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.editor.stamp.ProjectShelf;
import com.openggf.editor.stamp.ProjectShelfJson;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Stamps and the library sheet, from key, pointer and pad to the project file. */
class TestEditorLibrary extends EditorCanvasTestBase {
    @Test
    void terrainWithItsObjectsBecomesAStampThatEachClickPlacesAsOneStep(@TempDir Path folder) throws Exception {
        place(MONITOR, 200, 60);
        ring(160, 80);
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        select(1, 0, 1, 1);
        int steps = undoSteps();
        saveStamp("Ledge");
        assertEquals(steps + 1, undoSteps());
        var stamp = shelf().stamp("ledge");
        assertEquals(List.of(1, 1), stamp.blocks());
        assertEquals(2, stamp.placements());
        controller.undo();
        assertEquals(List.of(), shelf().stamps(), "Saving a stamp undoes like any edit");
        controller.redo();
        assertTrue(document.isModified());

        // The stamp keeps what its blocks looked like even after the library has moved on.
        controller.clearRegionSelection();
        int[] kept = document.level().getBlock(1).saveState();
        press(GLFW_KEY_U);
        assertEquals(LibraryKind.STAMP, hud.library.kind);
        press(GLFW_KEY_ENTER);
        assertEquals(Modal.NONE, hud.modal);
        assertSame(stamp, controller.placingStamp());
        var before = document.level().snapshotObjectBackedRingState();
        click(2 * 128 + 5, 5);
        assertArrayEquals(kept, document.level().getBlock(blockAt(2, 1)).saveState());
        assertEquals(List.of(200, 328), objects().stream().map(ObjectSpawn::x).sorted().toList());
        assertEquals(2, rings().size());
        assertSame(stamp, controller.placingStamp(), "Another one hangs from the cursor");
        assertEquals(steps + 2, undoSteps());
        press(GLFW_KEY_ESCAPE);
        assertNull(controller.placingStamp());
        controller.undo();
        assertEquals(before, document.level().snapshotObjectBackedRingState());
        assertEquals(0, blockAt(2, 1));

        Path file = folder.resolve("stamps.ogfproject");
        new EditorProjectStore().save(file, document);
        assertEquals(document.shelf(), new EditorProjectStore().open(file).shelf());
        assertFalse(document.isModified());
    }

    @Test
    void aStampFollowsWhatIsChangedEverywhereAndRefusesOnlyTilesThatAreGone() {
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        select(1, 0, 1, 1);
        saveStamp("Ledge");
        controller.clearRegionSelection();
        MutableLevel level = document.level();
        assertTrue(controller.ground().heldChunks().contains(1), "Painting one place must not redraw what a stamp is made of");

        // The same piece, redrawn, with another colour row.
        level.getPattern(1).setPixel(0, 0, (byte) 5);
        int[] redrawn = {1, 0x2001, 1, 1, 0, 0};
        level.restoreChunkState(1, redrawn);
        placeLedge();
        assertEquals(1, blockAt(2, 1), "It is still the block the level knows");
        assertArrayEquals(redrawn, level.getChunk(1).saveState());
        level.getPattern(1).setPixel(1, 1, (byte) 6);
        click(2 * 128 + 5, 133);
        assertEquals(1, blockAt(2, 2), "The stamp in hand follows as well");
        controller.undo();
        press(GLFW_KEY_ESCAPE);

        // Another piece took the number, but the stamp's tile still looks as it did: it comes as it was saved.
        controller.undo();
        level.getPattern(1).setPixel(0, 0, (byte) 0);
        level.getPattern(1).setPixel(1, 1, (byte) 0);
        level.restoreChunkState(1, new int[] {0, 0, 0, 0, 0, 0});
        placeLedge();
        int chunk = level.getBlock(blockAt(2, 1)).getChunkDesc(0, 0).getChunkIndex();
        assertNotEquals(1, chunk);
        assertArrayEquals(new int[] {1, 1, 1, 1, 0, 0}, level.getChunk(chunk).saveState());
        press(GLFW_KEY_ESCAPE);

        // Now the tile itself shows something else, which is not what the creator saved.
        controller.undo();
        level.getPattern(1).setPixel(0, 0, (byte) 5);
        press(GLFW_KEY_U);
        press(GLFW_KEY_ENTER);
        assertNull(controller.placingStamp());
        assertTrue(controller.statusText().contains("Ledge"), controller.statusText());
    }

    private void placeLedge() {
        press(GLFW_KEY_U);
        press(GLFW_KEY_ENTER);
        assertNotNull(controller.placingStamp(), controller.statusText());
        click(2 * 128 + 5, 5);
    }

    @Test
    void aPadSavesAndPlacesAStampOfObjectsAlone() {
        place(MONITOR, 96, 96);
        place(SPRING, 128, 96);
        controller.selectAllPlacements();
        int wheel = 0;
        button(BUTTON_BACK);
        while (!hud.wheelItems.get(wheel).label().equals("Stamp")) wheel++;
        for (int i = 0; i <= wheel; i++) button(BUTTON_DPAD_RIGHT);
        button(BUTTON_A);
        assertTrue(projects.menu().isOpen());
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_ENTER);
        assertEquals("Stamp 1", shelf().stamps().getFirst().name());

        int steps = undoSteps();
        button(BUTTON_Y);
        assertEquals(LibraryKind.OBJECT, hud.library.kind);
        press(() -> axes[AXIS_RIGHT_TRIGGER] = 1, () -> axes[AXIS_RIGHT_TRIGGER] = -1);
        assertEquals(LibraryKind.STAMP, hud.library.kind);
        button(BUTTON_A);
        controller.setWorldCursor(new EditorCursorState(208, 160));
        button(BUTTON_DPAD_RIGHT);
        button(BUTTON_A);
        assertEquals(4, objects().size());
        button(BUTTON_DPAD_DOWN);
        button(BUTTON_A);
        assertEquals(6, objects().size());
        assertEquals(steps + 2, undoSteps());
        button(BUTTON_B);
        assertNull(controller.placingStamp());
        assertFalse(controller.canvas().active());
        controller.undo();
        controller.undo();
        assertEquals(2, objects().size());
        var arrangement = objects().stream().map(ObjectSpawn::x).toList();
        controller.redo();
        assertEquals(arrangement.get(1) - arrangement.get(0), objects().get(3).x() - objects().get(2).x(), "The arrangement keeps its shape");
    }

    @Test
    void theLibraryFindsRemembersAndKeepsFavourites() {
        controller.setSpawnEditMode(EditorSpawnEditMode.RINGS);
        press(GLFW_KEY_TAB);
        assertEquals(LibraryKind.OBJECT, hud.library.kind, "Rings need no brush, so there the library offers objects");
        press(GLFW_KEY_F);
        type("mon");
        assertTrue(hud.library.count() > 0);
        for (int i = 0; i < hud.library.count(); i++) assertTrue(name(hud.library.value(i)).toLowerCase().contains("mon"), name(hud.library.value(i)));
        key(GLFW_KEY_BACKSPACE, true); key(GLFW_KEY_BACKSPACE, false);
        type("nitor");
        press(GLFW_KEY_ENTER);
        assertEquals(Modal.NONE, hud.modal);
        assertEquals(EditorSpawnEditMode.OBJECTS, controller.spawnEditMode());
        assertEquals(MONITOR, controller.objectPalette().selectedObjectId());

        press(GLFW_KEY_TAB);
        assertEquals(MONITOR, hud.library.selected(), "The library opens on the brush in hand");
        press(GLFW_KEY_S);
        assertEquals(List.of("#26"), shelf().favouriteObjects());
        press(GLFW_KEY_LEFT_BRACKET);
        assertEquals(EditorLibrary.Filter.FAVOURITES, hud.library.filter);
        assertEquals(1, hud.library.count());
        press(GLFW_KEY_S);
        assertEquals(0, hud.library.count());
        assertFalse(hud.library.empty(false).isBlank());
        press(GLFW_KEY_ENTER);
        assertEquals(Modal.LIBRARY, hud.modal, "There is nothing to choose on an empty page");
        press(GLFW_KEY_ESCAPE);

        place(SPRING, 96, 96);
        press(GLFW_KEY_TAB);
        assertEquals(EditorLibrary.Filter.ALL, hud.library.filter, "A page that ran empty does not greet the next visit");
        press(GLFW_KEY_RIGHT_BRACKET);
        assertEquals(EditorLibrary.Filter.HERE, hud.library.filter);
        assertEquals(SPRING, hud.library.value(0));
        assertEquals(1, hud.library.uses(SPRING));

        // Block 1 fills column 1 from top to bottom, so it goes beside itself.
        press(GLFW_KEY_1);
        controller.selectBlock(1);
        hud.library.show(EditorLibrary.Filter.BESIDE);
        assertEquals(1, hud.library.count());
        assertEquals(1, hud.library.value(0));
    }

    @Test
    void aShelfFileMustBeExact() throws Exception {
        place(MONITOR, 200, 60);
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        select(1, 0, 2, 0);
        saveStamp("Step");
        ProjectShelf shelf = shelf().togglingObject("#26").usedObject("openggf:warp").togglingBlock(7).usedBlock(3);
        assertEquals(shelf, ProjectShelfJson.parse(ProjectShelfJson.toJson(shelf)));
        List<java.util.function.Consumer<ObjectNode>> damage = List.of(
                root -> root.put("extra", 1),
                root -> root.remove("stamps"),
                root -> ((ObjectNode) root.get("stamps").get(0)).put("name", " "),
                root -> ((ObjectNode) root.get("stamps").get(0).get("terrain")).put("width", 900),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("stamps").get(0).get("terrain").get("blocks")).remove(0),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("stamps").get(0).get("terrain").get("artwork")).remove(0),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("favouriteBlocks")).add(256),
                root -> root.set("stamps", root.get("stamps").deepCopy().isArray() ? twice(root.get("stamps").get(0)) : null));
        for (int i = 0; i < damage.size(); i++) {
            ObjectNode json = ProjectShelfJson.toJson(shelf);
            damage.get(i).accept(json);
            assertThrows(IOException.class, () -> ProjectShelfJson.parse(json), "Damage " + i);
        }
    }

    private static com.fasterxml.jackson.databind.node.ArrayNode twice(com.fasterxml.jackson.databind.JsonNode stamp) {
        return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(stamp.deepCopy()).add(stamp.deepCopy());
    }

    // ------------------------------------------------------------------ driving

    private ProjectShelf shelf() { return document.shelf(); }
    private String name(int value) { return CanvasText.objectName(controller.objectPalette().entries().get(value)); }
    private int blockAt(int x, int y) { return Byte.toUnsignedInt(document.level().getMap().getValue(0, x, y)); }

    private void select(int fromX, int fromY, int toX, int toY) {
        controller.selectPlacements(new PlacementSelection(Set.of(), Set.of()));
        controller.setWorldCursor(new EditorCursorState(fromX * 128 + 8, fromY * 128 + 8));
        press(GLFW_KEY_F6);
        controller.setWorldCursor(new EditorCursorState(toX * 128 + 8, toY * 128 + 8));
        press(GLFW_KEY_F6);
        assertNotNull(controller.regionSelection());
    }

    private void saveStamp(String name) {
        press(GLFW_KEY_K);
        assertTrue(projects.menu().isOpen(), controller.statusText());
        press(GLFW_KEY_ENTER);
        for (int i = 0; i < 12; i++) press(GLFW_KEY_BACKSPACE);
        type(name);
        press(GLFW_KEY_ENTER);
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_ENTER);
        assertFalse(projects.menu().isOpen());
        assertNotNull(shelf().stamp(name));
    }

    private void click(int x, int y) {
        point(x, y);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    private void button(int button) { press(() -> buttons[button] = true, () -> buttons[button] = false); }
}
