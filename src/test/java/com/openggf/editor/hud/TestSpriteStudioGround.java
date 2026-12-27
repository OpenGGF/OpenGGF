package com.openggf.editor.hud;

import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundShape;
import com.openggf.editor.hud.SpriteStudioHud.Page;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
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

    @Test
    void artGoesFromASpriteToTheGroundAndBack() {
        SpriteStudioStarters.create(bench.session(), SpriteStudioStarters.library().find("crate"));
        bench.hud.open(Page.STUDIO);
        bench.tick();
        var crate = bench.session().creation();
        bench.key(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL);
        var ground = open(256, 200);
        bench.pointAt(200, 100);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertTrue(ground.floating());
        var area = ground.carriedArea();
        assertEquals(crate.width(), area.width());
        assertEquals(200, area.x() + area.width() / 2, "it hangs around the pointer");
        assertFalse(bench.level.hasUndoHistory(), "nothing is in the level before it is put down");
        bench.key(GLFW_KEY_RIGHT);
        assertEquals(area.x() + 1, ground.carriedArea().x());
        bench.key(GLFW_KEY_ENTER);
        assertFalse(ground.floating());
        byte[] art = crate.frames().getFirst().pixels();
        for (int i = 0; i < art.length; i++) if (art[i] != 0)
            assertNotEquals(0, ground.pixel(area.x() + 1 + i % crate.width(), area.y() + i / crate.width()), "pixel " + i);
        bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertFalse(bench.level.hasUndoHistory(), "putting it down was one step");
        bench.key(GLFW_KEY_Y, GLFW_KEY_LEFT_CONTROL);

        // The other way round, with the mouse.
        bench.click("tool.select");
        bench.stroke(LEFT, area.x() + 1, area.y(), area.x() + 8, area.y() + 7);
        bench.click("edit.copy");
        bench.key(GLFW_KEY_ESCAPE);
        assertNull(ground.carriedArea());
        assertTrue(bench.workspace.active());
        bench.key(GLFW_KEY_ESCAPE);
        assertFalse(bench.workspace.active());
        bench.workspace.activate();
        bench.tick();
        SpriteStudioStarters.create(bench.session(), SpriteStudioStarters.Kind.BLOCK, 16, 16);
        bench.hud.open(Page.STUDIO);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertTrue(bench.session().floating());
        assertEquals(8, bench.session().carriedArea().width());
        assertNotEquals(0, bench.session().pixel(bench.session().carriedArea().x(), bench.session().carriedArea().y()));
    }

    @Test
    void withNothingCopiedPasteSaysSo() {
        var ground = open(256, 200);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertFalse(ground.floating());
        assertEquals(UiMessages.text("editor.sprite_studio.refusal.nothing_copied"), bench.hud.toast());
        bench.key(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL);
        assertEquals(UiMessages.text("editor.sprite_studio.ground.refusal.nothing_marked"), bench.hud.toast());
    }

    @Test
    void escapeGivesUpAStrokeOnTheGround() {
        var ground = open(256, 200);
        for (String tool : new String[] {"tool.pencil", "tool.fill", "tool.ellipse"}) {
            bench.click(tool);
            bench.pointAt(200, 60);
            bench.mouse(LEFT, true);
            bench.pointAt(220, 80);
            assertNotEquals(0, ground.pixel(200, 60) + ground.pixel(210, 60), tool);
            bench.key(GLFW_KEY_ESCAPE);
            bench.pointAt(240, 60);
            bench.mouse(LEFT, false);
            assertFalse(bench.level.hasUndoHistory(), tool);
            assertEquals(0, ground.pixel(200, 60) + ground.pixel(210, 60), tool);
        }
        bench.click("ground.shape");
        int before = solid(ground);
        bench.buttons[BUTTON_A] = true;
        bench.tick();
        assertTrue(solid(ground) >= before);
        bench.pad(BUTTON_B);
        bench.buttons[BUTTON_A] = false;
        bench.tick();
        assertEquals(before, solid(ground));
        assertFalse(bench.level.hasUndoHistory());
        assertTrue(bench.workspace.active(), "it only gave up the stroke");
    }

    @Test
    void aSmallWindowShowsTheWayBackHereToo() {
        bench = new SpriteStudioBench(SpriteStudioProjects.openWithRoom(GameId.S2), 320, 224);
        open(256, 200);
        for (Mode mode : Mode.values()) {
            bench.hud.groundMode(mode);
            for (int device = 0; device < 2; device++) {
                if (device == 0) bench.key(GLFW_KEY_LEFT_ALT); else bench.pad(BUTTON_LEFT_BUMPER);
                var prompts = bench.hud.prompts(320);
                assertTrue(prompts.stream().anyMatch(prompt -> prompt.glyph() == EditorHud.Glyph.EAST), mode + " shows " + prompts);
                assertTrue(EditorHudPainter.promptFit(prompts, bench.hud.controller(), 320).total() <= 320 - 12, mode + " has room for " + prompts);
            }
        }
    }
}
