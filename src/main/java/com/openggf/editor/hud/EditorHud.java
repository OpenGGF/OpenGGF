package com.openggf.editor.hud;

import com.openggf.i18n.UiMessages;
import java.util.Map;



import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.MouseWheel;
import com.openggf.editor.properties.ObjectPropertyText;
import com.openggf.editor.EditorCommandPalette;
import com.openggf.editor.EditorFocusRegion;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorInputHandler.Action;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.commands.StrokeCommand;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.Block;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Controller-first editor front end. A pad drives everything without menus of menus: the stick
 * moves the cursor, South paints (hold to drag a stroke that undoes as one edit), West picks,
 * North opens the library sheet, the bumpers cycle a ten-slot brush hotbar, the triggers zoom the
 * hierarchy (world, block, chunk), View holds a radial wheel of contextual tools and Menu lists
 * every command. Keyboard and mouse keep their existing bindings; the HUD adds Tab (library),
 * Q (tools), F1 (menu) and 1-0 (hotbar). All edits dispatch the existing controller actions.
 */
public final class EditorHud {
    private static final java.util.logging.Logger LOGGER = java.util.logging.Logger.getLogger(EditorHud.class.getName());
    public enum LibraryKind { BLOCK, CHUNK, PATTERN, OBJECT, STAMP, NONE }
    enum Modal { NONE, LIBRARY, WHEEL, MENU, PROPERTIES, PALETTE, SETTINGS, OVERVIEW }

    /** Which control a prompt names; drawn as a pad glyph or a keyboard keycap. */
    enum Glyph { SOUTH, EAST, WEST, NORTH, LB, RB, LT, RT, VIEW, MENU, DPAD, LSTICK, BUMPERS }

    /** A control, what it does and, where a click on the prompt can do the same, how. */
    record Prompt(Glyph glyph, String key, String label, Runnable action) {
        Prompt(Glyph glyph, String key, String label) { this(glyph, key, label, null); }
    }
    /** A tool on the wheel; one that {@code stays} switches something and leaves the wheel open for the next. */
    record WheelItem(String label, String detail, Runnable action, boolean stays) {
        WheelItem(String label, String detail, Runnable action) { this(label, detail, action, false); }
    }
    /** A pad control for a menu row: a drawn glyph, or a stick press named in a keycap (L3, R3). */
    record PadCap(Glyph glyph, String text) { }
    /** A menu row: its label, keyboard shortcut ("" for none), pad control (null for none) and action (null for a caption). */
    record MenuItem(String label, String detail, PadCap pad, Runnable action) {
        MenuItem(String label, String detail, Runnable action) { this(label, detail, null, action); }
        boolean header() { return action == null; }
    }

    /** Pad controls the HUD itself binds to editor actions (see {@link #updateCanvas} and the canvas pads). */
    private static final java.util.Map<Action, PadCap> PAD_CAPS = java.util.Map.of(
            Action.APPLY_PRIMARY_ACTION, new PadCap(Glyph.SOUTH, ""),
            Action.PERFORM_EYEDROP, new PadCap(Glyph.WEST, ""),
            Action.PICK_ANYTHING, new PadCap(Glyph.LT, ""),
            Action.ADD_TO_SELECTION, new PadCap(Glyph.RT, ""),
            Action.DESCEND, new PadCap(Glyph.RT, ""),
            Action.ASCEND, new PadCap(Glyph.EAST, ""),
            Action.TOGGLE_LAYER, new PadCap(null, "L3"),
            Action.TOGGLE_COLLISION_OVERLAY, new PadCap(null, "R3"));
    /** Pointer target recorded by the painter for the next update. */
    record Hit(EditorHudLayout.Rect rect, Modal modal, int kind, int index) { }

    static final int HIT_HOTBAR = 0;
    static final int HIT_LIBRARY = 1;
    static final int HIT_MENU = 2;
    static final int HIT_WHEEL = 3;
    static final int HIT_CELL = 4;
    // On the library sheet: a kind of thing, a page of it, the search field and the favourite star.
    static final int HIT_KIND = 5;
    static final int HIT_FILTER = 6;
    static final int HIT_SEARCH = 7;
    static final int HIT_FAVOURITE = 8;
    static final int HIT_EDIT = 9;
    static final int HIT_RENAME = 10;
    static final int HIT_DELETE = 11;
    // On every page: a prompt, the way to the full text, a part of the top bar and the page itself.
    static final int HIT_PROMPT = 12;
    static final int HIT_DETAILS = 13;
    static final int HIT_BAR = 14;
    static final int HIT_SHEET = 15;
    // On a field sheet: a row and the two ways to change its value.
    static final int HIT_ROW = 16;
    static final int HIT_LESS = 17;
    static final int HIT_MORE = 18;
    // On the palette sheet: a colour, and a channel (times 8) with the strength to give it.
    static final int HIT_SWATCH = 19;
    static final int HIT_STRENGTH = 20;
    // In the level view: the ground brush, the way to the whole level and its small map; on the page of the whole level: the map.
    static final int HIT_GROUND = 21;
    static final int HIT_OVERVIEW = 22;
    static final int HIT_CORNER = 23;
    static final int HIT_MAP = 24;

    /** The parts of the top bar that can be clicked; the place names lead back up to that view. */
    enum Bar { MENU, WORLD, BLOCK, SAVE, MODE, LAYER, COLLISION, ZOOM, SHOW_BARS, BRING_BACK }
    private static final float CURSOR_SPEED = 7f;
    private static final float FAST_CURSOR_SPEED = 20f;
    /** Status messages stay readable for three seconds at 60 frames per second. */
    private static final int TOAST_FRAMES = 180;

    private final LevelEditorController controller;
    final EditorHudPad pad = new EditorHudPad();
    final EditorHudHotbar hotbar = new EditorHudHotbar();
    private Consumer<Action> dispatch = action -> { };
    private MutableLevel seededLevel;

    final EditorHudReader reader = new EditorHudReader();
    Modal modal = Modal.NONE;
    long tick;
    boolean controllerPrompts;
    // Library sheet
    final EditorLibrary library;
    final EditorOverview overview = new EditorOverview(this);
    int libraryCursor;
    void setObjectLibrary(java.util.List<Integer> indices) {
        boolean first = !library.seeded();
        library.offer(indices);
        var entries = controller.objectPalette().entries();
        // The first picture of another project comes before its own bar, and that project may have fewer sprites.
        hotbar.retain(LibraryKind.OBJECT, value -> value < entries.size() && controller.isPlaceableObject(entries.get(value)));
        // A sprite deleted in the studio leaves the hand as well.
        if (!first && !controller.isPlaceableObject(entries.get(currentBrush(LibraryKind.OBJECT))))
            for (int slot : hotbar.slots(LibraryKind.OBJECT)) if (slot >= 0) { applyBrush(LibraryKind.OBJECT, slot); break; }
        if (first && controller.currentLevel() != null) {
            seedObjectHotbar(controller.currentLevel());
            // Number 0 is where a new palette points, not something anyone chose.
            int[] bar = hotbar.slots(LibraryKind.OBJECT);
            if (currentBrush(LibraryKind.OBJECT) == 0 && bar[0] >= 0 && java.util.Arrays.stream(bar).noneMatch(value -> value == 0))
                applyBrush(LibraryKind.OBJECT, bar[0]);
            hotbar.adopt(LibraryKind.OBJECT, currentBrush(LibraryKind.OBJECT));
        }
    }
    private void seedObjectHotbar(MutableLevel level) {
        if (controller.objectPaletteOrNull() == null) return;
        int[] use = EditorLibrary.objectUses(controller.objectPalette(), level);
        var shown = new java.util.HashSet<>(library.seeded() ? library.placeable()
                : java.util.stream.IntStream.range(0, use.length).boxed().toList());
        var entries = controller.objectPalette().entries();
        // Objects with a picture first, then those the level holds without one, then the rest.
        int[] ranked = java.util.stream.IntStream.range(0, use.length).boxed()
                .filter(id -> shown.contains(id) || use[id] > 0 && controller.isPlaceableObject(entries.get(id)))
                .sorted(java.util.Comparator.<Integer>comparingInt(id -> use[id] == 0 ? 2 : shown.contains(id) ? 0 : 1)
                        .thenComparingInt(id -> -use[id]).thenComparingInt(id -> id))
                .limit(EditorHudHotbar.SLOTS).mapToInt(Integer::intValue).toArray();
        hotbar.seed(LibraryKind.OBJECT, ranked);
    }
    // Wheel
    List<WheelItem> wheelItems = List.of();
    int wheelSlot = -1;
    /** The wheel shows what can be hidden and locked instead of the tools. */
    boolean reachWheel;
    private boolean wheelChosenByStick;
    private boolean wheelOpenedByHold;
    // Menu
    List<MenuItem> menuItems = List.of();
    /** True on the full command sheet, whose Back returns to the front page. */
    boolean menuSheet;
    int menuIndex;
    int propertyIndex;
    int settingsIndex;
    int paletteCell = 16, paletteComponent;
    float menuScroll;
    // Status toast
    String toast;
    int toastFrames;
    private String lastStatus;
    // Pointer
    List<Hit> hits = List.of();
    /** The prompts as last drawn, which is what a click on one of them means. */
    List<Prompt> shownPrompts = List.of();
    /** An arrow of a field sheet held down steps on like a held key. */
    private final com.openggf.control.MenuRepeat arrowRepeat = new com.openggf.control.MenuRepeat();
    com.openggf.editor.welcome.EditorWelcomeOverlayPainter.TourButtons tourButtons =
            com.openggf.editor.welcome.EditorWelcomeOverlayPainter.TourButtons.NONE;
    EditorHudLayout.Rect celebrationRect;
    private boolean runtimeOwnsWelcomeTick;
    private double pointerUnits = Double.NaN;
    private double pointerX = Double.NaN;
    private double pointerY = Double.NaN;
    // Painting
    private PadStroke stroke;
    /** South started the current level-view gesture and ends it when let go. */
    private boolean padGesture;
    private boolean padFree;
    /** The pad holds the ground brush down. */
    boolean padGround;
    private int paintedCell = -1;
    private EditorHierarchyDepth lastDepth;
    private float cursorRemainderX;
    private float cursorRemainderY;
    boolean contentChanged;
    /** The pointer is on the sign that something is hidden or locked. */
    boolean pointerOnLimits;
    /** Whether the window has room for the small map, as last drawn. */
    boolean roomy;

    public EditorHud(LevelEditorController controller) {
        this.controller = controller;
        library = new EditorLibrary(this);
    }

    LevelEditorController controller() { return controller; }

    /** The level alone: bars return while a sheet is open, and stay for the other views. */
    boolean chromeHidden() {
        return controller.canvasView().fullView() && modal == Modal.NONE && !reader.isOpen()
                && controller.depth() == EditorHierarchyDepth.WORLD;
    }

    /** Window pixels to UI units, refreshed by the runtime each frame. */
    void setPointerScale(double unitsPerWindowPixel) { pointerUnits = unitsPerWindowPixel; }

    void setRuntimeOwnsWelcomeTick(boolean owned) { runtimeOwnsWelcomeTick = owned; }

    /** True while a level-view brush stroke or drag gesture is actively in progress. */
    boolean isStroking() {
        return stroke != null || padGesture || controller.canvas().active() || controller.groundBrush().drawing();
    }

    /**
     * Runs one editor tick. Returns true when the HUD owned the whole frame (a sheet, wheel or menu
     * is open, or it consumed a shortcut), so the world editing input handler must not also act on it.
     */
    public boolean update(InputHandler input, Consumer<Action> dispatch) {
        this.dispatch = dispatch;
        tick++;
        pad.sample(input.capturePhysicalInput().gamepads());
        controllerPrompts = MenuInput.controller(input);
        if (!runtimeOwnsWelcomeTick && !isStroking() && controller.projects() != null) {
            controller.projects().tickWelcome(controller.editGeneration());
        }
        trackStatus();
        if (reader.isOpen()) {
            // One page to read: the wheel moves it and a click puts it away.
            if (input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT)) { reader.close(); pad.consumeHeld(); }
            else reader.update(input, pad);
            return true;
        }
        if (modal != Modal.NONE && (input.isKeyPressed(GLFW_KEY_F1) || pad.pressed(R3))) {
            openDetails(); return true;
        }
        MutableLevel level = controller.currentLevel();
        if (level == null) return false;
        seedHotbars(level);
        syncHotbarFromController();
        settleDepth();
        LibraryKind kind = kind();
        // Entering a block or chunk without a brush adopts the hotbar's highlighted entry.
        if (kind != LibraryKind.NONE && currentBrush(kind) < 0) applyBrush(kind, hotbar.value(kind));
        if (!Double.isNaN(pointerUnits) && input.hasMouseInputSeen()) {
            pointerX = input.getMouseX() * pointerUnits;
            pointerY = input.getMouseY() * pointerUnits;
        }
        if (modal == Modal.NONE && input.isKeyPressed(GLFW_KEY_F3)) { openSettings(); return true; }
        if (modal == Modal.NONE && input.isKeyPressed(GLFW_KEY_F2)) { openProperties(); return true; }
        boolean click = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT);
        boolean rightClick = input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT);
        if ((click || rightClick) && pressBars(hitAt(modal), rightClick)) return true;
        return switch (modal) {
            case LIBRARY -> { library.update(input, pad, click); yield true; }
            case WHEEL -> { updateWheel(input, click); yield true; }
            case MENU -> { updateMenu(input, click); yield true; }
            case PROPERTIES -> { updateProperties(input, click); yield true; }
            case PALETTE -> { updatePalette(input, click); yield true; }
            case SETTINGS -> { updateSettings(input, click); yield true; }
            case OVERVIEW -> { overview.update(input, pad, click); yield true; }
            case NONE -> updateCanvas(input, level, click, rightClick);
        };
    }

    private void openDetails() {
        finishPendingEdits();
        reader.open(detailsText());
        pad.consumeHeld();
    }

    /** Clicks on the two bars. A prompt does what its key does, whatever page is open. */
    private boolean pressBars(Hit hit, boolean right) {
        if (hit == null) return false;
        switch (hit.kind()) {
            case HIT_PROMPT -> {
                Runnable action = hit.index() < shownPrompts.size() ? shownPrompts.get(hit.index()).action() : null;
                if (action != null && !right) { attempt(action); contentChanged = true; }
            }
            case HIT_DETAILS -> { if (!right) openDetails(); }
            case HIT_BAR -> pressBar(Bar.values()[hit.index()], right);
            default -> { return false; }
        }
        return true;
    }

    private void pressBar(Bar part, boolean right) {
        if (right && part != Bar.ZOOM) return;
        switch (part) {
            case MENU -> { finishPendingEdits(); openMenu(); }
            case WORLD -> { act(Action.ASCEND); if (controller.depth() != EditorHierarchyDepth.WORLD) act(Action.ASCEND); }
            case BLOCK -> act(Action.ASCEND);
            case SAVE -> act(Action.SAVE);
            case MODE -> act(Action.CYCLE_SPAWN_EDIT_MODE);
            case LAYER -> act(Action.TOGGLE_LAYER);
            case COLLISION -> act(Action.TOGGLE_COLLISION_PATH);
            case ZOOM -> act(right ? Action.ZOOM_OUT : Action.ZOOM_IN);
            case SHOW_BARS -> act(Action.TOGGLE_FULL_VIEW);
            case BRING_BACK -> act(Action.BRING_EVERYTHING_BACK);
        }
    }

    /** Whether the pointer is on this, for what lights up under it. */
    boolean over(EditorHudLayout.Rect area) { return !Double.isNaN(pointerX) && !controllerPrompts && area.contains(pointerX, pointerY); }

    /** Whether the pointer is near the top of the window, where hidden bars offer to come back. */
    boolean pointerAtTop() { return !Double.isNaN(pointerY) && !controllerPrompts && pointerY >= 0 && pointerY < 3 * EditorHudLayout.TOP_BAR; }

    /** Called when the HUD stops owning the editor, or before another edit commits. */
    public void finishPendingEdits() {
        PadStroke finishing = stroke;
        stroke = null;
        paintedCell = -1;
        controller.canvas().settle();
        padGround = false;
        controller.groundBrush().release();
        if (finishing != null) finishing.commit(controller);
    }

    /** The HUD owns the editor again after a project menu, import screen or playtest. */
    void reactivated() {
        pad.resync();
        lastPointerX = pointerX;
        lastPointerY = pointerY;
    }

    // ------------------------------------------------------------------ canvas

    private boolean updateCanvas(InputHandler input, MutableLevel level, boolean click, boolean rightClick) {
        if (controller.isPastePreviewActive()) {
            if (pad.pressed(EAST) || MenuInput.back(input)) { controller.cancelPastePreview(); pad.consumeHeld(); return true; }
            if (pad.pressed(SOUTH) || input.isKeyPressed(GLFW_KEY_ENTER)) {
                try { controller.commitPastePreview(); contentChanged = true; }
                catch (RuntimeException error) { controller.setStatus(error.getMessage()); }
                pad.consumeHeld(); return true;
            }
        }
        if (controller.depth() == EditorHierarchyDepth.WORLD && pad.held(LB) && pad.held(RB)) {
            float[] pan = pad.leftStick();
            controller.canvasView().panBy(pan[0] * 14, pan[1] * 14);
            if (pad.repeated(DPAD_UP)) controller.canvasView().zoomIn();
            if (pad.repeated(DPAD_DOWN)) controller.canvasView().zoomOut();
            if (pad.pressed(SOUTH)) {
                act(Action.TOGGLE_FULL_VIEW);
                if (controller.canvasView().fullView()) controller.setStatus(UiMessages.text("editor.canvas.status.full_view_pad"));
                pad.consumeHeld();
            }
            if (pad.pressed(WEST) && EditorGroundHud.offered(controller)) { act(Action.TOGGLE_GROUND_BRUSH); pad.consumeHeld(); }
            if (pad.pressed(NORTH)) openOverview();
            return true;
        }
        if (controller.projects() != null) {
            boolean alt = input.isKeyDown(GLFW_KEY_LEFT_ALT) || input.isKeyDown(GLFW_KEY_RIGHT_ALT);
            var tour = controller.projects().tour();
            if (alt && input.isKeyPressed(GLFW_KEY_RIGHT) && tour.isActive()) {
                tour.skipStep();
                return true;
            }
            if (alt && input.isKeyPressed(GLFW_KEY_LEFT) && tour.canGoBack()) {
                tour.previousStep();
                return true;
            }
            if ((click || rightClick) && !Double.isNaN(pointerX) && !Double.isNaN(pointerY)) {
                if (tour.isCelebrationVisible() && celebrationRect != null
                        && celebrationRect.contains(pointerX, pointerY)) {
                    tour.dismissCelebration();
                    return true;
                }
                if (click) {
                    if (tourButtons.back() != null && tourButtons.back().contains(pointerX, pointerY)) {
                        tour.previousStep();
                        return true;
                    }
                    if (tourButtons.skip() != null && tourButtons.skip().contains(pointerX, pointerY)) {
                        tour.skipStep();
                        return true;
                    }
                    if (tourButtons.hide() != null && tourButtons.hide().contains(pointerX, pointerY)) {
                        tour.pause();
                        return true;
                    }
                }
                if (tourButtons.card() != null && tourButtons.card().contains(pointerX, pointerY)) {
                    // Consume clicks on the tour card itself so they never paint behind it.
                    return true;
                }
            }
        }
        if (overview.updateCorner(input, click || rightClick ? hitAt(Modal.NONE) : null)) return true;
        if (click || rightClick) {
            Hit hit = hitAt(Modal.NONE);
            if (hit != null && (hit.kind() == HIT_GROUND || hit.kind() == HIT_OVERVIEW)) {
                if (click) { if (hit.kind() == HIT_GROUND) act(Action.TOGGLE_GROUND_BRUSH); else openOverview(); }
                return true;
            }
            if (hit != null && hit.kind() == HIT_HOTBAR) {
                selectSlot(hit.index());
                return true;
            }
            if (hit != null && hit.kind() == HIT_CELL) {
                int gx = hit.index() & 0xFF, gy = hit.index() >>> 8;
                focusWorkbench();
                controller.selectActiveCell(gx, gy);
                act(rightClick ? Action.PERFORM_EYEDROP : Action.APPLY_PRIMARY_ACTION);
                return true;
            }
        }
        boolean shift = input.isKeyDown(GLFW_KEY_LEFT_SHIFT) || input.isKeyDown(GLFW_KEY_RIGHT_SHIFT);
        if (input.isKeyPressed(GLFW_KEY_TAB) && !shift) { finishPendingEdits(); openLibrary(); return true; }
        if (input.isKeyPressed(GLFW_KEY_F1)) { openMenu(); return true; }
        boolean control = input.isKeyDown(GLFW_KEY_LEFT_CONTROL) || input.isKeyDown(GLFW_KEY_RIGHT_CONTROL);
        if (input.isKeyPressed(GLFW_KEY_Q) && !control) { openWheel(false); return true; }
        if (input.isKeyPressed(GLFW_KEY_X) && !control && controller.depth() == EditorHierarchyDepth.WORLD) { openReachWheel(); return true; }
        if (input.isKeyPressed(GLFW_KEY_D) && !control) { controller.pictures().paintGround(); return true; }
        // Ctrl+0 resets the zoom (EditorInputHandler); only a plain digit picks a hotbar slot.
        for (int slot = 0; slot < EditorHudHotbar.SLOTS && !control; slot++) {
            if (input.isKeyPressed(slot == 9 ? GLFW_KEY_0 : GLFW_KEY_1 + slot)) selectSlot(slot);
        }
        // Target the editing canvas for the current composition depth.
        if (controller.depth() == EditorHierarchyDepth.WORLD) {
            if (controller.focusRegion() != EditorFocusRegion.WORLD_CANVAS) controller.focusRegion(EditorFocusRegion.WORLD_CANVAS);
        } else {
            focusWorkbench();
        }
        if (!pad.connected()) return false;
        if (pad.pressed(MENU)) { finishPendingEdits(); openMenu(); return true; }
        if (pad.pressed(NORTH)) { finishPendingEdits(); openLibrary(); return true; }
        if (pad.pressed(VIEW)) { finishPendingEdits(); openWheel(true); return true; }
        if (controller.canvas().active()) { updateGesturePad(); return false; }
        if (controller.groundBrush().active()) { EditorGroundHud.updatePad(this, () -> moveCursorByPad(false)); return false; }
        boolean rings = controller.spawnEditMode() == EditorSpawnEditMode.RINGS && controller.depth() == EditorHierarchyDepth.WORLD;
        if (pad.pressed(LB)) { if (rings) controller.nextRingTool(-1); else cycleBrush(-1); }
        if (pad.pressed(RB)) { if (rings) controller.nextRingTool(1); else cycleBrush(1); }
        if (pad.pressed(RT)) { if (controller.isSpawnEditing()) act(Action.ADD_TO_SELECTION); else descend(); }
        if (controller.depth() == EditorHierarchyDepth.WORLD) {
            if (pad.pressed(LT)) { act(Action.PICK_ANYTHING); pad.consumeHeld(); }
            if (pad.pressed(EAST)) act(Action.CLEAR_REGION);
        } else if (pad.pressed(LT) || pad.pressed(EAST)) act(Action.ASCEND);
        if (pad.pressed(L3)) act(Action.TOGGLE_LAYER);
        if (pad.pressed(R3)) act(Action.TOGGLE_COLLISION_OVERLAY);
        // A South held through a zoom must not paint the new view's first cell.
        if (settleDepth()) return false;
        if (controller.depth() == EditorHierarchyDepth.WORLD) updateWorldPad(level);
        else updateWorkbenchPad();
        return false;
    }

    private void selectSlot(int slot) {
        if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS && controller.depth() == EditorHierarchyDepth.WORLD) {
            var tools = com.openggf.editor.canvas.RingTool.values();
            if (slot < tools.length) controller.setRingTool(tools[slot]);
            return;
        }
        hotbar.select(kind(), slot);
        applyBrush(kind(), hotbar.value(kind()));
    }

    /** While something is held or being drawn the pad steers it and nothing else. */
    private void updateGesturePad() {
        var canvas = controller.canvas();
        if (pad.held(RT) != padFree) { padFree = pad.held(RT); canvas.setFree(padFree); }
        if (canvas.gesture() == com.openggf.editor.canvas.EditorCanvas.Gesture.RINGS) {
            if (pad.repeated(LB)) act(Action.RING_SPACING_DOWN);
            if (pad.repeated(RB)) act(Action.RING_SPACING_UP);
        }
        if (pad.pressed(EAST)) { padGesture = false; controller.cancelGesture(); pad.consumeHeld(); return; }
        moveCursorByPad(canvas.ringTool() == com.openggf.editor.canvas.RingTool.ARC
                && canvas.gesture() == com.openggf.editor.canvas.EditorCanvas.Gesture.RINGS);
        if (padGesture && !pad.held(SOUTH)) {
            padGesture = false;
            if (controller.releaseGesture()) act(Action.APPLY_PRIMARY_ACTION);
        } else if (!padGesture && pad.pressed(SOUTH)) act(Action.APPLY_PRIMARY_ACTION);
    }

    /** Stick and D-pad steer the world cursor; {@code bending} gives D-pad up and down to the arc. */
    private void moveCursorByPad(boolean bending) {
        float[] left = pad.leftStick(), right = pad.rightStick();
        float speed = CURSOR_SPEED * curve(left);
        float fast = FAST_CURSOR_SPEED * curve(right);
        cursorRemainderX += left[0] * speed + right[0] * fast;
        cursorRemainderY += left[1] * speed + right[1] * fast;
        int dx = (int) cursorRemainderX, dy = (int) cursorRemainderY;
        cursorRemainderX -= dx;
        cursorRemainderY -= dy;
        if (dx != 0 || dy != 0) { controller.moveWorldCursor(dx, dy); controller.placeOnGrid(); }
        int stepX = 0, stepY = 0;
        if (pad.repeated(DPAD_LEFT)) stepX--;
        if (pad.repeated(DPAD_RIGHT)) stepX++;
        if (pad.repeated(DPAD_UP)) stepY--;
        if (pad.repeated(DPAD_DOWN)) stepY++;
        if (bending && stepY != 0) {
            controller.changeRingBend(-stepY);
            stepY = 0;
        }
        if (stepX != 0 || stepY != 0) {
            controller.stepWorldCursor(stepX, stepY);
            controller.placeOnGrid();
        }
    }

    private void updateWorldPad(MutableLevel level) {
        moveCursorByPad(false);
        if (pad.pressed(WEST)) act(Action.PERFORM_EYEDROP);
        if (controller.isSpawnEditing()) {
            if (pad.pressed(SOUTH)) {
                finishPendingEdits();
                padGesture = true;
                padFree = false;
                controller.canvas().setFree(false);
                controller.canvas().press(controller.worldCursor().x(), controller.worldCursor().y(), false);
            }
            return;
        }
        if (pad.pressed(SOUTH)) {
            finishPendingEdits();
            stroke = new PadStroke(level, controller.activeLayer());
        }
        if (stroke != null && pad.held(SOUTH)) {
            Integer brush = controller.selectedBlockIndex();
            if (brush == null) {
                controller.setStatus(UiMessages.text("editor.editor_hud.choose_a_block_from_the_library_first_12zdjb5"));
                stroke = null;
            } else {
                EditorCursorState cursor = controller.worldCursor();
                int size = level.getBlockPixelSize();
                stroke.paint(Math.floorDiv(cursor.x(), size), Math.floorDiv(cursor.y(), size), brush);
            }
        }
        if (stroke != null && !pad.held(SOUTH)) {
            finishPendingEdits();
            contentChanged = true;
        }
    }

    private void updateWorkbenchPad() {
        int dx = pad.navX(), dy = pad.navY();
        if (dx != 0 || dy != 0) controller.moveActiveSelection(dx, dy);
        int cell = controller.depth() == EditorHierarchyDepth.BLOCK
                ? controller.selectedBlockCellY() << 8 | controller.selectedBlockCellX()
                : controller.selectedChunkCellY() << 8 | controller.selectedChunkCellX();
        if (pad.pressed(SOUTH) || (pad.held(SOUTH) && cell != paintedCell)) {
            act(Action.APPLY_PRIMARY_ACTION);
            paintedCell = cell;
        }
        if (!pad.held(SOUTH)) paintedCell = -1;
        if (pad.pressed(WEST)) act(Action.PERFORM_EYEDROP);
    }

    /** Edits the block or chunk under the cursor. */
    private void descend() {
        // The controller enters a chunk only with a chunk selected; the hotbar's brush counts.
        if (controller.depth() == EditorHierarchyDepth.BLOCK && controller.selection().selectedChunk() == null
                && currentBrush(LibraryKind.CHUNK) >= 0) {
            applyBrush(LibraryKind.CHUNK, currentBrush(LibraryKind.CHUNK));
        }
        act(Action.DESCEND);
    }

    /** Changing focus commits pending edits, so it is only set when it differs. */
    private void focusWorkbench() {
        EditorFocusRegion region = controller.depth() == EditorHierarchyDepth.BLOCK
                ? EditorFocusRegion.BLOCK_PANE : EditorFocusRegion.CHUNK_PANE;
        if (controller.focusRegion() != region) controller.focusRegion(region);
    }

    /** Swallows held pad controls when the hierarchy depth changed; true if it did. */
    private boolean settleDepth() {
        EditorHierarchyDepth depth = controller.depth();
        if (depth == lastDepth) return false;
        lastDepth = depth;
        paintedCell = -1;
        pad.consumeHeld();
        return true;
    }

    /** Leaves a sheet, wheel or menu; whatever closed it stays swallowed until released. */
    void closeModal() {
        modal = Modal.NONE;
        pad.consumeHeld();
    }

    /** Ignores where the pointer already rests when a sheet, wheel or menu opens. */
    private void notePointer() {
        lastPointerX = pointerX;
        lastPointerY = pointerY;
    }

    private static float curve(float[] stick) {
        float magnitude = (float) Math.hypot(stick[0], stick[1]);
        return magnitude <= 0 ? 0 : magnitude;
    }

    // ------------------------------------------------------------------ library

    /** Opens at what is being placed; rings need no brush, so there it offers objects. */
    void openLibrary() {
        LibraryKind kind = kind();
        openLibrary(kind != LibraryKind.NONE ? kind : controller.objectPaletteOrNull() == null ? LibraryKind.BLOCK : LibraryKind.OBJECT);
    }

    void openStamps() {
        finishPendingEdits();
        if (controller.depth() != EditorHierarchyDepth.WORLD) {
            controller.setStatus(UiMessages.text("editor.level_editor_controller.paste_regions_in_world_view_v98rvk"));
            return;
        }
        openLibrary(LibraryKind.STAMP);
    }

    private void openLibrary(LibraryKind kind) {
        library.open(kind);
        notePointer();
        modal = Modal.LIBRARY;
    }

    /** Takes an entry from the library in hand, changing tools where it needs another. */
    void choose(LibraryKind kind, int value) {
        closeModal();
        if (value == EditorLibrary.DRAW_NEW) { controller.pictures().drawNewSprite(); return; }
        if (kind == LibraryKind.STAMP) {
            try { controller.shelf().place(library.stamp(value)); }
            catch (IllegalStateException refused) { controller.setStatus(refused.getMessage()); }
            return;
        }
        if (kind == LibraryKind.BLOCK && controller.isSpawnEditing()) setMode(EditorSpawnEditMode.TILES);
        if (kind == LibraryKind.OBJECT && controller.spawnEditMode() != EditorSpawnEditMode.OBJECTS) setMode(EditorSpawnEditMode.OBJECTS);
        hotbar.put(kind, value);
        applyBrush(kind, value);
    }

    // ------------------------------------------------------------------ wheel

    void openWheel(boolean byHold) { openWheel(byHold, false); }

    /** The second wheel: what is hidden from the view and what is locked in place. */
    void openReachWheel() { finishPendingEdits(); openWheel(false, true); }

    private void openWheel(boolean byHold, boolean reach) {
        reachWheel = reach;
        wheelItems = wheelItems();
        // Nothing is chosen until the stick, arrows or pointer pick a tool, so a stray tap is harmless.
        wheelSlot = -1;
        notePointer();
        wheelChosenByStick = false;
        wheelOpenedByHold = byHold;
        modal = Modal.WHEEL;
    }

    private void updateWheel(InputHandler input, boolean click) {
        wheelItems = wheelItems();
        int count = wheelItems.size();
        float[] stick = pad.leftStick();
        if (Math.hypot(stick[0], stick[1]) > .6) {
            double angle = Math.atan2(stick[0], -stick[1]);
            wheelSlot = Math.floorMod((int) Math.round(angle / (2 * Math.PI / count)), count);
            wheelChosenByStick = true;
        }
        int rotate = 0;
        if (pad.repeated(DPAD_LEFT) || MenuInput.left(input)) rotate--;
        if (pad.repeated(DPAD_RIGHT) || MenuInput.right(input)) rotate++;
        if (pad.pressed(DPAD_UP) || MenuInput.up(input)) wheelSlot = 0;
        if (pad.pressed(DPAD_DOWN) || MenuInput.down(input)) wheelSlot = count / 2;
        if (rotate != 0) wheelSlot = wheelSlot < 0 ? (rotate > 0 ? 0 : count - 1) : Math.floorMod(wheelSlot + rotate, count);
        Hit hit = hitAt(Modal.WHEEL);
        if (hit != null && hit.kind() == HIT_WHEEL && (pointerMoved() || click)) wheelSlot = hit.index();
        boolean released = pad.released(VIEW) && wheelOpenedByHold && wheelChosenByStick;
        if (pad.released(VIEW) && !wheelChosenByStick) wheelOpenedByHold = false;
        boolean chosen = wheelSlot >= 0 && wheelSlot < count;
        if (chosen && (pad.pressed(SOUTH) || MenuInput.accept(input) || released
                || (click && hit != null && hit.kind() == HIT_WHEEL))) {
            useTool();
            return;
        }
        if (pad.pressed(EAST) || pad.pressed(VIEW) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_Q)
                || reachWheel && input.isKeyPressed(GLFW_KEY_X) || (click && hit == null)) {
            closeModal();
        }
    }

    private void useTool() {
        if (wheelSlot < 0 || wheelSlot >= wheelItems.size()) return;
        if (!wheelItems.get(wheelSlot).stays()) closeModal();
        attempt(wheelItems.get(wheelSlot).action());
        contentChanged = true;
    }

    /** What each kind of thing in the level view is called. */
    static String name(EditorReach.Kind kind) {
        return switch (kind) {
            case OBJECTS -> UiMessages.text("editor.editor_hud.objects_2z9is");
            case RINGS -> UiMessages.text("editor.editor_hud.rings_1b0ieb");
            case MARKS -> UiMessages.text("editor.canvas.wheel.marks");
        };
    }

    private List<WheelItem> reachItems() {
        var reach = controller.reach();
        var items = new ArrayList<WheelItem>(5);
        items.add(controller.placementSelection().isEmpty() && controller.canvas().lockedHere() != null
                ? new WheelItem(UiMessages.text("editor.canvas.wheel.unlock"), UiMessages.text("editor.canvas.wheel.unlock_detail"), () -> act(Action.TOGGLE_LOCK))
                : new WheelItem(UiMessages.text("editor.canvas.wheel.lock"), UiMessages.text("editor.canvas.wheel.lock_detail"), () -> act(Action.TOGGLE_LOCK)));
        for (var kind : EditorReach.Kind.values()) {
            if (kind == EditorReach.Kind.MARKS && controller.levelMarks() == null) continue;
            items.add(new WheelItem(name(kind), UiMessages.text(reach.shows(kind) ? "editor.canvas.wheel.shown" : "editor.canvas.wheel.hidden"), () -> act(switch (kind) {
                case OBJECTS -> Action.SHOW_OR_HIDE_OBJECTS;
                case RINGS -> Action.SHOW_OR_HIDE_RINGS;
                case MARKS -> Action.SHOW_OR_HIDE_MARKS;
            }), true));
        }
        items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.bring_back"), UiMessages.text("editor.canvas.wheel.bring_back_detail"), () -> act(Action.BRING_EVERYTHING_BACK)));
        return List.copyOf(items);
    }

    List<WheelItem> wheelItems() {
        if (reachWheel) return reachItems();
        List<WheelItem> items = new ArrayList<>(8);
        items.add(new WheelItem(UiMessages.text("editor.editor_hud.undo_1klxg"), UiMessages.text("editor.editor_hud.last_edit_1tgvghg"), () -> act(Action.UNDO)));
        items.add(new WheelItem(UiMessages.text("editor.editor_hud.redo_1iiam"), "", () -> act(Action.REDO)));
        if (controller.selectedObjectSpawn() != null) items.add(new WheelItem(UiMessages.text("editor.editor_hud.properties_hnic7n"), UiMessages.text("editor.editor_hud.named_fields_blmtuo"), this::openProperties));
        if (controller.depth() == EditorHierarchyDepth.BLOCK) {
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.flip_h_yugp6d"), UiMessages.text("editor.editor_hud.this_cell_mwizr8"), () -> act(Action.TOGGLE_H_FLIP)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.flip_v_yugp6r"), UiMessages.text("editor.editor_hud.this_cell_mwizr8"), () -> act(Action.TOGGLE_V_FLIP)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.solid_1bo3gr"), UiMessages.text("editor.editor_hud.cycle_131l8m"), () -> act(Action.CYCLE_COLLISION_MODE)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.shape_1pi2zpo"), UiMessages.text("editor.editor_hud.height_map_1ll9ssj"), () -> act(Action.INCREMENT_SOLID_TILE_INDEX)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.shape_1pi2zpq"), UiMessages.text("editor.editor_hud.height_map_1ll9ssj"), () -> act(Action.DECREMENT_SOLID_TILE_INDEX)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.erase_140o7a"), UiMessages.text("editor.editor_hud.empty_chunk_mql396"), () -> act(Action.ERASE_SELECTION)));
            paintItem(items);
        } else if (controller.depth() == EditorHierarchyDepth.CHUNK) {
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.flip_h_yugp6d"), UiMessages.text("editor.editor_hud.pattern_eg3hio"), () -> act(Action.TOGGLE_H_FLIP)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.flip_v_yugp6r"), UiMessages.text("editor.editor_hud.pattern_eg3hio"), () -> act(Action.TOGGLE_V_FLIP)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.palette_ebfv4r"), UiMessages.text("editor.editor_hud.next_line_1gb171d"), () -> act(Action.CYCLE_PATTERN_PALETTE)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.priority_1gtpq6c"), UiMessages.text("editor.editor_hud.high_low_187l4lj"), () -> act(Action.TOGGLE_PATTERN_PRIORITY)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.erase_140o7a"), UiMessages.text("editor.editor_hud.blank_129gdw"), () -> act(Action.ERASE_SELECTION)));
            paintItem(items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.back_187if"), UiMessages.text("editor.editor_hud.to_block_iad9e0"), () -> act(Action.ASCEND)));
        } else if (controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS) {
            placementItems(items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.flip_1azrh"), UiMessages.text("editor.editor_hud.selected_krx2nv"), () -> act(Action.TOGGLE_H_FLIP)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.rings_1b0ieb"), UiMessages.text("editor.editor_hud.mode_1firn"), () -> setMode(EditorSpawnEditMode.RINGS)));
            items.add(reachItem());
        } else if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS) {
            placementItems(items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.terrain_3zm3o5"), UiMessages.text("editor.editor_hud.mode_1firn"), () -> setMode(EditorSpawnEditMode.TILES)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.objects_2z9is"), UiMessages.text("editor.editor_hud.mode_1firn"), () -> setMode(EditorSpawnEditMode.OBJECTS)));
            items.add(reachItem());
            items.add(playtestItem());
        } else if (controller.groundBrush().active()) {
            EditorGroundHud.wheelItems(this, items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.collision_1scywwi"), onOff(controller.isCollisionOverlayEnabled()),
                    () -> act(Action.TOGGLE_COLLISION_OVERLAY)));
            items.add(reachItem());
            items.add(playtestItem());
        } else {
            EditorGroundHud.wheelItems(this, items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.layer_17kv1t"), (controller.activeLayer() == 0 ? UiMessages.text("editor.editor_hud.fg_bg_1v53zhi") : UiMessages.text("editor.editor_hud.bg_fg_8fiuou")),
                    () -> act(Action.TOGGLE_LAYER)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.collision_1scywwi"), onOff(controller.isCollisionOverlayEnabled()),
                    () -> act(Action.TOGGLE_COLLISION_OVERLAY)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.path_1h5qd"), controller.collisionPath().name().startsWith("P") ? "A > B" : "B > A",
                    () -> act(Action.TOGGLE_COLLISION_PATH)));
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.erase_140o7a"), UiMessages.text("editor.editor_hud.empty_block_mq3pwa"), () -> act(Action.ERASE_SELECTION)));
            paintItem(items);
            items.add(new WheelItem(UiMessages.text("editor.editor_hud.objects_2z9is"), UiMessages.text("editor.editor_hud.mode_1firn"), () -> setMode(EditorSpawnEditMode.OBJECTS)));
            items.add(stampItem(controller.regionSelection() != null));
            items.add(reachItem());
            items.add(playtestItem());
        }
        return List.copyOf(items);
    }

    private WheelItem reachItem() {
        return new WheelItem(UiMessages.text("editor.canvas.wheel.reach"), UiMessages.text("editor.canvas.wheel.reach_detail"), this::openReachWheel);
    }

    /** Paints the terrain here pixel by pixel, where that can be done. */
    private void paintItem(List<WheelItem> items) {
        if (controller.pictures().paintsGround())
            items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.paint"), UiMessages.text("editor.canvas.wheel.paint_detail"), controller.pictures()::paintGround));
    }

    /** What to do with the thing under the cursor or everything selected. */
    private void placementItems(List<WheelItem> items) {
        switch (controller.pictures().kind(controller.objectInQuestion())) {
            case SPRITE -> items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.edit_sprite"), UiMessages.text("editor.canvas.wheel.edit_sprite_detail"), () -> act(Action.EDIT_PICTURE)));
            case LOOK -> items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.change_look"), UiMessages.text("editor.canvas.wheel.change_look_detail"), () -> act(Action.EDIT_PICTURE)));
            case NONE -> { }
        }
        items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.pick_up"), UiMessages.text("editor.canvas.wheel.and_move"), () -> act(Action.GRAB_SELECTION)));
        items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.duplicate"), UiMessages.text("editor.canvas.wheel.and_place"), this::carryCopy));
        items.add(new WheelItem(UiMessages.text("editor.editor_hud.delete_xskn2j"), "", () -> act(Action.DELETE_SPAWN)));
        items.add(new WheelItem(UiMessages.text("editor.canvas.wheel.box"), UiMessages.text("editor.canvas.wheel.box_detail"), () -> act(Action.BOX_SELECT)));
        items.add(stampItem(!controller.placementSelection().isEmpty()));
    }

    /** With something selected it becomes a stamp; otherwise the stamps already made are offered. */
    private WheelItem stampItem(boolean selected) {
        return selected ? new WheelItem(UiMessages.text("editor.canvas.wheel.save_stamp"), UiMessages.text("editor.canvas.wheel.save_stamp_detail"), () -> act(Action.SAVE_STAMP))
                : new WheelItem(UiMessages.text("editor.canvas.library.stamps"), UiMessages.text("editor.canvas.wheel.stamps_detail"), this::openStamps);
    }

    private void carryCopy() {
        finishPendingEdits();
        try { controller.grabSelection(true); }
        catch (IllegalStateException nothing) { controller.setStatus(nothing.getMessage()); }
    }

    private WheelItem playtestItem() {
        for (EditorCommandPalette.WorkflowCommand command : allHostCommands()) {
            if (command.kind() == EditorCommandPalette.WorkflowKind.PLAYTEST) {
                return new WheelItem(UiMessages.text("editor.editor_hud.playtest_w5m8km"), UiMessages.text("editor.editor_hud.from_here_xialqe"), command.command().action());
            }
        }
        return new WheelItem(UiMessages.text("editor.editor_hud.save_1j2ql"), UiMessages.text("editor.editor_hud.project_mexp15"), () -> act(Action.SAVE));
    }

    private void setMode(EditorSpawnEditMode mode) {
        finishPendingEdits();
        try {
            controller.setSpawnEditMode(mode);
        } catch (IllegalStateException | IllegalArgumentException failure) {
            controller.setStatus(failure.getMessage());
        }
    }

    private static String onOff(boolean on) { return (on ? UiMessages.text("editor.editor_hud.on_off_ywxsc") : UiMessages.text("editor.editor_hud.off_on_1mb4nyq")); }

    void openSettings() {
        if (controller.projects() == null || controller.projects().document() == null) {
            controller.setStatus(UiMessages.text("editor.editor_hud.open_or_create_an_authored_project_to_edit_level_settin_1lelfb")); return;
        }
        finishPendingEdits(); settingsIndex = 0; modal = Modal.SETTINGS; notePointer(); pad.consumeHeld();
    }

    /** What the pointer does on a field sheet: the row it moved onto or -1, a step for its value, and a click beside the sheet. */
    private record FieldPointer(int row, int step, boolean outside) { }

    private FieldPointer fieldPointer(InputHandler input, boolean click) {
        Hit hit = hitAt(modal);
        int arrow = hit == null ? 0 : hit.kind() == HIT_LESS ? -1 : hit.kind() == HIT_MORE ? 1 : 0;
        boolean onRow = arrow != 0 || hit != null && hit.kind() == HIT_ROW, moved = pointerMoved();
        boolean step = arrowRepeat.pulse(arrow, tick, arrow != 0 && input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT), arrow != 0 && click);
        return new FieldPointer(onRow && (moved || click) ? hit.index() : -1, step ? arrow : 0, click && hit == null);
    }

    private void stepField(int direction) {
        try {
            if (modal == Modal.SETTINGS) controller.projects().stepSetting(settingsIndex, direction);
            else if (!controller.selectedGizmoFields().isEmpty()) controller.stepSelectedGizmoProperty(propertyIndex, direction);
            else controller.stepSelectedObjectProperty(propertyIndex, direction);
            contentChanged = true;
        } catch (IllegalArgumentException | IllegalStateException refused) { controller.setStatus(refused.getMessage()); }
    }

    private void updateSettings(InputHandler input, boolean click) {
        var workspace = controller.projects();
        if (workspace == null || workspace.document() == null) { closeModal(); return; }
        int dy = pad.navY() + (MenuInput.down(input) ? 1 : 0) - (MenuInput.up(input) ? 1 : 0)
                - MouseWheel.of(input).notches();
        int dx = pad.navX() + (MenuInput.right(input) ? 1 : 0) - (MenuInput.left(input) ? 1 : 0);
        var pointer = fieldPointer(input, click);
        if (pointer.row() >= 0) settingsIndex = pointer.row();
        settingsIndex = Math.floorMod(settingsIndex + Integer.signum(dy), workspace.settingsRows().size());
        dx = dx != 0 ? Integer.signum(dx) : pointer.step();
        if (dx != 0) stepField(dx);
        if (pad.pressed(EAST) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_F3) || pointer.outside()) closeModal();
    }

    /** Shows the whole level at once, to look at it or to go somewhere else in it. */
    void openOverview() {
        if (controller.currentLevel() == null) return;
        finishPendingEdits();
        // Going somewhere means the level view, whatever part of a block was open.
        while (controller.depth() != EditorHierarchyDepth.WORLD) controller.ascend();
        modal = Modal.OVERVIEW;
        notePointer();
        pad.consumeHeld();
        overview.open();
    }

    double pointerX() { return pointerX; }
    double pointerY() { return pointerY; }

    void openPalette() { finishPendingEdits(); modal = Modal.PALETTE; pad.consumeHeld(); }

    /** The strengths from 0 to 7 the chosen colour has now. */
    private int[] paletteSteps() {
        var rgb = controller.currentLevel().getPalette(paletteCell / 16).getColor(paletteCell % 16);
        return new int[] {(Byte.toUnsignedInt(rgb.r) * 7 + 127) / 255, (Byte.toUnsignedInt(rgb.g) * 7 + 127) / 255,
                (Byte.toUnsignedInt(rgb.b) * 7 + 127) / 255};
    }

    private void setPaletteStrength(int strength) {
        int[] steps = paletteSteps();
        if (steps[paletteComponent] == strength) return;
        steps[paletteComponent] = strength;
        try { controller.editPaletteColor(paletteCell / 16, paletteCell % 16, steps[0], steps[1], steps[2]); contentChanged = true; }
        catch (IllegalArgumentException invalid) { controller.setStatus(invalid.getMessage()); }
    }

    private void updatePalette(InputHandler input, boolean click) {
        int dy = pad.navY(), dx = pad.navX();
        if (MenuInput.up(input)) dy--;
        if (MenuInput.down(input)) dy++;
        if (MenuInput.left(input)) dx--;
        if (MenuInput.right(input)) dx++;
        paletteComponent = Math.floorMod(paletteComponent + dy, 3);
        if (pad.repeated(LB) || input.isKeyPressed(GLFW_KEY_PAGE_UP)) paletteCell = Math.floorMod(paletteCell - 1, 64);
        if (pad.repeated(RB) || input.isKeyPressed(GLFW_KEY_PAGE_DOWN)) paletteCell = (paletteCell + 1) % 64;
        if (dx != 0) setPaletteStrength(Math.floorMod(paletteSteps()[paletteComponent] + Integer.signum(dx), 8));
        Hit hit = click ? hitAt(Modal.PALETTE) : null;
        if (hit != null && hit.kind() == HIT_SWATCH) paletteCell = hit.index();
        else if (hit != null && hit.kind() == HIT_ROW) paletteComponent = hit.index();
        else if (hit != null && hit.kind() == HIT_STRENGTH) {
            paletteComponent = hit.index() / 8;
            // The bar already lit last goes out again, so none at all can be chosen as well.
            int strength = hit.index() % 8 + 1;
            setPaletteStrength(paletteSteps()[paletteComponent] == strength ? strength - 1 : strength);
        }
        if (pad.pressed(EAST) || MenuInput.back(input) || click && hit == null) closeModal();
    }

    void openProperties() {
        finishPendingEdits();
        if (controller.selectedObjectSpawn() == null) { controller.setStatus(UiMessages.text("editor.editor_hud.pick_an_object_before_opening_properties_oe7u8f")); return; }
        propertyIndex = 0;
        modal = Modal.PROPERTIES;
        notePointer();
        pad.consumeHeld();
    }

    private void updateProperties(InputHandler input, boolean click) {
        if (controller.selectedObjectSpawn() == null) { closeModal(); return; }
        var fields = controller.selectedObjectProperties().editableFields();
        var gizmoFields = controller.selectedGizmoFields();
        int dy = pad.navY(), dx = pad.navX();
        if (MenuInput.up(input)) dy--;
        if (MenuInput.down(input)) dy++;
        dy -= MouseWheel.of(input).notches();
        if (MenuInput.left(input)) dx--;
        if (MenuInput.right(input)) dx++;
        var pointer = fieldPointer(input, click);
        if (pointer.row() >= 0) propertyIndex = pointer.row();
        propertyIndex = Math.floorMod(propertyIndex + dy, gizmoFields.isEmpty() ? fields.size() : gizmoFields.size());
        dx = dx != 0 ? Integer.signum(dx) : pointer.step();
        if (dx == 0 && !gizmoFields.isEmpty() && (pad.pressed(SOUTH) || MenuInput.accept(input))) dx = 1;
        if (dx != 0) stepField(dx);
        if (pad.pressed(EAST) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_F2) || pointer.outside()) closeModal();
    }

    // ------------------------------------------------------------------ menu

    /**
     * The menu's front page: the handful of commands an author reaches for (resume, save, the two
     * playtests, the level pages, projects) and the way out of the editor. Every other command sits
     * one row further in, on {@link #openCommandSheet the command sheet}.
     */
    void openMenu() {
        EditorCommandPalette palette = EditorCommandPalette.forController(controller);
        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem(UiMessages.text("editor.editor_hud.resume_14fc571"), "Esc", new PadCap(Glyph.EAST, ""), () -> { }));
        items.add(new MenuItem(UiMessages.text("editor.menu.main.save"), "Ctrl+S", () -> act(Action.SAVE)));
        for (EditorCommandPalette.HostCommand command : palette.extraCommands(EditorCommandPalette.Group.PLAYTEST)) {
            items.add(new MenuItem(command.label(), command.shortcut(), command.action()));
        }
        // The guided tour's last step sends people here for it. A Sonic CD project is exported instead.
        var project = controller.projects() == null ? null : controller.projects().document();
        if (project != null && project.nativeSource() == null)
            items.add(new MenuItem(UiMessages.text("share.menu.command"), "", controller.projects()::shareLevel));
        items.add(new MenuItem(UiMessages.text("editor.menu.main.group.level"), "", null));
        items.add(new MenuItem(UiMessages.text("editor.overview.title"), "W", this::openOverview));
        items.add(new MenuItem(UiMessages.text("editor.editor_hud.library_ua1q57"), "Tab", new PadCap(Glyph.NORTH, ""), this::openLibrary));
        items.add(new MenuItem(UiMessages.text("editor.editor_hud.object_properties_1cbq7pw"), "F2", this::openProperties));
        items.add(new MenuItem(UiMessages.text("editor.editor_hud.level_settings_q9wkm7"), "F3", this::openSettings));
        items.add(new MenuItem(UiMessages.text("editor.editor_hud.level_palette_genesis_colors_1xpy33u"), "", this::openPalette));
        for (EditorCommandPalette.HostCommand command : palette.extraCommands(EditorCommandPalette.Group.EDITOR)) {
            items.add(new MenuItem(command.label(), command.shortcut(), command.action()));
        }
        items.add(new MenuItem(UiMessages.text("editor.menu.main.group.more"), "", null));
        if (controller.projects() != null) {
            var projects = controller.projects();
            if (projects.document() != null) {
                items.add(new MenuItem(UiMessages.text("editor.welcome.check.menu_label"), "", projects::openLevelCheck));
            }
            items.add(new MenuItem(
                    UiMessages.text(projects.playtestTrail().isVisible()
                            ? "editor.welcome.trail.toggle_on" : "editor.welcome.trail.toggle_off"),
                    "", projects.playtestTrail()::toggleVisible));
            var tour = projects.tour();
            if (tour.isActive()) {
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_skip"), "Alt+Right", tour::skipStep));
                if (tour.canGoBack()) {
                    items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_back"), "Alt+Left", tour::previousStep));
                }
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_pause"), "", tour::pause));
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_replay"), "", tour::replay));
            } else if (tour.isPaused()) {
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_resume"), "", tour::resume));
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_replay"), "", tour::replay));
            } else {
                items.add(new MenuItem(UiMessages.text("editor.welcome.tour.menu_replay"), "", tour::replay));
            }
            items.add(new MenuItem(UiMessages.text("editor.welcome.hub.title"), "", projects::openHub));
            items.add(new MenuItem(UiMessages.text("editor.menu.main.projects"), "", projects::openMenu));
        }
        items.add(new MenuItem(UiMessages.text("editor.menu.main.all_commands"), "", this::openCommandSheet));
        if (palette.exitAction() != null) {
            items.add(new MenuItem(UiMessages.text("editor.menu.main.exit"), "", palette.exitAction()));
        }
        showMenu(items, false);
    }

    /**
     * Every command as a captioned sheet built from the authored descriptors
     * ({@link EditorCommandPalette#descriptors}): each command once, in its group, with the
     * keyboard shortcut the editor really binds (or, on a pad, the pad control the HUD binds).
     * Continuous panning is a held control, not a menu command. Back returns to the front page.
     */
    void openCommandSheet() {
        List<MenuItem> items = new ArrayList<>();
        Runnable exit = EditorCommandPalette.forController(controller).exitAction();
        for (EditorCommandPalette.Group group : EditorCommandPalette.Group.values()) {
            List<MenuItem> rows = new ArrayList<>();
            if (group == EditorCommandPalette.Group.EDITOR) {
                rows.add(new MenuItem(UiMessages.text("editor.editor_hud.object_properties_1cbq7pw"), "F2", this::openProperties));
                rows.add(new MenuItem(UiMessages.text("editor.editor_hud.level_settings_q9wkm7"), "F3", this::openSettings));
                rows.add(new MenuItem(UiMessages.text("editor.editor_hud.level_palette_genesis_colors_1xpy33u"), "", this::openPalette));
                rows.add(new MenuItem(UiMessages.text("editor.editor_hud.library_ua1q57"), "Tab", new PadCap(Glyph.NORTH, ""), this::openLibrary));
            }
            for (EditorCommandPalette.Descriptor descriptor : EditorCommandPalette.descriptors()) {
                if (descriptor.group() != group) continue;
                Action action = descriptor.action();
                rows.add(new MenuItem(descriptor.label(), descriptor.shortcut(), PAD_CAPS.get(action), () -> act(action)));
            }
            addHostCommands(rows, group);
            if (group == EditorCommandPalette.Group.PROJECT && exit != null) {
                rows.add(new MenuItem(UiMessages.text("editor.menu.main.exit"), "", exit));
            }
            if (rows.isEmpty()) continue;
            items.add(new MenuItem(group.caption(), "", null));
            items.addAll(rows);
        }
        showMenu(items, true);
    }

    private void showMenu(List<MenuItem> items, boolean sheet) {
        menuItems = List.copyOf(items);
        menuSheet = sheet;
        menuIndex = 0;
        while (menuIndex < menuItems.size() - 1 && menuItems.get(menuIndex).header()) menuIndex++;
        menuScroll = 0;
        notePointer();
        modal = Modal.MENU;
    }

    /** Workflow commands from the host (workspaces, playtest, projects, import) close their group. */
    private void addHostCommands(List<MenuItem> items, EditorCommandPalette.Group group) {
        for (EditorCommandPalette.HostCommand command : EditorCommandPalette.forController(controller).extraCommands(group)) {
            items.add(new MenuItem(command.label(), command.shortcut(), command.action()));
        }
    }

    private void updateMenu(InputHandler input, boolean click) {
        int dy = pad.navY() - MouseWheel.of(input).notches();
        if (MenuInput.up(input)) dy--;
        if (MenuInput.down(input)) dy++;
        if (pad.repeated(LB) || input.isKeyPressed(GLFW_KEY_PAGE_UP)) dy -= 8;
        if (pad.repeated(RB) || input.isKeyPressed(GLFW_KEY_PAGE_DOWN)) dy += 8;
        if (dy != 0) moveMenu(dy);
        Hit hit = hitAt(Modal.MENU);
        if (hit != null && hit.kind() == HIT_MENU && pointerMoved() && !menuItems.get(hit.index()).header()) {
            menuIndex = hit.index();
        }
        boolean clicked = click && hit != null && hit.kind() == HIT_MENU;
        if (clicked && menuItems.get(hit.index()).header()) return;
        if (clicked) menuIndex = hit.index();
        if (pad.pressed(SOUTH) || MenuInput.accept(input) || clicked) {
            runMenuItem();
            return;
        }
        if (menuSheet && (pad.pressed(EAST) || MenuInput.back(input))) {
            leaveMenu();
            return;
        }
        if (pad.pressed(EAST) || pad.pressed(MENU) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_F1)
                || (click && hit == null)) {
            closeModal();
        }
    }

    /** A command that cannot be carried out says why, and the project stays open as it is. */
    private void attempt(Runnable command) {
        try { command.run(); }
        catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException | java.io.UncheckedIOException
                | com.openggf.game.modzone.ModZoneRegistrationException refused) {
            LOGGER.log(java.util.logging.Level.WARNING, "Editor command refused", refused);
            String reason = refused.getMessage();
            controller.setStatus(reason == null || reason.isBlank() ? UiMessages.text("editor.hud.command_failed") : reason);
        }
    }

    private void runMenuItem() {
        MenuItem item = menuItems.get(menuIndex);
        closeModal();
        if (!item.header()) attempt(item.action());
        contentChanged = true;
    }

    /** Back: from the full command sheet to the front page, from there to the level. */
    private void leaveMenu() {
        if (menuSheet) { openMenu(); pad.consumeHeld(); }
        else closeModal();
    }

    private void moveMenu(int delta) {
        int count = menuItems.size();
        int target = Math.max(0, Math.min(count - 1, menuIndex + delta));
        int step = Integer.signum(delta);
        while (target > 0 && target < count - 1 && menuItems.get(target).header()) target += step;
        if (menuItems.get(target).header()) target = menuIndex;
        menuIndex = target;
    }

    private List<EditorCommandPalette.WorkflowCommand> allHostCommands() {
        return EditorCommandPalette.forController(controller).extraWorkflowCommands();
    }

    // ------------------------------------------------------------------ brushes

    LibraryKind kind() {
        if (controller.depth() == EditorHierarchyDepth.BLOCK) return LibraryKind.CHUNK;
        if (controller.depth() == EditorHierarchyDepth.CHUNK) return LibraryKind.PATTERN;
        if (controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS)
            return controller.objectPaletteOrNull() == null ? LibraryKind.NONE : LibraryKind.OBJECT;
        if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS) return LibraryKind.NONE;
        return LibraryKind.BLOCK;
    }

    /** The controller's active brush for {@code kind}, as a library index, or -1. */
    int currentBrush(LibraryKind kind) {
        return switch (kind) {
            case BLOCK -> controller.selectedBlockIndex() == null ? -1 : controller.selectedBlockIndex();
            case CHUNK -> controller.chunkBrushIndex() == null ? -1 : controller.chunkBrushIndex();
            case PATTERN -> controller.selectedPatternRaw() == null ? -1 : controller.selectedPatternRaw() & 0x7FF;
            case OBJECT -> objectIndex(controller.objectPaletteOrNull());
            case STAMP, NONE -> -1;
        };
    }

    private static int objectIndex(EditorStockObjectPalette palette) {
        return palette == null ? -1 : palette.selectedIndex();
    }

    private void cycleBrush(int direction) {
        LibraryKind kind = kind();
        if (kind == LibraryKind.NONE) return;
        hotbar.cycle(kind, direction);
        applyBrush(kind, hotbar.value(kind));
    }

    void applyBrush(LibraryKind kind, int value) {
        if (value < 0) return;
        try {
            switch (kind) {
                case BLOCK -> controller.selectBlock(value);
                case CHUNK -> controller.selectChunk(value);
                case PATTERN -> controller.selectPattern(value);
                case OBJECT -> {
                    EditorStockObjectPalette.Entry entry = controller.objectPalette().entries().get(value);
                    if (entry.creationId() != null) controller.objectPalette().selectCreation(entry.creationId());
                    else if (entry.objectKey() != null) controller.objectPalette().setObjectKey(entry.objectKey());
                    else controller.objectPalette().setObjectId(entry.stockObjectId());
                }
                case STAMP, NONE -> { }
            }
        } catch (IllegalArgumentException | IllegalStateException failure) {
            controller.setStatus(failure.getMessage());
        }
    }

    private void syncHotbarFromController() {
        LibraryKind kind = kind();
        if (kind == LibraryKind.NONE) return;
        int brush = currentBrush(kind);
        if (brush >= 0 && brush != hotbar.value(kind)) hotbar.put(kind, brush);
    }

    private void seedHotbars(MutableLevel level) {
        if (level == seededLevel) return;
        seededLevel = level;
        hotbar.clear();
        int blocks = Math.min(256, level.getBlockCount());
        int[] blockUse = new int[blocks];
        boolean[] emptyBlocks = new boolean[blocks];
        for (int i = 0; i < blocks; i++) emptyBlocks[i] = isEmptyBlock(level, i);
        var map = level.getMap();
        for (int y = 0; y < map.getHeight(); y++)
            for (int x = 0; x < map.getWidth(); x++) {
                int value = Byte.toUnsignedInt(map.getValue(0, x, y));
                if (value < blocks && !emptyBlocks[value]) blockUse[value]++;
            }
        hotbar.seed(LibraryKind.BLOCK, rankedBlocks(level, blockUse, emptyBlocks));
        int chunks = Math.min(1024, level.getChunkCount());
        int[] chunkUse = new int[chunks];
        for (int i = 0; i < blocks; i++) {
            Block block = level.getBlock(i);
            for (int y = 0; y < block.getGridSide(); y++)
                for (int x = 0; x < block.getGridSide(); x++) {
                    int chunk = block.getChunkDesc(x, y).getChunkIndex();
                    if (chunk >= 0 && chunk < chunks) chunkUse[chunk]++;
                }
        }
        hotbar.seed(LibraryKind.CHUNK, ranked(chunkUse));
        int patterns = Math.min(0x800, level.getPatternCount());
        int[] patternUse = new int[patterns];
        for (int i = 0; i < chunks; i++)
            for (int y = 0; y < 2; y++)
                for (int x = 0; x < 2; x++) {
                    int pattern = level.getChunk(i).getPatternDesc(x, y).getPatternIndex();
                    if (pattern >= 0 && pattern < patterns) patternUse[pattern]++;
                }
        hotbar.seed(LibraryKind.PATTERN, ranked(patternUse));
        seedObjectHotbar(level);
        // Never leave the creator holding an empty block as their initial brush on an Empty template.
        int blockBrush = currentBrush(LibraryKind.BLOCK);
        int firstBlock = hotbar.value(LibraryKind.BLOCK);
        if (firstBlock >= 0 && firstBlock < emptyBlocks.length && !emptyBlocks[firstBlock]
                && (blockBrush < 0 || (blockBrush < emptyBlocks.length && emptyBlocks[blockBrush]))) {
            applyBrush(LibraryKind.BLOCK, firstBlock);
        }
        // The brush already in hand stays highlighted without pushing out a most-used entry.
        for (LibraryKind kind : LibraryKind.values()) {
            if (kind != LibraryKind.NONE) hotbar.adopt(kind, currentBrush(kind));
        }
    }

    /**
     * Picks up to 10 paintable blocks for the hotbar: most-used non-empty foreground blocks first,
     * then non-empty solid/visible library blocks (so an Empty template's slot 1 is always a real
     * paintable block, even when the level's empty block index is non-zero).
     */
    private static int[] rankedBlocks(MutableLevel level, int[] use, boolean[] empty) {
        Integer[] order = new Integer[use.length];
        for (int i = 0; i < use.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> use[a] != use[b] ? Integer.compare(use[b], use[a]) : Integer.compare(a, b));
        List<Integer> ranked = new ArrayList<>(EditorHudHotbar.SLOTS);
        for (Integer index : order) {
            if (ranked.size() == EditorHudHotbar.SLOTS) break;
            if (use[index] > 0 && !empty[index]) ranked.add(index);
        }
        // Prefer non-empty solid blocks next (ideal first paint on an Empty template).
        for (int i = 0; i < use.length && ranked.size() < EditorHudHotbar.SLOTS; i++) {
            if (!empty[i] && !ranked.contains(i) && hasSolidChunk(level, i)) ranked.add(i);
        }
        for (int i = 0; i < use.length && ranked.size() < EditorHudHotbar.SLOTS; i++) {
            if (!empty[i] && !ranked.contains(i)) ranked.add(i);
        }
        for (int i = 1; i < use.length && ranked.size() < EditorHudHotbar.SLOTS; i++) {
            if (!ranked.contains(i)) ranked.add(i);
        }
        return ranked.stream().mapToInt(Integer::intValue).toArray();
    }

    private static boolean isEmptyBlock(MutableLevel level, int blockIndex) {
        Block blk = level.getBlock(blockIndex);
        int side = blk.getGridSide();
        for (int cy = 0; cy < side; cy++) {
            for (int cx = 0; cx < side; cx++) {
                var desc = blk.getChunkDesc(cx, cy);
                if (desc.hasPrimarySolidity() || desc.hasSecondarySolidity()) return false;
                int ci = desc.getChunkIndex();
                if (ci < 0 || ci >= level.getChunkCount()) continue;
                var chunk = level.getChunk(ci);
                for (int py = 0; py < 2; py++) {
                    for (int px = 0; px < 2; px++) {
                        int pi = chunk.getPatternDesc(px, py).getPatternIndex();
                        if (pi < 0 || pi >= level.getPatternCount()) continue;
                        var pat = level.getPattern(pi);
                        for (int y = 0; y < 8; y++) {
                            for (int x = 0; x < 8; x++) {
                                if (pat.getPixel(x, y) != 0) return false;
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    private static boolean hasSolidChunk(MutableLevel level, int blockIndex) {
        Block blk = level.getBlock(blockIndex);
        int side = blk.getGridSide();
        for (int cy = 0; cy < side; cy++) {
            for (int cx = 0; cx < side; cx++) {
                if (blk.getChunkDesc(cx, cy).hasPrimarySolidity()) return true;
            }
        }
        return false;
    }

    /** Used indices by descending use, then unused ones; index 0 (the empty entry) is never offered. */
    static int[] ranked(int[] use) {
        Integer[] order = new Integer[use.length];
        for (int i = 0; i < use.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> use[a] != use[b] ? Integer.compare(use[b], use[a]) : Integer.compare(a, b));
        List<Integer> ranked = new ArrayList<>(EditorHudHotbar.SLOTS);
        for (Integer index : order) {
            if (ranked.size() == EditorHudHotbar.SLOTS) break;
            if (use[index] > 0 && index != 0) ranked.add(index);
        }
        for (int i = 1; i < use.length && ranked.size() < EditorHudHotbar.SLOTS; i++) if (!ranked.contains(i)) ranked.add(i);
        return ranked.stream().mapToInt(Integer::intValue).toArray();
    }

    // ------------------------------------------------------------------ shared

    private void act(Action action) {
        if (!controller.canvas().active() && !controller.groundBrush().drawing()
                || !com.openggf.editor.EditorInputHandler.keepsGesture(action)) finishPendingEdits();
        dispatch.accept(action);
        contentChanged = true;
    }

    private com.openggf.game.session.EditorCursorState toastCursor;
    private int lastStatusCount;

    /** Whether the world cursor has moved on since the message appeared. */
    boolean cursorLeftToast() {
        var now = controller.worldCursor();
        return toastCursor != null && Math.abs(now.x() - toastCursor.x()) + Math.abs(now.y() - toastCursor.y()) > 8;
    }

    private void trackStatus() {
        String status = controller.statusText();
        if (controller.canvas().dragging()) toastFrames = 0;
        if (status != null && (!status.equals(lastStatus) || controller.statusCount() != lastStatusCount)) {
            lastStatus = status;
            lastStatusCount = controller.statusCount();
            if (controller.hasStatusNotification()) {
                toast = status;
                toastFrames = TOAST_FRAMES;
                toastCursor = controller.worldCursor();
            }
        } else if (toastFrames > 0) {
            toastFrames--;
        } else if (controller.projects() != null) {
            controller.projects().announceAutosave();
        }
    }

    Hit hitAt(Modal modal) {
        if (Double.isNaN(pointerX)) return null;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.modal() == modal && hit.rect().contains(pointerX, pointerY)) return hit;
        }
        return null;
    }

    private double lastPointerX = Double.NaN;
    private double lastPointerY = Double.NaN;

    boolean pointerMoved() {
        boolean moved = pointerX != lastPointerX || pointerY != lastPointerY;
        lastPointerX = pointerX;
        lastPointerY = pointerY;
        return moved;
    }

    // What a click on a prompt of the level view does.
    Runnable press(Action action) { return () -> act(action); }
    void pressLibrary() { finishPendingEdits(); openLibrary(); }
    void pressTools() { finishPendingEdits(); openWheel(false); }
    void pressMenu() { finishPendingEdits(); openMenu(); }
    void nextBrush() { cycleBrush(1); }

    private void nextField() {
        if (modal == Modal.SETTINGS) settingsIndex = (settingsIndex + 1) % controller.projects().settingsRows().size();
        else propertyIndex = (propertyIndex + 1) % (controller.selectedGizmoFields().isEmpty()
                ? controller.selectedObjectProperties().editableFields().size() : controller.selectedGizmoFields().size());
    }

    /** Prompts for the current context, in reading order. */
    List<Prompt> prompts() {
        List<Prompt> prompts = new ArrayList<>(8);
        switch (modal) {
            case LIBRARY -> {
                boolean stamps = library.kind == LibraryKind.STAMP;
                if (library.typing) {
                    prompts.add(new Prompt(null, "Enter", UiMessages.text("editor.editor_hud.use_1tuv"), library::use));
                    prompts.add(new Prompt(null, "Esc", UiMessages.text("editor.canvas.prompt.clear_search"), library::clearSearch));
                    break;
                }
                boolean filled = library.count() > 0;
                if (filled) prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.browse_x1p0a2")));
                // With several pages the bumpers turn those, as the page strip shows.
                if (filled && (!controllerPrompts || library.filters.size() < 2))
                    prompts.add(new Prompt(Glyph.BUMPERS, "PgUp/PgDn", UiMessages.text("editor.editor_hud.page_1h5f3"), library::nextPage));
                if (library.drawing() != null) prompts.add(new Prompt(Glyph.WEST, "E", library.drawing(), library::editDrawing));
                else if (library.kind == LibraryKind.OBJECT && library.filter != EditorLibrary.Filter.MINE)
                    prompts.add(new Prompt(Glyph.WEST, "X", library.showInternalObjects ? UiMessages.text("editor.menu.editor_hud.placeable") : UiMessages.text("editor.menu.editor_hud.all_objects"), library::toggleInternal));
                boolean fresh = library.selected() == EditorLibrary.DRAW_NEW;
                if (filled && !fresh && library.keepsFavourites()) prompts.add(new Prompt(Glyph.VIEW, "S", UiMessages.text("editor.canvas.prompt.favourite"), library::toggleFavourite));
                if (filled && library.ownStamp(library.selected())) {
                    prompts.add(new Prompt(Glyph.WEST, "X", UiMessages.text("editor.canvas.stamp.rename"), library::renameStamp));
                    prompts.add(new Prompt(Glyph.VIEW, "Del", UiMessages.text("editor.canvas.prompt.delete"), library::deleteStamp));
                }
                if (filled) prompts.add(new Prompt(Glyph.SOUTH, "Enter", UiMessages.text(fresh ? "editor.canvas.prompt.draw" : stamps ? "editor.editor_hud.place_19ykfb" : "editor.editor_hud.use_1tuv"), library::use));
                prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.close_12tjh4"), this::closeModal));
            }
            case WHEEL -> {
                prompts.add(new Prompt(Glyph.LSTICK, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.choose_xd8it3")));
                prompts.add(new Prompt(Glyph.SOUTH, "Enter", UiMessages.text("editor.editor_hud.apply_11sitq"), this::useTool));
                prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.cancel_x9d2fu"), this::closeModal));
            }
            case PALETTE -> {
                prompts.add(new Prompt(Glyph.BUMPERS, "PgUp/PgDn", UiMessages.text("editor.editor_hud.color_12ve4j"), () -> paletteCell = (paletteCell + 1) % 64));
                prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.upDown(), UiMessages.text("editor.editor_hud.rgb_channel_1mo75ow"), () -> paletteComponent = (paletteComponent + 1) % 3));
                prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.leftRight(), UiMessages.text("editor.editor_hud.value_1d2jpt"),
                        () -> setPaletteStrength((paletteSteps()[paletteComponent] + 1) % 8)));
                prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.close_12tjh4"), this::closeModal));
            }
            case PROPERTIES, SETTINGS -> {
                prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.upDown(), UiMessages.text("editor.editor_hud.field_14espm"), this::nextField));
                prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.leftRight(), UiMessages.text("editor.editor_hud.value_1d2jpt"), () -> stepField(1)));
                prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.close_12tjh4"), this::closeModal));
            }
            case MENU -> {
                prompts.add(new Prompt(Glyph.DPAD, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.select_14w8yl8")));
                prompts.add(new Prompt(Glyph.SOUTH, "Enter", UiMessages.text("editor.editor_hud.run_1ror"), this::runMenuItem));
                prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text(menuSheet ? "editor.editor_hud.back_187if" : "editor.editor_hud.close_12tjh4"), this::leaveMenu));
            }
            case OVERVIEW -> { return overview.prompts(roomy); }
            case NONE -> {
                EditorHierarchyDepth depth = controller.depth();
                boolean spawns = controller.isSpawnEditing();
                List<Prompt> canvas = depth == EditorHierarchyDepth.WORLD ? EditorCanvasInfo.prompts(this) : null;
                if (canvas != null) return canvas;
                prompts.add(new Prompt(depth == EditorHierarchyDepth.WORLD ? Glyph.LSTICK : Glyph.DPAD, EditorCanvasInfo.arrows(),
                        (depth == EditorHierarchyDepth.WORLD ? UiMessages.text("editor.editor_hud.move_1fj75") : UiMessages.text("editor.editor_hud.cell_18xoi"))));
                prompts.add(new Prompt(Glyph.SOUTH, "Space", (spawns ? UiMessages.text("editor.editor_hud.place_19ykfb") : UiMessages.text("editor.editor_hud.paint_19rpry")), press(Action.APPLY_PRIMARY_ACTION)));
                prompts.add(new Prompt(Glyph.WEST, "E", UiMessages.text("editor.editor_hud.pick_1hb9d"), press(Action.PERFORM_EYEDROP)));
                if (kind() != LibraryKind.NONE) {
                    prompts.add(new Prompt(Glyph.NORTH, "Tab", UiMessages.text("editor.editor_hud.library_ua1q57"), this::pressLibrary));
                    prompts.add(new Prompt(Glyph.BUMPERS, "1-0", UiMessages.text("editor.editor_hud.brush_12dp96"), this::nextBrush));
                }
                if (depth == EditorHierarchyDepth.WORLD && !spawns)
                    prompts.add(new Prompt(Glyph.RT, "Enter", UiMessages.text("editor.editor_hud.edit_block_14meqdz"), this::descend));
                if (depth == EditorHierarchyDepth.BLOCK) prompts.add(new Prompt(Glyph.RT, "Enter", UiMessages.text("editor.editor_hud.edit_chunk_14mw3qv"), this::descend));
                if (depth != EditorHierarchyDepth.WORLD) prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.back_187if"), press(Action.ASCEND)));
                prompts.add(new Prompt(Glyph.VIEW, "Q", UiMessages.text("editor.editor_hud.tools_1c7yd7"), this::pressTools));
                prompts.add(new Prompt(Glyph.MENU, "F1", UiMessages.text("editor.editor_hud.menu_1fblr"), this::pressMenu));
            }
        }
        return prompts;
    }

    /** Complete presentation values, independent of clipped previews and command execution. */
    String detailsText() {
        StringBuilder text = new StringBuilder();
        if (modal == Modal.MENU && !menuItems.isEmpty()) {
            var item = menuItems.get(menuIndex);
            text.append(item.label()).append("\n").append(item.detail()).append("\n\n");
        }
        if (modal == Modal.LIBRARY) text.append(library.selected() == EditorLibrary.DRAW_NEW ? UiMessages.text("editor.canvas.library.draw_new")
                : library.kind != LibraryKind.STAMP ? EditorHudPainter.entryName(library.kind, library.selected(), controller)
                : library.count() == 0 ? library.empty(controllerPrompts) : library.stamp(library.selected()).name()).append("\n\n");
        if (modal == Modal.WHEEL && wheelSlot >= 0 && wheelSlot < wheelItems.size()) {
            var item = wheelItems.get(wheelSlot); text.append(item.label()).append("\n").append(item.detail()).append("\n\n");
        }
        text.append(UiMessages.text("editor.editor_hud_painter.world_1dvecy")).append(" / ").append(controller.depth()).append("\n")
                .append(controller.isModified() ? UiMessages.text("editor.editor_hud_painter.unsaved_mxocq6") : UiMessages.text("editor.editor_hud_painter.saved_1bfcyv"))
                .append("  ").append(controller.activeLayer() == 0 ? UiMessages.text("editor.editor_hud_painter.fg_1q9") : UiMessages.text("editor.editor_hud_painter.bg_1mt"))
                .append("  ").append(UiMessages.text("editor.editor_hud_painter.zoom_x_1wqbs", Map.of("value0", controller.canvasView().zoomLabel())))
                .append("\nX ").append(controller.worldCursor().x()).append("  Y ").append(controller.worldCursor().y()).append("\n\n");
        if (controller.projects() != null && controller.projects().document() != null)
            for (var row : controller.projects().settingsRows()) text.append(row.label()).append(": ").append(row.value()).append("\n");
        var spawn = controller.selectedObjectSpawn();
        if (spawn != null) {
            var gizmos = controller.selectedGizmoFields();
            var schema = controller.selectedObjectProperties();
            if (gizmos.isEmpty()) for (var field : schema.editableFields())
                text.append(ObjectPropertyText.label(schema, field)).append(": ")
                        .append(ObjectPropertyText.display(schema, field, spawn.subtype())).append("\n");
            else for (var field : gizmos) text.append(field.label()).append(": ").append(field.value(spawn.authoredProperties())).append("\n");
        }
        for (var item : menuItems) text.append(item.label()).append("  ").append(item.detail()).append("\n");
        for (var item : wheelItems) text.append(item.label()).append("  ").append(item.detail()).append("\n");
        if (lastStatus != null) text.append("\n").append(lastStatus).append("\n");
        for (var prompt : prompts()) text.append(prompt.key()).append(" / ").append(prompt.glyph()).append("  ").append(prompt.label()).append("\n");
        if (controller.depth() == EditorHierarchyDepth.WORLD) text.append("\n").append(controllerPrompts
                ? UiMessages.text("editor.canvas.help.view_pad") : UiMessages.text("editor.canvas.help.view")).append("\n").append(controllerPrompts
                ? UiMessages.text("editor.canvas.help.reach_pad") : UiMessages.text("editor.canvas.help.reach")).append("\n");
        text.append("\n").append(UiMessages.text("editor.editor_hud_painter.up_down_field_left_right_change_esc_close_1ebst2p"))
                .append("\n").append(UiMessages.text("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv"))
                .append("\n").append(UiMessages.text("editor.editor_hud_painter.bumpers_color_up_down_channel_left_right_value_tophpt"));
        return text.toString();
    }

    /** World-terrain drag painting: live preview, committed as one undoable stroke on release. */
    private static final class PadStroke {
        private final MutableLevel level;
        private final int layer;
        private final Map<Integer, StrokeCommand.CellDelta> deltas = new LinkedHashMap<>();

        PadStroke(MutableLevel level, int layer) {
            this.level = level;
            this.layer = layer;
        }

        void paint(int x, int y, int block) {
            var map = level.getMap();
            if (x < 0 || y < 0 || x >= map.getWidth() || y >= map.getHeight()) return;
            if (block < 0 || block >= Math.min(256, level.getBlockCount())) return;
            int key = y * map.getWidth() + x;
            if (deltas.containsKey(key)) return;
            int before = Byte.toUnsignedInt(map.getValue(layer, x, y));
            if (before == block) return;
            deltas.put(key, new StrokeCommand.CellDelta(layer, x, y, before, block));
            level.setBlockInMap(layer, x, y, block);
        }

        void commit(LevelEditorController controller) {
            if (deltas.isEmpty()) return;
            List<StrokeCommand.CellDelta> painted = new ArrayList<>(deltas.values());
            // Restore the preview, then let history apply the stroke so one undo reverts it.
            for (int i = painted.size() - 1; i >= 0; i--) {
                StrokeCommand.CellDelta delta = painted.get(i);
                level.setBlockInMap(delta.layer(), delta.x(), delta.y(), delta.before());
            }
            controller.executeCommand(new StrokeCommand(level, painted));
            controller.setStatus((painted.size() == 1 ? ((UiMessages.text("editor.editor_hud.painted_1_block_1s7nguz"))) : String.valueOf((String.valueOf((UiMessages.text("editor.editor_hud.painted_blocks_vrfgm8", Map.of("value0", String.valueOf(painted.size())))))))));
        }
    }
}
