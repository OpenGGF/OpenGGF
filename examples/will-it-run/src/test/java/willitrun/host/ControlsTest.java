// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.control.ButtonPrompts.Button;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.control.PhysicalInputEvent.Kind;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneMouse;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import willitrun.api.Event;
import willitrun.api.Pad;

class ControlsTest implements Controls.Game {
    private final Controls controls = new Controls();
    private final Pad pad = new Pad();
    /** Keys Doom was told of: "+key" and "-key". */
    private final List<String> told = new ArrayList<>();
    private boolean menu, title;
    private int letter;

    @Override public boolean event(Event event) {
        letter = event.character();
        told.add((event.type() == Event.KEY_DOWN ? "+" : "-") + event.key());
        return event.type() == Event.KEY_DOWN && (menu || title);
    }
    @Override public boolean menuOpen() { return menu; }
    @Override public boolean playing() { return !menu && !title; }

    // ---- A player's devices, as a scene sees them

    private final Map<Button, String> bindings = new EnumMap<>(Map.of(Button.A, "Space", Button.START, "Enter"));
    private final List<Integer> keysDown = new ArrayList<>();
    private final List<PhysicalInputEvent> events = new ArrayList<>();
    private final float[] axes = {0, 0, 0, 0, -1, -1};
    private final boolean[] physical = new boolean[15];
    private int buttons, before;
    private String typed = "";
    private long sequence;

    private void key(int code, boolean down) {
        if (down) keysDown.add(code);
        else keysDown.remove((Integer) code);
        events.add(new PhysicalInputEvent(++sequence, 0, Kind.KEY, PhysicalInputEvent.KEYBOARD_DEVICE, code, down ? 1 : 0));
    }

    private void extra(int button) {
        events.add(new PhysicalInputEvent(++sequence, 0, Kind.BUTTON, 0, button, 1));
    }

    /** One update. */
    private void update() {
        PhysicalInput input = new PhysicalInput(0, keysDown, List.of(new PhysicalGamepad(0, "Pad", physical, axes)), events, 0);
        int held = buttons, pressed = held & ~before;
        InvocationHandler scene = (proxy, method, arguments) -> switch (method.getName()) {
            case "physicalInput" -> input;
            case "typedText" -> typed;
            case "mouse" -> SceneMouse.none();
            case "buttonDown" -> (held & (int) arguments[0]) != 0;
            case "buttonPressed", "buttonRepeated" -> (pressed & (int) arguments[0]) != 0;
            case "buttonLabel" -> Optional.ofNullable(bindings.get((Button) arguments[0]));
            default -> throw new AssertionError(method.getName());
        };
        controls.read((SceneContext) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {SceneContext.class}, scene), this);
        before = buttons;
        events.clear();
        typed = "";
    }

    private void tic() {
        update();
        controls.fill(pad);
    }

    @Test
    void functionKeysReachTheMenuWithDoomCodes() {
        for (int key : List.of(SceneKeys.F2, SceneKeys.F6, SceneKeys.F9, SceneKeys.F11)) {
            told.clear();
            key(key, true);
            tic();
            key(key, false);
            tic();
            int code = key == SceneKeys.F11 ? 0xd7 : Event.F1 + key - SceneKeys.F1;
            assertEquals(List.of("+" + code, "-" + code), told);
        }
    }

    @Test
    void theKeyboardWalksTurnsAndShoots() {
        for (int key : new int[] {SceneKeys.W, SceneKeys.A, SceneKeys.RIGHT, SceneKeys.LEFT_SHIFT, SceneKeys.RIGHT_CONTROL, SceneKeys.E})
            key(key, true);
        buttons = SceneButtons.RIGHT;
        tic();
        assertTrue(pad.forward && pad.strafeLeft && pad.turnRight && pad.run && pad.fire && pad.use);
        assertFalse(pad.back || pad.strafeRight || pad.turnLeft);
        key(SceneKeys.W, false);
        key(SceneKeys.DIGIT_3, true);
        tic();
        assertFalse(pad.forward);
        assertEquals(3, pad.weapon);
        tic();
        assertEquals(0, pad.weapon, "one press, one change");
    }

    @Test
    void aQuickTapBetweenTicsStillCounts() {
        key(SceneKeys.SPACE, true);
        key(SceneKeys.SPACE, false);
        update();
        tic();
        assertTrue(pad.use);
        tic();
        assertFalse(pad.use);
    }

    @Test
    void aKeyMappedToAPadButtonActsOnce() {
        // Space is the pad's A, which runs; in Doom it opens doors.
        key(SceneKeys.SPACE, true);
        buttons = SceneButtons.A;
        tic();
        assertTrue(pad.use);
        assertFalse(pad.run);
        // The player walks with WASD in Sonic: A sidesteps here and must not turn as well.
        key(SceneKeys.A, true);
        buttons |= SceneButtons.LEFT;
        tic();
        assertTrue(pad.strafeLeft);
        assertFalse(pad.turnLeft);
        // Enter is Start, and only a key here: no menu.
        told.clear();
        key(SceneKeys.ENTER, true);
        buttons |= SceneButtons.START;
        tic();
        key(SceneKeys.ENTER, false);
        buttons &= ~SceneButtons.START;
        tic();
        assertEquals(List.of("+" + Event.ENTER, "-" + Event.ENTER), told);
    }

    @Test
    void aKeyThatDoomDoesNotUseWorksAsItsPadButton() {
        bindings.put(Button.B, "K");
        key(SceneKeys.K, true);
        buttons = SceneButtons.B;
        tic();
        assertTrue(pad.fire);
        key(SceneKeys.K, false);
        buttons = 0;
        tic();
        assertFalse(pad.fire);
    }

    @Test
    void threeButtonsAreEnough() {
        buttons = SceneButtons.UP | SceneButtons.LEFT | SceneButtons.B | SceneButtons.A;
        tic();
        assertTrue(pad.forward && pad.turnLeft && pad.fire && pad.run);
        buttons |= SceneButtons.C;
        tic();
        assertTrue(pad.use && pad.strafeLeft && !pad.turnLeft, "C held turns turning into sidestepping");
        buttons = SceneButtons.START;
        tic();
        told.clear();
        buttons |= SceneButtons.RIGHT;
        tic();
        assertEquals(-2, pad.weapon);
        assertFalse(pad.turnRight);
        buttons = SceneButtons.START | SceneButtons.UP;
        tic();
        buttons = 0;
        tic();
        assertEquals(List.of("+" + Event.TAB), told, "Start with a direction does not open the menu");
        buttons = SceneButtons.START;
        tic();
        buttons = 0;
        tic();
        assertEquals("+" + Event.ESCAPE, told.getLast(), "Start alone does");
    }

    @Test
    void aModernPadUsesItsSticksAndTriggers() {
        controls.clear();
        tic(); // triggers seen at rest
        axes[PhysicalGamepad.AXIS_LEFT_X] = 1;
        axes[PhysicalGamepad.AXIS_LEFT_Y] = -1;
        axes[PhysicalGamepad.AXIS_RIGHT_X] = -0.1f;
        axes[PhysicalGamepad.AXIS_RIGHT_TRIGGER] = 1;
        buttons = SceneButtons.UP | SceneButtons.RIGHT; // OpenGGF makes the left stick a D-pad too
        extra(PhysicalGamepad.BUTTON_RIGHT_BUMPER);
        tic();
        assertEquals(1, pad.strafe);
        assertEquals(1, pad.move);
        assertEquals(0, pad.turn, "inside the dead zone");
        assertTrue(pad.fire);
        assertEquals(-2, pad.weapon);
        assertFalse(pad.turnRight || pad.forward, "the stick acts once");
        // The real D-pad still turns.
        axes[PhysicalGamepad.AXIS_LEFT_X] = axes[PhysicalGamepad.AXIS_LEFT_Y] = 0;
        buttons = 0;
        tic();
        physical[PhysicalGamepad.BUTTON_DPAD_RIGHT] = true;
        buttons = SceneButtons.RIGHT;
        tic();
        assertTrue(pad.turnRight);
    }

    @Test
    void whatAMenuUsesDoesNotReachThePlayer() {
        menu = true;
        buttons = SceneButtons.B | SceneButtons.UP;
        physical[PhysicalGamepad.BUTTON_DPAD_UP] = true;
        key(SceneKeys.E, true);
        typed = "e";
        axes[PhysicalGamepad.AXIS_RIGHT_TRIGGER] = 1;
        tic();
        assertEquals(List.of("+101", "+" + Event.UP, "+" + Event.BACKSPACE), told);
        // The menu closes with everything still held.
        menu = false;
        tic();
        assertFalse(pad.fire || pad.forward || pad.use);
        buttons = 0;
        axes[PhysicalGamepad.AXIS_RIGHT_TRIGGER] = -1;
        tic();
        buttons = SceneButtons.B;
        tic();
        assertTrue(pad.fire);
    }

    @Test
    void anyButtonLeavesTheTitleScreen() {
        title = true;
        buttons = SceneButtons.C;
        tic();
        assertEquals(List.of("+" + Event.ENTER), told);
        assertFalse(pad.use);
    }

    @Test
    void lettersFollowTheLayoutAndHeldKeysDoNotRepeat() {
        key(SceneKeys.Q, true); // A on a French keyboard
        typed = "a";
        update();
        typed = "aaa";
        update();
        key(SceneKeys.SEMICOLON, true);
        typed = "é";
        update();
        assertEquals(List.of("+97", "+59"), told);
    }

    @Test
    void aKeyboardWithoutLatinLettersStillTypesCheats() {
        key(SceneKeys.I, true);
        typed = "ш";
        update();
        assertEquals('i', letter, "by the key's place");
        key(SceneKeys.LEFT_SHIFT, true);
        update();
        assertEquals(0, letter);
    }

    @Test
    void losingTheWindowLetsGoOfEverything() {
        key(SceneKeys.W, true);
        key(SceneKeys.LEFT, true);
        buttons = SceneButtons.B;
        tic();
        assertTrue(pad.forward && pad.turnLeft && pad.fire);
        controls.releaseAll(this);
        controls.fill(pad);
        assertFalse(pad.forward || pad.turnLeft || pad.fire);
        assertTrue(told.contains("-" + Event.LEFT), "the map stops scrolling");
        tic();
        assertFalse(pad.forward || pad.fire, "until they are pressed again");
    }
}
