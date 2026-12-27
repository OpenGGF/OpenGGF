package com.openggf.editor.canvas;

import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.selection.EditorPlacementOperations;
import com.openggf.editor.selection.EditorPlacementOperations.Clip;
import com.openggf.editor.selection.EditorPlacements;
import com.openggf.editor.selection.EditorPlacements.Box;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.util.List;
import java.util.Map;

/**
 * Direct manipulation in the level view: one gesture at a time, whichever device drives it. A mouse
 * or a held pad button presses, drags and releases; a keyboard starts a carried gesture that
 * follows the cursor until it is dropped. While a gesture runs the level is untouched: front ends
 * draw {@link #offsetX}, {@link #box} and {@link #ringPoints} over it, and the finished gesture
 * becomes one undo step.
 */
public final class EditorCanvas {
    public enum Gesture { NONE, PRESSED, MOVE, DUPLICATE, PASTE, SELECT, RESIZE, LEVEL_MARK, RINGS }

    public static final int GRID = 8;
    private static final float HANDLE_REACH = 6;
    private static final int DRAG_THRESHOLD = 4;
    private static final int SMALLEST_REGION = 8;

    private final LevelEditorController controller;
    private final PlacementHitTester hits = new PlacementHitTester();
    private final PlacementMotion motion = new PlacementMotion();

    private Gesture gesture = Gesture.NONE;
    /** Carried gestures follow the cursor with nothing held down, until dropped. */
    private boolean carried;
    private CanvasHit pressed;
    private boolean duplicateRequested, free;
    private int startX, startY, pointX, pointY;
    private int anchorX, anchorY;
    private int offsetX, offsetY;
    private PlacementSelection moving = PlacementSelection.EMPTY;
    private Clip clip;
    private Box extent;
    private Box startBox, box;
    private int boxed;
    private LevelMarks marks;
    private RingTool ringTool = RingTool.ONE;
    private int spacing = RingTool.DEFAULT_SPACING;
    private int bend = RingTool.DEFAULT_BEND;
    private List<int[]> ringPoints = List.of();

    public EditorCanvas(LevelEditorController controller) { this.controller = controller; }

    // ------------------------------------------------------------------ state for front ends

    public Gesture gesture() { return gesture; }
    /** The short flourish of the last edit. */
    public PlacementMotion motion() { return motion; }
    /** True from the press onwards; the level view then belongs to the gesture. */
    public boolean active() { return gesture != Gesture.NONE; }
    public boolean carried() { return active() && carried; }
    /** True once the pointer has moved far enough to change something. */
    public boolean dragging() { return active() && gesture != Gesture.PRESSED; }
    public int offsetX() { return offsetX; }
    public int offsetY() { return offsetY; }
    public int pointX() { return pointX; }
    public int pointY() { return pointY; }
    /** The rectangle being drawn or resized, or null. */
    public Box box() { return gesture == Gesture.SELECT || gesture == Gesture.RESIZE ? box : null; }
    public CanvasHit held() { return pressed; }
    /** Whether letting go of the box now would select this object. */
    public boolean boxes(ObjectSpawn object) {
        return gesture == Gesture.SELECT && controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS && EditorPlacementOperations.inside(object, box)
                && controller.reach().reaches(object);
    }
    public boolean boxes(RingSpawn ring) { return gesture == Gesture.SELECT && box.contains(ring.x(), ring.y()) && controller.reach().reaches(ring); }
    /** Where the thing that lines up with the grid will land. */
    public int landingX() { return anchorX + offsetX; }
    public int landingY() { return anchorY + offsetY; }
    /** How many objects and rings the box holds so far. */
    public int boxedCount() { return boxed; }
    /** Level-wide marks at their dragged position, or null when no mark is being dragged. */
    public LevelMarks draggedMarks() { return gesture == Gesture.LEVEL_MARK ? marks : null; }
    public List<int[]> ringPoints() { return gesture == Gesture.RINGS ? ringPoints : List.of(); }
    public RingTool ringTool() { return ringTool; }
    public int spacing() { return spacing; }
    public int bend() { return bend; }

    /** Objects and rings drawn a second time at the gesture's offset, or null. */
    public Clip ghosts() {
        return gesture == Gesture.MOVE || gesture == Gesture.DUPLICATE || gesture == Gesture.PASTE ? clip : null;
    }

    /** Whether the original of this placement is on its way somewhere else. */
    public boolean leaving(ObjectSpawn object) { return gesture == Gesture.MOVE && moving.objects().contains(object.layoutIndex()); }
    public boolean leaving(RingSpawn ring) { return gesture == Gesture.MOVE && moving.rings().contains(ring.placementId()); }

    /** What the cursor is over right now, or null. */
    public CanvasHit hover() {
        if (active() || controller.currentLevel() == null) return null;
        return hitAt(controller.worldCursor().x(), controller.worldCursor().y());
    }

    private CanvasHit hitAt(int x, int y) {
        if (!controller.isSpawnEditing()) return null;
        boolean objects = controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS;
        return hits.at(controller.currentLevel(), controller.objectPaletteOrNull(), x, y, HANDLE_REACH / controller.canvasView().zoom(),
                objects, true, controller.reach(), objects ? controller.selectedObjectSpawn() : null,
                objects && controller.reach().shows(EditorReach.Kind.MARKS) ? controller.levelMarks() : null);
    }

    /** The locked thing the cursor is on when nothing else is in reach there, or null. */
    public CanvasHit lockedHere() {
        var reach = controller.reach();
        if (reach.lockedCount() == 0 || active() || !controller.isSpawnEditing() || hover() != null) return null;
        return hits.at(controller.currentLevel(), controller.objectPaletteOrNull(), controller.worldCursor().x(), controller.worldCursor().y(),
                HANDLE_REACH / controller.canvasView().zoom(), reach.shows(EditorReach.Kind.OBJECTS) && controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS,
                reach.shows(EditorReach.Kind.RINGS), reach.lockedOnly(), null, null);
    }

    /** The placement at a point whatever tool is active, for picking. */
    public CanvasHit placementAt(int x, int y, boolean objects, boolean rings) {
        return hits.at(controller.currentLevel(), controller.objectPaletteOrNull(), x, y, HANDLE_REACH / controller.canvasView().zoom(),
                objects, rings, controller.reach(), null, null);
    }

    /** Why a command found nothing here: a locked thing, or else {@code nothing}. */
    public String orLocked(String nothing) {
        CanvasHit locked = lockedHere();
        return locked == null ? nothing : CanvasText.locked(controller, locked);
    }

    public Box sizeOf(ObjectSpawn spawn) { return hits.size(controller.currentLevel(), controller.objectPaletteOrNull(), spawn); }

    // ------------------------------------------------------------------ press, drag, release

    /** Starts at a point; {@code duplicate} makes a drag copy what it grabs. */
    public void press(int x, int y, boolean duplicate) {
        begin(Gesture.PRESSED, x, y);
        duplicateRequested = duplicate;
        pressed = hitAt(x, y);
        if (pressed == null || !pressed.placement()) return;
        PlacementSelection hit = selectionOf(pressed);
        if (!controller.placementSelection().containsAll(hit)) controller.selectPlacement(pressed);
    }

    /** Off the grid while true; a gesture in progress lines up again as soon as it is false. */
    public void setFree(boolean value) {
        if (free == value) return;
        free = value;
        if (dragging()) update();
    }

    public boolean free() { return free; }

    /** The cursor moved; the running gesture goes with it. */
    public void follow() {
        if (!active()) return;
        pointX = controller.worldCursor().x();
        pointY = controller.worldCursor().y();
        if (gesture == Gesture.PRESSED) {
            float threshold = DRAG_THRESHOLD / controller.canvasView().zoom();
            if (Math.abs(pointX - startX) < threshold && Math.abs(pointY - startY) < threshold) return;
            startDrag();
        }
        update();
    }

    /**
     * Ends a held press. Returns true when nothing was grabbed or drawn, so the click still means
     * the tool's own action (placing the brush).
     */
    public boolean release() {
        if (!active() || carried) return false;
        boolean several = controller.placementSelection().size() > 1;
        if (gesture != Gesture.PRESSED) { drop(); return false; }
        CanvasHit hit = pressed;
        clear();
        if (hit == null) {
            // Clicking away from a group lets go of it; the next click places again.
            if (several) controller.selectPlacements(PlacementSelection.EMPTY);
            return !several;
        }
        // A click on one of several selected things picks just that one. A mark is for dragging, so it says that.
        if (hit.placement()) controller.selectPlacement(hit);
        else controller.setStatus(CanvasText.describe(controller, hit));
        return false;
    }

    private void startDrag() {
        if (pressed == null) {
            if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS && ringTool != RingTool.ONE) beginRings(startX, startY);
            else {
                gesture = Gesture.SELECT;
                box = new Box(startX, startY, 1, 1);
            }
            return;
        }
        switch (pressed.kind()) {
            case OBJECT, RING -> beginCarry(duplicateRequested ? Gesture.DUPLICATE : Gesture.MOVE, pressed);
            case REGION_HANDLE -> {
                gesture = Gesture.RESIZE;
                startBox = box = EditorPlacements.authoredBox(controller.selectedObjectSpawn());
            }
            case START, LEVEL_EDGE, WATER -> {
                gesture = Gesture.LEVEL_MARK;
                marks = controller.levelMarks();
                if (pressed.kind() == CanvasHit.Kind.START) { anchorX = marks.startX(); anchorY = marks.startY(); }
            }
        }
    }

    private void beginCarry(Gesture kind, CanvasHit grabbed) {
        gesture = kind;
        moving = controller.placementSelection();
        clip = controller.placementOperations().copy(moving);
        extent = clip.extent();
        anchorX = extent == null ? startX : extent.x();
        anchorY = extent == null ? startY : extent.y();
        // The grid lines up the thing being held, not the corner of the group around it.
        if (grabbed != null) {
            for (ObjectSpawn object : clip.objects())
                if (grabbed.kind() == CanvasHit.Kind.OBJECT && object.layoutIndex() == grabbed.id()) { anchorX = object.x(); anchorY = object.y(); }
            for (RingSpawn ring : clip.rings())
                if (grabbed.kind() == CanvasHit.Kind.RING && ring.placementId() == grabbed.id()) { anchorX = ring.x(); anchorY = ring.y(); }
        }
    }

    private void beginRings(int x, int y) {
        gesture = Gesture.RINGS;
        anchorX = free ? x : snap(x);
        anchorY = free ? y : snap(y);
    }

    // ------------------------------------------------------------------ carried gestures

    /** Picks up the mark or handle under the cursor, else the selection, else the thing under the cursor. */
    public void grab(boolean duplicate) {
        int x = controller.worldCursor().x(), y = controller.worldCursor().y();
        CanvasHit under = hitAt(x, y);
        if (!duplicate && under != null && !under.placement()) {
            begin(Gesture.PRESSED, x, y);
            pressed = under;
            carried = true;
            startDrag();
            update();
            return;
        }
        boolean overSelection = under != null && under.placement() && controller.placementSelection().containsAll(selectionOf(under));
        if (controller.placementSelection().isEmpty() && under != null && under.placement()) {
            controller.selectPlacement(under);
            overSelection = true;
        }
        if (controller.placementSelection().isEmpty()) throw new IllegalStateException(orLocked(UiMessages.text("editor.canvas.error.nothing_to_move")));
        begin(Gesture.PRESSED, x, y);
        carried = true;
        beginCarry(duplicate ? Gesture.DUPLICATE : Gesture.MOVE, overSelection ? under : null);
        update();
    }

    /** Copied placements hang from the cursor by their middle until dropped. */
    public void paste(Clip copied) {
        begin(Gesture.PASTE, controller.worldCursor().x(), controller.worldCursor().y());
        carried = true;
        clip = copied;
        extent = copied.extent();
        // The object nearest the middle lands on the cursor, so a single object lands exactly there.
        int middleX = extent.x() + extent.width() / 2, middleY = extent.y() + extent.height() / 2;
        long best = Long.MAX_VALUE;
        for (ObjectSpawn object : copied.objects()) {
            long distance = (long) (object.x() - middleX) * (object.x() - middleX) + (long) (object.y() - middleY) * (object.y() - middleY);
            if (distance < best) { best = distance; anchorX = object.x(); anchorY = object.y(); }
        }
        for (RingSpawn ring : copied.rings()) {
            long distance = (long) (ring.x() - middleX) * (ring.x() - middleX) + (long) (ring.y() - middleY) * (ring.y() - middleY);
            if (distance < best) { best = distance; anchorX = ring.x(); anchorY = ring.y(); }
        }
        startX = anchorX;
        startY = anchorY;
        update();
    }

    /** Starts a selection box at the cursor. */
    public void selectBox() {
        begin(Gesture.SELECT, controller.worldCursor().x(), controller.worldCursor().y());
        carried = true;
        update();
    }

    /** Starts the current ring shape at the cursor. */
    public void drawRings() {
        int x = controller.worldCursor().x(), y = controller.worldCursor().y();
        begin(Gesture.RINGS, x, y);
        carried = true;
        beginRings(x, y);
        update();
    }

    /** Finishes the gesture; what it changed is one undo step. */
    public void drop() {
        Gesture finished = gesture;
        if (finished == Gesture.NONE) return;
        var operations = controller.placementOperations();
        PlacementSelection selected = moving;
        Clip copies = clip;
        int dx = offsetX, dy = offsetY;
        Box area = box, before = startBox;
        LevelMarks level = marks;
        CanvasHit hit = pressed;
        List<int[]> points = ringPoints;
        // Cleared first: running the command settles pending gestures again.
        clear();
        switch (finished) {
            case MOVE -> {
                if (dx == 0 && dy == 0) return;
                controller.apply(operations.move(selected, dx, dy));
                controller.setStatus(UiMessages.text("editor.canvas.status.moved", Map.of("count", count(copies))));
            }
            case DUPLICATE, PASTE -> {
                if (finished == Gesture.DUPLICATE && dx == 0 && dy == 0) return;
                controller.apply(operations.place(copies, dx, dy));
                controller.setStatus(UiMessages.text("editor.canvas.status.copied", Map.of("count", count(copies))));
            }
            case SELECT -> {
                PlacementSelection inside = EditorPlacementOperations.within(controller.currentLevel(), area,
                        controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS, true);
                controller.selectPlacements(inside);
                if (controller.placementSelection().isEmpty()) controller.setStatus(UiMessages.text("editor.canvas.status.nothing_in_box"));
            }
            case RESIZE -> {
                ObjectSpawn region = controller.selectedObjectSpawn();
                if (region == null || region.layoutIndex() != hit.id() || area.equals(before)) return;
                controller.apply(operations.resize(region, area));
                controller.setStatus(UiMessages.text("editor.canvas.status.resized", Map.of("width", CanvasText.number(area.width()), "height", CanvasText.number(area.height()))));
            }
            case LEVEL_MARK -> controller.applyLevelMarks(level);
            case RINGS -> {
                if (points.isEmpty()) return;
                controller.apply(operations.addRings(points));
                controller.setStatus(UiMessages.text("editor.canvas.status.rings_added", Map.of("count", points.size())));
            }
            case NONE, PRESSED -> { }
        }
    }

    private static int count(Clip clip) { return clip.objects().size() + clip.rings().size() - clip.groups().size(); }

    /** Puts everything back as it was. */
    public void cancel() { clear(); }

    /** Another level is shown: nothing is in hand and rings are drawn one at a time again. */
    public void reset() {
        clear();
        free = false;
        ringTool = RingTool.ONE;
        spacing = RingTool.DEFAULT_SPACING;
        bend = RingTool.DEFAULT_BEND;
    }

    /** Another command is about to run: a move in progress counts, a paste that was never placed does not. */
    public void settle() {
        if (gesture == Gesture.PASTE) clear();
        else drop();
    }

    // ------------------------------------------------------------------ ring shapes

    public void setRingTool(RingTool tool) {
        ringTool = tool;
        if (gesture == Gesture.RINGS) update();
    }

    public void changeSpacing(int steps) {
        spacing = Math.clamp(spacing + (long) steps * RingTool.SPACING_STEP, RingTool.MIN_SPACING, RingTool.MAX_SPACING);
        if (gesture == Gesture.RINGS) update();
    }

    public void changeBend(int steps) {
        bend = Math.clamp(bend + (long) steps, -RingTool.MAX_BEND, RingTool.MAX_BEND);
        if (gesture == Gesture.RINGS) update();
    }

    // ------------------------------------------------------------------ following the pointer

    private void begin(Gesture kind, int x, int y) {
        clear();
        gesture = kind;
        startX = pointX = x;
        startY = pointY = y;
    }

    private void clear() {
        gesture = Gesture.NONE;
        carried = duplicateRequested = false;
        pressed = null;
        offsetX = offsetY = 0;
        moving = PlacementSelection.EMPTY;
        clip = null;
        extent = null;
        startBox = box = null;
        marks = null;
        ringPoints = List.of();
    }

    private void update() {
        MutableLevel level = controller.currentLevel();
        if (level == null) { clear(); return; }
        int dx = pointX - startX, dy = pointY - startY;
        switch (gesture) {
            case MOVE, DUPLICATE, PASTE -> {
                int[] offset = controller.placementOperations().clampMove(extent, snapped(anchorX, dx), snapped(anchorY, dy));
                offsetX = offset[0];
                offsetY = offset[1];
            }
            case SELECT -> {
                box = new Box(Math.min(startX, pointX), Math.min(startY, pointY), Math.abs(dx) + 1, Math.abs(dy) + 1);
                boxed = EditorPlacementOperations.count(level, box, controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS, true, controller.reach());
            }
            case RESIZE -> box = resized(level, dx, dy);
            case LEVEL_MARK -> marks = switch (pressed.kind()) {
                case START -> controller.levelMarks().withStart(anchorX + snapped(anchorX, dx), anchorY + snapped(anchorY, dy));
                case WATER -> controller.levelMarks().withWater(free ? pointY : snap(pointY));
                default -> controller.levelMarks().withEdge(pressed.handle(), pressed.handle().dx != 0
                        ? free ? pointX : snap(pointX) : free ? pointY : snap(pointY));
            };
            case RINGS -> ringPoints = ringsOnMap(level);
            case NONE, PRESSED -> { }
        }
    }

    private Box resized(MutableLevel level, int dx, int dy) {
        CanvasHit.Handle handle = pressed.handle();
        int mapWidth = level.getMap().getWidth() * level.getBlockPixelSize();
        int mapHeight = Math.min(0x1000, level.getMap().getHeight() * level.getBlockPixelSize());
        int left = startBox.x(), top = startBox.y(), right = startBox.right(), bottom = startBox.bottom();
        if (handle.dx < 0) left = Math.clamp(edge(left, dx), 0, right - SMALLEST_REGION);
        if (handle.dx > 0) right = Math.clamp(edge(right, dx), left + SMALLEST_REGION, Math.max(left + SMALLEST_REGION, mapWidth));
        if (handle.dy < 0) top = Math.clamp(edge(top, dy), 0, bottom - SMALLEST_REGION);
        if (handle.dy > 0) bottom = Math.clamp(edge(bottom, dy), top + SMALLEST_REGION, Math.max(top + SMALLEST_REGION, mapHeight));
        return new Box(left, top, right - left, bottom - top);
    }

    private int edge(int position, int moved) { return position + snapped(position, moved); }

    private List<int[]> ringsOnMap(MutableLevel level) {
        int mapWidth = level.getMap().getWidth() * level.getBlockPixelSize();
        int mapHeight = Math.min(0x1000, level.getMap().getHeight() * level.getBlockPixelSize());
        var points = ringTool.points(anchorX, anchorY, free ? pointX : snap(pointX), free ? pointY : snap(pointY), spacing, bend);
        points.removeIf(point -> point[0] < 0 || point[1] < 0 || point[0] >= mapWidth || point[1] >= mapHeight);
        return points;
    }

    /** Lands {@code origin} on the grid once it has moved; an axis that has not moved keeps its odd pixel. */
    private int snapped(int origin, int moved) {
        if (free || Math.abs(moved) < GRID / 2) return free ? moved : 0;
        return snap(origin + moved) - origin;
    }

    public static int snap(int value) { return Math.floorDiv(value + GRID / 2, GRID) * GRID; }

    /** Everything that moves together with this hit: a native ring group is one unit. */
    public PlacementSelection selectionOf(CanvasHit hit) {
        return EditorPlacementOperations.normalize(controller.currentLevel(), hit.kind() == CanvasHit.Kind.OBJECT
                ? PlacementSelection.ofObject(hit.id()) : PlacementSelection.ofRing(hit.id()));
    }
}
