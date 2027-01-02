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
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.media.SyntheticProgramDisc;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The setup guide driven through the real menu input path, keyboard and controller, with settings checked in
 * the configuration file the guide wrote. Libraries use fixed entries or isolated temporary media.
 */
@Isolated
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
            assertFalse(guide.styles().contains(SetupGuidePreset.MULTIPLAYER), "this host has no multiplayer");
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

    @Test void keepingTheGameStillRemembersEachSoundtrackAcrossImports() throws Exception {
        try (var ignored = CdTestMedia.withoutDiscProperties()) {
            var config = config();
            Path usa = SyntheticProgramDisc.write(dir.resolve("first"), CdReleaseVariant.USA);
            Path jp = SyntheticProgramDisc.write(dir.resolve("second/jp"), CdReleaseVariant.JAPAN);
            Path eu = SyntheticProgramDisc.write(dir.resolve("third/eu"), CdReleaseVariant.EUROPE);
            var games = SetupGuideLibrary.games();
            var guide = guide(config, new SetupGuideSession(false), false);
            guide.acceptFindings(SetupGuideLibrary.locate(usa, games));
            available.put("scd", usa);
            var others = SetupGuideLibrary.findCopies(List.of(jp, eu), games, false);
            guide.acceptFindings(others);
            assertTrue(guide.promptOpen());
            key(guide, keyboard(config), GLFW_KEY_ENTER);
            var stored = saved();
            assertEquals(usa.toString(), stored.getString(SonicConfiguration.SONIC_CD_DISC));
            var media = new CdHostedMedia();
            assertEquals(List.of("GAME", "EUROPE", "JAPAN", "USA"), media.soundtrackChoices(stored::getString));
            java.nio.file.Files.delete(jp.resolveSibling("audio12.bin"));
            assertEquals(List.of("GAME", "EUROPE", "USA"), media.soundtrackChoices(stored::getString));
            assertEquals(usa, media.configuredPath(stored));
        }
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
    }

    @Nested class DiscDiscovery {
        private final SetupGuideLibrary.Game cd = SetupGuideLibrary.games().getLast();
        private final AtomicInteger probes = new AtomicInteger();
        private final CompletableFuture<Thread> background = new CompletableFuture<>();
        private int catalogues;
        private final SetupGuideSession session = new SetupGuideSession(false);
        private final MenuSetupGuide.Host host = new MenuSetupGuide.Host() {
            @Override public boolean onlineAvailable() { return true; }
            @Override public void libraryChanged() { libraryChanges++; }
        };
        private CdTestMedia.Restore restore;
        private SonicConfigurationService config;
        private InputHandler input;
        private Path folder;
        private MenuSetupGuide guide;

        @BeforeEach void isolate() throws IOException {
            restore = CdTestMedia.withoutDiscProperties();
            config = config();
            folder = Files.createDirectory(dir.resolve("games"));
            config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY, folder.toString());
            for (var game : SetupGuideLibrary.games()) config.setConfigValue(game.key(), "");
            input = keyboard(config);
        }

        @AfterEach void close() {
            if (guide != null) guide.close();
            restore.close();
        }

        private void open() {
            guide = new MenuSetupGuide(config, session, host, false, this::countingLibrary);
            keepLanguage(guide, input);
        }

        private SetupGuideLibrary.Current countingLibrary(SonicConfigurationService service) {
            catalogues++;
            var live = SetupGuideLibrary.current(service);
            Thread menu = Thread.currentThread();
            return new SetupGuideLibrary.Current() {
                @Override public boolean available(SetupGuideLibrary.Game game) {
                    if (game.hosted()) {
                        probes.incrementAndGet();
                        if (Thread.currentThread() != menu) background.complete(Thread.currentThread());
                    }
                    return live.available(game);
                }
                @Override public Optional<Path> file(SetupGuideLibrary.Game game) {
                    if (game.hosted()) probes.incrementAndGet();
                    return live.file(game);
                }
                @Override public boolean cartridgesCurrent() { return live.cartridgesCurrent(); }
                @Override public boolean hasTierTwoDump() { return live.hasTierTwoDump(); }
            };
        }

        private void stationary() {
            var page = new TestHubDialogGeometry.Recorder();
            int before = probes.get();
            for (int width : new int[] {320, 400, 320}) {
                guide.update(input);
                guide.render(page.font, width);
                guide.render(page.font, width);
            }
            assertFalse(page.texts.isEmpty());
            assertEquals(before, probes.get(), "steady updates, layout, rows and footer never rediscover media");
        }

        @Test void drawsShareOneCheckAndReentryReadsTheActualDiscAgain() throws Exception {
            open();
            assertEquals(1, probes.get());
            assertEquals(0, guide.focus());
            stationary();
            Path cue = SyntheticProgramDisc.write(folder.resolve("a/b"), CdReleaseVariant.USA);
            key(guide, input, GLFW_KEY_ESCAPE);
            keepLanguage(guide, input);
            assertEquals(2, guide.focus());
            assertEquals(SetupGuideLibrary.Status.FOUND, guide.status(cd));
            assertEquals("1 game ready", guide.gamesHeading());
            int before = probes.get();
            guide.acceptFindings(SetupGuideLibrary.scan(Files.createDirectory(dir.resolve("empty")), SetupGuideLibrary.games()));
            assertEquals(before + 1, probes.get(), "an empty scan refreshes the page once");
            stationary();
            key(guide, input, GLFW_KEY_ENTER);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            stationary();
            assertThrows(IOException.class, () -> new CdHostedMedia().openConfiguredMedia(config),
                    "a matching synthetic header cannot pass whole-disc verification");
            assertEquals("scd", guide.playGame());
            Files.delete(cue.resolveSibling("audio12.bin"));
            writeCartridge(folder);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Exit.HUB, guide.outcome().exit(), "Play cannot substitute a different game");
        }

        private void openReady() {
            session.keep(new SetupGuideSession.Progress(MenuSetupGuide.Step.READY, SetupGuidePreset.BALANCED, 0, null));
            guide = new MenuSetupGuide(config, session, host, false, this::countingLibrary);
        }

        private TestHubDialogGeometry.Text drawButton(String label) {
            var page = new TestHubDialogGeometry.Recorder();
            guide.render(page.font, 400);
            return page.texts(row -> row.text().equalsIgnoreCase(label)).getFirst();
        }

        @Test void enterBetweenDrawsCannotSubstituteACartridgeForTheDiscShown() throws Exception {
            writeCartridge(folder);
            Path cue = SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "scd");
            openReady();
            for (int i = 1; i < 120; i++) guide.update(input);
            Files.delete(cue);
            guide.update(input); // 120 dispatches a check and draws at 30 FPS.
            drawButton("Play Sonic CD");
            assertTrue(background.get(5, TimeUnit.SECONDS).join(java.time.Duration.ofSeconds(5)));
            guide.update(input); // 121 consumes the result without presenting a new picture.
            assertEquals(SetupGuideLibrary.Status.MISSING, guide.status(cd));
            assertEquals(2, probes.get());
            key(guide, input, GLFW_KEY_ENTER); // 122 confirms before the next draw.
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.HUB, null), guide.outcome());
        }

        @Test void aTapOnTheOnlyHubButtonStillGoesToTheHubAfterDiscovery() throws Exception {
            openReady();
            var button = drawButton("Go to all games");
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            awaitStatus(SetupGuideLibrary.Status.FOUND);
            guide.pointer(button.x(), button.y(), false, true, false, 0);
            guide.update(input);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.HUB, null), guide.outcome());
        }

        @Test void aControllerConfirmsTheDrawnGameEvenAfterThePreferenceChanges() throws Exception {
            writeCartridge(folder);
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
            config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "scd");
            var pad = new Pad();
            input = new InputHandler(InputBindingFactory.supplier(config), pad);
            openReady();
            drawButton("Play Sonic CD");
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "s1");
            guide.update(input);
            pad.press(guide, input, GLFW_GAMEPAD_BUTTON_A);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "scd"), guide.outcome());
        }

        @Test void theNextDrawCanOfferTheNewGame() throws Exception {
            writeCartridge(folder);
            Path cue = SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "scd");
            openReady();
            drawButton("Play Sonic CD");
            Files.delete(cue);
            awaitStatus(SetupGuideLibrary.Status.MISSING);
            var button = drawButton("Play Sonic 1");
            guide.pointer(button.x(), button.y(), false, true, false, 0);
            guide.update(input);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "s1"), guide.outcome());
        }

        @Test void withoutADrawReadyUsesTheLatestChoice() throws Exception {
            openReady();
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            awaitStatus(SetupGuideLibrary.Status.FOUND);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "scd"), guide.outcome());
        }

        @Test void continueReadyAndPlayReuseCartridgesButCheckTheDiscEachTime() throws Exception {
            writeCartridge(folder);
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "scd");
            open();
            assertEquals("s1", guide.playGame());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.STYLE, guide.step());
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Step.READY, guide.step());
            assertEquals("scd", guide.playGame());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "scd"), guide.outcome());
            assertEquals(4, probes.get(), "Games, Continue, Ready and Play each check live hosted media");
            assertEquals(1, catalogues, "resolving the same cartridge ties again would hash every image");
        }

        private void selectMultiplayer() {
            open();
            key(guide, input, GLFW_KEY_ENTER);
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_DOWN);
            assertEquals(SetupGuidePreset.MULTIPLAYER, guide.styles().get(guide.focus()));
        }

        @Test void repeatedPlayTogetherVisitsReuseCartridgeTiesWithoutSearchingForADisc() throws Exception {
            writeCartridge(folder.resolve("a.bin"), 0x100000, "SONIC THE HEDGEHOG 2");
            writeCartridge(folder.resolve("b.bin"), 0x100000, "SONIC THE HEDGEHOG 2");
            selectMultiplayer();
            for (int visit = 0; visit < 4; visit++) {
                key(guide, input, GLFW_KEY_ENTER);
                assertEquals(MenuSetupGuide.Step.TOGETHER, guide.step());
                stationary();
                assertTrue(guide.twoPlayerAvailable());
                key(guide, input, GLFW_KEY_ESCAPE);
            }
            assertEquals(2, probes.get(), "only Games and Continue need hosted media");
            assertEquals(1, catalogues, "Play Together can reuse the choice made on Games");
        }

        @Test void playTogetherRechecksCartridgeSettingsAndFilesOnEntry() throws Exception {
            Path image = writeCartridge(folder.resolve("two.bin"), 0x100000, "SONIC THE HEDGEHOG 2");
            selectMultiplayer();
            config.setConfigValue(SonicConfiguration.SONIC_2_ROM, dir.resolve("missing.gen").toString());
            key(guide, input, GLFW_KEY_ENTER);
            assertFalse(guide.twoPlayerAvailable(), "an explicit missing path rules out the scanned game");
            key(guide, input, GLFW_KEY_ESCAPE);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(2, catalogues, "the revised settings need just one new catalogue");
            key(guide, input, GLFW_KEY_ESCAPE);
            config.setConfigValue(SonicConfiguration.SONIC_2_ROM, "");
            key(guide, input, GLFW_KEY_ENTER);
            assertTrue(guide.twoPlayerAvailable());
            key(guide, input, GLFW_KEY_ESCAPE);
            Files.delete(image);
            key(guide, input, GLFW_KEY_ENTER);
            assertFalse(guide.twoPlayerAvailable());
            key(guide, input, GLFW_KEY_DOWN);
            key(guide, input, GLFW_KEY_ENTER);
            assertNull(guide.outcome(), "a removed cartridge cannot start a two-player game");
        }

        @Test void resumingPlayTogetherChecksCartridgesAndDetailsStillFindsANewDisc() throws Exception {
            writeCartridge(folder.resolve("two.bin"), 0x100000, "SONIC THE HEDGEHOG 2");
            session.keep(new SetupGuideSession.Progress(
                    MenuSetupGuide.Step.TOGETHER, SetupGuidePreset.MULTIPLAYER, 1, null));
            guide = new MenuSetupGuide(config, session, host, true, this::countingLibrary);
            assertTrue(guide.twoPlayerAvailable());
            assertEquals(0, probes.get());
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            key(guide, input, GLFW_KEY_F1);
            assertTrue(probes.get() > 0, "opening Details checks hosted media explicitly");
            assertEquals(SetupGuideLibrary.Status.KEPT, guide.status(cd));
            assertEquals(1, catalogues);
        }

        @Test void aRemovedCartridgeCannotLaunchFromTheCachedCatalogue() throws Exception {
            Path image = writeCartridge(folder);
            openReady();
            drawButton("Play Sonic 1");
            Files.delete(image);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.HUB, null), guide.outcome());
        }

        @Test void replacingTheHeaderWithoutChangingFileMetadataInvalidatesPlay() throws Exception {
            Path image = writeCartridge(folder);
            openReady();
            drawButton("Play Sonic 1");
            var modified = Files.getLastModifiedTime(image);
            Files.write(image, new byte[0x80000]);
            Files.setLastModifiedTime(image, modified);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.HUB, null), guide.outcome());
        }

        @Test void readyFindsAnOverrideThatAppearedOutsideTheRomFolder() throws Exception {
            SyntheticProgramDisc.write(folder.resolve("cd"), CdReleaseVariant.USA);
            config.setConfigValue(SonicConfiguration.SONIC_1_ROM, dir.resolve("one.bin").toString());
            config.setConfigValue(SonicConfiguration.HUB_LAST_GAME, "s1");
            openReady();
            drawButton("Play Sonic CD");
            key(guide, input, GLFW_KEY_ESCAPE);
            writeCartridge(dir);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals("s1", guide.playGame());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.PLAY, "s1"), guide.outcome(),
                    "a new visit without a draw must not reuse the previous visit's button");
        }

        @Test void aNewExplicitCartridgePathTakesEffectEvenOnConfirm() throws Exception {
            writeCartridge(folder);
            openReady();
            drawButton("Play Sonic 1");
            config.setConfigValue(SonicConfiguration.SONIC_1_ROM, dir.resolve("missing.gen").toString());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(new MenuSetupGuide.Outcome(MenuSetupGuide.Exit.HUB, null), guide.outcome());
        }

        @Test void confirmingHubCannotStartADiscThatJustAppeared() throws Exception {
            openReady();
            stationary();
            assertNull(guide.playGame());
            Path cue = SyntheticProgramDisc.write(folder, CdReleaseVariant.USA);
            config.setConfigValue(cd.key(), cue.toString());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(MenuSetupGuide.Exit.HUB, guide.outcome().exit());
        }

        @Test void idleUpdatesDetectExternalChangesAndRespectAnExplicitMissingPath() throws Exception {
            open();
            Path cue = SyntheticProgramDisc.write(folder.resolve("a/b"), CdReleaseVariant.USA);
            awaitStatus(SetupGuideLibrary.Status.FOUND);
            config.setConfigValue(cd.key(), dir.resolve("missing.cue").toString());
            guide.update(input);
            assertEquals(SetupGuideLibrary.Status.MISSING, guide.status(cd), "a named file rules out automatic fallback");
            config.setConfigValue(cd.key(), cue.toString());
            guide.update(input);
            assertEquals(SetupGuideLibrary.Status.FOUND, guide.status(cd));
            Files.delete(cue.resolveSibling("audio12.bin"));
            awaitStatus(SetupGuideLibrary.Status.MISSING);
            SyntheticProgramDisc.write(cue.getParent(), CdReleaseVariant.USA);
            awaitStatus(SetupGuideLibrary.Status.FOUND);
            Files.delete(cue);
            awaitStatus(SetupGuideLibrary.Status.MISSING);
            key(guide, input, GLFW_KEY_F1);
            SyntheticProgramDisc.write(cue.getParent(), CdReleaseVariant.USA);
            key(guide, input, GLFW_KEY_ESCAPE);
            assertEquals(SetupGuideLibrary.Status.FOUND, guide.status(cd), "returning from details refreshes immediately");
        }

        private Path writeCartridge(Path directory) throws IOException {
            return writeCartridge(directory.resolve("one.bin"), 0x80000, "SONIC THE HEDGEHOG");
        }

        private Path writeCartridge(Path path, int size, String name) throws IOException {
            byte[] cartridge = new byte[size];
            byte[] title = name.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            System.arraycopy(title, 0, cartridge, 0x120, title.length);
            return Files.write(path, cartridge);
        }

        @Test void aDiscThatArrivesDuringSetupProtectsItsFolderWhenACartridgeIsAdded() throws Exception {
            open();
            var selected = SetupGuideLibrary.locate(writeCartridge(dir), SetupGuideLibrary.games());
            SyntheticProgramDisc.write(folder.resolve("a/b"), CdReleaseVariant.USA);
            guide.acceptFindings(selected);
            assertEquals(folder.toString(), saved().getString(SonicConfiguration.ROMS_DIRECTORY));
            assertEquals("2 games ready", guide.gamesHeading());
            stationary();
            guide.close();
            guide = new MenuSetupGuide(config, session, host, true, this::countingLibrary);
            assertEquals(MenuSetupGuide.Step.GAMES, guide.step());
            assertEquals(SetupGuideLibrary.Status.KEPT, guide.status(cd));
            stationary();
        }

        private void awaitStatus(SetupGuideLibrary.Status expected) throws InterruptedException {
            int before = probes.get();
            for (int i = 0; i < 120; i++) guide.update(input);
            for (int i = 0; i < 500 && guide.status(cd) != expected; i++) {
                Thread.sleep(5);
                guide.update(input);
            }
            assertEquals(expected, guide.status(cd));
            assertEquals(before + 1, probes.get(), "one background check for the whole page");
        }

        @Test void mixedDiscImportsPreferUsaButKeepAnExplicitRegionalChoice() throws Exception {
            Path japan = SyntheticProgramDisc.write(dir.resolve("imports/a"), CdReleaseVariant.JAPAN);
            Path europe = SyntheticProgramDisc.write(dir.resolve("imports/b"), CdReleaseVariant.EUROPE);
            Path usa = SyntheticProgramDisc.write(dir.resolve("imports/z"), CdReleaseVariant.USA);
            var games = SetupGuideLibrary.games();
            // A folder grant can deliver copies in any order. The choice should match a desktop scan.
            var copies = SetupGuideLibrary.findCopies(List.of(europe, japan, usa), games, false);
            assertEquals(usa, copies.best(cd.id()).orElseThrow().file());
            assertEquals(usa, SetupGuideLibrary.scan(dir.resolve("imports"), games).best(cd.id()).orElseThrow().file());
            assertEquals(japan, SetupGuideLibrary.findCopies(List.of(europe, japan), games, false)
                    .best(cd.id()).orElseThrow().file());
            open();
            guide.acceptFindings(SetupGuideLibrary.locate(europe, games));
            assertEquals(europe.toString(), saved().getString(cd.key()));
            guide.acceptFindings(copies);
            assertTrue(guide.promptOpen());
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(europe.toString(), saved().getString(cd.key()), "Keep the selected disc by default");
        }

        @Test void replacingTheGameKeepsThePreviousDiscForMusicAndChecksTheReleaseAgain() throws Exception {
            Path original = SyntheticProgramDisc.write(dir.resolve("old"), CdReleaseVariant.EUROPE);
            Path replacement = SyntheticProgramDisc.write(dir.resolve("new"), CdReleaseVariant.JAPAN);
            config.setConfigValue(cd.key(), original.toString());
            open();
            guide.acceptFindings(SetupGuideLibrary.locate(replacement, SetupGuideLibrary.games()));
            assertTrue(guide.promptOpen());
            SyntheticProgramDisc.write(replacement.getParent(), CdReleaseVariant.USA);
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(original.toString(), config.getString(cd.key()));
            assertEquals(0, libraryChanges);

            guide.acceptFindings(SetupGuideLibrary.locate(replacement, SetupGuideLibrary.games()));
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            var stored = saved();
            assertEquals(replacement.toString(), stored.getString(cd.key()));
            assertEquals(List.of("GAME", "EUROPE", "USA"), new CdHostedMedia().soundtrackChoices(stored::getString));
        }

        @ParameterizedTest
        @EnumSource(CdReleaseVariant.class)
        void anUnreadableSelectionCannotBeAddedOrReplaceAWorkingDisc(CdReleaseVariant variant) throws Exception {
            open();
            Path cue = SyntheticProgramDisc.write(dir.resolve("chosen"), CdReleaseVariant.USA);
            var selected = SetupGuideLibrary.locate(cue, SetupGuideLibrary.games());
            Files.delete(cue.resolveSibling("audio12.bin"));
            guide.acceptFindings(selected);
            assertEquals(SetupGuideLibrary.Status.UNREADABLE, guide.status(cd));
            assertEquals("", config.getString(cd.key()));
            Path good = SyntheticProgramDisc.write(dir.resolve("good"), variant);
            var found = SetupGuideLibrary.locate(good, SetupGuideLibrary.games());
            assertEquals(MediaKind.READY, found.findings().getFirst().kind());
            guide.acceptFindings(found);
            assertEquals(SetupGuideLibrary.Status.FOUND, guide.status(cd));
            assertEquals(1, libraryChanges);
            SyntheticProgramDisc.write(cue.getParent(), CdReleaseVariant.USA);
            guide.acceptFindings(SetupGuideLibrary.locate(cue, SetupGuideLibrary.games()));
            assertTrue(guide.promptOpen());
            Files.delete(cue);
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(good.toString(), saved().getString(cd.key()));
            assertEquals(1, libraryChanges);
            assertNotNull(guide.message());
        }

        @Test void aScanChecksForNewConflictsAndKeepsOnlyUsableMediaInTheCount() throws Exception {
            open();
            Path candidate = SyntheticProgramDisc.write(dir.resolve("candidate"), CdReleaseVariant.USA);
            var located = SetupGuideLibrary.locate(candidate, SetupGuideLibrary.games());
            Path existing = SyntheticProgramDisc.write(folder, CdReleaseVariant.USA);
            guide.acceptFindings(located);
            assertTrue(guide.promptOpen(), "a disc appeared after the page opened");
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals("", config.getString(cd.key()), "Keep leaves automatic discovery in place");
            assertEquals(0, libraryChanges);
            guide.acceptFindings(SetupGuideLibrary.scan(candidate.getParent(), SetupGuideLibrary.games()));
            key(guide, input, GLFW_KEY_RIGHT);
            key(guide, input, GLFW_KEY_ENTER);
            assertEquals(candidate.toString(), saved().getString(cd.key()));
            assertEquals(1, libraryChanges);
            Files.delete(candidate);
            key(guide, input, GLFW_KEY_ESCAPE);
            keepLanguage(guide, input);
            assertTrue(Files.exists(existing));
            assertEquals(SetupGuideLibrary.Status.MISSING, guide.status(cd));
            assertNull(guide.playGame(), "neither the old scan nor an unrelated disc can replace a missing named file");
        }
    }

    @Test void aPageBatchesEachAtlasRunAndReleasesTheFontEvenWhenDrawingFails() throws Exception {
        var failure = new IllegalStateException("Play together unavailable");
        var guide = new MenuSetupGuide(config(), new SetupGuideSession(false), new MenuSetupGuide.Host() {
            @Override public boolean onlineAvailable() { throw failure; }
            @Override public void libraryChanged() { }
        }, false, this::library);
        var textures = new ArrayList<Integer>();
        var renderer = new TexturedQuadRenderer() {
            @Override public void drawColoredTextureBatch(int texture, float[] vertices, int count) {
                textures.add(texture);
                super.drawColoredTextureBatch(texture, vertices, count);
            }
        };
        var font = new MenuPixelFont();
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                renderer.init();
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                font.init(null, renderer);
                guide.showForTest(MenuSetupGuide.Step.STYLE, 0, null);
                for (String language : List.of("en", "ja", "ar")) {
                    UiMessages.selectLanguage(language);
                    textures.clear();
                    guide.render(font, 320);
                    assertTrue(textures.size() > 1, "Expected both the header and the body");
                    for (int i = 1; i < textures.size(); i++) {
                        assertNotEquals(textures.get(i - 1), textures.get(i), "Split atlas run in " + language);
                    }
                    textures.clear();
                    font.fillRect(0, 0, 1, 1, 1, 1, 1, 1);
                    assertEquals(1, textures.size(), "The page left the next draw queued");
                }
                guide.showForTest(MenuSetupGuide.Step.TOGETHER, 0, SetupGuidePreset.MULTIPLAYER);
                assertSame(failure, assertThrows(IllegalStateException.class, () -> guide.render(font, 320)));
                textures.clear();
                font.fillRect(0, 0, 1, 1, 1, 1, 1, 1);
                assertEquals(1, textures.size(), "The next caller can draw immediately");
            } finally { font.cleanup(); renderer.cleanup(); }
        }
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
