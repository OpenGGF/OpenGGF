package com.openggf.control;

import static com.openggf.control.WindowInputCodes.*;

/** Input used by the hub and game library. */
public final class HubMenuInput {
    private HubMenuInput() { }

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

    /** Dedicated search shortcut: / or Ctrl/Cmd+F, plus touch footer /. */
    public static boolean search(InputHandler input) {
        return input.touchMenuKeyPressed(KEY_SLASH)
                || input.isKeyPressedWithoutModifiers(KEY_SLASH)
                || ((input.isPhysicalControlDown() || input.isPhysicalSuperDown())
                    && !input.isShiftDown() && input.isRawKeyPressed(KEY_F));
    }
}
