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
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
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

    @Test
    void pastedTerrainTakesNoSlotThatTheLibraryOrTheBrushNames() {
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        select(1, 0, 1, 1);
        controller.copyRegion();
        MutableLevel level = document.level();
        // The piece was changed since, so pasting the old one needs a block of its own.
        level.restoreChunkState(1, new int[] {0x2001, 1, 1, 1, 0, 0});
        controller.shelf().toggleFavouriteBlock(2);
        controller.shelf().usedBlock(3);
        controller.selectBlock(4);
        controller.selectChunk(2);
        int[] unused = level.getBlock(2).saveState(), unusedChunk = level.getChunk(2).saveState();

        controller.beginPastePreview();
        controller.setWorldCursor(new EditorCursorState(2 * 128 + 5, 133));
        controller.commitPastePreview();
        int pasted = blockAt(2, 1);
        assertArrayEquals(new int[] {1, 1, 1, 1, 0, 0}, level.getChunk(level.getBlock(pasted).getChunkDesc(0, 0).getChunkIndex()).saveState());
        for (int named : new int[] {2, 3, 4}) assertArrayEquals(unused, level.getBlock(named).saveState(), "Block " + named + " still means what it did");
        assertArrayEquals(unusedChunk, level.getChunk(2).saveState(), "So does the chunk in hand");
        assertEquals(5, pasted);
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
        ProjectShelf shelf = shelf().togglingObject("#26").usedObject("openggf:warp").togglingBlock(7).usedBlock(3)
                .withLocked(new PlacementSelection(Set.of(4, 700), Set.of(0)));
        assertEquals(shelf, ProjectShelfJson.parse(ProjectShelfJson.toJson(shelf)));
        List<java.util.function.Consumer<ObjectNode>> damage = List.of(
                root -> root.put("extra", 1),
                root -> root.remove("stamps"),
                root -> ((ObjectNode) root.get("stamps").get(0)).put("name", " "),
                root -> ((ObjectNode) root.get("stamps").get(0).get("terrain")).put("width", 900),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("stamps").get(0).get("terrain").get("blocks")).remove(0),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("stamps").get(0).get("terrain").get("artwork")).remove(0),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("favouriteBlocks")).add(256),
                root -> ((com.fasterxml.jackson.databind.node.ArrayNode) root.get("locked").get("objects")).add(4),
                root -> ((ObjectNode) root.get("locked")).remove("rings"),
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

    // ------------------------------------------------------------------ the creator's own sprites

    private static CreationDefinition sprite(String id, String name, CreationBehaviour behaviour) {
        var blank = CreationDefinition.blank(id, name, 32, 24, 1, behaviour);
        byte[] pixels = new byte[32 * 24];
        java.util.Arrays.fill(pixels, (byte) 5);
        return new CreationDefinition(id, name, 32, 24, 1, List.of(new CreationDefinition.Frame(pixels)), blank.animations(), blank.hitbox(), behaviour);
    }

    private void draw(CreationDefinition... sprites) { document.setCreations(new CreationLibrary(List.of(), List.of(sprites))); }
    private String highlighted() { return hud.library.ownSprite(hud.library.selected()); }
    private String placedSprite() {
        return objects().getLast().authoredProperties() instanceof AuthoredObjectProperties.Creation placed ? placed.creationId() : null;
    }

    @Test
    void ownSpritesAreFoundPlacedPickedAndKeptOneByOne() {
        var opened = new java.util.ArrayList<String>();
        controller.pictures().joinSpriteStudio(opened::add, () -> opened.add("new"));
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        press(GLFW_KEY_TAB);
        assertEquals(EditorLibrary.Filter.MINE, hud.library.filters.getLast(), "Before the first sprite the page waits at the end");
        press(GLFW_KEY_ESCAPE);

        draw(sprite("snail", "Speedy Snail", new CreationBehaviour.Enemy(CreationBehaviour.Movement.WALK, 1, 64, true, 1)), sprite("bush", "mossBush", new CreationBehaviour.Scenery(false)));
        press(GLFW_KEY_TAB);
        assertEquals(EditorLibrary.Filter.MINE, hud.library.filters.getFirst());
        hud.library.show(EditorLibrary.Filter.MINE);
        assertEquals(3, hud.library.count(), "A card to draw a new one, then one card each");
        assertEquals("bush", highlighted());
        press(GLFW_KEY_S);
        press(GLFW_KEY_E);
        assertEquals(List.of("bush"), opened);
        assertEquals(Modal.NONE, hud.modal);
        press(GLFW_KEY_TAB);
        press(GLFW_KEY_LEFT);
        press(GLFW_KEY_ENTER);
        assertEquals(List.of("bush", "new"), opened);

        press(GLFW_KEY_TAB);
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_ENTER);
        assertEquals("Speedy Snail", CanvasText.brushName(controller));
        controller.setWorldCursor(new EditorCursorState(96, 96));
        press(GLFW_KEY_SPACE);
        assertEquals("snail", placedSprite());
        assertEquals("mossBush", CanvasText.objectName(controller.objectPalette().entries().getLast()), "The creator's own spelling");

        press(GLFW_KEY_TAB);
        hud.library.show(EditorLibrary.Filter.FAVOURITES);
        assertEquals("bush", highlighted());
        hud.library.show(EditorLibrary.Filter.RECENT);
        assertEquals("snail", highlighted());
        hud.library.show(EditorLibrary.Filter.HERE);
        assertEquals("snail", highlighted());
        assertEquals(1, hud.library.uses(hud.library.selected()));
        hud.library.show(EditorLibrary.Filter.ENEMIES);
        assertTrue(java.util.stream.IntStream.range(0, hud.library.count()).mapToObj(i -> hud.library.ownSprite(hud.library.value(i))).anyMatch("snail"::equals));
        press(GLFW_KEY_F);
        type("moss");
        assertEquals("bush", highlighted());
        press(GLFW_KEY_ESCAPE);
        type("");
        hud.library.show(EditorLibrary.Filter.ALL);
        for (int i = 0; i < hud.library.count(); i++)
            assertNotEquals("openggf:creation", controller.objectPalette().entries().get(hud.library.value(i)).id(), "The unnamed record behind every sprite is not offered");
        press(GLFW_KEY_ESCAPE);

        controller.objectPalette().setObjectId(MONITOR);
        controller.setWorldCursor(new EditorCursorState(96, 96));
        press(GLFW_KEY_E);
        assertEquals("snail", controller.objectPalette().creationId());
        press(GLFW_KEY_ENTER);
        assertEquals("snail", opened.getLast(), "Enter opens the drawing of the sprite in hand");
        int bar = hud.currentBrush(LibraryKind.OBJECT);
        assertEquals(bar, hud.hotbar.value(LibraryKind.OBJECT));
    }

    /** The first picture after a change of project is drawn while the bar still has the numbers of the old one. */
    @Test
    void theBarOfAProjectWithOwnSpritesSurvivesTheNextProject(@TempDir Path folder) throws Exception {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        hud.setObjectLibrary(objectNumbers());
        draw(sprite("bush", "Bush", new CreationBehaviour.Scenery(false)));
        controller.selectCreationBrush("bush");
        tick();
        int bush = hud.currentBrush(LibraryKind.OBJECT);
        assertTrue(java.util.Arrays.stream(hud.hotbar.slots(LibraryKind.OBJECT)).anyMatch(slot -> slot == bush));
        new EditorProjectStore().save(folder.resolve("bush.ogfproject"), document);
        projects.openProject(com.openggf.editor.project.EditorProjectDocument.create(document.metadata(), new CanvasLevel()));
        assertEquals(bush, objectNumbers().size(), "The next project has no sprite with that number");
        hud.setObjectLibrary(objectNumbers());
        assertTrue(java.util.Arrays.stream(hud.hotbar.slots(LibraryKind.OBJECT)).allMatch(slot -> slot < bush));
    }

    private List<Integer> objectNumbers() {
        return java.util.stream.IntStream.range(0, controller.objectPalette().entries().size()).boxed().toList();
    }

    @Test
    void terrainOpensForPaintingWhereTheCreatorIsLooking() {
        var opened = new java.util.ArrayList<String>();
        controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        controller.setWorldCursor(new EditorCursorState(200, 60));
        press(GLFW_KEY_Q);
        assertTrue(hud.wheelItems.stream().noneMatch(item -> item.label().equals("Paint this")), "Nothing is offered without a page that paints");
        press(GLFW_KEY_ESCAPE);
        controller.pictures().joinGround(new com.openggf.editor.EditorPictures.GroundPainter() {
            public void at(int x, int y, int layer) { opened.add(x + "," + y + "," + layer); }
            public void block(int block, int x, int y, int layer) { opened.add("block " + block + " near " + x + "," + y + "," + layer); }
        });
        press(GLFW_KEY_D);
        assertEquals("200,60,0", opened.getLast());
        press(GLFW_KEY_L);
        button(BUTTON_BACK);
        int wheel = 0;
        while (!hud.wheelItems.get(wheel).label().equals("Paint this")) wheel++;
        for (int i = 0; i <= wheel; i++) button(BUTTON_DPAD_RIGHT);
        button(BUTTON_A);
        assertEquals("200,60,1", opened.getLast(), "The layer that is being edited");
        press(GLFW_KEY_L);

        press(GLFW_KEY_TAB);
        assertEquals(LibraryKind.BLOCK, hud.library.kind);
        hud.library.show(EditorLibrary.Filter.HERE);
        assertEquals(1, hud.library.selected());
        press(GLFW_KEY_E);
        assertEquals("block 1 near 200,60,0", opened.getLast());
        assertEquals(Modal.NONE, hud.modal);

        // Block 1 fills column 1, so the piece chosen in the block view is a place in the level.
        controller.selectBlock(1);
        press(GLFW_KEY_ENTER);
        assertNotEquals(com.openggf.editor.EditorHierarchyDepth.WORLD, controller.depth());
        controller.selectActiveCell(3, 2);
        int cell = 128 / controller.blockGridSide();
        press(GLFW_KEY_D);
        assertEquals((128 + 3 * cell + cell / 2) + "," + (2 * cell + cell / 2) + ",0", opened.getLast());
        assertEquals(4, opened.size(), "Each press opened one page");
    }

    @Test
    void aDoubleClickOpensASpriteAndASlowOneOnlySelectsIt() {
        var opened = new java.util.ArrayList<String>();
        controller.pictures().joinSpriteStudio(opened::add, () -> { });
        draw(sprite("snail", "Snail", new CreationBehaviour.Scenery(false)));
        controller.selectCreationBrush("snail");
        controller.setWorldCursor(new EditorCursorState(96, 96));
        controller.placeSpawnAtCursor();
        press(GLFW_KEY_TAB);
        assertEquals(EditorLibrary.Filter.MINE, hud.library.filter, "A project with sprites opens on them");
        press(GLFW_KEY_ESCAPE);
        controller.selectPlacements(PlacementSelection.EMPTY);
        click(96, 96);
        assertNotNull(controller.selectedObjectSpawn());
        for (int i = 0; i < 40; i++) tick();
        click(96, 96);
        assertEquals(List.of(), opened);
        click(96, 96);
        assertEquals(List.of("snail"), opened);
        assertEquals(1, objects().size());
        assertAt(96, 96, objects().getFirst());
    }

    @Test
    void aStampBringsItsDrawingsAlongOrSaysWhyNot(@TempDir Path folder) throws Exception {
        draw(sprite("snail", "Snail", new CreationBehaviour.Scenery(false)));
        controller.selectCreationBrush("snail");
        controller.setWorldCursor(new EditorCursorState(96, 96));
        controller.placeSpawnAtCursor();
        document.setShelf(document.shelf().withStamp(controller.selectionAsStamp("Snails")));
        controller.deletePlacements();
        document.setCreations(CreationLibrary.EMPTY);

        // As the project is after it was closed and opened again: only the stamp still knows the drawing.
        Path file = folder.resolve("snails.ogfproject");
        new EditorProjectStore().save(file, document);
        var shelf = new EditorProjectStore().open(file).shelf();
        assertEquals(document.shelf(), shelf);
        document = com.openggf.editor.project.EditorProjectDocument.create(document.metadata(), document.level());
        document.setShelf(shelf);
        projects.openProject(document);
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        assertNull(document.creations().find("snail"));
        controller.beginStamp(shelf().stamp("Snails"));
        assertNull(document.creations().find("snail"), "Holding a stamp changes nothing");
        controller.setWorldCursor(new EditorCursorState(160, 96));
        press(GLFW_KEY_ENTER);
        press(GLFW_KEY_ESCAPE);
        assertEquals("snail", placedSprite());
        assertEquals("Snail", document.creations().find("snail").name());
        assertEquals(5, document.creations().find("snail").frames().getFirst().pixel(0));
        controller.undo();
        assertEquals(List.of(), objects());
        assertNull(document.creations().find("snail"));
        controller.redo();
        assertNotNull(document.creations().find("snail"));
        controller.undo();

        document.setCreations(new CreationLibrary(List.of(), java.util.stream.IntStream.range(0, CreationLibrary.MAX_CREATIONS)
                .mapToObj(i -> sprite("full-" + i, "Full", new CreationBehaviour.Scenery(false))).toList()));
        var refused = assertThrows(IllegalStateException.class, () -> controller.beginStamp(shelf().stamp("Snails")));
        assertTrue(refused.getMessage().contains("Snails"), refused.getMessage());
        assertNull(controller.placingStamp());
        assertEquals(List.of(), objects());
    }
}
