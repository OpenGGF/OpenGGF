package com.openggf;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.launch.HostedMediaLaunch;
import com.openggf.game.recording.UserRecordingCatalog;
import com.openggf.game.recording.UserRecordingPlaybackOptions;
import com.openggf.game.recording.UserRecordingStopReason;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.patch.GameplayTeamAvailability;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.version.AppVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class TestGameplayTeamBootstrapContext {
    @Test
    void recordingAndPlaybackKeepTheDiscClockUntilReturningToTheHub(@TempDir Path directory) throws Exception {
        CdTestMedia.mediaRoot();
        String previous = System.getProperty("user.dir");
        try {
            for (var variant : CdReleaseVariant.values()) {
                var disc = CdTestMedia.disc(variant);
                var root = directory.resolve(variant.name());
                System.setProperty("user.dir", root.toString());
                TestEnvironment.resetAll();
                var config = GameServices.configuration();
                int hz = variant.pal() ? 50 : 60;
                config.setConfigValue(SonicConfiguration.REGION, variant.pal() ? "NTSC" : "PAL");
                config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
                int saved = FrameRateResolver.simulation(config);
                try (var properties = CdTestMedia.withoutDiscProperties();
                     var launch = new HostedMediaLaunch(); var boot = new HeadlessGameBoot(320, 224)) {
                    System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, disc.toString());
                    var opened = launch.open(GameId.SCD, config, root);
                    var stage = CdStagePayload.R11A;
                    var loop = boot.boot(opened.source(), opened.module(),
                            SonicCdZoneRegistry.zoneIndex(stage), SonicCdZoneRegistry.actIndex(stage));
                    var sessions = loop.userRecordingSessionLauncher;
                    var movie = sessions.beginRecordingFromCurrentLevel();
                    assertEquals(hz, FrameRateResolver.simulation(config), variant + " recording");
                    movie.beforeLevelFrame(loop.getInputHandler());
                    movie.afterLevelFrame();
                    sessions.stopActiveRecording(UserRecordingStopReason.USER_STOPPED);
                    loop.returnToMasterTitle();
                    assertEquals(saved, FrameRateResolver.simulation(config));

                    var entry = UserRecordingCatalog.scan(root, GameId.SCD.code(), AppVersion.identity()).getFirst();
                    sessions.beginPlayback(entry, UserRecordingPlaybackOptions.defaults(entry.frameCount()));
                    assertEquals(hz, FrameRateResolver.simulation(config), variant + " playback");
                    loop.returnToMasterTitle();
                    assertFalse(config.hasSessionOverride(SonicConfiguration.REGION));
                    assertEquals(saved, FrameRateResolver.simulation(config));
                }
            }
        } finally {
            System.setProperty("user.dir", previous);
            TestEnvironment.resetAll();
        }
    }

    @Test
    void publishesAttachedModeBeforeTeamBootstrapAndLevelLoad() throws Exception {
        List<String> order = new ArrayList<>();
        com.openggf.game.session.GameplayModeContext mode =
                mock(com.openggf.game.session.GameplayModeContext.class);

        String team = GameplayTeamBootstrapContext.publishBootstrapAndLoad(
                mode,
                published -> order.add(published == mode ? "publish" : "wrong-mode"),
                () -> {
                    order.add("availability");
                    assertEquals(List.of("publish", "availability"), order);
                    order.add("character-factory");
                    assertEquals(List.of("publish", "availability", "character-factory"), order);
                    return "team";
                },
                created -> order.add("prepare-" + created),
                () -> {
                    order.add("level-load");
                    assertEquals(List.of("publish", "availability", "character-factory",
                                    "prepare-team", "level-load"),
                            order);
                });

        assertEquals("team", team);
    }

    @Test
    void configuredAvailabilitySupplierReturningNullIsRejected() {
        GameplayTeamBootstrapContext context = new GameplayTeamBootstrapContext(() -> null);

        assertThrows(NullPointerException.class,
                () -> context.resolveAvailability(PlayableCharacterRegistry.empty()));
    }

    @Test
    void registryOnlyModeDerivesAvailabilityFromRegistry() {
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty();
        GameplayTeamBootstrapContext context = GameplayTeamBootstrapContext.registryOnly();

        var actual = context.resolveAvailability(registry);

        assertFalse(actual.isKnownOwner("missing"));
        assertFalse(actual.isEnabledOwner("missing"));
    }

    @Test
    void requiredLaunchTeamUsesResolvedRegistryAndCopiesOnlyLaunchContext() {
        SaveSessionContext durable = SaveSessionContext.noSave("s3k",
                new SelectedTeam("sonic", List.of("tails")), 0, 0);
        GameplayLaunchTeam required = new GameplayLaunchTeam(CharacterKey.TAILS, List.of());
        PlayableCharacterRegistry registry = new Sonic2GameModule().getPlayableCharacterRegistry();

        SaveSessionContext launch = GameplayTeamAvailability.requireForLaunch(
                durable, required, registry);

        assertNotSame(durable, launch);
        assertEquals(new SelectedTeam("tails", List.of()), launch.selectedTeam());
        assertEquals(new SelectedTeam("sonic", List.of("tails")), durable.selectedTeam());
        assertThrows(GameplayTeamBootstrap.UnavailableRequiredCharacter.class,
                () -> GameplayTeamAvailability.requireForLaunch(durable,
                        new GameplayLaunchTeam(CharacterKey.mod("missing", "hero"), List.of()),
                        registry));
        assertThrows(GameplayTeamBootstrap.UnavailableRequiredCharacter.class,
                () -> GameplayTeamAvailability.requireForLaunch(durable,
                        new GameplayLaunchTeam(CharacterKey.TAILS,
                                List.of(CharacterKey.mod("missing", "sidekick"))), registry));
    }
}
