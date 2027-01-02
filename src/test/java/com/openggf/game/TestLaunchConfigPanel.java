package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.LaunchToggle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_3K;
import static com.openggf.game.launch.LaunchProfile.Row.DEBUG_TOOLS;
import static com.openggf.game.launch.LaunchProfile.Row.MAIN_CHARACTER;
import static com.openggf.game.launch.LaunchProfile.Row.REWIND;
import static com.openggf.game.launch.LaunchProfile.Row.SIDEKICK;
import static com.openggf.game.launch.LaunchProfile.Row.WIDESCREEN;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_S;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_W;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TestLaunchConfigPanel {

    @TempDir
    Path tempDir;

    @Test
    void upDownMoveThroughGroupedRowsAndWrap() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));

        assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest(), "Game Setup opens on Players: Borrow from");
        pressFrame(panel, input, GLFW_KEY_W);
        assertTrue(panel.isModsRowFocusedForTest(), "Up from the first row wraps to the Mods row");
        pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest());
        for (int i = 0; i < 3; i++) pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(REWIND, panel.selectedRowForTest(), "Team, Aspect ratio, then Rewind");
    }

    @Test
    void leftRightCycleSwitchesThroughDefaultOnAndOff() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(REWIND);

        assertEquals(LaunchToggle.DEFAULT, panel.currentProfileForTest().rewind());
        pressFrame(panel, input, GLFW_KEY_D);
        assertEquals(LaunchToggle.ON, panel.currentProfileForTest().rewind());
        pressFrame(panel, input, GLFW_KEY_D);
        assertEquals(LaunchToggle.OFF, panel.currentProfileForTest().rewind());
        pressFrame(panel, input, GLFW_KEY_D);
        assertEquals(LaunchToggle.DEFAULT, panel.currentProfileForTest().rewind());
        pressFrame(panel, input, GLFW_KEY_A);
        assertEquals(LaunchToggle.OFF, panel.currentProfileForTest().rewind());
    }

    @Test
    void backspaceResetsOnlyTheFocusedRow() {
        SonicConfigurationService config = configuredWasd();
        LaunchProfile changed = new LaunchProfile(true, "s1", true, "WIDE_16_9", "sonic", "none");
        LaunchConfigPanel panel = panel(config, changed, new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(REWIND);

        pressFrame(panel, input, GLFW_KEY_BACKSPACE);

        LaunchProfile result = panel.currentProfileForTest();
        assertEquals(LaunchToggle.DEFAULT, result.rewind(), "Backspace returns Rewind to the all-games value");
        assertEquals(LaunchToggle.ON, result.debugTools(), "other rows keep their overrides");
        assertEquals("WIDE_16_9", result.aspect());
        assertEquals("s1", result.crossGameSource());
    }

    @Test
    void constructorClampsCharacterRowsUnavailableFromCurrentDonor() {
        SonicConfigurationService config = configuredWasd();
        LaunchProfile invalid = new LaunchProfile(false, "s1", false, "global", "tails", "tails");

        LaunchConfigPanel panel = panel(config, invalid, new TrackingStore(config));

        assertEquals("sonic", panel.currentProfileForTest().mainCharacter());
        assertEquals("none", panel.currentProfileForTest().sidekick());
    }

    @Test
    void tabSavesAndEscapeLeavesAnUnchangedDraft() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel tabPanel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));

        pressFrame(tabPanel, input, GLFW_KEY_TAB);
        assertEquals(LaunchConfigPanel.Result.CLOSED, tabPanel.consumeResult());
        assertEquals(LaunchConfigPanel.Result.NONE, tabPanel.consumeResult());

        LaunchConfigPanel escapePanel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        pressFrame(escapePanel, input, GLFW_KEY_ESCAPE);
        assertEquals(LaunchConfigPanel.Result.CANCELLED, escapePanel.consumeResult());
    }

    @Test
    void escapeWithUnsavedChangesAsksSaveDiscardOrKeepEditing() {
        SonicConfigurationService config = configuredWasd();
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));

        LaunchConfigPanel save = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        save.focus(REWIND);
        pressFrame(save, input, GLFW_KEY_D);
        assertEquals(1, save.unsavedCount());
        pressFrame(save, input, GLFW_KEY_ESCAPE);
        assertTrue(save.isPromptOpenForTest());
        assertEquals(LaunchConfigPanel.Result.NONE, save.consumeResult());
        pressFrame(save, input, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.CLOSED, save.consumeResult(), "Save is the default choice");
        assertEquals(LaunchToggle.ON, save.currentProfileForTest().rewind());

        LaunchConfigPanel discard = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        discard.focus(REWIND);
        pressFrame(discard, input, GLFW_KEY_D);
        pressFrame(discard, input, GLFW_KEY_ESCAPE);
        pressFrame(discard, input, GLFW_KEY_D);
        pressFrame(discard, input, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.CANCELLED, discard.consumeResult());
        assertEquals(LaunchProfile.stockFor(SONIC_3K), discard.currentProfileForTest());

        LaunchConfigPanel keep = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        keep.focus(REWIND);
        pressFrame(keep, input, GLFW_KEY_D);
        pressFrame(keep, input, GLFW_KEY_ESCAPE);
        pressFrame(keep, input, GLFW_KEY_ESCAPE);
        assertFalse(keep.isPromptOpenForTest(), "Back from the prompt keeps editing");
        assertEquals(LaunchConfigPanel.Result.NONE, keep.consumeResult());
        assertEquals(LaunchToggle.ON, keep.currentProfileForTest().rewind());
    }

    @Test
    void dirtyDraftExposesSaveAfterModsAndCanRetryAFailedSave() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(REWIND);
        pressFrame(panel, input, GLFW_KEY_D);
        panel.focusMods();
        pressFrame(panel, input, GLFW_KEY_S);
        assertTrue(panel.isSaveFocusedForTest());
        pressFrame(panel, input, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
        assertFalse(panel.isPromptOpenForTest());
        panel.saveFailed();
        assertTrue(panel.isSaveFocusedForTest());
        assertEquals(LaunchToggle.ON, panel.currentProfileForTest().rewind());
        pressFrame(panel, input, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
    }

    @Test
    void revertingDraftRemovesSaveFromNavigation() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(REWIND);
        pressFrame(panel, input, GLFW_KEY_D);
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertEquals(0, panel.unsavedCount());
        panel.focusMods();
        pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest(), "Down from Mods wraps to the first row");
    }

    @Test
    void touchStepsAroundTheValueAndCanFocusALabelWithoutEditing() {
        SonicConfigurationService config = configuredWasd();
        var panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        var input = new InputHandler(InputBindingFactory.supplier(config));
        InputHandlerInternalAccess.noteTouch(input);
        int y = panel.rowY(LaunchConfigPanel.Item.REWIND) + 4;
        panel.update(input, new MenuInput.Pointer(28, y, true, true, false, 0));
        assertEquals(REWIND, panel.selectedRowForTest());
        assertEquals(LaunchToggle.DEFAULT, panel.currentProfileForTest().rewind());
        panel.update(input, new MenuInput.Pointer(300, y, true, true, false, 0));
        assertEquals(LaunchToggle.ON, panel.currentProfileForTest().rewind());
        panel.update(input, new MenuInput.Pointer(170, y, true, true, false, 0));
        assertEquals(LaunchToggle.DEFAULT, panel.currentProfileForTest().rewind());
    }

    @Test
    void gamepadCanReachAndActivateSaveChanges() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config), source);
        panel.focus(REWIND);
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        panel.focusMods();
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertTrue(panel.isSaveFocusedForTest());
        pressGamepadFrame(panel, input, source, org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A);
        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
    }

    @Test
    void gamepadDpadMovesRowsAndCyclesValues() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config), source);

        for (int i = 0; i < 3; i++) pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertEquals(REWIND, panel.selectedRowForTest());
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_UP);
        assertEquals(WIDESCREEN, panel.selectedRowForTest());
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals(LaunchToggle.ON, panel.currentProfileForTest().rewind());
        pressGamepadFrame(panel, input, source, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        assertEquals(LaunchToggle.DEFAULT, panel.currentProfileForTest().rewind());
    }

    @Test
    void gamepadBackButtonClosesWithClosedResult() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config), source);

        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(GLFW_GAMEPAD_BUTTON_BACK), 0f, 0f));
        input.refreshLogicalSnapshot();
        panel.update(input);

        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
    }

    @Test
    void closingLeavesSavingToTheOwner() {
        SonicConfigurationService config = configuredWasd();
        TrackingStore store = new TrackingStore(config);
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), store);
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));

        pressFrame(panel, input, GLFW_KEY_TAB);
        pressFrame(panel, input, GLFW_KEY_ESCAPE);

        assertEquals(0, store.saved.size(), "panel update should not save; owner consumes CLOSED and saves");
    }

    @Test
    void rowViewsShowInheritedValuesAndExperimentalAspects() {
        SonicConfigurationService config = configuredWasd();
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));

        List<LaunchConfigPanel.RowView> rows = panel.rowViews();
        assertIterableEquals(List.of("Borrow from", "Team", "Aspect ratio", "Rewind", "Debug tools", "Soundtrack",
                        "Knuckles intro"),
                rows.stream().map(LaunchConfigPanel.RowView::label).toList());
        assertEquals("Off", rows.get(0).value());
        assertEquals("Sonic + Tails", rows.get(1).value());
        assertEquals("Use global (16:9)", rows.get(2).value());
        assertEquals("Use global (On)", rows.get(3).value(), "Default shows the all-games value it follows");
        assertEquals("Use global (Off)", rows.get(4).value());
        assertEquals("Sonic 3&K", rows.get(5).value());
        assertEquals("Off", rows.getLast().value());

        LaunchConfigPanel pinned = panel(config,
                new LaunchProfile(LaunchToggle.OFF, "s2", LaunchToggle.ON, "ULTRA_21_9", "sonic", "tails"),
                new TrackingStore(config));
        List<LaunchConfigPanel.RowView> pinnedRows = pinned.rowViews();
        assertEquals("Sonic 2", pinnedRows.get(0).value());
        assertEquals("21:9", pinnedRows.get(2).value());
        assertTrue(pinnedRows.get(2).experimental());
        assertEquals("Off", pinnedRows.get(3).value());
        assertEquals("On", pinnedRows.get(4).value());
    }

    @Test
    void soundtrackIsASonic3kOnlyRowAndResetsIndependently() {
        var config = configuredWasd();
        var store = new LaunchProfileStore(config);
        for (var game : MasterTitleScreen.GameEntry.values()) {
            var panel = new LaunchConfigPanel(game, store.load(game), store, config, null, null);
            assertEquals(game == SONIC_3K, panel.focusableItemsForTest().contains(LaunchConfigPanel.Item.SOUNDTRACK));
        }
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var font = new RecordingFont();
        var panel = new LaunchConfigPanel(SONIC_3K, store.load(SONIC_3K), store, config, font, null);
        panel.focus(LaunchProfile.Row.SOUNDTRACK);
        pressFrame(panel, input, GLFW_KEY_A);
        assertEquals(1, panel.unsavedCount());
        assertEquals(List.of("Soundtrack", "Sonic 3&K -> Sonic 3"), panel.changeSummaryLines());
        assertEquals("Sonic 3", panel.rowViews().get(5).value());
        assertFalse(store.load(SONIC_3K).sonic3Music(), "The choice is a draft until saved");
        panel.render(320);
        assertEquals(71f, font.y("OPTIONS"));
        assertEquals(123f, font.y("Soundtrack"));
        assertEquals(148, panel.rowY(LaunchConfigPanel.Item.MODS));
        int bottom = 0;
        for (var item : panel.focusableItemsForTest()) {
            if (item == LaunchConfigPanel.Item.SAVE) continue;
            int[] box = panel.hitBox(item);
            assertTrue(box[1] >= bottom, item.label());
            bottom = box[1] + box[3];
        }
        assertTrue(bottom <= 163, "The last row must clear the description");
        panel.focus(REWIND);
        pressFrame(panel, input, GLFW_KEY_D);
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertTrue(panel.currentProfileForTest().sonic3Music());
        panel.focus(LaunchProfile.Row.SOUNDTRACK);
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertEquals(0, panel.unsavedCount());
        assertEquals(LaunchProfile.stockFor(SONIC_3K), panel.currentProfileForTest());
    }

    @Test
    void knucklesIntroIsASonic3kDraftChoiceThatExplainsWhenItPlays() {
        var config = configuredWasd();
        var store = new LaunchProfileStore(config);
        for (var game : MasterTitleScreen.GameEntry.values()) {
            var panel = new LaunchConfigPanel(game, store.load(game), store, config, null, null);
            assertEquals(game == SONIC_3K, panel.focusableItemsForTest().contains(LaunchConfigPanel.Item.KNUCKLES_INTRO));
        }
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var font = new RecordingFont();
        var panel = new LaunchConfigPanel(SONIC_3K, store.load(SONIC_3K), store, config, font, null);
        panel.focus(LaunchProfile.Row.KNUCKLES_INTRO);
        panel.render(320);
        assertEquals(136f, font.y("Knuckles intro"));
        String help = String.join(" ", font.texts);
        assertTrue(help.contains("new solo game") && help.contains("by the palm on Angel Island")
                        && help.contains("Press Start to skip the scene."),
                "The whole help fits its box on one page: " + help);

        pressFrame(panel, input, GLFW_KEY_D);
        assertEquals(1, panel.unsavedCount());
        assertEquals(List.of("Knuckles intro", "Off -> On"), panel.changeSummaryLines());
        assertFalse(store.load(SONIC_3K).knucklesIntro(), "The choice is a draft until saved");
        for (var row : List.of(REWIND, DEBUG_TOOLS, WIDESCREEN, LaunchProfile.Row.SOUNDTRACK,
                LaunchProfile.Row.CROSS_GAME, MAIN_CHARACTER)) {
            panel.focus(row);
            if (row != MAIN_CHARACTER) pressFrame(panel, input, GLFW_KEY_D); // Team opens its editor instead
            assertTrue(panel.currentProfileForTest().knucklesIntro(), "stepping " + row);
            pressFrame(panel, input, GLFW_KEY_BACKSPACE);
            assertTrue(panel.currentProfileForTest().knucklesIntro(), "resetting " + row);
        }
        assertEquals(1, panel.unsavedCount());
        store.save(SONIC_3K, panel.currentProfileForTest());
        assertTrue(new LaunchProfileStore(SonicConfigurationService.createStandalone(tempDir)).load(SONIC_3K).knucklesIntro());
        panel.focus(LaunchProfile.Row.KNUCKLES_INTRO);
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertEquals(LaunchProfile.stockFor(SONIC_3K), panel.currentProfileForTest());
    }

    @Test
    void translatedLeaveChoicesShareMeasuredBoundedInputGeometry() {
        String previous = com.openggf.i18n.UiMessages.locale().toLanguageTag();
        try {
            for (var language : com.openggf.i18n.UiMessages.languages()) {
                com.openggf.i18n.UiMessages.selectLanguage(language.tag());
                var buttons = LaunchConfigPanel.promptButtons(320);
                assertEquals(3, buttons.size());
                for (var button : buttons) {
                    assertTrue(button.x() >= 8, language.tag());
                    assertTrue(button.x() + button.width() <= 312, language.tag());
                    assertTrue(button.y() >= 77, language.tag());
                    assertTrue(button.y() + button.height() <= 198, language.tag());
                }
                for (int i = 1; i < buttons.size(); i++) {
                    var before = buttons.get(i - 1);
                    var after = buttons.get(i);
                    assertTrue(before.y() + before.height() <= after.y()
                            || before.x() + before.width() <= after.x(), language.tag());
                }
            }
        } finally {
            com.openggf.i18n.UiMessages.selectLanguage(previous);
        }
    }

    @Test
    void s3kPresetExplainsSaveSelectionAndAllowsOpeningTheTeamEditor() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = new LaunchConfigPanel(MasterTitleScreen.GameEntry.SONIC_2,
                new LaunchProfile(false, "s3k", false, "global", "knuckles", "tails"),
                new TrackingStore(config), config, null, null);
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));

        assertIterableEquals(List.of("Borrow from", "Team", "Aspect ratio", "Rewind", "Debug tools"),
                panel.rowViews().stream().map(LaunchConfigPanel.RowView::label).toList());
        assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest(), "the donor leads Players");
        pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(MAIN_CHARACTER, panel.selectedRowForTest());
        assertEquals("Chosen on the save screen", panel.rowViews().get(1).value());
        pressFrame(panel, input, GLFW_KEY_ENTER);
        pressFrame(panel, input, GLFW_KEY_ESCAPE);
        assertEquals(0, panel.unsavedCount(), "Looking at a preset does not convert it to custom");
        pressFrame(panel, input, GLFW_KEY_W);
        pressFrame(panel, input, GLFW_KEY_W);
        assertTrue(panel.isModsRowFocusedForTest());
    }

    @Test
    void enterOnModsRowAsksTheOwnerToOpenTheModManagerAndResumes() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.setEnabledMods(List.of("Widescreen+"));
        panel.focusMods();
        assertTrue(panel.isModsRowFocusedForTest());

        pressFrame(panel, input, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.OPEN_MODS, panel.consumeResult());
        panel.resumeAfterMods();
        pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest(), "the panel keeps working after the mod manager");
    }

    @Test
    void focusOpensOnTheRowAChipNamed() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        panel.focus(DEBUG_TOOLS);
        assertEquals(DEBUG_TOOLS, panel.selectedRowForTest());
        panel.focus(SIDEKICK);
        assertEquals(MAIN_CHARACTER, panel.selectedRowForTest(), "Both team chips land on Team");
    }

    @Test
    void enterOnAValueRowStepsItForward() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(DEBUG_TOOLS);
        pressFrame(panel, input, GLFW_KEY_ENTER);
        assertEquals(LaunchToggle.ON, panel.currentProfileForTest().debugTools());
        assertEquals(LaunchConfigPanel.Result.NONE, panel.consumeResult(), "Enter edits; it never closes Game Setup");
    }

    /**
     * Borrow from leads Players with its Team row
     * below it, on the same 13 px pitch and bottom as before: every row's label is drawn inside
     * its own pointer band, the bands do not overlap, and the captions sit between groups.
     */
    @Test
    void rowsDrawInReadingOrderInsideTheirOwnPointerBands() {
        SonicConfigurationService config = configuredWasd();
        for (LaunchProfile profile : List.of(LaunchProfile.stockFor(SONIC_3K),
                new LaunchProfile(false, "s3k", false, "global", "sonic", "tails"))) {
            RecordingFont font = new RecordingFont();
            LaunchConfigPanel panel = new LaunchConfigPanel(MasterTitleScreen.GameEntry.SONIC_2, profile,
                    new TrackingStore(config), config, font, null);
            panel.render(320);
            assertEquals(32f, font.y("PLAYERS"));
            assertEquals(71f, font.y("SCREEN"));
            assertEquals(97f, font.y("EXTRAS"));
            List<String> order = new ArrayList<>();
            List<int[]> boxes = new ArrayList<>();
            for (var item : panel.focusableItemsForTest()) {
                if (item == LaunchConfigPanel.Item.SAVE) continue;
                order.add(item.label());
                int rowY = panel.rowY(item);
                assertEquals(rowY + 1f, font.y(item.label()), item.label() + " drawn on its row");
                int[] box = panel.hitBox(item);
                assertTrue(box[1] <= rowY + 1 && rowY + 9 <= box[1] + box[3], item.label() + " inside its band");
                for (int[] other : boxes) assertTrue(box[1] >= other[1] + other[3], item.label() + " band overlaps the row above");
                boxes.add(box);
            }
            assertEquals(List.of("Borrow from", "Team", "Aspect ratio", "Rewind", "Debug tools", "Mods"), order);
            assertEquals(panel.rowY(LaunchConfigPanel.Item.BORROW) + 14f, font.y("Team"), "Team sits directly under its donor");
            assertEquals(135, panel.rowY(LaunchConfigPanel.Item.MODS));
            assertTrue(panel.rowY(LaunchConfigPanel.Item.MODS) + 10 < 163, "rows end above the description box");
        }
    }

    @Test
    void modTeamRowsShowNamesAndOwnersWithExactIdsOnFocus() {
        SonicConfigurationService config = configuredWasd();
        LaunchProfile profile = new LaunchProfile(false, "off", false, "global",
                "sample-team:lead", "sample-team:partner");
        LaunchProfileStore store = new LaunchProfileStore(config) {
            @Override
            public LaunchProfile sanitize(LaunchProfile profile, MasterTitleScreen.GameEntry entry) {
                return profile;
            }

            @Override
            public String characterName(String code, MasterTitleScreen.GameEntry entry) {
                return switch (code) {
                    case "sample-team:lead" -> "Runner";
                    case "sample-team:partner" -> "Flyer";
                    default -> super.characterName(code, entry);
                };
            }
        };
        RecordingFont font = new RecordingFont();
        LaunchConfigPanel panel = new LaunchConfigPanel(MasterTitleScreen.GameEntry.SONIC_1,
                profile, store, config, font, null);
        panel.render(320);
        assertEquals("Runner (mod: sample-team) + Flyer (mod: sample-team)", panel.rowViews().get(1).value());
        panel.focus(MAIN_CHARACTER);
        panel.render(320);
        assertTrue(font.texts.contains("Character ID: sample-team:lead"));
        panel.focus(SIDEKICK);
        panel.render(320);
        assertTrue(font.texts.contains("Character ID: sample-team:partner"));
    }

    @Test
    void sidekickEditorAddsAnOrderedTeamToTheGameSetupDraft() {
        SonicConfigurationService config = configuredWasd();
        var game = MasterTitleScreen.GameEntry.SONIC_2;
        var store = new TrackingStore(config);
        var original = LaunchProfile.stockFor(game);
        var font = new RecordingFont();
        var panel = new LaunchConfigPanel(game, original, store, config, font, null);
        var input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(SIDEKICK);

        pressFrame(panel, input, GLFW_KEY_ENTER);
        panel.render(320);
        assertTrue(font.texts.contains("+"));
        // Left wraps from the first card to Add. The character row then selects Sonic.
        keys(panel, input, GLFW_KEY_A, GLFW_KEY_ENTER, GLFW_KEY_A, GLFW_KEY_ESCAPE);
        assertEquals(original, panel.currentProfileForTest(), "Back discards editor changes");

        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_A, GLFW_KEY_ENTER, GLFW_KEY_A,
                GLFW_KEY_W, GLFW_KEY_W, GLFW_KEY_ENTER);
        assertEquals(List.of("tails", "sonic"), panel.currentProfileForTest().sidekickCodes());
        assertEquals(LaunchConfigPanel.Result.NONE, panel.consumeResult(), "Done returns to the unsaved draft");
        pressFrame(panel, input, GLFW_KEY_TAB);
        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
        assertEquals(List.of("tails", "sonic"), panel.currentProfileForTest().sidekickCodes());
    }

    private static void keys(LaunchConfigPanel panel, InputHandler input, int... keys) {
        for (int key : keys) pressFrame(panel, input, key);
    }

    @Test
    void teamCreatesMixedSourcesAndResetsOtherRowsIndependently() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_1;
        var store = new LaunchProfileStore(config);
        var panel = new LaunchConfigPanel(game, LaunchProfile.stockFor(game), store, config, null, null);
        // Tails defaults to S2. Add another member, choose Knuckles and finish the draft.
        keys(panel, input, GLFW_KEY_S, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_W,
                GLFW_KEY_D, GLFW_KEY_ENTER, GLFW_KEY_D, GLFW_KEY_TAB);
        var mixed = panel.currentProfileForTest();
        assertEquals(List.of("tails", "knuckles"), mixed.teamCodes());
        assertEquals("s2,s3k", mixed.donations().encode());
        assertEquals("off", store.load(game).crossGameSource());
        assertEquals("Tails S2 + Knuckles S3K", panel.rowViews().get(1).value());
        panel.focus(REWIND);
        keys(panel, input, GLFW_KEY_D, GLFW_KEY_BACKSPACE);
        assertEquals(mixed, panel.currentProfileForTest());
        panel.focus(LaunchProfile.Row.CROSS_GAME);
        keys(panel, input, GLFW_KEY_D, GLFW_KEY_A);
        assertEquals(mixed, panel.currentProfileForTest(), "Cycling back to Custom restores its slots");
        store.save(game, mixed);
        assertEquals(mixed, store.load(game));
        panel.focus(MAIN_CHARACTER);
        keys(panel, input, GLFW_KEY_BACKSPACE);
        panel.focus(LaunchProfile.Row.CROSS_GAME);
        keys(panel, input, GLFW_KEY_A);
        assertNull(panel.currentProfileForTest().donations(), "Resetting Team retires its custom draft");
    }

    @Test
    void soloDropDashNeedsNoDonorAndSurvivesTheSetupSaveBoundary() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_1;
        var original = LaunchProfile.stockFor(game);
        var store = new LaunchProfileStore(config);
        var font = new RecordingFont();
        var panel = new LaunchConfigPanel(game, original, store, config, font, null);
        panel.setTeamMedia(null, java.util.Set.of(GameId.S1));
        panel.focus(MAIN_CHARACTER);
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_D);
        panel.render(320);
        assertTrue(font.texts.contains("Special move"));
        assertTrue(font.texts.contains("Drop Dash"));
        assertTrue(font.texts.contains("Hold Space in the air. Dash on landing."), font.texts.toString());
        keys(panel, input, GLFW_KEY_D, GLFW_KEY_TAB);
        var homing = panel.currentProfileForTest().donations();
        assertEquals("s1+special=homing_attack", homing.encode());
        assertTrue(homing.donors().isEmpty());
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertEquals(original, panel.currentProfileForTest());
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_ESCAPE);
        assertEquals(original, panel.currentProfileForTest());

        InputHandlerInternalAccess.noteTouch(input);
        click(panel, input, 80, panel.rowY(LaunchConfigPanel.Item.TEAM) + 4);
        click(panel, input, 280, 151);
        click(panel, input, 260, 190);
        assertTrue(panel.changeSummaryLines().contains("Default -> Drop Dash"));
        assertEquals(original, store.load(game));
        keys(panel, input, GLFW_KEY_ESCAPE, GLFW_KEY_ENTER);
        assertEquals(LaunchConfigPanel.Result.CLOSED, panel.consumeResult());
        var saved = panel.currentProfileForTest();
        assertTrue(saved.donations().donors().isEmpty());
        assertEquals("s1+special=drop_dash", saved.donations().encode());
        store.save(game, saved);
        var fresh = SonicConfigurationService.createStandalone(tempDir);
        var reloaded = new LaunchProfileStore(fresh).load(game);
        assertEquals(saved, reloaded);
        new com.openggf.game.launch.LaunchProfileApplier(fresh).apply(reloaded, game);
        assertEquals(saved.donations(), DonationPlan.configured(GameId.S1, fresh));

        var reset = new LaunchConfigPanel(game, reloaded, store, config, null, null);
        reset.focus(MAIN_CHARACTER);
        pressFrame(reset, input, GLFW_KEY_BACKSPACE);
        assertEquals(original, reset.currentProfileForTest());
    }

    @Test
    void explicitShieldUsesS3kAndRestoresTheAdvancedOverrideOnDefault() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_1;
        var original = LaunchProfile.stockFor(game).withDonations(
                DonationPlan.parse(GameId.S1, List.of("sonic"), "s1+shield=s2"));
        var font = new RecordingFont();
        var panel = new LaunchConfigPanel(game, original, new TrackingStore(config), config, font, null);
        panel.focus(MAIN_CHARACTER);
        pressFrame(panel, input, GLFW_KEY_ENTER);
        click(panel, input, 280, 151);
        panel.render(320);
        assertTrue(font.texts.contains("Insta-Shield"));
        click(panel, input, 60, 190);
        font.texts.clear();
        panel.render(320);
        assertTrue(font.texts.contains("Moves"));
        assertFalse(font.texts.contains("Insta-Shield"));
        keys(panel, input, GLFW_KEY_ESCAPE, GLFW_KEY_TAB);
        var shield = panel.currentProfileForTest().donations();
        assertEquals("s1+shield=s2+special=insta_shield", shield.encode());
        assertEquals(java.util.Set.of(GameId.S3K), shield.donors());
        assertEquals(GameId.S3K, shield.members().getFirst().instaShield());
        assertEquals(shield, DonationPlan.parse(GameId.S1, shield.teamCodes(), shield.encode()));
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_A,
                GLFW_KEY_S, GLFW_KEY_ENTER);
        font.texts.clear();
        panel.render(320);
        assertTrue(font.texts.contains("Insta-Shield"));
        pressFrame(panel, input, GLFW_KEY_TAB);
        assertEquals(original, panel.currentProfileForTest());
    }

    @Test
    void padChangesOnlyTheSecondSonicsSpecialMoveAndKeepsItsDonors() {
        var config = configuredWasd();
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        var source = new FakeGamepadStateSource();
        var input = new InputHandler(InputBindingFactory.supplier(config), source);
        var team = List.of("sonic", "sonic");
        String raw = "s3k,s1+moves=s2+charge=scd+shield=s3k";
        var original = LaunchProfile.stockFor(SONIC_3K).withDonations(DonationPlan.parse(GameId.S3K, team, raw));
        var panel = panel(config, original, new TrackingStore(config));
        panel.focus(MAIN_CHARACTER);
        int confirm = org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
        for (int button : new int[] {confirm, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT,
                GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW_GAMEPAD_BUTTON_DPAD_DOWN,
                GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_DOWN,
                GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, confirm}) {
            pressGamepadFrame(panel, input, source, button);
        }
        var draft = panel.currentProfileForTest();
        assertEquals(raw + "+special=drop_dash", draft.donations().encode());
        assertEquals(List.of("2 · Special move", "Default -> Drop Dash"), panel.changeSummaryLines());
        assertEquals(DonationPlan.SpecialMove.ORIGINAL, draft.donations().members().getFirst().specialMove());
        assertEquals(DonationPlan.SpecialMove.DROP_DASH, draft.donations().members().getLast().specialMove());
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_D, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S,
                GLFW_KEY_ENTER, GLFW_KEY_ENTER, GLFW_KEY_TAB);
        assertEquals(original, panel.currentProfileForTest());
    }

    @Test
    void changesToOneOfTwoIdenticalCharactersShowUpInTheLeavePrompt() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var original = LaunchProfile.stockFor(SONIC_3K).withDonations(DonationPlan.parse(GameId.S3K,
                List.of("sonic", "sonic"), "s2,s2"));
        var panel = panel(config, original, new TrackingStore(config));
        panel.focus(MAIN_CHARACTER);
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_D, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_S,
                GLFW_KEY_ENTER, GLFW_KEY_D, GLFW_KEY_ESCAPE, GLFW_KEY_TAB);
        assertEquals("s2,s2+sprites=s3k", panel.currentProfileForTest().donations().encode());
        assertEquals(1, panel.unsavedCount());
        assertEquals(List.of("2 · Sprites", "S2 -> S3K"), panel.changeSummaryLines());
        pressFrame(panel, input, GLFW_KEY_ESCAPE);
        assertTrue(panel.isPromptOpenForTest());
    }

    @Test
    void movingAndRemovingACardPreservesEveryOtherSlotsOverrides() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var original = LaunchProfile.stockFor(SONIC_3K).withDonations(DonationPlan.parse(GameId.S3K,
                List.of("sonic", "sonic", "tails"), "s2+sound=s1,scd+sprites=s2,s3k+sprites=s2"));
        var panel = panel(config, original, new TrackingStore(config));
        panel.focus(MAIN_CHARACTER);
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_D);
        click(panel, input, 60, 190);
        click(panel, input, 60, 162); // Move the CD player to the front.
        click(panel, input, 60, 190);
        click(panel, input, 250, 162); // Remove the same player.
        click(panel, input, 260, 190);
        assertEquals(List.of("sonic", "tails"), panel.currentProfileForTest().teamCodes());
        assertEquals("s2+sound=s1,s3k+sprites=s2", panel.currentProfileForTest().donations().encode());
    }

    @Test
    void enteringKnucklesInSonic2StartsSoloAndStillAllowsCompanions() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_2;
        var service = new com.openggf.game.patch.ModuleResolutionService(
                com.openggf.game.session.BuiltInPatches.registrations(), com.openggf.game.patch.PatchEnablement.ALL_ENABLED,
                new com.openggf.game.patch.LogicalRomResolver(() -> new byte[0x200000]), config);
        var launch = service.prepareLaunch(com.openggf.game.patch.ModuleResolutionService.LaunchPolicy.STANDARD);
        var store = new LaunchProfileStore(config, service, launch);
        var panel = new LaunchConfigPanel(game, LaunchProfile.stockFor(game), store, config, null, null);
        panel.focus(MAIN_CHARACTER);
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_A, GLFW_KEY_TAB);
        assertEquals(List.of("knuckles"), panel.currentProfileForTest().teamCodes());
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_D, GLFW_KEY_ENTER, GLFW_KEY_TAB);
        assertEquals(List.of("knuckles", "tails"), panel.currentProfileForTest().teamCodes());
        var base = GameModuleRegistry.createStockModule(GameId.S2);
        var applier = new com.openggf.game.launch.LaunchProfileApplier(config);
        applier.apply(panel.currentProfileForTest(), game, store);
        var request = com.openggf.game.patch.GameplayLaunchRequest.fromConfig(config, "s2");
        assertNotSame(base, service.resolveForLaunch(launch, base, request));

        // An explicitly selected S3&K player must not activate the host patch.
        keys(panel, input, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_TAB);
        assertEquals("s3k,s2", panel.currentProfileForTest().donations().encode());
        applier.apply(panel.currentProfileForTest(), game, store);
        assertSame(base, service.resolveForLaunch(launch, base, request));
    }

    @Test
    void anExplicitHostSpeedSurvivesEditingTheTeamAndCanBeResetToAutomatic() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_1;
        var profile = LaunchProfile.stockFor(game).withDonations(
                DonationPlan.parse(GameId.S1, List.of("sonic"), "s1+charge=scd"));
        var panel = new LaunchConfigPanel(game, profile, new TrackingStore(config), config, null, null);
        panel.setTeamMedia(null, java.util.Set.of(GameId.S1, GameId.SCD));
        // The team page has a dedicated special-move row and three footer buttons.
        for (int key : new int[]{GLFW_KEY_A, GLFW_KEY_D}) {
            click(panel, input, 178, 181); // portrait strip
            click(panel, input, 150, 190); // Gameplay
            keys(panel, input, key, GLFW_KEY_ESCAPE);
            click(panel, input, 260, 190); // Done
            assertEquals(key == GLFW_KEY_A ? "s1+charge=scd;speed=s1" : "s1+charge=scd",
                    panel.currentProfileForTest().donations().encode());
        }
        click(panel, input, 178, 181);
        click(panel, input, 150, 190);
        keys(panel, input, GLFW_KEY_A, GLFW_KEY_ESCAPE);
        click(panel, input, 280, 151); // Drop Dash
        click(panel, input, 260, 190);
        var selected = panel.currentProfileForTest().donations();
        assertEquals("s1+charge=scd+special=drop_dash;speed=s1", selected.encode());
        assertEquals(selected, DonationPlan.parse(GameId.S1, List.of("sonic"), selected.encode()));
    }

    @Test
    void pointerCanChooseSharedRulesAndReturnToTheDraftWithoutATeamChange() {
        var config = configuredWasd();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var game = MasterTitleScreen.GameEntry.SONIC_1;
        var panel = new LaunchConfigPanel(game, LaunchProfile.stockFor(game), new TrackingStore(config), config, null, null);
        panel.setTeamMedia(null, java.util.Set.of(GameId.S1, GameId.S3K));
        click(panel, input, 178, 181); // portrait strip
        click(panel, input, 150, 190); // gameplay
        click(panel, input, 280, 40);
        click(panel, input, 280, 70);
        click(panel, input, 280, 100);
        pressFrame(panel, input, GLFW_KEY_ESCAPE);
        click(panel, input, 260, 190);
        var draft = panel.currentProfileForTest();
        assertEquals("s1;speed=s3k;steer=s3k;save=s3k", draft.donations().encode());
        assertEquals("sonic", draft.mainCharacter());
        assertEquals("none", draft.sidekick());
        panel.focus(LaunchProfile.Row.MAIN_CHARACTER);
        pressFrame(panel, input, GLFW_KEY_BACKSPACE);
        assertEquals(draft, panel.currentProfileForTest(), "Resetting the roster keeps the shared rules");
    }

    private static void click(LaunchConfigPanel panel, InputHandler input, int x, int y) {
        panel.update(input, new MenuInput.Pointer(x, y, true, true, false, 0));
    }

    private static final class RecordingFont extends com.openggf.graphics.PixelFont {
        final List<String> texts = new ArrayList<>();
        final List<Float> ys = new ArrayList<>();
        @Override public void beginMegaBatch() { }
        @Override public void endMegaBatch() { }
        @Override public void drawText(String text, float x, float y, float scale, float r, float g, float b, float a) {
            texts.add(text); ys.add(y);
        }
        float y(String text) {
            int i = texts.indexOf(text);
            if (i < 0) throw new AssertionError(text + " not drawn: " + texts);
            return ys.get(i);
        }
    }

    private SonicConfigurationService configuredWasd() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.UP, GLFW_KEY_W);
        config.setConfigValue(SonicConfiguration.DOWN, GLFW_KEY_S);
        config.setConfigValue(SonicConfiguration.LEFT, GLFW_KEY_A);
        config.setConfigValue(SonicConfiguration.RIGHT, GLFW_KEY_D);
        return config;
    }

    @Test
    void changingBorrowFromKeepsTheFocusOnBorrowFrom() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = new LaunchConfigPanel(MasterTitleScreen.GameEntry.SONIC_2,
                LaunchProfile.stockFor(MasterTitleScreen.GameEntry.SONIC_2), new TrackingStore(config), config, null, null);
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(LaunchProfile.Row.CROSS_GAME);

        boolean sawTeam = false;
        for (int i = 0; i < 4; i++) {
            pressFrame(panel, input, GLFW_KEY_D);
            sawTeam |= panel.currentProfileForTest().usesS3kDataSelectCharacters();
            assertEquals(LaunchProfile.Row.CROSS_GAME, panel.selectedRowForTest(),
                    "donor " + panel.currentProfileForTest().crossGameSource() + " keeps the focus on Borrow from");
        }
        assertTrue(sawTeam, "the cycle reaches the S3K preset");
        pressFrame(panel, input, GLFW_KEY_S);
        assertEquals(MAIN_CHARACTER, panel.selectedRowForTest(), "Down from Borrow from reaches the character it sets");
    }

    @Test
    void unsavedPromptNamesOldAndNewValuesForEachChangedRow() {
        SonicConfigurationService config = configuredWasd();
        LaunchConfigPanel panel = panel(config, LaunchProfile.stockFor(SONIC_3K), new TrackingStore(config));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        panel.focus(REWIND);
        pressFrame(panel, input, GLFW_KEY_D);
        List<String> changes = panel.changeSummaryLines();
        assertEquals("Rewind", changes.getFirst());
        assertTrue(changes.stream().anyMatch(line -> line.contains(" -> ")), changes.toString());
        pressFrame(panel, input, GLFW_KEY_D);
        assertTrue(panel.changeSummaryLines().stream().anyMatch(line -> line.toLowerCase().contains("off")));
    }

    private static LaunchConfigPanel panel(SonicConfigurationService config,
                                           LaunchProfile profile,
                                           LaunchProfileStore store) {
        return new LaunchConfigPanel(SONIC_3K, profile, store, config, null, null);
    }

    private static void pressFrame(LaunchConfigPanel panel, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        panel.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        input.refreshLogicalSnapshot();
        panel.update(input);
    }

    private static void pressGamepadFrame(
            LaunchConfigPanel panel, InputHandler input, FakeGamepadStateSource source, int gamepadButton) {
        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(gamepadButton), 0f, 0f));
        input.refreshLogicalSnapshot();
        panel.update(input);
        source.setDevices(GamepadStateSource.DeviceState.connected(0, "pad", buttons(), 0f, 0f));
        input.refreshLogicalSnapshot();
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

    private static final class TrackingStore extends LaunchProfileStore {
        private final List<SavedProfile> saved = new ArrayList<>();

        private TrackingStore(SonicConfigurationService configService) {
            super(configService);
        }

        @Override
        public void save(MasterTitleScreen.GameEntry entry, LaunchProfile profile) {
            saved.add(new SavedProfile(entry, profile));
        }
    }

    private record SavedProfile(MasterTitleScreen.GameEntry entry, LaunchProfile profile) {
    }
}
