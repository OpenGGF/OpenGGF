package com.openggf.control;

import static org.lwjgl.glfw.GLFW.*;

/** Input used by the hub and game library. */
public final class HubMenuInput {
    private HubMenuInput() { }

    public static boolean library(InputHandler input) {
        return input.touchMenuKeyPressed(GLFW_KEY_L)
                || input.isKeyPressedWithoutModifiers(GLFW_KEY_L) || input.menuLibraryPressed();
    }

    public static String libraryLabel(InputHandler input) {
        if (input == null || !MenuInput.controller(input)) return "L";
        return input.menuControllerStyle().button(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER);
    }

    public static boolean libraryAction(InputHandler input) {
        return input.touchMenuKeyPressed(GLFW_KEY_TAB)
                || input.isKeyPressedWithoutModifiers(GLFW_KEY_TAB) || input.isGamepadBackButtonPressed();
    }

    public static String libraryActionLabel(InputHandler input) {
        if (input == null || !MenuInput.controller(input)) return "Tab";
        return input.menuControllerStyle().button(GLFW_GAMEPAD_BUTTON_BACK);
    }
}
