// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneMouse;
import java.util.Arrays;
import java.util.List;
import willitrun.api.Event;
import willitrun.api.Pad;

/**
 * Merges the keyboard, the mouse, a three-button pad and a modern pad into Doom's keys and the player's movement.
 *
 * <p>Every press is offered to Doom as a key first. Only one that no menu, map or cheat has used goes on to move the
 * player, until it is released, so the button that starts a game does not also fire the first shot.
 */
final class Controls {
    /** The game, as far as the controls need to know it. */
    interface Game {
        /** True when the key was used up. */
        boolean event(Event event);
        boolean menuOpen();
        /** In a level, not a demo or a menu. */
        boolean playing();
    }

    private static final int FORWARD = 1, BACK = 2, TURN_LEFT = 4, TURN_RIGHT = 8, LEFT = 16, RIGHT = 32, RUN = 64,
            FIRE = 128, USE = 256;
    private static final int KEYS = 349, KEY_PAUSE = 284, KEYPAD_FIRST = 320, KEYPAD_LAST = 336;
    private static final int BUTTONS = 8;
    private static final int PREVIOUS = -1, NEXT = -2;
    private static final float DEAD_ZONE = 0.18f;

    /** Keys held that move the player, and the Doom key each held one was sent as. */
    private final boolean[] moving = new boolean[KEYS];
    private final int[] sent = new int[KEYS];
    /** The key behind each held pad button when the player has mapped one to it, else 0. */
    private final int[] mapped = new int[BUTTONS];
    /** Pad buttons held that move the player, and directions sent as arrow keys. */
    private int movingButtons, sentArrows;
    private boolean startHeld, startUsed, mouseFire, rightTrigger, leftTrigger, triggerFire, triggerRun;
    private float turn, move, strafe;
    /** What was pressed since the last tic: a quick tap must not fall between two. */
    private int taps, weapon;

    void clear() {
        Arrays.fill(moving, false);
        Arrays.fill(sent, 0);
        Arrays.fill(mapped, 0);
        movingButtons = sentArrows = taps = weapon = 0;
        startHeld = startUsed = mouseFire = triggerFire = triggerRun = false;
        // A trigger already pulled has to be let go first.
        rightTrigger = leftTrigger = true;
        turn = move = strafe = 0;
    }

    /** The player has gone to another window: nothing is held any more. */
    void releaseAll(Game game) {
        for (int key = 0; key < KEYS; key++) keyUp(key, game);
        for (int i = 0; i < 4; i++) releaseArrow(1 << i, game);
        clear();
    }

    /** Every update. */
    void read(SceneContext ctx, Game game) {
        PhysicalInput input = ctx.physicalInput();
        keys(input, ctx.typedText(), game);
        for (int i = 0; i < BUTTONS; i++) button(ctx, input, i, game);
        for (PhysicalInputEvent event : input.events())
            if (event.kind() == PhysicalInputEvent.Kind.BUTTON && event.pressed()) extraButton(event.code(), game);
        mouse(ctx.mouse(), game);
        sticks(input.gamepads(), game);
    }

    // ---- Keyboard

    private void keys(PhysicalInput input, String typed, Game game) {
        int at = 0;
        for (PhysicalInputEvent event : input.events()) {
            int code = event.code();
            if (event.kind() != PhysicalInputEvent.Kind.KEY || code < 0 || code >= KEYS) continue;
            if (event.released()) {
                keyUp(code, game);
            } else {
                int character = 0;
                if (types(code) && at < typed.length()) {
                    character = typed.codePointAt(at);
                    at += Character.charCount(character);
                }
                keyDown(code, character, game);
            }
        }
        for (int code = 0; code < KEYS; code++)
            if ((moving[code] || sent[code] != 0) && !input.keyDown(code)) keyUp(code, game);
    }

    private void keyDown(int code, int character, Game game) {
        // Doom knows ASCII only, and its other key codes start above it.
        if (character > '~') character = 0;
        int key = doomKey(code, character);
        // A keyboard without Latin letters types none of Doom's, so there the key's place counts.
        if (character == 0 && types(code)) character = key;
        sent[code] = key;
        if (key != 0 && game.event(Event.down(key, character)) || game.menuOpen()) return;
        moving[code] = true;
        taps |= action(code);
        if (code >= SceneKeys.DIGIT_1 && code <= SceneKeys.DIGIT_7) weapon = code - SceneKeys.DIGIT_0;
    }

    private void keyUp(int code, Game game) {
        moving[code] = false;
        if (sent[code] != 0) game.event(Event.up(sent[code]));
        sent[code] = 0;
    }

    /** Keys go by where they are, so that WASD is under the left hand on every layout. */
    private static int action(int code) {
        return switch (code) {
            case SceneKeys.W, SceneKeys.UP -> FORWARD;
            case SceneKeys.S, SceneKeys.DOWN -> BACK;
            case SceneKeys.A -> LEFT;
            case SceneKeys.D -> RIGHT;
            case SceneKeys.LEFT -> TURN_LEFT;
            case SceneKeys.RIGHT -> TURN_RIGHT;
            case SceneKeys.LEFT_SHIFT, SceneKeys.RIGHT_SHIFT -> RUN;
            case SceneKeys.LEFT_CONTROL, SceneKeys.RIGHT_CONTROL -> FIRE;
            case SceneKeys.E, SceneKeys.SPACE -> USE;
            default -> 0;
        };
    }

    /** Cheats, save names and menu shortcuts go by the letter typed. */
    private static int doomKey(int code, int character) {
        if (code >= SceneKeys.F1 && code <= SceneKeys.F10 && code != SceneKeys.F5) {
            return Event.F1 + code - SceneKeys.F1;
        }
        return switch (code) {
            case SceneKeys.F11 -> 0x80 + 0x57;
            case SceneKeys.ENTER, SceneKeys.KP_ENTER -> Event.ENTER;
            case SceneKeys.ESCAPE -> Event.ESCAPE;
            case SceneKeys.TAB -> Event.TAB;
            case SceneKeys.BACKSPACE -> Event.BACKSPACE;
            case SceneKeys.UP -> Event.UP;
            case SceneKeys.DOWN -> Event.DOWN;
            case SceneKeys.LEFT -> Event.LEFT;
            case SceneKeys.RIGHT -> Event.RIGHT;
            case SceneKeys.LEFT_SHIFT, SceneKeys.RIGHT_SHIFT -> Event.SHIFT;
            case SceneKeys.LEFT_CONTROL, SceneKeys.RIGHT_CONTROL -> Event.CTRL;
            case SceneKeys.LEFT_ALT, SceneKeys.RIGHT_ALT -> Event.ALT;
            case KEY_PAUSE -> Event.PAUSE;
            default -> character == '+' ? Event.EQUALS : character == '_' ? Event.MINUS
                    : character != 0 ? Character.toLowerCase(character)
                    : code >= SceneKeys.SPACE && code <= '~' ? Character.toLowerCase(code) : 0;
        };
    }

    private static boolean types(int code) {
        return code >= SceneKeys.SPACE && code < SceneKeys.ESCAPE || code >= KEYPAD_FIRST && code <= KEYPAD_LAST && code != SceneKeys.KP_ENTER;
    }

    // ---- The pad's buttons as OpenGGF maps them: the same names on every pad

    private void button(SceneContext ctx, PhysicalInput input, int i, Game game) {
        int bit = 1 << i;
        boolean stick = pushed(input.gamepads(), bit);
        if (ctx.buttonPressed(bit)) {
            mapped[i] = stick || pressedOnPad(input.gamepads(), bit) ? 0 : keyBehind(ctx, input, bit);
            if (mapped[i] == 0 || !hasOwnUse(mapped[i], game)) pressed(bit, stick, game);
        } else if (game.menuOpen() && (bit & SceneButtons.DIRECTIONS) != 0 && ctx.buttonRepeated(bit)
                && (mapped[i] == 0 || doomKey(mapped[i], 0) == arrow(bit))) {
            game.event(Event.down(arrow(bit), 0));
        }
        if (ctx.buttonDown(bit)) return;
        mapped[i] = 0;
        movingButtons &= ~bit;
        if (bit != SceneButtons.START) {
            releaseArrow(bit, game);
        } else if (startHeld) {
            startHeld = false;
            if (!startUsed) game.event(Event.down(Event.ESCAPE, 0));
        }
    }

    /** The key that OpenGGF has turned into this button, or 0 when it came from a pad or a recording. */
    private static int keyBehind(SceneContext ctx, PhysicalInput input, int bit) {
        String name = switch (bit) {
            case SceneButtons.A -> ctx.buttonLabel(ButtonPrompts.Button.A, false).orElse("");
            case SceneButtons.B -> ctx.buttonLabel(ButtonPrompts.Button.B, false).orElse("");
            case SceneButtons.C -> ctx.buttonLabel(ButtonPrompts.Button.C, false).orElse("");
            case SceneButtons.START -> ctx.buttonLabel(ButtonPrompts.Button.START, false).orElse("");
            default -> null;
        };
        int other = 0;
        for (PhysicalInputEvent event : input.events()) {
            if (event.kind() != PhysicalInputEvent.Kind.KEY || !event.pressed()) continue;
            int code = event.code();
            // Directions have no label to compare. The arrow itself is certain, any other key pressed now is likely.
            if (name == null ? doomKey(code, 0) == arrow(bit) : ButtonPrompts.keyName(code).orElse("?").equals(name)) return code;
            if (name == null) other = code;
        }
        return other;
    }

    /** Whether the key does something in Doom itself, so the button it is mapped to must not act as well. */
    private static boolean hasOwnUse(int code, Game game) { return !game.playing() || action(code) != 0 || code >= SceneKeys.ESCAPE; }

    private void pressed(int bit, boolean stick, Game game) {
        if ((bit & SceneButtons.DIRECTIONS) != 0) {
            if (startHeld && !stick) {
                startUsed = true;
                if (bit == SceneButtons.LEFT) weapon = PREVIOUS;
                else if (bit == SceneButtons.RIGHT) weapon = NEXT;
                else if (bit == SceneButtons.UP) game.event(Event.down(Event.TAB, 0));
                return;
            }
            sentArrows |= bit;
            if (game.event(Event.down(arrow(bit), 0)) || stick) return;
        } else if (game.menuOpen()) {
            game.event(Event.down(bit == SceneButtons.B ? Event.BACKSPACE : Event.ENTER, 0));
            return;
        } else if (bit == SceneButtons.START) {
            // Alone it opens the menu, when let go; held, it turns the directions into other controls.
            startHeld = true;
            startUsed = false;
            return;
        } else if (anyKey(game)) {
            return;
        }
        movingButtons |= bit;
        taps |= action(bit, movingButtons);
    }

    /** On the title screen, in a demo and in the end credits every button is just a key. */
    private static boolean anyKey(Game game) { return !game.playing() && game.event(Event.down(Event.ENTER, 0)); }

    private static int action(int bit, int held) {
        boolean sidestep = (held & SceneButtons.C) != 0;
        return switch (bit) {
            case SceneButtons.UP -> FORWARD;
            case SceneButtons.DOWN -> BACK;
            case SceneButtons.LEFT -> sidestep ? LEFT : TURN_LEFT;
            case SceneButtons.RIGHT -> sidestep ? RIGHT : TURN_RIGHT;
            case SceneButtons.A -> RUN;
            case SceneButtons.B -> FIRE;
            case SceneButtons.C -> USE;
            default -> 0;
        };
    }

    private static int arrow(int bit) {
        return switch (bit) {
            case SceneButtons.UP -> Event.UP;
            case SceneButtons.DOWN -> Event.DOWN;
            case SceneButtons.LEFT -> Event.LEFT;
            default -> Event.RIGHT;
        };
    }

    private void releaseArrow(int bit, Game game) {
        if ((sentArrows & bit) == 0) return;
        sentArrows &= ~bit;
        game.event(Event.up(arrow(bit)));
    }

    private static boolean pressedOnPad(List<PhysicalGamepad> pads, int bit) {
        int button = switch (bit) {
            case SceneButtons.UP -> PhysicalGamepad.BUTTON_DPAD_UP;
            case SceneButtons.DOWN -> PhysicalGamepad.BUTTON_DPAD_DOWN;
            case SceneButtons.LEFT -> PhysicalGamepad.BUTTON_DPAD_LEFT;
            case SceneButtons.RIGHT -> PhysicalGamepad.BUTTON_DPAD_RIGHT;
            default -> -1; // which button it is differs between pads, and its key has a name to go by
        };
        for (PhysicalGamepad pad : pads) if (pad.buttonDown(button)) return true;
        return false;
    }

    /** Whether a direction comes from a left stick, which walks and sidesteps instead of turning. */
    private static boolean pushed(List<PhysicalGamepad> pads, int bit) {
        if ((bit & SceneButtons.DIRECTIONS) == 0 || pressedOnPad(pads, bit)) return false;
        int axis = (bit & (SceneButtons.LEFT | SceneButtons.RIGHT)) != 0 ? PhysicalGamepad.AXIS_LEFT_X : PhysicalGamepad.AXIS_LEFT_Y;
        int sign = (bit & (SceneButtons.RIGHT | SceneButtons.DOWN)) != 0 ? 1 : -1;
        for (PhysicalGamepad pad : pads) if (pad.axis(axis) * sign > DEAD_ZONE) return true;
        return false;
    }

    // ---- What only a modern pad or a mouse has

    private void extraButton(int button, Game game) {
        switch (button) {
            case PhysicalGamepad.BUTTON_LEFT_BUMPER, PhysicalGamepad.BUTTON_RIGHT_BUMPER -> {
                if (game.playing()) weapon = button == PhysicalGamepad.BUTTON_LEFT_BUMPER ? PREVIOUS : NEXT;
            }
            case PhysicalGamepad.BUTTON_Y, PhysicalGamepad.BUTTON_BACK -> {
                if (game.playing()) game.event(Event.down(Event.TAB, 0));
            }
            default -> { }
        }
    }

    private void mouse(SceneMouse mouse, Game game) {
        boolean menu = game.menuOpen();
        if (mouse.leftPressed()) {
            if (menu) game.event(Event.down(Event.ENTER, 0));
            else if (!anyKey(game)) {
                mouseFire = true;
                taps |= FIRE;
            }
        }
        if (!mouse.leftDown()) mouseFire = false;
        if (mouse.rightPressed() && menu) game.event(Event.down(Event.BACKSPACE, 0));
        if (mouse.wheel() == 0) return;
        if (menu) game.event(Event.down(mouse.wheel() > 0 ? Event.UP : Event.DOWN, 0));
        else if (game.playing()) weapon = mouse.wheel() > 0 ? PREVIOUS : NEXT;
    }

    private void sticks(List<PhysicalGamepad> pads, Game game) {
        turn = move = strafe = 0;
        float right = -1, left = -1;
        for (PhysicalGamepad pad : pads) {
            turn = further(turn, pad.axis(PhysicalGamepad.AXIS_RIGHT_X));
            move = further(move, -pad.axis(PhysicalGamepad.AXIS_LEFT_Y));
            strafe = further(strafe, pad.axis(PhysicalGamepad.AXIS_LEFT_X));
            right = Math.max(right, pad.axis(PhysicalGamepad.AXIS_RIGHT_TRIGGER));
            left = Math.max(left, pad.axis(PhysicalGamepad.AXIS_LEFT_TRIGGER));
        }
        boolean fire = right > 0, run = left > 0;
        if (fire && !rightTrigger && !game.menuOpen() && !anyKey(game)) {
            triggerFire = true;
            taps |= FIRE;
        }
        if (run && !leftTrigger && !game.menuOpen()) triggerRun = true;
        triggerFire &= fire;
        triggerRun &= run;
        rightTrigger = fire;
        leftTrigger = run;
    }

    private static float further(float now, float stick) {
        float size = Math.min(1, (Math.abs(stick) - DEAD_ZONE) / (1 - DEAD_ZONE));
        return size > Math.abs(now) ? Math.copySign(size, stick) : now;
    }

    // ---- To the game

    /** Before every tic: what is held now or was tapped since the last one. */
    void fill(Pad pad) {
        int now = taps;
        for (int code = 0; code < KEYS; code++) if (moving[code]) now |= action(code);
        for (int i = 0; i < BUTTONS; i++) if ((movingButtons & 1 << i) != 0) now |= action(1 << i, movingButtons);
        pad.forward = (now & FORWARD) != 0;
        pad.back = (now & BACK) != 0;
        pad.turnLeft = (now & TURN_LEFT) != 0;
        pad.turnRight = (now & TURN_RIGHT) != 0;
        pad.strafeLeft = (now & LEFT) != 0;
        pad.strafeRight = (now & RIGHT) != 0;
        pad.run = (now & RUN) != 0 || triggerRun;
        pad.fire = (now & FIRE) != 0 || mouseFire || triggerFire;
        pad.use = (now & USE) != 0;
        pad.turn = turn;
        pad.move = move;
        pad.strafe = strafe;
        pad.weapon = weapon;
        taps = weapon = 0;
    }
}
