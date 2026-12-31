package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.SpeedSetup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static com.openggf.game.TestMasterTitleHub.press;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** The one-time speed step asks before anything else on the first start, and stays in Advanced. */
class TestMasterTitleSpeedSetup {
    /** Answers as a device which still needs the step. */
    private static final class Device implements SpeedSetup {
        boolean ask = true;
        Step step = Step.IDLE;
        @Override public boolean available() { return true; }
        @Override public boolean askNow() { return ask; }
        @Override public void decline() { ask = false; }
        @Override public void start() { ask = false; step = Step.WORKING; }
        @Override public void cancel() { step = Step.CANCELLED; }
        @Override public Step step() { return step; }
    }

    @TempDir Path directory;
    private final Device device = new Device();
    private MasterTitleScreen hub;

    @BeforeEach void open() { hub = hub(); }

    private MasterTitleScreen hub() {
        var screen = new MasterTitleScreen(SonicConfigurationService.createStandalone(directory));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        screen.setSetupGuideSession(new SetupGuideSession(false), -1);
        screen.setSpeedSetupForTest(device);
        return screen;
    }

    /** A new page waits until nothing is held. */
    private void openStartup() {
        hub.openStartupChildForTest();
        hub.update(new com.openggf.control.InputHandler());
    }

    @Test void theQuestionComesFirstAndTheGuideFollowsTheAnswer() {
        openStartup();
        assertNotNull(hub.speedPageForTest());
        assertNull(hub.setupGuideForTest());
        press(hub, GLFW_KEY_ESCAPE);
        assertFalse(device.ask, "Back means not now");
        assertNotNull(hub.speedPageForTest(), "and first says where to find it later");
        press(hub, GLFW_KEY_ENTER);
        assertNull(hub.speedPageForTest());
        assertNotNull(hub.setupGuideForTest());
        var later = hub();
        later.openStartupChildForTest();
        assertNull(later.speedPageForTest(), "a no is never asked again");
    }

    @Test void aPausedGameIsNeverInterrupted() {
        hub.setSuspendedGame(new MasterTitleEntry.Suspended(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                "Emerald Hill Zone, Act 1", true), 2, 2, new byte[16]);
        hub.openStartupChildForTest();
        assertNull(hub.speedPageForTest());
        assertTrue(device.ask, "the question waits for a start without a paused game");
    }

    @Test void advancedNamesTheEntryTheMessagePointsTo() {
        assertTrue(hub.toolLabelsForTest().contains(UiMessages.text("speed.title")));
        hub.setSpeedSetupForTest(null);
        assertFalse(hub.toolLabelsForTest().contains(UiMessages.text("speed.title")),
                "a device which is already fine never sees it");
    }

    @Test void aFailedAttemptReturnsToTheMenu() {
        openStartup();
        press(hub, GLFW_KEY_ENTER);
        assertEquals(SpeedSetup.Step.WORKING, device.step);
        device.step = SpeedSetup.Step.BLOCKED;
        press(hub, GLFW_KEY_ENTER);
        assertNull(hub.speedPageForTest());
        assertNotNull(hub.setupGuideForTest());
    }
}
