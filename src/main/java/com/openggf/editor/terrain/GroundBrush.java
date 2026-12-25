package com.openggf.editor.terrain;

import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.game.MenuFeedback;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws ground in the level view: drag where it should be and the zone's own surface, walls, corners
 * and slopes join up around it. The level shows the stroke as it is drawn; letting go makes it one
 * undo step and cancelling takes it back.
 */
public final class GroundBrush {
    /** Where ground can be learned from for the open level, besides the level itself. */
    public interface Lessons {
        GroundKit ground();
        /** Whether the game lets ground use a palette line; asked when the level itself is the lesson. */
        default boolean groundMayUse(int paletteLine) { return true; }
    }

    public static final int LARGEST = 4;
    /** With fewer free blocks than this the creator hears how many are left. */
    private static final int SHORT_OF_ROOM = 10;

    private final LevelEditorController controller;
    private final Lessons lessons;
    private MutableLevel level;
    private GroundKit kit;
    private DrawnGround drawn = new DrawnGround();
    private boolean active, slopes = true;
    private int size = 1;
    private GroundStroke stroke;
    private DrawGroundCommand shown;
    private boolean erasing, full;
    private int lastX, lastY;

    public GroundBrush(LevelEditorController controller, Lessons lessons) {
        this.controller = controller;
        this.lessons = lessons;
    }

    public boolean active() { return active && controller.currentLevel() == level; }
    public boolean drawing() { return stroke != null; }
    public boolean erasing() { return stroke != null && erasing; }
    public boolean slopes() { return slopes && kit != null && kit.hasSlopes(); }
    /** Whether the zone has slopes to switch on and off. */
    public boolean offersSlopes() { return kit != null && kit.hasSlopes(); }
    public int size() { return size; }
    /** Another level is being edited. */
    public void forget() { stroke = null; shown = null; active = false; level = null; kit = null; drawn = new DrawnGround(); }

    // ------------------------------------------------------------------ taking it up and putting it down

    public void toggle() { if (active()) leave(); else take(); }

    public void take() {
        MutableLevel now = controller.currentLevel();
        if (now == null) return;
        if (level != now || kit == null) {
            level = now;
            drawn = new DrawnGround();
            kit = lessons.ground();
            if (kit == null) kit = GroundKit.learn(new ExampleAct(now, lessons::groundMayUse));
            size = Math.clamp(4 / Math.max(kit.stepX(), kit.stepY()), 1, LARGEST);
        }
        if (kit.skill() == GroundKit.Skill.NONE) throw new IllegalStateException(UiMessages.text("editor.ground.error.nothing_to_learn"));
        // It draws terrain in the front of the level view, wherever the creator was before.
        while (controller.depth() != EditorHierarchyDepth.WORLD) controller.ascend();
        if (controller.isPastePreviewActive()) controller.cancelPastePreview();
        controller.clearRegionSelection();
        if (controller.isSpawnEditing()) controller.setSpawnEditMode(EditorSpawnEditMode.TILES);
        if (controller.activeLayer() != 0) controller.toggleActiveLayer();
        active = true;
        controller.setStatus(kit.skill() == GroundKit.Skill.PLAIN ? UiMessages.text("editor.ground.status.plain")
                : kit.hasSlopes() ? UiMessages.text("editor.ground.status.ready") : UiMessages.text("editor.ground.status.ready_no_slopes"));
    }

    public void leave() {
        if (!active) return;
        release();
        active = false;
        controller.setStatus(UiMessages.text("editor.ground.status.put_down"));
    }

    /** Something else is in hand now; no words about it. */
    public void drop() { if (active) { release(); active = false; } }

    private void requireInHand() {
        if (!active()) throw new IllegalStateException(UiMessages.text("editor.ground.error.not_in_hand"));
    }

    public void resize(int steps) {
        requireInHand();
        size = Math.clamp(size + steps, 1, LARGEST);
        int[] at = area(controller.worldCursor().x(), controller.worldCursor().y());
        controller.setStatus(UiMessages.text("editor.ground.status.size", Map.of("width", (at[2] - at[0]) * 16, "height", (at[3] - at[1]) * 16)));
    }

    public void toggleSlopes() {
        requireInHand();
        if (!kit.hasSlopes()) throw new IllegalStateException(UiMessages.text("editor.ground.error.no_slopes"));
        release();
        slopes = !slopes;
        controller.setStatus(slopes ? UiMessages.text("editor.ground.status.slopes") : UiMessages.text("editor.ground.status.ledges"));
    }

    // ------------------------------------------------------------------ where it draws

    /** The cells the brush covers at a point of the level: left, top, right and bottom. */
    private int[] area(int x, int y) {
        int[] across = side(x, kit.stepX(), kit.offsetX()), down = side(y, kit.stepY(), kit.offsetY());
        return new int[] {across[0], down[0], across[1], down[1]};
    }

    private int[] side(int at, int step, int offset) {
        int pixels = step * 16, start = Math.floorDiv(at - offset * 16 - (size - 1) * pixels / 2, pixels);
        return new int[] {start * step + offset, (start + size) * step + offset};
    }

    /** What the brush covers under the cursor, in pixels of the level: x, y, width and height. */
    public int[] footprint() {
        int[] at = area(controller.worldCursor().x(), controller.worldCursor().y());
        int left = Math.max(0, at[0]) * 16, top = Math.max(0, at[1]) * 16, cell = level.getBlockPixelSize();
        return new int[] {left, top, Math.min(at[2] * 16, level.getMap().getWidth() * cell) - left, Math.min(at[3] * 16, level.getMap().getHeight() * cell) - top};
    }

    /** How far one press of an arrow key goes. */
    public int stepX() { return kit.stepX() * 16; }
    public int stepY() { return kit.stepY() * 16; }
    /** Where the first of its squares begins. */
    public int startX() { return kit.offsetX() * 16; }
    public int startY() { return kit.offsetY() * 16; }

    // ------------------------------------------------------------------ one stroke

    /** One touch of the brush where the cursor is. */
    public void dab(boolean erase) { press(erase); release(); }

    public void press(boolean erase) {
        if (!active()) return;
        release();
        erasing = erase;
        full = false;
        stroke = new GroundStroke(level, kit, drawn, new GroundWriter.Held(controller.blocksInHand(), controller.chunksInHand()));
        lastX = controller.worldCursor().x();
        lastY = controller.worldCursor().y();
        cover(List.of(area(lastX, lastY)));
    }

    /** Draws on to where the cursor is now. */
    public void follow() {
        if (stroke == null) return;
        int x = controller.worldCursor().x(), y = controller.worldCursor().y();
        if (x == lastX && y == lastY) return;
        // Every square between the two points, so a quick drag leaves no gaps.
        int steps = Math.max(1, Math.max(Math.abs(x - lastX) * 2 / stepX(), Math.abs(y - lastY) * 2 / stepY()));
        var areas = new ArrayList<int[]>();
        for (int i = 1; i <= steps; i++) {
            int[] at = area(lastX + (x - lastX) * i / steps, lastY + (y - lastY) * i / steps);
            if (stroke.missing(at[0], at[1], at[2], at[3], erasing, slopes())) areas.add(at);
        }
        if (!areas.isEmpty() && !cover(areas)) coverSome(areas);
        lastX = x;
        lastY = y;
    }

    /** Draws in as many of the first areas as the level has room for, when that is not all of them. */
    private void coverSome(List<int[]> areas) {
        while (areas.size() > 1) {
            int half = areas.size() / 2;
            areas = cover(areas.subList(0, half)) ? areas.subList(half, areas.size()) : areas.subList(0, half);
        }
    }

    /** Draws in some areas as one step; false when the level has no room for all of it, and then nothing changes. */
    private boolean cover(List<int[]> areas) {
        if (shown != null) shown.undo();
        boolean fits = true;
        try {
            shown = stroke.draw(areas, erasing, slopes());
        } catch (GroundWriter.Full noRoom) {
            fits = false;
            if (!full) {
                MenuFeedback.emit(MenuFeedback.Cue.ERROR);
                controller.setStatus(UiMessages.text("editor.ground.error.no_room"));
            }
            full = true;
        }
        if (shown != null) shown.apply();
        return fits;
    }

    /** Ends the stroke and keeps it as one undo step. */
    public void release() {
        if (stroke == null) return;
        var done = shown;
        int room = stroke.room();
        boolean quiet = full;
        stroke = null;
        shown = null;
        if (done == null) return;
        done.undo();
        if (!done.changesAnything()) return;
        controller.executeCommand(done);
        MenuFeedback.emit(MenuFeedback.Cue.PLACE);
        if (controller.projects() != null) controller.projects().tour().recordTerrainPainted();
        if (!quiet && room <= SHORT_OF_ROOM) controller.setStatus(UiMessages.text("editor.ground.status.room_left", Map.of("count", room)));
    }

    /** Takes the stroke back as if it had never been drawn. */
    public void cancel() {
        if (stroke == null) return;
        if (shown != null) shown.undo();
        stroke = null;
        shown = null;
        controller.setStatus(UiMessages.text("editor.ground.status.cancelled"));
    }

    /** Cells of ground placed by hand that this stroke draws anew, for the view to point out; each x + y * {@link #cellsAcross}. */
    public Set<Integer> redrawn() { return stroke == null ? Set.of() : stroke.adopted(); }
    public int cellsAcross() { return level.getMap().getWidth() * level.getChunksPerBlockSide(); }
}
