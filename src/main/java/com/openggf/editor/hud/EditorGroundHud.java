package com.openggf.editor.hud;

import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorInputHandler.Action;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.hud.EditorHud.Prompt;
import com.openggf.editor.hud.EditorHud.WheelItem;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.terrain.GroundBrush;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static com.openggf.editor.hud.EditorHudTheme.*;

/** The ground brush in the built-in front end: its button beside the hotbar, its frame in the level, its words and its pad. */
final class EditorGroundHud {
    private EditorGroundHud() { }

    /** Between the button and the blocks. */
    private static final int ROOM = 10;

    private static final String[] ICON = {
            "................",
            ".........X..X...",
            "........XXXXXXXX",
            "........XXXXXXXX",
            "........X......X",
            "..X..X..X.XX.X.X",
            "XXXXXXXXX......X",
            "XXXXXXXXX.XX.X.X",
            "X..............X",
            "X.XX.X.XX.X.XX.X",
            "X..............X",
            "X.X.XX.X.XX.X..X",
            "X..............X",
            "XXXXXXXXXXXXXXXX"};

    /** Whether the hotbar has the button beside it now. */
    static boolean offered(LevelEditorController controller) {
        return controller.depth() == EditorHierarchyDepth.WORLD && !controller.isSpawnEditing() && controller.currentLevel() != null;
    }

    /** What the button adds to the width of the hotbar. */
    static float room(LevelEditorController controller, float slot) { return offered(controller) ? slot + ROOM : 0; }

    static void button(EditorHudCanvas c, Rect area, EditorHud hud, List<EditorHud.Hit> hits) {
        boolean active = hud.controller().groundBrush().active();
        c.rect(area.x(), area.y(), area.w(), area.h(), active || hud.over(area) ? PANEL_HIGHLIGHT : TILE, 1);
        EditorObjectIcons.icon(c, ICON, area.x() + 4, area.y() + 2, area.w() - 8, area.h() - 8, active ? GOLD : TEXT_DIM);
        if (active) c.frame(area.x() - 1, area.y() - 1, area.w() + 2, area.h() + 2, 2, GOLD, .75f + .25f * (float) Math.sin(hud.tick * .12));
        else c.frame(area.x(), area.y(), area.w(), area.h(), 1, LINE, 1);
        if (!hud.controllerPrompts) c.cellText("G", area.x() + 2, area.y() + area.h() - 9, EditorHudCanvas.Size.SMALL, TEXT_DIM, 1);
        hits.add(new EditorHud.Hit(area, Modal.NONE, EditorHud.HIT_GROUND, 0));
    }

    /** The squares the brush covers, and blocks placed by hand that this stroke draws anew. */
    static void footprint(EditorHudCanvas c, Rect game, float unit, int cameraX, int cameraY, GroundBrush brush, long tick) {
        int[] at = brush.footprint();
        float x = game.x() + (at[0] - cameraX) * unit, y = game.y() + (at[1] - cameraY) * unit, w = at[2] * unit, h = at[3] * unit;
        for (int cell : brush.redrawn()) {
            float cx = game.x() + (cell % brush.cellsAcross() * 16 - cameraX) * unit, cy = game.y() + (cell / brush.cellsAcross() * 16 - cameraY) * unit;
            if (cx < game.right() && cy < game.bottom() && cx + 16 * unit > game.x() && cy + 16 * unit > game.y()) c.rect(cx, cy, 16 * unit, 16 * unit, ACCENT, .3f);
        }
        int colour = brush.erasing() ? WARN : GOLD;
        c.rect(x, y, w, h, colour, .12f);
        c.frame(x - 1, y - 1, w + 2, h + 2, 1, SHADOW, .8f);
        c.frame(x, y, w, h, 2, colour, .7f + .3f * (float) Math.sin(tick * .12));
    }

    static EditorCanvasInfo.Line busy(GroundBrush brush) {
        return new EditorCanvasInfo.Line(EditorCanvasInfo.Tone.BUSY, !brush.redrawn().isEmpty() ? UiMessages.text("editor.ground.busy.redrawing")
                : brush.erasing() ? UiMessages.text("editor.ground.busy.erasing") : UiMessages.text("editor.ground.busy.drawing"));
    }

    static String hint(boolean pad) { return pad ? UiMessages.text("editor.ground.hint.pad") : UiMessages.text("editor.ground.hint.mouse"); }

    static List<Prompt> prompts(EditorHud hud) {
        GroundBrush brush = hud.controller().groundBrush();
        var prompts = new ArrayList<Prompt>(8);
        prompts.add(new Prompt(Glyph.LSTICK, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.move_1fj75")));
        if (brush.drawing()) {
            prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.cancel_x9d2fu"), brush::cancel));
            return prompts;
        }
        prompts.add(new Prompt(Glyph.SOUTH, "Space", UiMessages.text("editor.canvas.prompt.draw"), hud.press(Action.APPLY_PRIMARY_ACTION)));
        prompts.add(new Prompt(Glyph.WEST, "Del", UiMessages.text("editor.editor_hud.erase_140o7a"), hud.press(Action.ERASE_SELECTION)));
        prompts.add(new Prompt(Glyph.BUMPERS, "[ ]", UiMessages.text("editor.ground.prompt.size"),
                () -> brush.resize(brush.size() < GroundBrush.LARGEST ? 1 : 1 - GroundBrush.LARGEST)));
        if (brush.offersSlopes()) prompts.add(new Prompt(Glyph.RT, "N",
                brush.slopes() ? UiMessages.text("editor.ground.prompt.ledges") : UiMessages.text("editor.ground.prompt.slopes"), hud.press(Action.TOGGLE_GROUND_SLOPES)));
        prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.canvas.prompt.done"), hud.press(Action.TOGGLE_GROUND_BRUSH)));
        prompts.add(new Prompt(Glyph.VIEW, "Q", UiMessages.text("editor.editor_hud.tools_1c7yd7"), hud::pressTools));
        prompts.add(new Prompt(Glyph.MENU, "F1", UiMessages.text("editor.editor_hud.menu_1fblr"), hud::pressMenu));
        return prompts;
    }

    /** The tools that matter with the brush in hand, or the way to take it. */
    static void wheelItems(EditorHud hud, List<WheelItem> items) {
        GroundBrush brush = hud.controller().groundBrush();
        if (!brush.active()) {
            items.add(new WheelItem(UiMessages.text("editor.ground.name"), UiMessages.text("editor.ground.wheel.detail"), hud.press(Action.TOGGLE_GROUND_BRUSH)));
            return;
        }
        items.add(new WheelItem(UiMessages.text("editor.ground.wheel.larger"), "", hud.press(Action.GROUND_LARGER)));
        items.add(new WheelItem(UiMessages.text("editor.ground.wheel.smaller"), "", hud.press(Action.GROUND_SMALLER)));
        if (brush.offersSlopes()) items.add(new WheelItem(brush.slopes() ? UiMessages.text("editor.ground.prompt.ledges") : UiMessages.text("editor.ground.prompt.slopes"),
                brush.slopes() ? UiMessages.text("editor.ground.wheel.ledges_detail") : UiMessages.text("editor.ground.wheel.slopes_detail"), hud.press(Action.TOGGLE_GROUND_SLOPES)));
        items.add(new WheelItem(UiMessages.text("editor.ground.wheel.blocks"), UiMessages.text("editor.ground.wheel.blocks_detail"), hud.press(Action.TOGGLE_GROUND_BRUSH)));
    }

    /** One tick of a pad with the brush in hand; {@code steer} moves the cursor. */
    static void updatePad(EditorHud hud, Runnable steer) {
        GroundBrush brush = hud.controller().groundBrush();
        EditorHudPad pad = hud.pad;
        steer.run();
        if (brush.drawing()) {
            if (pad.pressed(EAST)) { brush.cancel(); pad.consumeHeld(); return; }
            // A stroke of the mouse or a key is theirs to end.
            if (!hud.padGround) return;
            brush.follow();
            if (!pad.held(brush.erasing() ? WEST : SOUTH)) { brush.release(); hud.padGround = false; hud.contentChanged = true; }
            return;
        }
        hud.padGround = false;
        if (pad.pressed(SOUTH) || pad.pressed(WEST)) {
            brush.press(!pad.pressed(SOUTH));
            hud.padGround = brush.drawing();
        } else if (pad.repeated(LB)) hud.press(Action.GROUND_SMALLER).run();
        else if (pad.repeated(RB)) hud.press(Action.GROUND_LARGER).run();
        else if (pad.pressed(RT)) hud.press(Action.TOGGLE_GROUND_SLOPES).run();
        else if (pad.pressed(EAST)) hud.press(Action.TOGGLE_GROUND_BRUSH).run();
        else if (pad.pressed(R3)) hud.press(Action.TOGGLE_COLLISION_OVERLAY).run();
    }
}
