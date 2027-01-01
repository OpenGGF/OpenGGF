package com.openggf.debug;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;

/**
 * F12 takes a screenshot. A debug tool bound to the same key needs left Shift
 * as well, so one press never does both.
 *
 * <p>Only the left Shift counts: the right one is player two's default jump. It is
 * read from the keyboard itself, because a replay or a gamepad can stand in for a key.
 */
public final class ScreenshotKey {
    // GLFW's key numbers. Naming GLFW here would tie shared code to the desktop library.
    private static final int F12 = 301;
    private static final int LEFT_SHIFT = 340;

    private ScreenshotKey() {
    }

    /** True when F12 asks for a picture, including with Shift held while debug tools are off. */
    public static boolean screenshotPressed(InputHandler input, boolean debugToolsEnabled) {
        return input.isKeyPressed(F12)
                && !(debugToolsEnabled && input.isPhysicalKeyDown(LEFT_SHIFT));
    }

    /** A debug tool's own key: left Shift for F12, no modifier for any other key. */
    public static boolean debugToolPressed(InputHandler input, int keyCode, SonicConfigurationService config) {
        return keyCode == F12
                ? overlayTogglePressed(input, keyCode, config)
                : input.isKeyPressedWithoutModifiers(keyCode);
    }

    /** An overlay toggle's key, unless Shift+F12 is the configured recording chord. */
    public static boolean overlayTogglePressed(InputHandler input, int keyCode, SonicConfigurationService config) {
        return overlayTogglePressed(input, keyCode) && (keyCode != F12
                || !DebugOverlayManager.claims(input, config.getKeyChord(SonicConfiguration.CAPTURE_TOGGLE_KEY), keyCode));
    }

    /** An overlay toggle's key: left Shift for F12, any modifier or none for other keys. */
    static boolean overlayTogglePressed(InputHandler input, int keyCode) {
        return input.isKeyPressed(keyCode)
                && (keyCode != F12 || input.isPhysicalKeyDown(LEFT_SHIFT));
    }
}
