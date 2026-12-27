package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.CONTROLLER_ENABLED;
import static com.openggf.configuration.SonicConfiguration.CONTROLLER_PLAYER1;
import static com.openggf.game.TouchPauseMenu.Action.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.*;

class TestTouchPauseMenu {
    @TempDir Path directory;

    @Test
    void pauseOnlyOffersAnUnsharedReportFromThisSession() {
        var offer = new com.openggf.platform.PerformanceReport.ShareOffer();
        assertEquals(LEAVE, new TouchPauseMenu(offer).choose(2, true));
        offer.saved("first");
        assertEquals(SHARE, new TouchPauseMenu(offer).choose(2, true));
        // Opening and cancelling the chooser does not count as sharing.
        var menu = new TouchPauseMenu(offer);
        assertEquals(SHARE, menu.choose(2, true));
        offer.saved("second");
        offer.shared("first");
        assertEquals(SHARE, new TouchPauseMenu(offer).choose(2, true));
        offer.shared("second");
        assertEquals(RESUME, press(menu, new InputHandler(), GLFW_KEY_ENTER, true));
        assertEquals(LEAVE, new TouchPauseMenu(offer).choose(2, true));
    }

    @Test
    void resumesOpensSettingsAndLeavesImmediatelyWhenTheVisitCanSuspend() {
        var menu = new TouchPauseMenu();
        assertEquals(RESUME, menu.choose(0, true));
        assertEquals(SETTINGS, menu.choose(1, true));
        assertEquals(LEAVE, menu.choose(2, true));
    }

    @Test
    void requiresConfirmationBeforeLosingProgressAndBackReturnsToPause() {
        var menu = new TouchPauseMenu();
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(NONE, menu.back());
        assertEquals(SETTINGS, menu.choose(1, false));
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(NONE, menu.choose(0, false));
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(LEAVE, menu.choose(1, false));
    }

    @Test
    void keyboardNavigatesPauseAndDefaultsToStayingInTheConfirmation() {
        var menu = new TouchPauseMenu();
        var input = new InputHandler();
        assertEquals(NONE, press(menu, input, GLFW_KEY_DOWN, false));
        assertEquals(SETTINGS, press(menu, input, GLFW_KEY_ENTER, false));
        assertEquals(NONE, press(menu, input, GLFW_KEY_UP, false));
        assertEquals(NONE, press(menu, input, GLFW_KEY_UP, false));
        assertEquals(NONE, press(menu, input, GLFW_KEY_ENTER, false));
        assertEquals(NONE, press(menu, input, GLFW_KEY_ENTER, false));
        assertEquals(RESUME, press(menu, input, GLFW_KEY_ENTER, false));
    }

    @Test
    void newlyConnectedControllerCanConfirmLeavingAnUnsuspendableVisit() {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(CONTROLLER_ENABLED, true);
        config.setConfigValue(CONTROLLER_PLAYER1, "auto");
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        var menu = new TouchPauseMenu();
        var input = new InputHandler(InputBindingFactory.supplier(config), () -> List.of(
                GamepadStateSource.DeviceState.connected(0, "Test pad", buttons, 0, 0)));
        frame(menu, input, false);
        assertEquals(NONE, padPress(menu, input, buttons, GLFW_GAMEPAD_BUTTON_DPAD_UP));
        assertEquals(NONE, padPress(menu, input, buttons, GLFW_GAMEPAD_BUTTON_A));
        assertEquals(NONE, padPress(menu, input, buttons, GLFW_GAMEPAD_BUTTON_DPAD_DOWN));
        assertEquals(LEAVE, padPress(menu, input, buttons, GLFW_GAMEPAD_BUTTON_A));
    }

    private static TouchPauseMenu.Action press(TouchPauseMenu menu, InputHandler input, int key, boolean suspendable) {
        input.handleKeyEvent(key, GLFW_PRESS);
        var result = frame(menu, input, suspendable);
        input.handleKeyEvent(key, GLFW_RELEASE);
        frame(menu, input, suspendable);
        return result;
    }

    private static TouchPauseMenu.Action padPress(TouchPauseMenu menu, InputHandler input, boolean[] buttons, int key) {
        buttons[key] = true;
        var result = frame(menu, input, false);
        buttons[key] = false;
        frame(menu, input, false);
        return result;
    }

    private static TouchPauseMenu.Action frame(TouchPauseMenu menu, InputHandler input, boolean suspendable) {
        input.refreshLogicalSnapshot();
        var action = menu.update(input, 320, suspendable);
        input.update();
        return action;
    }
}
