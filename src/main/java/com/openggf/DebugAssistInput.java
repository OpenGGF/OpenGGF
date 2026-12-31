package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.debug.DebugOverlayToggle;
import com.openggf.debug.ScreenshotKey;

/** Detects debug shortcuts that assist the player; a hosted run reports them, never blocks them. */
public final class DebugAssistInput {
    private DebugAssistInput() {
    }

    public static boolean pressed(InputHandler input,
                                       SonicConfigurationService configuration) {
        for (DebugOverlayToggle toggle : DebugOverlayToggle.values()) {
            if (ScreenshotKey.overlayTogglePressed(input, toggle.keyCode(), configuration)) {
                return true;
            }
        }
        return input.isKeyPressed(configuration.getInt(SonicConfiguration.DEBUG_MODE_KEY))
                || ScreenshotKey.debugToolPressed(input, configuration.getInt(
                SonicConfiguration.DEBUG_LAST_CHECKPOINT_KEY), configuration)
                || input.isKeyPressed(configuration.getInt(
                SonicConfiguration.SUPER_SONIC_DEBUG_KEY))
                || input.isKeyPressed(configuration.getInt(
                SonicConfiguration.GIVE_EMERALDS_KEY))
                || input.isKeyPressed(configuration.getInt(
                SonicConfiguration.HYPER_FORM_DEBUG_KEY))
                || input.isKeyPressed(configuration.getInt(
                SonicConfiguration.GIVE_SUPER_EMERALDS_KEY));
    }
}
