package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.RomlessSmpsSource;
import com.openggf.control.InputHandler;
import com.openggf.game.*;
import com.openggf.game.internal.NativeLevelSelectLaunch;
import com.openggf.game.internal.TitleReturningLevelSelect;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.nativemenu.NativeExtra;
import com.openggf.game.nativemenu.NativeMenuController;
import com.openggf.game.nativemenu.NativeMenuHostContext;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.nativemenu.NativeMenuScreen.RetainedProgress;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.startup.DataSelectPresentationResolution;
import com.openggf.game.startup.StartupRouteResolver;
import com.openggf.game.startup.TitleActionRoute;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.PaletteUploadPresentation;

import java.io.IOException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/** Title destination selection and native menu dispatch, owned by one game loop. */
final class GameLoopNativeMenus {
    private static final Logger LOGGER = Logger.getLogger(GameLoop.class.getName());
    private final GameLoop loop;
    private final NativeMenuController nativeMenus;
    private final EngineContext engineServices;
    private final AudioManager audioManager;
    private final StartupRouteResolver startupRouteResolver;
    private final Supplier<GameplayTeamBootstrapContext> bootstrap;
    private final Supplier<DataSelectProvider> dataSelectProvider;
    private final Runnable initializeDataSelect;
    private final Runnable enterLevelSelect;
    private final Runnable enterLevelSelectFromTitle;
    private final BiConsumer<Integer, Integer> startLevel;
    private final Consumer<GameplayModeContext> publisher;
    private final Supplier<InputHandler> input;
    private final Supplier<GameMode> currentMode;

    GameLoopNativeMenus(GameLoop loop, NativeMenuController nativeMenus, EngineContext engineServices,
            AudioManager audioManager, StartupRouteResolver startupRouteResolver,
            Supplier<GameplayTeamBootstrapContext> bootstrap, Supplier<DataSelectProvider> dataSelectProvider,
            Runnable initializeDataSelect, Runnable enterLevelSelect, Runnable enterLevelSelectFromTitle,
            BiConsumer<Integer, Integer> startLevel, Consumer<GameplayModeContext> publisher,
            Supplier<InputHandler> input, Supplier<GameMode> currentMode) {
        this.loop = loop;
        this.nativeMenus = nativeMenus;
        this.engineServices = engineServices;
        this.audioManager = audioManager;
        this.startupRouteResolver = startupRouteResolver;
        this.bootstrap = bootstrap;
        this.dataSelectProvider = dataSelectProvider;
        this.initializeDataSelect = initializeDataSelect;
        this.enterLevelSelect = enterLevelSelect;
        this.enterLevelSelectFromTitle = enterLevelSelectFromTitle;
        this.startLevel = startLevel;
        this.publisher = publisher;
        this.input = input;
        this.currentMode = currentMode;
    }

    GameMode initializeTitleScreen(boolean directTitle) {
        LOGGER.info("Initializing game in Title Screen mode");
        initializeMenuAudio();
        GameMode previous = loop.changeGameModeForBoundary(GameMode.TITLE_SCREEN);
        loop.camera.setX((short) 0);
        loop.camera.setY((short) 0);
        var title = loop.getTitleScreenProviderLazy();
        if (directTitle && title instanceof TitleAttractDemo.TitleClock clock) {
            clock.initializeDirectTitle();
        } else if (title != null) {
            title.initialize();
        }
        return previous;
    }

    void initializeMenuAudio() {
        var module = GameServices.module();
        var profile = module.getAudioProfile();
        try {
            // ROM-less profiles supply their own sound data. A cartridge lookup
            // can fail on a disc-only setup.
            var rom = profile instanceof RomlessSmpsSource ? null : engineServices.roms().getRom();
            AudioManagerInternalAccess.installMatchedSource(audioManager, rom, profile, module.getPolicies().audio());
            audioManager.setSoundMap(profile == null ? null : profile.getSoundMap());
        } catch (IOException e) {
            throw new RuntimeException("Failed to load ROM for menu audio", e);
        }
    }

    void exitTitleScreen() {
        TitleScreenProvider titleScreen = loop.getTitleScreenProviderLazy();
        if (titleScreen == null) {
            return;
        }

        TitleActionRoute route = resolveTitleActionRoute(titleScreen);

        // Sonic 1 level select: immediate transition, no fade, music continues.
        // The original game loads Pal_LevelSel and clears the BG plane instantly.
        // Title screen art data is kept loaded so it can be rendered behind the
        // level select text with the brown/sepia palette tint.
        if (route == TitleActionRoute.LEVEL_SELECT && titleScreen.supportsLevelSelectOverlay()) {
            enterLevelSelectFromTitle.run();
            return;
        }

        if (shouldFadeTitleScreenExit(route) && loop.fadeManager.isActive()) {
            return;
        }

        // Fade out title music
        audioManager.fadeOutMusic();

        if (shouldFadeTitleScreenExit(route)) {
            GameLoopPlcLifecycle.startToBlack(loop.resolveGameplayModeContext(), loop.fadeManager,
                    () -> doExitTitleScreen(route));
            LOGGER.info("Title screen exit fading to " + route);
            return;
        }

        doExitTitleScreen(route);
        LOGGER.info("Title screen exit routed directly to " + route);
    }

    void doExitTitleScreen() {
        TitleScreenProvider titleScreen = loop.getTitleScreenProviderLazy();
        doExitTitleScreen(resolveTitleActionRoute(titleScreen));
    }

    void doExitTitleScreen(TitleActionRoute route) {
        TitleScreenProvider titleScreen = loop.getTitleScreenProviderLazy();
        // reset() may discard a creator title's selection. Resolve the complete
        // destination while the exiting provider still owns that selection.
        int zone = titleStartZone();
        int act = titleStartAct(zone);
        if (titleScreen != null) {
            titleScreen.reset();
        }

        executeTitleActionRoute(route, zone, act);
    }

    int titleStartAct(int zone) {
        var provider = loop.getTitleScreenProviderLazy();
        var module = GameServices.module();
        var registry = module != null ? module.getZoneRegistry() : null;
        if (provider == null || registry == null) {
            return 0;
        }
        int count = Math.max(1, registry.getActCount(zone));
        return Math.clamp(provider.startActIndex(), 0, count - 1);
    }

    int titleStartZone() {
        TitleScreenProvider titleScreen = loop.getTitleScreenProviderLazy();
        var module = GameServices.module();
        var registry = module != null ? module.getZoneRegistry() : null;
        if (titleScreen == null || registry == null) {
            return 0;
        }
        int zone = titleScreen.startZoneIndex();
        return zone >= 0 && zone < registry.getZoneCount() ? zone : 0;
    }

    void handleTitleScreenExitFromProvider() {
        TitleScreenProvider titleScreen = loop.getTitleScreenProviderLazy();
        if (titleScreen == null) {
            return;
        }

        TitleActionRoute route = resolveTitleActionRoute(titleScreen);
        // Provider callbacks fire after the provider has already finished its
        // own staged exit, so this path must hand off directly.
        if (route == TitleActionRoute.LEVEL_SELECT && titleScreen.supportsLevelSelectOverlay()) {
            enterLevelSelectFromTitle.run();
            return;
        }

        if (shouldFadeTitleScreenExit(route) && loop.fadeManager.isActive()) {
            return;
        }

        if (shouldFadeTitleScreenExit(route)) {
            GameLoopPlcLifecycle.startToBlack(loop.resolveGameplayModeContext(), loop.fadeManager,
                    () -> doExitTitleScreen(route));
            return;
        }

        doExitTitleScreen(route);
    }

    TitleActionRoute resolveTitleActionRoute(TitleScreenProvider titleScreen) {
        var gameModule = GameServices.module();
        if (gameModule == null || titleScreen == null) {
            return TitleActionRoute.LEVEL;
        }
        TitleScreenProvider.TitleScreenAction exitAction = titleScreen.consumeExitAction();
        if (exitAction == null) {
            exitAction = TitleScreenProvider.TitleScreenAction.OTHER;
        }
        boolean levelSelectAllowed = !gameModule.suppressesLevelSelect();
        if (!levelSelectAllowed && exitAction == TitleScreenProvider.TitleScreenAction.LEVEL_SELECT) {
            exitAction = TitleScreenProvider.TitleScreenAction.ONE_PLAYER;
        }
        var presentation = resolveDataSelectPresentation();
        var hosted = gameModule.getGameService(com.openggf.game.internal.HostedDataSelect.class);
        if (hosted != null && !hosted.requestedFromTitle()) {
            presentation = new DataSelectPresentationResolution(false, null);
        }
        return startupRouteResolver.resolveTitleAction(
                gameModule,
                presentation,
                true,
                levelSelectAllowed && loop.configService.getBoolean(SonicConfiguration.LEVEL_SELECT_ON_STARTUP),
                exitAction);
    }

    DataSelectPresentationResolution resolveDataSelectPresentation() {
        var gameModule = GameServices.module();
        if (gameModule == null) {
            return new DataSelectPresentationResolution(false, null);
        }

        DataSelectProvider dataSelectProvider = this.dataSelectProvider.get();
        boolean dataSelectEligible = dataSelectProvider != null
                && !(dataSelectProvider instanceof NoOpDataSelectProvider);
        boolean crossGameEnabled = loop.configService.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED);
        boolean s3kConfiguredDonor = "s3k".equalsIgnoreCase(
                loop.configService.getString(SonicConfiguration.CROSS_GAME_SOURCE));
        // All modules that expose a DataSelectPresentationProvider use the
        // S3K presentation manager as their delegate. Resolve the presentation
        // game as S3K so the startup router recognises the donated screen for
        // S1/S2 hosts.
        GameId presentationId = gameModule.getGameId();
        if (dataSelectEligible
                && dataSelectProvider instanceof com.openggf.game.dataselect.DataSelectPresentationProvider) {
            boolean nativeS3kDataSelect = gameModule.getGameId() == GameId.S3K;
            boolean donatedS3kDataSelect = crossGameEnabled && (s3kConfiguredDonor
                    || com.openggf.game.CrossGameFeatureProvider.isS3kDonorActive());
            if (nativeS3kDataSelect || donatedS3kDataSelect) {
                presentationId = GameId.S3K;
            } else {
                dataSelectEligible = false;
            }
        }
        return new DataSelectPresentationResolution(dataSelectEligible, presentationId);
    }

    boolean shouldFadeTitleScreenExit(TitleActionRoute route) {
        return route == TitleActionRoute.DATA_SELECT || route == TitleActionRoute.LEVEL;
    }

    void executeTitleActionRoute(TitleActionRoute route, int zone, int act) {
        switch (route) {
            case DATA_SELECT -> initializeDataSelect.run();
            case LEVEL_SELECT -> enterLevelSelect.run();
            case TWO_PLAYER -> openNativeTitleMode(false);
            case OPTIONS -> openNativeTitleMode(true);
            case LEVEL -> {
                var module = GameServices.module();
                var modes = module == null ? null : module.getGameService(
                        com.openggf.game.nativemenu.NativeTitleModeProvider.class);
                var nativeExit = modes == null ? com.openggf.game.nativemenu.NativeMenuScreen.Exit.NONE
                        : modes.singlePlayerTitleExit();
                if (nativeExit.destination() == com.openggf.game.nativemenu.NativeMenuScreen.Destination.LEVEL) {
                    startNativeMenuLevel(nativeExit);
                } else startLevel.accept(zone, act);
            }
            case OTHER -> startLevel.accept(zone, act);
        }
    }

    private NativeMenuHostContext nativeMenuHostContext() {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null) {
            throw new IllegalStateException("Native menu visit requires an attached root world");
        }
        return new NativeMenuHostContext(engineServices, world.rootGameModule(),
                input.get(), publisher);
    }

    // A competition act can replace the cartridge world. Keep the title's modules and
    // the progress bank that receives P1's special-stage progress when the visit resets.
    private record CompetitionTitle(GameModule root, GameModule module, GameStateManager progress) { }
    private CompetitionTitle competitionTitle;

    private boolean openTitleMenu(NativeMenuScreen screen) {
        if (!nativeMenus.open(screen)) return false;
        var world = SessionManager.getCurrentWorldSession();
        competitionTitle = screen.mode() == GameMode.COMPETITION_MENU
                ? new CompetitionTitle(world.rootGameModule(), world.resolvedGameModule(), loop.gameState)
                : null;
        return true;
    }

    void close() {
        competitionTitle = null;
        nativeMenus.close();
    }

    void closeForTitle() {
        var title = competitionTitle;
        close();
        restoreRetiredWorld(title);
    }

    private void restoreRetiredWorld(CompetitionTitle title) {
        if (title != null && SessionManager.getCurrentWorldSession() == null) {
            openTitleRuntime(title.root(), title.module(), title.progress().capture());
        }
    }

    private NativeExtra pendingExtra;
    private Consumer<NativeExtra> extraLaunchHandler;

    void setExtraLaunchHandler(Consumer<NativeExtra> handler) {
        extraLaunchHandler = java.util.Objects.requireNonNull(handler);
    }

    /** Holds a built-in extra until the master title's update has returned; null clears it. */
    void requestExtra(NativeExtra extra) {
        pendingExtra = extra;
    }

    /** Launches the pending extra's host game once no fade is running; true when it did. */
    boolean launchPendingExtra() {
        if (pendingExtra == null || loop.resolveFadeManager().isActive()) return false;
        var extra = pendingExtra;
        pendingExtra = null;
        loop.fadeOutTo(() -> extraLaunchHandler.accept(extra));
        return true;
    }

    /** Starts the special stage the open native screen armed on the module's provider. */
    private void enterNativeMenuSpecialStage() {
        var module = GameServices.module();
        var provider = module == null ? null : module.getSpecialStageProvider();
        if (!(provider instanceof com.openggf.game.nativemenu.NativeMenuSpecialStage nativeStage)
                || !nativeStage.returnsToNativeMenu() || nativeMenus.screen() == null) {
            throw new IllegalStateException("Native special-stage launch requires an armed provider and screen");
        }
        // The screen wrote the special stage's game mode itself: no level, ring flash,
        // power-up clear or entry sound. The stage's own fade-to-white runs over the screen.
        loop.doEnterSpecialStage(provider, nativeStage.nativeMenuStageIndex(), false);
    }

    /** True while a native-launched stage's entry fade still shows the launching screen. */
    static boolean entryShowsNativeMenu(com.openggf.game.nativemenu.NativeMenuScreen screen,
                                        com.openggf.game.SpecialStageProvider active) {
        return screen != null && active instanceof com.openggf.game.nativemenu.NativeMenuSpecialStage stage
                && stage.returnsToNativeMenu();
    }

    /**
     * Shows a built-in extra's first screen in place of its freshly loaded host
     * game's title. The screen runs its own palette fades, so the launch's
     * fade-in is dropped.
     */
    void openNativeExtra(NativeExtra extra) throws IOException {
        var screen = extra.open(nativeMenuHostContext());
        loop.resolveFadeManager().cancel();
        if (!nativeMenus.open(screen)) return;
        loop.camera.setX((short) 0);
        loop.camera.setY((short) 0);
        loop.setGameMode(screen.mode());
    }

    void openNativeTitleMode(boolean options) {
        var module = GameServices.module();
        var provider = module == null ? null : module.getGameService(
                com.openggf.game.nativemenu.NativeTitleModeProvider.class);
        var screen = provider == null ? null
                : options ? provider.optionsScreen() : provider.competitionScreen(nativeMenuHostContext());
        if (!openTitleMenu(screen)) {
            // An action token is not permission to boot an ordinary one-player
            // world as competition. Only a connected native provider can launch it.
            loop.setGameMode(GameMode.TITLE_SCREEN);
            var title = loop.getTitleScreenProviderLazy();
            if (title != null) title.initialize();
            return;
        }
        loop.camera.setX((short) 0);
        loop.camera.setY((short) 0);
        loop.setGameMode(screen.mode());
    }

    Object touchScreen() { return nativeMenus.screen(); }

    void updateNativeMenuMode() {
        var exit = nativeMenus.update(input.get(), loop.resolveFadeManager().isActive());
        var screen = nativeMenus.screen();
        if (screen == null) return;
        switch (exit.destination()) {
            case NONE -> { }
            case TITLE_SCREEN -> {
                closeForTitle();
                loop.initializeTitleScreenMode();
            }
            case SEGA_SCREEN -> {
                closeForTitle();
                // TwoPlayerResultsDone_Game enters SegaScreen. The title provider's
                // initialize() begins at SEGA_LOGO, as the GAME OVER exit does.
                GameLoopGameOverExit.startToBlack(GameOverExit.TITLE_SCREEN, loop.levelManager,
                        audioManager, loop.resolveFadeManager(), loop.resolveGameplayModeContext(),
                        () -> GameLoopGameOverExit.exitToTitleScreen(loop.spriteManager, loop.levelManager,
                                loop.camera, () -> loop.setGameMode(GameMode.TITLE_SCREEN),
                                loop.getTitleScreenProviderLazy(), loop.resolveFadeManager(),
                                loop.resolveGameplayModeContext()));
            }
            case COMPETITION -> {
                var module = GameServices.module();
                var provider = module == null ? null : module.getGameService(
                        com.openggf.game.nativemenu.NativeTitleModeProvider.class);
                var competition = provider == null ? null : provider.competitionScreen(nativeMenuHostContext());
                if (competition == null) {
                    screen.initialize();
                } else if (openTitleMenu(competition)) {
                    loop.setGameMode(competition.mode());
                }
            }
            case LEVEL -> startNativeMenuLevel(exit);
            // The screen stays open: its last frame shows under the stage's
            // entry fade, and the stage hands control back to it.
            case SPECIAL_STAGE -> enterNativeMenuSpecialStage();
        }
    }

    void completeFrame() {
        if (!nativeMenus.completeFrame()) return;
        var screen = nativeMenus.screen();
        var previous = currentMode.get();
        if (screen == null || !NativeMenuController.handles(previous) || screen.mode() == previous) return;
        // An arena can retire its world on the way to results or selection,
        // while the same competition screen continues to own input.
        if (previous == GameMode.COMPETITION) restoreRetiredWorld(competitionTitle);
        loop.setGameMode(screen.mode());
    }

    void startAttractDemo(TitleAttractDemo.Launch launch, GameLoopSpecialStageLifecycle stages) {
        audioManager.fadeOutMusic();
        switch (launch.destination()) {
            case TitleAttractDemo.Destination.Level level ->
                    startNativeMenuLevel(new com.openggf.game.nativemenu.NativeMenuScreen.Exit(
                            com.openggf.game.nativemenu.NativeMenuScreen.Destination.LEVEL,
                            level.team(), !launch.retainProgress(), level.zone(), level.act()), level.checkpoint());
            case TitleAttractDemo.Destination.SpecialStage stage -> {
                var world = SessionManager.getCurrentWorldSession();
                var progress = launch.retainProgress() ? GameServices.gameState().capture() : null;
                openTitleRuntime(world.rootGameModule(), world.resolvedGameModule(), progress);
                var provider = loop.getActiveSpecialStageProvider();
                if (provider == null || !provider.hasSpecialStages()) {
                    throw new IllegalStateException("Attract demo requires a special-stage provider");
                }
                stages.doEnterSpecialStage(provider, stage.stageIndex(), false,
                        com.openggf.game.SpecialStageStartupPolicy.FAST, stage.rewardKind());
            }
            case TitleAttractDemo.Destination.NativeScreen factory -> {
                var screen = factory.open(nativeMenuHostContext(), launch.playback());
                if (nativeMenus.open(screen)) loop.setGameMode(screen.mode());
            }
        }
    }

    void restoreAttractTitle(GameModule root, GameModule module,
            com.openggf.game.rewind.snapshot.GameStateSnapshot progress) {
        close();
        var graphics = engineServices.graphics();
        graphics.clearPaletteFadePresentation();
        // No more level V-ints will publish the clear. Return to immediate palette
        // uploads before the logo or title loads its own colours.
        PaletteUploadPresentation.release(graphics);
        loop.resolveFadeManager().cancel();
        openTitleRuntime(root, module, progress);
    }

    private void openTitleRuntime(GameModule root, GameModule module,
            com.openggf.game.rewind.snapshot.GameStateSnapshot progress) {
        try {
            bootstrap.get().openTitleRuntime(root, module, engineServices, publisher, progress);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException("Cannot open the cartridge title runtime", failure);
        }
    }

    void startNativeMenuLevel(com.openggf.game.nativemenu.NativeMenuScreen.Exit exit) {
        startNativeMenuLevel(exit, null);
    }

    private void startNativeMenuLevel(com.openggf.game.nativemenu.NativeMenuScreen.Exit exit,
                                      RespawnState checkpoint) {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null || exit.team() == null) {
            throw new IllegalStateException("Native level launch requires a world and exact team");
        }
        var progress = exit.resetProgress() ? null : GameServices.gameState().capture();
        var launchPublisher = publisher;
        if (exit.retainedProgress() == RetainedProgress.SPECIAL_STAGES_AND_CONTINUES) {
            int continues = progress.continues();
            launchPublisher = mode -> {
                NativeGameStateOps.restoreContinues(mode.getGameStateManager(), continues);
                publisher.accept(mode);
            };
        }
        var root = world.rootGameModule();
        var module = world.getGameModule();
        close();
        try {
            bootstrap.get().openNativeMenuLaunch(root, module, engineServices,
                    loop.configService, exit.zone(), exit.act(), launchPublisher, exit.team(), progress,
                    checkpoint == null ? null : () -> com.openggf.level.LevelEntryInitialization.loadDemoCheckpoint(
                            GameServices.level(), exit.zone(), exit.act(), checkpoint));
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load native menu launch", failure);
        }
        loop.setGameMode(GameMode.LEVEL);
        GameLoopPlcLifecycle.startFromBlack(loop.resolveGameplayModeContext(), loop.fadeManager, null);
    }
    void exitLevelSelect(LevelSelectProvider menu, Runnable returnToTitle, Runnable startNewRun,
                         GameLoopSpecialStageLifecycle stages, GameLoopBonusStageSession bonus) {
        FadeManager fade = loop.resolveFadeManager();
        if (fade.isActive()) {
            return;
        }

        var launch = menu instanceof NativeLevelSelectLaunch nativeMenu ? nativeMenu.nativeLaunch() : null;
        if (TitleReturningLevelSelect.exitToTitle(menu)) {
            GameLoopPlcLifecycle.startToBlack(loop.resolveGameplayModeContext(), fade, returnToTitle);
        } else if (launch != null) {
            if (launch.special() != null) {
                startLevelSelectSpecialStage(menu, launch, fade, startNewRun, stages);
            } else {
                startNativeLevelSelectLaunch(menu, launch, fade, startNewRun, bonus);
            }
        } else if (menu.isSpecialStageSelected()) {
            menu.reset();
            loop.setGameMode(GameMode.LEVEL);
            menu.onGameplayStart();
            stages.enterSpecialStage(SpecialStageEntryRequest.ordinary());
        } else if (menu.isSoundTestSelected()) {
            menu.reset();
        } else {
            int zone = menu.getSelectedZone();
            int act = menu.getSelectedAct();
            menu.reset();
            GameServices.gameState().startNewGameFromTitle(); // LevSel_Level (sonic.asm:2270-2283).
            startNewRun.run();
            menu.onGameplayStart();
            audioManager.fadeOutMusic();
            GameLoopPlcLifecycle.startToBlack(loop.resolveGameplayModeContext(), fade,
                    () -> loadLegacyLevelSelectZone(zone, act));
        }
    }

    private void startLevelSelectSpecialStage(LevelSelectProvider menu, NativeLevelSelectLaunch.Launch launch,
            FadeManager fade, Runnable startNewRun, GameLoopSpecialStageLifecycle stages) {
        // LevelSelect_SpecialStage (sonic3k.asm:10145-10160) dispatches directly.
        // SpecialStage (sonic3k.asm:10621-10629) stops the music, then fades the menu's last picture.
        audioManager.stopMusic();
        var special = launch.special();
        // The menu updates after the fade tick. The next V-int publishes the original palette
        // before the first colour pass of Pal_FadeToWhite (sonic3k.asm:5264-5274).
        GameLoopPlcLifecycle.startToWhiteAfterFrameFadeTick(loop.resolveGameplayModeContext(), fade, () -> {
            var request = special.request().apply(loop.getInputHandler());
            menu.reset();
            // A menu visit has no source level or sanctuary entry. The results exit
            // loads the starting level once, after the stage.
            openLevelSelectLaunch(launch, special.returnZone(), special.returnAct(), () -> { });
            startNewRun.run();
            stages.enterLevelSelectSpecialStage(request);
        });
    }

    private void startNativeLevelSelectLaunch(LevelSelectProvider menu, NativeLevelSelectLaunch.Launch launch,
            FadeManager fade, Runnable startNewRun, GameLoopBonusStageSession bonus) {
        int zone = menu.getSelectedZone();
        int act = menu.getSelectedAct();
        menu.reset();
        audioManager.fadeOutMusic();
        GameLoopPlcLifecycle.startToBlack(loop.resolveGameplayModeContext(), fade, () -> {
            loop.setGameMode(GameMode.LEVEL);
            openLevelSelectLaunch(launch, zone, act, launch.bonus() == null ? null
                    : () -> bonus.doEnterBonusStage(GameServices.module().getBonusStageProvider(), launch.bonus(), null));
            startNewRun.run();
            if (launch.bonus() == null) {
                GameLoopPlcLifecycle.startFromBlack(loop.resolveGameplayModeContext(), loop.fadeManager, null);
            }
        });
    }

    private void openLevelSelectLaunch(NativeLevelSelectLaunch.Launch launch, int zone, int act,
            GameplayTeamBootstrapContext.IoAction alternativeLoad) {
        var world = SessionManager.getCurrentWorldSession();
        var module = world.getGameModule();
        var progress = loop.gameState.capture();
        try {
            bootstrap.get().openNativeMenuLaunch(world.rootGameModule(), module, engineServices, loop.configService,
                    zone, act, publisher, launch.team(), progress, alternativeLoad);
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load native level-select launch", failure);
        }
    }

    private void loadLegacyLevelSelectZone(int zone, int act) {
        GameMode oldMode = loop.changeGameModeForBoundary(GameMode.LEVEL);
        try {
            loop.levelManager.loadZoneAndAct(zone, act);
        } catch (IOException failure) {
            throw new RuntimeException("Failed to load zone " + zone + " act " + act, failure);
        }
        if (loop.gameModeChangeListener != null) {
            loop.gameModeChangeListener.onGameModeChanged(oldMode, currentMode.get());
        }
        GameLoopPlcLifecycle.startFromBlack(loop.resolveGameplayModeContext(), loop.fadeManager, null);
    }

}
