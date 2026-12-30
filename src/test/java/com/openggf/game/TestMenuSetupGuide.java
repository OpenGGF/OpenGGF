package com.openggf.game;

import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.control.GamepadStateSource;
import com.openggf.InputBindingFactory;
import com.openggf.control.InputHandler;
import com.openggf.game.internal.HostedGameMedia.MediaKind;
import com.openggf.game.launch.MasterTitleLaunchCoordinator;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.media.SyntheticProgramDisc;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
            @Override public boolean onlineAvailable() { return online; }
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

    @Nested class AndroidDisplay {
        private final HostWindow window = mock(HostWindow.class);
        private SonicConfigurationService config;
        private InputHandler input;

        @BeforeEach void attachPhone() {
            var host = mock(PlatformHost.class);
            when(host.capabilities()).thenReturn(new HostCapabilities(false, false, false, false, false, false, true));
            when(host.storage()).thenReturn(StorageLocations.rootedAt(dir));
            when(window.edgeToEdge()).thenReturn(true);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(2400, 1080));
            PlatformRuntime.install(host);
            PlatformRuntime.attachWindow(window);
            available.put("s2", dir.resolve("s2.gen"));
            config = config();
            config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "FIT");
            input = keyboard(config);
        }

        @AfterEach void detachPhone() { PlatformRuntime.clear(); }

        private MenuSetupGuide atStyle(SetupGuideSession session) {
            var guide = guide(config, session, false);
            keepLanguage(guide, input);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.STYLE, guide.step());
            return guide;
        }

        private TestHubDialogGeometry.Recorder draw(MenuSetupGuide guide) {
            var recorder = new TestHubDialogGeometry.Recorder();
            guide.render(recorder.font, 320);
            return recorder;
        }

        @Test void performanceIsOptInAndShowsTheStockCostBeforeATap() throws Exception {
            ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.AUDIO_FM_CORE, "accurate",
                    SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9", SonicConfiguration.DISPLAY_INTERPOLATION, true,
                    SonicConfiguration.FPS, 30, SonicConfiguration.DISPLAY_PACING, "EXACT",
                    SonicConfiguration.LAUNCH_S2_ASPECT, "WIDE_16_10"));
            var guide = atStyle(new SetupGuideSession(true));
            assertEquals(SetupGuidePreset.KEEP, guide.styles().get(guide.focus()));
            var page = draw(guide);
            assertTrue(page.texts.stream().anyMatch(t -> t.text().contains("Accurate FM uses more CPU")));
            var row = page.texts(t -> t.text().equals("Performance (Fast FM)")).getFirst();
            guide.pointer(row.x(), row.y(), true, true, false, 0);
            guide.update(input);
            assertTrue(guide.promptOpen());
            assertEquals("accurate", saved().getString(SonicConfiguration.AUDIO_FM_CORE));
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            key(guide, input, GLFW_KEY_ENTER);
            var file = saved();
            assertEquals("fast", file.getString(SonicConfiguration.AUDIO_FM_CORE));
            assertEquals("NATIVE_4_3", file.getString(SonicConfiguration.DISPLAY_ASPECT));
            assertFalse(file.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
            assertFalse(file.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION));
            assertEquals("AUTO", file.getString(SonicConfiguration.FPS));
            assertEquals("AUTO", file.getString(SonicConfiguration.DISPLAY_PACING));
            assertEquals("WIDE_16_10", file.getString(SonicConfiguration.LAUNCH_S2_ASPECT));
        }

        @Test void theSuggestedRatioIsPreviewedAndSavedOnlyOnFinish() throws Exception {
            ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9",
                    SonicConfiguration.LAUNCH_S2_ASPECT, "WIDE_16_10"));
            var guide = atStyle(new SetupGuideSession(false));
            assertTrue(draw(guide).texts.stream().anyMatch(t -> t.text().startsWith("2391 × 1080 picture")));
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.ASPECT, guide.step());
            var page = draw(guide);
            assertTrue(page.texts.stream().anyMatch(t -> t.text().contains("2400 × 1080")));
            assertTrue(page.texts.stream().anyMatch(t -> t.text().equals("BEST FIT")));
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            assertTrue(draw(guide).texts.stream().anyMatch(t -> t.text().equals("FILL THE SCREEN")));
            assertEquals("WIDE_16_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
            key(guide, input, GLFW_KEY_ENTER);
            var file = saved();
            assertEquals("FILL_SCREEN", file.getString(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals(496, file.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
            assertEquals("NATIVE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
            assertEquals("WIDE_16_10", file.getString(SonicConfiguration.LAUNCH_S2_ASPECT));
            assertEquals(SetupGuidePreset.DONE, file.getString(SonicConfiguration.SETUP_GUIDE));

            var launch = new MasterTitleLaunchCoordinator(config);
            launch.prepareExit("s1", false);
            assertEquals(496, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "first launch uses the new default");
            launch.prepareExit("s2", false);
            assertEquals(352, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "per-game aspect still wins");
        }

        @Test void fillKeepsTheWorldAtNativeWidthAndRefitsOnlyWhereAResumeCanResize() {
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "FILL_SCREEN");
            config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            when(window.safeArea()).thenReturn(new HostWindow.Insets(100, 0, 100, 0));
            var launch = new MasterTitleLaunchCoordinator(config);
            launch.prepareExit("s2", false);
            var game = MasterTitleScreen.GameEntry.SONIC_2;
            assertEquals(496, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "edge-to-edge includes cutouts");
            assertEquals(320, com.openggf.configuration.SimulationViewport.width(config));
            var paused = com.openggf.game.launch.SuspendedSettings.suspend(config);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1340, 800));
            paused.resume(config, game, false);
            assertEquals(496, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "special stage stays the same");
            paused = com.openggf.game.launch.SuspendedSettings.suspend(config);
            paused.resume(config, game, true);
            assertEquals(368, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "level refits the folded screen");
            assertEquals(320, com.openggf.configuration.SimulationViewport.width(config));
            when(window.edgeToEdge()).thenReturn(false);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1800, 720));
            launch.prepareExit("s2", false);
            assertEquals(496, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "use safe desktop dimensions");
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
            launch.prepareExit("s2", false);
            assertEquals(400, com.openggf.configuration.SimulationViewport.width(config), "fixed Edge is unchanged");
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "FILL_SCREEN");
            config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
            config.resolveDisplayAspect();
            assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "trace playback keeps its size");
        }

        @Test void backingOutAndSkippingDiscardsThePendingAspect() throws Exception {
            ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9"));
            var guide = atStyle(new SetupGuideSession(false));
            key(guide, input, GLFW_KEY_ENTER);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            for (int i = 0; i < 4; i++) key(guide, input, GLFW_KEY_ESCAPE);
            assertEquals(MenuSetupGuide.Step.LANGUAGE, guide.step());
            key(guide, input, GLFW_KEY_ESCAPE);
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Exit.SKIPPED, guide.outcome().exit());
            assertEquals("WIDE_16_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
        }

        @Test void tappingNativeKeepsEnhancedFeaturesAndSurvivesBackAndReopening() throws Exception {
            ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9",
                    SonicConfiguration.REWIND_BUDGET_SCOPE, "off"));
            var session = new SetupGuideSession(false);
            var guide = atStyle(session);
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(SetupGuidePreset.ENHANCED, guide.style());
            var nativeRow = draw(guide).texts(t -> t.text().equals("Native 4:3")).getFirst();
            guide.pointer(nativeRow.x(), nativeRow.y(), true, true, false, 0);
            guide.update(input);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            guide.close();
            assertEquals("WIDE_16_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
            guide = guide(config, session, true);
            assertTrue(draw(guide).texts.stream().anyMatch(t -> t.text().equals("NATIVE 4:3")));
            key(guide, input, GLFW_KEY_ESCAPE);
            assertEquals(MenuSetupGuide.Step.ASPECT, guide.step());
            assertEquals(0, guide.focus(), "Back keeps the confirmed Native row");
            key(guide, input, GLFW_KEY_ENTER);
            assertTrue(guide.promptOpen(), "Extras applies the chosen settings only after confirmation");
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            key(guide, input, GLFW_KEY_ENTER);
            var file = saved();
            assertEquals("NATIVE_4_3", file.getString(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals("EDGE", file.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
            assertTrue(file.getBoolean(SonicConfiguration.DISPLAY_INTERPOLATION));
            assertTrue(file.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        }

        @Test void upgradingCanDeclineTheSuggestedChangeAndChooseAnotherRatio() throws Exception {
            ConfigurationPersistence.apply(config, Map.of(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9",
                    SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE"));
            var guide = atStyle(new SetupGuideSession(true));
            assertEquals(SetupGuidePreset.KEEP, guide.styles().get(guide.focus()));
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.ASPECT, guide.step());
            key(guide, input, GLFW_KEY_ENTER);
            assertTrue(guide.promptOpen(), "the chosen ratio is the only change");
            key(guide, input, GLFW_KEY_ESCAPE);
            assertEquals(MenuSetupGuide.Step.ASPECT, guide.step());
            assertEquals("WIDE_16_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals(WidescreenAspect.FILL_SCREEN.ordinal(), guide.focus());
            for (int i = guide.focus(); i > WidescreenAspect.WIDE_16_10.ordinal(); i--) {
                key(guide, input, GLFW_KEY_UP);
            }
            assertEquals(WidescreenAspect.WIDE_16_10.ordinal(), guide.focus());
            key(guide, input, GLFW_KEY_ENTER);
            assertTrue(guide.promptOpen());
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Exit.HUB, guide.outcome().exit());
            assertEquals("WIDE_16_10", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
        }

        @Test void integerScalingRecommendsAndPreviewsTheActualThreeTimesPicture() {
            config.setConfigValue(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1200, 900));
            var guide = atStyle(new SetupGuideSession(true));
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(WidescreenAspect.WIDE_16_9.ordinal(), guide.focus(), "1200 × 672 beats 960 × 672");
            var page = draw(guide);
            var nativePicture = preview(page, "Native 4:3", MenuChrome.CYAN);
            var widePicture = preview(page, "Wide 16:9", MenuChrome.GOLD);
            assertEquals(nativePicture.h(), widePicture.h(), "both fit exactly three rows of 224 pixels");
            assertTrue(nativePicture.w() < widePicture.w());
        }

        private TestHubDialogGeometry.Fill preview(TestHubDialogGeometry.Recorder page, String label, float[] colour) {
            var row = page.texts(t -> label.equals(t.text())).getFirst();
            return page.fills(f -> TestHubDialogGeometry.same(f, colour) && f.x() < row.x()
                    && f.y() <= row.y() && row.y() < f.y() + f.h()).getFirst();
        }

        @Test void aManualHighlightStaysPutEvenWhenItBrieflyMatchesTheSuggestion() {
            var guide = atStyle(new SetupGuideSession(false));
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(WidescreenAspect.FILL_SCREEN.ordinal(), guide.focus());
            key(guide, input, GLFW_KEY_UP);
            key(guide, input, GLFW_KEY_UP);
            key(guide, input, GLFW_KEY_UP);
            assertEquals(WidescreenAspect.WIDE_16_9.ordinal(), guide.focus());
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1920, 1080));
            guide.update(input);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1200, 900));
            guide.update(input);
            assertEquals(WidescreenAspect.WIDE_16_9.ordinal(), guide.focus());

            // The hub remaps the last touch into the resized viewport, even after the finger was lifted.
            var oldTap = draw(guide).texts(t -> t.text().equals("Wide 16:10")).getFirst();
            guide.pointer(oldTap.x(), oldTap.y(), true, false, false, 0);
            guide.update(input);
            assertEquals(WidescreenAspect.WIDE_16_9.ordinal(), guide.focus(), "no new tap");
        }

        @Test void resizingUpdatesTheDefaultButDoesNotReplaceAnExplicitSelection() {
            var guide = atStyle(new SetupGuideSession(false));
            key(guide, input, GLFW_KEY_ENTER);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(1920, 1440));
            guide.update(input);
            assertEquals(0, guide.focus(), "the unfolded display fits Native");
            key(guide, input, GLFW_KEY_ENTER);
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(2400, 1080));
            key(guide, input, GLFW_KEY_ESCAPE);
            assertEquals(0, guide.focus(), "the accepted selection stays on Native");
            key(guide, input, GLFW_KEY_ESCAPE);
            key(guide, input, GLFW_KEY_UP);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(SetupGuidePreset.STOCK, guide.style());
            assertEquals(MenuSetupGuide.Step.READY, guide.step(), "Stock always means 4:3");
        }

        @Test void anUnavailableSurfaceLeavesTheUsualStyleFlowIntact() {
            when(window.framebufferSize()).thenReturn(new HostWindow.Size(0, 0));
            var guide = atStyle(new SetupGuideSession(false));
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals("WIDE_16_9", saved().getString(SonicConfiguration.DISPLAY_ASPECT));
        }
    }

    @Test void aRestingPointerDoesNotTakeBackTheKeyboardChoiceInLeaveSetup() {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        key(guide, input, GLFW_KEY_ESCAPE);
        var recorder = new TestHubDialogGeometry.Recorder();
        guide.render(recorder.font, 320);
        var stay = recorder.texts(row -> row.text().equals("Keep setting up")).getFirst();
        guide.pointer(stay.x(), stay.y(), false, false, false, 0);
        key(guide, input, GLFW_KEY_DOWN);
        guide.pointer(stay.x(), stay.y(), false, false, false, 0);
        key(guide, input, GLFW_KEY_ENTER);
        assertNotNull(guide.outcome(), "Down selects Skip even when the pointer rests on Keep setting up");
        assertEquals(MenuSetupGuide.Exit.SKIPPED, guide.outcome().exit());
    }

    @Test void movingOrClickingStillSelectsThePointedSetupChoice() {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        key(guide, input, GLFW_KEY_ESCAPE);
        var recorder = new TestHubDialogGeometry.Recorder();
        guide.render(recorder.font, 400);
        var stay = recorder.texts(row -> row.text().equals("Keep setting up")).getFirst();
        key(guide, input, GLFW_KEY_DOWN);
        guide.pointer(stay.x(), stay.y(), true, false, false, 0);
        guide.update(input);
        key(guide, input, GLFW_KEY_ENTER);
        assertFalse(guide.promptOpen());
        assertNull(guide.outcome(), "Moving back onto Keep setting up takes focus");

        key(guide, input, GLFW_KEY_ESCAPE);
        var skip = recorder.texts(row -> row.text().equals("Skip for now")).getFirst();
        guide.render(recorder.font, 400);
        guide.pointer(skip.x(), skip.y(), false, true, false, 0);
        guide.update(input);
        assertEquals(MenuSetupGuide.Exit.SKIPPED, guide.outcome().exit());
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

    @Test void raceOnlineAndTwoPlayersRefuseWhenUnavailable() {
        online = false;
        available.put("s1", dir.resolve("s1.gen"));
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        keepLanguage(guide, input);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        key(guide, input, GLFW_KEY_ENTER);
        assertNull(guide.outcome(), "Time Attack turned off in Mods");
        key(guide, input, GLFW_KEY_DOWN);
        key(guide, input, GLFW_KEY_ENTER);
        assertNull(guide.outcome(), "two players need Sonic 2");
        assertFalse(guide.twoPlayerAvailable());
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
        assertEquals("1 game ready", shown.gamesHeading(), "the found disc counts, as its check mark says");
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
        assertEquals(MediaKind.OTHER_RELEASE, SetupGuideLibrary.locate(europe, SetupGuideLibrary.games()).findings().getFirst().kind());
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

    @Test void aRestingPointerOnAPromptLeavesTheKeysInCharge() {
        var config = config();
        var guide = guide(config, new SetupGuideSession(false), false);
        var input = keyboard(config);
        key(guide, input, GLFW_KEY_ESCAPE);
        for (int press : new int[] {GLFW_KEY_DOWN, GLFW_KEY_ENTER}) {
            guide.render(new TestHubDialogGeometry.Recorder().font, 320);
            guide.pointer(160, 115, false, false, false, 0);
            key(guide, input, press);
        }
        assertNotNull(guide.outcome(), "The middle of the window is on the first choice");
        assertEquals(MenuSetupGuide.Exit.SKIPPED, guide.outcome().exit());
    }

    @Test void keptProgressRestoresTheStepByNameIncludingTheLanguageStep() {
        available.put("s2", dir.resolve("s2.gen"));
        var config = config();
        var session = new SetupGuideSession(false);
        var guide = guide(config, session, true);
        guide.showForTest(MenuSetupGuide.Step.STYLE, 1, SetupGuidePreset.ENHANCED);
        guide.close();
        assertEquals(new SetupGuideSession.Progress(MenuSetupGuide.Step.STYLE, SetupGuidePreset.ENHANCED, 1, null), session.progress());
        var resumed = guide(config, session, true);
        assertEquals(MenuSetupGuide.Step.STYLE, resumed.step());
        assertEquals(SetupGuidePreset.ENHANCED, resumed.style());
        assertEquals(1, resumed.focus());
        resumed.showForTest(MenuSetupGuide.Step.LANGUAGE, 0, SetupGuidePreset.ENHANCED);
        resumed.close();
        assertEquals(MenuSetupGuide.Step.LANGUAGE, guide(config, session, true).step());
        assertThrows(NullPointerException.class, () -> new SetupGuideSession.Progress(null, null, 0, null),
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
