package com.openggf;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterAvailability;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.launch.HostedMediaLaunch;
import com.openggf.game.recording.HostedMediaIdentity;
import com.openggf.game.recording.RecordingLaunchContext;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.program.CdStageSelection;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.managers.SpriteManager;

import java.util.Objects;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import java.io.Closeable;
import java.io.IOException;
import com.openggf.game.patch.DeterministicPatchLaunches;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Composition-root context for resolving and publishing one gameplay team. */
final class GameplayTeamBootstrapContext {
    private final Supplier<CharacterAvailability> availabilitySupplier;
    private final boolean registryOnly;

    GameplayTeamBootstrapContext(Supplier<CharacterAvailability> availabilitySupplier) {
        this.availabilitySupplier = Objects.requireNonNull(availabilitySupplier, "availabilitySupplier");
        this.registryOnly = false;
    }

    private GameplayTeamBootstrapContext() {
        this.availabilitySupplier = null;
        this.registryOnly = true;
    }

    static GameplayTeamBootstrapContext registryOnly() {
        return new GameplayTeamBootstrapContext();
    }

    GameplayModeContext openAndLoad(GameModule rootModule, GameModule module,
                                    EngineContext engineServices,
                                    SonicConfigurationService configuration,
                                    int zone, int act,
                                    Consumer<GameplayModeContext> publishMode) throws java.io.IOException {
        return openAndLoad(rootModule, module, engineServices, configuration, zone, act, publishMode, null);
    }

    GameplayModeContext openAndLoad(GameModule rootModule, GameModule module,
            EngineContext engineServices, SonicConfigurationService configuration,
            int zone, int act, Consumer<GameplayModeContext> publishMode,
            com.openggf.mods.scene.ActLaunch launch) throws java.io.IOException {
        return openAndLoad(rootModule, module, engineServices, configuration,
                zone, act, publishMode, launch, null, null, null);
    }

    GameplayModeContext openNativeMenuLaunch(GameModule rootModule, GameModule module,
            EngineContext services, SonicConfigurationService configuration,
            int zone, int act, Consumer<GameplayModeContext> publishMode,
            com.openggf.game.GameplayLaunchTeam team,
            com.openggf.game.rewind.snapshot.GameStateSnapshot retainedProgress) throws IOException {
        return openNativeMenuLaunch(rootModule, module, services, configuration, zone, act,
                publishMode, team, retainedProgress, null);
    }

    GameplayModeContext openNativeMenuLaunch(GameModule rootModule, GameModule module,
            EngineContext services, SonicConfigurationService configuration,
            int zone, int act, Consumer<GameplayModeContext> publishMode,
            com.openggf.game.GameplayLaunchTeam team,
            com.openggf.game.rewind.snapshot.GameStateSnapshot retainedProgress,
            IoAction alternativeLoad) throws IOException {
        Objects.requireNonNull(team, "team");
        GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(), team);
        var selection = new com.openggf.game.save.SelectedTeam(team.main().persisted(),
                team.sidekicks().stream().map(com.openggf.game.CharacterKey::persisted).toList());
        var save = com.openggf.game.save.SaveSessionContext.noSave(
                module.getGameId().code(), selection, zone, act);
        return openAndLoad(rootModule, module, services, configuration, zone, act,
                publishMode, null, save, retainedProgress, alternativeLoad);
    }

    void openTitleRuntime(GameModule rootModule, GameModule module, EngineContext services,
            Consumer<GameplayModeContext> publishMode,
            com.openggf.game.rewind.snapshot.GameStateSnapshot progress) throws IOException {
        var mode = SessionManager.openGameplaySession(rootModule, module,
                StockGameDataSources.pinned(services.roms().getRom(), rootModule), null);
        GameplaySessionFactory.attachManagers(mode, services);
        publishMode.accept(mode);
        var team = GameplayTeamBootstrap.registerActiveTeam(module, mode.getSpriteManager(), services.configuration());
        mode.getCamera().setFocusedSprite(team.mainSprite());
        if (progress != null) {
            com.openggf.game.nativemenu.NativeMenuProgress.retainSpecialStageProgress(mode.getGameStateManager(), progress);
        }
    }

    private GameplayModeContext openAndLoad(GameModule rootModule, GameModule module,
            EngineContext engineServices, SonicConfigurationService configuration,
            int zone, int act, Consumer<GameplayModeContext> publishMode,
            com.openggf.mods.scene.ActLaunch launch,
            com.openggf.game.save.SaveSessionContext save,
            com.openggf.game.rewind.snapshot.GameStateSnapshot retainedProgress,
            IoAction alternativeLoad) throws IOException {
        Objects.requireNonNull(publishMode, "publishMode");
        GameplayModeContext gameplayMode = SessionManager.openGameplaySession(
                rootModule, module,
                StockGameDataSources.pinned(engineServices.roms().getRom(), rootModule), save);
        return bootstrapAndLoad(gameplayMode, module, engineServices, configuration, zone, act,
                publishMode, launch, retainedProgress, alternativeLoad);
    }

    private GameplayModeContext bootstrapAndLoad(GameplayModeContext gameplayMode, GameModule module,
            EngineContext engineServices, SonicConfigurationService configuration,
            int zone, int act, Consumer<GameplayModeContext> publishMode,
            com.openggf.mods.scene.ActLaunch launch,
            com.openggf.game.rewind.snapshot.GameStateSnapshot retainedProgress,
            IoAction alternativeLoad) throws IOException {
        GameplaySessionFactory.attachManagers(gameplayMode, engineServices);
        if (retainedProgress != null) {
            com.openggf.game.nativemenu.NativeMenuProgress.retainSpecialStageProgress(
                    gameplayMode.getGameStateManager(), retainedProgress);
        }
        SpriteManager sprites = gameplayMode.getSpriteManager();
        PlayableCharacterRegistry characters = gameplayMode.getWorldSession()
                .getPlayableCharacterRegistry();
        publishBootstrapAndLoad(gameplayMode, publishMode,
                () -> {
                    CharacterAvailability availability = resolveAvailability(characters);
                    return GameplayTeamBootstrap.registerActiveTeam(
                            module, characters, availability,
                            sprites, configuration, GameplayTeamBootstrap.DEFAULT_MAIN_X,
                            GameplayTeamBootstrap.DEFAULT_MAIN_Y,
                            ModCharacterFallbackFindings.sink(ModSubsystem.current().runtimeFindings()));
                },
                team -> {
                    gameplayMode.getCamera().setFocusedSprite(team.mainSprite());
                    gameplayMode.getCamera().updatePosition(true);
                },
                () -> {
                    if (launch != null) com.openggf.level.LevelSceneActAccess.prepareSpawn(gameplayMode.getLevelManager(), launch.spawnX(), launch.spawnY());
                    if (alternativeLoad == null) {
                        gameplayMode.getLevelManager().loadZoneAndAct(zone, act);
                    } else {
                        alternativeLoad.run();
                    }
                });
        return gameplayMode;
    }

    /** Recording and scene acts share this team's production publication/load owner. */
    void restartRecording(GameLoop loop, EngineContext engineServices,
            RecordingLaunchContext context) {
        Objects.requireNonNull(context, "context");
        var hostedGame = HostedMediaLaunch.hostedGame(context.gameId());
        try {
            if (hostedGame.isPresent()) {
                restartHostedRecording(loop, engineServices, context, hostedGame.get());
            } else {
                restartCartridgeRecording(loop, engineServices, context);
            }
            loop.setGameMode(com.openggf.game.GameMode.LEVEL);
            java.util.logging.Logger.getLogger(GameLoop.class.getName()).info("Restarted recording launch context: " + context.gameId()
                    + " zone " + context.zone() + " act " + context.act()
                    + " team " + context.mainCharacter());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Failed to restart recording: " + e.getMessage(), e);
        }
    }

    private static void applyRecordingConfiguration(SonicConfigurationService configuration,
            RecordingLaunchContext context) {
        configuration.clearSessionOverrides();
        configuration.setSessionOverride(SonicConfiguration.DEFAULT_ROM, context.gameId());
        configuration.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, context.debugToolsEnabled());
        configuration.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, context.mainCharacter());
        configuration.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", context.sidekickCharacters()));
        configuration.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        configuration.setSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY, context.objectSlotCapacity());
        configuration.resolveDisplayAspect();
    }

    private void restartCartridgeRecording(GameLoop loop, EngineContext engineServices,
            RecordingLaunchContext context) throws IOException {
        SonicConfigurationService configuration = engineServices.configuration();
        applyRecordingConfiguration(configuration, context);
        // Audio must release the reader this restart is about to retire.
        engineServices.audio().setRom(null);
        engineServices.roms().close();
        Rom rom = engineServices.roms().getRom();
        GameModule rootModule = engineServices.romDetection()
                .detectAndCreateModule(rom)
                .orElseThrow(() -> new IOException(
                        "ROM not recognized for recording launch context: " + context.gameId()));

        GameModule module = DeterministicPatchLaunches.forRecording(
                engineServices.moduleResolutionService(), rootModule, context);
        engineServices.audio().setAudio(module.getAudioProfile(), module.getPolicies().audio());
        engineServices.audio().setRom(rom);
        loop.resetModuleScopedProviders();

        // Recording and playback both replace the world. Publish its camera,
        // sprites and level to the host that draws them as well as the loop.
        openAndLoad(rootModule, module, engineServices, configuration, context.zone(), context.act(),
                mode -> {
                    GameplayRunRouting.beginUserRecording(mode.getWorldSession());
                    loop.publishNativeGameplayMode(mode);
                });
    }

    private void restartHostedRecording(GameLoop loop, EngineContext engineServices,
            RecordingLaunchContext context, GameId gameId) throws IOException {
        var root = GameModuleRegistry.createStockModule(gameId);
        var media = HostedGameMedia.of(root);
        var configuration = engineServices.configuration();
        var stage = recordingStage(context);
        var disc = (CdDiscDataSource) media.openConfiguredMedia(configuration);
        try (var launch = new HostedStageLaunch(disc, loop, configuration)) {
            if (!HostedMediaIdentity.ofContentIdentity(gameId.code(), disc.identity()).equals(
                    context.hostedMediaIdentity())) {
                throw new IOException("The Sonic CD disc does not match the recording's media identity");
            }

            ModSubsystem.disableCurrentSessionForDeterminism();
            var module = DeterministicPatchLaunches.forRecording(
                    engineServices.moduleResolutionService(), root, context);
            applyRecordingConfiguration(configuration, context);
            // Both Record and Playback restart the act without going through HostedMediaLaunch.
            // A user movie identifies its game disc. Its optional music disc has no say in the clock.
            launch.recordingConfigured = true;
            media.videoRegion(disc).ifPresent(region ->
                    configuration.setSessionOverride(SonicConfiguration.REGION, region.name()));
            openHostedAndLoad(loop, engineServices, root, module, launch, context.zone(), context.act(), gameplay -> {
                GameplayRunRouting.beginUserRecording(gameplay.getWorldSession());
                var scenes = module.getGameService(CdSceneCoordinator.class);
                // Enter the selected payload as a fresh stage so IPX can also handle its exit.
                int selection = CdStageSelection.read(scenes.data()).stream()
                        .filter(row -> row.stage().orElse(null) == stage)
                        .findFirst().orElseThrow(() -> new IOException(
                                "No Sonic CD stage-select entry for " + stage)).index();
                scenes.stageSelected(selection);
                gameplay.getLevelManager().loadZoneAndAct(context.zone(), context.act());
            });
        }
    }

    void loadHostedTrace(GameLoop loop, EngineContext engineServices, GameModule module,
                         CdStageReplaySession session) throws IOException {
        var configuration = engineServices.configuration();
        var disc = (CdDiscDataSource) HostedGameMedia.of(module).openConfiguredMedia(configuration);
        try (var launch = new HostedStageLaunch(disc, loop, configuration)) {
            session.prepareStageLoad(module, disc);
            ModSubsystem.disableCurrentSessionForDeterminism();
            openHostedAndLoad(loop, engineServices, module, module, launch,
                    session.level().zone(), session.level().act(), gameplay -> {
                        com.openggf.game.session.GameplayRunRouting.beginOriginalRecordingReplay(gameplay.getWorldSession());
                        gameplay.getLevelManager().loadZoneAndAct(session.level().zone(), session.level().act());
                        session.validateLoadedStage();
                    });
        }
    }

    private void openHostedAndLoad(GameLoop loop, EngineContext engineServices, GameModule root,
            GameModule module, HostedStageLaunch launch, int zone, int act, HostedLoad load) throws IOException {
        engineServices.audio().setRom(null);
        engineServices.roms().close();
        loop.resetModuleScopedProviders();

        var gameplay = SessionManager.openOwnedGameplaySession(root, module, launch.disc);
        launch.worldOwnsDisc = true;
        engineServices.audio().setAudio(module.getAudioProfile(), module.getPolicies().audio());
        bootstrapAndLoad(gameplay, module, engineServices, engineServices.configuration(), zone, act,
                loop::publishNativeGameplayMode, null, null, () -> load.run(gameplay));
        launch.loaded = true;
    }

    @FunctionalInterface
    private interface HostedLoad {
        void run(GameplayModeContext gameplay) throws IOException;
    }

    /** Releases launch resources while keeping a failed launch primary if teardown also fails. */
    private static final class HostedStageLaunch implements Closeable {
        private final CdDiscDataSource disc;
        private final GameLoop loop;
        private final SonicConfigurationService configuration;
        private boolean recordingConfigured;
        private boolean worldOwnsDisc;
        private boolean loaded;

        HostedStageLaunch(CdDiscDataSource disc, GameLoop loop, SonicConfigurationService configuration) {
            this.disc = disc;
            this.loop = loop;
            this.configuration = configuration;
        }

        @Override
        public void close() throws IOException {
            if (!worldOwnsDisc) {
                if (recordingConfigured) configuration.clearSessionOverrides();
                disc.close();
            } else if (!loaded) {
                try {
                    SessionManager.clear();
                } finally {
                    configuration.clearSessionOverrides();
                    loop.setGameplayMode(null);
                }
            }
        }
    }

    private static com.openggf.game.soniccd.CdStagePayload recordingStage(RecordingLaunchContext context)
            throws IOException {
        if (context.hostedMediaIdentity() == null || !context.gameId().equals(context.hostedMediaIdentity().game())) {
            throw new IOException("Sonic CD recording requires a disc identity");
        }
        try {
            return SonicCdZoneRegistry.payload(context.zone(), context.act());
        } catch (IndexOutOfBoundsException invalid) {
            throw new IOException("Invalid Sonic CD stage in recording", invalid);
        }
    }

    static <T> T publishBootstrapAndLoad(GameplayModeContext gameplayMode,
                                         Consumer<GameplayModeContext> publishMode,
                                         Supplier<T> bootstrapTeam,
                                         Consumer<T> prepareLevel,
                                         IoAction loadLevel) throws java.io.IOException {
        publishMode.accept(gameplayMode);
        T team = bootstrapTeam.get();
        prepareLevel.accept(team);
        loadLevel.run();
        return team;
    }

    @FunctionalInterface
    interface IoAction {
        void run() throws java.io.IOException;
    }

    CharacterAvailability resolveAvailability(PlayableCharacterRegistry characters) {
        Objects.requireNonNull(characters, "characters");
        if (registryOnly) {
            return CharacterAvailability.fromRegistry(characters);
        }
        return Objects.requireNonNull(availabilitySupplier.get(),
                "availabilitySupplier returned null");
    }
}
