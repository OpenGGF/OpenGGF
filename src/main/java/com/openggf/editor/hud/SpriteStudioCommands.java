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
import com.openggf.editor.sprite.SpriteStudioLook;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Mirror;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.PlatformRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static com.openggf.platform.Keys.*;

/**
 * Everything the studio can do with one press, written once: the shortcut that runs a command is the
 * one its tooltip, the menu and the cheat sheet show.
 */
public final class SpriteStudioCommands {
    public enum Group { TOOLS, PICTURE, FRAMES, SPRITE, VIEW }
    /** The jobs a creator moves between. */
    public enum Tab { DRAW, ANIMATE, COLORS, BEHAVIOUR }
    /** What a front end may have beyond drawing sprites. */
    public enum Extra { LOOKS, IMPORT, SAVE_PICTURE, SAVE_SHEET, SHARE, SAVE_PROJECT }
    public static final int CTRL = 1, SHIFT = 2;

    /** What a front end does for the commands that are more than one edit in the session. */
    public interface Front {
        SpriteStudioSession session();
        SpriteStudioView view();
        Tab tab();
        void tab(Tab next);
        boolean playing();
        void playing(boolean value);
        /** Says something for a moment. */
        void say(String text);
        void tool(Tool tool);
        void chooseColor(int index);
        void showFrame(int frame);
        void paste();
        void place();
        void rename();
        void sizes();
        void duplicate();
        void delete();
        void newSprite();
        void gallery();
        void help();

        /** The look that is open, or null for the project's own sprites. */
        default SpriteStudioLook look() { return null; }
        /** The ground that is being painted, or null while sprites are. */
        default GroundSession ground() { return null; }
        default void groundMode(Mode mode) { ground().mode(mode); }
        /** Pastes onto the ground, which is far larger than what is in sight. */
        default void pasteOnGround() { ground().paste(view().middleX(), view().middleY()); }
        /** What a key types without Shift in the keyboard layout in use, or null when that is not known. */
        default String keyName(int key) {
            var window = PlatformRuntime.window();
            return window == null || !window.namesKeys() ? null : window.keyName(key);
        }
        default boolean canUndo() { return session().canUndo(); }
        default boolean canRedo() { return session().canRedo(); }
        default void undo() { session().undo(); }
        default void redo() { session().redo(); }
        /** Whether this front end has a screen for it; the commands of the others are not {@link #offered}. */
        default boolean has(Extra extra) { return false; }
        default void run(Extra extra) { throw new UnsupportedOperationException(extra.name()); }
    }

    /**
     * {@code code} is a GLFW key, or 0 for none, with {@link #CTRL} and {@link #SHIFT} in {@code mods};
     * {@code pad} is the control that does the same while drawing with a gamepad, or null.
     */
    public record Command(String id, Group group, String label, Icon icon, String key, int code, int mods, Glyph pad,
                   boolean repeats, BooleanSupplier enabled, BooleanSupplier on, Runnable run) {
        public boolean pressed(InputHandler input) {
            if (code == 0) return false;
            int held = (input.isControlDown() || input.isSuperDown() ? CTRL : 0) | (input.isShiftDown() ? SHIFT : 0);
            // Ctrl+Shift+Z is the other usual way to redo, and works in the level too.
            if (id.equals("edit.redo") && held == (CTRL | SHIFT) && !input.isAltDown() && MenuInput.textKeyRepeated(input, GLFW_KEY_Z)) return true;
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
            "tool.select", "edit.cut", "edit.copy", "edit.paste", "edit.clear", "edit.deselect", "option.brush_less", "option.brush_more", "option.filled", "color.previous", "color.next", "ground.guide");
    private static final Set<String> ONLY_SHAPES = Set.of("ground.line", "ground.follow", "ground.remove", "ground.across", "ground.down", "ground.draws", "ground.passable", "ground.ball");

    private static final Map<String, Extra> EXTRAS = Map.of("sprite.looks", Extra.LOOKS, "sprite.import", Extra.IMPORT, "sprite.save_picture", Extra.SAVE_PICTURE,
            "sprite.save_sheet", Extra.SAVE_SHEET, "sprite.share", Extra.SHARE, "sprite.save_project", Extra.SAVE_PROJECT);

    private static final BooleanSupplier ALWAYS = () -> true, NEVER = () -> false;
    private final Front front;
    private List<Command> commands = List.of();
    private long language = -1, layout;
    private final SpriteStudioKeys keys;

    public SpriteStudioCommands(Front front) { this.front = front; keys = new SpriteStudioKeys(front::keyName); }

    /** The key that has the letter of a US key on it. */
    public int key(int code) { keys.revision(); return keys.code(code); }

    /** The commands for what is open now, and for what the front end has. */
    public List<Command> all() { return every().stream().filter(command -> offered(command.id())).toList(); }

    private List<Command> every() {
        long keyboard = keys.revision();
        if (language != UiMessages.revision() || layout != keyboard) { language = UiMessages.revision(); layout = keyboard; commands = build(); }
        return commands;
    }

    public boolean offered(String id) {
        var ground = front.ground();
        if (EXTRAS.containsKey(id) && !front.has(EXTRAS.get(id))) return false;
        if (ground == null && front.look() == null && ONLY_LOOKS.contains(id)) {
            return session() != null && session().creation() != null && session().creation().usesGameArt();
        }
        if (ground == null) return !id.startsWith("ground.") && !(front.look() == null ? ONLY_LOOKS : ONLY_SPRITES).contains(id);
        if (FOR_GROUND.contains(id)) return true;
        boolean shape = ground.mode() == Mode.SHAPE;
        if (id.equals("ground.track")) return shape && ground.twoTracks();
        if (id.equals("ground.shape")) return ground.shaped();
        return shape ? ONLY_SHAPES.contains(id) : ONLY_GROUND_PICTURE.contains(id);
    }

    public Command find(String id) {
        for (Command command : every()) if (command.id().equals(id)) return command;
        throw new IllegalArgumentException("Unknown studio command: " + id);
    }

    public static String name(Group group) {
        return switch (group) {
            case TOOLS -> UiMessages.text("editor.sprite_studio.group.tools");
            case PICTURE -> UiMessages.text("editor.sprite_studio.group.picture");
            case FRAMES -> UiMessages.text("editor.sprite_studio.group.frames");
            case SPRITE -> UiMessages.text("editor.sprite_studio.group.sprite");
            case VIEW -> UiMessages.text("editor.sprite_studio.group.view");
        };
    }

    /** Whether a command changes the picture, which the Behaviour tab does not show. Nothing may change out of sight. */
    public boolean outOfSight(Command command) { return outOfSight(command.id(), command.group()); }

    private boolean outOfSight(String id, Group group) {
        return front.ground() == null && front.tab() == Tab.BEHAVIOUR && switch (group) {
            case TOOLS, FRAMES -> true;
            case PICTURE -> !id.equals("edit.undo") && !id.equals("edit.redo");
            case VIEW -> id.startsWith("view.") && !id.equals("view.help");
            case SPRITE -> false;
        };
    }

    private SpriteStudioSession session() { return front.session(); }
    /** What the tools draw on: the open sprite, or the ground. */
    private SpriteStudioCanvas canvas() { return front.ground() != null ? front.ground() : session(); }
    private int frames() { return session().creation().frames().size(); }
    private void frame(int step) { front.showFrame(Math.floorMod(session().frame() + step, frames())); }

    /** The next colour, or the next ready piece while the ground gets its shape. */
    private void color(int step) {
        var ground = front.ground();
        if (ground == null) front.chooseColor(Math.floorMod(session().color() + step, CreationPalette.SIZE));
        else if (ground.mode() == Mode.SHAPE) ground.stepPiece(step);
        else ground.stepColor(step);
    }

    private void onion() {
        boolean on = !(session().onionBefore() || session().onionAfter());
        session().onion(on, on);
    }

    private boolean changed(boolean all) {
        if (front.look() == null) return session() != null && session().changedPose(all);
        return all ? front.look().changed() : front.look().changed(session().creation(), session().frame());
    }

    private void restore(boolean all) {
        if (front.look() == null) session().replace(session().restoredPoses(all));
        else session().change(all ? front.look().restored(session().library())
                : front.look().restored(session().library(), session().creation().id(), session().frame()));
        front.say(UiMessages.text("editor.sprite_studio.toast.restored"));
    }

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
                ALWAYS, NEVER, () -> color(-1));
        add(list, "color.next", Group.TOOLS, UiMessages.text("editor.sprite_studio.command.color_next"), Icon.COLORS, "W", GLFW_KEY_W, 0, Glyph.RB, true,
                ALWAYS, NEVER, () -> color(1));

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
        ground(list, "ground.ball", UiMessages.text("editor.sprite_studio.ground.ball"), Icon.BALL, "P", GLFW_KEY_P, GroundSession::ball, ground -> ground.ball(!ground.ball()));
        ground(list, "ground.guide", UiMessages.text("editor.sprite_studio.ground.guide"), Icon.EYE, "S", GLFW_KEY_S, GroundSession::guide, ground -> ground.guide(!ground.guide()));

        add(list, "edit.undo", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.undo"), Icon.UNDO, "Ctrl+Z", GLFW_KEY_Z, CTRL, Glyph.WEST, true,
                front::canUndo, NEVER, front::undo);
        add(list, "edit.redo", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.redo"), Icon.REDO, "Ctrl+Y", GLFW_KEY_Y, CTRL, null, true,
                front::canRedo, NEVER, front::redo);
        add(list, "edit.cut", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.cut"), Icon.CUT, "Ctrl+X", GLFW_KEY_X, CTRL, null, false,
                ALWAYS, NEVER, () -> canvas().cut());
        add(list, "edit.copy", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.copy"), Icon.COPY, "Ctrl+C", GLFW_KEY_C, CTRL, null, false,
                ALWAYS, NEVER, () -> { if (canvas().copy()) front.say(UiMessages.text("editor.sprite_studio.toast.copied")); });
        add(list, "edit.paste", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.paste"), Icon.PASTE, "Ctrl+V", GLFW_KEY_V, CTRL, null, false,
                ALWAYS, NEVER, () -> { if (front.ground() != null) front.pasteOnGround(); else front.paste(); });
        add(list, "edit.all", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.select_all"), Icon.SELECT, "Ctrl+A", GLFW_KEY_A, CTRL, null, false,
                ALWAYS, NEVER, () -> session().selectAll());
        add(list, "edit.deselect", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.deselect"), Icon.SELECT, "Ctrl+D", GLFW_KEY_D, CTRL, null, false,
                () -> canvas().carriedArea() != null, NEVER, () -> canvas().deselect());
        add(list, "edit.clear", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.clear"), Icon.ERASER, "Del", GLFW_KEY_DELETE, 0, null, false,
                ALWAYS, NEVER, () -> canvas().erase());
        add(list, "edit.flip_h", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.flip_h"), Icon.FLIP_H, "Shift+X", GLFW_KEY_X, SHIFT, null, false,
                ALWAYS, NEVER, () -> session().flip(true));
        add(list, "edit.flip_v", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.flip_v"), Icon.FLIP_V, "Shift+Y", GLFW_KEY_Y, SHIFT, null, false,
                ALWAYS, NEVER, () -> session().flip(false));
        add(list, "edit.rotate", Group.PICTURE, UiMessages.text("editor.sprite_studio.command.rotate"), Icon.ROTATE, "T", GLFW_KEY_T, 0, null, false,
                ALWAYS, NEVER, () -> session().rotate());

        add(list, "frame.previous", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_previous"), Icon.BACK, ",", GLFW_KEY_COMMA, 0, Glyph.LT, true,
                () -> frames() > 1, NEVER, () -> frame(-1));
        add(list, "frame.next", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_next"), Icon.FORWARD, ".", GLFW_KEY_PERIOD, 0, Glyph.RT, true,
                () -> frames() > 1, NEVER, () -> frame(1));
        add(list, "frame.add", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_add"), Icon.ADD, "N", GLFW_KEY_N, 0, null, false,
                ALWAYS, NEVER, () -> session().addFrame(false));
        add(list, "frame.duplicate", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_duplicate"), Icon.DUPLICATE, "D", GLFW_KEY_D, 0, null, false,
                ALWAYS, NEVER, () -> session().addFrame(true));
        add(list, "frame.earlier", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_earlier"), Icon.BACK, "Shift+,", GLFW_KEY_COMMA, SHIFT, null, true,
                () -> session().frame() > 0, NEVER, () -> session().moveFrame(session().frame(), session().frame() - 1));
        add(list, "frame.later", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_later"), Icon.FORWARD, "Shift+.", GLFW_KEY_PERIOD, SHIFT, null, true,
                () -> session().frame() < frames() - 1, NEVER, () -> session().moveFrame(session().frame(), session().frame() + 1));
        add(list, "frame.delete", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.frame_delete"), Icon.DELETE, "Shift+Del", GLFW_KEY_DELETE, SHIFT, null, false,
                () -> frames() > 1, NEVER, () -> { if (session().deleteFrame()) front.say(UiMessages.text("editor.sprite_studio.toast.frame_deleted")); });
        add(list, "frame.play", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.play"), Icon.PLAY, "P", GLFW_KEY_P, 0, null, false,
                ALWAYS, front::playing, () -> front.playing(!front.playing()));
        add(list, "frame.onion", Group.FRAMES, UiMessages.text("editor.sprite_studio.command.onion"), Icon.ONION, "S", GLFW_KEY_S, 0, null, false,
                ALWAYS, () -> session().onionBefore() || session().onionAfter(), this::onion);

        add(list, "sprite.place", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.place"), Icon.PLACE, "Ctrl+Enter", GLFW_KEY_ENTER, CTRL, null, false,
                ALWAYS, NEVER, front::place);
        add(list, "sprite.rename", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.rename"), Icon.RENAME, "Ctrl+R", GLFW_KEY_R, CTRL, null, false,
                ALWAYS, NEVER, front::rename);
        add(list, "sprite.size", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.size"), Icon.SIZE, "Z", GLFW_KEY_Z, 0, null, false,
                ALWAYS, NEVER, front::sizes);
        add(list, "sprite.duplicate", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.duplicate"), Icon.DUPLICATE, "Ctrl+J", GLFW_KEY_J, CTRL, null, false,
                ALWAYS, NEVER, front::duplicate);
        add(list, "sprite.delete", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.delete"), Icon.DELETE, "Ctrl+Del", GLFW_KEY_DELETE, CTRL, null, false,
                ALWAYS, NEVER, front::delete);
        add(list, "sprite.new", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.new"), Icon.ADD, "Ctrl+N", GLFW_KEY_N, CTRL, null, false,
                ALWAYS, NEVER, front::newSprite);
        add(list, "look.restore", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.restore"), Icon.ONCE, "Shift+A", GLFW_KEY_A, SHIFT, null, false,
                () -> changed(false), NEVER, () -> restore(false));
        add(list, "look.restore_all", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.restore_all"), Icon.LOOP, "Ctrl+Shift+A", GLFW_KEY_A, CTRL | SHIFT, null, false,
                () -> changed(true), NEVER, () -> restore(true));
        extra(list, "sprite.looks", UiMessages.text("editor.sprite_studio.command.looks"), Icon.LOOK, "Ctrl+L", GLFW_KEY_L, CTRL);
        extra(list, "sprite.import", UiMessages.text("editor.sprite_studio.command.import"), Icon.PICTURE, "Ctrl+O", GLFW_KEY_O, CTRL);
        extra(list, "sprite.save_picture", UiMessages.text("editor.sprite_studio.command.save_picture"), Icon.PICTURE, "Ctrl+E", GLFW_KEY_E, CTRL);
        extra(list, "sprite.save_sheet", UiMessages.text("editor.sprite_studio.command.save_sheet"), Icon.ANIMATE, "Ctrl+Shift+E", GLFW_KEY_E, CTRL | SHIFT);
        extra(list, "sprite.share", UiMessages.text("editor.sprite_studio.command.share"), Icon.FORWARD, "Ctrl+Shift+S", GLFW_KEY_S, CTRL | SHIFT);
        extra(list, "sprite.save_project", UiMessages.text("editor.sprite_studio.command.save_project"), Icon.PASTE, "Ctrl+S", GLFW_KEY_S, CTRL);
        add(list, "sprite.all", Group.SPRITE, UiMessages.text("editor.sprite_studio.command.gallery"), Icon.GALLERY, "Ctrl+G", GLFW_KEY_G, CTRL, null, false,
                ALWAYS, NEVER, front::gallery);

        add(list, "tab.draw", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.draw"), Icon.PENCIL, "Shift+1", GLFW_KEY_1, SHIFT, null, false,
                ALWAYS, () -> front.tab() == Tab.DRAW, () -> front.tab(Tab.DRAW));
        add(list, "tab.animate", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.animate"), Icon.ANIMATE, "Shift+2", GLFW_KEY_2, SHIFT, null, false,
                ALWAYS, () -> front.tab() == Tab.ANIMATE, () -> front.tab(Tab.ANIMATE));
        add(list, "tab.colors", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.colors"), Icon.COLORS, "Shift+3", GLFW_KEY_3, SHIFT, null, false,
                ALWAYS, () -> front.tab() == Tab.COLORS, () -> front.tab(Tab.COLORS));
        add(list, "tab.behaviour", Group.VIEW, UiMessages.text("editor.sprite_studio.tab.behaviour"), Icon.BEHAVIOUR, "Shift+4", GLFW_KEY_4, SHIFT, null, false,
                ALWAYS, () -> front.tab() == Tab.BEHAVIOUR, () -> front.tab(Tab.BEHAVIOUR));
        add(list, "ground.picture", Group.VIEW, UiMessages.text("editor.sprite_studio.ground.picture"), Icon.PENCIL, "Shift+1", GLFW_KEY_1, SHIFT, null, false,
                ALWAYS, () -> front.ground().mode() == Mode.PICTURE, () -> front.groundMode(Mode.PICTURE));
        add(list, "ground.shape", Group.VIEW, UiMessages.text("editor.sprite_studio.ground.shape"), Icon.SLOPE, "Shift+2", GLFW_KEY_2, SHIFT, null, false,
                ALWAYS, () -> front.ground().mode() == Mode.SHAPE, () -> front.groundMode(Mode.SHAPE));
        add(list, "view.in", Group.VIEW, UiMessages.text("editor.sprite_studio.command.zoom_in"), Icon.PLUS, "+", GLFW_KEY_EQUAL, 0, null, true,
                ALWAYS, NEVER, () -> front.view().zoom(1));
        add(list, "view.out", Group.VIEW, UiMessages.text("editor.sprite_studio.command.zoom_out"), Icon.MINUS, "-", GLFW_KEY_MINUS, 0, null, true,
                ALWAYS, NEVER, () -> front.view().zoom(-1));
        add(list, "view.fit", Group.VIEW, UiMessages.text("editor.sprite_studio.command.fit"), Icon.FIT, "Home", GLFW_KEY_HOME, 0, null, false,
                ALWAYS, NEVER, () -> front.view().fit());
        add(list, "view.grid", Group.VIEW, UiMessages.text("editor.sprite_studio.command.grid"), Icon.GRID, "K", GLFW_KEY_K, 0, null, false,
                ALWAYS, () -> front.view().grid, () -> front.view().grid = !front.view().grid);
        add(list, "view.help", Group.VIEW, UiMessages.text("editor.sprite_studio.command.help"), Icon.HELP, "?", GLFW_KEY_SLASH, SHIFT, Glyph.VIEW, false,
                ALWAYS, NEVER, front::help);
        return List.copyOf(list);
    }

    private void tool(List<Command> list, String id, Tool tool, Icon icon, String key, int code) {
        add(list, id, Group.TOOLS, SpriteStudioText.tool(tool), icon, key, code, 0, null, false, ALWAYS, () -> canvas().tool() == tool, () -> front.tool(tool));
    }

    private void extra(List<Command> list, String id, String label, Icon icon, String key, int code, int mods) {
        add(list, id, Group.SPRITE, label, icon, key, code, mods, null, false, ALWAYS, NEVER, () -> front.run(EXTRAS.get(id)));
    }

    private void ground(List<Command> list, String id, String label, Icon icon, String key, int code, Predicate<GroundSession> on, Consumer<GroundSession> run) {
        add(list, id, Group.TOOLS, label, icon, key, code, 0, null, false, ALWAYS, () -> on.test(front.ground()), () -> run.accept(front.ground()));
    }

    private void add(List<Command> list, String id, Group group, String label, Icon icon, String key, int code, int mods, Glyph pad,
                            boolean repeats, BooleanSupplier enabled, BooleanSupplier on, Runnable run) {
        list.add(new Command(id, group, label, icon, keys.shown(code, key), keys.code(code), mods, pad, repeats, () -> !outOfSight(id, group) && enabled.getAsBoolean(), on, run));
    }

    private static boolean across(Mirror mirror) { return mirror == Mirror.HORIZONTAL || mirror == Mirror.BOTH; }
    private static boolean down(Mirror mirror) { return mirror == Mirror.VERTICAL || mirror == Mirror.BOTH; }
    private static Mirror mirror(boolean across, boolean down) {
        return across ? down ? Mirror.BOTH : Mirror.HORIZONTAL : down ? Mirror.VERTICAL : Mirror.NONE;
    }
}
