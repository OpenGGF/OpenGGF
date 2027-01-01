package com.openggf.control;

import com.openggf.control.ButtonPrompts.Button;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.openggf.control.InputActionMasks.*;
import static com.openggf.platform.Keys.*;

/**
 * Local keyboard alternatives for a menu game that needs three distinct buttons.
 * The standard layout binds just one, since all three jump in the main games.
 * Never change the shared bindings or overlay physical keys on a recorded input.
 */
public final class ThreeButtonControls {
    private final int a, b, c;

    public ThreeButtonControls(InputHandler input) {
        InputBindings keys = input.currentBindings();
        Set<Integer> used = new HashSet<>(List.of(keys.p1Up(), keys.p1Down(), keys.p1Left(), keys.p1Right(),
                keys.p1A(), keys.p1B(), keys.p1C(), keys.p1X(), keys.p1Y(), keys.p1Z(), keys.p1Start(),
                keys.p2Up(), keys.p2Down(), keys.p2Left(), keys.p2Right(), keys.p2A(), keys.p2B(), keys.p2C(),
                keys.p2X(), keys.p2Y(), keys.p2Z(), keys.p2Start(), keys.debugModeKey(), keys.frameStepKey(),
                keys.rewindKey()));
        a = alternative(used, keys.p1A(), GLFW_KEY_Z);
        b = alternative(used, keys.p1B(), GLFW_KEY_X);
        c = alternative(used, keys.p1C(), GLFW_KEY_C);
    }

    private static int alternative(Set<Integer> used, int binding, int preferred) {
        if (binding >= 0) return -1;
        if (used.add(preferred)) return preferred;
        for (int key = GLFW_KEY_V; key >= GLFW_KEY_A; key--) {
            if (key != GLFW_KEY_C && used.add(key)) return key;
        }
        return -1;
    }

    public Optional<String> label(InputHandler input, Button button) {
        int key = switch (button) {
            case A -> a;
            case B -> b;
            case C -> c;
            default -> -1;
        };
        if (key < 0 || input.playerUsesControllerPresentation(0) && input.playerControllerStyle(0) != null) {
            return ButtonPrompts.label(input, 0, button);
        }
        return ButtonPrompts.keyName(key);
    }

    public PlayerInputState read(InputHandler input) {
        var pad = input.logical().player1();
        if (input.hasLogicalOverride()) return pad;
        int held = (input.isKeyDown(a) ? ACTION_A : 0) | (input.isKeyDown(b) ? ACTION_B : 0)
                | (input.isKeyDown(c) ? ACTION_C : 0);
        int pressed = (input.isKeyPressed(a) ? ACTION_A : 0) | (input.isKeyPressed(b) ? ACTION_B : 0)
                | (input.isKeyPressed(c) ? ACTION_C : 0);
        if ((held | pressed) == 0) return pad;
        return pad.merge(PlayerInputState.of(0, 0, held, pressed, false, false));
    }
}
