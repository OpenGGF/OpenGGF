package com.openggf.graphics;

import com.openggf.configuration.ConfigCatalog;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.graphics.color.DisplayColorProfileController;

import java.util.List;

/** Steps the special stage on the screen through its displays, even while it is paused: by a key, or from the pause menu of a phone. */
public final class SpecialStageDisplayController {
    private final SonicConfigurationService config;
    private DisplayHotkeyNotice notice;
    private int notificationFramesRemaining;

    public SpecialStageDisplayController(SonicConfigurationService config) {
        this.config = config;
    }

    /** @param setting the choice of the stage on the screen, or null when there is nothing to change */
    public void update(InputHandler input, SonicConfiguration setting) {
        if (notificationFramesRemaining > 0 && --notificationFramesRemaining == 0) notice = null;
        int key = config.getInt(SonicConfiguration.SPECIAL_STAGE_DISPLAY_TOGGLE_KEY);
        if (setting == null || key < 0 || !input.isKeyPressedWithoutModifiers(key)) return;
        next(setting);
        notice = new DisplayHotkeyNotice.SpecialStage(config.getString(setting));
        notificationFramesRemaining = DisplayColorProfileController.NOTIFICATION_FRAMES;
    }

    /** Choose the display after this one, and save that. */
    public void next(SonicConfiguration setting) {
        List<String> choices = ConfigCatalog.meta(setting).choices();
        config.setConfigValue(setting, choices.get((choices.indexOf(config.getString(setting)) + 1) % choices.size()));
        config.saveConfig();
    }

    /** The change to announce while its toast lasts, else null; the host formats the text. */
    public DisplayHotkeyNotice notice() {
        return notice;
    }
}
