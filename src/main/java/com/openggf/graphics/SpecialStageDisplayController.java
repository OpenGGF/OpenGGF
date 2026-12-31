package com.openggf.graphics;

import com.openggf.configuration.ConfigCatalog;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.graphics.color.DisplayColorProfileController;

import java.util.List;

/** Runtime shortcut: steps the special stage on the screen through its displays, even while it is paused. */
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
        List<String> choices = ConfigCatalog.meta(setting).choices();
        String next = choices.get((choices.indexOf(config.getString(setting)) + 1) % choices.size());
        config.setConfigValue(setting, next);
        config.saveConfig();
        notice = new DisplayHotkeyNotice.SpecialStage(next);
        notificationFramesRemaining = DisplayColorProfileController.NOTIFICATION_FRAMES;
    }

    /** The change to announce while its toast lasts, else null; the host formats the text. */
    public DisplayHotkeyNotice notice() {
        return notice;
    }
}
