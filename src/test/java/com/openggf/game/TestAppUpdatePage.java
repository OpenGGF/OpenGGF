package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource.DeviceState;
import com.openggf.control.InputHandler;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.AppUpdates;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.game.TestMasterTitleHub.press;
import static com.openggf.platform.AppUpdates.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestAppUpdatePage {
    @TempDir Path directory;
    private final Updates updates = new Updates();
    private MasterTitleScreen hub;
    private SonicConfigurationService config;

    static final class Updates implements AppUpdates {
        Step step = Step.AVAILABLE;
        Mode mode = Mode.ASK;
        boolean notice = true;
        boolean newLine;
        Highlights highlights = Highlights.NONE;
        int downloads;

        @Override public Status status() {
            return new Status(mode, step, "0.9.20270101.1", switch (step) {
                case DOWNLOADING, READY, AVAILABLE -> newLine ? "0.10.20271231" : "0.9.20270102.1";
                default -> "";
            }, newLine, 154_930_985, 67, highlights);
        }
        @Override public void setMode(Mode next) { mode = next; }
        @Override public void check() { step = Step.CHECKING; }
        @Override public void download() { downloads++; step = Step.DOWNLOADING; }
        @Override public void cancel() { step = Step.AVAILABLE; }
        @Override public boolean takeNotice() {
            if (!notice || step != Step.AVAILABLE) return false;
            notice = false;
            return true;
        }
    }

    @BeforeEach void setup() {
        config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        hub = new MasterTitleScreen(config);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        hub.setPointerMapperForTest((x, y) -> new int[]{x.intValue(), y.intValue(), 1});
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        assertFalse(hub.extrasRowsForTest().contains(UiMessages.text("updates.title")));
        hub.setAppUpdates(updates);
    }

    private void open() {
        int index = hub.extrasRowsForTest().indexOf(UiMessages.text("updates.title"));
        assertTrue(index >= 0);
        hub.openExtrasRowForTest(index);
        hub.update(new InputHandler());
        assertNotNull(hub.updatePageForTest());
    }

    @Test void offerDoesNotConsumeAQuitRequestFromTheShelf() {
        press(hub, GLFW_KEY_ESCAPE);
        assertTrue(hub.isQuitPromptOpenForTest());
        assertNull(hub.updatePageForTest());
        assertTrue(updates.notice);
    }

    @Test void offerDefaultsToLaterAndRemainsReachableInExtras() {
        hub.update(new InputHandler());
        assertNotNull(hub.updatePageForTest());
        assertTrue(hub.blocksGlobalShortcuts());
        assertFalse(hub.acceptsContentDrop());
        hub.update(new InputHandler());
        press(hub, GLFW_KEY_ENTER);
        assertNull(hub.updatePageForTest());
        assertEquals(0, updates.downloads);
        open();
        press(hub, GLFW_KEY_ENTER);
        assertEquals(1, updates.downloads);
        assertEquals(Step.DOWNLOADING, updates.step);
        press(hub, GLFW_KEY_ESCAPE);
        assertNull(hub.updatePageForTest());
        assertEquals(Step.DOWNLOADING, updates.step);
    }

    @Test void readingTheOfferIsSeparateFromDownloadingOrQuitting() {
        updates.highlights = new Highlights("Choose which soundtrack to play.\n\n- A longer example.".repeat(20), 1, 0, 2);
        hub.update(new InputHandler());
        hub.update(new InputHandler());
        press(hub, GLFW_KEY_ENTER);
        assertNull(hub.updatePageForTest(), "The launch offer still defaults to Not now");
        assertEquals(0, updates.downloads);
        open();
        press(hub, GLFW_KEY_ENTER); // What's new
        press(hub, GLFW_KEY_RIGHT);
        press(hub, GLFW_KEY_ESCAPE);
        assertNotNull(hub.updatePageForTest(), "Back from the notes returns to the offer");
        assertEquals(0, updates.downloads);
        press(hub, GLFW_KEY_DOWN);
        press(hub, GLFW_KEY_ENTER);
        assertEquals(1, updates.downloads);
        assertEquals(Step.DOWNLOADING, updates.step);
        press(hub, GLFW_KEY_DOWN); // Wrap from Back to What's new.
        press(hub, GLFW_KEY_ENTER);
        updates.step = Step.READY;
        press(hub, GLFW_KEY_ENTER);
        assertNotNull(hub.updatePageForTest());
        assertFalse(hub.isQuitPromptOpenForTest());
        assertFalse(hub.consumeQuitRequest());
        assertEquals(Step.READY, updates.step);
    }

    @Test void changingPolicyTakesAnExplicitChoice() {
        open();
        press(hub, GLFW_KEY_DOWN);
        press(hub, GLFW_KEY_ENTER);
        press(hub, GLFW_KEY_DOWN);
        press(hub, GLFW_KEY_ESCAPE);
        assertEquals(Mode.ASK, updates.mode);
        press(hub, GLFW_KEY_ENTER);
        press(hub, GLFW_KEY_DOWN);
        press(hub, GLFW_KEY_ENTER);
        assertEquals(Mode.AUTOMATIC, updates.mode);
        assertEquals(0, updates.downloads);
    }

    @Test void changingTheButtonBeneathAClickNeverGrantsPermission() {
        updates.step = Step.CHECKING;
        open();
        var input = new InputHandler();
        input.handleMouseMove(160, 135);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        updates.step = Step.AVAILABLE;
        hub.update(input);
        assertEquals(0, updates.downloads);
        input.update();
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
        hub.update(input);
        input.update();
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        hub.update(input);
        assertEquals(1, updates.downloads);
    }

    @Test void controllerCanChooseAndExitStillNeedsTheOrdinaryQuitConfirmation() {
        updates.step = Step.READY;
        open();
        var buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        var input = new InputHandler(InputBindingFactory.supplier(config),
                () -> List.of(DeviceState.connected(0, "Xbox pad", buttons.clone(), 0, 0)));
        input.refreshLogicalSnapshot();
        input.update();
        for (int button : new int[]{GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW_GAMEPAD_BUTTON_A}) {
            for (boolean down : List.of(true, false)) {
                buttons[button] = down;
                input.refreshLogicalSnapshot();
                hub.update(input);
                input.update();
            }
        }
        assertTrue(hub.isQuitPromptOpenForTest());
        assertFalse(hub.consumeQuitRequest());
        press(hub, GLFW_KEY_ESCAPE);
        assertEquals(Step.READY, updates.step);
    }

    @Test void aSuspendedGameKeepsFocusAndHasNoUpdateQuitShortcut() {
        hub.setSuspendedGame(new MasterTitleEntry.Suspended(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                "Emerald Hill Zone, Act 1", true), 2, 2, new byte[16]);
        hub.update(new InputHandler());
        assertNull(hub.updatePageForTest());
        assertTrue(updates.notice);
        updates.step = Step.READY;
        open();
        press(hub, GLFW_KEY_UP);
        press(hub, GLFW_KEY_ENTER);
        assertFalse(hub.isQuitPromptOpenForTest());
        assertEquals(Step.AVAILABLE, updates.step);
    }
}
