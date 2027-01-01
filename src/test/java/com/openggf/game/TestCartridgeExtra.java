package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.ButtonPrompts.Button;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState.Action;
import com.openggf.control.ThreeButtonControls;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestCartridgeExtra {
    @TempDir Path dir;

    @ParameterizedTest
    @EnumSource(CartridgeExtra.Title.class)
    void desktopEntryKeepsModAndSetupSlotsAndReturnsToExtrasWithoutImporting(CartridgeExtra.Title title) {
        var hub = new MasterTitleScreen(SonicConfigurationService.createStandalone(dir));
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        hub.setTitleEntries(List.of("Sample"), (games, index) -> fail("Opened a registered entry"));
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        hub.setCartridgeFiles(path -> fail("The picker must open first"));
        assertEquals(List.of("Sample", UiMessages.text("menu.crackers.title"),
                UiMessages.text("menu.chaotix.title"), UiMessages.text("menu.setup.extras.entry")),
                hub.extrasRowsForTest().subList(0, 4));
        hub.openExtrasRowForTest(1 + title.ordinal());
        var input = new InputHandler();
        hub.update(input);
        assertTrue(hub.blocksGlobalShortcuts());
        assertFalse(hub.acceptsContentDrop());
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        hub.update(input);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_RELEASE);
        input.update();
        hub.update(input);
        assertTrue(hub.acceptsContentDrop());
        hub.openExtrasRowForTest(3);
        assertNotNull(hub.setupGuideForTest());
    }

    @Test void unboundKeyboardActionsArePlayableOnlyInsideTheThreeButtonSession() {
        var input = new InputHandler();
        var controls = new ThreeButtonControls(input);
        assertEquals("Space", controls.label(input, Button.A).orElseThrow());
        assertEquals("X", controls.label(input, Button.B).orElseThrow());
        assertEquals("C", controls.label(input, Button.C).orElseThrow());
        input.handleKeyEvent(GLFW_KEY_C, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        assertTrue(controls.read(input).actionHeld(Action.B));
        assertTrue(controls.read(input).actionHeld(Action.C));
        assertEquals(0, input.logical().player1().actionHeldMask());
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        assertEquals(0, controls.read(input).actionHeldMask());
    }

    @Test void localAlternativesLeaveCustomKeysAlone() {
        var config = SonicConfigurationService.createStandalone(dir);
        config.setConfigValue(SonicConfiguration.P1_A, GLFW_KEY_X);
        config.setConfigValue(SonicConfiguration.P1_C, GLFW_KEY_Z);
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var controls = new ThreeButtonControls(input);
        assertEquals("Z", controls.label(input, Button.C).orElseThrow());
        assertNotEquals("X", controls.label(input, Button.B).orElseThrow());
        input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_C, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        var pad = controls.read(input);
        assertTrue(pad.actionHeld(Action.A));
        assertFalse(pad.actionHeld(Action.B));
        assertFalse(pad.actionHeld(Action.C));
    }

    @Test void fixedLibraryCannotBrowseLocalCartridgesEvenIfTheHostHasFiles() {
        var hub = new MasterTitleScreen(SonicConfigurationService.createStandalone(dir));
        List<String> initial = hub.extrasRowsForTest();
        hub.setCartridgeFiles(path -> fail());
        hub.useFixedLibrary();
        hub.setCartridgeFiles(path -> fail());
        assertEquals(initial, hub.extrasRowsForTest());
    }

    @ParameterizedTest
    @EnumSource(CartridgeExtra.Title.class)
    @Timeout(10)
    void failedIdentityReturnsToTheChooserWithoutStartingOrRememberingTheFile(CartridgeExtra.Title title) throws Exception {
        var opened = new CountDownLatch(1);
        try (var extra = new CartridgeExtra(title, SonicConfigurationService.createStandalone(dir), path -> {
            opened.countDown();
            return new ByteArrayInputStream(new byte[10]);
        }, new InputHandler(), null, 426)) {
            var input = new InputHandler();
            extra.load(dir.resolve("blank.bin"));
            assertTrue(opened.await(5, TimeUnit.SECONDS));
            while (extra.selected() != null) {
                assertFalse(extra.update(input, null));
                Thread.onSpinWait();
            }
            assertFalse(extra.playing());
            input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
            assertTrue(extra.update(input, null));
        }
    }
}
