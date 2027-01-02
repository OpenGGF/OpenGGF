package com.openggf.game.launch;

import com.openggf.configuration.EngineSettingsDraft;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.MasterTitleScreen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_2;
import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_3K;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSuspendedSettings {
    @TempDir Path directory;

    @Test
    void hostedResumeAppliesTheSavedCdProfileOverGlobalSettings() throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        save(config, SonicConfiguration.DEBUG_VIEW_ENABLED, "false");
        save(config, SonicConfiguration.LIVE_REWIND_ENABLED, "false");
        var paused = SuspendedSettings.suspend(config);
        var cd = MasterTitleScreen.GameEntry.SONIC_CD;
        var profile = LaunchProfile.stockFor(cd).withNext(LaunchProfile.Row.DEBUG_TOOLS, cd)
                .withNext(LaunchProfile.Row.REWIND, cd);
        new LaunchProfileStore(config).save(cd, profile);
        paused.resume(config, com.openggf.game.MasterTitleEntry.Hosted.of(com.openggf.game.GameId.SCD), true);
        assertTrue(config.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED));
        assertTrue(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        config.clearSessionOverrides();
        assertFalse(config.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED));
        assertFalse(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
    }

    @Test
    void hostedResumeTakesLivePreferencesAndPinsLaunchStateWithoutACartridgeProfile() throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        var paused = SuspendedSettings.suspend(config);
        save(config, SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        save(config, SonicConfiguration.DEBUG_VIEW_ENABLED, "true");
        save(config, SonicConfiguration.AUDIO_ENABLED, "false");
        paused.resume(config, com.openggf.game.MasterTitleEntry.Hosted.of(com.openggf.game.GameId.SCD), true);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertTrue(config.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED));
        assertTrue(config.getBoolean(SonicConfiguration.AUDIO_ENABLED), "backend stays as launched");
        assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
        config.clearSessionOverrides();
        assertFalse(config.getBoolean(SonicConfiguration.AUDIO_ENABLED), "next launch uses the saved value");
    }

    @Test
    void hostedScreensKeepTheirEntryAspectUntilTheNextLevel() throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();
        var paused = SuspendedSettings.suspend(config);
        paused.resume(config, com.openggf.game.MasterTitleEntry.Hosted.of(com.openggf.game.GameId.SCD), false);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
    }

    @Test
    void hubRunsOnSavedPreferencesWhileTheGameIsSuspended() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");

        SuspendedSettings.suspend(config);

        assertFalse(config.hasSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE),
                "the hub must not show the paused game's per-game overrides as preferences");
    }

    @Test
    void launchOnlySettingsSavedInTheHubWaitForTheNextLaunch() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        boolean audioBefore = config.getBoolean(SonicConfiguration.AUDIO_ENABLED);
        SuspendedSettings paused = SuspendedSettings.suspend(config);

        save(config, SonicConfiguration.AUDIO_ENABLED, Boolean.toString(!audioBefore));
        save(config, SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, "true");
        paused.resume(config, SONIC_2, true);

        assertFalse(config.getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS));
        assertEquals(audioBefore, config.getBoolean(SonicConfiguration.AUDIO_ENABLED),
                "the audio backend was built at launch, so the resumed game keeps its value");
        config.clearSessionOverrides(); // the next launch, as MasterTitleLaunchCoordinator.prepareExit does
        assertEquals(!audioBefore, config.getBoolean(SonicConfiguration.AUDIO_ENABLED));
        assertTrue(config.getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS));
    }

    @Test
    void soundtrackEditsWaitForANewGameInBothDirections() {
        var config = SonicConfigurationService.createStandalone(directory);
        var store = new LaunchProfileStore(config);
        var launch = new MasterTitleLaunchCoordinator(config);
        launch.prepareExit(SONIC_3K.gameId, false);
        for (boolean selectSonic3 : new boolean[]{true, false}) {
            var paused = SuspendedSettings.suspend(config);
            var edited = store.load(SONIC_3K).withNext(LaunchProfile.Row.SOUNDTRACK, SONIC_3K);
            store.save(SONIC_3K, edited);
            store.save(SONIC_2, LaunchProfile.stockFor(SONIC_2));
            var saved = new LaunchProfileStore(SonicConfigurationService.createStandalone(directory));
            assertEquals(selectSonic3, saved.load(SONIC_3K).sonic3Music());
            assertFalse(saved.load(SONIC_2).sonic3Music());
            paused.resume(config, SONIC_3K, true);
            assertEquals(!selectSonic3, config.getBoolean(SonicConfiguration.S3K_USE_SONIC_3_MUSIC));
            launch.prepareExit(SONIC_3K.gameId, true);
            assertFalse(config.getBoolean(SonicConfiguration.S3K_USE_SONIC_3_MUSIC),
                    "Programmatic launches skip Game Setup");
            launch.prepareExit(SONIC_3K.gameId, false);
            assertEquals(selectSonic3, config.getBoolean(SonicConfiguration.S3K_USE_SONIC_3_MUSIC));
        }
    }

    @Test
    void knucklesIntroEditsWaitForANewGameInBothDirections() {
        var config = SonicConfigurationService.createStandalone(directory);
        var store = new LaunchProfileStore(config);
        var launch = new MasterTitleLaunchCoordinator(config);
        launch.prepareExit(SONIC_3K.gameId, false);
        assertFalse(config.getBoolean(SonicConfiguration.S3K_KNUCKLES_INTRO), "Off until chosen");
        for (boolean enabled : new boolean[]{true, false}) {
            var paused = SuspendedSettings.suspend(config);
            store.save(SONIC_3K, store.load(SONIC_3K).withNext(LaunchProfile.Row.KNUCKLES_INTRO, SONIC_3K));
            store.save(SONIC_2, LaunchProfile.stockFor(SONIC_2));
            var saved = new LaunchProfileStore(SonicConfigurationService.createStandalone(directory));
            assertEquals(enabled, saved.load(SONIC_3K).knucklesIntro());
            assertFalse(saved.load(SONIC_2).knucklesIntro());
            paused.resume(config, SONIC_3K, true);
            assertEquals(!enabled, config.getBoolean(SonicConfiguration.S3K_KNUCKLES_INTRO));
            launch.prepareExit(SONIC_3K.gameId, true);
            assertFalse(config.getBoolean(SonicConfiguration.S3K_KNUCKLES_INTRO),
                    "Programmatic launches skip Game Setup");
            launch.prepareExit(SONIC_3K.gameId, false);
            assertEquals(enabled, config.getBoolean(SonicConfiguration.S3K_KNUCKLES_INTRO));
        }
    }

    @Test
    void rewindAndDebugSavedInSettingsReachTheResumedGame() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        assertFalse(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED), "fixture explicitly disables rewind");
        SuspendedSettings paused = SuspendedSettings.suspend(config);

        save(config, SonicConfiguration.LIVE_REWIND_ENABLED, "true");
        save(config, SonicConfiguration.DEBUG_VIEW_ENABLED, "true");
        paused.resume(config, SONIC_2, false);

        assertTrue(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        assertTrue(config.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED));
    }

    @Test
    void gameSetupForThePausedGameReachesItOnResume() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        SuspendedSettings paused = SuspendedSettings.suspend(config);

        LaunchProfileStore store = new LaunchProfileStore(config);
        store.save(SONIC_2, LaunchProfile.stockFor(SONIC_2).withNext(LaunchProfile.Row.DEBUG_TOOLS, SONIC_2));
        paused.resume(config, SONIC_2, false);

        assertTrue(config.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED), "Debug tools: On for Sonic 2");
    }

    @Test
    void aspectChangesInALevelAndWaitsElsewhere() {
        SonicConfigurationService config = launchedAt("WIDE_16_9");
        int gameWidth = config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        assertTrue(gameWidth > 320, "the widescreen fixture must change the width");

        SuspendedSettings paused = SuspendedSettings.suspend(config);
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "the hub uses the saved 4:3");
        new LaunchProfileStore(config).save(SONIC_2,
                LaunchProfile.stockFor(SONIC_2).withNext(LaunchProfile.Row.WIDESCREEN, SONIC_2)); // 4:3 for Sonic 2

        paused.resume(config, SONIC_2, false);
        assertEquals(gameWidth, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                "outside a level the screens were sized on entry, so the aspect waits");

        SuspendedSettings again = SuspendedSettings.suspend(config);
        again.resume(config, SONIC_2, true);
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "in a level the new aspect applies");
        assertFalse(config.hasSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                "derived picture sizes come from the aspect, never a pin of their own");
    }

    @Test
    void savedGlobalAspectReachesTheFirstResumeAndPerGameOverrideWins() throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        var paused = SuspendedSettings.suspend(config);
        save(config, SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        paused.resume(config, SONIC_2, true);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        var again = SuspendedSettings.suspend(config);
        new LaunchProfileStore(config).save(SONIC_2,
                LaunchProfile.stockFor(SONIC_2).withNext(LaunchProfile.Row.WIDESCREEN, SONIC_2));
        again.resume(config, SONIC_2, true);
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                "an explicit per-game aspect overrides the all-games preference on the first resume");
    }

    @Test
    void resumeDoesNotRestoreOldGameSetupPreferencesOverASavedProfile() {
        var config = launchedAt("NATIVE_4_3");
        var paused = SuspendedSettings.suspend(config);
        var store = new LaunchProfileStore(config);
        var wide = store.load(SONIC_2).withNext(LaunchProfile.Row.WIDESCREEN, SONIC_2);
        store.save(SONIC_2, wide);
        paused.resume(config, SONIC_2, true);
        assertEquals(wide, store.load(SONIC_2), "the saved profile must remain visible after resume");
        assertFalse(config.hasSessionOverride(SonicConfiguration.LAUNCH_S2_ASPECT));
    }

    @Test
    void returningGameSetupToDefaultReleasesTheOldLiveOverride() {
        var config = launchedAt("NATIVE_4_3");
        var paused = SuspendedSettings.suspend(config);
        new LaunchProfileStore(config).save(SONIC_2, LaunchProfile.stockFor(SONIC_2));
        paused.resume(config, SONIC_2, true);
        assertFalse(config.hasSessionOverride(SonicConfiguration.DISPLAY_ASPECT),
                "Default follows the saved preference instead of retaining an inherited override");
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
    }

    @Test
    void charactersStayAsTheGameWasStartedEvenWhenGameSetupChanged() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        SuspendedSettings paused = SuspendedSettings.suspend(config);

        paused.resume(config, SONIC_2, true); // the stored Sonic 2 profile says Sonic

        assertEquals("knuckles", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE),
                "the player object was built at launch; a new character waits for the next start");
    }

    @Test
    void unchangedSettingsAddNoOverrides() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        java.util.Set<SonicConfiguration> before = overridden(config);
        SuspendedSettings paused = SuspendedSettings.suspend(config);

        paused.resume(config, SONIC_2, true);

        assertEquals(before, paused.overridesForTest().keySet());
        assertEquals(before, overridden(config), "resume adds no overrides when nothing changed");
    }

    @Test
    void liveSettingsAreTheOnesTheirReadersTakeWithoutAReload() {
        assertTrue(LiveSettings.appliesOnResume(SonicConfiguration.LIVE_REWIND_ENABLED, false));
        assertTrue(LiveSettings.appliesOnResume(SonicConfiguration.DEBUG_VIEW_ENABLED, false));
        assertTrue(LiveSettings.appliesOnResume(SonicConfiguration.P1_A, false), "key bindings are read when pressed");
        assertTrue(LiveSettings.appliesOnResume(SonicConfiguration.FPS, false), "frame pacing reads live FPS");
        assertTrue(LiveSettings.appliesOnResume(SonicConfiguration.DISPLAY_ASPECT, true));
        assertFalse(LiveSettings.appliesOnResume(SonicConfiguration.DISPLAY_ASPECT, false));
        for (SonicConfiguration launchOnly : new SonicConfiguration[] {
                SonicConfiguration.MAIN_CHARACTER_CODE, SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, SonicConfiguration.CROSS_GAME_SOURCE,
                SonicConfiguration.REGION, SonicConfiguration.AUDIO_ENABLED,
                SonicConfiguration.DISPLAY_SHADER_SELECTION, SonicConfiguration.DISPLAY_SHADER_NEXT_KEY}) {
            assertFalse(LiveSettings.appliesOnResume(launchOnly, true), launchOnly.name());
        }
    }

    /** A Sonic 2 launch with Game Setup's aspect, as MasterTitleLaunchCoordinator.prepareExit applies it. */
    private SonicConfigurationService launchedAt(String aspect) {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(directory);
        LaunchProfileStore store = new LaunchProfileStore(config);
        LaunchProfile profile = LaunchProfile.stockFor(SONIC_2);
        while (!profile.aspect().equals(aspect)) profile = profile.withNext(LaunchProfile.Row.WIDESCREEN, SONIC_2);
        store.save(SONIC_2, profile);
        config.clearSessionOverrides();
        new LaunchProfileApplier(config).apply(store.load(SONIC_2), SONIC_2, store);
        config.resolveDisplayAspect();
        return config;
    }

    private static void save(SonicConfigurationService config, SonicConfiguration key, String value) throws Exception {
        EngineSettingsDraft draft = new EngineSettingsDraft(config);
        draft.set(key, value);
        draft.apply();
    }

    private static java.util.Set<SonicConfiguration> overridden(SonicConfigurationService config) {
        java.util.Set<SonicConfiguration> keys = java.util.EnumSet.noneOf(SonicConfiguration.class);
        for (SonicConfiguration key : SonicConfiguration.values()) if (config.hasSessionOverride(key)) keys.add(key);
        return keys;
    }
}
