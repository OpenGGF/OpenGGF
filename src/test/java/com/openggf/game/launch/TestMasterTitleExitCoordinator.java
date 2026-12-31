package com.openggf.game.launch;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.MasterTitleEntry;
import com.openggf.game.MasterTitleScreen.GameEntry;
import com.openggf.game.patch.GameplayLaunchRequest;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TestMasterTitleExitCoordinator {

    @Test
    void cardUsesTheHostLeaderWithoutPersistingItsSoloTeam(@TempDir Path home) {
        var config = SonicConfigurationService.createStandalone(home);
        var setup = new LaunchProfileStore(config);
        var team = new LaunchProfile(false, "off", false, "global", "tails", "sonic");
        setup.save(GameEntry.SONIC_2, team);
        var launch = new MasterTitleLaunchCoordinator(config);
        var exit = coordinator(launch, new AtomicBoolean(true), new AtomicBoolean(true),
                new AtomicBoolean(), new AtomicReference<>());
        var handled = new AtomicReference<GameplayLaunchRequest>();
        exit.setStockExitHandler(game -> handled.set(GameplayLaunchRequest.fromConfig(config, game)));
        exit.exitModGame("s2", new MasterTitleEntry.ModGame("sonic-survivors", "Sonic Survivors",
                "s2", false, Set.of("sonic", "tails")));
        assertEquals(new GameplayLaunchRequest("s2", "tails", List.of()), handled.get());
        launch.returnToMasterTitle();
        exit.exitStock("s2", false);
        assertEquals(new GameplayLaunchRequest("s2", "tails", List.of("sonic")), handled.get());
    }

    @Test
    void standaloneExitUsesTypedHandlerAndStagesSuccessfulLaunch() {
        MasterTitleLaunchCoordinator launchCoordinator = mock(MasterTitleLaunchCoordinator.class);
        AtomicBoolean atMasterTitle = new AtomicBoolean(true);
        AtomicBoolean runtimeReady = new AtomicBoolean(false);
        AtomicBoolean fadedFromBlack = new AtomicBoolean(false);
        AtomicReference<MasterTitleEntry.Launch> handled = new AtomicReference<>();
        MasterTitleExitCoordinator coordinator = coordinator(launchCoordinator, atMasterTitle,
                runtimeReady, fadedFromBlack, new AtomicReference<>());
        coordinator.setStandaloneExitHandler(launch -> {
            handled.set(launch);
            runtimeReady.set(true);
        });
        MasterTitleEntry.Launch launch = new MasterTitleEntry.Launch(
                new MasterTitleEntry.Standalone("sample", "Sample", true),
                MasterTitleEntry.Action.CONTINUE);

        coordinator.exitStandalone(launch);

        assertSame(launch, handled.get());
        assertFalse(atMasterTitle.get(), "successful launch enters gameplay when handler leaves mode unchanged");
        assertTrue(fadedFromBlack.get());
        verify(launchCoordinator).prepareStandaloneExit();
        verify(launchCoordinator).stagePendingLaunchCallback();
    }

    @Test
    void stockExitPreservesStringHandlerAndSharedSuccessChoreography() {
        MasterTitleLaunchCoordinator launchCoordinator = mock(MasterTitleLaunchCoordinator.class);
        AtomicBoolean atMasterTitle = new AtomicBoolean(true);
        AtomicBoolean runtimeReady = new AtomicBoolean(false);
        AtomicReference<String> handled = new AtomicReference<>();
        MasterTitleExitCoordinator coordinator = coordinator(launchCoordinator, atMasterTitle,
                runtimeReady, new AtomicBoolean(), new AtomicReference<>());
        coordinator.setStockExitHandler(gameId -> {
            handled.set(gameId);
            runtimeReady.set(true);
        });

        coordinator.exitStock("s2", false);

        assertSame("s2", handled.get());
        assertFalse(atMasterTitle.get());
        verify(launchCoordinator).prepareExit("s2", false);
        verify(launchCoordinator).stagePendingLaunchCallback();
    }

    @Test
    void hostedExitBootsThroughTheStockHandlerWithItsLaunchProfile() {
        MasterTitleLaunchCoordinator launchCoordinator = mock(MasterTitleLaunchCoordinator.class);
        AtomicBoolean atMasterTitle = new AtomicBoolean(true);
        AtomicBoolean runtimeReady = new AtomicBoolean(false);
        AtomicReference<String> handled = new AtomicReference<>();
        MasterTitleExitCoordinator coordinator = coordinator(launchCoordinator, atMasterTitle,
                runtimeReady, new AtomicBoolean(), new AtomicReference<>());
        coordinator.setStockExitHandler(gameId -> {
            handled.set(gameId);
            runtimeReady.set(true);
        });

        coordinator.exitHosted(new MasterTitleEntry.Launch(
                new MasterTitleEntry.Hosted(com.openggf.game.GameId.SCD, "Sonic CD", "Sonic CD"),
                MasterTitleEntry.Action.NEW_GAME));

        assertSame("scd", handled.get());
        assertFalse(atMasterTitle.get());
        verify(launchCoordinator).prepareHostedExit("scd");
        verify(launchCoordinator, org.mockito.Mockito.never()).prepareExit("scd", false);
        verify(launchCoordinator).stagePendingLaunchCallback();
    }

    @Test
    void standaloneCompletionSavesAndClearsPendingWhenFadeCompletes() {
        MasterTitleLaunchCoordinator launchCoordinator = mock(MasterTitleLaunchCoordinator.class);
        AtomicBoolean saved = new AtomicBoolean(false);
        AtomicBoolean pending = new AtomicBoolean(false);
        AtomicBoolean musicFaded = new AtomicBoolean(false);
        AtomicReference<Runnable> fadeCompletion = new AtomicReference<>();
        MasterTitleExitCoordinator coordinator = new MasterTitleExitCoordinator(
                () -> launchCoordinator, () -> false, () -> true, () -> {}, () -> {},
                () -> saved.set(true), pending::set, () -> musicFaded.set(true), fadeCompletion::set);

        coordinator.startStandaloneCompletion();

        assertTrue(saved.get());
        assertTrue(pending.get());
        assertTrue(musicFaded.get());
        fadeCompletion.get().run();
        assertFalse(pending.get());
        verify(launchCoordinator).returnToMasterTitle();
    }

    private static MasterTitleExitCoordinator coordinator(
            MasterTitleLaunchCoordinator launchCoordinator,
            AtomicBoolean atMasterTitle,
            AtomicBoolean runtimeReady,
            AtomicBoolean fadedFromBlack,
            AtomicReference<Runnable> fadeCompletion) {
        return new MasterTitleExitCoordinator(
                () -> launchCoordinator,
                atMasterTitle::get,
                runtimeReady::get,
                () -> atMasterTitle.set(false),
                () -> fadedFromBlack.set(true),
                () -> {},
                ignored -> {},
                () -> {},
                fadeCompletion::set);
    }
}
