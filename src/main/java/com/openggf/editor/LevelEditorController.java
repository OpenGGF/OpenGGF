package com.openggf.editor;

import com.openggf.i18n.UiMessages;
import java.util.Map;


import com.openggf.editor.canvas.CanvasHit;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.editor.canvas.LevelMarks;
import com.openggf.editor.stamp.Stamp;
import com.openggf.editor.stamp.Stamps;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.commands.PlaceBlockCommand;
import com.openggf.editor.commands.DeleteObjectSpawnCommand;
import com.openggf.editor.commands.DeleteRingSpawnCommand;
import com.openggf.editor.commands.PlaceObjectSpawnCommand;
import com.openggf.editor.commands.PlaceRingSpawnCommand;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.selection.EditorPlacementOperations;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.MutableLevel;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectPlacementEncoding;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.game.MenuFeedback;
import com.openggf.game.session.EditorCursorState;

import java.util.Objects;
public final class LevelEditorController {
    private final EditorCommandPalette commandPalette = new EditorCommandPalette();

    EditorCommandPalette commandPalette() { return commandPalette; }
    private static final int CHUNK_INDEX_MASK = 0x03FF;

    private final EditorCanvasNavigation canvasView = new EditorCanvasNavigation();
    public EditorCanvasNavigation canvasView() { return canvasView; }
    private final EditorCanvas canvas = new EditorCanvas(this);
    /** Dragging, box selection, handles and ring shapes in the level view. */
    public EditorCanvas canvas() { return canvas; }
    private final com.openggf.editor.canvas.EditorReach reach = new com.openggf.editor.canvas.EditorReach(this);
    /** What is hidden from the level view and what is locked in place. */
    public com.openggf.editor.canvas.EditorReach reach() { return reach; }
    private final com.openggf.editor.terrain.GroundBrush groundBrush = new com.openggf.editor.terrain.GroundBrush(this,
            new com.openggf.editor.terrain.GroundBrush.Lessons() {
                @Override public com.openggf.editor.terrain.GroundKit ground() { return projects() == null ? null : projects().ground(); }
                @Override public boolean groundMayUse(int paletteLine) { return projects() == null || projects().groundMayUse(paletteLine); }
            });
    /** Draws ground whose edges join up by themselves. */
    public com.openggf.editor.terrain.GroundBrush groundBrush() { return groundBrush; }
    private PlacementSelection placementSelection = PlacementSelection.EMPTY;
    private EditorPlacementOperations.Clip placementClipboard;
    private boolean pointerCursor;
    private boolean placingOnGrid;
    private com.openggf.editor.selection.CellRectangle regionSelection;
    private com.openggf.editor.selection.EditorRegionOperations.Clipboard clipboard;
    private final java.util.Set<Integer> clipboardBlocks = new java.util.HashSet<>();
    private final java.util.Set<Integer> clipboardChunks = new java.util.HashSet<>();
    private boolean selectingRegion;
    private boolean pastePreview;
    /** What the paste preview shows: the clipboard, or a stamp. */
    private com.openggf.editor.selection.EditorRegionOperations.Clipboard pasteSource;
    private Stamp placingStamp;
    private boolean droppingStamp;
    private int regionAnchorX, regionAnchorY;

    private final EditorHistory history = new EditorHistory();
    private EditorHierarchyDepth depth = EditorHierarchyDepth.WORLD;
    private EditorFocusRegion focusRegion = EditorFocusRegion.WORLD_CANVAS;
    private EditorSelectionState selection = EditorSelectionState.empty();
    private EditorCursorState worldCursor = new EditorCursorState(0, 0);
    private int blockGridSide = 8;
    private int selectedBlockCellX;
    private int selectedBlockCellY;
    private int selectedChunkCellX;
    private int selectedChunkCellY;
    private Integer selectedChunkDescriptorRaw;
    private Integer chunkBrushRaw;
    private Integer blockBrushIndex;
    private final java.util.Set<Integer> ownedBlocks=new java.util.HashSet<>();
    private final java.util.Set<Integer> ownedChunks=new java.util.HashSet<>();
    private Integer selectedPatternRaw;
    private int activeLayer;
    private MutableLevel level;
    private EditorSpawnEditMode spawnEditMode = EditorSpawnEditMode.TILES;
    private EditorStockObjectPalette objectPalette;
    private EditorSpawnFactory spawnFactory;
    private EditorPlacementIdAllocator placementIds;
    private ObjectSpawn selectedObjectSpawn;
    private com.openggf.editor.project.EditorProjectWorkspace projects;
    public void setProjects(com.openggf.editor.project.EditorProjectWorkspace value) { projects = value; }
    public com.openggf.editor.project.EditorProjectWorkspace projects() { return projects; }
    private int editGeneration;
    public int editGeneration() { return editGeneration + history.revision(); }
    private int flashSpotX, flashSpotY, flashSpotFrames;
    public void flashWorldSpot(int x, int y) { flashSpotX = x; flashSpotY = y; flashSpotFrames = 96; }
    public boolean hasFlashSpot() { return flashSpotFrames > 0; }
    public int flashSpotX() { return flashSpotX; }
    public int flashSpotY() { return flashSpotY; }
    public int flashSpotFrames() { return flashSpotFrames; }
    public void tickFlashSpot() { if (flashSpotFrames > 0) flashSpotFrames--; }
    private com.openggf.level.metadata.ObjectPropertyProvider propertyProvider;
    private java.util.function.BiPredicate<Integer, Integer> paletteEditable = (line, color) -> false;
    private java.util.function.BiPredicate<Integer, Integer> palettePaintable = (line, color) -> true;
    private java.util.function.IntConsumer paletteRefresh = line -> { };
    public void setPaletteRefresh(java.util.function.IntConsumer refresh) { paletteRefresh = Objects.requireNonNull(refresh); }
    public boolean isPaletteCellEditable(int line, int color) { return paletteEditable.test(line, color); }
    public void editPaletteColor(int line, int color, int redStep, int greenStep, int blueStep) {
        executeCommand(com.openggf.editor.palette.EditorPaletteEditing.command(requireLevel(), line, color,
                com.openggf.editor.palette.EditorPaletteEditing.componentFromStep(redStep),
                com.openggf.editor.palette.EditorPaletteEditing.componentFromStep(greenStep),
                com.openggf.editor.palette.EditorPaletteEditing.componentFromStep(blueStep), paletteEditable, paletteRefresh));
        setStatus(UiMessages.text("editor.level_editor_controller.palette_color_updated_1g1pptl"));
    }

    private RingSpawn selectedRingSpawn;
    private ObjectSpawn selectedRingBackingObject;
    private boolean collisionOverlayEnabled;
    private EditorCollisionPath collisionPath = EditorCollisionPath.PRIMARY;
    private EditorSaveManager.ApplyResult persistenceStatus = EditorSaveManager.ApplyResult.NONE;
    private java.nio.file.Path lastExportDirectory;
    private Runnable pendingEditsFinisher = () -> { };
    private boolean cameraNavigationRequested = true;
    private boolean statusNotification;
    private int statusCount;
    private String statusText = UiMessages.text("editor.level_editor_controller.ready_1axoqr");
    private java.util.function.BooleanSupplier modifiedState;
    private java.util.function.BooleanSupplier canvasNavigation = () -> false;

    public void setCanvasNavigationSupplier(java.util.function.BooleanSupplier supplier) {
        canvasNavigation = Objects.requireNonNull(supplier, "supplier");
    }

    public void setModifiedStateSupplier(java.util.function.BooleanSupplier supplier) {
        modifiedState = Objects.requireNonNull(supplier, "supplier");
    }

    public boolean isModified() {
        return modifiedState != null ? modifiedState.getAsBoolean()
                : level != null && level.isModifiedSinceLastSave();
    }

    public void setPendingEditsFinisher(Runnable finisher) {
        pendingEditsFinisher = Objects.requireNonNull(finisher, "finisher");
    }

    public void finishPendingEdits() { pendingEditsFinisher.run(); }
    public String statusText() { return statusText; }
    public void setStatus(String text) { statusText = Objects.requireNonNull(text, "text"); statusNotification = true; statusCount++; }
    /** Runs a command the creator chose. One that cannot be carried out says why, and the work stays open as it is. */
    public void attempt(Runnable command) {
        try { command.run(); }
        catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException | java.io.UncheckedIOException
                | com.openggf.game.modzone.ModZoneRegistrationException refused) {
            java.util.logging.Logger.getLogger(LevelEditorController.class.getName()).log(java.util.logging.Level.WARNING, "Editor command refused", refused);
            String reason = refused.getMessage();
            setStatus(reason == null || reason.isBlank() ? UiMessages.text("editor.hud.command_failed") : reason);
        }
    }

    /** Grows with every message, so the same words said twice are news twice. */
    public int statusCount() { return statusCount; }
    public boolean hasStatusNotification() { return statusNotification; }
    public boolean consumeCameraNavigationRequest() {
        boolean requested = cameraNavigationRequested;
        cameraNavigationRequested = false;
        return requested;
    }
    /** Pointer hover never asks the camera to follow itself. */
    public void setPointerWorldCursor(EditorCursorState cursor) {
        worldCursor = clampWorldCursor(cursor.x(), cursor.y());
        pointerCursor = placingOnGrid = true;
        if (selectingRegion) extendRegionToCursor();
        canvas.follow();
    }
    /** A stick moves the cursor as loosely as a mouse, so new placements line up with the grid again. */
    public void placeOnGrid() { placingOnGrid = true; }
    /** Where a new object or ring lands: on the grid under a mouse or stick, exactly on a stepped cursor. */
    public EditorCursorState placementPoint() {
        if (!placingOnGrid || canvas.free()) return worldCursor;
        return clampWorldCursor(EditorCanvas.snap(worldCursor.x()), EditorCanvas.snap(worldCursor.y()));
    }
    /** True while the mouse, not keys or a pad, last moved the cursor. */
    public boolean isPointerCursor() { return pointerCursor; }
    public void focusRegion(EditorFocusRegion region) {
        finishPendingEdits();
        focusRegion = Objects.requireNonNull(region, "region");
    }
    public void selectActiveCell(int x, int y) {
        finishPendingEdits();
        int side = activeGridSide();
        if (depth == EditorHierarchyDepth.BLOCK) {
            selectedBlockCellX = clamp(x, 0, side - 1);
            selectedBlockCellY = clamp(y, 0, side - 1);
        } else if (depth == EditorHierarchyDepth.CHUNK) {
            selectedChunkCellX = clamp(x, 0, side - 1);
            selectedChunkCellY = clamp(y, 0, side - 1);
        }
    }

    public void attachLevel(MutableLevel level) {
        Objects.requireNonNull(level, "level");
        finishPendingEdits();
        if (this.level == level) return;
        this.level = level;
        canvasView.reset(); reach.reset();
        regionSelection = null; clipboard = null; selectingRegion = false; pastePreview = false;
        pasteSource = null; placingStamp = null; shelf.forget();
        clipboardBlocks.clear(); clipboardChunks.clear();
        canvas.reset(); placementSelection = PlacementSelection.EMPTY; placementClipboard = null;
        flashSpotFrames = 0;
        groundBrush.forget();
        cameraNavigationRequested = true;
        statusText = UiMessages.text("editor.level_editor_controller.ready_1axoqr");
        statusNotification = false;
        lastExportDirectory = null;
        history.clear();
        ownedBlocks.clear();ownedChunks.clear();
        depth = EditorHierarchyDepth.WORLD;
        focusRegion = EditorFocusRegion.WORLD_CANVAS;
        selection = EditorSelectionState.empty();
        worldCursor = new EditorCursorState(0, 0);
        blockGridSide = level.getChunksPerBlockSide();
        selectedBlockCellX = 0;
        selectedBlockCellY = 0;
        selectedChunkCellX = 0;
        selectedChunkCellY = 0;
        selectedChunkDescriptorRaw = null;
        chunkBrushRaw = null;
        blockBrushIndex = null;
        selectedPatternRaw = null;
        activeLayer = 0;
        spawnEditMode = EditorSpawnEditMode.TILES;
        objectPalette = null;
        propertyProvider = null;
        paletteEditable = (line, color) -> false;
        spawnFactory = null;
        placementIds = null;
        showPropertiesOf(PlacementSelection.EMPTY);
        collisionOverlayEnabled = false;
        collisionPath = EditorCollisionPath.PRIMARY;
    }

    public void configureSpawnEditing(ObjectRegistry registry, ObjectPlacementEncoding encoding) {
        configureSpawnEditing(registry, encoding, registry::getPrimaryName);
    }

    /** Native edit files persist terrain/placements; palette authoring belongs to portable projects. */
    public void configureNativeSpawnEditing(ObjectRegistry registry, ObjectPlacementEncoding encoding) {
        configureSpawnEditing(registry, encoding);
        paletteEditable = (line, color) -> false;
    }

    public void configureSpawnEditing(ObjectRegistry registry, ObjectPlacementEncoding encoding,
                                      java.util.function.IntFunction<String> names) {
        MutableLevel attachedLevel = requireLevel();
        EditorStockObjectPalette previous=objectPalette;
        objectPalette = new EditorStockObjectPalette(registry, names);
        followSprites();
        propertyProvider = registry instanceof com.openggf.level.metadata.ObjectPropertyProvider provider ? provider : null;
        paletteEditable = registry instanceof com.openggf.level.metadata.EditorPalettePolicyProvider provider
                ? provider::isPaletteCellEditable : (line, color) -> false;
        palettePaintable = registry instanceof com.openggf.level.metadata.EditorPalettePolicyProvider provider
                ? provider::isPaletteCellPaintable : (line, color) -> true;
        if(previous!=null) {
            if(previous.selectedIsKeyed()) {
                try {if (previous.creationId() != null && "openggf:creation".equals(previous.selectedObjectKey())) objectPalette.selectCreation(previous.creationId()); else objectPalette.setObjectKey(previous.selectedObjectKey());}catch(IllegalArgumentException missing){setStatus(UiMessages.text("editor.level_editor_controller.object_brush_dependency_unavailable_15ftqrm"));}
            } else objectPalette.setObjectId(previous.selectedObjectId());
            objectPalette.setSubtype(previous.selectedSubtype());
            if(previous.renderFlags()!=0)objectPalette.toggleRenderFlag(previous.renderFlags());
            if(!previous.respawnTracked())objectPalette.toggleRespawnTracked();
        }
        if (placementIds == null) placementIds = new EditorPlacementIdAllocator(attachedLevel);
        spawnFactory = new EditorSpawnFactory(encoding, placementIds);
    }

    public void setSpawnEditMode(EditorSpawnEditMode mode) {
        finishPendingEdits();
        groundBrush.drop();
        spawnEditMode = Objects.requireNonNull(mode, "mode");
        if (mode == EditorSpawnEditMode.OBJECTS && objectPalette != null && !objectPalette.selectedIsKeyed()
                && objectPalette.selectedObjectId() == 0)
            objectPalette.entries().stream().filter(entry -> entry.stockObjectId() != null && entry.previewArtKey() != null)
                    .findFirst().ifPresent(entry -> objectPalette.setObjectId(entry.stockObjectId()));
        if(mode!=EditorSpawnEditMode.TILES&&depth!=EditorHierarchyDepth.WORLD) {
            depth=EditorHierarchyDepth.WORLD;focusRegion=EditorFocusRegion.WORLD_CANVAS;
            selection=new EditorSelectionState(blockBrushIndex,null);
        }
        selectPlacements(PlacementSelection.EMPTY);
        // The level view explains the new tool itself, so this is status text and not a notification.
        statusNotification = false;
        statusText = (switch (mode) {
            case TILES -> UiMessages.text("editor.level_editor_controller.terrain_brush_ready_y45ak2");
            case OBJECTS -> UiMessages.text("editor.level_editor_controller.choose_an_object_then_place_it_at_the_cursor_1rv355o");
            case RINGS -> UiMessages.text("editor.level_editor_controller.ring_brush_ready_pick_a_ring_to_move_or_delete_it_19gfga9");
        });
    }

    public EditorSpawnEditMode spawnEditMode() { return spawnEditMode; }
    public boolean isSpawnEditing() { return spawnEditMode != EditorSpawnEditMode.TILES; }
    public EditorStockObjectPalette objectPalette() {
        if (objectPalette == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.spawn_editing_is_not_configured_1u6wpck"));
        followSprites();
        return objectPalette;
    }
    /** The object palette, or null before spawn editing is configured. */
    public EditorStockObjectPalette objectPaletteOrNull() { followSprites(); return objectPalette; }
    /** The studio, undo and imports all change the project's sprites; the palette shows them as they are now. */
    private void followSprites() {
        if (objectPalette != null && level != null) objectPalette.follow(com.openggf.level.LevelCreations.library(level));
    }
    /** Whether a numbered object of the game can be placed at all. */
    public boolean createsObject(int id) { return spawnFactory != null && spawnFactory.canCreateObject(id); }

    public boolean isPlaceableObject(EditorStockObjectPalette.Entry entry) {
        return entry.objectKey() != null ? objectPalette == null || objectPalette.offers(entry)
                : spawnFactory != null && spawnFactory.canCreateObject(entry.stockObjectId()) && works(entry.stockObjectId());
    }

    private final EditorPictures pictures = new EditorPictures(this);
    /** Opens the drawing behind things in the level. */
    public EditorPictures pictures() { return pictures; }

    /** What a command about one object means: the selected one, or the one the cursor is on when keys or a pad steer it. */
    public ObjectSpawn objectInQuestion() {
        CanvasHit under = canvas.hover();
        if (isSpawnEditing() && under != null && under.kind() == CanvasHit.Kind.OBJECT && (selectedObjectSpawn == null || !pointerCursor)) {
            int index = requireLevel().objectPlacementIndex(under.id());
            if (index >= 0) return level.getObjects().get(index);
        }
        return selectedObjectSpawn();
    }

    /** Selects one object, as a click on it does. */
    void selectObject(ObjectSpawn object) { selectPlacements(PlacementSelection.ofObject(object.layoutIndex())); }

    /** Whether an object of the game works in the level that is open; a project of one's own does not have a whole stage around it. */
    public boolean works(int objectId) { return projects == null || projects.works(objectId); }

    public void cycleSpawnEditMode() {
        setSpawnEditMode(switch (spawnEditMode) {
            case TILES -> EditorSpawnEditMode.OBJECTS;
            case OBJECTS -> EditorSpawnEditMode.RINGS;
            case RINGS -> EditorSpawnEditMode.TILES;
        });
    }

    public void placeObjectSpawnAtCursor() {
        finishPendingEdits();
        requireSpawnMode(EditorSpawnEditMode.OBJECTS);
        if (!objectPalette().selectedIsKeyed()
                && !requireSpawnFactory().canCreateObject(objectPalette().selectedObjectId())) {
            setStatus(UiMessages.text("editor.level_editor_controller.this_object_id_is_reserved_or_unsupported_choose_anothe_1ca2u00"));
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
            return;
        }
        if (!objectPalette().selectedIsKeyed() && !works(objectPalette().selectedObjectId())) {
            setStatus(UiMessages.text("editor.ground.object.not_in_this_level"));
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
            return;
        }
        EditorCursorState at = placementPoint();
        ObjectSpawn spawn = objectPalette().selectedIsKeyed()
                ? requireSpawnFactory().createKeyedObjectSpawn(at.x(), at.y(),
                        objectPalette().selectedObjectKey(), objectPalette().selectedSubtype(), objectPalette().renderFlags(), objectPalette().respawnTracked())
                : requireSpawnFactory().createObjectSpawn(at.x(), at.y(),
                        objectPalette().selectedObjectId(), objectPalette().selectedSubtype(), objectPalette().renderFlags(), objectPalette().respawnTracked());
        if ("openggf:creation".equals(spawn.objectKey())) {
            spawn = creationBrushSpawn(spawn);
            if (spawn.authoredProperties() == null) {
                setStatus(UiMessages.text("editor.creation.choose"));
                MenuFeedback.emit(MenuFeedback.Cue.ERROR);
                return;
            }
        } else if (com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(spawn.objectKey()))
            spawn = com.openggf.editor.properties.EditorGizmoPlacements.initialize(
                    requireSpawnFactory().withProperties(spawn, spawn.subtype(), spawn.renderFlags(), true), requireLevel());
        history.execute(new PlaceObjectSpawnCommand(requireLevel(), spawn));
        MenuFeedback.emit(MenuFeedback.Cue.PLACE);
        editGeneration++;
        if (projects != null) projects.tour().recordObjectPlaced();
        shelf.used(objectPalette().entries().get(objectPalette().selectedIndex()));
        reach.reveal(true, false);
        selectPlacements(PlacementSelection.ofObject(spawn.layoutIndex()));
    }

    /** Makes a custom sprite the object brush. */
    public void selectCreationBrush(String creationId) {
        var sprite = com.openggf.level.LevelCreations.library(requireLevel()).find(creationId);
        if (sprite == null) throw new IllegalArgumentException("Missing sprite: " + creationId);
        setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        objectPalette().selectCreation(creationId);
        setStatus(sprite.name());
    }

    public ObjectSpawn creationBrushSpawn(ObjectSpawn spawn) {
        var sprite = com.openggf.level.LevelCreations.library(requireLevel()).find(objectPalette().creationId());
        if (sprite == null || spawn.x() + sprite.width() / 2 > 65536 || spawn.y() + sprite.height() / 2 > 4096)
            return spawn;
        return com.openggf.editor.properties.EditorGizmoPlacements.withProperties(spawn,
                new com.openggf.level.objects.authored.AuthoredObjectProperties.Creation(
                        sprite.width(), sprite.height(), sprite.id()));
    }

    public void placeRingSpawnAtCursor() {
        finishPendingEdits();
        requireSpawnMode(EditorSpawnEditMode.RINGS);
        EditorCursorState at = placementPoint();
        RingSpawn spawn = requireSpawnFactory().createRingSpawn(at.x(), at.y());
        ObjectSpawn backingObject = requireSpawnFactory().createRingBackingObject(spawn);
        history.execute(new PlaceRingSpawnCommand(requireLevel(), spawn, backingObject));
        MenuFeedback.emit(MenuFeedback.Cue.PLACE);
        reach.reveal(false, true);
        selectPlacements(PlacementSelection.ofRing(spawn.placementId()));
    }

    public void placeSpawnAtCursor() {
        if (spawnEditMode == EditorSpawnEditMode.OBJECTS) placeObjectSpawnAtCursor();
        else if (spawnEditMode == EditorSpawnEditMode.RINGS) placeRingSpawnAtCursor();
    }

    public void deleteSpawnAtCursor() {
        finishPendingEdits();
        MutableLevel attachedLevel = requireLevel();
        if (spawnEditMode == EditorSpawnEditMode.OBJECTS) {
            ObjectSpawn spawn = findObjectAtCursor();
            if (spawn != null) {
                history.execute(new DeleteObjectSpawnCommand(attachedLevel, spawn));
                reconcileSpawnSelection();
            }
        } else if (spawnEditMode == EditorSpawnEditMode.RINGS) {
            RingSpawn spawn = findRingAtCursor();
            if (spawn != null) {
                ObjectSpawn backingObject = attachedLevel.ringBackingObject(spawn);
                history.execute(new DeleteRingSpawnCommand(attachedLevel, spawn, backingObject));
                reconcileSpawnSelection();
            }
        }
    }

    // ------------------------------------------------------------------ selected placements

    /** Every selected object and ring; {@link #selectedObjectSpawn} is the one whose properties are shown. */
    public PlacementSelection placementSelection() { return placementSelection; }
    public EditorPlacementOperations placementOperations() { return new EditorPlacementOperations(requireLevel(), requireSpawnFactory()); }
    /** The start, camera limits and water of the open project, or null when this level has no editable ones. */
    private final com.openggf.editor.stamp.EditorShelf shelf = new com.openggf.editor.stamp.EditorShelf(this);
    /** Stamps, favourites and recently used things. */
    public com.openggf.editor.stamp.EditorShelf shelf() { return shelf; }

    /** The selected terrain with everything on it, or the selected objects and rings. */
    public Stamp selectionAsStamp(String name) {
        finishPendingEdits();
        if (copiesPlacements()) return Stamps.of(name, placementOperations().copy(placementSelection), sprites());
        if (regionSelection == null && !selectingRegion) throw new IllegalStateException(UiMessages.text("editor.canvas.error.nothing_to_stamp"));
        return Stamps.of(name, regionOperations().copy(activeLayer, requireRegion()), sprites());
    }

    private com.openggf.level.objects.creation.CreationLibrary sprites() { return com.openggf.level.LevelCreations.library(requireLevel()); }

    /** Drawings the stamp in hand needs and the project has lost arrive with it, and leave again when that is undone. */
    private EditorCommand withDrawings(EditorCommand place) {
        Stamp stamp = placingStamp();
        var document = projects == null ? null : projects.document();
        if (stamp == null || document == null || stamp.missingFrom(document.creations()).isEmpty()) return place;
        return new EditorCommand() {
            private com.openggf.level.objects.creation.CreationLibrary before, after;
            @Override public void apply() {
                before = document.creations();
                document.setCreations(Stamps.withDrawings(stamp, before));
                after = document.creations();
                place.apply();
            }
            @Override public void undo() {
                place.undo();
                // Drawings changed since then are the creator's work and stay.
                if (document.creations() == after) document.setCreations(before);
            }
        };
    }

    /** Hangs a stamp from the cursor; every click places one more until it is put away. */
    public void beginStamp(Stamp stamp) {
        finishPendingEdits();
        if (depth != EditorHierarchyDepth.WORLD) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.paste_regions_in_world_view_v98rvk"));
        Stamps.withDrawings(stamp, sprites());
        groundBrush.drop();
        if (stamp.area() == null) startPaste(Stamps.clip(stamp));
        else {
            pasteSource = Stamps.clipboard(stamp, requireLevel(), regionOperations());
            if (isSpawnEditing()) setSpawnEditMode(EditorSpawnEditMode.TILES);
            selectingRegion = false; regionSelection = null; pastePreview = true;
        }
        placingStamp = stamp;
        setStatus(UiMessages.text("editor.canvas.status.stamp_ready", Map.of("name", stamp.name())));
    }
    /** The stamp the next click places, or null. Any other command puts away what hangs from the cursor, and the stamp with it. */
    public Stamp placingStamp() {
        return pastePreview || droppingStamp || canvas.gesture() == EditorCanvas.Gesture.PASTE ? placingStamp : null;
    }

    /** Puts down what hangs from the cursor. */
    public void dropGesture() {
        Stamp stamp = canvas.gesture() == EditorCanvas.Gesture.PASTE ? placingStamp : null;
        int known = sprites().creations().size();
        droppingStamp = stamp != null;
        try { canvas.drop(); }
        finally { droppingStamp = false; }
        if (stamp == null) return;
        beginStamp(stamp);
        tellPlaced(stamp, known);
    }

    private void tellPlaced(Stamp stamp, int knownSprites) {
        int back = sprites().creations().size() - knownSprites;
        setStatus(back > 0 ? UiMessages.text("editor.canvas.status.stamp_brought_sprites", Map.of("name", stamp.name(), "count", back))
                : UiMessages.text("editor.canvas.status.stamp_placed", Map.of("name", stamp.name())));
    }

    public LevelMarks levelMarks() { return projects == null ? null : projects.levelMarks(); }
    public void applyLevelMarks(LevelMarks marks) {
        projects.applyLevelMarks(marks);
        setStatus(UiMessages.text("editor.canvas.status.level_mark_moved"));
    }

    /** Selects as much of this as can be touched: nothing locked and nothing hidden. */
    public void selectPlacements(PlacementSelection wanted) {
        placementSelection = level == null ? PlacementSelection.EMPTY : reach.of(EditorPlacementOperations.normalize(level, wanted));
        showPropertiesOf(placementSelection);
    }

    /** Selects what was hit with everything that moves with it; a ring stays the one its group is measured from. */
    public void selectPlacement(CanvasHit hit) {
        selectPlacements(canvas.selectionOf(hit));
        if (hit.kind() == CanvasHit.Kind.RING && selectedRingSpawn != null) for (RingSpawn ring : level.getRings())
            if (ring.placementId() == hit.id()) selectedRingSpawn = ring;
    }

    /** One kind of object shows its shared properties; a mixture has none to show. */
    private void showPropertiesOf(PlacementSelection selected) {
        ObjectSpawn object = null;
        RingSpawn ring = null;
        if (level != null && !selected.objects().isEmpty()) {
            for (ObjectSpawn candidate : level.getObjects()) {
                if (!selected.objects().contains(candidate.layoutIndex())) continue;
                if (object == null) object = candidate;
                else if (object.objectId() != candidate.objectId() || !Objects.equals(object.objectKey(), candidate.objectKey())) { object = null; break; }
            }
        } else if (level != null && !selected.rings().isEmpty()) {
            int group = 0;
            for (RingSpawn candidate : level.getRings()) if (selected.rings().contains(candidate.placementId())) {
                if (ring == null || selectedRingSpawn != null && candidate.placementId() == selectedRingSpawn.placementId()) ring = candidate;
                group++;
            }
            ObjectSpawn body = ring == null ? null : level.ringBackingObject(ring);
            if (group > 1 && (body == null || level.ringObjectPlacementMapping().get(body).size() != group)) ring = null;
        }
        selectedObjectSpawn = object;
        selectedRingSpawn = ring;
        selectedRingBackingObject = ring == null ? null : level.ringBackingObject(ring);
    }

    /** Runs a placement edit as one undo step and selects its result; an edit that changes nothing leaves no step. */
    public void apply(EditorPlacementOperations.Edit edit) {
        if (edit.changesLevel()) executeCommand(withDrawings(edit.command()));
        reach.reveal(!edit.selection().objects().isEmpty(), !edit.selection().rings().isEmpty());
        selectPlacements(edit.selection());
    }

    private PlacementSelection requirePlacements() {
        if (placementSelection.isEmpty()) throw new IllegalStateException(UiMessages.text("editor.canvas.error.nothing_selected"));
        return placementSelection;
    }

    public void grabSelection(boolean duplicate) {
        canvas.grab(duplicate);
        setStatus(UiMessages.text("editor.canvas.status.carrying"));
    }

    public void cancelGesture() {
        canvas.cancel();
        placingStamp = null;
        setStatus(UiMessages.text("editor.canvas.status.cancelled"));
    }

    /** Ends a held button's gesture; true when it was only a click on empty space. */
    public boolean releaseGesture() {
        try { return canvas.release(); }
        catch (IllegalArgumentException | IllegalStateException failure) { setStatus(failure.getMessage()); return false; }
    }

    /** A box around objects and rings, or around terrain blocks when the terrain tool is active. */
    public void beginBoxSelection() {
        if (!isSpawnEditing()) { toggleRegionCorner(); return; }
        canvas.selectBox();
        setStatus(UiMessages.text("editor.canvas.status.draw_box"));
    }

    // ------------------------------------------------------------------ ring shapes

    public boolean drawsRingShapes() {
        return spawnEditMode == EditorSpawnEditMode.RINGS && depth == EditorHierarchyDepth.WORLD && canvas.ringTool() != RingTool.ONE;
    }

    public void nextRingTool(int direction) {
        boolean switching = spawnEditMode != EditorSpawnEditMode.RINGS;
        if (switching) setSpawnEditMode(EditorSpawnEditMode.RINGS);
        else canvas.setRingTool(canvas.ringTool().next(direction));
        setStatus(com.openggf.editor.canvas.CanvasText.ringTool(canvas.ringTool()));
    }

    public void setRingTool(RingTool tool) {
        canvas.setRingTool(tool);
        setStatus(com.openggf.editor.canvas.CanvasText.ringTool(tool));
    }

    public void changeRingSpacing(int steps) {
        if (spawnEditMode != EditorSpawnEditMode.RINGS) { setStatus(UiMessages.text("editor.canvas.error.choose_ring_tool")); return; }
        canvas.changeSpacing(steps);
        setStatus(UiMessages.text("editor.canvas.status.ring_spacing", Map.of("pixels", canvas.spacing())));
    }

    public void changeRingBend(int steps) { canvas.changeBend(steps); }

    /** What the delete key means: the selection, or what the cursor is on when keys or a pad steer it. */
    public void deletePlacements() {
        finishPendingEdits();
        PlacementSelection target = placementSelection;
        CanvasHit under = canvas.hover();
        boolean single = target.size() <= 1 || selectedRingSpawn != null;
        if (under != null && under.placement() && (target.isEmpty() || single && !pointerCursor))
            target = EditorPlacementOperations.normalize(requireLevel(), canvas.selectionOf(under));
        if (target.isEmpty()) { setStatus(canvas.orLocked(UiMessages.text("editor.canvas.error.nothing_to_delete"))); return; }
        PlacementSelection left = placementSelection.minus(target);
        apply(placementOperations().delete(target));
        selectPlacements(left);
        setStatus(UiMessages.text("editor.canvas.status.deleted", Map.of("count", target.size())));
    }

    public void selectAllPlacements() {
        finishPendingEdits();
        if (!isSpawnEditing()) setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        var map = requireLevel().getMap();
        int size = requireLevel().getBlockPixelSize();
        selectPlacements(EditorPlacementOperations.within(level, new com.openggf.editor.selection.EditorPlacements.Box(
                Short.MIN_VALUE, Short.MIN_VALUE, map.getWidth() * size - Short.MIN_VALUE, Short.MAX_VALUE - Short.MIN_VALUE),
                spawnEditMode == EditorSpawnEditMode.OBJECTS, true));
        setStatus(UiMessages.text("editor.canvas.status.selected", Map.of("count", placementSelection.size())));
    }

    /** A copy one grid step away, already selected and ready to drag. */
    public void duplicateSelection() {
        finishPendingEdits();
        var clip = placementOperations().copy(requirePlacements());
        int[] offset = placementOperations().clampMove(clip.extent(), 16, 0);
        if (offset[0] == 0) offset = placementOperations().clampMove(clip.extent(), -16, 0);
        apply(placementOperations().place(clip, offset[0], offset[1]));
        setStatus(UiMessages.text("editor.canvas.status.copied", Map.of("count", placementSelection.size())));
    }

    /** Adds what the cursor is on to the selection, or takes it out again. */
    public void toggleSelectedAtCursor() {
        finishPendingEdits();
        CanvasHit under = canvas.hover();
        if (under == null || !under.placement()) { setStatus(canvas.orLocked(UiMessages.text("editor.canvas.error.nothing_here"))); return; }
        selectPlacements(placementSelection.toggled(canvas.selectionOf(under)));
        setStatus(UiMessages.text("editor.canvas.status.selected", Map.of("count", placementSelection.size())));
    }

    /**
     * Eyedropper for anything: an object or ring under the cursor becomes the brush and is selected,
     * otherwise the terrain block does. Either way the matching tool is ready afterwards.
     */
    public void pickAnything() {
        finishPendingEdits();
        if (depth != EditorHierarchyDepth.WORLD) { performEyedrop(); return; }
        MutableLevel attached = requireLevel();
        CanvasHit hit = canvas.placementAt(worldCursor.x(), worldCursor.y(), true, true);
        if (hit == null) {
            if (spawnEditMode != EditorSpawnEditMode.TILES) setSpawnEditMode(EditorSpawnEditMode.TILES);
            focusRegion = EditorFocusRegion.WORLD_CANVAS;
            performEyedrop();
            setStatus(UiMessages.text("editor.canvas.status.picked_block", Map.of("number", blockBrushIndex)));
            return;
        }
        EditorSpawnEditMode mode = hit.kind() == CanvasHit.Kind.OBJECT ? EditorSpawnEditMode.OBJECTS : EditorSpawnEditMode.RINGS;
        if (spawnEditMode != mode) setSpawnEditMode(mode);
        selectPlacement(hit);
        if (mode == EditorSpawnEditMode.RINGS) {
            canvas.setRingTool(RingTool.ONE);
            setStatus(UiMessages.text("editor.canvas.status.picked_ring"));
            return;
        }
        for (ObjectSpawn object : attached.getObjects()) if (object.layoutIndex() == hit.id()) useAsBrush(object);
    }

    private void useAsBrush(ObjectSpawn object) {
        try {
            objectPalette().eyedrop(object);
            setStatus(UiMessages.text("editor.canvas.status.picked_object", Map.of("name", objectName(object))));
        } catch (IllegalArgumentException missing) {
            setStatus(UiMessages.text("editor.level_editor_controller.selected_missing_object_dependency_1y2wgdy", Map.of("value0", String.valueOf(object.objectKey()))));
        }
    }

    /** The name the object library shows, without its number. */
    public String objectName(ObjectSpawn object) {
        if (object.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation creation) {
            var sprite = sprites().find(creation.creationId());
            if (sprite == null && placingStamp() != null) sprite = placingStamp().sprites().find(creation.creationId());
            if (sprite != null) return sprite.name();
        }
        String own = com.openggf.editor.canvas.CanvasText.ownName(object.objectKey());
        if (own != null) return own;
        String label = object.objectKey() != null || objectPalette == null
                ? String.valueOf(object.objectKey()) : objectPalette.entries().get(object.objectId() & 0xFF).label();
        return EditorStockObjectPalette.displayName(label);
    }

    public void moveSelectedSpawn(int x, int y) {
        finishPendingEdits();
        if (!isSpawnEditing() || placementSelection.isEmpty()) return;
        var operations = placementOperations();
        int fromX, fromY;
        if (selectedObjectSpawn != null) { fromX = selectedObjectSpawn.x(); fromY = selectedObjectSpawn.y(); }
        else if (selectedRingSpawn != null) { fromX = selectedRingSpawn.x(); fromY = selectedRingSpawn.y(); }
        else { var extent = operations.extent(placementSelection); fromX = extent.x(); fromY = extent.y(); }
        apply(operations.move(placementSelection, x - fromX, y - fromY));
    }

    public void eyedropSpawnAtCursor() {
        CanvasHit hit = canvas.placementAt(worldCursor.x(), worldCursor.y(), spawnEditMode == EditorSpawnEditMode.OBJECTS,
                spawnEditMode == EditorSpawnEditMode.RINGS);
        if (hit == null) {
            selectPlacements(PlacementSelection.EMPTY);
            setStatus(canvas.orLocked(UiMessages.text("editor.canvas.error.nothing_here")));
            return;
        }
        selectPlacement(hit);
        if (selectedObjectSpawn != null) useAsBrush(selectedObjectSpawn);
    }

    private long cursorDistance(int x,int y) {
        long dx=(short)(x-worldCursor.x()),dy=(short)(y-worldCursor.y());return dx*dx+dy*dy;
    }
    private ObjectSpawn findObjectAtCursor() {
        if(level==null)return null;
        return level.getObjects().stream().filter(s -> !level.ringObjectPlacementMapping().containsKey(s))
                .filter(s -> cursorDistance(s.x(),s.y())<=64 && reach.reaches(s))
                .min(java.util.Comparator.comparingLong((ObjectSpawn s) -> cursorDistance(s.x(),s.y()))
                        .thenComparingInt(ObjectSpawn::layoutIndex)).orElse(null);
    }
    private RingSpawn findRingAtCursor() {
        if(level==null)return null;
        return level.getRings().stream().filter(s -> cursorDistance(s.x(),s.y())<=64 && reach.reaches(s))
                .min(java.util.Comparator.comparingLong((RingSpawn s) -> cursorDistance(s.x(),s.y()))
                        .thenComparingInt(RingSpawn::placementId)).orElse(null);
    }
    private void refreshCreationSelection() {
        if (selectedObjectSpawn != null && "openggf:creation".equals(selectedObjectSpawn.objectKey())) {
            int index = level.objectPlacementIndex(selectedObjectSpawn.layoutIndex());
            selectedObjectSpawn = index < 0 ? null : level.getObjects().get(index);
        }
    }
    public ObjectSpawn selectedObjectSpawn() {
        refreshCreationSelection();
        return selectedObjectSpawn;
    }
    public com.openggf.level.metadata.ObjectPropertySchema selectedObjectProperties() {
        return selectedObjectSpawn == null ? com.openggf.level.metadata.ObjectPropertySchema.FALLBACK : objectProperties(selectedObjectSpawn);
    }
    public com.openggf.level.metadata.ObjectPropertySchema objectProperties(ObjectSpawn object) {
        return propertyProvider == null ? com.openggf.level.metadata.ObjectPropertySchema.FALLBACK : propertyProvider.objectProperties(object);
    }
    public void setSelectedObjectProperty(String fieldId, int value) {
        if (selectedObjectSpawn == null) { setStatus(UiMessages.text("editor.level_editor_controller.pick_an_object_before_changing_its_properties_1tnztd6")); return; }
        var field = selectedObjectProperties().editableFields().stream().filter(f -> f.id().equals(fieldId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.unknown_object_property_gjgyg9", Map.of("value0", String.valueOf(fieldId)))));
        if (field.encode(selectedObjectSpawn.subtype(), value) == selectedObjectSpawn.subtype()
                && placementSelection.objects().size() == 1) return;
        // Every selected object of this kind keeps its other fields and takes this one.
        editSelectedObjects(spawn -> requireSpawnFactory().withProperties(spawn, field.encode(spawn.subtype(), value),
                spawn.renderFlags(), spawn.respawnTracked()));
    }
    public void stepSelectedObjectProperty(int fieldIndex, int delta) {
        if (selectedObjectSpawn == null) return;
        var fields = selectedObjectProperties().editableFields();
        var field = fields.get(Math.floorMod(fieldIndex, fields.size()));
        setSelectedObjectProperty(field.id(), field.decode(field.step(selectedObjectSpawn.subtype(), delta)));
    }
    public java.util.List<com.openggf.editor.properties.AuthoredGizmoPropertyFields.Field> selectedGizmoFields() {
        return selectedObjectSpawn == null || selectedObjectSpawn.authoredProperties() == null ? java.util.List.of()
                : com.openggf.editor.properties.AuthoredGizmoPropertyFields.fields(selectedObjectSpawn.authoredProperties());
    }
    public void setSelectedGizmoProperty(String key, Object value) {
        if (selectedObjectSpawn == null || selectedObjectSpawn.authoredProperties() == null) return;
        var warps = new java.util.HashMap<String, Boolean>();
        var edit = placementOperations().edit(placementSelection, spawn -> {
            var properties = com.openggf.editor.properties.AuthoredGizmoPropertyFields.withValue(spawn.authoredProperties(), key, value);
            if (properties instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.StageplayTrigger trigger && !trigger.blocking())
                throw new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.the_public_stageplay_player_currently_requires_blocking_865edz"));
            if (key.equals("twoWay") && properties instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Warp warp)
                warps.put(warp.link(), warp.twoWay());
            return com.openggf.editor.properties.EditorGizmoPlacements.withProperties(spawn, properties);
        });
        if (!warps.isEmpty()) {
            // Both ends of a warp agree on its direction, selected or not.
            var ends = new java.util.HashSet<Integer>();
            for (var other : requireLevel().getObjects())
                if (other.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Warp end
                        && warps.containsKey(end.link())) {
                    if (reach.locked(other)) throw new IllegalArgumentException(UiMessages.text("editor.canvas.about.locked", Map.of("name", objectName(other))));
                    ends.add(other.layoutIndex());
                }
            edit = new EditorPlacementOperations.Edit(placementOperations().edit(new PlacementSelection(ends, java.util.Set.of()), spawn -> {
                var end = (com.openggf.level.objects.authored.AuthoredObjectProperties.Warp) spawn.authoredProperties();
                return com.openggf.editor.properties.EditorGizmoPlacements.withProperties(spawn,
                        new com.openggf.level.objects.authored.AuthoredObjectProperties.Warp(end.width(), end.height(), end.link(), warps.get(end.link())));
            }).command(), placementSelection);
        }
        apply(edit);
    }
    public void stepSelectedGizmoProperty(int index, int delta) {
        var fields = selectedGizmoFields();
        if (fields.isEmpty()) return;
        var field = fields.get(Math.floorMod(index, fields.size()));
        Object current = field.value(selectedObjectSpawn.authoredProperties());
        switch (field.kind()) {
            case BOOL -> setSelectedGizmoProperty(field.key(), !(Boolean) current);
            case INT -> setSelectedGizmoProperty(field.key(), Math.clamp((long)(Integer)current + delta, field.min(), field.max()));
            case ENUM -> setSelectedGizmoProperty(field.key(), field.choices().get(Math.floorMod(field.choices().indexOf(current) + delta, field.choices().size())));
            case TEXT -> openGizmoTextField(field);
        }
    }
    public void openGizmoTextField(com.openggf.editor.properties.AuthoredGizmoPropertyFields.Field field) {
        if (projects == null) { setStatus(UiMessages.text("editor.level_editor_controller.open_an_authored_project_to_edit_text_properties_fokn11")); return; }
        var expected = selectedObjectSpawn;
        projects.menu().showForm(field.label(), java.util.List.of(new com.openggf.editor.project.EditorProjectMenu.Field(
                "value", field.label(), (String)field.value(expected.authoredProperties()), com.openggf.game.MenuTextEditor.Mode.TEXT, field.max())),
                UiMessages.text("editor.level_editor_controller.apply_property_19r8pk7"), values -> {
                    if (selectedObjectSpawn != expected) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.selected_object_changed_15fsteg"));
                    setSelectedGizmoProperty(field.key(), values.get("value"));
                });
    }
    public RingSpawn selectedRingSpawn() {return selectedRingSpawn;}
    public void editSelectedSpawnProperties(int subtype,int flags,boolean respawn) {
        refreshCreationSelection();
        finishPendingEdits();
        if(selectedObjectSpawn==null) {setStatus(UiMessages.text("editor.level_editor_controller.pick_an_object_before_changing_its_properties_1tnztd6"));return;}
        editSelectedObjects(spawn -> requireSpawnFactory().withProperties(spawn,subtype,flags,respawn));
    }
    private void editSelectedObjects(java.util.function.UnaryOperator<ObjectSpawn> edit) {
        apply(placementOperations().edit(placementSelection, edit));
        setStatus(UiMessages.text("editor.level_editor_controller.updated_selected_object_brush_preserved_5idf0u"));
    }
    public void adjustSelectedSpawnSubtype(int delta) {
        finishPendingEdits();
        if(selectedObjectSpawn==null) {setStatus(UiMessages.text("editor.level_editor_controller.pick_an_object_before_changing_its_subtype_15cts4j"));return;}
        editSelectedObjects(spawn -> requireSpawnFactory().withProperties(spawn,(spawn.subtype()+delta)&255,spawn.renderFlags(),spawn.respawnTracked()));
    }
    /** One object turns on the spot; several mirror as a layout, so an arrangement keeps its shape. */
    public void toggleSelectedSpawnFlag(int mask) {
        finishPendingEdits();
        if(placementSelection.objects().isEmpty() && placementSelection.size()<2) {setStatus(UiMessages.text("editor.level_editor_controller.pick_an_object_before_changing_flags_gp9joo"));return;}
        if(placementSelection.size()==1)
            editSelectedObjects(spawn -> requireSpawnFactory().withProperties(spawn,spawn.subtype(),spawn.renderFlags()^mask,spawn.respawnTracked()));
        else {
            apply(placementOperations().flip(placementSelection, mask==1));
            setStatus(UiMessages.text("editor.canvas.status.flipped", Map.of("count", placementSelection.size())));
        }
    }
    /** A mixed selection first agrees on being remembered, then toggles together. */
    public void toggleSelectedSpawnRespawn() {
        finishPendingEdits();
        if(placementSelection.objects().isEmpty()) {setStatus(UiMessages.text("editor.level_editor_controller.pick_an_object_before_changing_respawn_tracking_1henm3y"));return;}
        boolean tracked=!placementOperations().objects(placementSelection).stream().allMatch(ObjectSpawn::respawnTracked);
        editSelectedObjects(spawn -> requireSpawnFactory().withProperties(spawn,spawn.subtype(),spawn.renderFlags(),tracked));
    }
    public String brushSummary() {
        if(spawnEditMode==EditorSpawnEditMode.RINGS)return UiMessages.text("editor.level_editor_controller.rings_1b0ieb");
        if(spawnEditMode==EditorSpawnEditMode.OBJECTS&&objectPalette!=null)
            return UiMessages.text("editor.controller.object_brush", Map.of("subtype", "%02X".formatted(objectPalette.selectedSubtype()), "flags", objectPalette.renderFlags(), "respawn", objectPalette.respawnTracked()?"1":"0", "name", objectPalette.selectedLabel()));
        return (chunkBrushRaw == null ? (selectedPatternRaw == null ? UiMessages.text("editor.level_editor_controller.terrain_brush_b_c_p_1azpq22", Map.of("value0", String.valueOf(blockBrushIndex), "value1", String.valueOf(("-")), "value2", String.valueOf(("-")))) : UiMessages.text("editor.level_editor_controller.terrain_brush_b_c_p_1azpq22", Map.of("value0", String.valueOf(blockBrushIndex), "value1", String.valueOf(("-")), "value2", String.valueOf(("%04X".formatted(selectedPatternRaw)))))) : (selectedPatternRaw == null ? UiMessages.text("editor.level_editor_controller.terrain_brush_b_c_p_1azpq22", Map.of("value0", String.valueOf(blockBrushIndex), "value1", String.valueOf((chunkBrushRaw & 1023)), "value2", String.valueOf(("-")))) : UiMessages.text("editor.level_editor_controller.terrain_brush_b_c_p_1azpq22", Map.of("value0", String.valueOf(blockBrushIndex), "value1", String.valueOf((chunkBrushRaw & 1023)), "value2", String.valueOf(("%04X".formatted(selectedPatternRaw)))))));
    }
    public String selectionSummary() {
        if(selectedObjectSpawn!=null)return UiMessages.text("editor.level_editor_controller.selected_1cmmhfw", Map.of("value0", String.valueOf(selectedObjectSpawn.layoutIndex()), "value1", String.valueOf(selectedObjectSpawn.x()), "value2", String.valueOf(selectedObjectSpawn.y()), "value3", String.valueOf(" :%02X F%d R%s".formatted(selectedObjectSpawn.subtype(), selectedObjectSpawn.renderFlags(), selectedObjectSpawn.respawnTracked() ? "1" : "0"))));
        if(selectedRingSpawn!=null)return UiMessages.text("editor.level_editor_controller.ring_1pjub4x", Map.of("value0", String.valueOf(selectedRingSpawn.placementId()), "value1", String.valueOf(selectedRingSpawn.x()), "value2", String.valueOf(selectedRingSpawn.y())));
        if (spawnEditMode == EditorSpawnEditMode.RINGS) return UiMessages.text("editor.level_editor_controller.click_to_place_a_ring_right_click_to_select_one_on7ymv");
        if (spawnEditMode == EditorSpawnEditMode.OBJECTS) return UiMessages.text("editor.level_editor_controller.right_click_a_placement_to_inspect_it_1ibvzzp");
        if (selection.selectedBlock() == null) return UiMessages.text("editor.level_editor_controller.choose_a_block_from_the_library_l9jw2l");
        return (selection.selectedChunk() == null ? String.valueOf((UiMessages.text("editor.level_editor_controller.block_1928zw8", Map.of("value0", String.valueOf(selection.selectedBlock()), "value1", String.valueOf(("")))))) : String.valueOf((UiMessages.text("editor.level_editor_controller.block_chunk_1w7yvxs", Map.of("value0", String.valueOf(selection.selectedBlock()), "value1", String.valueOf(selection.selectedChunk()))))));
    }

    private EditorSpawnFactory requireSpawnFactory() {
        if (spawnFactory == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.spawn_editing_is_not_configured_1u6wpck"));
        return spawnFactory;
    }

    private void requireSpawnMode(EditorSpawnEditMode expected) {
        if (spawnEditMode != expected) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.editor_is_not_in_mode_wwwwl", Map.of("value0", String.valueOf(expected))));
    }

    private com.openggf.editor.selection.EditorRegionOperations regionOperations() {
        return new com.openggf.editor.selection.EditorRegionOperations(requireLevel(), requireSpawnFactory(),
                new com.openggf.editor.selection.EditorRegionOperations.Kept(keptBlocks(), keptChunks()), reach);
    }
    private int cellX() { return worldCursor.x() / requireLevel().getBlockPixelSize(); }
    private int cellY() { return worldCursor.y() / requireLevel().getBlockPixelSize(); }
    public com.openggf.editor.selection.CellRectangle regionSelection() { return regionSelection; }
    public com.openggf.level.Level clipboardLibrary() {
        if (pasteSource == null) return null;
        var library = pasteSource.library();
        // Palette ownership is level-wide; a terrain clipboard shares current colors.
        for (int line = 0; line < level.getPaletteCount(); line++) for (int color = 0; color < 16; color++) {
            var rgb = level.getPalette(line).getColor(color);
            library.getPalette(line).setColor(color, new com.openggf.level.Palette.Color(rgb.r, rgb.g, rgb.b));
        }
        return library;
    }
    public boolean isSelectingRegion() { return selectingRegion; }
    public boolean isPastePreviewActive() { return pastePreview; }
    public void beginRegionAtCursor() {
        finishPendingEdits();
        if (depth != EditorHierarchyDepth.WORLD) { setStatus(UiMessages.text("editor.level_editor_controller.select_regions_in_world_view_1cfqyvd")); return; }
        pastePreview = false; selectingRegion = true; regionAnchorX = cellX(); regionAnchorY = cellY();
        extendRegionToCursor(); setStatus(UiMessages.text("editor.level_editor_controller.move_to_the_opposite_corner_then_finish_selection_5otalh"));
    }
    public void extendRegionToCursor() {
        if (selectingRegion) regionSelection = com.openggf.editor.selection.CellRectangle.between(regionAnchorX, regionAnchorY, cellX(), cellY());
    }
    public void finishRegionSelection() {
        extendRegionToCursor(); selectingRegion = false;
        if (regionSelection != null) setStatus(UiMessages.text("editor.level_editor_controller.region_x_cells_selected_o0q3pr", Map.of("value0", String.valueOf(regionSelection.width()), "value1", String.valueOf(regionSelection.height()))));
    }
    public void toggleRegionCorner() { if (selectingRegion) finishRegionSelection(); else beginRegionAtCursor(); }
    public void clearRegionSelection() { finishPendingEdits(); selectingRegion = false; regionSelection = null; pastePreview = false; placingStamp = null; selectPlacements(PlacementSelection.EMPTY); }
    /** Whether copy, cut and duplicate mean the selected placements rather than a terrain region. */
    private boolean copiesPlacements() { return regionSelection == null && !selectingRegion && !placementSelection.isEmpty(); }
    private com.openggf.editor.selection.CellRectangle requireRegion() {
        finishRegionSelection();
        if (regionSelection == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.select_two_region_corners_first_f6_5nied3"));
        return regionSelection;
    }
    private void retainClipboard(com.openggf.editor.selection.EditorRegionOperations.Clipboard copied) {
        clipboard = copied; placementClipboard = null;
        clipboardBlocks.clear(); clipboardChunks.clear(); clipboardBlocks.addAll(copied.blocks());
        for (int index : clipboardBlocks) {
            Block block = requireLevel().getBlock(index);
            for (int y = 0; y < block.getGridSide(); y++) for (int x = 0; x < block.getGridSide(); x++)
                clipboardChunks.add(block.getChunkDesc(x, y).getChunkIndex());
        }
    }
    public void copyRegion() {
        finishPendingEdits();
        if (copiesPlacements()) {
            placementClipboard = placementOperations().copy(placementSelection);
            setStatus(UiMessages.text("editor.canvas.status.clipboard", Map.of("count", placementSelection.size())));
            return;
        } retainClipboard(regionOperations().copy(activeLayer, requireRegion()));
        setStatus(UiMessages.text("editor.level_editor_controller.region_copied_paste_opens_a_movable_preview_1xtc4f2"));
    }
    public void cutRegion() {
        finishPendingEdits();
        if (copiesPlacements()) {
            placementClipboard = placementOperations().copy(placementSelection);
            int count = placementSelection.size();
            apply(placementOperations().delete(placementSelection));
            setStatus(UiMessages.text("editor.canvas.status.clipboard", Map.of("count", count)));
            return;
        } var cut = regionOperations().cut(activeLayer, requireRegion());
        executeCommand(cut.command()); retainClipboard(cut.clipboard()); reconcileSpawnSelection(); setStatus(UiMessages.text("editor.level_editor_controller.region_cut_u5h2"));
    }
    public void deleteRegion() {
        executeCommand(regionOperations().delete(activeLayer, requireRegion())); reconcileSpawnSelection(); setStatus(UiMessages.text("editor.level_editor_controller.region_deleted_15uiu4t"));
    }
    public void beginPastePreview() {
        finishPendingEdits();
        if (placementClipboard != null) {
            placingStamp = null;
            startPaste(placementClipboard);
            return;
        }
        if (clipboard == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.copy_or_cut_a_region_first_i3xtw3"));
        if (depth != EditorHierarchyDepth.WORLD) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.paste_regions_in_world_view_v98rvk"));
        groundBrush.drop();
        placingStamp = null; pasteSource = clipboard;
        selectingRegion = false; pastePreview = true; setStatus(UiMessages.text("editor.level_editor_controller.paste_preview_move_enter_south_to_place_escape_east_can_hb88zi"));
    }
    private void startPaste(EditorPlacementOperations.Clip clip) {
        if (depth != EditorHierarchyDepth.WORLD) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.paste_regions_in_world_view_v98rvk"));
        EditorSpawnEditMode mode = clip.objects().size() == clip.groups().size() ? EditorSpawnEditMode.RINGS : EditorSpawnEditMode.OBJECTS;
        if (!isSpawnEditing() || spawnEditMode == EditorSpawnEditMode.RINGS && mode == EditorSpawnEditMode.OBJECTS) setSpawnEditMode(mode);
        regionSelection = null;
        canvas.paste(clip);
        setStatus(UiMessages.text("editor.canvas.status.paste_ready"));
    }
    /** Invalid previews are visibly rejected and never mutate the level. */
    public com.openggf.editor.selection.EditorRegionOperations.Preview pastePreview() {
        return pastePreview ? regionOperations().preview(pasteSource, activeLayer, cellX(), cellY()) : null;
    }
    public void commitPastePreview() {
        if (!pastePreview) return;
        Stamp stamp = placingStamp();
        int known = sprites().creations().size();
        // What it is made of may have been changed while it was in hand.
        if (stamp != null) pasteSource = Stamps.clipboard(stamp, requireLevel(), regionOperations());
        executeCommand(withDrawings(regionOperations().paste(pasteSource, activeLayer, cellX(), cellY())));
        reach.reveal(pasteSource.objects().size() > pasteSource.groups().size(), !pasteSource.rings().isEmpty());
        if (stamp != null) {
            // Placing a stamp settles other work first, which puts this preview away; the next one follows at once.
            pastePreview = true; placingStamp = stamp;
            tellPlaced(stamp, known);
            return;
        }
        pastePreview = false; setStatus(UiMessages.text("editor.level_editor_controller.region_pasted_1noa7y5"));
    }
    public void cancelPastePreview() { pastePreview = false; placingStamp = null; setStatus(UiMessages.text("editor.level_editor_controller.paste_cancelled_1chrv8k")); }
    public void fillRegion() {
        if (blockBrushIndex == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.choose_a_block_brush_first_tgr2kv"));
        executeCommand(regionOperations().rectangleFill(activeLayer, requireRegion(), blockBrushIndex)); setStatus(UiMessages.text("editor.level_editor_controller.region_filled_1j23pwu"));
    }
    public void floodFillAtCursor() {
        if (blockBrushIndex == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.choose_a_block_brush_first_tgr2kv"));
        executeCommand(regionOperations().floodFill(activeLayer, cellX(), cellY(), blockBrushIndex)); setStatus(UiMessages.text("editor.level_editor_controller.connected_cells_filled_niggdk"));
    }

    public void placeBlock(int layer, int x, int y, int blockIndex) {
        finishPendingEdits();
        MutableLevel attachedLevel = requireLevel();
        if(blockIndex<0||blockIndex>=Math.min(256,attachedLevel.getBlockCount()))
            throw new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.block_is_outside_the_map_s_8_bit_library_10duyjb"));
        int before = Byte.toUnsignedInt(attachedLevel.getMap().getValue(layer, x, y));
        if (before == blockIndex) {setStatus(UiMessages.text("editor.level_editor_controller.cell_already_uses_this_block_1ls1kah"));return;}
        history.execute(new PlaceBlockCommand(attachedLevel, layer, x, y, before, blockIndex));
        MenuFeedback.emit(MenuFeedback.Cue.PLACE);
        editGeneration++;
        if (projects != null) projects.tour().recordTerrainPainted();
        if (blockIndex != 0) shelf.usedBlock(blockIndex);
    }

    public void executeCommand(EditorCommand command) {
        finishPendingEdits();
        history.execute(command);
        editGeneration++;
        if (projects != null) {
            if (command instanceof PlaceBlockCommand || command instanceof com.openggf.editor.commands.StrokeCommand) {
                MenuFeedback.emit(MenuFeedback.Cue.PLACE);
                projects.tour().recordTerrainPainted();
            } else if (command instanceof PlaceObjectSpawnCommand) {
                projects.tour().recordObjectPlaced();
            }
        }
        if (command instanceof com.openggf.editor.commands.StrokeCommand && blockBrushIndex != null) shelf.usedBlock(blockBrushIndex);
        refreshSelectionFromActiveTarget();
    }

    /** This level as the ground page changes it: with this editor's undo history, around what its clipboard and stamps hold. */
    public com.openggf.editor.ground.GroundSession.Editor ground() {
        return new com.openggf.editor.ground.GroundSession.Editor() {
            @Override public void execute(EditorCommand command) { executeCommand(command); }
            @Override public void undo() { LevelEditorController.this.undo(); }
            @Override public void redo() { LevelEditorController.this.redo(); }
            @Override public java.util.Set<Integer> heldBlocks() { return java.util.Set.copyOf(clipboardBlocks); }
            @Override public java.util.Set<Integer> keptBlocks() { return LevelEditorController.this.keptBlocks(); }
            /** Stamps too: only a change made everywhere may alter what they were saved from. */
            @Override public java.util.Set<Integer> heldChunks() {
                return chunksInHand();
            }
            @Override public boolean usable(int line, int color) { return palettePaintable.test(line, color); }
        };
    }

    /** Blocks that stand nowhere yet but that the library or the brush names: their slots are not free. */
    private java.util.Set<Integer> keptBlocks() {
        var kept = new java.util.HashSet<>(shelf.contents().favouriteBlocks());
        kept.addAll(shelf.contents().recentBlocks());
        if (blockBrushIndex != null) kept.add(blockBrushIndex);
        return kept;
    }

    /** Blocks and chunks that something besides the level still shows, so nothing else may take their place. */
    public java.util.Set<Integer> blocksInHand() {
        var held = keptBlocks();
        held.addAll(clipboardBlocks);
        return held;
    }
    public java.util.Set<Integer> chunksInHand() {
        var held = stampChunks();
        held.addAll(clipboardChunks);
        held.addAll(keptChunks());
        return held;
    }

    /** What stamps were saved from: they are placed with it while it still looks the same. */
    private java.util.Set<Integer> stampChunks() {
        var held = new java.util.HashSet<Integer>();
        shelf.contents().stamps().forEach(stamp -> held.addAll(stamp.chunkStates().keySet()));
        return held;
    }

    /** The chunk in hand. Favourite blocks need no entry: a block keeps its own chunks in use. */
    private java.util.Set<Integer> keptChunks() {
        return chunkBrushRaw == null ? java.util.Set.of() : java.util.Set.of(chunkBrushRaw & CHUNK_INDEX_MASK);
    }

    public MutableLevel currentLevel() {
        return level;
    }

    public EditorSaveManager.ApplyResult persistenceStatus() {
        return persistenceStatus;
    }

    public void setPersistenceStatus(EditorSaveManager.ApplyResult persistenceStatus) {
        this.persistenceStatus = Objects.requireNonNull(persistenceStatus, "persistenceStatus");
    }

    public FullLevelExporter.ExportResult exportLevel(FullLevelExporter exporter,
                                                       FullLevelExporter.ExportRequest request)
            throws java.io.IOException {
        finishPendingEdits();
        if (level == null) throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.no_mutable_level_is_attached_pxzgw5"));
        FullLevelExporter.ExportResult result = exporter.export(level, request);
        lastExportDirectory = result.directory();
        return result;
    }

    public java.nio.file.Path lastExportDirectory() { return lastExportDirectory; }

    public boolean isCollisionOverlayEnabled() {
        return collisionOverlayEnabled;
    }

    public void toggleCollisionOverlay() {
        collisionOverlayEnabled = !collisionOverlayEnabled;
    }

    public EditorCollisionPath collisionPath() {
        return collisionPath;
    }

    public void toggleCollisionPath() {
        collisionPath = collisionPath.other();
    }

    public void cycleSelectedCellCollisionMode() {
        finishPendingEdits();
        if (depth != EditorHierarchyDepth.BLOCK) { setStatus(UiMessages.text("editor.level_editor_controller.enter_a_block_to_edit_cell_collision_1hhprhb")); return; }
        int shift=collisionPath==EditorCollisionPath.PRIMARY?12:14;
        editLocalComposition(raw -> (raw & ~(3<<shift)) | (((((raw>>>shift)&3)+1)&3)<<shift),null);
    }

    public void setSelectedChunkSolidTileIndex(int newIndex) {
        finishPendingEdits();
        if(level==null||!isCollisionIndexEditingDepth()) { setStatus(UiMessages.text("editor.level_editor_controller.enter_a_block_or_chunk_to_edit_collision_shape_n0818"));return; }
        if(newIndex<0||newIndex>=level.getSolidTileCount())throw new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.collision_shape_is_outside_the_library_b73r9k"));
        int stateIndex=Chunk.PATTERNS_PER_CHUNK+(collisionPath==EditorCollisionPath.PRIMARY?0:1);
        editLocalComposition(null,state -> state[stateIndex]=newIndex);
    }

    /** Changes only the world placement being edited, preserving shared library definitions. */
    private void editLocalComposition(java.util.function.IntUnaryOperator descriptorEdit,
                                      java.util.function.Consumer<int[]> chunkEdit) {
        MutableLevel attached = requireLevel();
        WorldMapPosition position = resolveWorldMapPosition(attached);
        if (position == null || depth == EditorHierarchyDepth.WORLD) {
            setStatus(UiMessages.text("editor.level_editor_controller.no_composition_target_selected_1gvo8id"));
            return;
        }
        int source = Byte.toUnsignedInt(attached.getMap().getValue(activeLayer, position.mapX(), position.mapY()));
        if (!Objects.equals(selection.selectedBlock(), source)) {
            setStatus(UiMessages.text("editor.level_editor_controller.pick_the_block_at_the_world_cursor_before_editing_i9wql4"));
            return;
        }
        Block sourceBlock = attached.getBlock(source);
        int[] blockState = sourceBlock.saveState().clone();
        int cell = selectedBlockCellY * sourceBlock.getGridSide() + selectedBlockCellX;
        if (cell < 0 || cell >= blockState.length) {
            setStatus(UiMessages.text("editor.level_editor_controller.no_block_cell_selected_17k1on"));
            return;
        }
        if (descriptorEdit != null) blockState[cell] = descriptorEdit.applyAsInt(blockState[cell]);
        int sourceChunk = blockState[cell] & CHUNK_INDEX_MASK;
        int[] chunkState = null;
        if (chunkEdit != null) {
            if (depth == EditorHierarchyDepth.CHUNK && !Objects.equals(selection.selectedChunk(), sourceChunk)) {
                setStatus(UiMessages.text("editor.level_editor_controller.pick_the_chunk_at_the_world_target_before_editing_1f4v4t9"));
                return;
            }
            if (!isValidChunkIndex(attached, sourceChunk)) {
                setStatus(UiMessages.text("editor.level_editor_controller.cell_references_a_missing_chunk_68bjwa"));
                return;
            }
            chunkState = attached.getChunk(sourceChunk).saveState().clone();
            chunkEdit.accept(chunkState);
        }
        if (java.util.Arrays.equals(sourceBlock.saveState(), blockState)
                && (chunkState == null || java.util.Arrays.equals(attached.getChunk(sourceChunk).saveState(), chunkState))) {
            setStatus(UiMessages.text("editor.level_editor_controller.cell_already_matches_no_editing_space_consumed_f91gqf"));
            return;
        }
        int blockTarget = ownedBlocks.contains(source) && countBlockPlacements(source) == 1
                ? source : findUnreferencedBlockSlot(attached, source);
        if (blockTarget < 0) {
            setStatus(UiMessages.text("editor.level_editor_controller.no_free_block_slots_create_a_project_with_reserved_edit_t1ils8"));
            return;
        }
        int chunkTarget = -1;
        if (chunkState != null) {
            chunkTarget = blockTarget == source && ownedChunks.contains(sourceChunk) && countChunkReferences(sourceChunk) == 1
                    ? sourceChunk : findUnreferencedChunkSlot(attached, sourceChunk);
            if (chunkTarget < 0) {
                setStatus(UiMessages.text("editor.level_editor_controller.no_free_chunk_slots_create_a_project_with_reserved_edit_18jrdt4"));
                return;
            }
            blockState[cell] = replaceChunkIndex(blockState[cell], chunkTarget);
        }
        executeCommand(new com.openggf.editor.commands.LocalCompositionCommand(attached, activeLayer,
                position.mapX(), position.mapY(), blockTarget, blockState, chunkTarget, chunkState));
        ownedBlocks.add(blockTarget);
        if (chunkTarget >= 0) ownedChunks.add(chunkTarget);
        setStatus(UiMessages.text("editor.level_editor_controller.edited_this_placement_other_placements_preserved_7rx1at"));
    }
    private int countBlockPlacements(int index) {
        int count=clipboardBlocks.contains(index)?1:0;var map=level.getMap();
        for(int layer=0;layer<map.getLayerCount();layer++)for(int y=0;y<map.getHeight();y++)for(int x=0;x<map.getWidth();x++)
            if(Byte.toUnsignedInt(map.getValue(layer,x,y))==index)count++;
        return count;
    }
    private int countChunkReferences(int index) {
        int count=clipboardChunks.contains(index)?1:0;
        for(int b=0;b<level.getBlockCount();b++) {
            Block block=level.getBlock(b);
            for(int y=0;y<block.getGridSide();y++)for(int x=0;x<block.getGridSide();x++)
                if(block.getChunkDesc(x,y).getChunkIndex()==index)count++;
        }
        return count;
    }

    public void adjustSelectedChunkSolidTileIndex(int delta) {
        finishPendingEdits();
        MutableLevel attachedLevel = level;
        if (attachedLevel == null || !isCollisionIndexEditingDepth()) {
            return;
        }
        // The chunk brush can differ from the cell being edited in the block canvas.
        Chunk chunk = selectedBlockCellPreview();
        if (chunk == null) return;
        int current = collisionPath == EditorCollisionPath.PRIMARY
                ? chunk.getSolidTileIndex() : chunk.getSolidTileAltIndex();
        int maxIndex = Math.max(0, attachedLevel.getSolidTileCount() - 1);
        int changed=clamp(current+delta,0,maxIndex);
        if(current==changed)return;
        setSelectedChunkSolidTileIndex(changed);
    }

    private boolean isCollisionIndexEditingDepth() {
        return depth == EditorHierarchyDepth.BLOCK || depth == EditorHierarchyDepth.CHUNK;
    }

    public void undo() {
        finishPendingEdits();
        if (history.undo()) {
            MenuFeedback.emit(MenuFeedback.Cue.UNDO);
            restorePlacedSprites();
            refreshSelectionFromActiveTarget();
            reconcileSpawnSelection();
        }
    }

    public void redo() {
        finishPendingEdits();
        if (history.redo()) {
            MenuFeedback.emit(MenuFeedback.Cue.UNDO);
            restorePlacedSprites();
            refreshSelectionFromActiveTarget();
            reconcileSpawnSelection();
        }
    }

    /** Undo can bring back a custom sprite that was since deleted in the studio; its picture comes back too. */
    private void restorePlacedSprites() {
        var document = projects == null ? null : projects.document();
        if (document != null && document.level() == level) document.setCreations(document.creations());
    }

    private void reconcileSpawnSelection() {
        selectPlacements(placementSelection);
    }

    public int activeLayer() {
        return activeLayer;
    }

    public void toggleActiveLayer() {
        finishPendingEdits();
        MutableLevel attachedLevel = requireLevel();
        int layerCount = attachedLevel.getMap().getLayerCount();
        if (layerCount < 2) {
            activeLayer = 0;
            return;
        }
        groundBrush.drop();
        activeLayer = activeLayer == 0 ? 1 : 0;
        refreshSelectionFromActiveTarget();
    }

    /** Changes with every edit, undo and redo. */
    public int historyRevision() { return history.revision(); }

    public boolean hasUndoHistory() {
        return history.hasUndoEntries();
    }

    public boolean hasRedoHistory() {
        return history.hasRedoEntries();
    }

    public void selectBlock(int blockIndex) {
        requireNonNegative(blockIndex, "blockIndex");
        groundBrush.drop();
        selection = new EditorSelectionState(blockIndex, null);
        blockBrushIndex = blockIndex;
        selectedChunkDescriptorRaw = null;
        if (depth == EditorHierarchyDepth.CHUNK) {
            depth = EditorHierarchyDepth.BLOCK;
            focusRegion = EditorFocusRegion.BLOCK_PANE;
        }
    }

    public void selectChunk(int chunkIndex) {
        requireNonNegative(chunkIndex, "chunkIndex");
        if (selection.selectedBlock() == null) {
            throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.cannot_select_a_chunk_without_a_selected_block_11d3jo8"));
        }
        selection = new EditorSelectionState(selection.selectedBlock(), chunkIndex);
        selectedChunkDescriptorRaw = unflaggedChunkDescriptorRaw(chunkIndex);
        chunkBrushRaw = selectedChunkDescriptorRaw;
    }

    public Block selectedBlockPreview() {
        Integer selectedBlock = selection.selectedBlock();
        if (selectedBlock == null) {
            return null;
        }
        MutableLevel attachedLevel = requireLevel();
        if (selectedBlock < 0 || selectedBlock >= attachedLevel.getBlockCount()) {
            return null;
        }
        return attachedLevel.getBlock(selectedBlock);
    }

    public Chunk selectedBlockCellPreview() {
        Block block = selectedBlockPreview();
        if (block == null) {
            return null;
        }
        if (selectedBlockCellX < 0 || selectedBlockCellX >= block.getGridSide()
                || selectedBlockCellY < 0 || selectedBlockCellY >= block.getGridSide()) {
            return null;
        }
        int chunkIndex = block.getChunkDesc(selectedBlockCellX, selectedBlockCellY).getChunkIndex();
        MutableLevel attachedLevel = requireLevel();
        if (chunkIndex < 0 || chunkIndex >= attachedLevel.getChunkCount()) {
            return null;
        }
        return attachedLevel.getChunk(chunkIndex);
    }

    public ChunkDesc selectedBlockChunkDescriptor(int x,int y) {
        Block block=selectedBlockPreview();
        return block==null?new ChunkDesc():new ChunkDesc(block.getChunkDesc(x,y).get());
    }

    public Chunk selectedBlockChunkPreview(int blockCellX, int blockCellY) {
        Block block = selectedBlockPreview();
        if (block == null) {
            return null;
        }
        if (blockCellX < 0 || blockCellY < 0
                || blockCellX >= block.getGridSide()
                || blockCellY >= block.getGridSide()) {
            return null;
        }
        int chunkIndex = block.getChunkDesc(blockCellX, blockCellY).getChunkIndex();
        MutableLevel attachedLevel = requireLevel();
        if (chunkIndex < 0 || chunkIndex >= attachedLevel.getChunkCount()) {
            return null;
        }
        return attachedLevel.getChunk(chunkIndex);
    }

    public Chunk selectedChunkPreview() {
        Integer selectedChunk = selection.selectedChunk();
        if (selectedChunk == null) {
            return null;
        }
        MutableLevel attachedLevel = requireLevel();
        if (selectedChunk < 0 || selectedChunk >= attachedLevel.getChunkCount()) {
            return null;
        }
        return attachedLevel.getChunk(selectedChunk);
    }

    public void descend() {
        finishPendingEdits();
        if (isSpawnEditing()) {setStatus(UiMessages.text("editor.level_editor_controller.switch_to_terrain_mode_to_edit_composition_mvxj6o"));return;}
        if (depth == EditorHierarchyDepth.WORLD && selection.selectedBlock() != null) {
            groundBrush.drop();
            if(level!=null) {
                WorldMapPosition p=resolveWorldMapPosition(level);
                int target=Byte.toUnsignedInt(level.getMap().getValue(activeLayer,p.mapX(),p.mapY()));
                selection=new EditorSelectionState(target,selection.selectedChunk());
            }
            depth = EditorHierarchyDepth.BLOCK;
            focusRegion = EditorFocusRegion.BLOCK_PANE;
        } else if (depth == EditorHierarchyDepth.BLOCK && selection.selectedChunk() != null) {
            if(level!=null) {
                ChunkDesc target=selectedBlockChunkDescriptor(selectedBlockCellX,selectedBlockCellY);
                selection=new EditorSelectionState(selection.selectedBlock(),target.getChunkIndex());
                selectedChunkDescriptorRaw=target.get();
            }
            depth = EditorHierarchyDepth.CHUNK;
            focusRegion = EditorFocusRegion.CHUNK_PANE;
        }
    }

    public void ascend() {
        finishPendingEdits();
        if (depth == EditorHierarchyDepth.CHUNK) {
            depth = EditorHierarchyDepth.BLOCK;
            focusRegion = EditorFocusRegion.BLOCK_PANE;
        } else if (depth == EditorHierarchyDepth.BLOCK) {
            depth = EditorHierarchyDepth.WORLD;
            focusRegion = EditorFocusRegion.WORLD_CANVAS;
            selection = new EditorSelectionState(blockBrushIndex,null);
        }
    }

    public EditorHierarchyDepth depth() {
        return depth;
    }

    public EditorFocusRegion focusRegion() {
        return focusRegion;
    }

    public void applyPrimaryAction() {
        if (isSpawnEditing()) {
            placeSpawnAtCursor();
            return;
        }
        if (depth == EditorHierarchyDepth.BLOCK) {
            applyBlockPrimaryAction();
            return;
        }
        if (depth == EditorHierarchyDepth.CHUNK) {
            applyChunkPrimaryAction();
            return;
        }
        applyWorldPrimaryAction();
    }

    private void applyWorldPrimaryAction() {
        if (groundBrush.active()) { groundBrush.dab(false); return; }
        if (focusRegion != EditorFocusRegion.WORLD_CANVAS) {
            return;
        }
        Integer selectedBlock = blockBrushIndex;
        if (selectedBlock == null) {
            setStatus(UiMessages.text("editor.level_editor_controller.choose_a_block_from_the_library_first_12zdjb5"));
            return;
        }
        MutableLevel attachedLevel = level;
        if (attachedLevel == null) {
            return;
        }
        WorldMapPosition mapPosition = resolveWorldMapPosition(attachedLevel);
        if (mapPosition == null) {
            return;
        }
        placeBlock(activeLayer, mapPosition.mapX(), mapPosition.mapY(), selectedBlock);
    }

    private void applyBlockPrimaryAction() {
        if(focusRegion!=EditorFocusRegion.BLOCK_PANE) {setStatus(UiMessages.text("editor.level_editor_controller.focus_the_block_canvas_to_apply_a_chunk_1y8wwj9"));return;}
        if(chunkBrushRaw==null) {setStatus(UiMessages.text("editor.level_editor_controller.choose_a_chunk_from_the_library_first_mj8e1t"));return;}
        int replacement=chunkBrushRaw;
        editLocalComposition(raw -> replacement,null);
    }

    private void applyChunkPrimaryAction() {
        if(focusRegion!=EditorFocusRegion.CHUNK_PANE) {setStatus(UiMessages.text("editor.level_editor_controller.focus_the_chunk_canvas_to_apply_a_pattern_ugxwag"));return;}
        if(selectedPatternRaw==null) {setStatus(UiMessages.text("editor.level_editor_controller.choose_a_pattern_from_the_library_first_ts0o0u"));return;}
        int replacement=selectedPatternRaw;
        int cell=selectedChunkCellY*2+selectedChunkCellX;
        editLocalComposition(null,state -> state[cell]=replacement);
    }

    public void eraseSelection() {
        finishPendingEdits();
        if (isSpawnEditing()) {deleteSpawnAtCursor();return;}
        if (groundBrush.active()) { groundBrush.dab(true); return; }
        MutableLevel attached = requireLevel();
        // Imported libraries may have art at index zero. Select actual transparent
        // data and no collision instead of assuming a particular numeric slot.
        boolean[] transparentPatterns = new boolean[Math.min(0x800, attached.getPatternCount())];
        for (int i = 0; i < transparentPatterns.length; i++) {
            transparentPatterns[i] = true;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++)
                if (attached.getPattern(i).getPixel(x, y) != 0) transparentPatterns[i] = false;
        }
        boolean[] transparentChunks = new boolean[Math.min(1024, attached.getChunkCount())];
        for (int i = 0; i < transparentChunks.length; i++) {
            transparentChunks[i] = true;
            for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
                int pattern = attached.getChunk(i).getPatternDesc(x, y).getPatternIndex();
                if (pattern >= transparentPatterns.length || !transparentPatterns[pattern]) transparentChunks[i] = false;
            }
        }
        int empty = -1;
        if (depth == EditorHierarchyDepth.WORLD) {
            for (int i = 0; i < Math.min(256, attached.getBlockCount()) && empty < 0; i++) {
                Block block = attached.getBlock(i);
                boolean blank = true;
                for (int y = 0; y < block.getGridSide(); y++) for (int x = 0; x < block.getGridSide(); x++) {
                    ChunkDesc descriptor = block.getChunkDesc(x, y);
                    int chunk = descriptor.getChunkIndex();
                    if ((descriptor.get() & 0xF000) != 0 || chunk >= transparentChunks.length || !transparentChunks[chunk]) blank = false;
                }
                if (blank) empty = i;
            }
            if (empty < 0) {setStatus(UiMessages.text("editor.level_editor_controller.no_empty_block_in_this_library_create_a_project_with_em_awebd5"));return;}
            WorldMapPosition position = resolveWorldMapPosition(attached);
            placeBlock(activeLayer, position.mapX(), position.mapY(), empty);
        } else if (depth == EditorHierarchyDepth.BLOCK) {
            for (int i = 0; i < transparentChunks.length && empty < 0; i++)
                if (transparentChunks[i] && attached.getChunk(i).getSolidTileIndex() == 0
                        && attached.getChunk(i).getSolidTileAltIndex() == 0) empty = i;
            if (empty < 0) {setStatus(UiMessages.text("editor.level_editor_controller.no_empty_chunk_in_this_library_create_a_project_with_em_1c5y5ux"));return;}
            int replacement = empty;
            editLocalComposition(raw -> replacement, null);
        } else {
            for (int i = 0; i < transparentPatterns.length && empty < 0; i++) if (transparentPatterns[i]) empty = i;
            if (empty < 0) {setStatus(UiMessages.text("editor.level_editor_controller.no_transparent_pattern_in_this_library_create_a_project_1ffnc5d"));return;}
            int replacement = empty;
            int cell = selectedChunkCellY * 2 + selectedChunkCellX;
            editLocalComposition(null, state -> state[cell] = replacement);
        }
    }
    public void toggleDescriptorHFlip() { editDescriptorFlag(0); }
    public void toggleDescriptorVFlip() { editDescriptorFlag(1); }
    public void cyclePatternPalette() { editDescriptorFlag(2); }
    /** Gives the chosen pattern one of the four palette lines, as one thing to undo. */
    public void setPatternPalette(int line) {
        if (depth != EditorHierarchyDepth.CHUNK) { cyclePatternPalette(); return; }
        finishPendingEdits();
        int cell = selectedChunkCellY * 2 + selectedChunkCellX;
        editLocalComposition(null, state -> state[cell] = state[cell] & ~0x6000 | (line & 3) << 13);
    }
    public void togglePatternPriority() { editDescriptorFlag(3); }
    private void editDescriptorFlag(int property) {
        finishPendingEdits();
        if(depth==EditorHierarchyDepth.BLOCK&&property<2)
            editLocalComposition(raw -> raw ^ (property==0?0x400:0x800),null);
        else if(depth==EditorHierarchyDepth.CHUNK) {
            int cell=selectedChunkCellY*2+selectedChunkCellX;
            editLocalComposition(null,state -> state[cell]=switch(property) {
                case 0 -> state[cell]^0x800;case 1 -> state[cell]^0x1000;
                case 2 -> (state[cell]&~0x6000)|((((state[cell]>>>13)+1)&3)<<13);
                default -> state[cell]^0x8000;
            });
        } else setStatus(UiMessages.text("editor.level_editor_controller.enter_a_chunk_for_palette_priority_or_a_block_for_flips_17058vx"));
    }

    public void performEyedrop() {
        if (isSpawnEditing()) {
            eyedropSpawnAtCursor();
            return;
        }
        if (depth == EditorHierarchyDepth.CHUNK) {
            performChunkEyedrop();
            return;
        }
        if (depth == EditorHierarchyDepth.BLOCK) {
            performBlockEyedrop();
            return;
        }
        if (focusRegion != EditorFocusRegion.WORLD_CANVAS) {
            return;
        }
        MutableLevel attachedLevel = level;
        if (attachedLevel == null) {
            return;
        }
        WorldMapPosition mapPosition = resolveWorldMapPosition(attachedLevel);
        if (mapPosition == null) {
            return;
        }
        int blockIndex = Byte.toUnsignedInt(attachedLevel.getMap().getValue(activeLayer, mapPosition.mapX(), mapPosition.mapY()));
        selectBlock(blockIndex);
    }

    private void performBlockEyedrop() {
        if (focusRegion != EditorFocusRegion.BLOCK_PANE) {
            return;
        }
        Integer selectedBlock = selection.selectedBlock();
        MutableLevel attachedLevel = level;
        if (selectedBlock == null || attachedLevel == null || !isValidBlockIndex(attachedLevel, selectedBlock)) {
            return;
        }
        Block block = attachedLevel.getBlock(selectedBlock);
        if (!isBlockCellInBounds(block, selectedBlockCellX, selectedBlockCellY)) {
            return;
        }
        ChunkDesc chunkDesc = block.getChunkDesc(selectedBlockCellX, selectedBlockCellY);
        int chunkIndex = chunkDesc.getChunkIndex();
        if (isValidChunkIndex(attachedLevel, chunkIndex)) {
            selection = new EditorSelectionState(selectedBlock, chunkIndex);
            selectedChunkDescriptorRaw = chunkDesc.get();
            chunkBrushRaw = chunkDesc.get();
        }
    }

    private void performChunkEyedrop() {
        if (focusRegion != EditorFocusRegion.CHUNK_PANE) {
            return;
        }
        Integer selectedChunk = selection.selectedChunk();
        MutableLevel attachedLevel = level;
        if (selectedChunk == null || attachedLevel == null || !isValidChunkIndex(attachedLevel, selectedChunk)) {
            return;
        }
        Chunk chunk = attachedLevel.getChunk(selectedChunk);
        selectedPatternRaw = chunk.getPatternDesc(selectedChunkCellX, selectedChunkCellY).get();
    }

    public void setWorldCursor(EditorCursorState cursor) {
        Objects.requireNonNull(cursor, "cursor");
        this.worldCursor = clampWorldCursor(cursor.x(), cursor.y());
        pointerCursor = placingOnGrid = false;
        if (selectingRegion) extendRegionToCursor();
        if (projects != null) projects.tour().recordCursorPosition(worldCursor.x(), worldCursor.y());
        canvas.follow();
        cameraNavigationRequested = true;
    }

    public EditorCursorState worldCursor() {
        return worldCursor;
    }

    public int blockGridSide() {
        return blockGridSide;
    }

    public int chunkGridSide() {
        return 2;
    }

    public void moveWorldCursor(int dx, int dy) {
        worldCursor = clampWorldCursor(worldCursor.x() + dx, worldCursor.y() + dy);
        pointerCursor = placingOnGrid = false;
        if (selectingRegion) extendRegionToCursor();
        if (projects != null) projects.tour().recordCursorPosition(worldCursor.x(), worldCursor.y());
        canvas.follow();
        cameraNavigationRequested = true;
    }

    /** Discrete terrain/spawn navigation shared by keyboard arrows and the D-pad. */
    public void stepWorldCursor(int dx, int dy) {
        if (isSpawnEditing() || level == null) {
            setWorldCursor(new EditorCursorState(worldCursor.x() + dx * 8, worldCursor.y() + dy * 8));
        } else {
            boolean ground = groundBrush.active();
            int size = level.getBlockPixelSize(), across = ground ? groundBrush.stepX() : size, down = ground ? groundBrush.stepY() : size;
            int left = ground ? groundBrush.startX() : 0, top = ground ? groundBrush.startY() : 0;
            setWorldCursor(new EditorCursorState(
                    left + (Math.floorDiv(worldCursor.x() - left, across) + dx) * across + across / 2,
                    top + (Math.floorDiv(worldCursor.y() - top, down) + dy) * down + down / 2));
        }
    }

    public void moveActiveSelection(int dx, int dy) {
        int gridSide = activeGridSide();
        if (depth == EditorHierarchyDepth.WORLD) {
            moveWorldCursor(dx, dy);
            return;
        }
        if (depth == EditorHierarchyDepth.BLOCK) {
            selectedBlockCellX = clamp(selectedBlockCellX + dx, 0, gridSide - 1);
            selectedBlockCellY = clamp(selectedBlockCellY + dy, 0, gridSide - 1);
            return;
        }
        selectedChunkCellX = clamp(selectedChunkCellX + dx, 0, gridSide - 1);
        selectedChunkCellY = clamp(selectedChunkCellY + dy, 0, gridSide - 1);
    }

    public int selectedBlockCellX() {
        return selectedBlockCellX;
    }

    public int selectedBlockCellY() {
        return selectedBlockCellY;
    }

    public int selectedChunkCellX() {
        return selectedChunkCellX;
    }

    public int selectedChunkCellY() {
        return selectedChunkCellY;
    }

    public EditorSelectionState selection() {
        return selection;
    }

    public void selectPattern(int index) {
        if(level==null||index<0||index>=level.getPatternCount()||index>0x7FF)
            throw new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.pattern_is_outside_the_loaded_library_gmmh00"));
        selectedPatternRaw=(selectedPatternRaw==null?0:selectedPatternRaw&~0x7FF)|index;
    }
    public Integer selectedPatternRaw() { return selectedPatternRaw; }

    /** Chunk index of the block-composition brush, or null before one is chosen. */
    public Integer chunkBrushIndex() {
        return chunkBrushRaw == null ? null : chunkBrushRaw & CHUNK_INDEX_MASK;
    }

    public Integer selectedBlockIndex() {
        return blockBrushIndex;
    }

    public String breadcrumb() {
        if (depth == EditorHierarchyDepth.WORLD) {
            return UiMessages.text("editor.level_editor_controller.world_1dvecy");
        }
        if (depth == EditorHierarchyDepth.BLOCK) {
            return UiMessages.text("editor.level_editor_controller.world_block_du11ja", Map.of("value0", String.valueOf(selection.selectedBlock())));
        }
        return UiMessages.text("editor.level_editor_controller.world_block_chunk_1kkmqlt", Map.of("value0", String.valueOf(selection.selectedBlock()), "value1", String.valueOf(selection.selectedChunk())));
    }

    private static void requireNonNegative(int index, String name) {
        if (index < 0) {
            throw new IllegalArgumentException(UiMessages.text("editor.level_editor_controller.must_be_0_1a0p6he", Map.of("value0", String.valueOf(name))));
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private EditorCursorState clampWorldCursor(int x, int y) {
        if (level == null) {
            return new EditorCursorState(x, y);
        }
        if (canvasNavigation.getAsBoolean()) {
            int maxCanvasX = level.getMap().getWidth() * level.getBlockPixelSize() - 1;
            int maxCanvasY = level.getMap().getHeight() * level.getBlockPixelSize() - 1;
            return new EditorCursorState(clamp(x, 0, maxCanvasX), clamp(y, 0, maxCanvasY));
        }
        int minX = level.getMinX();
        int maxX = level.getMaxX();
        int minY = level.getMinY();
        int maxY = level.getMaxY();
        return new EditorCursorState(clamp(x, minX, maxX), clamp(y, minY, maxY));
    }

    private WorldMapPosition resolveWorldMapPosition(MutableLevel attachedLevel) {
        int blockPixelSize = attachedLevel.getBlockPixelSize();
        if (blockPixelSize <= 0) {
            return null;
        }
        int mapX = worldCursor.x();
        int mapY = worldCursor.y();
        int mapWidth = attachedLevel.getMap().getWidth();
        int mapHeight = attachedLevel.getMap().getHeight();
        if (mapWidth <= 0 || mapHeight <= 0) {
            return null;
        }
        mapX = clamp(mapX / blockPixelSize, 0, mapWidth - 1);
        mapY = clamp(mapY / blockPixelSize, 0, mapHeight - 1);
        return new WorldMapPosition(mapX, mapY);
    }

    private int activeGridSide() {
        if (depth == EditorHierarchyDepth.BLOCK) {
            return blockGridSide;
        }
        if (depth == EditorHierarchyDepth.CHUNK) {
            return chunkGridSide();
        }
        return 1;
    }

    private static boolean isBlockCellInBounds(Block block, int x, int y) {
        return x >= 0 && y >= 0 && x < block.getGridSide() && y < block.getGridSide();
    }

    private static boolean isValidBlockIndex(MutableLevel level, int blockIndex) {
        return blockIndex >= 0 && blockIndex < level.getBlockCount();
    }

    private static boolean isValidChunkIndex(MutableLevel level, int chunkIndex) {
        return chunkIndex >= 0 && chunkIndex < level.getChunkCount();
    }

    private static int unflaggedChunkDescriptorRaw(int chunkIndex) {
        return chunkIndex & CHUNK_INDEX_MASK;
    }

    private static int replaceChunkIndex(int descriptorRaw, int chunkIndex) {
        return (descriptorRaw & ~CHUNK_INDEX_MASK) | unflaggedChunkDescriptorRaw(chunkIndex);
    }

    private int findUnreferencedBlockSlot(MutableLevel level, int sourceBlockIndex) {
        var kept = keptBlocks();
        for (int blockIndex = 0; blockIndex < Math.min(256,level.getBlockCount()); blockIndex++) {
            if (blockIndex != sourceBlockIndex && !clipboardBlocks.contains(blockIndex) && !kept.contains(blockIndex) && !level.isBlockReferencedInMap(blockIndex)) {
                return blockIndex;
            }
        }
        return -1;
    }

    private int findUnreferencedChunkSlot(MutableLevel level, int sourceChunkIndex) {
        var kept = keptChunks();
        for (int chunkIndex = 0; chunkIndex < Math.min(1024,level.getChunkCount()); chunkIndex++) {
            if (chunkIndex != sourceChunkIndex && !clipboardChunks.contains(chunkIndex) && !kept.contains(chunkIndex) && !level.isChunkReferencedInBlocks(chunkIndex)) {
                return chunkIndex;
            }
        }
        return -1;
    }

    private void refreshSelectionFromActiveTarget() {
        if (depth == EditorHierarchyDepth.WORLD || level == null) {
            return;
        }
        WorldMapPosition mapPosition = resolveWorldMapPosition(level);
        if (mapPosition == null) {
            return;
        }
        int blockIndex = Byte.toUnsignedInt(level.getMap().getValue(activeLayer, mapPosition.mapX(), mapPosition.mapY()));
        if (!isValidBlockIndex(level, blockIndex)) {
            return;
        }
        Integer chunkIndex = null;
        Integer chunkDescriptorRaw = null;
        Block block = level.getBlock(blockIndex);
        if (isBlockCellInBounds(block, selectedBlockCellX, selectedBlockCellY)) {
            ChunkDesc activeChunkDesc = block.getChunkDesc(selectedBlockCellX, selectedBlockCellY);
            int activeChunkIndex = activeChunkDesc.getChunkIndex();
            if (isValidChunkIndex(level, activeChunkIndex)) {
                chunkIndex = activeChunkIndex;
                chunkDescriptorRaw = activeChunkDesc.get();

            }
        }
        selection = new EditorSelectionState(blockIndex, chunkIndex);
        selectedChunkDescriptorRaw = chunkDescriptorRaw;
    }

    private MutableLevel requireLevel() {
        if (level == null) {
            throw new IllegalStateException(UiMessages.text("editor.level_editor_controller.no_mutablelevel_is_attached_to_the_editor_controller_10qyxwk"));
        }
        return level;
    }

    private record WorldMapPosition(int mapX, int mapY) {
    }
}
