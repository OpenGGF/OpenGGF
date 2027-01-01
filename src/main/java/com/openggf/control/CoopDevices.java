package com.openggf.control;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Edge detector for the local lobby and its pause sheet. Never polls hardware a second time. */
public final class CoopDevices {
    public static final int KEYS_ONE = -101, KEYS_TWO = -102;
    public static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8, ACCEPT = 16, BACK = 32, START = 64;
    private Map<Integer, Integer> previous;
    private final Map<Integer, Integer> gameplayButtons = new LinkedHashMap<>();

    /** Physical controls that also have a meaning in the pause menu. */
    void blockHeldButtons(Map<Integer, Integer> blocked) {
        blocked.putAll(gameplayButtons);
    }

    private ControllerPromptStyle style;
    private String key = "Enter";
    private InputBindings bindings;

    private static String name(int code) { return ButtonPrompts.keyName(code).orElse("-"); }

    public String action(int device) {
        return name(device == KEYS_ONE ? bindings.p1A() : bindings.p2A());
    }

    public String start(int device) {
        return device >= 0 ? style == null ? "Start" : style.start()
                : name(device == KEYS_ONE ? bindings.p1Start() : bindings.p2Start());
    }

    public String directions(int device) {
        if (bindings == null) return "";
        if (device == KEYS_ONE && bindings.p1Up() == GLFW_KEY_UP && bindings.p1Left() == GLFW_KEY_LEFT
                && bindings.p1Down() == GLFW_KEY_DOWN && bindings.p1Right() == GLFW_KEY_RIGHT)
            return com.openggf.i18n.UiMessages.text("coop.arrows");
        return device == KEYS_ONE
                ? name(bindings.p1Up()) + " " + name(bindings.p1Left()) + " " + name(bindings.p1Down()) + " " + name(bindings.p1Right())
                : name(bindings.p2Up()) + " " + name(bindings.p2Left()) + " " + name(bindings.p2Down()) + " " + name(bindings.p2Right());
    }

    public boolean sampled() { return bindings != null; }


    public ControllerPromptStyle style() { return style; }
    public String confirm() { return style == null ? key : style.confirm(); }
    public String back() { return style == null ? key.equals("Enter") ? "Esc" : "Delete" : style.back(); }

    public Map<Integer, Integer> sample(InputHandler input) {
        var now = new LinkedHashMap<Integer, Integer>();
        var edges = new LinkedHashMap<Integer, Integer>();
        gameplayButtons.clear();
        bindings = input.currentBindings();
        for (var pad : input.coopDevices()) {
            if (!pad.connected() || pad.joystickId() < 0 || !bindings.controllerEnabled()) continue;
            var state = GamepadInputManager.mapDevice(pad, bindings.controllerDeadzone(), PlayerInputState.neutral());
            // D-pad, A and B (native B and C), Start.
            gameplayButtons.put(pad.joystickId(), com.openggf.game.coop.CoopInputFrame.encode(state) & 0xbf);
            int mask = state.heldMask() & 15;
            if (pad.buttonDown(GLFW_GAMEPAD_BUTTON_A)) mask |= ACCEPT;
            if (pad.buttonDown(GLFW_GAMEPAD_BUTTON_B)) mask |= BACK;
            if (pad.buttonDown(GLFW_GAMEPAD_BUTTON_START)) mask |= START;
            if (record(now, edges, pad.joystickId(), mask)) style = ControllerPromptStyle.forName(pad.name());
        }
        var keys = new KeyboardInputMapper();
        var first = keys.mapPlayer1(input, bindings);
        var second = keys.mapPlayer2(input, bindings);
        gameplayButtons.put(KEYS_ONE, com.openggf.game.coop.CoopInputFrame.encode(first));
        gameplayButtons.put(KEYS_TWO, com.openggf.game.coop.CoopInputFrame.encode(second));
        int one = keyboard(first, input.isPhysicalKeyDown(GLFW_KEY_ESCAPE));
        int two = keyboard(second, input.isPhysicalKeyDown(GLFW_KEY_DELETE));
        if (input.isPhysicalKeyDown(GLFW_KEY_ENTER)) one |= ACCEPT;
        if (record(now, edges, KEYS_ONE, one)) { style = null; key = "Enter"; }
        if (record(now, edges, KEYS_TWO, two)) {
            style = null;
            key = action(KEYS_TWO);
        }
        previous = now;
        return edges;
    }

    private static int keyboard(PlayerInputState player, boolean back) {
        return (player.heldMask() & 15) | (player.actionHeldMask() != 0 ? ACCEPT : 0)
                | (player.startHeld() ? START : 0) | (back ? BACK : 0);
    }

    private boolean record(Map<Integer, Integer> now, Map<Integer, Integer> edges, int id, int mask) {
        int pressed = previous == null ? 0 : mask & ~previous.getOrDefault(id, 0);
        now.put(id, mask);
        edges.put(id, pressed);
        return pressed != 0;
    }
}
