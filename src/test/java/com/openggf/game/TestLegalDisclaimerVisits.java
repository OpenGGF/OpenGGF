package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.StartupNoticeHistory;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.FadeManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static com.openggf.configuration.SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestLegalDisclaimerVisits {
    private static final Clock EVENING = Clock.fixed(Instant.parse("2026-12-27T14:59:00Z"), ZoneId.of("Asia/Tokyo"));
    @TempDir Path root;
    private final FadeManager fades = new FadeManager();
    private final boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
    private final InputHandler input = new InputHandler(InputBindingFactory.standaloneSupplier(),
            () -> List.of(GamepadStateSource.DeviceState.connected(1, "DualSense", buttons, 0, 0)));
    private LegalDisclaimerScreen screen;

    private SonicConfigurationService configuration() {
        return SonicConfigurationService.createStandalone(root);
    }

    private StartupNoticeHistory history(Clock clock) {
        return new StartupNoticeHistory(root.resolve("machine-state"), clock);
    }

    private void open(Clock clock) {
        fades.resetState();
        screen = new LegalDisclaimerScreen(fades, configuration(), history(clock));
        screen.startFadeIn();
        for (int i = 0; i < 60 && fades.isActive(); i++) {
            tick();
            fades.update();
        }
        assertFalse(fades.isActive());
    }

    private void tick() {
        input.refreshLogicalSnapshot();
        screen.update(input);
        input.update();
    }

    private void key(int key, int action) {
        input.handleKeyEvent(key, action);
        tick();
    }

    private void waitForFreshPress() {
        key(GLFW_KEY_ENTER, GLFW_PRESS);
        for (int i = 1; i <= LegalDisclaimerState.READING_FRAMES; i++) key(GLFW_KEY_ENTER, GLFW_REPEAT);
        assertFalse(fades.isActive());
        key(GLFW_KEY_ENTER, GLFW_RELEASE);
        key(GLFW_KEY_ENTER, GLFW_PRESS);
        assertEquals(FadeManager.FadeState.FADING_TO_BLACK, fades.getState());
        key(GLFW_KEY_ENTER, GLFW_RELEASE);
    }

    @Test
    void onlyContinuingCountsAndTheNextLocalMidnightRestoresTheHold() {
        configuration().ensureConfigFileExists();
        open(EVENING);
        key(GLFW_KEY_TAB, GLFW_PRESS);
        key(GLFW_KEY_TAB, GLFW_RELEASE);
        assertFalse(history(EVENING).seenBefore());
        waitForFreshPress();
        assertTrue(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));

        open(EVENING);
        key(GLFW_KEY_Q, GLFW_PRESS);
        assertTrue(fades.isActive());
        key(GLFW_KEY_Q, GLFW_RELEASE);
        open(Clock.offset(EVENING, Duration.ofMinutes(1)));
        waitForFreshPress();
        open(EVENING); // The saved date is in the future.
        waitForFreshPress();
    }

    @Test
    void upgradeCanTickDuringTheWaitButOnlyContinueChangesSettings() throws IOException {
        SetupGuidePreset.skip(configuration());
        open(EVENING);
        key(GLFW_KEY_TAB, GLFW_PRESS);
        for (int i = 0; i < 31; i++) key(GLFW_KEY_TAB, GLFW_REPEAT);
        key(GLFW_KEY_TAB, GLFW_RELEASE);
        assertTrue(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
        waitForFreshPress();
        assertFalse(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
        ConfigurationPersistence.apply(configuration(), Map.of(SHOW_LEGAL_DISCLAIMER_ON_STARTUP, true));
        open(EVENING);
        key(GLFW_KEY_ENTER, GLFW_PRESS);
        assertTrue(fades.isActive());
        assertTrue(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
    }

    @Test
    void heldViewThroughFadeDoesNothingAndANewPressTogglesOnlyOnce() {
        history(EVENING).continued();
        buttons[GLFW_GAMEPAD_BUTTON_BACK] = true;
        open(EVENING);
        tick();
        buttons[GLFW_GAMEPAD_BUTTON_BACK] = false;
        tick();
        buttons[GLFW_GAMEPAD_BUTTON_BACK] = true;
        for (int i = 0; i < 40; i++) tick();
        assertFalse(fades.isActive());
        buttons[GLFW_GAMEPAD_BUTTON_BACK] = false;
        tick();
        buttons[GLFW_GAMEPAD_BUTTON_A] = true;
        tick();
        assertTrue(fades.isActive());
        assertFalse(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
    }

    @Test
    void repeatsAfterFocusLossCannotToggleOrDismiss() {
        history(EVENING).continued();
        open(EVENING);
        input.clearKeyState();
        key(GLFW_KEY_TAB, GLFW_REPEAT);
        key(GLFW_KEY_ENTER, GLFW_REPEAT);
        assertFalse(fades.isActive());
        key(GLFW_KEY_Q, GLFW_PRESS);
        assertTrue(fades.isActive());
        assertTrue(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
    }

    @Test
    void wideTapUsesTheCentredRowAndDoesNotAlsoContinue() {
        history(EVENING).continued();
        open(EVENING);
        screen.setViewportWidth(400);
        screen.update(input, new MenuInput.Pointer(340, 192, true, true, false, 0));
        assertFalse(fades.isActive());
        screen.update(input, new MenuInput.Pointer(140, 128, true, true, false, 0));
        assertTrue(fades.isActive());
        assertFalse(configuration().getBoolean(SHOW_LEGAL_DISCLAIMER_ON_STARTUP));
    }

    @Test
    void malformedOrUnwritableHistoryCannotPreventContinuing() throws IOException {
        Path directory = Files.createDirectory(root.resolve("machine-state"));
        Path file = Files.writeString(directory.resolve("startup-notice.date"), "2026-13-99");
        open(EVENING);
        waitForFreshPress();
        Files.delete(file);
        Files.createDirectory(file);
        open(EVENING);
        waitForFreshPress();
        assertTrue(Files.isDirectory(file));
    }
}
