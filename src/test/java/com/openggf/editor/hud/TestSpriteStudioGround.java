package com.openggf.editor.hud;

import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundShape;
import com.openggf.editor.hud.SpriteStudioHud.Page;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.game.GameId;
import org.junit.jupiter.api.Test;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Paints and shapes the ground of a real project with real mouse, key and pad events. */
class TestSpriteStudioGround {
    private static final int LEFT = GLFW_MOUSE_BUTTON_LEFT, SOIL = 2 * 16 + 3;

    private SpriteStudioBench bench = new SpriteStudioBench(SpriteStudioProjects.openWithRoom(GameId.S2), 1280, 720);

    private GroundSession open(int worldX, int worldY) {
        bench.workspace.paintGround(worldX, worldY, 0);
        bench.ticks(2);
        assertEquals(Page.GROUND, bench.hud.page);
        return bench.workspace.ground();
    }

    private static int solid(GroundSession ground) {
        int pixels = 0;
        for (int y = 0; y < ground.height(); y++) for (int x = 0; x < ground.width(); x++) if (ground.profile(x / 16, y / 16).solid(x % 16, y % 16)) pixels++;
        return pixels;
    }

    @Test
    void theMouseAlonePaintsAPictureAndPutsDownAHill() {
        var ground = open(256, 200);
        bench.click("panel.paint." + SOIL);
        bench.stroke(LEFT, 200, 100, 210, 100);
        assertEquals(SOIL, ground.pixel(205, 100));
        int before = solid(ground);

        bench.click("ground.shape");
        bench.click("piece.HILL");
        bench.stroke(LEFT, 224, 150);
        int hill = solid(ground);
        assertTrue(hill > before + 1000, "the hill is solid");
        assertNotEquals(0, ground.pixel(224, 140), "and is drawn");
        assertTrue(ground.chosen() && !ground.passable(9, 9));
        bench.click("panel.passable");
        assertTrue(ground.passable(ground.chosenColumn(), ground.chosenRow()));
        bench.click("edit.undo");
        assertFalse(ground.passable(ground.chosenColumn(), ground.chosenRow()));
        bench.click("edit.undo");
        assertEquals(before, solid(ground));
        assertEquals(SOIL, ground.pixel(205, 100), "the picture from before is still there");
        bench.click("edit.redo");
        assertEquals(hill, solid(ground));

        // Back in the level the steps are the level's own, and a new visit begins without any.
        bench.key(GLFW_KEY_ESCAPE);
        assertFalse(bench.workspace.active());
        ground = open(256, 200);
        assertFalse(bench.hud.canUndo());
        assertEquals(hill, solid(ground));
        bench.level.undo();
        bench.level.undo();
        ground = open(256, 200);
        assertEquals(0, ground.pixel(205, 100));
    }

    @Test
    void theKeyboardAlonePaintsShapesAndMovesTheWindow() {
        var ground = open(200, 200);
        bench.key(GLFW_KEY_5);
        int x = bench.hud.cellX + ground.originX(), y = bench.hud.cellY + ground.originY();
        assertEquals(200, x);
        bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        bench.tick();
        for (int i = 0; i < 4; i++) bench.key(GLFW_KEY_RIGHT);
        bench.input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        bench.tick();
        for (int i = 0; i <= 4; i++) assertEquals(ground.color(), ground.pixel(x + i - ground.originX(), y - ground.originY()));
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertEquals(0, ground.pixel(x - ground.originX(), y - ground.originY()), "holding Enter was one stroke");

        bench.key(GLFW_KEY_2, GLFW_KEY_LEFT_SHIFT);
        assertEquals(Mode.SHAPE, ground.mode());
        bench.key(GLFW_KEY_3);
        assertEquals(GroundShape.STEEP, ground.piece());
        int empty = solid(ground), from = bench.hud.cellX;
        bench.key(GLFW_KEY_LEFT);
        assertEquals(from - 16, bench.hud.cellX, "a ready piece moves by whole cells");
        bench.key(GLFW_KEY_ENTER);
        assertTrue(solid(ground) > empty + 400);
        bench.key(GLFW_KEY_A);
        assertEquals(Reach.EVERYWHERE, ground.reach());
        bench.key(GLFW_KEY_A);

        int origin = ground.originX();
        for (int i = 0; i < 30; i++) bench.key(GLFW_KEY_RIGHT);
        assertTrue(ground.originX() > origin, "the window follows the cursor over the level");
        assertTrue(bench.hud.cellX < ground.width());
    }

    @Test
    void theGamepadAlonePicksAPieceAndPutsItDown() {
        var ground = open(200, 200);
        bench.axes[AXIS_RIGHT_TRIGGER] = 1;
        bench.tick();
        bench.axes[AXIS_RIGHT_TRIGGER] = -1;
        bench.tick();
        assertEquals(Mode.SHAPE, ground.mode());
        var piece = ground.piece();
        bench.pad(BUTTON_RIGHT_BUMPER);
        assertNotEquals(piece, ground.piece());
        bench.pad(BUTTON_Y);
        assertEquals("piece." + ground.piece(), bench.hud.ui().focus);
        bench.pad(BUTTON_DPAD_RIGHT);
        bench.pad(BUTTON_A);
        assertNull(bench.hud.ui().focus, "the piece is in hand");
        int empty = solid(ground);
        bench.pad(BUTTON_A);
        assertTrue(solid(ground) > empty);
        bench.pad(BUTTON_X);
        assertEquals(empty, solid(ground));
        bench.pad(BUTTON_B);
        assertFalse(bench.workspace.active());
    }

    @Test
    void withoutAProjectTheStudioMakesOneAndGoesOnAtTheSameSpot() {
        bench = new SpriteStudioBench(null, 1280, 720);
        bench.offered = SpriteStudioProjects.openWithRoom(GameId.S2);
        bench.workspace.paintGround(300, 220, 0);
        bench.tick();
        assertEquals(Page.OFFER, bench.hud.page);
        bench.click("offer.project");
        assertTrue(bench.askedForProject);
        assertEquals(Page.GROUND, bench.hud.page);
        var ground = bench.workspace.ground();
        assertEquals(300, ground.originX() + ground.focusX());
        assertEquals(220, ground.originY() + ground.focusY());
    }

    @Test
    void theTilePickerOpensTheNearestPlaceOfABlock() {
        bench.workspace.deactivate();
        bench.workspace.paintBlock(1, 0, 0, 0);
        bench.ticks(2);
        var ground = bench.workspace.ground();
        assertEquals(192, ground.originX() + ground.focusX(), "the middle of the only place it has");
        assertEquals(192, ground.originY() + ground.focusY());
        bench.workspace.deactivate();
        bench.workspace.paintBlock(7, 0, 0, 0);
        assertFalse(bench.workspace.active(), "a block that stands nowhere has no ground to show");
    }
}
