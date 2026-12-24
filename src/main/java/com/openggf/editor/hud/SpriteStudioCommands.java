package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundSession.Shaper;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.editor.sprite.SpriteStudioCanvas;
import com.openggf.editor.sprite.SpriteStudioFiles;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Mirror;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static com.openggf.platform.Keys.*;

/**
 * Everything the studio can do with one press, written once: the shortcut that runs a command is the
 * one its tooltip, the menu and the cheat sheet show.
 */
final class SpriteStudioCommands {
    enum Group { TOOLS, GROUND, PICTURE, FRAMES, SPRITE, VIEW }
    private static final int CTRL = 1, SHIFT = 2;

    /** {@code pad} is the control that does the same while drawing with a gamepad, or null. */
    record Command(String id, Group group, String label, Icon icon, String key, int code, int mods, Glyph pad,
                   boolean repeats, BooleanSupplier enabled, BooleanSupplier on, Runnable run) {
        boolean pressed(InputHandler input) {
            if (code == 0) return false;
            int held = (input.isControlDown() || input.isSuperDown() ? CTRL : 0) | (input.isShiftDown() ? SHIFT : 0);
            return held == mods && !input.isAltDown() && (repeats ? MenuInput.textKeyRepeated(input, code) : MenuInput.textKeyPressed(input, code));
        }
    }

    /** What a sprite has and a look does not: its behaviour, frames, size and touch area stay the game's own. */
    private static final Set<String> ONLY_SPRITES = Set.of("tool.hitbox", "frame.add", "frame.duplicate", "frame.earlier", "frame.later", "frame.delete",
            "sprite.place", "sprite.rename", "sprite.size", "sprite.duplicate", "sprite.delete", "sprite.new", "sprite.save_picture", "sprite.save_sheet",
            "sprite.share", "tab.animate", "tab.behaviour");
    private static final Set<String> ONLY_LOOKS = Set.of("look.restore", "look.restore_all");

    /** What painting the ground offers: always, for its picture and for its shape. */
    private static final Set<String> FOR_GROUND = Set.of("ground.picture", "ground.everywhere", "edit.undo", "edit.redo", "sprite.save_project",
            "view.in", "view.out", "view.fit", "view.grid", "view.help");
    private static final Set<String> ONLY_GROUND_PICTURE = Set.of("tool.pencil", "tool.eraser", "tool.fill", "tool.line", "tool.rectangle", "tool.ellipse", "tool.pick",
            "option.brush_less", "option.brush_more", "option.filled", "color.previous", "color.next", "ground.guide");
    private static final Set<String> ONLY_SHAPES = Set.of("ground.line", "ground.follow", "ground.remove", "ground.across", "ground.down", "ground.draws", "ground.passable", "ground.ball");

    private static final BooleanSupplier ALWAYS = () -> true, NEVER = () -> false;
    private final SpriteStudioHud hud;
    private List<Command> commands = List.of();
    private long language = -1;

    SpriteStudioCommands(SpriteStudioHud hud) { this.hud = hud; }

    List<Command> all() {
        if (language != UiMessages.revision()) { language = UiMessages.revision(); commands = build(); }
        return commands;
    }

    /** What applies to what is open now. */
    List<Command> offered() { return all().stream().filter(command -> offered(command.id())).toList(); }

    boolean offered(String id) {
        var ground = hud.ground();
        if (ground == null) return !id.startsWith("ground.") && !(hud.look() == null ? ONLY_LOOKS : ONLY_SPRITES).contains(id);
        if (FOR_GROUND.contains(id)) return true;
        boolean shape = ground.mode() == Mode.SHAPE;
        if (id.equals("ground.track")) return shape && ground.twoTracks();
        if (id.equals("ground.shape")) return ground.shaped();
        return shape ? ONLY_SHAPES.contains(id) : ONLY_GROUND_PICTURE.contains(id);
    }

    Command find(String id) {
        for (Command command : all()) if (command.id().equals(id)) return command;
        throw new IllegalArgumentException("Unknown studio command: " + id);
    }

    static String name(Group group) {
        return switch (group) {
            case TOOLS -> UiMessages.text("editor.sprite_studio.group.tools");
            case PICTURE -> UiMessages.text("editor.sprite_studio.group.picture");
            case FRAMES -> UiMessages.text("editor.sprite_studio.group.frames");
            case SPRITE -> UiMessages.text("editor.sprite_studio.group.sprite");
            case GROUND -> UiMessages.text("editor.sprite_studio.ground.title");
            case VIEW -> UiMessages.text("editor.sprite_studio.group.view");
        };
    }

    private SpriteStudioSession session() { return hud.session(); }
    private SpriteStudioCanvas canvas() { return hud.canvas(); }

    private List<Command> build() {
        var list = new ArrayList<Command>();
        tool(list, "tool.pencil", Tool.PENCIL, Icon.PENCIL, "B", GLFW_KEY_B);
        tool(list, "tool.eraser", Tool.ERASER, Icon.ERASER, "E", GLFW_KEY_E);
        tool(list, "tool.fill", Tool.FILL, Icon.FILL, "G", GLFW_KEY_G);
        tool(list, "tool.line", Tool.LINE, Icon.LINE, "L", GLFW_KEY_L);
        tool(list, "tool.rectangle", Tool.RECTANGLE, Icon.RECTANGLE, "R", GLFW_KEY_R);
        tool(list, "tool.ellipse", Tool.ELLIPSE, Icon.ELLIPSE, "O", GLFW_KEY_O);
        tool(list, "tool.select", Tool.SELECT, Icon.SELECT, "M", GLFW_KEY_M);
        tool(list, "tool.move", Tool.MOVE, Icon.MOVE, "V", GLFW_KEY_V);
        tool(list, "tool.pick", Tool.PICK, Icon.PICK, "I", GLFW_KEY_I);
        tool(list, "tool.replace", Tool.REPLACE, Icon.REPLACE, "C", GLFW_KEY_C);
        tool(list, "tool.hitbox", Tool.HITBOX, Icon.HITBOX, "H", GLFW_KEY_H);
        add(list, "option.brush_less", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.brush_less"), Icon.MINUS, "[", GLFW_KEY_LEFT_BRACKET, 0, null, true,
                () -> canvas().brush() > 1, NEVER, () -> canvas().brush(canvas().brush() - 1));
        add(list, "option.brush_more", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.brush_more"), Icon.PLUS, "]", GLFW_KEY_RIGHT_BRACKET, 0, null, true,
                () -> canvas().brush() < SpriteStudioSession.MAX_BRUSH, NEVER, () -> canvas().brush(canvas().brush() + 1));
        add(list, "option.filled", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.filled"), Icon.RECTANGLE_FILLED, "J", GLFW_KEY_J, 0, null, false,
                ALWAYS, () -> canvas().filled(), () -> canvas().filled(!canvas().filled()));
        add(list, "option.mirror_h", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.mirror_h"), Icon.MIRROR_H, "X", GLFW_KEY_X, 0, null, false,
                ALWAYS, () -> across(session().mirror()), () -> session().mirror(mirror(!across(session().mirror()), down(session().mirror()))));
        add(list, "option.mirror_v", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.mirror_v"), Icon.MIRROR_V, "Y", GLFW_KEY_Y, 0, null, false,
                ALWAYS, () -> down(session().mirror()), () -> session().mirror(mirror(across(session().mirror()), !down(session().mirror()))));
        add(list, "color.previous", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.color_previous"), Icon.COLORS, "Q", GLFW_KEY_Q, 0, Glyph.LB, true,
                ALWAYS, NEVER, () -> hud.color(-1));
        add(list, "color.next", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.color_next"), Icon.COLORS, "W", GLFW_KEY_W, 0, Glyph.RB, true,
                ALWAYS, NEVER, () -> hud.color(1));

        ground(list, "ground.line", UiMessages.text("editor.sprite_studio.ground.line"), Icon.SURFACE, "B", GLFW_KEY_B, ground -> ground.shaper() == Shaper.LINE, ground -> ground.shaper(Shaper.LINE));
        ground(list, "ground.follow", UiMessages.text("editor.sprite_studio.ground.follow"), Icon.PICTURE, "F", GLFW_KEY_F, ground -> ground.shaper() == Shaper.PICTURE, ground -> ground.shaper(Shaper.PICTURE));
        ground(list, "ground.remove", UiMessages.text("editor.sprite_studio.ground.remove"), Icon.ERASER, "E", GLFW_KEY_E, ground -> ground.shaper() == Shaper.REMOVE, ground -> ground.shaper(Shaper.REMOVE));
        ground(list, "ground.across", UiMessages.text("editor.sprite_studio.ground.across"), Icon.FLIP_H, "X", GLFW_KEY_X, GroundSession::across, GroundSession::turnAcross);
        ground(list, "ground.down", UiMessages.text("editor.sprite_studio.ground.down"), Icon.FLIP_V, "Y", GLFW_KEY_Y, GroundSession::down, GroundSession::turnDown);
        ground(list, "ground.everywhere", UiMessages.text("editor.sprite_studio.ground.change_all"), Icon.EVERYWHERE, "A", GLFW_KEY_A, ground -> ground.reach() == Reach.EVERYWHERE,
                ground -> ground.reach(ground.reach() == Reach.HERE ? Reach.EVERYWHERE : Reach.HERE));
        ground(list, "ground.draws", UiMessages.text("editor.sprite_studio.ground.draws"), Icon.PENCIL, "D", GLFW_KEY_D, GroundSession::drawsToo, ground -> ground.drawsToo(!ground.drawsToo()));
        ground(list, "ground.passable", UiMessages.text("editor.sprite_studio.ground.passable"), Icon.JUMP, "J", GLFW_KEY_J, GroundSession::passable, ground -> ground.passable(!ground.passable()));
        ground(list, "ground.track", UiMessages.text("editor.sprite_studio.ground.track"), Icon.LOOP, "T", GLFW_KEY_T, ground -> ground.tracks() != 3, ground -> ground.tracks(ground.tracks() % 3 + 1));
        ground(list, "ground.ball", UiMessages.text("editor.sprite_studio.ground.ball"), Icon.BALL, "P", GLFW_KEY_P, ground -> hud.ground.rolling, ground -> hud.ground.rolling = !hud.ground.rolling);
        ground(list, "ground.guide", UiMessages.text("editor.sprite_studio.ground.guide"), Icon.EYE, "S", GLFW_KEY_S, ground -> hud.ground.guide, ground -> hud.ground.guide = !hud.ground.guide);

        add(list, "edit.undo", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.undo"), Icon.UNDO, "Ctrl+Z", GLFW_KEY_Z, CTRL, Glyph.WEST, true,
                () -> hud.canUndo(), NEVER, () -> hud.undo());
        add(list, "edit.redo", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.redo"), Icon.REDO, "Ctrl+Y", GLFW_KEY_Y, CTRL, null, true,
                () -> hud.canRedo(), NEVER, () -> hud.redo());
        add(list, "edit.cut", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.cut"), Icon.CUT, "Ctrl+X", GLFW_KEY_X, CTRL, null, false,
                ALWAYS, NEVER, () -> session().cut());
        add(list, "edit.copy", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.copy"), Icon.COPY, "Ctrl+C", GLFW_KEY_C, CTRL, null, false,
                ALWAYS, NEVER, () -> { session().copy(); hud.say(UiMessages.text("editor.sprite_studio.toast.copied")); });
        add(list, "edit.paste", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.paste"), Icon.PASTE, "Ctrl+V", GLFW_KEY_V, CTRL, null, false,
                () -> hud.canPaste(), NEVER, () -> hud.paste());
        add(list, "edit.all", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.select_all"), Icon.SELECT, "Ctrl+A", GLFW_KEY_A, CTRL, null, false,
                ALWAYS, NEVER, () -> session().selectAll());
        add(list, "edit.deselect", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.deselect"), Icon.SELECT, "Ctrl+D", GLFW_KEY_D, CTRL, null, false,
                () -> session().carriedArea() != null, NEVER, () -> session().deselect());
        add(list, "edit.clear", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.clear"), Icon.ERASER, "Del", GLFW_KEY_DELETE, 0, null, false,
                ALWAYS, NEVER, () -> session().erase());
        add(list, "edit.flip_h", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.flip_h"), Icon.FLIP_H, "Shift+X", GLFW_KEY_X, SHIFT, null, false,
                ALWAYS, NEVER, () -> session().flip(true));
        add(list, "edit.flip_v", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.flip_v"), Icon.FLIP_V, "Shift+Y", GLFW_KEY_Y, SHIFT, null, false,
                ALWAYS, NEVER, () -> session().flip(false));
        add(list, "edit.rotate", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.rotate"), Icon.ROTATE, "T", GLFW_KEY_T, 0, null, false,
                ALWAYS, NEVER, () -> session().rotate());

        add(list, "frame.previous", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_previous"), Icon.BACK, ",", GLFW_KEY_COMMA, 0, Glyph.LT, true,
                () -> hud.frames() > 1, NEVER, () -> hud.frame(-1));
        add(list, "frame.next", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_next"), Icon.FORWARD, ".", GLFW_KEY_PERIOD, 0, Glyph.RT, true,
                () -> hud.frames() > 1, NEVER, () -> hud.frame(1));
        add(list, "frame.add", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_add"), Icon.ADD, "N", GLFW_KEY_N, 0, null, false,
                ALWAYS, NEVER, () -> session().addFrame(false));
        add(list, "frame.duplicate", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_duplicate"), Icon.DUPLICATE, "D", GLFW_KEY_D, 0, null, false,
                ALWAYS, NEVER, () -> session().addFrame(true));
        add(list, "frame.earlier", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_earlier"), Icon.BACK, "Shift+,", GLFW_KEY_COMMA, SHIFT, null, true,
                () -> session().frame() > 0, NEVER, () -> session().moveFrame(session().frame(), session().frame() - 1));
        add(list, "frame.later", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_later"), Icon.FORWARD, "Shift+.", GLFW_KEY_PERIOD, SHIFT, null, true,
                () -> session().frame() < hud.frames() - 1, NEVER, () -> session().moveFrame(session().frame(), session().frame() + 1));
        add(list, "frame.delete", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_delete"), Icon.DELETE, "Shift+Del", GLFW_KEY_DELETE, SHIFT, null, false,
                () -> hud.frames() > 1, NEVER, () -> { if (session().deleteFrame()) hud.say(UiMessages.text("editor.sprite_studio.toast.frame_deleted")); });
        add(list, "frame.play", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.play"), Icon.PLAY, "P", GLFW_KEY_P, 0, null, false,
                ALWAYS, () -> hud.playing, () -> hud.playing = !hud.playing);
        add(list, "frame.onion", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.onion"), Icon.ONION, "S", GLFW_KEY_S, 0, null, false,
                ALWAYS, () -> session().onionBefore() || session().onionAfter(), () -> hud.onion());

        add(list, "sprite.place", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.place"), Icon.PLACE, "Ctrl+Enter", GLFW_KEY_ENTER, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.place());
        add(list, "sprite.rename", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.rename"), Icon.RENAME, "Ctrl+R", GLFW_KEY_R, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.rename());
        add(list, "sprite.size", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.size"), Icon.SIZE, "Z", GLFW_KEY_Z, 0, null, false,
                ALWAYS, NEVER, () -> hud.sizes());
        add(list, "sprite.duplicate", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.duplicate"), Icon.DUPLICATE, "Ctrl+J", GLFW_KEY_J, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.duplicate());
        add(list, "sprite.delete", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.delete"), Icon.DELETE, "Ctrl+Del", GLFW_KEY_DELETE, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.delete());
        add(list, "sprite.new", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.new"), Icon.ADD, "Ctrl+N", GLFW_KEY_N, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.open(SpriteStudioHud.Page.NEW));
        add(list, "look.restore", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.restore"), Icon.ONCE, "Shift+A", GLFW_KEY_A, SHIFT, null, false,
                () -> hud.changed(), NEVER, () -> hud.restore());
        add(list, "look.restore_all", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.restore_all"), Icon.LOOP, "Ctrl+Shift+A", GLFW_KEY_A, CTRL | SHIFT, null, false,
                () -> hud.look().changed(), NEVER, () -> hud.restoreAll());
        add(list, "sprite.looks", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.looks"), Icon.LOOK, "Ctrl+L", GLFW_KEY_L, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.open(SpriteStudioHud.Page.LOOKS));
        add(list, "sprite.import", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.import"), Icon.PICTURE, "Ctrl+O", GLFW_KEY_O, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.browse());
        add(list, "sprite.save_picture", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.save_picture"), Icon.PICTURE, "Ctrl+E", GLFW_KEY_E, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.save(SpriteStudioFiles.Kind.PICTURE));
        add(list, "sprite.save_sheet", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.save_sheet"), Icon.ANIMATE, "Ctrl+Shift+E", GLFW_KEY_E, CTRL | SHIFT, null, false,
                ALWAYS, NEVER, () -> hud.save(SpriteStudioFiles.Kind.SHEET));
        add(list, "sprite.share", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.share"), Icon.FORWARD, "Ctrl+Shift+S", GLFW_KEY_S, CTRL | SHIFT, null, false,
                ALWAYS, NEVER, () -> hud.save(SpriteStudioFiles.Kind.SPRITE));
        add(list, "sprite.save_project", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.save_project"), Icon.PASTE, "Ctrl+S", GLFW_KEY_S, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.saveProject());
        add(list, "sprite.all", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.gallery"), Icon.GALLERY, "Ctrl+G", GLFW_KEY_G, CTRL, null, false,
                ALWAYS, NEVER, () -> hud.open(SpriteStudioHud.Page.GALLERY));

        add(list, "tab.draw", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.draw"), Icon.PENCIL, "Shift+1", GLFW_KEY_1, SHIFT, null, false,
                ALWAYS, () -> hud.tab == SpriteStudioHud.Tab.DRAW, () -> hud.tab(SpriteStudioHud.Tab.DRAW));
        add(list, "tab.animate", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.animate"), Icon.ANIMATE, "Shift+2", GLFW_KEY_2, SHIFT, null, false,
                ALWAYS, () -> hud.tab == SpriteStudioHud.Tab.ANIMATE, () -> hud.tab(SpriteStudioHud.Tab.ANIMATE));
        add(list, "tab.colors", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.colors"), Icon.COLORS, "Shift+3", GLFW_KEY_3, SHIFT, null, false,
                ALWAYS, () -> hud.tab == SpriteStudioHud.Tab.COLORS, () -> hud.tab(SpriteStudioHud.Tab.COLORS));
        add(list, "tab.behaviour", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.behaviour"), Icon.BEHAVIOUR, "Shift+4", GLFW_KEY_4, SHIFT, null, false,
                ALWAYS, () -> hud.tab == SpriteStudioHud.Tab.BEHAVIOUR, () -> hud.tab(SpriteStudioHud.Tab.BEHAVIOUR));
        add(list, "ground.picture", Group.VIEW, UiMessages.text("editor.sprite_studio.ground.picture"), Icon.PENCIL, "Shift+1", GLFW_KEY_1, SHIFT, null, false,
                ALWAYS, () -> hud.ground().mode() == Mode.PICTURE, () -> hud.groundMode(Mode.PICTURE));
        add(list, "ground.shape", Group.VIEW, UiMessages.text("editor.sprite_studio.ground.shape"), Icon.SLOPE, "Shift+2", GLFW_KEY_2, SHIFT, null, false,
                ALWAYS, () -> hud.ground().mode() == Mode.SHAPE, () -> hud.groundMode(Mode.SHAPE));
        add(list, "view.in", Group.VIEW, UiMessages.text("editor.sprite_studio.command.zoom_in"), Icon.PLUS, "+", GLFW_KEY_EQUAL, 0, null, true,
                ALWAYS, NEVER, () -> hud.view.zoom(1));
        add(list, "view.out", Group.VIEW, UiMessages.text("editor.sprite_studio.command.zoom_out"), Icon.MINUS, "-", GLFW_KEY_MINUS, 0, null, true,
                ALWAYS, NEVER, () -> hud.view.zoom(-1));
        add(list, "view.fit", Group.VIEW, UiMessages.text("editor.sprite_studio.command.fit"), Icon.FIT, "Home", GLFW_KEY_HOME, 0, null, false,
                ALWAYS, NEVER, () -> hud.view.fit());
        add(list, "view.grid", Group.VIEW, UiMessages.text("editor.sprite_studio.command.grid"), Icon.GRID, "K", GLFW_KEY_K, 0, null, false,
                ALWAYS, () -> hud.view.grid, () -> hud.view.grid = !hud.view.grid);
        add(list, "view.help", Group.VIEW, UiMessages.text("editor.sprite_studio.command.help"), Icon.HELP, "?", GLFW_KEY_SLASH, SHIFT, Glyph.VIEW, false,
                ALWAYS, NEVER, () -> hud.open(SpriteStudioHud.Page.HELP));
        return List.copyOf(list);
    }

    private void tool(List<Command> list, String id, Tool tool, Icon icon, String key, int code) {
        add(list, id, Group.TOOLS, SpriteStudioText.tool(tool), icon, key, code, 0, null, false, ALWAYS, () -> canvas().tool() == tool, () -> hud.tool(tool));
    }

    private void ground(List<Command> list, String id, String label, Icon icon, String key, int code, Predicate<GroundSession> on, Consumer<GroundSession> run) {
        add(list, id, Group.GROUND, label, icon, key, code, 0, null, false, ALWAYS, () -> on.test(hud.ground()), () -> run.accept(hud.ground()));
    }

    private static void add(List<Command> list, String id, Group group, String label, Icon icon, String key, int code, int mods, Glyph pad,
                            boolean repeats, BooleanSupplier enabled, BooleanSupplier on, Runnable run) {
        list.add(new Command(id, group, label, icon, key, code, mods, pad, repeats, enabled, on, run));
    }

    private static boolean across(Mirror mirror) { return mirror == Mirror.HORIZONTAL || mirror == Mirror.BOTH; }
    private static boolean down(Mirror mirror) { return mirror == Mirror.VERTICAL || mirror == Mirror.BOTH; }
    private static Mirror mirror(boolean across, boolean down) {
        return across ? down ? Mirror.BOTH : Mirror.HORIZONTAL : down ? Mirror.VERTICAL : Mirror.NONE;
    }
}
