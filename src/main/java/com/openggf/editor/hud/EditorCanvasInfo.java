package com.openggf.editor.hud;

import com.openggf.editor.EditorInputHandler.Action;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.CanvasHit;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.editor.canvas.RingTool;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Prompt;
import com.openggf.i18n.UiMessages;

import java.util.List;
import java.util.Map;

/** The level view's one-line help: what is happening, what is under the cursor or what to do next. */
public final class EditorCanvasInfo {
    private EditorCanvasInfo() { }

    enum Tone { BUSY, NEWS, THING, HINT }

    record Line(Tone tone, String text) { }

    static Line line(EditorHud hud) {
        LevelEditorController controller = hud.controller();
        EditorCanvas canvas = controller.canvas();
        if (canvas.dragging()) return new Line(Tone.BUSY, busy(controller, canvas));
        if (hud.pointerOnLimits) return new Line(Tone.THING, limits(controller) + " " + UiMessages.text("editor.canvas.limits.click"));
        if (controller.groundBrush().drawing()) return EditorGroundHud.busy(controller.groundBrush());
        CanvasHit hover = controller.isPastePreviewActive() ? null : canvas.hover();
        // News stays until the cursor goes on to something else.
        if (hud.toastFrames > 0 && hud.toast != null && (hover == null || !hud.cursorLeftToast())) return new Line(Tone.NEWS, hud.toast);
        return here(controller, hover, hud.controllerPrompts);
    }

    /** The same help for mouse and keyboard, where a front end shows news in a place of its own. */
    public static String help(LevelEditorController controller) {
        EditorCanvas canvas = controller.canvas();
        if (canvas.dragging()) return busy(controller, canvas);
        if (controller.groundBrush().drawing()) return EditorGroundHud.busy(controller.groundBrush()).text();
        CanvasHit hover = controller.isPastePreviewActive() ? null : canvas.hover();
        // F2 belongs to the built-in front end; others have the settings beside the level.
        if (hover == null && controller.placementSelection().size() == 1) return UiMessages.text("editor.canvas.hint.many_selected", Map.of("count", 1));
        return here(controller, hover, false).text();
    }

    private static Line here(LevelEditorController controller, CanvasHit hover, boolean pad) {
        EditorCanvas canvas = controller.canvas();
        if (hover != null) return new Line(Tone.THING, CanvasText.describe(controller, hover));
        int selected = controller.placementSelection().size();
        CanvasHit locked = selected > 0 || controller.isPastePreviewActive() ? null : canvas.lockedHere();
        if (locked != null) return new Line(Tone.THING, CanvasText.locked(controller, locked) + " "
                + UiMessages.text(pad ? "editor.canvas.hint.unlock_pad" : "editor.canvas.hint.unlock"));
        if (selected == 1 && controller.selectedObjectSpawn() != null) {
            var name = Map.<String, Object>of("name", controller.objectName(controller.selectedObjectSpawn()));
            return new Line(Tone.HINT, pad ? UiMessages.text("editor.canvas.hint.one_selected_pad", name)
                    : UiMessages.text("editor.canvas.hint.one_selected", name));
        }
        if (selected > 0) {
            var count = Map.<String, Object>of("count", selected);
            return new Line(Tone.HINT, pad ? UiMessages.text("editor.canvas.hint.many_selected_pad", count)
                    : UiMessages.text("editor.canvas.hint.many_selected", count));
        }
        if (controller.isPastePreviewActive()) return new Line(controller.placingStamp() == null ? Tone.HINT : Tone.BUSY,
                controller.placingStamp() == null ? UiMessages.text("editor.canvas.status.paste_ready")
                        : UiMessages.text("editor.canvas.status.stamp_ready", Map.of("name", controller.placingStamp().name())));
        if (controller.isSelectingRegion()) return new Line(Tone.HINT, UiMessages.text("editor.canvas.status.draw_box"));
        var region = controller.regionSelection();
        if (region != null) return new Line(Tone.HINT, UiMessages.text("editor.canvas.hint.region",
                Map.of("width", CanvasText.number(region.width()), "height", CanvasText.number(region.height()))));
        return new Line(Tone.HINT, next(controller, canvas, pad));
    }

    /** What is hidden from the view and how much is locked; empty when nothing is. */
    public static String limits(LevelEditorController controller) {
        var reach = controller.reach();
        var parts = new java.util.ArrayList<String>(2);
        if (!reach.hidden().isEmpty()) parts.add(UiMessages.text("editor.canvas.limits.hidden", Map.of("kinds",
                String.join(", ", reach.hidden().stream().map(EditorHud::name).toList()))));
        if (reach.lockedCount() > 0) parts.add(UiMessages.text("editor.canvas.limits.locked", Map.of("count", reach.lockedCount())));
        return String.join(" ", parts);
    }

    private static String next(LevelEditorController controller, EditorCanvas canvas, boolean pad) {
        if (controller.groundBrush().active()) return EditorGroundHud.hint(pad);
        if (controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS && controller.objectPaletteOrNull() != null) {
            var brush = Map.<String, Object>of("name", CanvasText.brushName(controller));
            return pad ? UiMessages.text("editor.canvas.hint.objects_pad", brush) : UiMessages.text("editor.canvas.hint.objects", brush);
        }
        if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS) {
            if (canvas.ringTool() != RingTool.ONE)
                return UiMessages.text(pad ? "editor.canvas.hint.ring_shape_pad" : "editor.canvas.hint.ring_shape");
            return UiMessages.text(pad ? "editor.canvas.hint.rings_pad" : "editor.canvas.hint.rings");
        }
        return UiMessages.text(pad ? "editor.canvas.hint.terrain_pad" : "editor.canvas.hint.terrain");
    }

    private static String busy(LevelEditorController controller, EditorCanvas canvas) {
        return switch (canvas.gesture()) {
            case MOVE -> UiMessages.text("editor.canvas.busy.moving", place(canvas));
            case DUPLICATE -> UiMessages.text("editor.canvas.busy.copying", place(canvas));
            case PASTE -> controller.placingStamp() == null ? UiMessages.text("editor.canvas.busy.pasting", place(canvas))
                    : UiMessages.text("editor.canvas.busy.stamping", Map.of("name", controller.placingStamp().name(),
                            "x", CanvasText.number(canvas.landingX()), "y", CanvasText.number(canvas.landingY())));
            case SELECT -> UiMessages.text("editor.canvas.busy.selecting", Map.of("count", canvas.boxedCount()));
            case RESIZE -> UiMessages.text("editor.canvas.busy.resizing",
                    size(canvas.box()));
            case LEVEL_MARK -> {
                var marks = canvas.draggedMarks();
                yield switch (canvas.held().kind()) {
                    case START -> UiMessages.text("editor.canvas.busy.start", Map.of("x", CanvasText.number(marks.startX()), "y", CanvasText.number(marks.startY())));
                    case WATER -> UiMessages.text("editor.canvas.busy.water", Map.of("y", CanvasText.number(marks.water())));
                    default -> UiMessages.text("editor.canvas.busy.camera", size(marks.edges()));
                };
            }
            case RINGS -> UiMessages.text("editor.canvas.busy.rings",
                    Map.of("count", canvas.ringPoints().size(), "spacing", canvas.spacing()));
            case NONE, PRESSED -> "";
        };
    }

    private static Map<String, Object> place(EditorCanvas canvas) {
        return Map.of("x", CanvasText.number(canvas.landingX()), "y", CanvasText.number(canvas.landingY()));
    }

    private static Map<String, Object> size(com.openggf.editor.selection.EditorPlacements.Box box) {
        return Map.of("width", CanvasText.number(box.width()), "height", CanvasText.number(box.height()));
    }

    /** The names of the arrow keys on a key cap. */
    static String arrows() { return UiMessages.text("editor.sprite_studio.help.arrows"); }
    static String upDown() { return UiMessages.text("editor.canvas.key.up_down"); }
    static String leftRight() { return UiMessages.text("editor.canvas.key.left_right"); }

    /** Buttons and keys that matter right now in the level view, or null for the ordinary terrain set. */
    static List<Prompt> prompts(EditorHud hud) {
        LevelEditorController controller = hud.controller();
        EditorCanvas canvas = controller.canvas();
        boolean pad = hud.controllerPrompts;
        if (canvas.active()) return busyPrompts(hud, canvas, controller.placingStamp() != null);
        if (controller.isPastePreviewActive()) return List.of(new Prompt(Glyph.LSTICK, arrows(), UiMessages.text("editor.editor_hud.move_1fj75")),
                new Prompt(Glyph.SOUTH, "Enter", UiMessages.text("editor.editor_hud.place_19ykfb"), hud.press(Action.APPLY_PRIMARY_ACTION)),
                new Prompt(Glyph.EAST, "Esc", UiMessages.text(controller.placingStamp() == null ? "editor.editor_hud.cancel_x9d2fu" : "editor.canvas.prompt.done"),
                        controller::cancelPastePreview));
        if (controller.groundBrush().active()) return EditorGroundHud.prompts(hud);
        if (!controller.isSpawnEditing()) return null;
        boolean rings = controller.spawnEditMode() == EditorSpawnEditMode.RINGS;
        Prompt tools = new Prompt(Glyph.VIEW, "Q", UiMessages.text("editor.editor_hud.tools_1c7yd7"), hud::pressTools);
        Prompt menu = new Prompt(Glyph.MENU, "F1", UiMessages.text("editor.editor_hud.menu_1fblr"), hud::pressMenu);
        if (!controller.placementSelection().isEmpty()) {
            var drawing = controller.pictures().kind(controller.objectInQuestion());
            Prompt clear = new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.canvas.prompt.clear"), hud.press(Action.CLEAR_REGION));
            if (pad) return List.of(new Prompt(Glyph.LSTICK, "", UiMessages.text("editor.editor_hud.move_1fj75")),
                    new Prompt(Glyph.SOUTH, "", UiMessages.text("editor.canvas.prompt.hold_to_drag")),
                    new Prompt(Glyph.RT, "", UiMessages.text("editor.canvas.prompt.add"), hud.press(Action.ADD_TO_SELECTION)), clear, tools, menu);
            if (drawing != com.openggf.editor.EditorPictures.Kind.NONE) return List.of(new Prompt(null, "G", UiMessages.text("editor.editor_hud.move_1fj75"), hud.press(Action.GRAB_SELECTION)),
                    new Prompt(null, "Enter", UiMessages.text(drawing == com.openggf.editor.EditorPictures.Kind.SPRITE ? "editor.canvas.prompt.edit_sprite" : "editor.canvas.prompt.change_look"), hud.press(Action.EDIT_PICTURE)),
                    new Prompt(null, "Ctrl+D", UiMessages.text("editor.canvas.prompt.duplicate"), hud.press(Action.DUPLICATE_SELECTION)),
                    new Prompt(null, "Del", UiMessages.text("editor.canvas.prompt.delete"), hud.press(Action.DELETE_SPAWN)), clear, tools, menu);
            return List.of(new Prompt(null, "G", UiMessages.text("editor.editor_hud.move_1fj75"), hud.press(Action.GRAB_SELECTION)),
                    new Prompt(null, "Ctrl+D", UiMessages.text("editor.canvas.prompt.duplicate"), hud.press(Action.DUPLICATE_SELECTION)),
                    new Prompt(null, "H", UiMessages.text("editor.canvas.prompt.flip"), hud.press(Action.TOGGLE_H_FLIP)),
                    new Prompt(null, "Del", UiMessages.text("editor.canvas.prompt.delete"), hud.press(Action.DELETE_SPAWN)), clear, tools, menu);
        }
        Prompt move = new Prompt(Glyph.LSTICK, arrows(), UiMessages.text("editor.editor_hud.move_1fj75"));
        Prompt place = new Prompt(Glyph.SOUTH, "Space", canvas.ringTool() != RingTool.ONE && rings
                ? UiMessages.text("editor.canvas.prompt.draw") : UiMessages.text("editor.editor_hud.place_19ykfb"), hud.press(Action.APPLY_PRIMARY_ACTION));
        Prompt pick = new Prompt(Glyph.WEST, "E", UiMessages.text("editor.editor_hud.pick_1hb9d"), hud.press(Action.PERFORM_EYEDROP));
        Prompt second = rings ? new Prompt(Glyph.BUMPERS, "1-4", UiMessages.text("editor.canvas.prompt.shape"), hud.press(Action.NEXT_RING_TOOL))
                : new Prompt(Glyph.NORTH, "Tab", UiMessages.text("editor.editor_hud.library_ua1q57"), hud::pressLibrary);
        if (rings) return List.of(move, place, second, pick, tools, menu);
        return List.of(move, place, pick, second, new Prompt(Glyph.BUMPERS, "1-0", UiMessages.text("editor.editor_hud.brush_12dp96"), hud::nextBrush), tools, menu);
    }

    private static List<Prompt> busyPrompts(EditorHud hud, EditorCanvas canvas, boolean stamping) {
        var prompts = new java.util.ArrayList<Prompt>(5);
        prompts.add(new Prompt(Glyph.LSTICK, arrows(), UiMessages.text("editor.editor_hud.move_1fj75")));
        if (canvas.gesture() == EditorCanvas.Gesture.RINGS) {
            prompts.add(new Prompt(Glyph.BUMPERS, "[ ]", UiMessages.text("editor.canvas.prompt.spacing"), hud.press(Action.RING_SPACING_UP)));
            if (canvas.ringTool() == RingTool.ARC) prompts.add(new Prompt(Glyph.DPAD, "- =", UiMessages.text("editor.canvas.prompt.curve"), () -> hud.controller().changeRingBend(1)));
        }
        if (canvas.carried()) prompts.add(new Prompt(Glyph.SOUTH, "Space", switch (canvas.gesture()) {
            case SELECT -> UiMessages.text("editor.editor_hud.select_14w8yl8");
            default -> UiMessages.text("editor.editor_hud.place_19ykfb");
        }, hud.press(Action.APPLY_PRIMARY_ACTION)));
        if (canvas.gesture() != EditorCanvas.Gesture.SELECT) prompts.add(new Prompt(Glyph.RT, "Ctrl", UiMessages.text("editor.canvas.prompt.no_grid")));
        prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text(canvas.gesture() == EditorCanvas.Gesture.PASTE && stamping
                ? "editor.canvas.prompt.done" : "editor.editor_hud.cancel_x9d2fu"), hud.controller()::cancelGesture));
        return prompts;
    }
}
