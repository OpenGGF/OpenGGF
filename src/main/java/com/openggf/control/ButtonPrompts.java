package com.openggf.control;

import com.openggf.configuration.GlfwKeyNameResolver;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;

/**
 * Display names for a local player's buttons, derived from the live bindings rather than
 * fixed menu keys. Each logical player keeps their own last intentional device: a keyboard
 * player sees their bound key (P1 A defaults to "Space", P2 A to "Right Shift"), a pad player
 * sees the physical button that produces the action in that pad's family ("X", "Square",
 * "West"). Before a player's first press the session-wide last intentional device decides.
 * Replay overrides never change the remembered device.
 */
@com.openggf.game.ModApi
public final class ButtonPrompts {
    /** Logical Genesis buttons plus the shared rewind control. */
    @com.openggf.game.ModApi
    public enum Button { A, B, C, START, REWIND, X, Y, Z }

    private ButtonPrompts() {
    }

    /**
     * Short label such as "Space", "Right Shift", "Cross" or "LB" for player 0 (P1) or 1 (P2).
     * Empty when neither that player's keyboard binding nor an assigned pad can produce the button.
     * REWIND uses the shared rewind key, or the left bumper when the player's pad is the primary pad.
     */
    public static Optional<String> label(InputHandler input, int player, Button button) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(button, "button");
        if (player != 0 && player != 1) throw new IllegalArgumentException("Player must be 0 or 1");
        Optional<String> key = keyLabel(input, player, button);
        Optional<String> pad = padLabel(input, player, button);
        if (pad.isPresent() && input.playerUsesControllerPresentation(player)) return pad;
        return key.isPresent() ? key : pad;
    }

    /** The player's bound key for {@code button}, whatever device they used last; empty when unbound. */
    static Optional<String> keyLabel(InputHandler input, int player, Button button) {
        return keyLabel(input.currentBindings(), player, button);
    }

    /**
     * The physical button producing {@code button} on the player's assigned pad, named in that pad's
     * family, whatever device they used last; empty without an assigned pad (or, for REWIND, when the
     * player's pad is not the primary pad).
     */
    static Optional<String> padLabel(InputHandler input, int player, Button button) {
        ControllerPromptStyle style = input.playerControllerStyle(player);
        if (style == null || button == Button.REWIND && !input.playerPadIsPrimary(player)) return Optional.empty();
        if (style == ControllerPromptStyle.TOUCH && button != Button.REWIND && button != Button.START) {
            return Optional.of(button.name());
        }
        return Optional.of(switch (button) {
            case A -> style.button(GamepadInputManager.ACTION_A_BUTTON);
            case B -> style.button(GamepadInputManager.ACTION_B_BUTTON);
            case C -> style.button(GamepadInputManager.ACTION_C_BUTTON);
            case X -> style.axis(GamepadInputManager.ACTION_X_AXIS, 1);
            case Y -> style.button(GamepadInputManager.ACTION_Y_BUTTON);
            case Z -> style.axis(GamepadInputManager.ACTION_Z_AXIS, 1);
            case START -> style.button(GamepadInputManager.START_BUTTON);
            case REWIND -> style.button(GamepadInputManager.REWIND_BUTTON);
        });
    }

    /** Readable GLFW key name ("Right Shift", "Keypad Enter", "F5"); empty for an unbound key. */
    public static Optional<String> keyName(int glfwKey) {
        if (glfwKey < GLFW_KEY_SPACE || glfwKey > GLFW_KEY_LAST) return Optional.empty();
        String raw = GlfwKeyNameResolver.nameOf(glfwKey);
        if (raw.equals(Integer.toString(glfwKey)) && raw.length() > 1) return Optional.of("Key " + glfwKey);
        var words = new StringBuilder();
        for (String word : raw.split("_")) {
            if (word.isEmpty()) continue;
            if (!words.isEmpty()) words.append(' ');
            if (word.equals("KP")) words.append("Keypad");
            else words.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return Optional.of(words.toString());
    }

    private static Optional<String> keyLabel(InputBindings bindings, int player, Button button) {
        int key = switch (button) {
            case A -> player == 0 ? bindings.p1A() : bindings.p2A();
            case B -> player == 0 ? bindings.p1B() : bindings.p2B();
            case C -> player == 0 ? bindings.p1C() : bindings.p2C();
            case X -> player == 0 ? bindings.p1X() : bindings.p2X();
            case Y -> player == 0 ? bindings.p1Y() : bindings.p2Y();
            case Z -> player == 0 ? bindings.p1Z() : bindings.p2Z();
            case START -> player == 0 ? bindings.p1Start() : bindings.p2Start();
            case REWIND -> bindings.rewindKey();
        };
        return keyName(key);
    }
}
