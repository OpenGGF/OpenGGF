package com.openggf.game;

import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.InputBindingFactory;
import com.openggf.control.InputHandler;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.media.SyntheticProgramDisc;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The setup guide driven through the real menu input path, keyboard and controller, with settings checked in
 * the configuration file the guide wrote. The library is fixed per test, so the worktree's ROMs never leak in.
 */
class TestMenuSetupGuide {
    @TempDir Path dir;

    private final Map<String, Path> available = new HashMap<>();
    private boolean online = true;
    private int libraryChanges;

    private SetupGuideLibrary.Current library(SonicConfigurationService config) {
        return new SetupGuideLibrary.Current() {
            @Override public boolean available(SetupGuideLibrary.Game g) { return available.containsKey(g.id()); }
            @Override public Optional<Path> file(SetupGuideLibrary.Game g) { return Optional.ofNullable(available.get(g.id())); }
        };
    }

    private MenuSetupGuide guide(SonicConfigurationService config, SetupGuideSession session, boolean reentry) {
        return new MenuSetupGuide(config, session, new MenuSetupGuide.Host() {
            @Override public MenuSetupGuide.OnlineRacing onlineRacing() {
                return online ? MenuSetupGuide.OnlineRacing.READY : MenuSetupGuide.OnlineRacing.ABSENT;
            }
            @Override public void libraryChanged() { libraryChanges++; }
        }, reentry, this::library);
    }

    @AfterEach void restoreEnglish() { UiMessages.selectLanguage("en"); }

    private SonicConfigurationService config() { return SonicConfigurationService.createStandalone(dir); }
    private SonicConfigurationService saved() { return SonicConfigurationService.createStandalone(dir); }

    private static void key(MenuSetupGuide guide, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        guide.update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.refreshLogicalSnapshot();
        guide.update(input);
        input.update();
    }

    private InputHandler keyboard(SonicConfigurationService config) {
        return new InputHandler(InputBindingFactory.supplier(config), List::of);
    }

    /** Confirms the preselected language, the guide's first step, and lands on the games page. */
    private static void keepLanguage(MenuSetupGuide guide, InputHandler input) {
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step(), "the guide opens on Select Language");
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
    }

    /** Moves the language list down to {@code tag}. */
    private static void focusLanguage(MenuSetupGuide guide, InputHandler input, String tag) {
        for (int i = 0; i <= UiMessages.languages().size() && !guide.focusedLanguageForTest().equals(tag); i++)
            key(guide, input, GLFW_KEY_DOWN);
        assertEquals(tag, guide.focusedLanguageForTest());
    }

    @Test void aFreshPlayerWithAGameReachesPlayInFourPressesWithBalancedSaved() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        assertEquals(2, guide.focus(), "Continue is focused when a game is ready");
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.STYLE, guide.step());
        assertEquals(List.of(SetupGuidePreset.STOCK, SetupGuidePreset.BALANCED, SetupGuidePreset.ENHANCED,
                SetupGuidePreset.MULTIPLAYER), guide.styles(), "a fresh install has no Keep row");
        assertEquals(SetupGuidePreset.BALANCED, guide.styles().get(guide.focus()), "Balanced is the default");
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.READY, guide.step(), "a fresh install applies without a diff prompt");
        assertNull(guide.outcome(), "nothing is final before Play");
        assertEquals("", saved().getString(SonicConfiguration.SETUP_GUIDE), "the style is held until the guide finishes");
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "s2"), guide.outcome());
        var file = saved();
        assertEquals("WIDE_16_9", file.getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals("NATIVE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
        assertEquals(SetupGuidePreset.DONE, file.getString(SonicConfiguration.SETUP_GUIDE));
    }

    @Test void skippingAsksFirstAndKeepsEverythingButTheGuideState() {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step());
        key(guide, input, GLFW_KEY_ESCAPE);
        assertTrue(guide.promptOpen(), "Back on the first step, Select Language, asks before skipping");
        key(guide, input, GLFW_KEY_ESCAPE);
        assertFalse(guide.promptOpen(), "Back on the prompt keeps setting up");
        assertNull(guide.outcome());
        assertEquals("", saved().getString(SonicConfiguration.SETUP_GUIDE));
        key(guide, input, GLFW_KEY_ESCAPE);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Exit.SKIPPED, guide.outcome().exit());
        var file = saved();
        assertEquals(SetupGuidePreset.SKIPPED, file.getString(SonicConfiguration.SETUP_GUIDE));
        assertEquals("NATIVE_4_3", file.getString(SonicConfiguration.DISPLAY_ASPECT));
    }

    @Test void anUpgradeKeepsSettingsByDefaultAndAppliesAPresetOnlyAfterTheDiffIsAccepted() throws Exception {
        available.put("s1", dir.resolve("s1.gen"));
        var config = config();
        ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_INTERPOLATION, true));
        var guide = guide(config, new SetupGuideSession(true), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(SetupGuidePreset.KEEP, guide.styles().getFirst());
        assertEquals(SetupGuidePreset.KEEP, guide.styles().get(guide.focus()), "Keep my settings is the default");
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertTrue(guide.promptOpen(), "Balanced over an existing install shows its changes first");
        key(guide, input, GLFW_KEY_ENTER);
        assertFalse(guide.promptOpen());
        assertEquals(MenuSetupGuide.Step.STYLE, guide.step(), "Keep editing, the default, changes nothing");
        assertEquals("NATIVE_4_3", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_RIGHT);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.READY, guide.step());
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Exit.HUB, guide.outcome().exit());
        var file = saved();
        assertEquals("WIDE_16_9", file.getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals("NATIVE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
        assertTrue(file.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION), "Balanced keeps values it does not list");
    }

    @Test void acceptingTheApplyPlayStylePromptPlaysTheConfirmCue() throws Exception {
        available.put("s1", dir.resolve("s1.gen"));
        var config = config();
        ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_INTERPOLATION, true));
        var guide = guide(config, new SetupGuideSession(true), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertTrue(guide.promptOpen(), "Balanced over an existing install asks APPLY PLAY STYLE? first");
        key(guide, input, GLFW_KEY_RIGHT);
        List<MenuFeedback.Cue> cues = new ArrayList<>();
        MenuFeedback.withSink(cues::add, () -> key(guide, input, GLFW_KEY_ENTER));
        assertEquals(MenuSetupGuide.Step.READY, guide.step());
        assertEquals(List.of(MenuFeedback.Cue.CONFIRM), cues, "applying the style confirms like every other guide step");
    }

    @Test void keepMySettingsFinishesWithoutWritingSettings() throws Exception {
        available.put("s3k", dir.resolve("s3k.gen"));
        var config = config();
        ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_ASPECT, "ULTRA_21_9"));
        var guide = guide(config, new SetupGuideSession(true), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_ENTER);
        assertFalse(guide.promptOpen());
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "s3k"), guide.outcome());
        assertEquals("ULTRA_21_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals(SetupGuidePreset.DONE, saved().getString(SonicConfiguration.SETUP_GUIDE));
    }

    @Test void multiplayerIsAShortcutThatWritesNoSettings() throws Exception {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.TOGETHER, guide.step());
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Exit.ONLINE, guide.outcome().exit());
        var file = saved();
        assertEquals("NATIVE_4_3", file.getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals("EDGE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
        assertEquals(SetupGuidePreset.DONE, file.getString(SonicConfiguration.SETUP_GUIDE));
    }

    @Test void missingTimeAttackDefaultsToLocalPlay() {
        online = false;
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        openMultiplayer(guide, input);
        var onlineRow = guide.togetherRows().getFirst();
        assertFalse(onlineRow.selectable());
        assertEquals("Online racing isn't included in this build", onlineRow.note());
        assertEquals(1, guide.focus(), "Sonic 2 is the first available route");

        var recorder = new TestHubDialogGeometry.Recorder();
        guide.render(recorder.font, 320);
        var label = recorder.texts(t -> t.text().equals("Race online")).getFirst();
        assertTrue(recorder.colour(label, MenuChrome.DIM));
        guide.pointer(label.x(), label.y(), true, true, false, 0);
        guide.update(input);
        assertNull(guide.outcome(), "clicking the dimmed row does not activate the focused local row");
        key(guide, input, GLFW_KEY_UP);
        assertEquals(1, guide.focus(), "keyboard navigation skips the unavailable row");
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.LOCAL_TWO_PLAYER, "s2"), guide.outcome());
    }

    @Test void withoutEitherMultiplayerRouteEnterReturnsToTheStyles() {
        online = false;
        available.put("s1", dir.resolve("s1.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        openMultiplayer(guide, input);
        assertFalse(guide.togetherRows().get(1).selectable());
        assertEquals("Choose another play style", guide.togetherRows().get(guide.focus()).label());
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.STYLE, guide.step());
        assertNull(guide.outcome());
    }

    private static void openMultiplayer(MenuSetupGuide guide, InputHandler input) {
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(MenuSetupGuide.Step.TOGETHER, guide.step());
    }

    @Test void aControllerDrivesTheSameSteps() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        var pad = new Pad();
        var input = new InputHandler(InputBindingFactory.supplier(config), pad);
        var guide = guide(config, new SetupGuideSession(false), false);
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step(), "A confirms the preselected language");
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        assertEquals(MenuSetupGuide.Step.STYLE, guide.step());
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertEquals(SetupGuidePreset.ENHANCED, guide.styles().get(guide.focus()));
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_B);
        assertEquals(MenuSetupGuide.Step.STYLE, guide.step(), "B goes back a step");
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        assertEquals(MenuSetupGuide.Exit.PLAY, guide.outcome().exit());
        var file = saved();
        assertTrue(file.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION));
        assertTrue(file.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        assertEquals("NATIVE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
    }

    @Test void reentryFromExtrasLeavesWithoutPromptingAndResumesWhereItWasLeft() throws Exception {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        SetupGuidePreset.skip(config);
        var session = new SetupGuideSession(false);
        var guide = guide(config, session, true);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        assertEquals(SetupGuidePreset.KEEP, guide.styles().getFirst(), "re-entry offers Keep my settings");
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ESCAPE);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
        key(guide, input, GLFW_KEY_ESCAPE);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step(), "Back on the games page returns to Select Language");
        key(guide, input, GLFW_KEY_ESCAPE);
        assertEquals(MenuSetupGuide.Exit.CLOSED, guide.outcome().exit(), "a settled guide closes without the leave prompt");
        assertEquals(SetupGuidePreset.SKIPPED, saved().getString(SonicConfiguration.SETUP_GUIDE));
        var again = guide(config, session, true);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, again.step(), "progress resumes in the same run");
    }

    @Test void aScannedSonicCdIsFoundNotReadyAndADifferentDiscForAWorkingGameAsksFirst() throws Exception {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        Path usa = SyntheticProgramDisc.write(dir.resolve("games/cd"), CdReleaseVariant.USA);
        guide.acceptFindings(SetupGuideLibrary.scan(dir.resolve("games"), SetupGuideLibrary.games()));
        assertEquals(usa.toAbsolutePath().normalize().toString(), saved().getString(SonicConfiguration.SONIC_CD_DISC));
        assertEquals(1, libraryChanges);
        available.put("scd", usa);
        var shown = guide(config, new SetupGuideSession(false), false);
        var cd = SetupGuideLibrary.games().getLast();
        assertEquals(SetupGuideLibrary.Status.FOUND, shown.status(cd), "identified, verified when it starts");
        Path other = SyntheticProgramDisc.write(dir.resolve("other"), CdReleaseVariant.USA);
        shown.acceptFindings(SetupGuideLibrary.locate(other, SetupGuideLibrary.games()));
        assertTrue(shown.promptOpen(), "a different disc for a working game is a conflict");
        var input = keyboard(config);
        key(shown, input, GLFW_KEY_ENTER);
        assertEquals(usa.toAbsolutePath().normalize().toString(), saved().getString(SonicConfiguration.SONIC_CD_DISC),
                "Keep current file is the default");
    }

    @Test void problemDiscsShowTheirKindAndDoNotBlockTheOtherGames() throws Exception {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        Path cue = SyntheticProgramDisc.write(dir.resolve("broken"), CdReleaseVariant.USA);
        java.nio.file.Files.delete(cue.resolveSibling("audio12.bin"));
        guide.acceptFindings(SetupGuideLibrary.locate(cue, SetupGuideLibrary.games()));
        var cd = SetupGuideLibrary.games().getLast();
        assertEquals(SetupGuideLibrary.Status.UNREADABLE, guide.status(cd));
        assertEquals("", saved().getString(SonicConfiguration.SONIC_CD_DISC));
        assertEquals(2, guide.focus(), "Continue stays available without Sonic CD");
        var europe = SyntheticProgramDisc.write(dir.resolve("eu"), CdReleaseVariant.EUROPE);
        guide.acceptFindings(SetupGuideLibrary.locate(europe, SetupGuideLibrary.games()));
        assertEquals(SetupGuideLibrary.Status.WRONG_RELEASE, guide.status(cd));
    }

    @Test void everyStepRendersWithoutTruncationWarningsAt320And400() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        for (int width : new int[] {320, 400}) {
            var guide = guide(config, new SetupGuideSession(true), false);
            var input = keyboard(config);
            var font = new TestHubDialogGeometry.Recorder().font;
            for (int i = 0; i < 5; i++) {
                guide.render(font, width);
                key(guide, input, GLFW_KEY_ENTER);
            }
        }
    }

    @Test void theLanguageStepPreselectsTheChoiceAlreadySavedOnTheLegalScreen() throws Exception {
        var config = config();
        UiLanguageSettings.save(config, "ja");
        UiMessages.selectLanguage("en");
        var guide = guide(config, new SetupGuideSession(false), false);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step(), "shown on first run even after the legal screen's picker");
        assertEquals("ja", guide.focusedLanguageForTest());
        var fresh = SonicConfigurationService.createStandalone(dir.resolve("fresh"));
        assertEquals("auto", guide(fresh, new SetupGuideSession(false), false).focusedLanguageForTest(),
                "Automatic stays available and is the preselection with nothing saved");
    }

    @Test void choosingALanguageSavesItAndTheRestOfTheGuideDrawsInItAtOnce() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        var recorder = new TestHubDialogGeometry.Recorder();
        guide.render(recorder.font, 320);
        assertTrue(recorder.texts.stream().anyMatch(t -> t.text().equals("SELECT LANGUAGE")), "English heading");
        focusLanguage(guide, input, "ja");
        List<MenuFeedback.Cue> cues = new ArrayList<>();
        MenuFeedback.withSink(cues::add, () -> key(guide, input, GLFW_KEY_ENTER));
        assertEquals(List.of(MenuFeedback.Cue.CONFIRM), cues);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
        assertEquals("ja", saved().getString(SonicConfiguration.UI_LANGUAGE), "saved the way the other pickers save");
        assertEquals("ja", UiMessages.locale().toLanguageTag(), "applied live");
        recorder.clear();
        guide.render(recorder.font, 320);
        String heading = UiMessages.text("menu.setup.games.title_caps");
        assertEquals(UiMessages.forLanguage("ja").text("menu.setup.games.title_caps"), heading);
        assertTrue(recorder.texts.stream().anyMatch(t -> t.text().contains(heading)), "the next page draws in Japanese");
        key(guide, input, GLFW_KEY_ESCAPE);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step());
        assertEquals("ja", guide.focusedLanguageForTest(), "returning preselects the language just chosen");
    }

    @Test void aControllerChoosesALanguageWithTheDpadAndA() {
        var config = config();
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        var pad = new Pad();
        var input = new InputHandler(InputBindingFactory.supplier(config), pad);
        var guide = guide(config, new SetupGuideSession(false), false);
        String first = UiMessages.languages().getFirst().tag();
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertEquals(first, guide.focusedLanguageForTest());
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
        assertEquals(first, saved().getString(SonicConfiguration.UI_LANGUAGE));
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_B);
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step(), "B goes back to the language step");
        pad.press(guide, input, GLFW_GAMEPAD_BUTTON_B);
        assertTrue(guide.promptOpen(), "B on the first step asks before skipping, as Escape does");
    }

    @Test void aPointerClickOnALanguageRowChoosesIt() {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        guide.render(new TestHubDialogGeometry.Recorder().font, 320);
        int pitch = new LanguagePickerScreen("auto", tag -> { }).rowPitch();
        guide.pointer(100, LanguagePickerScreen.TOP + pitch + pitch / 2, true, true, false, 0);
        guide.update(input);
        assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
        assertEquals(UiMessages.languages().getFirst().tag(), saved().getString(SonicConfiguration.UI_LANGUAGE),
                "the second row, below Automatic, is the first catalog language");
    }

    @Test void keptProgressRestoresTheStepByNameIncludingTheLanguageStep() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var session = new SetupGuideSession(false);
        var guide = guide(config, session, true);
        guide.showForTest(MenuSetupGuide.Step.STYLE, 1, SetupGuidePreset.ENHANCED);
        guide.close();
        assertEquals(new SetupGuideSession.Progress(MenuSetupGuide.Step.STYLE, SetupGuidePreset.ENHANCED, 1), session.progress());
        var resumed = guide(config, session, true);
        assertEquals(MenuSetupGuide.Step.STYLE, resumed.step());
        assertEquals(SetupGuidePreset.ENHANCED, resumed.style());
        assertEquals(1, resumed.focus());
        resumed.showForTest(MenuSetupGuide.Step.LANGUAGE, 0, SetupGuidePreset.ENHANCED);
        resumed.close();
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide(config, session, true).step());
        assertThrows(NullPointerException.class, () -> new SetupGuideSession.Progress(null, null, 0),
                "a step that cannot be named is refused when kept, never restored onto another page");
        assertNotNull(session.progress());
    }

    private static final class Pad implements GamepadStateSource {
        private final List<DeviceState> devices = new ArrayList<>();
        void set(int... pressed) {
            boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
            for (int b : pressed) buttons[b] = true;
            devices.clear();
            devices.add(DeviceState.connected(0, "pad", buttons, 0f, 0f));
        }
        void press(MenuSetupGuide guide, InputHandler input, int button) {
            set(button); input.refreshLogicalSnapshot(); guide.update(input); input.update();
            set(); input.refreshLogicalSnapshot(); guide.update(input); input.update();
        }
        @Override public List<DeviceState> pollDevices() { return List.copyOf(devices); }
    }
}
