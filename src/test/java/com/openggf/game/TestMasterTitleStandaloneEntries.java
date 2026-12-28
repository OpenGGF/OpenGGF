package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.launch.LaunchProfileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMasterTitleStandaloneEntries {
    @TempDir Path tempDir;

    @Test
    void gridStartsAnOffShelfCardAndPinsSurviveReloadButNeverSupplyMissingMods() {
        var config = SonicConfigurationService.createStandalone(tempDir);
        var entries = new ArrayList<MasterTitleEntry>();
        entries.add(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2));
        for (int i = 0; i < 16; i++) entries.add(new MasterTitleEntry.ModGame("mod-" + i, "Mod " + i, "any", true, java.util.Set.of()));
        var screen = new MasterTitleScreen(config, new LaunchProfileStore(config), entries);
        var launched = new ArrayList<String>();
        screen.setModTitleOpener(launched::add);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        assertEquals(5, screen.entriesForTest().size());
        press(screen, GLFW_KEY_L);
        press(screen, GLFW_KEY_PAGE_DOWN);
        assertEquals("mod-11", screen.getSelectedGameId());
        press(screen, GLFW_KEY_TAB);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(launched.isEmpty());
        press(screen, GLFW_KEY_UP);
        press(screen, GLFW_KEY_ENTER);
        assertEquals(List.of("mod-11"), launched);
        var saved = new TitleGameLibrary(SonicConfigurationService.createStandalone(tempDir));
        saved.catalog(entries);
        assertTrue(saved.kept(entries.get(12)));
        assertTrue(saved.shelf().contains(entries.get(12)));
        saved.catalog(entries.subList(0, 1));
        assertEquals(List.of(entries.getFirst()), saved.shelf());
    }

    @Test
    void entryListIsDefensivelyCopiedAndDrivesSelection() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        List<MasterTitleEntry> supplied = new ArrayList<>(List.of(
                new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                new MasterTitleEntry.Standalone("sample-game", "Sample Game", false)));
        MasterTitleScreen screen = new MasterTitleScreen(
                config, new LaunchProfileStore(config), supplied);
        supplied.clear();

        assertEquals(2, screen.entriesForTest().size());
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        press(screen, GLFW_KEY_RIGHT);
        assertEquals("sample-game", screen.getSelectedGameId());
    }

    @Test
    void standaloneChooserReturnsTypedNewGameLaunch() {
        MasterTitleScreen screen = standaloneScreen(false);

        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.isGameSelected(), "Start opens the standalone action chooser");
        assertEquals(List.of(MasterTitleEntry.Action.NEW_GAME), screen.standaloneActionsForTest());

        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected());
        assertEquals(new MasterTitleEntry.Launch(
                new MasterTitleEntry.Standalone("sample-game", "Sample Game", false),
                MasterTitleEntry.Action.NEW_GAME), screen.getSelectedLaunch());
    }

    @Test
    void standaloneChooserOffersContinueOnlyWhenSnapshotWasValid() {
        MasterTitleScreen screen = standaloneScreen(true);

        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_ENTER);
        assertEquals(List.of(MasterTitleEntry.Action.NEW_GAME, MasterTitleEntry.Action.CONTINUE),
                screen.standaloneActionsForTest());
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_ENTER);

        assertEquals(MasterTitleEntry.Action.CONTINUE, screen.getSelectedLaunch().action());
    }

    @Test
    void tabLaunchConfigurationIsStockOnly() {
        MasterTitleScreen screen = standaloneScreen(true);

        press(screen, GLFW_KEY_TAB);

        assertFalse(screen.isLaunchConfigPanelOpenForTest());
    }

    private MasterTitleScreen standaloneScreen(boolean canContinue) {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        MasterTitleScreen screen = new MasterTitleScreen(config, new LaunchProfileStore(config), List.of(
                new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                new MasterTitleEntry.Standalone("sample-game", "Sample Game", canContinue)));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setSelectedIndexForTest(1);
        return screen;
    }

    private static void press(MasterTitleScreen screen, int key) {
        InputHandler input = new InputHandler();
        input.handleKeyEvent(key, GLFW_PRESS);
        screen.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        screen.update(input);
    }
}
