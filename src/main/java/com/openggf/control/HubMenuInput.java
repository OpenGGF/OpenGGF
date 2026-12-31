package com.openggf.control;

import static com.openggf.control.WindowInputCodes.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;

/** Input used by the hub and game library. */
public final class HubMenuInput {
    private HubMenuInput() { }

    /** Hold a change of input owner through keyboard, pad, touch and pointer release. */
    public static boolean controlsHeld(InputHandler input) { return input.menuControlsHeld(); }

    public record Flight(int held, boolean dash, boolean back) { }

    // Fixed menu keys keep their advertised meaning even if bound to a different
    // gameplay action. Keep other bindings live so Right + a mapped dash works.
    public static Flight flight(InputHandler input) {
        var keys = input.currentBindings();
        var pad = input.menuWithoutMappedKeyboard().player1();
        var player = input.logical().player1();
        int held = pad.heldMask();
        if (!input.hasLogicalOverride()) {
            if (input.menuKeyDown(KEY_UP) || mappedHeld(input, keys.p1Up())) held |= INPUT_UP;
            if (input.menuKeyDown(KEY_DOWN) || mappedHeld(input, keys.p1Down())) held |= INPUT_DOWN;
            if (input.menuKeyDown(KEY_LEFT) || mappedHeld(input, keys.p1Left())) held |= INPUT_LEFT;
            if (input.menuKeyDown(KEY_RIGHT) || mappedHeld(input, keys.p1Right())) held |= INPUT_RIGHT;
        }
        boolean back = MenuInput.back(input) || !fixed(keys.p1C()) && player.actionPressed(PlayerInputState.Action.C);
        boolean dash = MenuInput.accept(input)
                || !fixed(keys.p1A()) && player.actionPressed(PlayerInputState.Action.A)
                || !fixed(keys.p1B()) && player.actionPressed(PlayerInputState.Action.B)
                || !fixed(keys.p1Start()) && player.startPressed();
        return new Flight(held, dash, back);
    }

    private static boolean mappedHeld(InputHandler input, int key) {
        return !fixed(key) && input.menuKeyDown(key);
    }

    private static boolean fixed(int key) {
        return switch (key) {
            case KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT,
                    KEY_ENTER, KEY_KP_ENTER, KEY_ESCAPE, KEY_F1 -> true;
            default -> false;
        };
    }

    public static boolean library(InputHandler input) {
        return input.touchMenuKeyPressed(KEY_L)
                || input.isKeyPressedWithoutModifiers(KEY_L) || input.menuLibraryPressed();
    }

    public static String libraryLabel(InputHandler input) {
        if (input == null || !MenuInput.controller(input)) return "L";
        return input.menuControllerStyle().button(GAMEPAD_BUTTON_RIGHT_BUMPER);
    }

    public static boolean libraryAction(InputHandler input) {
        return input.touchMenuKeyPressed(KEY_TAB)
                || input.isKeyPressedWithoutModifiers(KEY_TAB) || input.isGamepadBackButtonPressed();
    }

    public static String libraryActionLabel(InputHandler input) {
        if (input == null || !MenuInput.controller(input)) return "Tab";
        return input.menuControllerStyle().button(GAMEPAD_BUTTON_BACK);
    }
}
