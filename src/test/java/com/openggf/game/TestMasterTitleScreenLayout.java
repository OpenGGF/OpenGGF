package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Headless unit tests for MasterTitleScreen layout math.
 * No OpenGL, no ROM, no singletons — pure arithmetic.
 */
class TestMasterTitleScreenLayout {

    @TempDir
    Path tempDir;

    @Test
    void screenW_isNativeWidth() {
        assertEquals(320, MasterTitleScreen.SCREEN_W,
            "SCREEN_W must remain 320 to preserve native parity");
    }

    // -------------------------------------------------------------------------
    // setViewportWidth — clamped at SCREEN_W
    // -------------------------------------------------------------------------

    @Test
    void expectedRomFilename_usesProjectRootDefaultsForEachGame() {
        assertEquals("s1.gen",
                MasterTitleScreen.expectedRomFilename(MasterTitleScreen.GameEntry.SONIC_1));
        assertEquals("s2.gen",
                MasterTitleScreen.expectedRomFilename(MasterTitleScreen.GameEntry.SONIC_2));
        assertEquals("s3k.gen",
                MasterTitleScreen.expectedRomFilename(MasterTitleScreen.GameEntry.SONIC_3K));
    }

    @Test
    void gameEntryFromGameIdMatchesCaseInsensitivelyAndRejectsUnknownIds() {
        assertEquals(MasterTitleScreen.GameEntry.SONIC_1, MasterTitleScreen.GameEntry.fromGameId("S1"));
        assertEquals(MasterTitleScreen.GameEntry.SONIC_2, MasterTitleScreen.GameEntry.fromGameId("s2"));
        assertEquals(MasterTitleScreen.GameEntry.SONIC_3K, MasterTitleScreen.GameEntry.fromGameId("s3k"));
        assertThrows(IllegalArgumentException.class, () -> MasterTitleScreen.GameEntry.fromGameId("bad"));
    }

    @Test
    void titleLogoScaleReducesOpenGgfLogoToNineTenths() {
        assertEquals(63, MasterTitleScreen.titleLogoScaledWidth(200));
    }

    @Test
    void previewAnimationFrame_advancesUntilSelectionChanges() {
        MasterTitleScreen screen = new MasterTitleScreen(SonicConfigurationService.createStandalone(tempDir));

        screen.advancePreviewAnimationFrame();
        screen.advancePreviewAnimationFrame();

        assertEquals(2, screen.previewAnimationFrameForTest());

        screen.setSelectedIndexForTest(MasterTitleScreen.GameEntry.SONIC_1.ordinal());

        assertEquals(0, screen.previewAnimationFrameForTest());
    }

    @Test
    void previewAnimationFrame_doesNotResetWhenSelectionStaysTheSame() {
        MasterTitleScreen screen = new MasterTitleScreen(SonicConfigurationService.createStandalone(tempDir));

        screen.advancePreviewAnimationFrame();
        screen.setSelectedIndexForTest(MasterTitleScreen.GameEntry.SONIC_2.ordinal());

        assertEquals(1, screen.previewAnimationFrameForTest());
    }

    @Test
    void tabOpensLaunchPanelOnlyWhenSelectedRomIsAvailable() {
        MasterTitleScreen screen = activeScreen();
        InputHandler input = new InputHandler();

        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, false);
        pressFrame(screen, input, GLFW_KEY_TAB);
        assertFalse(screen.isLaunchConfigPanelOpenForTest());
        pressFrame(screen, input, GLFW_KEY_ESCAPE); // Acknowledge the unavailable-action page.

        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        pressFrame(screen, input, GLFW_KEY_TAB);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());
    }

    @Test
    void gamepadBackButtonOpensLaunchPanelOnlyWhenSelectedRomIsAvailable() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        MasterTitleScreen screen = new MasterTitleScreen(config, new TrackingStore(config));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config), source);

        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, false);
        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(GLFW_GAMEPAD_BUTTON_BACK), 0f, 0f));
        input.refreshLogicalSnapshot();
        screen.update(input);
        assertFalse(screen.isLaunchConfigPanelOpenForTest());

        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(), 0f, 0f));
        input.refreshLogicalSnapshot();
        screen.update(input);
        pressFrame(screen, input, GLFW_KEY_ESCAPE); // Acknowledge the unavailable-action page.

        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(GLFW_GAMEPAD_BUTTON_BACK), 0f, 0f));
        input.refreshLogicalSnapshot();
        screen.update(input);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());
    }

    @Test
    void returningWithSecondaryViewHeldCannotOpenSetupWhenThatPadBecomesPrimary() {
        var screen = activeScreen();
        var source = new FakeGamepadStateSource();
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var input = new InputHandler(InputBindingFactory.standaloneSupplier(), source, clock::get);
        var held = GamepadStateSource.DeviceState.connected(2, "pad", buttons(GLFW_GAMEPAD_BUTTON_BACK), 0f, 0f);
        source.setDevices(GamepadStateSource.DeviceState.connected(1, "pad", buttons(), 0f, 0f), held);
        var controller = new com.openggf.EscapeToMasterTitleController(() -> false, () -> {});
        input.pollPhysicalGamepads();
        for (int i = 0; i < com.openggf.EscapeToMasterTitleController.HOLD_FRAMES; i++) {
            clock.addAndGet(16_666_667L);
            input.refreshLogicalSnapshot();
            controller.update(GameMode.LEVEL, input);
            input.update();
        }
        controller.reset();
        source.setDevices(held);
        input.refreshLogicalSnapshot();
        assertTrue(input.isGamepadBackButtonPressed(), "the new primary has an ordinary View edge");
        screen.update(input);
        assertFalse(screen.isLaunchConfigPanelOpenForTest());
        input.update();

        source.setDevices(GamepadStateSource.DeviceState.connected(2, "pad", buttons(), 0f, 0f));
        input.refreshLogicalSnapshot();
        screen.update(input);
        input.update();
        source.setDevices(held);
        input.refreshLogicalSnapshot();
        screen.update(input);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());
    }

    @Test
    void testModePlaybackBrowserTakesPrecedenceOverLaunchPanelTab() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.TEST_MODE_ENABLED, true);
        MasterTitleScreen screen = new MasterTitleScreen(config, new TrackingStore(config));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        screen.setPlaybackLibrarySourceForTest(() -> new com.openggf.game.playback.PlaybackLibrary(List.of(), List.of()));

        pressFrame(screen, new InputHandler(), GLFW_KEY_TAB);

        assertFalse(screen.isLaunchConfigPanelOpenForTest());
    }

    @Test
    void missingTeamMediaLeavesTheProfileEditableAndDoesNotStartAGame() {
        var config = SonicConfigurationService.createStandalone(tempDir);
        var store = new LaunchProfileStore(config);
        var game = MasterTitleScreen.GameEntry.SONIC_2;
        var team = LaunchProfile.stockFor(game).withDonations(com.openggf.game.launch.DonationPlan.parse(
                GameId.S2, List.of("tails", "knuckles"), "s2,s3k"));
        store.save(game, team);
        var screen = new MasterTitleScreen(config, store);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(game, true);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_3K, false);
        var input = new InputHandler();
        pressFrame(screen, input, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
        pressFrame(screen, input, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
        pressFrame(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.errorPageOpenForTest());
        assertFalse(screen.isGameSelected());
        pressFrame(screen, input, GLFW_KEY_ESCAPE);
        pressFrame(screen, input, GLFW_KEY_TAB);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());
        assertEquals(team, screen.currentLaunchProfileForTest());
    }

    @Test
    void launchPanelSkipsDonorsWhoseMediaIsAbsent() {
        MasterTitleScreen screen = activeScreen();
        InputHandler input = new InputHandler();
        pressFrame(screen, input, GLFW_KEY_TAB);
        pressFrame(screen, input, GLFW_KEY_RIGHT);
        assertEquals("off", screen.currentLaunchProfileForTest().crossGameSource());
    }

    @Test
    void openLaunchPanelDelegatesInputUntilClosed() {
        MasterTitleScreen screen = activeScreen();
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_1, true);
        InputHandler input = new InputHandler();

        pressFrame(screen, input, GLFW_KEY_TAB);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());

        pressFrame(screen, input, GLFW_KEY_RIGHT);
        assertEquals("s2", screen.getSelectedGameId(), "game-select right input should be ignored while panel is open");
        assertEquals("s1", screen.currentLaunchProfileForTest().crossGameSource(),
                "right input should cycle the focused Game Setup row (Borrow from) instead");

        pressFrame(screen, input, GLFW_KEY_ENTER);
        assertFalse(screen.isGameSelected(), "confirm input should be ignored while panel is open");
    }

    @Test
    void cancellingLaunchPanelDoesNotSaveAndReturnsToNormalMasterTitleInput() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        TrackingStore store = new TrackingStore(config);
        MasterTitleScreen screen = new MasterTitleScreen(config, store);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        InputHandler input = new InputHandler();

        pressFrame(screen, input, GLFW_KEY_TAB);
        pressFrame(screen, input, GLFW_KEY_ESCAPE);

        assertFalse(screen.isLaunchConfigPanelOpenForTest());
        assertEquals(0, store.saved.size());

        pressFrame(screen, input, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
        pressFrame(screen, input, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
        assertFalse(screen.isGameSelected(), "down moves through the setup chips to the action bar");
        pressFrame(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected(), "Start is the first action");
        assertFalse(screen.isProgrammaticSelection());
    }

    @Test
    void logicalLeftRightNavigateActiveGameSelection() {
        MasterTitleScreen screen = activeScreen();
        InputHandler input = new InputHandler();

        input.setLogicalOverride(logicalPress(AbstractPlayableSprite.INPUT_RIGHT, 0, false));
        screen.update(input);
        assertEquals("s3k", screen.getSelectedGameId());

        input.setLogicalOverride(logicalPress(AbstractPlayableSprite.INPUT_LEFT, 0, false));
        screen.update(input);
        assertEquals("s2", screen.getSelectedGameId());
    }

    @Test
    void logicalBackOpensCancellableQuitBeforeAcceptCanEnterActions() {
        MasterTitleScreen screen = activeScreen();
        InputHandler input = new InputHandler();
        input.setLogicalOverride(logicalPress(0, InputActionMasks.ACTION_C, false));
        screen.update(input);
        assertFalse(screen.isGameSelected());
        input.setLogicalOverride(logicalPress(0, InputActionMasks.ACTION_A, false));
        screen.update(input);
        assertFalse(screen.isGameSelected());
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        screen.update(input);
        assertFalse(screen.isGameSelected(), "returning from Quit does not launch");
        input.setLogicalOverride(logicalPress(0, InputActionMasks.ACTION_A, false));
        screen.update(input);
        assertTrue(screen.isGameSelected(), "accept on the game card starts it");
        assertFalse(screen.isProgrammaticSelection());
    }

    @Test
    void selectEntryMarksProgrammaticSelection() {
        MasterTitleScreen screen = activeScreen();

        screen.selectEntry(MasterTitleScreen.GameEntry.SONIC_2);

        assertTrue(screen.isGameSelected());
        assertTrue(screen.isProgrammaticSelection());
    }

    private MasterTitleScreen activeScreen() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        MasterTitleScreen screen = new MasterTitleScreen(config, new TrackingStore(config));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        return screen;
    }

    private static void pressFrame(MasterTitleScreen screen, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        screen.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        screen.update(input);
    }

    private static boolean[] buttons(int... pressedButtons) {
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : pressedButtons) {
            buttons[button] = true;
        }
        return buttons;
    }

    private static final class FakeGamepadStateSource implements GamepadStateSource {
        private final List<DeviceState> devices = new ArrayList<>();

        void setDevices(DeviceState... devices) {
            this.devices.clear();
            this.devices.addAll(List.of(devices));
        }

        @Override
        public List<DeviceState> pollDevices() {
            return List.copyOf(devices);
        }
    }

    private static LogicalInputSnapshot logicalPress(int directionMask, int actionMask, boolean startPressed) {
        return LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(directionMask, directionMask, actionMask, actionMask, false, startPressed),
                PlayerInputState.neutral());
    }

    private static final class TrackingStore extends LaunchProfileStore {
        private final List<LaunchProfile> saved = new ArrayList<>();

        private TrackingStore(SonicConfigurationService configService) {
            super(configService);
        }

        @Override
        public void save(MasterTitleScreen.GameEntry entry, LaunchProfile profile) {
            saved.add(profile);
        }
    }
}
