package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestCrackersExtra {
    @TempDir Path dir;

    @Test void desktopEntryKeepsModAndSetupSlotsAndReturnsToExtrasWithoutImporting() {
        var hub = new MasterTitleScreen(SonicConfigurationService.createStandalone(dir));
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        hub.setTitleEntries(List.of("Sample"), (games, index) -> fail("Opened a registered entry"));
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        hub.setCartridgeFiles(path -> fail("The picker must open first"));
        assertEquals(List.of("Sample", UiMessages.text("menu.crackers.title"), UiMessages.text("menu.setup.extras.entry")),
                hub.extrasRowsForTest().subList(0, 3));
        hub.openExtrasRowForTest(1);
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
        hub.openExtrasRowForTest(2);
        assertNotNull(hub.setupGuideForTest());
    }

    @Test void fixedLibraryCannotBrowseLocalCartridgesEvenIfTheHostHasFiles() {
        var hub = new MasterTitleScreen(SonicConfigurationService.createStandalone(dir));
        List<String> initial = hub.extrasRowsForTest();
        hub.setCartridgeFiles(path -> fail());
        hub.useFixedLibrary();
        hub.setCartridgeFiles(path -> fail());
        assertEquals(initial, hub.extrasRowsForTest());
    }

    @Test @Timeout(10)
    void failedIdentityReturnsToTheChooserWithoutStartingOrRememberingTheFile() throws Exception {
        var opened = new CountDownLatch(1);
        try (var extra = new CrackersExtra(SonicConfigurationService.createStandalone(dir), path -> {
            opened.countDown();
            return new ByteArrayInputStream(new byte[10]);
        }, new InputHandler(), null, 400)) {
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
