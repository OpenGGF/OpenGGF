package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MouseWheel;
import com.openggf.control.TouchMenuPointer;
import com.openggf.platform.HostWindow.TouchAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.DISPLAY_HUB_SCREENSAVER;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMasterTitleScreensaver {
    @TempDir Path directory;
    private long millis;
    private List<GamepadStateSource.DeviceState> pads = List.of();
    private SonicConfigurationService config;
    private MasterTitleScreen screen;
    private InputHandler input;

    @BeforeEach
    void shelf() {
        config = SonicConfigurationService.createStandalone(directory);
        screen = new MasterTitleScreen(config);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        screen.setPointerMapperForTest((x, y) -> new int[]{x.intValue(), y.intValue(), 1});
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads, () -> millis * 1_000_000);
        tick(0);
    }

    private void tick(long elapsed) {
        millis += elapsed;
        input.refreshLogicalSnapshot();
        screen.update(input);
        input.update();
    }

    private void press(int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        tick(0);
        input.handleKeyEvent(key, GLFW_RELEASE);
        tick(0);
    }

    @Test
    void actualTimeAwayFreezesTheShelfAndFirstConfirmOnlyWakesIt() {
        tick(59_999);
        assertFalse(screen.showingScreensaver());
        int preview = screen.previewAnimationFrameForTest();
        tick(1);
        assertTrue(screen.showingScreensaver());
        assertTrue(screen.blocksGlobalShortcuts());
        tick(90_000);
        assertEquals(preview, screen.previewAnimationFrameForTest());
        press(GLFW_KEY_ENTER);
        assertFalse(screen.showingScreensaver());
        assertFalse(screen.blocksGlobalShortcuts());
        assertFalse(screen.isGameSelected());
        press(GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected());
    }

    @Test
    void inputAtTimeoutWinsAndNoTimeAccruesInDialogsOrWithTheSettingOff() {
        tick(59_999);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        tick(1);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_RELEASE);
        tick(0);
        tick(120_000);
        assertTrue(screen.isQuitPromptOpenForTest());
        assertFalse(screen.showingScreensaver());
        press(GLFW_KEY_ESCAPE);
        tick(59_999);
        assertFalse(screen.showingScreensaver());
        config.setConfigValue(DISPLAY_HUB_SCREENSAVER, false);
        tick(120_000);
        assertFalse(screen.showingScreensaver());
        config.setConfigValue(DISPLAY_HUB_SCREENSAVER, true);
        tick(1);
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        press(GLFW_KEY_F1);
        assertFalse(screen.helpOpenForTest());
        press(GLFW_KEY_F1);
        assertTrue(screen.helpOpenForTest());
        tick(120_000);
        assertFalse(screen.showingScreensaver());
        press(GLFW_KEY_ESCAPE);
        assertFalse(screen.helpOpenForTest());
    }

    @Test
    void skippedHostPassesAndShortGesturesRestartTheTimer() {
        tick(59_999);
        input.update(); // A host picker took the input pass.
        tick(100_000);
        assertFalse(screen.showingScreensaver());
        input.handleKeyEvent(GLFW_KEY_F8, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_F8, GLFW_RELEASE);
        tick(60_000);
        assertFalse(screen.showingScreensaver());
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        input.handleMouseButton(GLFW_MOUSE_BUTTON_RIGHT, GLFW_PRESS);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_RIGHT, GLFW_RELEASE);
        tick(1);
        assertFalse(screen.showingScreensaver());
        assertFalse(screen.isQuitPromptOpenForTest());
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        MouseWheel.of(input).scroll(.25);
        tick(1);
        assertFalse(screen.showingScreensaver());
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, 0, 0));
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        buttons[GLFW_GAMEPAD_BUTTON_RIGHT_THUMB] = true;
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", buttons, 0, 0));
        input.pollPhysicalGamepads();
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, 0, 0));
        input.pollPhysicalGamepads();
        tick(1);
        assertFalse(screen.showingScreensaver(), "an unmapped pad button tapped between frames still wakes the shelf");
    }

    @Test
    void heldShortcutBelongsToTheSaverUntilReleaseAndDoesNotChangeFocus() {
        press(GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest());
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        tick(0);
        tick(90_000);
        assertFalse(screen.showingScreensaver());
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_RELEASE);
        tick(0);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest());
        assertFalse(screen.isQuitPromptOpenForTest());
        tick(59_999);
        assertFalse(screen.showingScreensaver());
        tick(1);
        assertTrue(screen.showingScreensaver());
        screen.showRomLoadError("s2");
        assertFalse(screen.showingScreensaver(), "a load error must take priority immediately");
        tick(60_000);
        assertTrue(screen.errorPageOpenForTest());
    }

    @Test
    void driftIsIdleAndAHeldWakeDirectionCannotRepeatIntoTheShelf() {
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, .03f, -.02f));
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, 1, 0));
        for (int i = 0; i < 70; i++) tick(17);
        assertFalse(screen.showingScreensaver());
        assertEquals("s2", screen.getSelectedGameId());
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, 0, 0));
        tick(17);
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "pad", null, 1, 0));
        tick(17);
        assertNotEquals("s2", screen.getSelectedGameId());
    }

    @Test
    void stationaryMouseDoesNotCountAndWakeGesturesCannotMoveFocusOrLaunch() {
        input.handleMouseMove(160, 72);
        tick(0);
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        tick(0);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
        tick(0);
        assertFalse(screen.showingScreensaver());
        assertFalse(screen.isGameSelected());
        tick(60_000);
        MouseWheel.of(input).scroll(-1);
        tick(0);
        assertFalse(screen.showingScreensaver());
        assertEquals("s2", screen.getSelectedGameId());
        tick(60_000);
        var start = screen.hubLayout().actions().getFirst();
        input.handleMouseMove(start.x() + 1, start.y() + 1);
        tick(0);
        tick(0);
        assertFalse(screen.showingScreensaver());
        assertEquals(TitleHubNavigation.Zone.CARD, screen.hubZoneForTest());
    }

    @Test
    void aSmoothScrollCanWakeTheShelfWithoutCyclingGamesOnItsNextNotch() {
        input.handleMouseMove(160, 72);
        tick(0);
        tick(60_000);
        assertTrue(screen.showingScreensaver());
        var wheel = MouseWheel.of(input);
        wheel.scroll(.75);
        tick(16);
        assertFalse(screen.showingScreensaver());
        wheel.scroll(.25);
        tick(16);
        assertEquals("s2", screen.getSelectedGameId());
        tick(48);
        wheel.scroll(1.5);
        tick(16);
        assertEquals("s2", screen.getSelectedGameId());
        tick(300);
        wheel.scroll(.5);
        tick(16);
        assertEquals("s2", screen.getSelectedGameId(), "the wake scroll leaves no fractional remainder");
        wheel.scroll(.5);
        tick(16);
        assertNotEquals("s2", screen.getSelectedGameId(), "a new smooth scroll still accumulates");
    }

    @Test
    void screenshotKeyWakesBeforeTheHostMayTakeAScreenshot() {
        tick(60_000);
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_PRESS);
        assertFalse(TitleInputOwnership.allowsScreenshot(GameMode.MASTER_TITLE_SCREEN, screen));
        tick(0);
        assertFalse(screen.showingScreensaver());
        assertFalse(TitleInputOwnership.allowsScreenshot(GameMode.MASTER_TITLE_SCREEN, screen));
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_RELEASE);
        tick(0);
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_PRESS);
        assertTrue(input.isKeyPressed(GLFW_KEY_F12));
        assertTrue(TitleInputOwnership.allowsScreenshot(GameMode.MASTER_TITLE_SCREEN, screen));
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_RELEASE);
        tick(0);
        press(GLFW_KEY_F1);
        assertTrue(screen.helpOpenForTest());
        assertTrue(TitleInputOwnership.allowsScreenshot(GameMode.MASTER_TITLE_SCREEN, screen));
    }

    @Test
    void touchDownWakesButTheDelayedReleaseStillBelongsToTheSaver() {
        var finger = new TouchMenuPointer();
        tick(60_000);
        InputHandlerInternalAccess.noteTouch(input);
        finger.touch(input, 1, TouchAction.DOWN, 160, 72, 1);
        tick(0);
        assertFalse(screen.showingScreensaver());
        tick(500);
        finger.touch(input, 1, TouchAction.UP, 160, 72, 1);
        tick(0);
        assertFalse(screen.isGameSelected());
        finger.touch(input, 2, TouchAction.DOWN, 160, 72, 1);
        finger.touch(input, 2, TouchAction.UP, 160, 72, 1);
        tick(0);
        assertTrue(screen.isGameSelected());
    }
}
