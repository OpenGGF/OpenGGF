package com.openggf.graphics;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.graphics.color.DisplayColorProfileController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestSpecialStageDisplayController {
    @TempDir Path directory;

    @Test
    void eachPressSavesAndAnnouncesTheNextDisplay() {
        var config = SonicConfigurationService.createStandalone(directory);
        var controller = new SpecialStageDisplayController(config);
        var input = new InputHandler();
        for (String next : List.of("3D_LOW", "3D_MEDIUM", "3D_HIGH", "MODERN", "ORIGINAL")) {
            press(controller, input, GLFW_KEY_H, S2_SPECIAL_STAGE_DISPLAY);
            assertEquals(next, config.getString(S2_SPECIAL_STAGE_DISPLAY), "a held key counts once");
            assertEquals(next, SonicConfigurationService.createStandalone(directory).getString(S2_SPECIAL_STAGE_DISPLAY));
            assertEquals(new DisplayHotkeyNotice.SpecialStage(next), controller.notice());
        }
        for (int i = 0; i < DisplayColorProfileController.NOTIFICATION_FRAMES; i++) controller.update(input, null);
        assertNull(controller.notice());
    }

    @ParameterizedTest
    @EnumSource(value = SonicConfiguration.class,
            names = {"S3K_SPECIAL_STAGE_DISPLAY", "SCD_SPECIAL_STAGE_DISPLAY"})
    void eachGameUsesTheSameShortcutAndKeepsItsOwnChoice(SonicConfiguration setting) {
        var config = SonicConfigurationService.createStandalone(directory);
        var controller = new SpecialStageDisplayController(config);
        var input = new InputHandler();
        assertEquals("ORIGINAL", config.getString(setting));
        for (String next : List.of("3D_LOW", "3D_MEDIUM", "3D_HIGH", "MODERN", "ORIGINAL")) {
            press(controller, input, GLFW_KEY_H, setting);
            assertEquals(new DisplayHotkeyNotice.SpecialStage(next), controller.notice());
            var saved = SonicConfigurationService.createStandalone(directory);
            assertEquals(next, saved.getString(setting));
            assertEquals("ORIGINAL", saved.getString(S2_SPECIAL_STAGE_DISPLAY));
        }
    }

    @Test
    void onlyTheBoundKeyDuringAStageDoesAnything() {
        var config = SonicConfigurationService.createStandalone(directory);
        var controller = new SpecialStageDisplayController(config);
        var input = new InputHandler();
        press(controller, input, GLFW_KEY_H, null);
        config.setConfigValue(SPECIAL_STAGE_DISPLAY_TOGGLE_KEY, GLFW_KEY_J);
        press(controller, input, GLFW_KEY_H, S2_SPECIAL_STAGE_DISPLAY);
        config.setConfigValue(SPECIAL_STAGE_DISPLAY_TOGGLE_KEY, -1);
        press(controller, input, GLFW_KEY_J, S2_SPECIAL_STAGE_DISPLAY);
        assertEquals("ORIGINAL", config.getString(S2_SPECIAL_STAGE_DISPLAY));
        assertNull(controller.notice());
        config.setConfigValue(SPECIAL_STAGE_DISPLAY_TOGGLE_KEY, GLFW_KEY_J);
        press(controller, input, GLFW_KEY_J, S2_SPECIAL_STAGE_DISPLAY);
        assertEquals("3D_LOW", config.getString(S2_SPECIAL_STAGE_DISPLAY), "a new binding works at once");
    }

    /** Holds the key for two frames and lets go. */
    private static void press(SpecialStageDisplayController controller, InputHandler input, int key, SonicConfiguration setting) {
        input.handleKeyEvent(key, GLFW_PRESS);
        controller.update(input, setting);
        input.update();
        controller.update(input, setting);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
    }
}
