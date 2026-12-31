package com.openggf.debug;

import com.openggf.control.InputHandler;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_F12;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;

/**
 * F12 takes a screenshot. A debug tool bound to the same key needs left Shift
 * as well, so one press never does both.
 *
 * <p>Only the left Shift counts: the right one is player two's default jump.
 */
public final class ScreenshotKey {
    private ScreenshotKey() {
    }

    /** True when F12 asks for a picture, including with Shift held while debug tools are off. */
    public static boolean screenshotPressed(InputHandler input, boolean debugToolsEnabled) {
        return input.isKeyPressed(GLFW_KEY_F12)
                && !(debugToolsEnabled && input.isKeyDown(GLFW_KEY_LEFT_SHIFT));
    }

    /** A debug tool's own key: left Shift for F12, no modifier for any other key. */
    public static boolean debugToolPressed(InputHandler input, int keyCode) {
        return keyCode == GLFW_KEY_F12
                ? input.isKeyPressed(keyCode) && input.isKeyDown(GLFW_KEY_LEFT_SHIFT)
                : input.isKeyPressedWithoutModifiers(keyCode);
    }

    /** An overlay toggle's key: left Shift for F12, any modifier or none for other keys. */
    public static boolean overlayTogglePressed(InputHandler input, int keyCode) {
        return input.isKeyPressed(keyCode)
                && (keyCode != GLFW_KEY_F12 || input.isKeyDown(GLFW_KEY_LEFT_SHIFT));
    }
}
