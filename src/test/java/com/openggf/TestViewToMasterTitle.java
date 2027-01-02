package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.game.GameMode;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.game.MasterTitleEntry;
import com.openggf.game.MasterTitleScreen.GameEntry;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.MasterTitleLaunchCoordinator;
import com.openggf.game.launch.SuspendedSettings;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.GameServices;
import com.openggf.graphics.SpecialStageDisplayController;
import com.openggf.tests.TestEnvironment;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestViewToMasterTitle {
    private final boolean[] first = new boolean[BUTTON_DPAD_LEFT + 1];
    private final boolean[] second = new boolean[first.length];
    private final float[] axes = {0, 0, 0, 0, -1, -1};
    private long nanos;
    private final InputHandler input = new InputHandler(InputBindingFactory.standaloneSupplier(),
            () -> List.of(GamepadStateSource.DeviceState.connected(1, "Xbox", first, axes),
                    GamepadStateSource.DeviceState.connected(2, "DualSense", second, 0, 0)), () -> nanos);
    private boolean blocked;
    private int returns;
    private EscapeToMasterTitleController controller =
            new EscapeToMasterTitleController(() -> blocked, () -> returns++);

    private void tick(GameMode mode, int count) {
        tick(mode, count, 16_666_667L);
    }

    private void tick(GameMode mode, int count, long nanosPerStep) {
        input.pollPhysicalGamepads();
        for (int i = 0; i < count; i++) {
            nanos += nanosPerStep;
            input.refreshLogicalSnapshot();
            controller.update(mode, input);
            input.update();
        }
    }

    /** In a special stage a tap shows the next display, even while steering. Anything longer is on its way to the shelf. */
    @ParameterizedTest
    @CsvSource({"1, true, 3D_LOW, 0", "14, false, 3D_LOW, 0", "20, false, ORIGINAL, 0", "61, false, ORIGINAL, 1"})
    void aTapChangesTheSpecialStageDisplay(int ticks, boolean steering, String display, int left, @TempDir Path home) {
        var config = SonicConfigurationService.createStandalone(home);
        var displays = new SpecialStageDisplayController(config);
        first[BUTTON_DPAD_LEFT] = steering;
        input.pollPhysicalGamepads();
        for (int i = 0; i <= ticks + 5; i++) {
            first[BUTTON_BACK] = i < ticks;
            nanos += 16_666_667L;
            input.pollPhysicalGamepads();
            input.refreshLogicalSnapshot();
            displays.update(input, returns == 0 ? SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY : null);
            controller.update(GameMode.SPECIAL_STAGE, input);
            input.update();
        }
        assertEquals(display, config.getString(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY));
        assertEquals(left, returns);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void returningFromCardRestoresSavedTeamAndBorrowedMoves(boolean resume, @TempDir Path home) throws Exception {
        var config = SonicConfigurationService.createStandalone(home);
        var game = GameEntry.SONIC_1;
        var team = List.of("tails", "sonic");
        var moves = "s2,s1+charge=scd;steer=scd";
        // Distinct persisted values make every accidental override write observable.
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_DONATIONS, "s3k,s2");
        var saved = LaunchProfile.stockFor(game).withDonations(DonationPlan.parse(GameId.S1, team, moves));
        var store = new LaunchProfileStore(config);
        store.save(game, saved);
        var file = home.resolve("config.yaml");
        String yaml = Files.readString(file);
        var launch = new MasterTitleLaunchCoordinator(config);
        var card = new MasterTitleEntry.ModGame("infinite-sonic", "Infinite Sonic", "s1", false, Set.of("sonic"));
        launch.prepareModExit("s1", card);
        var solo = new GameplayLaunchRequest("s1", "sonic", List.of());
        assertEquals(solo, GameplayLaunchRequest.fromConfig(config, "s1"));
        assertEquals("", config.getString(SonicConfiguration.CROSS_GAME_DONATIONS));
        config.saveConfig();
        assertEquals(yaml, Files.readString(file));

        if (resume) {
            var parked = new AtomicReference<SuspendedSettings>();
            controller = new EscapeToMasterTitleController(() -> false,
                    () -> parked.set(SuspendedSettings.suspend(config)));
            first[BUTTON_BACK] = true;
            tick(GameMode.LEVEL, 61);
            assertNotNull(parked.get());
            assertEquals(saved, store.load(game));
            assertFalse(config.hasSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE));
            parked.get().resume(config, game, true);
            assertEquals(solo, GameplayLaunchRequest.fromConfig(config, "s1"));
            assertEquals("", config.getString(SonicConfiguration.CROSS_GAME_DONATIONS));
            config.saveConfig();
            assertEquals(yaml, Files.readString(file));
        }

        launch.returnToMasterTitle();
        for (var key : List.of(SonicConfiguration.MAIN_CHARACTER_CODE, SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                SonicConfiguration.CROSS_GAME_DONATIONS)) assertFalse(config.hasSessionOverride(key));
        launch.prepareExit("s1", false);
        assertEquals(new GameplayLaunchRequest("s1", "tails", List.of("sonic")),
                GameplayLaunchRequest.fromConfig(config, "s1"));
        assertEquals(moves, config.getString(SonicConfiguration.CROSS_GAME_DONATIONS));
        config.saveConfig();
        assertEquals(yaml, Files.readString(file));
        assertEquals(saved, new LaunchProfileStore(SonicConfigurationService.createStandalone(home)).load(game));
    }

    @Test
    void fastForwardCannotTurnATapIntoAReturnOrFillTheMeterEarly() {
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 90, 1_800_000);
        assertFalse(controller.visible());
        first[BUTTON_BACK] = false;
        tick(GameMode.LEVEL, 1);
        assertEquals(0, returns);

        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 125, 4_000_000);
        assertEquals(0.5, controller.progress());
        tick(GameMode.LEVEL, 125, 3_999_999);
        assertEquals(0, returns);
        tick(GameMode.LEVEL, 1, 125);
        assertEquals(1, returns);
    }

    @Test
    void escapeStillCountsStepsDuringFastForward() {
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        tick(GameMode.LEVEL, 60, 1_800_000);
        assertEquals(1, returns);
    }

    @Test
    void movementPastHalfwayOnEitherStickCancelsUntilReleaseButDriftDoesNot() {
        for (int axis = AXIS_LEFT_X; axis <= AXIS_RIGHT_Y; axis++) {
            first[BUTTON_BACK] = true;
            tick(GameMode.LEVEL, 30);
            axes[axis] = axis % 2 == 0 ? 0.51f : -0.51f;
            input.pollPhysicalGamepads();
            axes[axis] = 0;
            tick(GameMode.LEVEL, 65);
            assertEquals(0, returns, "axis " + axis);
            assertFalse(controller.visible());
            first[BUTTON_BACK] = false;
            tick(GameMode.LEVEL, 1);
        }
        axes[AXIS_LEFT_X] = 0.08f;
        axes[AXIS_RIGHT_Y] = -0.5f;
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 60);
        assertEquals(1, returns);
    }

    @Test
    void viewCompletesThroughTraceTeardownAndRestoresPlayerSettings() throws Exception {
        TestEnvironment.resetEngineOnly();
        var loop = new GameLoop(input);
        var saved = TraceReplaySessionBootstrap.snapshotGameplayConfig();
        var session = new TraceSessionLauncher(null, null, List.of(), null, saved);
        try {
            session.beginTitleCardPresentation(new TraceSessionLauncher.TitleCardPresentation() {
                @Override public boolean prepareLevel() { return true; }
                @Override public void enterTitleCard() { loop.setGameMode(GameMode.TITLE_CARD); }
            });
            var config = GameServices.configuration();
            var key = SonicConfiguration.S3K_SKIP_INTROS;
            config.setConfigValue(key, !config.getBoolean(key));
            assertNotEquals(saved.s3kSkipIntros(), config.getConfigValue(key));
            first[BUTTON_BACK] = true;
            input.pollPhysicalGamepads();
            for (int i = 1; i < 60; i++) {
                nanos += 16_666_667L;
                input.refreshLogicalSnapshot();
                loop.getEscapeToMasterTitleController().update(GameMode.TITLE_CARD, input);
                input.update();
            }
            assertSame(session, TraceSessionLauncher.active());
            nanos = 1_000_000_000L;
            long frame = InputHandlerInternalAccess.acknowledgedFrames(input);
            loop.step();
            assertNull(TraceSessionLauncher.active());
            assertEquals(saved.s3kSkipIntros(), config.getConfigValue(key));
            assertEquals(frame + 1, InputHandlerInternalAccess.acknowledgedFrames(input));
        } finally {
            if (TraceSessionLauncher.active() == session) session.requestEarlyExit();
            loop.closePresence();
            TestEnvironment.resetEngineOnly();
        }
    }

    @Test
    void secondaryPadUsesItsOwnPromptAndTheSameFadeGate() {
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 30);
        assertEquals(0.5, controller.progress());
        assertEquals("Share", controller.key());
        blocked = true;
        tick(GameMode.TITLE_CARD, 31);
        assertEquals(0, returns);
        blocked = false;
        tick(GameMode.TITLE_CARD, 20);
        assertEquals(1, returns);
        assertEquals(1, controller.progress());
    }

    @Test
    void aTapIsQuietAndBothKindsOfModInputStillSeeThePress() {
        tick(GameMode.MOD_SCENE, 1);
        first[BUTTON_BACK] = true;
        input.refreshLogicalSnapshot();
        controller.update(GameMode.MOD_SCENE, input);
        assertTrue(input.isGamepadBackButtonPressed());
        var physical = input.capturePhysicalInput();
        assertTrue(physical.buttonDown(1, BUTTON_BACK));
        assertTrue(physical.events().stream().anyMatch(event -> event.code() == BUTTON_BACK && event.pressed()));
        input.update();
        first[BUTTON_BACK] = false;
        tick(GameMode.MOD_SCENE, 1);
        assertFalse(controller.visible());
        assertEquals(0, returns);
    }

    @Test
    void evenAShortChordBetweenTicksCancelsUntilRelease() {
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 59);
        assertTrue(controller.visible());
        assertEquals("View", controller.key());
        first[BUTTON_RIGHT_THUMB] = true;
        input.pollPhysicalGamepads();
        first[BUTTON_RIGHT_THUMB] = false;
        input.pollPhysicalGamepads();
        tick(GameMode.LEVEL, 65);
        assertFalse(controller.visible());
        assertEquals(0, returns);
        first[BUTTON_BACK] = false;
        tick(GameMode.LEVEL, 1);
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 59);
        assertEquals(0, returns);
        tick(GameMode.LEVEL, 1);
        assertEquals(1, returns);
    }

    @Test
    void aChordOnOnePadCannotMaskAnotherPadsHoldOrRearmOnHandoff() {
        first[BUTTON_BACK] = true;
        first[BUTTON_A] = true;
        tick(GameMode.LEVEL, 1);
        first[BUTTON_A] = false;
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 30);
        assertEquals("Share", controller.key());
        assertEquals(0.5, controller.progress());
        second[BUTTON_BACK] = false;
        tick(GameMode.LEVEL, 65);
        assertEquals(0, returns);
        assertFalse(controller.visible());
    }

    @Test
    void buttonsOrTriggersHeldFirstAlsoCancel() {
        for (int button = 0; button <= BUTTON_DPAD_LEFT; button++) {
            if (button == BUTTON_BACK) continue;
            first[button] = true;
            first[BUTTON_BACK] = true;
            tick(GameMode.LEVEL, 1);
            first[button] = false;
            tick(GameMode.LEVEL, 60);
            first[BUTTON_BACK] = false;
            tick(GameMode.LEVEL, 1);
            assertEquals(0, returns, "button " + button);
        }
        axes[AXIS_RIGHT_TRIGGER] = 1;
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 1);
        axes[AXIS_RIGHT_TRIGGER] = -1;
        tick(GameMode.LEVEL, 60);
        assertEquals(0, returns);
    }

    @Test
    void noProgressCarriesBetweenDevicesOrIntoEscape() {
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 40);
        first[BUTTON_BACK] = false;
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 40);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        tick(GameMode.LEVEL, 40);
        assertEquals("Esc", controller.key());
        assertEquals(0, returns);
        tick(GameMode.LEVEL, 20);
        assertEquals(1, returns);
    }

    @Test
    void excludedModesAndSuppressedPadsCannotRunTheHold() {
        first[BUTTON_BACK] = true;
        for (var mode : List.of(GameMode.LEGAL_DISCLAIMER, GameMode.EDITOR, GameMode.MASTER_TITLE_SCREEN)) {
            tick(mode, 61);
            assertFalse(controller.visible());
        }
        InputHandlerInternalAccess.suppressGamepad(input, true);
        tick(GameMode.LEVEL, 61);
        assertEquals(0, returns);
    }
}
