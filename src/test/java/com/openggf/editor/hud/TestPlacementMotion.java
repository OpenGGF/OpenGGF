package com.openggf.editor.hud;

import com.openggf.editor.canvas.PlacementMotion;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** The pop, the puff and the ring run follow real edits, are brief and never hold the level back. */
class TestPlacementMotion extends EditorCanvasTestBase {
    private long now = 5000;
    private final PlacementMotion motion = new PlacementMotion(() -> now);

    private void draw() { motion.frame(controller); }

    private void rest() {
        now += PlacementMotion.LONGEST_MS;
        draw();
        assertTrue(motion.idle(), "over within " + PlacementMotion.LONGEST_MS + " ms");
    }

    @Test
    void anObjectPopsInLandsAndPuffsAwayWhicheverWayTheEditIsMade() {
        draw();
        ObjectSpawn monitor = place(MONITOR, 100, 100);
        draw();
        assertTrue(motion.scale(monitor) < .7f);
        rest();
        assertEquals(1, motion.scale(monitor));

        press(GLFW_KEY_G);
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_ENTER);
        ObjectSpawn moved = objects().getFirst();
        assertNotEquals(monitor.x(), moved.x());
        draw();
        assertTrue(motion.scale(moved) > 1, "It lands rather than appears");
        assertTrue(motion.gone().isEmpty());
        rest();

        controller.deletePlacements();
        assertTrue(objects().isEmpty());
        draw();
        assertEquals(List.of(moved), motion.gone().stream().map(PlacementMotion.Gone::object).toList());
        controller.undo();
        draw();
        assertTrue(motion.gone().isEmpty(), "Back in the level, not leaving it");
        assertTrue(motion.scale(moved) < 1);
        rest();
        controller.redo();
        draw();
        assertEquals(1, motion.gone().size());
        rest();
        assertTrue(motion.gone().isEmpty());
    }

    @Test
    void theRingsOfALineShowUpOneAfterTheOtherAlongIt() {
        draw();
        controller.setSpawnEditMode(com.openggf.editor.EditorSpawnEditMode.RINGS);
        controller.setRingTool(RingTool.LINE);
        // Drawn from right to left: the order is the line's, not the level's.
        point(250, 100);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point(40, 100);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        draw();
        var line = rings().stream().sorted(Comparator.comparingInt(RingSpawn::x).reversed()).toList();
        assertTrue(line.size() > 5);
        assertTrue(motion.scale(line.getFirst()) > 0);
        assertEquals(0, motion.scale(line.getLast()));
        now += 40;
        draw();
        var shown = line.stream().map(ring -> motion.scale(ring) > 0).toList();
        int count = (int) shown.stream().filter(Boolean::booleanValue).count();
        assertTrue(count > 1 && count < line.size());
        assertEquals(IntStream.range(0, line.size()).mapToObj(i -> i < count).toList(), shown);
        rest();
        for (var ring : line) assertEquals(1, motion.scale(ring));
    }

    @Test
    void openingALevelOrChangingAGreatDealShowsNothingMoving() {
        place(MONITOR, 100, 100);
        draw();
        assertTrue(motion.idle(), "The first look at a level is not an edit");
        for (int i = 0; i < 60; i++) ring(8 + 8 * i, 60);
        draw();
        rest();
        controller.selectAllPlacements();
        for (int i = 0; i < 2; i++) {
            press(GLFW_KEY_G);
            press(GLFW_KEY_RIGHT);
            press(GLFW_KEY_ENTER);
        }
        draw();
        assertFalse(motion.idle());
        rest();
        for (int i = 0; i < 80; i++) ring(8 + 8 * i, 80);
        controller.selectPlacements(PlacementSelection.EMPTY);
        controller.selectAllPlacements();
        draw();
        rest();
        controller.deletePlacements();
        draw();
        assertTrue(motion.idle(), "A whole level at once just goes");
    }
}
