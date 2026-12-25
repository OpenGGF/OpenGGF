package com.openggf.editor;

import com.openggf.camera.Camera;
import com.openggf.control.InputHandler;
import com.openggf.control.InputActionMasks;
import com.openggf.control.MenuRepeat;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.commands.StrokeCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_C;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_E;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_L;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_O;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_P;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_S;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_BRACKET;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_BRACKET;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Y;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT;
public final class EditorInputHandler {
    /**
     * A host front end that sees each editor tick first, such as an {@link EditorWindowChrome}.
     * {@link #update} returns true when it owned the whole tick.
     */
    public interface FrontEnd {
        boolean update(InputHandler input);
        void finishPendingEdits();
        /** Shows the stamps to choose from; false when there is no page for them. */
        default boolean showStamps() { return false; }
        /** Shows the whole level at once; false when there is no page for it. */
        default boolean showOverview() { return false; }
        /** True when this front end already runs page-aware welcome/autosave ticks inside {@link #update}. */
        default boolean ownsWelcomeTick() { return false; }
        /** True while a brush or drawing stroke is active so autosave waits for release. */
        default boolean isStroking() { return false; }
    }

    private FrontEnd frontEnd;
    private EditorSounds sounds;
    private final MenuRepeat cursorRepeat = new MenuRepeat();
    private long inputFrame;
    private static final int DOUBLE_CLICK_FRAMES = 20;
    private int clickedObject = -1;
    private long clickedAt;
    private java.util.function.Consumer<Action> dispatchListener = action -> { };

    public enum Action {
        DESCEND,
        ASCEND,
        APPLY_PRIMARY_ACTION,
        PERFORM_EYEDROP,
        TOGGLE_LAYER,
        SAVE,
        EXPORT,
        UNDO,
        REDO,
        CYCLE_SPAWN_EDIT_MODE,
        NEXT_OBJECT,
        PREVIOUS_OBJECT,
        INCREMENT_SUBTYPE,
        DECREMENT_SUBTYPE,
        DELETE_SPAWN,
        MOVE_SELECTED_SPAWN_TO_CURSOR,
        TOGGLE_COLLISION_OVERLAY,
        TOGGLE_COLLISION_PATH,
        CYCLE_COLLISION_MODE,
        INCREMENT_SOLID_TILE_INDEX,
        DECREMENT_SOLID_TILE_INDEX,
        ERASE_SELECTION,
        TOGGLE_H_FLIP,
        TOGGLE_V_FLIP,
        CYCLE_PATTERN_PALETTE,
        TOGGLE_PATTERN_PRIORITY,
        INCREMENT_SELECTED_SUBTYPE,
        DECREMENT_SELECTED_SUBTYPE,
        TOGGLE_SELECTED_RESPAWN,
        TOGGLE_BRUSH_H_FLIP,
        TOGGLE_BRUSH_V_FLIP,
        TOGGLE_BRUSH_RESPAWN,
        PAN_LEFT,
        PAN_RIGHT,
        PAN_UP,
        PAN_DOWN,
        ZOOM_IN,
        ZOOM_OUT,
        RESET_CANVAS_ZOOM,
        SELECT_REGION_CORNER,
        COPY_REGION,
        CUT_REGION,
        PASTE_REGION,
        DELETE_REGION,
        FILL_REGION,
        FLOOD_FILL,
        CLEAR_REGION,
        PICK_ANYTHING,
        GRAB_SELECTION,
        BOX_SELECT,
        ADD_TO_SELECTION,
        SELECT_ALL_PLACEMENTS,
        DUPLICATE_SELECTION,
        EDIT_PICTURE,
        NEXT_RING_TOOL,
        RING_SPACING_UP,
        RING_SPACING_DOWN,
        SAVE_STAMP,
        PLACE_STAMP,
        TOGGLE_FULL_VIEW,
        TOGGLE_LOCK,
        SHOW_OR_HIDE_OBJECTS,
        SHOW_OR_HIDE_RINGS,
        SHOW_OR_HIDE_MARKS,
        BRING_EVERYTHING_BACK,
        TOGGLE_GROUND_BRUSH,
        TOGGLE_GROUND_SLOPES,
        GROUND_LARGER,
        GROUND_SMALLER,
        SHOW_OVERVIEW,
        TOGGLE_CORNER_MAP
    }

    /** Commands that change the view or the shape being drawn; a drag in progress carries on through them. */
    private static final java.util.Set<Action> KEEP_GESTURE = java.util.EnumSet.of(Action.PAN_LEFT, Action.PAN_RIGHT,
            Action.PAN_UP, Action.PAN_DOWN, Action.ZOOM_IN, Action.ZOOM_OUT, Action.RESET_CANVAS_ZOOM, Action.TOGGLE_FULL_VIEW,
            Action.TOGGLE_COLLISION_OVERLAY, Action.TOGGLE_COLLISION_PATH, Action.APPLY_PRIMARY_ACTION,
            Action.NEXT_RING_TOOL, Action.RING_SPACING_UP, Action.RING_SPACING_DOWN,
            Action.INCREMENT_SELECTED_SUBTYPE, Action.DECREMENT_SELECTED_SUBTYPE,
            Action.GROUND_LARGER, Action.GROUND_SMALLER, Action.TOGGLE_CORNER_MAP);

    /** Whether {@code action} leaves the running level-view gesture alone. */
    public static boolean keepsGesture(Action action) { return KEEP_GESTURE.contains(action); }

    private static final int WORLD_MOVE_SPEED = 3;

    private final LevelEditorController controller;
    private final Supplier<Camera> cameraSupplier;
    private final Supplier<GraphicsManager> graphicsSupplier;
    private final Runnable saveAction;
    private final Runnable exportAction;
    private DragStroke activeStroke;
    private double previousMouseX = Double.NaN;
    private double previousMouseY = Double.NaN;
    private boolean panningCanvas;
    private boolean mouseSelectingRegion;
    /** The left button started the current level-view gesture and ends it on release. */
    private boolean mouseGesture;
    /** What holds the ground brush down: a key, or a mouse button counted from 1. */
    private int groundKey, groundButton;
    private boolean middleDown, middleHeld, middleClicked;
    private double previousPanX, previousPanY;
    private double middleX, middleY;
    /** How close to the edge of the view a drag starts to scroll it, and how fast, in logical pixels. */
    private static final int EDGE_SCROLL_MARGIN = 10, EDGE_SCROLL_SPEED = 6;

    public EditorInputHandler(LevelEditorController controller) {
        this(controller, () -> null, () -> null, () -> {});
    }

    public EditorInputHandler(LevelEditorController controller,
                              Supplier<Camera> cameraSupplier,
                              Supplier<GraphicsManager> graphicsSupplier) {
        this(controller, cameraSupplier, graphicsSupplier, () -> {});
    }

    public EditorInputHandler(LevelEditorController controller,
                              Supplier<Camera> cameraSupplier,
                              Supplier<GraphicsManager> graphicsSupplier,
                              Runnable saveAction) {
        this(controller, cameraSupplier, graphicsSupplier, saveAction, () -> {});
    }

    public EditorInputHandler(LevelEditorController controller,
                              Supplier<Camera> cameraSupplier,
                              Supplier<GraphicsManager> graphicsSupplier,
                              Runnable saveAction,
                              Runnable exportAction) {
        this.controller = Objects.requireNonNull(controller, "controller");
        this.cameraSupplier = Objects.requireNonNull(cameraSupplier, "cameraSupplier");
        this.graphicsSupplier = Objects.requireNonNull(graphicsSupplier, "graphicsSupplier");
        this.saveAction = Objects.requireNonNull(saveAction, "saveAction");
        this.exportAction = Objects.requireNonNull(exportAction, "exportAction");
        controller.setPendingEditsFinisher(this::finishPendingEdits);
    }

    public void update(InputHandler inputHandler) {
        Objects.requireNonNull(inputHandler, "inputHandler");
        if (sounds == null) updateEditor(inputHandler);
        else sounds.during(() -> updateEditor(inputHandler));
    }

    private void updateEditor(InputHandler inputHandler) {
        inputFrame++;
        boolean consumedByFrontEnd = frontEnd != null && frontEnd.update(inputHandler);
        // Recovery copies belong to the editor, whichever window or page owns the rest of the tick,
        // skipping only while a stroke is active or when the chrome already ran its page-aware tick.
        if (controller.projects() != null
                && activeStroke == null
                && (frontEnd == null || (!frontEnd.ownsWelcomeTick() && !frontEnd.isStroking()))) {
            controller.projects().tickWelcome(controller.editGeneration());
        }
        if (consumedByFrontEnd) {
            endHeldButton();
            middleClicked = false;
            return;
        }
        handleMouseInput(inputHandler);
        var logical = inputHandler.logical();
        boolean controlDown = inputHandler.isKeyDown(GLFW_KEY_LEFT_CONTROL)
                || inputHandler.isKeyDown(GLFW_KEY_RIGHT_CONTROL);
        boolean shiftDown = inputHandler.isKeyDown(GLFW_KEY_LEFT_SHIFT)
                || inputHandler.isKeyDown(GLFW_KEY_RIGHT_SHIFT);
        int logicalActions = controlDown ? 0 : logical.player1().actionPressedMask();
        int dx = 0;
        int dy = 0;
        if (inputHandler.isDirectionHeld(GLFW_KEY_LEFT, AbstractPlayableSprite.INPUT_LEFT)) dx -= 1;
        if (inputHandler.isDirectionHeld(GLFW_KEY_RIGHT, AbstractPlayableSprite.INPUT_RIGHT)) dx += 1;
        if (inputHandler.isDirectionHeld(GLFW_KEY_UP, AbstractPlayableSprite.INPUT_UP)) dy -= 1;
        if (inputHandler.isDirectionHeld(GLFW_KEY_DOWN, AbstractPlayableSprite.INPUT_DOWN)) dy += 1;
        if ((dx != 0 || dy != 0) && activeStroke == null) {
            if (controller.canvas().active() && !mouseGesture) {
                stepCarriedGesture(inputHandler, controlDown);
            } else if (controlDown && controller.depth() == EditorHierarchyDepth.WORLD) {
                controller.canvasView().panBy(dx * WORLD_MOVE_SPEED, dy * WORLD_MOVE_SPEED);
            } else if (controller.depth() == EditorHierarchyDepth.WORLD) {
                int[] step = repeatedStep(inputHandler);
                if (step[0] != 0 || step[1] != 0) controller.stepWorldCursor(step[0], step[1]);
            } else {
                controller.moveActiveSelection(dx, dy);
            }
        }
        var ground = controller.groundBrush();
        boolean drawsGround = ground.active();
        if (drawsGround) updateGroundKeys(inputHandler);
        boolean exportChord = controlDown && shiftDown && inputHandler.isKeyPressed(GLFW_KEY_E);
        // With Ctrl a letter is a different command or none at all.
        java.util.function.IntPredicate plain = key -> !controlDown && inputHandler.isKeyPressed(key);
        boolean rawPrimary = inputHandler.isKeyPressed(GLFW_KEY_SPACE);
        boolean rawEyedrop = plain.test(GLFW_KEY_E);
        boolean rawModeCycle = plain.test(GLFW_KEY_O);
        boolean rawDelete = inputHandler.isKeyPressed(GLFW_KEY_DELETE);
        boolean regionDelete = rawDelete && controller.regionSelection() != null && !drawsGround;
        if (rawPrimary && !controller.isSpawnEditing() && !drawsGround) {
            handleAction(Action.APPLY_PRIMARY_ACTION);
        }
        if (rawEyedrop && !controller.isSpawnEditing()) {
            handleAction(Action.PERFORM_EYEDROP);
        }
        if (plain.test(GLFW_KEY_L)) {
            handleAction(Action.TOGGLE_LAYER);
        }
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_L)) handleAction(shiftDown ? Action.BRING_EVERYTHING_BACK : Action.TOGGLE_LOCK);
        // Enter owns descent even when it is also the configured P1 Start key.
        if (rawModeCycle || (logical.menuStart() && !inputHandler.isKeyPressed(GLFW_KEY_ENTER))) {
            handleAction(Action.CYCLE_SPAWN_EDIT_MODE);
        }
        if (regionDelete) handleAction(Action.DELETE_REGION);
        else if (rawDelete && !controller.isSpawnEditing() && !drawsGround) handleAction(Action.ERASE_SELECTION);
        if (inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_F6)) handleAction(Action.SELECT_REGION_CORNER);
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_C)) handleAction(Action.COPY_REGION);
        if (controlDown && inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_X)) handleAction(Action.CUT_REGION);
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_V)) handleAction(Action.PASTE_REGION);
        if(plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_H))handleAction(Action.TOGGLE_H_FLIP);
        if(plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_J))handleAction(Action.TOGGLE_V_FLIP);
        boolean placing = controller.isSpawnEditing();
        if(plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_G))handleAction(placing ? Action.GRAB_SELECTION
                : controller.depth() == EditorHierarchyDepth.WORLD ? Action.TOGGLE_GROUND_BRUSH : Action.CYCLE_PATTERN_PALETTE);
        if (plain.test(com.openggf.platform.Keys.GLFW_KEY_W)) handleAction(Action.SHOW_OVERVIEW);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_I)) handleAction(Action.PICK_ANYTHING);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_K)) handleAction(Action.SAVE_STAMP);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_F)) handleAction(Action.TOGGLE_FULL_VIEW);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_U)) handleAction(Action.PLACE_STAMP);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_B)) handleAction(Action.BOX_SELECT);
        if (inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_A)) handleAction(controlDown ? Action.SELECT_ALL_PLACEMENTS : Action.ADD_TO_SELECTION);
        if (controlDown && inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_D)) handleAction(Action.DUPLICATE_SELECTION);
        if (plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_N)) handleAction(drawsGround ? Action.TOGGLE_GROUND_SLOPES : Action.NEXT_RING_TOOL);
        if(plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_T))handleAction(Action.TOGGLE_PATTERN_PRIORITY);
        if(inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_EQUAL))handleAction(controlDown ? Action.ZOOM_IN : Action.INCREMENT_SELECTED_SUBTYPE);
        if(inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_MINUS))handleAction(controlDown ? Action.ZOOM_OUT : Action.DECREMENT_SELECTED_SUBTYPE);
        if(controlDown && inputHandler.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_0))handleAction(Action.RESET_CANVAS_ZOOM);
        if(plain.test(org.lwjgl.glfw.GLFW.GLFW_KEY_R))handleAction(Action.TOGGLE_SELECTED_RESPAWN);
        if (plain.test(GLFW_KEY_M)) {
            handleAction(Action.MOVE_SELECTED_SPAWN_TO_CURSOR);
        }
        if (plain.test(GLFW_KEY_C)) {
            handleAction(Action.TOGGLE_COLLISION_OVERLAY);
        }
        if (plain.test(GLFW_KEY_P)) {
            handleAction(Action.TOGGLE_COLLISION_PATH);
        }
        if (plain.test(GLFW_KEY_V)) {
            handleAction(Action.CYCLE_COLLISION_MODE);
        }
        if (inputHandler.isKeyPressed(GLFW_KEY_RIGHT_BRACKET)) {
            handleAction(placing ? Action.RING_SPACING_UP : drawsGround ? Action.GROUND_LARGER : Action.INCREMENT_SOLID_TILE_INDEX);
        }
        if (inputHandler.isKeyPressed(GLFW_KEY_LEFT_BRACKET)) {
            handleAction(placing ? Action.RING_SPACING_DOWN : drawsGround ? Action.GROUND_SMALLER : Action.DECREMENT_SOLID_TILE_INDEX);
        }
        if (controller.isSpawnEditing()) {
            if (rawPrimary || (logicalActions & InputActionMasks.ACTION_A) != 0) {
                handleAction(Action.APPLY_PRIMARY_ACTION);
            }
            if (rawEyedrop || (logicalActions & InputActionMasks.ACTION_B) != 0) {
                handleAction(Action.PERFORM_EYEDROP);
            }
            if ((rawDelete && !regionDelete) || (logicalActions & InputActionMasks.ACTION_C) != 0) {
                handleAction(Action.DELETE_SPAWN);
            }
        }
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_Z)) {
            handleAction(shiftDown ? Action.REDO : Action.UNDO);
        }
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_S)) {
            handleAction(Action.SAVE);
        }
        if (exportChord) {
            handleAction(Action.EXPORT);
        }
        if (controlDown && inputHandler.isKeyPressed(GLFW_KEY_Y)) {
            handleAction(Action.REDO);
        }
        if (inputHandler.isKeyPressed(GLFW_KEY_ENTER)) {
            if (controller.isPastePreviewActive() || controller.canvas().active()) handleAction(Action.APPLY_PRIMARY_ACTION);
            else handleAction(controller.isSpawnEditing() ? Action.EDIT_PICTURE : Action.DESCEND);
        }
        if (inputHandler.isKeyPressed(GLFW_KEY_ESCAPE)) {
            if (activeStroke != null) {
                activeStroke = null;
                controller.setStatus(UiMessages.text("editor.canvas.status.cancelled"));
            } else if (controller.canvas().active()) controller.cancelGesture();
            else if (ground.drawing()) ground.cancel();
            else if (controller.isPastePreviewActive()) controller.cancelPastePreview();
            else if (controller.regionSelection() != null || !controller.placementSelection().isEmpty()) handleAction(Action.CLEAR_REGION);
            else if (ground.active()) handleAction(Action.TOGGLE_GROUND_BRUSH);
            else handleAction(Action.ASCEND);
        }
    }

    /** Space draws and Del erases for as long as it is held, while the arrows steer. */
    private void updateGroundKeys(InputHandler input) {
        var brush = controller.groundBrush();
        if (groundKey == 0 && !brush.drawing()) {
            int key = input.isKeyPressed(GLFW_KEY_SPACE) ? GLFW_KEY_SPACE : input.isKeyPressed(GLFW_KEY_DELETE) ? GLFW_KEY_DELETE : 0;
            if (key == 0) return;
            brush.press(key == GLFW_KEY_DELETE);
            groundKey = key;
        } else if (groundKey != 0) {
            brush.follow();
            if (!input.isKeyDown(groundKey)) liftGroundBrush();
        }
    }

    /** Ends what a key or the mouse was drawing; a stroke of the pad carries on. */
    /** A menu or page took over: what a held button was doing ends here and does not go on when that closes. */
    private void endHeldButton() {
        finishActiveStroke();
        liftGroundBrush();
        if (mouseSelectingRegion) {
            mouseSelectingRegion = false;
            controller.finishRegionSelection();
        }
        if (mouseGesture) {
            mouseGesture = false;
            controller.releaseGesture();
        }
    }

    private void liftGroundBrush() {
        if (groundKey == 0 && groundButton == 0) return;
        groundKey = groundButton = 0;
        controller.groundBrush().release();
    }

    private int[] repeatedStep(InputHandler input) {
        int x = 0, y = 0;
        if (repeatDirection(input, GLFW_KEY_LEFT, AbstractPlayableSprite.INPUT_LEFT)) x--;
        if (repeatDirection(input, GLFW_KEY_RIGHT, AbstractPlayableSprite.INPUT_RIGHT)) x++;
        if (repeatDirection(input, GLFW_KEY_UP, AbstractPlayableSprite.INPUT_UP)) y--;
        if (repeatDirection(input, GLFW_KEY_DOWN, AbstractPlayableSprite.INPUT_DOWN)) y++;
        return new int[] {x, y};
    }

    /** Arrows carry a picked-up thing one grid step at a time; with Ctrl one pixel, off the grid. */
    private void stepCarriedGesture(InputHandler input, boolean fine) {
        int[] step = repeatedStep(input);
        if (step[0] == 0 && step[1] == 0) return;
        controller.canvas().setFree(fine);
        if (fine) controller.moveWorldCursor(step[0], step[1]);
        else controller.stepWorldCursor(step[0], step[1]);
    }

    private boolean repeatDirection(InputHandler input, int key, int direction) {
        return cursorRepeat.pulse(key, inputFrame, input.isDirectionHeld(key, direction),
                input.isKeyPressed(key) || (input.logical().player1().pressedMask() & direction) != 0);
    }

    public void handleAction(Action action) {
        Objects.requireNonNull(action, "action");
        dispatchListener.accept(action);
        if (!controller.canvas().active() && !controller.groundBrush().drawing() || !keepsGesture(action)) finishPendingEdits();
        try {
        switch (action) {
            case DESCEND -> controller.descend();
            case ASCEND -> controller.ascend();
            case APPLY_PRIMARY_ACTION -> {
                if (controller.canvas().active()) controller.dropGesture();
                else if (controller.isPastePreviewActive()) controller.commitPastePreview();
                else if (controller.drawsRingShapes()) controller.canvas().drawRings();
                else controller.applyPrimaryAction();
            }
            case PERFORM_EYEDROP -> controller.performEyedrop();
            case SAVE_STAMP -> controller.shelf().save();
            case PLACE_STAMP -> placeStamp();
            case TOGGLE_LAYER -> controller.toggleActiveLayer();
            case SAVE -> saveAction.run();
            case EXPORT -> exportAction.run();
            case UNDO -> controller.undo();
            case REDO -> controller.redo();
            case CYCLE_SPAWN_EDIT_MODE -> controller.cycleSpawnEditMode();
            case NEXT_OBJECT -> controller.objectPalette().navigate(EditorStockObjectPalette.Navigation.NEXT_OBJECT);
            case PREVIOUS_OBJECT -> controller.objectPalette().navigate(EditorStockObjectPalette.Navigation.PREVIOUS_OBJECT);
            case INCREMENT_SUBTYPE -> controller.objectPalette().navigate(EditorStockObjectPalette.Navigation.INCREMENT_SUBTYPE);
            case DECREMENT_SUBTYPE -> controller.objectPalette().navigate(EditorStockObjectPalette.Navigation.DECREMENT_SUBTYPE);
            case DELETE_SPAWN -> controller.deletePlacements();
            case MOVE_SELECTED_SPAWN_TO_CURSOR -> controller.moveSelectedSpawn(
                    controller.worldCursor().x(), controller.worldCursor().y());
            case TOGGLE_COLLISION_OVERLAY -> controller.toggleCollisionOverlay();
            case TOGGLE_COLLISION_PATH -> controller.toggleCollisionPath();
            case CYCLE_COLLISION_MODE -> controller.cycleSelectedCellCollisionMode();
            case INCREMENT_SOLID_TILE_INDEX -> controller.adjustSelectedChunkSolidTileIndex(1);
            case DECREMENT_SOLID_TILE_INDEX -> controller.adjustSelectedChunkSolidTileIndex(-1);
            case ERASE_SELECTION -> controller.eraseSelection();
            case TOGGLE_H_FLIP -> {if(controller.isSpawnEditing())controller.toggleSelectedSpawnFlag(1);else controller.toggleDescriptorHFlip();}
            case TOGGLE_V_FLIP -> {if(controller.isSpawnEditing())controller.toggleSelectedSpawnFlag(2);else controller.toggleDescriptorVFlip();}
            case CYCLE_PATTERN_PALETTE -> controller.cyclePatternPalette();
            case TOGGLE_PATTERN_PRIORITY -> controller.togglePatternPriority();
            case INCREMENT_SELECTED_SUBTYPE -> { if (controller.drawsRingShapes()) controller.changeRingBend(1); else if (settledForEdit()) controller.adjustSelectedSpawnSubtype(1); }
            case DECREMENT_SELECTED_SUBTYPE -> { if (controller.drawsRingShapes()) controller.changeRingBend(-1); else if (settledForEdit()) controller.adjustSelectedSpawnSubtype(-1); }
            case TOGGLE_SELECTED_RESPAWN -> controller.toggleSelectedSpawnRespawn();
            case TOGGLE_BRUSH_H_FLIP -> controller.objectPalette().toggleRenderFlag(1);
            case TOGGLE_BRUSH_V_FLIP -> controller.objectPalette().toggleRenderFlag(2);
            case TOGGLE_BRUSH_RESPAWN -> controller.objectPalette().toggleRespawnTracked();
            case PAN_LEFT -> controller.canvasView().panBy(-32, 0);
            case PAN_RIGHT -> controller.canvasView().panBy(32, 0);
            case PAN_UP -> controller.canvasView().panBy(0, -32);
            case PAN_DOWN -> controller.canvasView().panBy(0, 32);
            case ZOOM_IN -> controller.canvasView().zoomIn();
            case ZOOM_OUT -> controller.canvasView().zoomOut();
            case RESET_CANVAS_ZOOM -> controller.canvasView().resetZoom();
            case TOGGLE_FULL_VIEW -> {
                controller.canvasView().toggleFullView();
                controller.setStatus(com.openggf.i18n.UiMessages.text(controller.canvasView().fullView()
                        ? "editor.canvas.status.full_view" : "editor.canvas.status.bars_back"));
            }
            case TOGGLE_GROUND_BRUSH -> controller.groundBrush().toggle();
            case TOGGLE_GROUND_SLOPES -> controller.groundBrush().toggleSlopes();
            case GROUND_LARGER -> controller.groundBrush().resize(1);
            case GROUND_SMALLER -> controller.groundBrush().resize(-1);
            case SHOW_OVERVIEW -> { if (frontEnd != null) frontEnd.showOverview(); }
            case TOGGLE_CORNER_MAP -> {
                controller.canvasView().toggleCornerMap();
                controller.setStatus(controller.canvasView().cornerMap() ? UiMessages.text("editor.overview.status.corner_on") : UiMessages.text("editor.overview.status.corner_off"));
            }
            case SELECT_REGION_CORNER -> controller.toggleRegionCorner();
            case COPY_REGION -> controller.copyRegion();
            case CUT_REGION -> controller.cutRegion();
            case PASTE_REGION -> controller.beginPastePreview();
            case DELETE_REGION -> controller.deleteRegion();
            case FILL_REGION -> controller.fillRegion();
            case FLOOD_FILL -> controller.floodFillAtCursor();
            case CLEAR_REGION -> controller.clearRegionSelection();
            case PICK_ANYTHING -> controller.pickAnything();
            case GRAB_SELECTION -> controller.grabSelection(false);
            case BOX_SELECT -> controller.beginBoxSelection();
            case ADD_TO_SELECTION -> controller.toggleSelectedAtCursor();
            case SELECT_ALL_PLACEMENTS -> controller.selectAllPlacements();
            case DUPLICATE_SELECTION -> controller.duplicateSelection();
            case EDIT_PICTURE -> controller.pictures().edit();
            case NEXT_RING_TOOL -> controller.nextRingTool(1);
            case RING_SPACING_UP -> controller.changeRingSpacing(1);
            case RING_SPACING_DOWN -> controller.changeRingSpacing(-1);
            case TOGGLE_LOCK -> controller.reach().toggleLock();
            case SHOW_OR_HIDE_OBJECTS -> controller.reach().toggle(EditorReach.Kind.OBJECTS);
            case SHOW_OR_HIDE_RINGS -> controller.reach().toggle(EditorReach.Kind.RINGS);
            case SHOW_OR_HIDE_MARKS -> controller.reach().toggle(EditorReach.Kind.MARKS);
            case BRING_EVERYTHING_BACK -> controller.reach().bringBack();
        }
        } catch (IllegalArgumentException | IllegalStateException failure) {
            com.openggf.game.MenuFeedback.emit(com.openggf.game.MenuFeedback.Cue.ERROR);
            controller.setStatus(failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage());
        }
    }

    public void finishPendingEdits() {
        finishActiveStroke();
        controller.canvas().settle();
        groundKey = groundButton = 0;
        controller.groundBrush().release();
        if (frontEnd != null) frontEnd.finishPendingEdits();
    }

    private boolean settledForEdit() { finishPendingEdits(); return true; }

    public void setFrontEnd(FrontEnd frontEnd) { this.frontEnd = frontEnd; }

    public void setSounds(EditorSounds value) { sounds = value; }

    /** Observes each action as it is dispatched, before it runs (tests check shortcuts reach their owner). */
    public void setDispatchListener(java.util.function.Consumer<Action> listener) {
        dispatchListener = Objects.requireNonNull(listener, "listener");
    }

    /** The front end's page of stamps, or without one the stamp saved last. */
    private void placeStamp() {
        if (frontEnd != null && frontEnd.showStamps()) return;
        var stamps = controller.shelf().contents().stamps();
        if (stamps.isEmpty()) throw new IllegalStateException(UiMessages.text(controller.shelf().keepsStamps()
                ? "editor.canvas.error.no_stamps" : "editor.canvas.error.stamps_need_project"));
        controller.shelf().place(stamps.getLast());
    }

    public void finishActiveStroke() {
        if (activeStroke == null) {
            return;
        }
        MutableLevel level = controller.currentLevel();
        StrokeCommand command = level != null ? activeStroke.toCommand(level) : null;
        activeStroke = null;
        if (command != null && !command.isEmpty()) {
            controller.executeCommand(command);
        }
    }

    private void handleMouseInput(InputHandler inputHandler) {
        boolean leftDown = inputHandler.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT);
        if (!leftDown) {
            finishActiveStroke();
            if (mouseSelectingRegion) {
                controller.finishRegionSelection();
                mouseSelectingRegion = false;
            }
        }
        boolean navigated = handleCanvasNavigation(inputHandler);
        // A drag keeps following the pointer while the view zooms or pans underneath it.
        if (navigated && !mouseGesture && groundButton == 0) return;
        if (!inputHandler.hasMouseInputSeen()) return;
        MutableLevel level = controller.currentLevel();
        Camera camera = cameraSupplier.get();
        GraphicsManager graphics = graphicsSupplier.get();
        if (level == null || camera == null || graphics == null) return;
        double mouseX = inputHandler.getMouseX(), mouseY = inputHandler.getMouseY();
        boolean moved = mouseX != previousMouseX || mouseY != previousMouseY;
        previousMouseX = mouseX; previousMouseY = mouseY;
        if (mouseGesture) {
            followMouseGesture(inputHandler, camera, graphics, level, leftDown);
            return;
        }
        if (groundButton != 0) {
            followGroundStroke(inputHandler, camera, graphics, level);
            return;
        }
        EditorMouseTransform.Result hover = canvasHover(inputHandler, camera, graphics, level);
        if (!hover.inViewport()) return;
        // Composition cells belong to the HUD or desktop workbench, outside the game canvas.
        if (controller.depth() != EditorHierarchyDepth.WORLD) return;
        boolean click = inputHandler.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT);
        boolean pick = inputHandler.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT);
        boolean pickAnything = middleClicked;
        middleClicked = false;
        if (moved || click || pick || pickAnything || activeStroke != null) {
            controller.canvas().setFree(controlDown(inputHandler));
            controller.setPointerWorldCursor(new com.openggf.game.session.EditorCursorState(hover.worldX(),hover.worldY()));
        }
        if ((click || pick)&&controller.focusRegion()!=EditorFocusRegion.WORLD_CANVAS) controller.focusRegion(EditorFocusRegion.WORLD_CANVAS);
        if (pickAnything) { handleAction(Action.PICK_ANYTHING); return; }
        if (controller.canvas().active()) {
            // Carried by the keyboard: a click puts it down, the other button puts it back.
            if (click) handleAction(Action.APPLY_PRIMARY_ACTION);
            else if (pick) controller.cancelGesture();
            return;
        }
        boolean shift = inputHandler.isKeyDown(GLFW_KEY_LEFT_SHIFT) || inputHandler.isKeyDown(GLFW_KEY_RIGHT_SHIFT);
        if (click && shift && controller.isSpawnEditing() && !controller.isPastePreviewActive()) {
            var under = controller.canvas().hover();
            if (under != null && under.placement()) { handleAction(Action.ADD_TO_SELECTION); return; }
        }
        if (click && shift && !mouseSelectingRegion) {
            finishActiveStroke();
            controller.beginRegionAtCursor();
            mouseSelectingRegion = true;
            return;
        }
        if (controller.isSelectingRegion()) {
            controller.extendRegionToCursor();
            return;
        }
        if (controller.isPastePreviewActive()) {
            if (click) handleAction(Action.APPLY_PRIMARY_ACTION);
            return;
        }
        if (controller.groundBrush().active()) {
            if ((click || pick) && !controller.groundBrush().drawing()) {
                controller.groundBrush().press(!click);
                groundButton = 1 + (click ? GLFW_MOUSE_BUTTON_LEFT : GLFW_MOUSE_BUTTON_RIGHT);
            }
            return;
        }
        if (pick) controller.performEyedrop();
        if (controller.isSpawnEditing()) {
            if (click) {
                finishPendingEdits();
                if (clickedTwice()) { handleAction(Action.EDIT_PICTURE); return; }
                boolean alt = inputHandler.isKeyDown(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT)
                        || inputHandler.isKeyDown(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT);
                mouseGesture = true;
                controller.canvas().press(controller.worldCursor().x(), controller.worldCursor().y(), alt);
            }
            return;
        }
        if (click && activeStroke == null) activeStroke = new DragStroke(level,controller.activeLayer());
        if (leftDown && activeStroke != null)
            activeStroke.record(level,hover.tileX(),hover.tileY(),controller.selectedBlockIndex());
    }

    /** Whether this press is the second on an object whose drawing can be opened. A drag in between starts over. */
    private boolean clickedTwice() {
        var under = controller.canvas().hover();
        int object = under != null && under.kind() == com.openggf.editor.canvas.CanvasHit.Kind.OBJECT ? under.id() : -1;
        boolean second = object >= 0 && object == clickedObject && inputFrame - clickedAt <= DOUBLE_CLICK_FRAMES
                && controller.pictures().kind(controller.objectInQuestion()) != EditorPictures.Kind.NONE;
        clickedObject = second ? -1 : object;
        clickedAt = inputFrame;
        return second;
    }

    private static boolean controlDown(InputHandler input) {
        return input.isKeyDown(GLFW_KEY_LEFT_CONTROL) || input.isKeyDown(GLFW_KEY_RIGHT_CONTROL);
    }

    /** One tick of a held left button: the grab stays with the pointer, even past the edge of the view. */
    private void followMouseGesture(InputHandler input, Camera camera, GraphicsManager graphics, MutableLevel level, boolean leftDown) {
        var canvas = controller.canvas();
        // Esc, or a command from the keyboard, already ended it.
        if (!canvas.active()) { mouseGesture = leftDown; return; }
        if (input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT)) { controller.cancelGesture(); return; }
        canvas.setFree(controlDown(input));
        if (canvas.dragging()) clickedObject = -1;
        followPointer(input, camera, graphics, level, leftDown && canvas.dragging());
        if (leftDown) return;
        mouseGesture = false;
        if (controller.releaseGesture()) handleAction(Action.APPLY_PRIMARY_ACTION);
    }

    /** One tick of ground being drawn or erased with a held button; the other one takes the stroke back. */
    private void followGroundStroke(InputHandler input, Camera camera, GraphicsManager graphics, MutableLevel level) {
        var brush = controller.groundBrush();
        int button = groundButton - 1;
        boolean down = input.isMouseButtonDown(button);
        // Esc, or a command from the keyboard, already ended it.
        if (!brush.drawing()) { if (!down) groundButton = 0; return; }
        if (input.isMouseButtonPressed(button == GLFW_MOUSE_BUTTON_LEFT ? GLFW_MOUSE_BUTTON_RIGHT : GLFW_MOUSE_BUTTON_LEFT)) { brush.cancel(); return; }
        followPointer(input, camera, graphics, level, down);
        brush.follow();
        if (!down) liftGroundBrush();
    }

    /** Takes the cursor along with a held pointer, scrolling at the edges of the view if asked to. */
    private void followPointer(InputHandler input, Camera camera, GraphicsManager graphics, MutableLevel level, boolean scroll) {
        var view = controller.canvasView();
        view.setViewportSize(graphics.getProjectionWidth(), Math.max(224, (int) graphics.getScreenHeight()));
        int width = view.viewWidth(), height = view.viewHeight();
        int[] point = EditorMouseTransform.canvasPoint(input, graphics, view);
        int x = Math.clamp(point[0], 0, width - 1), y = Math.clamp(point[1], 0, height - 1);
        if (scroll) view.panBy(edgeScroll(point[0], width), edgeScroll(point[1], height));
        var world = worldPoint(camera, level, x, y);
        controller.setPointerWorldCursor(new com.openggf.game.session.EditorCursorState(world.worldX(), world.worldY()));
    }

    private static int edgeScroll(int position, int size) {
        return position < EDGE_SCROLL_MARGIN ? -EDGE_SCROLL_SPEED : position >= size - EDGE_SCROLL_MARGIN ? EDGE_SCROLL_SPEED : 0;
    }

    /** Front ends that own the tick may call this while the game canvas owns the pointer. */
    public boolean handleCanvasNavigation(InputHandler input) {
        GraphicsManager graphics = graphicsSupplier.get();
        if (graphics == null || controller.currentLevel() == null || controller.depth() != EditorHierarchyDepth.WORLD) {
            panningCanvas = false;
            return false;
        }
        var view = controller.canvasView();
        view.setViewportSize(graphics.getProjectionWidth(), Math.max(224, (int) graphics.getScreenHeight()));
        int[] point = EditorMouseTransform.canvasPoint(input, graphics, view);
        int wheel = com.openggf.control.MouseWheel.of(input).notches();
        boolean middle = input.isMouseButtonDown(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
        boolean pressed = middle && !middleDown;
        middleDown = middle;
        if (!middle) {
            // Pressed and let go in place: the middle button picks what it is on.
            if (middleHeld && point[2] != 0) middleClicked = true;
            middleHeld = panningCanvas = false;
        }
        // A drag goes on over the hotbar and past the edge, but none starts there.
        boolean inside = point[2] != 0;
        if (!inside && !panningCanvas) return false;
        if (!inside) wheel = 0;
        if (wheel != 0) {
            finishActiveStroke();
            view.zoomAt(wheel, point[0], point[1]);
        }
        if (pressed || panningCanvas) {
            finishActiveStroke();
            if (!panningCanvas) {
                middleHeld = true;
                middleClicked = false;
                middleX = point[0];
                middleY = point[1];
            } else if (Math.hypot(point[0] - middleX, point[1] - middleY) > 3) middleHeld = false;
            if (panningCanvas) view.panBy(previousPanX - point[0], previousPanY - point[1]);
            previousPanX = point[0];
            previousPanY = point[1];
            panningCanvas = true;
        }
        return panningCanvas || wheel != 0;
    }

    private EditorMouseTransform.Result canvasHover(InputHandler input, Camera camera,
                                                     GraphicsManager graphics, MutableLevel level) {
        int[] point = EditorMouseTransform.canvasPoint(input, graphics, controller.canvasView());
        if (point[2] == 0) return new EditorMouseTransform.Result(false, 0, 0, -1, -1);
        return worldPoint(camera, level, point[0], point[1]);
    }

    private EditorMouseTransform.Result worldPoint(Camera camera, MutableLevel level, int logicalX, int logicalY) {
        var view = controller.canvasView();
        int x = Short.toUnsignedInt(camera.getX()) + (int) Math.floor(view.worldOffset(logicalX));
        int y = camera.getY() + (int) Math.floor(view.worldOffset(logicalY));
        return new EditorMouseTransform.Result(true, x, y,
                Math.clamp(x / level.getBlockPixelSize(), 0, level.getMap().getWidth() - 1),
                Math.clamp(y / level.getBlockPixelSize(), 0, level.getMap().getHeight() - 1));
    }

    private static final class DragStroke {
        private final int layer;
        private final Map<CellKey, StrokeCommand.CellDelta> deltas = new LinkedHashMap<>();

        private final MutableLevel owner;

        private DragStroke(MutableLevel owner, int layer) {
            this.owner = owner;
            this.layer = layer;
        }

        private void record(MutableLevel level, int x, int y, Integer selectedBlock) {
            if (level != owner || selectedBlock == null) {
                return;
            }
            CellKey key = new CellKey(layer, x, y);
            deltas.computeIfAbsent(key, ignored -> {
                int before = Byte.toUnsignedInt(level.getMap().getValue(layer, x, y));
                return before == selectedBlock ? null : new StrokeCommand.CellDelta(layer, x, y, before, selectedBlock);
            });
        }

        private StrokeCommand toCommand(MutableLevel level) {
            return new StrokeCommand(owner, java.util.List.copyOf(deltas.values()));
        }
    }

    private record CellKey(int layer, int x, int y) {
    }
}
