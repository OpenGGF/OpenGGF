package com.openggf.control;

import java.util.Locale;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Names describe GLFW's standardized physical button positions for unknown pads.
 * confirm/back/details are the South/East/North buttons; west is the button that
 * {@link GamepadInputManager} maps to Genesis A.
 */
public record ControllerPromptStyle(String confirm, String back, String details,
                                    String west, String start, String leftBumper) {
    static final ControllerPromptStyle TOUCH =
            new ControllerPromptStyle("B", "C", "", "A", "Start", "Rewind");
    private static final ControllerPromptStyle PLAYSTATION =
            new ControllerPromptStyle("Cross", "Circle", "Triangle", "Square", "Options", "L1");
    private static final ControllerPromptStyle XBOX =
            new ControllerPromptStyle("A", "B", "Y", "X", "Start", "LB");
    private static final ControllerPromptStyle GENERIC =
            new ControllerPromptStyle("South", "East", "North", "West", "Start", "LB");

    public static ControllerPromptStyle forName(String name) {
        String normalized = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (normalized.contains("playstation") || normalized.contains("dualshock")
                || normalized.contains("dualsense") || normalized.contains("ps4") || normalized.contains("ps5")) {
            return PLAYSTATION;
        }
        if (normalized.contains("xbox") || normalized.contains("xinput")) {
            return XBOX;
        }
        return GENERIC;
    }

    /** Use the menu pad's family even if a keyboard opened the binding editor. */
    public static ControllerPromptStyle forMenu(InputHandler input) {
        return input == null ? GENERIC : input.menuControllerStyle();
    }

    /** Label of a standardized GLFW gamepad button in this pad family. */
    public String button(int glfwGamepadButton) {
        return switch (glfwGamepadButton) {
            case GLFW_GAMEPAD_BUTTON_A -> confirm;
            case GLFW_GAMEPAD_BUTTON_B -> back;
            case GLFW_GAMEPAD_BUTTON_X -> west;
            case GLFW_GAMEPAD_BUTTON_Y -> details;
            case GLFW_GAMEPAD_BUTTON_START -> start;
            case GLFW_GAMEPAD_BUTTON_LEFT_BUMPER -> leftBumper;
            case GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER -> equals(PLAYSTATION) ? "R1" : "RB";
            case GLFW_GAMEPAD_BUTTON_BACK -> equals(PLAYSTATION) ? "Share" : "View";
            case GLFW_GAMEPAD_BUTTON_GUIDE -> equals(PLAYSTATION) ? "PS" : "Guide";
            case GLFW_GAMEPAD_BUTTON_LEFT_THUMB -> "L3";
            case GLFW_GAMEPAD_BUTTON_RIGHT_THUMB -> "R3";
            case GLFW_GAMEPAD_BUTTON_DPAD_UP -> "↑";
            case GLFW_GAMEPAD_BUTTON_DPAD_DOWN -> "↓";
            case GLFW_GAMEPAD_BUTTON_DPAD_LEFT -> "←";
            case GLFW_GAMEPAD_BUTTON_DPAD_RIGHT -> "→";
            default -> throw new IllegalArgumentException("Unnamed gamepad button: " + glfwGamepadButton);
        };
    }

    /** Triggers and signed stick directions in the binding editor. */
    public String axis(int code, int direction) {
        return switch (code) {
            case GLFW_GAMEPAD_AXIS_LEFT_TRIGGER -> equals(PLAYSTATION) ? "L2" : "LT";
            case GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER -> equals(PLAYSTATION) ? "R2" : "RT";
            case GLFW_GAMEPAD_AXIS_LEFT_X -> direction < 0 ? "LS ←" : "LS →";
            case GLFW_GAMEPAD_AXIS_RIGHT_X -> direction < 0 ? "RS ←" : "RS →";
            case GLFW_GAMEPAD_AXIS_LEFT_Y -> direction < 0 ? "LS ↑" : "LS ↓";
            case GLFW_GAMEPAD_AXIS_RIGHT_Y -> direction < 0 ? "RS ↑" : "RS ↓";
            default -> throw new IllegalArgumentException("Unnamed gamepad axis: " + code);
        };
    }
}
