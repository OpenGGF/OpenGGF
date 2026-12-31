package com.openggf;

import com.openggf.audio.AudioRules;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Optional;
import java.util.HashMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import com.openggf.level.SolidTile;
import com.openggf.level.Pattern;
import com.openggf.level.Palette;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Chunk;
import com.openggf.level.Block;
import com.openggf.level.AbstractLevel;
import com.openggf.game.sonic2.ButtonVineTriggerManager;
import com.openggf.game.sonic1.Sonic1SwitchManager;
import com.openggf.game.GameDataSource;
import com.openggf.game.session.EngineServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.InOrder;
import com.openggf.control.GamepadInputManager;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.audio.AudioManager;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.FrameRateResolver;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.dataselect.DataSelectExitTransition;
import com.openggf.game.session.EngineContext;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.GameModule;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.MasterTitleEntry;
import com.openggf.game.BonusStageState;
import com.openggf.game.EndingPhase;
import com.openggf.game.EndingProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.TitleScreenProvider.TitleScreenAction;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.dataselect.DataSelectSessionController;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.MasterTitleLaunchCoordinator;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.sonic3k.dataselect.S3kDataSelectManager;
import com.openggf.graphics.FadeManager;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.game.recording.UserRecordingRuntimeControls;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Tests for GameLoop class - the core game logic that can run headlessly.
 * These tests verify game state transitions and mode switching
 * without requiring an OpenGL context.
 */
@Isolated
public class TestGameLoop {

    @Test
    void palFrameCadenceUsesFiftyHz() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(SonicConfiguration.REGION, "PAL");
        config.setConfigValue(SonicConfiguration.FPS, 60);
        assertEquals(50, FrameRateResolver.effective(config));
    }

    private GameLoop gameLoop;
    private InputHandler mockInputHandler;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"bonus", "ending"})
    void deferredLoadAbortEscapesBonusAndEndingIoFallbacks(String route) throws Exception {
        var boundary = new com.openggf.mods.code.ModFaultBoundary(Map.of(), new com.openggf.mods.ModRuntimeFindingStore(),
                owners -> new com.openggf.mods.ModStateSaveResult.Saved(), owners -> {});
        var failure = com.openggf.level.DecodedLevelTransformAssertions.deferredCallbackLoadFailure(
                () -> boundary.run("owner", () -> { throw new IllegalStateException("deferred load"); }));
        var levels = mock(com.openggf.level.LevelManager.class);
        doThrow(failure).when(levels).loadZoneAndAct(anyInt(), anyInt());
        setPrivateField(gameLoop, "levelManager", levels);

        if (route.equals("bonus")) {
            var escaped = assertThrows(com.openggf.level.objects.ObjectCallbackAbortException.class,
                    () -> invokeFailingLoadRoute(route));
            assertSame(failure.getCause(), escaped, "The typed visit access preserves the original callback abort");
        } else {
            var escaped = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> invokeFailingLoadRoute(route));
            assertSame(failure.getCause(), escaped.getCause(), "The IO fallback must preserve the original callback abort");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"bonus", "ending"})
    void failedVisitReportsTheLoadAndAllowsANewGame(String route,
            @org.junit.jupiter.api.io.TempDir Path reports) throws Exception {
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule());
        try {
            var engine = new Engine(EngineServices.current());
            engine.setInputHandler(mockInputHandler);
            var loop = engine.getGameLoop();
            var previous = SessionManager.getCurrentGameplayMode();
            loop.setGameplayMode(previous);
            var levels = mock(com.openggf.level.LevelManager.class);
            var failure = new IOException("missing ROM");
            doThrow(failure).when(levels).loadZoneAndAct(anyInt(), anyInt());
            setPrivateField(loop, "levelManager", levels);

            var bonus = (GameLoopBonusStageSession) getPrivateField(loop, "bonusSession");
            var ending = (GameLoopEndingSession) getPrivateField(loop, "endingSession");
            var prize = mock(BonusStageProvider.class);
            var credits = mock(EndingProvider.class);
            Runnable load;
            if (route.equals("bonus")) {
                loop.setGameMode(GameMode.LEVEL);
                BonusStageSessionTestAccess.pending(loop, true);
                load = () -> bonus.doEnterBonusStage(prize, BonusStageType.GUMBALL, null);
            } else {
                loop.setGameMode(GameMode.CREDITS_TEXT);
                when(credits.getCurrentPhase()).thenReturn(EndingPhase.CREDITS_TEXT);
                when(credits.hasDemoLoadRequest()).thenReturn(true);
                setPrivateField(ending, "endingProvider", credits);
                load = () -> ending.runFrame(previous.plcFrameLifecycle().latchBeforeFadeUpdate());
            }

            var crash = new EngineCrashBoundary(Map::of, text -> false, command -> {}, reports);
            assertFalse(Engine.runFrameWithFaultBoundary(load, EngineServices.current().graphics()::discardQueuedCommands,
                    loop::returnToMasterTitle, crash::capture));
            assertTrue(crash.isOpen());
            var error = assertInstanceOf(java.io.UncheckedIOException.class, crash.screen().report().failure());
            assertSame(failure, error.getCause());
            if (route.equals("bonus")) verify(prize).onExit();
            else verify(credits).consumeDemoLoadRequest();
            assertNull(bonus.provider());
            assertNull(BonusStageSessionTestAccess.deferred(loop));
            assertFalse(bonus.isTransitionPending());
            assertNull(loop.getEndingProvider());
            assertNull(SessionManager.getCurrentGameplayMode());
            assertEquals(GameMode.MASTER_TITLE_SCREEN, loop.getCurrentGameMode());

            com.openggf.game.crash.CrashScreenAccess.returnToGames(crash.screen());
            assertFalse(crash.isOpen());
            // Use the normal title exit and a fresh gameplay session without requiring a ROM or a window.
            loop.setMasterTitleExitHandler(id -> {
                assertEquals("s2", id);
                var next = SessionManager.openGameplaySession(new Sonic2GameModule());
                com.openggf.game.session.GameplaySessionFactory.attachManagers(next, EngineServices.current());
                loop.setGameplayMode(next);
            });
            invokePrivateMethod(loop, "doExitMasterTitleScreen",
                    new Class<?>[]{String.class, boolean.class}, "s2", false);
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertNotSame(previous, SessionManager.getCurrentGameplayMode());
            assertTrue(SessionManager.getCurrentGameplayMode().isGameplayRuntimeReady());
        } finally {
            Engine.clearGlobalInstance();
        }
    }

    private void invokeFailingLoadRoute(String route) throws Exception {
        if (route.equals("bonus")) {
            BonusStageSessionTestAccess.entered(gameLoop, mock(BonusStageProvider.class), BonusStageType.GUMBALL, null);
        } else {
            setPrivateField(getPrivateField(gameLoop, "endingSession"), "endingProvider", mock(EndingProvider.class));
            invokePrivateMethod(getPrivateField(gameLoop, "endingSession"), "loadEndingDemoZone");
        }
    }

    @BeforeEach
    public void setUp() {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SonicConfigurationService.getInstance().resolveDisplayAspect();
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        TestEnvironment.resetPerTest();
        mockInputHandler = mock(InputHandler.class);
        when(mockInputHandler.logical()).thenReturn(com.openggf.control.LogicalInputSnapshot.neutral());
        gameLoop = new GameLoop(mockInputHandler);
    }

    @Test
    void sceneTextClaimProtectsTheFirstTypedFrameFromGlobalShortcuts(
            @org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        InputHandler input = new InputHandler();
        gameLoop.setInputHandler(input);
        gameLoop.setGameMode(GameMode.MOD_SCENE);
        var playback = com.openggf.debug.playback.PlaybackDebugManager.getInstance();
        var overlays = com.openggf.debug.DebugOverlayManager.getInstance();
        var performance = com.openggf.debug.DebugOverlayToggle.PERFORMANCE;
        boolean previousPerformance = overlays.isEnabled(performance);
        playback.endSession();
        SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.PLAYBACK_TOGGLE_KEY, GLFW_KEY_B);
        SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.PLAYBACK_MOVIE_PATH, "");
        StringBuilder typed = new StringBuilder();
        List<Boolean> ownerKeys = new java.util.ArrayList<>();
        AtomicBoolean editing = new AtomicBoolean(true);
        var boundary = new com.openggf.mods.code.ModFaultBoundary(Map.of(),
                new com.openggf.mods.ModRuntimeFindingStore(),
                owners -> new com.openggf.mods.ModStateSaveResult.Saved(), owners -> { });
        gameLoop.modSceneHost.open(com.openggf.mods.code.ModContextTestAccess.ownedScene("typing", () ->
                new com.openggf.mods.scene.ModScene() {
                    @Override public boolean capturesTextInput() { return editing.get(); }
                    @Override public void enter(com.openggf.mods.scene.SceneContext ctx) { }
                    @Override public void update(com.openggf.mods.scene.SceneContext ctx) {
                        typed.append(ctx.typedText());
                        if (!ctx.typedText().isEmpty()) ownerKeys.add(ctx.keyPressed(GLFW_KEY_B) || ctx.keyPressed(GLFW_KEY_P));
                    }
                    @Override public void draw(com.openggf.mods.scene.SceneContext ctx,
                                               com.openggf.mods.scene.SceneCanvas canvas) { }
                }, boundary), new com.openggf.mods.scene.host.SceneServices(null, null, temp, null, () -> { }, () -> { }),
                320, 224);
        try {
            // No warm-up tick: a declarative name field owns even the very first typed key.
            for (int key : new int[] {GLFW_KEY_B, GLFW_KEY_P}) {
                input.handleKeyEvent(key, GLFW_PRESS);
                com.openggf.control.MenuInput.handleCharEvent(input, Character.toLowerCase(key));
                gameLoop.step();
                assertFalse(playback.isHudVisible(), "typing the playback key must not open its panel");
                assertEquals(previousPerformance, overlays.isEnabled(performance), "typing P must not toggle performance");
                input.handleKeyEvent(key, GLFW_RELEASE);
                gameLoop.step();
            }
            assertEquals("bp", typed.toString());
            assertEquals(List.of(true, true), ownerKeys, "the text field still receives its editing keys");
            SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.PLAYBACK_TOGGLE_KEY, GLFW_KEY_F9);
            input.handleKeyEvent(GLFW_KEY_F9, GLFW_PRESS);
            gameLoop.step();
            assertFalse(playback.isHudVisible(), "a non-printable playback binding also stays with the text field");
            input.handleKeyEvent(GLFW_KEY_F9, GLFW_RELEASE);
            editing.set(false);
            gameLoop.step();
            gameLoop.step(); // Let the final text-input claim expire.
            SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.PLAYBACK_TOGGLE_KEY, GLFW_KEY_B);
            input.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);
            gameLoop.step();
            assertTrue(playback.isHudVisible(), "after the field closes, a fresh shortcut works again");
        } finally {
            gameLoop.modSceneHost.close();
            playback.endSession();
            overlays.setEnabled(performance, previousPerformance);
        }
    }

    @Test
    void setupPreservesBasePreferencesForFreshGameplay() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        var savedPreferences = new HashMap<>((Map<?, ?>) getPrivateField(config, "config"));
        try {
            SessionManager.clear();
            config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
            config.setConfigValue(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE, false);
            config.setConfigValue(SonicConfiguration.SCREEN_WIDTH, 1234);
            config.setConfigValue(SonicConfiguration.SCREEN_HEIGHT, 777);
            config.setConfigValue(SonicConfiguration.FPS, 75);
            var seededPreferences = new HashMap<>((Map<?, ?>) getPrivateField(config, "config"));
            config.setSessionOverride(SonicConfiguration.TEST_MODE_ENABLED, true);
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");
            config.setSessionOverride(SonicConfiguration.FPS, 144);
            config.resolveDisplayAspect();
            assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
            assertNull(SessionManager.getCurrentGameplayMode());

            setUp();

            assertEquals(seededPreferences, getPrivateField(config, "config"),
                    "setup must preserve the base preference map, excluding transient overlays");
            for (SonicConfiguration key : List.of(SonicConfiguration.TEST_MODE_ENABLED,
                    SonicConfiguration.DISPLAY_ASPECT, SonicConfiguration.FPS)) {
                assertFalse(config.hasSessionOverride(key), "setup must clear the conflicting override: " + key);
            }
            assertFalse(config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED));
            assertEquals("WIDE_16_9", config.getString(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals(75, config.getInt(SonicConfiguration.FPS));
            assertEquals(1234, config.getInt(SonicConfiguration.SCREEN_WIDTH));
            assertEquals(777, config.getInt(SonicConfiguration.SCREEN_HEIGHT));
            assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
            assertEquals(224, config.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS));
            var camera = SessionManager.getCurrentGameplayMode().getCamera();
            assertEquals(400, camera.getWidth(), "fresh camera must use the preserved base display preference");
            assertEquals(224, camera.getHeight());
            assertSame(camera, getPrivateField(gameLoop, "camera"));
        } finally {
            SessionManager.clear();
            setPrivateField(config, "config", savedPreferences);
            config.clearSessionOverrides();
            config.resolveDisplayAspect();
        }
    }

    @Test
    void setupPreservesIncomingWorldAndLoadedDataWhileResettingItsProfile() throws Exception {
        var savedVineTriggers = ButtonVineTriggerManager.snapshot();
        try {
            SessionManager.clear();
            var module = new Sonic1GameModule();
            AtomicInteger waterSourceReads = new AtomicInteger();
            GameDataSource source = new GameDataSource() {
                @Override public Optional<com.openggf.data.Rom> rom() {
                    waterSourceReads.incrementAndGet();
                    return Optional.empty();
                }
                @Override public InputStream openAsset(String path) throws IOException {
                    if (!"fixture/terrain.bin".equals(path)) throw new IOException("unknown fixture asset: " + path);
                    return new ByteArrayInputStream(new byte[] {0x12, 0x34, 0x56});
                }
                @Override public String identity() { return "fixture:gameloop-s1-terrain"; }
            };
            var gameplay = SessionManager.openGameplaySession(module, module, source, null);
            TestEnvironment.activeGameplayMode();
            var world = gameplay.getWorldSession();
            var levels = gameplay.getLevelManager();
            var terrain = new SetupPreservationTerrain();
            levels.initializeCollisionOnly(terrain, 2, 1);
            var camera = gameplay.getCamera();
            var sprites = gameplay.getSpriteManager();
            var collision = gameplay.getCollisionSystem();
            var parallax = gameplay.getParallaxManager();
            var water = gameplay.getWaterSystem();
            var fade = gameplay.getFadeManager();
            var state = gameplay.getGameStateManager();
            var timers = gameplay.getTimerManager();
            var switches = module.getGameService(Sonic1SwitchManager.class);
            assertNotNull(switches);
            switches.setBit(3, 7);
            ButtonVineTriggerManager.setTrigger(5, true);
            camera.setX((short) 0x180);
            camera.setY((short) 0x40);
            var player = new com.openggf.sprites.playable.Sonic("fixture-player", (short) 0x130, (short) 0x90);
            sprites.addSprite(player);
            state.addScore(2700);
            assertTrue(switches.isPressed(3));
            assertTrue(ButtonVineTriggerManager.getTrigger(5));
            assertEquals(0x180, camera.getX());
            assertSame(player, sprites.getSprite("fixture-player"));
            assertEquals(1, levels.getBlockIdAt(0x130, 0x40));
            assertEquals(0x3001, levels.getChunkDescAt((byte) 0, 0x130, 0x40).get());
            int readsBeforeSetup = waterSourceReads.get();

            setUp();

            assertSame(gameplay, SessionManager.getCurrentGameplayMode());
            assertSame(world, SessionManager.getCurrentWorldSession());
            assertSame(module, world.getGameModule());
            assertSame(module, GameModuleRegistry.getCurrent());
            assertInstanceOf(Sonic2GameModule.class, GameModuleRegistry.getBootstrapDefault());
            assertSame(levels, gameplay.getLevelManager());
            assertSame(camera, gameplay.getCamera());
            assertSame(sprites, gameplay.getSpriteManager());
            assertSame(collision, gameplay.getCollisionSystem());
            assertSame(parallax, gameplay.getParallaxManager());
            assertSame(water, gameplay.getWaterSystem());
            assertSame(fade, gameplay.getFadeManager());
            assertSame(state, gameplay.getGameStateManager());
            assertSame(timers, gameplay.getTimerManager());
            assertSame(levels, getPrivateField(gameLoop, "levelManager"));
            assertSame(camera, getPrivateField(gameLoop, "camera"));
            assertSame(terrain, world.getCurrentLevel());
            assertSame(terrain, levels.getCurrentLevel());
            assertSame(source, world.getDataSource());
            assertEquals(2, world.getCurrentZone());
            assertEquals(1, world.getCurrentAct());
            assertEquals(2, levels.getCurrentZone());
            assertEquals(1, levels.getCurrentAct());
            assertEquals(1, levels.getBlockIdAt(0x130, 0x40));
            assertEquals(0x3001, levels.getChunkDescAt((byte) 0, 0x130, 0x40).get());
            try (InputStream asset = source.openAsset("fixture/terrain.bin")) {
                assertArrayEquals(new byte[] {0x12, 0x34, 0x56}, asset.readAllBytes());
            }
            assertTrue(ButtonVineTriggerManager.getTrigger(5),
                    "S2 is only bootstrap: its separate vine profile must not run");
            assertFalse(switches.isPressed(3), "the incoming S1 profile must clear its switch state");
            assertEquals(0, camera.getX(), "camera coordinates are transient");
            assertEquals(0, camera.getY());
            assertNull(sprites.getSprite("fixture-player"), "the inherited sprite roster is transient");
            assertEquals(0, state.getScore());
            assertTrue(waterSourceReads.get() > readsBeforeSetup,
                    "loaded-water refresh must consult the retained data source without a ROM");
        } finally {
            ButtonVineTriggerManager.restore(savedVineTriggers);
            SessionManager.clear();
        }
    }

    /** Minimal reconstructible S1 block/chunk terrain, following the existing AbstractLevel test stubs. */
    private static final class SetupPreservationTerrain extends AbstractLevel {
        SetupPreservationTerrain() {
            super(2);
            palettes = new Palette[] {new Palette(), new Palette(), new Palette(), new Palette()};
            patterns = new Pattern[] {new Pattern()};
            chunks = new Chunk[] {new Chunk(), new Chunk()};
            blocks = new Block[] {new Block(16), new Block(16)};
            blocks[1].setChunkDesc(3, 4, new ChunkDesc(0x3001));
            solidTiles = new SolidTile[] {new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
            map = new com.openggf.level.Map(2, 3, 2);
            map.setValue(0, 1, 0, (byte) 1);
            objects = List.of();
            rings = List.of();
            patternCount = patterns.length;
            chunkCount = chunks.length;
            blockCount = blocks.length;
            solidTileCount = solidTiles.length;
            maxX = 0x200;
            maxY = 0x100;
        }
        @Override public int getBlockPixelSize() { return 256; }
        @Override public int getChunksPerBlockSide() { return 16; }
    }

    @AfterEach
    public void tearDown() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SonicConfigurationService.getInstance().resolveDisplayAspect();
        gameLoop = null;
        SessionManager.clear();
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
    }

    @Test
    void customPresentationPacingPumpsWholeStepsAndStopsAtModeBoundaries() throws Exception {
        SessionManager.clear();
        var module = new com.openggf.game.patch.DelegatingGameModule(new Sonic2GameModule(), "test:pace") {
            @Override public int gameplayStepsPerFrame() { return 3; }
        };
        GameModuleRegistry.setCurrent(module);
        TestEnvironment.activeGameplayMode();
        int[] count = {0};
        GameLoop loop = new GameLoop(mockInputHandler) {
            @Override public void step() { count[0]++; }
        };
        loop.setGameMode(GameMode.LEVEL);
        loop.stepPresentationFrame();
        assertEquals(3, count[0]);
        loop.step();
        assertEquals(4, count[0], "canonical tooling/trace entry stays one simulation tick");
        loop.setGameMode(GameMode.TITLE_SCREEN);
        loop.stepPresentationFrame();
        assertEquals(5, count[0]);
        GameLoop changing = new GameLoop(mockInputHandler) {
            @Override public void step() { count[0]++; setGameMode(GameMode.TITLE_SCREEN); }
        };
        changing.setGameMode(GameMode.LEVEL);
        changing.stepPresentationFrame();
        assertEquals(6, count[0], "do not pump across a mode boundary");
        var levels = mock(com.openggf.level.LevelManager.class);
        var first = mock(com.openggf.level.Level.class);
        var second = mock(com.openggf.level.Level.class);
        when(levels.getCurrentLevel()).thenReturn(first);
        GameLoop loading = new GameLoop(mockInputHandler) {
            @Override public void step() { count[0]++; when(levels.getCurrentLevel()).thenReturn(second); }
        };
        loading.setGameMode(GameMode.LEVEL);
        setPrivateField(loading, "levelManager", levels);
        loading.stepPresentationFrame();
        assertEquals(7, count[0], "do not pump into a newly loaded level in the same session");
    }

    @Test
    void customPacingUsesContinuousAudioRateAndReleasesItAtPauseAndModeExit() throws Exception {
        SessionManager.clear();
        GameModuleRegistry.setCurrent(new com.openggf.game.patch.DelegatingGameModule(new Sonic2GameModule(), "test:pace") {
            @Override public int gameplayStepsPerFrame() { return 2; }
            @Override public double gameplayAudioPlaybackRate() { return 1.5; }
        });
        TestEnvironment.activeGameplayMode();
        GameLoop loop = new GameLoop(mockInputHandler) {
            @Override public void step() { }
        };
        var audio = mock(com.openggf.audio.AudioManager.class);
        setPrivateField(loop, "audioManager", audio);
        loop.setGameMode(GameMode.LEVEL);
        loop.stepPresentationFrame();
        verify(audio).setForwardPlaybackRate(1.5);
        loop.toggleUserPause();
        loop.stepPresentationFrame();
        verify(audio).setForwardPlaybackRate(1.0);
        loop.toggleUserPause();
        loop.stepPresentationFrame();
        verify(audio, times(2)).setForwardPlaybackRate(1.5);
        loop.setGameMode(GameMode.TITLE_SCREEN);
        loop.stepPresentationFrame();
        verify(audio, times(2)).setForwardPlaybackRate(1.0);
        clearInvocations(audio);
        loop.stepPresentationFrame();
        verifyNoInteractions(audio); // no rate write over an unrelated owner

        GameLoop changing = new GameLoop(mockInputHandler) {
            @Override public void step() { setGameMode(GameMode.TITLE_SCREEN); }
        };
        setPrivateField(changing, "audioManager", audio);
        changing.setGameMode(GameMode.LEVEL);
        changing.stepPresentationFrame();
        var ordered = inOrder(audio);
        ordered.verify(audio).setForwardPlaybackRate(1.5);
        ordered.verify(audio).setForwardPlaybackRate(1.0);

        clearInvocations(audio);
        loop.setGameMode(GameMode.LEVEL);
        loop.stepPresentationFrame();
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        when(mockInputHandler.isKeyDown(config.getInt(SonicConfiguration.LIVE_REWIND_KEY))).thenReturn(true);
        loop.stepPresentationFrame();
        verify(audio).setForwardPlaybackRate(1.0);
    }

    @Test
    void customPresentationPacingDoesNotMultiplyPauseOrRewindInput() {
        SessionManager.clear();
        GameModuleRegistry.setCurrent(new com.openggf.game.patch.DelegatingGameModule(new Sonic2GameModule(), "test:pace") {
            @Override public int gameplayStepsPerFrame() { return 1000; }
        });
        TestEnvironment.activeGameplayMode();
        int[] count = {0};
        GameLoop loop = new GameLoop(mockInputHandler) {
            @Override public void step() { count[0]++; }
        };
        loop.setGameMode(GameMode.LEVEL);
        loop.stepPresentationFrame();
        assertEquals(32, count[0], "host ceiling bounds creator work per presentation");
        loop.toggleUserPause();
        loop.stepPresentationFrame();
        assertEquals(33, count[0]);
        loop.toggleUserPause();
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        when(mockInputHandler.isKeyDown(config.getInt(SonicConfiguration.LIVE_REWIND_KEY))).thenReturn(true);
        loop.stepPresentationFrame();
        assertEquals(34, count[0]);
    }

    @Test
    void liveDebugCompletionKeepsProviderRewardOwnershipAndDefersResultsUntilFade() throws Exception {
        AtomicBoolean enteredResults = new AtomicBoolean();
        GameLoop loop = new GameLoop(mockInputHandler) {
            @Override
            void doEnterResultsScreen() {
                enteredResults.set(true);
            }
        };
        var provider = mock(com.openggf.game.SpecialStageProvider.class);
        when(provider.getCurrentStage()).thenReturn(2);
        when(provider.getDebugCompletionRingCount(2)).thenReturn(120);
        when(provider.ownsEmeraldReward()).thenReturn(true);
        FadeManager fade = mock(FadeManager.class);
        AtomicReference<Runnable> completion = new AtomicReference<>();
        doAnswer(invocation -> {
            completion.set(invocation.getArgument(0));
            return null;
        }).when(fade).startFadeToWhite(any());
        SpecialStageLifecycleTestAccess.write(loop, "activeSpecialStageProvider", provider);
        setPrivateField(loop, "currentGameMode", GameMode.SPECIAL_STAGE);
        setPrivateField(loop, "fadeManager", fade);
        var shortcuts = (GameLoopDebugShortcuts) getPrivateField(loop, "debugShortcuts");

        shortcuts.debugCompleteSpecialStageWithEmerald();

        verify(provider).setEmeraldCollected(true);
        verify(provider, never()).publishEmeraldReward(any(), anyInt(), any());
        assertEquals(120, SpecialStageLifecycleTestAccess.read(loop, "ssRingsCollected"));
        assertEquals(true, SpecialStageLifecycleTestAccess.read(loop, "ssEmeraldCollected"));
        assertFalse(enteredResults.get());
        verify(fade).deferFirstStepToNextVint();
        assertNotNull(completion.get());
        completion.get().run();
        assertTrue(enteredResults.get());

        when(fade.isActive()).thenReturn(true);
        shortcuts.debugFailSpecialStage();
        verify(fade, times(1)).startFadeToWhite(any());
        assertEquals(120, SpecialStageLifecycleTestAccess.read(loop, "ssRingsCollected"),
                "an active fade must not be overwritten by another debug result request");
    }

    private static GameModule neutralGameModule() {
        GameModule module = mock(GameModule.class);
        // Runtime fade binding reads the module's typed rules, including before a fade starts.
        when(module.getPolicies()).thenReturn(new com.openggf.game.rules.GamePolicies(com.openggf.game.rules.GameRules.SONIC_2, AudioRules.DEFAULT));
        when(module.createRuntimeArtCoordinator(any())).thenReturn(RuntimeArtCoordinator.NONE);
        return module;
    }

    // ==================== Value Object Tests ====================

    @Test
    void selectedTeam_valueObjectPreservesMainAndSidekicks() {
        com.openggf.game.save.SelectedTeam team = new com.openggf.game.save.SelectedTeam("knuckles", java.util.List.of("tails"));
        assertEquals("knuckles", team.mainCharacter());
        assertEquals(java.util.List.of("tails"), team.sidekicks());
    }

    // ==================== Initialization Tests ====================

    @Test
    public void testGameLoopConstructorWithInputHandler() {
        GameLoop loop = new GameLoop(mockInputHandler);
        assertEquals(mockInputHandler, loop.getInputHandler(), "Input handler should be set via constructor");
    }

    @Test
    public void testSetInputHandler() {
        GameLoop loop = new GameLoop();
        assertNull(loop.getInputHandler(), "Input handler should be null initially");

        loop.setInputHandler(mockInputHandler);
        assertEquals(mockInputHandler, loop.getInputHandler(), "Input handler should be set");
    }

    @Test
    public void testStepWithoutInputHandlerThrows() {
        GameLoop loop = new GameLoop();
        assertThrows(IllegalStateException.class, loop::step);
    }

    @Test
    public void pauseKeyDoesNotToggleUserPauseInDataSelectMode() {
        InputHandler inputHandler = new InputHandler();
        GameLoop loop = new GameLoop(inputHandler);
        loop.setGameMode(GameMode.DATA_SELECT);

        int pauseKey = SonicConfigurationService.getInstance().getInt(SonicConfiguration.PAUSE_KEY);
        inputHandler.handleKeyEvent(pauseKey, GLFW_PRESS);
        loop.step();

        assertFalse(loop.isUserPaused(),
                "Engine pause input should be ignored in menu modes so data-select cannot appear frozen");
    }

    @Test
    public void gamepadStartDoesNotToggleUserPauseInDataSelectMode() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler inputHandler = new InputHandler(InputBindingFactory.supplier(config), source);
        GameLoop loop = new GameLoop(inputHandler);
        loop.setGameMode(GameMode.DATA_SELECT);

        source.setDevices(GamepadStateSource.DeviceState.connected(
                0, "pad", buttons(GLFW_GAMEPAD_BUTTON_START), 0f, 0f));
        loop.step();

        assertFalse(loop.isUserPaused(),
                "Gamepad Start should be ignored in menu modes so data-select cannot appear frozen");
    }

    private static boolean[] buttons(int... pressedButtons) {
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : pressedButtons) {
            buttons[button] = true;
        }
        return buttons;
    }

    private static final class FakeGamepadStateSource implements GamepadStateSource {
        private final List<DeviceState> devices = new java.util.ArrayList<>();

        void setDevices(DeviceState... devices) {
            this.devices.clear();
            this.devices.addAll(List.of(devices));
        }

        @Override
        public List<DeviceState> pollDevices() {
            return List.copyOf(devices);
        }
    }

    @Test
    public void userPauseIndicatorIsNotDebugViewGated() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/Engine.java"));
        int userPaused = source.indexOf("gameLoop.isUserPaused()");
        int screenshotSuppression = source.indexOf("isUserPauseScreenshotSuppressionKeyPressed(inputHandler)");
        int visibility = source.indexOf("shouldRenderUserPauseIndicator(");
        int needsOverlay = source.indexOf("debugViewEnabled || playbackHud || userPauseIndicatorVisible");
        int render = source.indexOf("renderUserPauseIndicator();");

        assertTrue(userPaused >= 0, "Engine display path must observe GameLoop user pause state");
        assertTrue(screenshotSuppression > userPaused,
                "Screenshot keys should update pause indicator suppression before overlay visibility is resolved");
        assertTrue(visibility > screenshotSuppression,
                "Pause indicator visibility should account for screenshot suppression before overlay setup");
        assertTrue(needsOverlay > userPaused,
                "The pause overlay should contribute to overlay setup independently of DEBUG_VIEW_ENABLED");
        assertTrue(render > needsOverlay,
                "The user-pause indicator should render from the release-visible overlay path");
    }

    @Test
    public void userPausePlateTakesTheTopRightLaneBelowAWindowVideoPlate() {
        assertEquals(com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT, Engine.userPausePlacement(false));
        assertEquals(com.openggf.game.presentation.TransportHud.Placement.TOP_RIGHT_SECOND, Engine.userPausePlacement(true));
    }

    @Test
    public void liveCapturePlateNamesVideoAndShowsWhyARecordingStopped() {
        var active = Engine.liveCapturePlate(null);
        assertEquals(com.openggf.game.presentation.TransportHud.Status.RECORD, active.status());
        assertEquals("VIDEO", active.title());
        var stopped = Engine.liveCapturePlate(com.openggf.capture.LiveCaptureController.Interruption.WINDOW_RESIZED);
        assertEquals(com.openggf.game.presentation.TransportHud.Status.ERROR, stopped.status());
        assertEquals("STOPPED: RESIZED", stopped.value());
    }

    @Test
    public void userPauseIndicatorHidesForOneSecondAfterScreenshotKey() {
        long keyPressNanos = 3_000_000_000L;
        long hiddenUntilNanos = Engine.userPauseIndicatorHiddenUntilAfterScreenshotKey(keyPressNanos);

        assertFalse(Engine.shouldRenderUserPauseIndicator(true, keyPressNanos, hiddenUntilNanos));
        assertFalse(Engine.shouldRenderUserPauseIndicator(true, keyPressNanos + 999_999_999L, hiddenUntilNanos));
        assertTrue(Engine.shouldRenderUserPauseIndicator(true, keyPressNanos + 1_000_000_000L, hiddenUntilNanos));
        assertFalse(Engine.shouldRenderUserPauseIndicator(false, keyPressNanos + 1_000_000_000L, hiddenUntilNanos));
    }

    @Test
    public void userPauseIndicatorScreenshotSuppressionUsesF12AndPrintScreenEdges() {
        InputHandler input = new InputHandler();

        assertFalse(Engine.isScreenshotShortcutPressed(input));
        assertFalse(Engine.isUserPauseScreenshotSuppressionKeyPressed(input));

        input.handleKeyEvent(GLFW_KEY_F12, GLFW_PRESS);
        assertTrue(Engine.isScreenshotShortcutPressed(input));
        assertTrue(Engine.isUserPauseScreenshotSuppressionKeyPressed(input));

        input.update();
        assertFalse(Engine.isScreenshotShortcutPressed(input));
        assertFalse(Engine.isUserPauseScreenshotSuppressionKeyPressed(input));

        input.handleKeyEvent(GLFW_KEY_F12, GLFW_RELEASE);
        input.update();
        input.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_PRESS);
        assertFalse(Engine.isScreenshotShortcutPressed(input),
                "Shift+F12 toggles the Art Viewer and must not request a screenshot");
        assertFalse(Engine.isUserPauseScreenshotSuppressionKeyPressed(input),
                "Shift+F12 must not suppress the user pause indicator as a screenshot key");

        input.handleKeyEvent(GLFW_KEY_F12, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_RELEASE);
        input.update();
        input.handleKeyEvent(GLFW_KEY_RIGHT_SHIFT, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_F12, GLFW_PRESS);
        assertFalse(Engine.isScreenshotShortcutPressed(input),
                "Right Shift+F12 must not request a screenshot");

        input.handleKeyEvent(GLFW_KEY_F12, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_RIGHT_SHIFT, GLFW_RELEASE);
        input.update();
        input.handleKeyEvent(GLFW_KEY_PRINT_SCREEN, GLFW_PRESS);
        assertTrue(Engine.isUserPauseScreenshotSuppressionKeyPressed(input));
    }

    @Test
    public void traceRealtimeRewindRunsBeforePreparedPlaybackAdmission() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        int rewind = source.indexOf("TraceSessionLauncher.active().handleRealtimeRewindInput(");
        int admission = source.indexOf("LevelFrameResult admission = levelIterationAdmission.admit");
        int bridge = source.indexOf("syncPlaybackInputBridge();");
        assertTrue(rewind >= 0, "GameLoop must handle trace realtime rewind");
        assertTrue(bridge >= 0, "GameLoop must bridge playback input");
        assertTrue(rewind < bridge,
                "Rewind release must seek/play the playback timeline before forced input is sampled");
        assertTrue(admission > bridge,
                "prepared playback Start and held input must be published before ROM admission");
    }

    @Test
    public void levelAndBonusTraceSuppressionIsClassifiedBeforeGenericTimers()
            throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        int classification = source.indexOf(
                "TraceSessionLauncher.admitsRunLogicalGameplayInput(currentGameMode)");
        int timers = source.indexOf(
                "GameLoopPlcLifecycle.updateLevelTimers(timerManager, levelManager, currentGameMode,",
                classification);
        int skipDecision = source.indexOf("playbackDebugManager.shouldSkipCurrentGameplayTick()", classification);

        assertTrue(classification >= 0 && skipDecision > classification,
                "run-mode suppression must use the shared LEVEL/BONUS_STAGE admission predicate");
        assertTrue(timers > skipDecision,
                "trace suppression must be known before TimerManager advances");

        String lifecycle = Files.readString(Path.of("src/main/java/com/openggf/GameLoopPlcLifecycle.java"));
        int helper = lifecycle.indexOf("static void updateLevelTimers(");
        int suppressed = lifecycle.indexOf("playback.isCurrentGameplayTickSuppressed()", helper);
        int advance = lifecycle.indexOf("LevelFrameStep.updateTimers(timers, level);", helper);
        assertTrue(helper >= 0 && suppressed > helper && advance > suppressed,
                "a suppressed trace tick must leave TimerManager untouched");
    }

    @Test
    public void userRecordingPlaybackPolicyObservesAppliedMovieFrameBeforeCursorAdvance() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/openggf/LevelIterationAdmissionController.java"));

        int capture = source.indexOf("appliedFrame = playback.getCursorFrame();");
        int advance = source.indexOf("playback.onLevelFrameAdvanced();", capture);
        int policy = source.indexOf("recordingControls.afterPlaybackFrame(\n" +
                        "                appliedFrame,", advance);
        assertTrue(capture >= 0 && advance > capture,
                "the admission controller must capture the BK2 frame before advancing the cursor");
        assertTrue(policy > advance,
                "target/completion policy must classify the frame that was just applied");
    }

    @Test
    public void userRecordingPlaybackPolicyRunsForLevelBoundaryReturns() throws Exception {
        var playback = mock(com.openggf.debug.playback.PlaybackDebugManager.class);
        var recordingControls = mock(UserRecordingRuntimeControls.class);
        when(playback.getCursorFrame()).thenReturn(4);
        when(playback.getMovieFrameCount()).thenReturn(8);
        when(playback.isSessionPlaying()).thenReturn(true);
        LevelIterationAdmissionController admission = new LevelIterationAdmissionController();

        admission.finishPlaybackBoundary(true, playback, recordingControls);

        var ordered = inOrder(playback, recordingControls);
        ordered.verify(playback).getCursorFrame();
        ordered.verify(playback).onLevelFrameAdvanced();
        ordered.verify(recordingControls).afterPlaybackFrame(4, true, false);

        admission.finishPlaybackBoundary(false, playback, recordingControls);
        verify(recordingControls, times(2)).afterPlaybackFrame(4, true, false);

        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        // The boundary policy now lives in LevelIterationAdmissionController; GameLoop
        // only calls it. Assert the ordering where the logic actually is.
        String admissionSource = Files.readString(
                Path.of("src/main/java/com/openggf/LevelIterationAdmissionController.java"));
        int helperStart = admissionSource.indexOf("void finishPlaybackBoundary(");
        int helperEnd = admissionSource.indexOf("void setLastAppliedPlaybackFrame(", helperStart);
        assertTrue(helperStart >= 0 && helperEnd > helperStart,
                "Playback boundary handling must stay centralized in one helper");
        String helperBody = admissionSource.substring(helperStart, helperEnd);

        int appliedFrame = helperBody.indexOf("appliedFrame = playback.getCursorFrame();");
        int rememberAppliedFrame = helperBody.indexOf(
                "lastAppliedPlaybackFrame = appliedFrame;");
        int reuseLastAppliedFrame = helperBody.indexOf(
                "appliedFrame = lastAppliedPlaybackFrame;");
        int skipUnappliedFrame = helperBody.indexOf("if (appliedFrame < 0)");
        int advance = helperBody.indexOf("playback.onLevelFrameAdvanced();");
        int classify = helperBody.indexOf("recordingControls.afterPlaybackFrame(");
        assertTrue(appliedFrame >= 0,
                "Advancing boundary playback handling must capture the BK2 row applied by the boundary");
        assertTrue(rememberAppliedFrame > appliedFrame,
                "Advancing boundary playback handling must remember the applied BK2 row");
        assertTrue(reuseLastAppliedFrame > advance,
                "Non-advancing boundary playback handling must reuse the last actually-applied BK2 row");
        assertTrue(skipUnappliedFrame > reuseLastAppliedFrame,
                "Non-advancing boundary playback handling must skip classification before any BK2 row applied");
        assertTrue(advance > appliedFrame,
                "Boundary playback handling must capture the applied BK2 frame before advancing the cursor");
        assertTrue(classify > advance,
                "Boundary playback handling must mark levelEnded after the boundary cursor advance");

        int updateLevel = source.indexOf("private boolean updateLevelMode(");
        int updateLevelEnd = source.indexOf("private void updateBonusStageMode(", updateLevel);
        assertTrue(updateLevel >= 0 && updateLevelEnd > updateLevel, "updateLevelMode method must exist");
        String levelBody = source.substring(updateLevel, updateLevelEnd);

        assertTrue(source.contains("finishPlaybackBoundary(\n                        true,"),
                "Seamless boundary completion must notify playback policy");
        assertTrue(levelBody.contains("finishPlaybackBoundary("),
                "Fade-based level-boundary returns must notify playback policy");
    }

    @Test
    public void userRecordingBoundaryDoesNotClassifyCursorZeroBeforeAnyMovieFrameApplied() throws Exception {
        var playback =
                mock(com.openggf.debug.playback.PlaybackDebugManager.class);
        var recordingControls = mock(UserRecordingRuntimeControls.class);
        when(playback.getCursorFrame()).thenReturn(0);
        when(playback.getMovieFrameCount()).thenReturn(2);
        when(playback.isSessionPlaying()).thenReturn(true);
        LevelIterationAdmissionController admission = new LevelIterationAdmissionController();

        admission.finishPlaybackBoundary(false, playback, recordingControls);

        verifyNoInteractions(recordingControls);
        verify(playback, never()).onLevelFrameAdvanced();
    }

    static java.util.stream.Stream<GameModule> rewindFadeGameModules() {
        return java.util.stream.Stream.of(new Sonic1GameModule(), new Sonic2GameModule(),
                new Sonic3kGameModule(), new SonicCdGameModule());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("rewindFadeGameModules")
    void heldRewindWaitsUntilAfterTheFinalFadeVblank(GameModule module) throws Exception {
        SessionManager.clear();
        gameLoop.setGameplayMode(null);
        SessionManager.openGameplaySession(module);
        var levels = mock(com.openggf.level.LevelManager.class);
        when(levels.getTransitions()).thenReturn(mock(com.openggf.level.LevelTransitionCoordinator.class));
        var sprites = mock(com.openggf.sprites.managers.SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        var fade = mock(FadeManager.class);
        bindMockGameplay(levels, sprites, fade);
        setPrivateField(gameLoop, "currentGameMode", GameMode.LEVEL);

        var rewind = mock(com.openggf.game.rewind.LiveRewindManager.class);
        setPrivateField(gameLoop, "liveRewindManager", rewind);
        var context = TestEnvironment.activeGameplayMode();
        context.getCamera().setFocusedSprite(mock(com.openggf.sprites.playable.AbstractPlayableSprite.class));
        var lifecycle = context.plcFrameLifecycle();
        when(rewind.handleRealtimeRewindInput(GameMode.LEVEL, false, mockInputHandler))
                .thenAnswer(call -> lifecycle.runReplayedLogicalIteration(() -> { }, frame -> true));

        var lastFadeTick = new AtomicReference<Runnable>();
        doAnswer(call -> { lastFadeTick.set(call.getArgument(0)); return null; })
                .when(fade).startFadeFromBlack(any());
        when(fade.hasPendingCompletion()).thenAnswer(call -> lastFadeTick.get() != null);
        doAnswer(call -> {
            Runnable completion = lastFadeTick.getAndSet(null);
            if (completion != null) completion.run();
            return null;
        }).when(fade).update();
        GameLoopPlcLifecycle.startFromBlack(context, fade, null);

        gameLoop.step();
        verify(rewind, never()).handleRealtimeRewindInput(eq(GameMode.LEVEL), anyBoolean(), same(mockInputHandler));

        gameLoop.step();
        verify(rewind).handleRealtimeRewindInput(GameMode.LEVEL, false, mockInputHandler);
    }

    @Test
    public void endingFadeFreezesGameplayUntilEndingModeEnters() throws Exception {
        SessionManager.clear();
        gameLoop.setGameplayMode(null);
        GameModule module = neutralGameModule();
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        var ending = mock(EndingProvider.class);
        when(ending.getCurrentPhase()).thenReturn(EndingPhase.CUTSCENE);
        when(module.getEndingProvider()).thenReturn(ending);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());
        var levels = mock(com.openggf.level.LevelManager.class);
        var sprites = mock(com.openggf.sprites.managers.SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        var fade = mock(FadeManager.class);
        bindMockGameplay(levels, sprites, fade);
        setPrivateField(gameLoop, "currentGameMode", GameMode.LEVEL);
        var completion = new AtomicReference<Runnable>();
        doAnswer(call -> { completion.set(call.getArgument(0)); return null; })
                .when(fade).startFadeToWhite(any());
        invokePrivateMethod(getPrivateField(gameLoop, "endingSession"), "startEndingFade");
        assertTrue((Boolean) invokePrivateResult(gameLoop, "isNonRewindableTransitionPending"));
        assertTrue((Boolean) invokePrivateResult(gameLoop, "isRewindBlocked"));
        gameLoop.step();
        verify(sprites, never()).update(any());
        verify(levels, never()).updateZoneFeaturesPrePhysics();
        completion.get().run();
        assertFalse((Boolean) invokePrivateResult(gameLoop, "isNonRewindableTransitionPending"));
        assertFalse((Boolean) invokePrivateResult(gameLoop, "isRewindBlocked"));
    }

    @Test
    public void returnToMasterTitleTearsDownUserRecordingSessionsBeforeLeavingLevel() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        int methodStart = source.indexOf("void returnToMasterTitle()");
        int methodEnd = source.indexOf("void fadeOutTo(Runnable next)", methodStart);
        assertTrue(methodStart >= 0 && methodEnd > methodStart, "returnToMasterTitle method must exist");
        String methodBody = source.substring(methodStart, methodEnd);
        // The shared teardown also serves a hosted run's return to its mod scene; inline it here
        // so the ordering below is checked against the master-title hand-back.
        assertTrue(methodBody.indexOf("tearDownGameplayForReturn();")
                        < methodBody.indexOf("masterTitleLaunchCoordinator.returnToMasterTitle()"),
                "Gameplay teardown must run before gameplay is handed back to master title");
        int teardownStart = source.indexOf("void tearDownGameplayForReturn()");
        int teardownEnd = source.indexOf("\n    }\n", teardownStart);
        methodBody = methodBody.replace("tearDownGameplayForReturn();",
                source.substring(teardownStart, teardownEnd));

        assertTrue(methodBody.contains("userRecordingSessionLauncher.stopActiveRecording"),
                "Escape/return-to-title must finalize active user recordings");
        assertTrue(methodBody.contains("userRecordingSessionLauncher.endPlaybackSession"),
                "Escape/return-to-title must end user recording playback and forced BK2 input");
        assertTrue(methodBody.indexOf("userRecordingSessionLauncher.stopActiveRecording")
                        < methodBody.indexOf("masterTitleLaunchCoordinator.returnToMasterTitle()"),
                "Recording teardown must run before gameplay is handed back to master title");
        assertTrue(methodBody.indexOf("userRecordingSessionLauncher.endPlaybackSession")
                        < methodBody.indexOf("masterTitleLaunchCoordinator.returnToMasterTitle()"),
                "Playback teardown must run before gameplay is handed back to master title");
    }

    @Test
    public void playbackStartInputFeedsNativePauseEdge() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        int stepInternal = source.indexOf("private void stepInternal()");
        int admission = source.indexOf("private boolean prepareAdmittedIteration(", stepInternal);
        assertTrue(stepInternal >= 0 && admission > stepInternal, "stepInternal method must exist");
        int admissionEnd = source.indexOf("public boolean commitDeferredTraceRunModeBoundaryIfReady()", admission);
        String admissionBody = source.substring(admission, admissionEnd);

        assertTrue(admissionBody.contains("GameLoopPauseInput.nativeStartEdge(inputHandler, playbackDebugManager)"),
                "Recorded P1 Start must route through the native pause owner");
    }

    @Test
    public void setupAdmissionPrecedesSeamlessBoundaryAndTraceCameraMutations() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));
        // Admission, boundary completion and trace-camera input now sit in
        // prepareAdmittedIteration, which stepInternal calls.
        int step = source.indexOf("private boolean prepareAdmittedIteration(");
        int end = source.indexOf("public boolean commitDeferredTraceRunModeBoundaryIfReady()", step);
        String body = source.substring(step, end);

        int admission = body.indexOf("levelIterationAdmission.admit(");
        int boundary = body.indexOf("levelIterationAdmission.completePendingBoundary", admission);
        int traceCamera = body.indexOf("traceCameraFocusController.tick", admission);
        int timers = body.indexOf("return true;", traceCamera);
        assertTrue(admission >= 0 && boundary > admission && traceCamera > boundary
                        && timers > traceCamera,
                "seamless boundary completion and trace-camera input must follow setup admission");

        String admissionSource = Files.readString(
                Path.of("src/main/java/com/openggf/LevelIterationAdmissionController.java"));
        int admit = admissionSource.indexOf("LevelFrameResult admit(");
        int admitEnd = admissionSource.indexOf("boolean completePendingBoundary(", admit);
        String admitBody = admissionSource.substring(admit, admitEnd);
        assertTrue(admitBody.indexOf("levelManager.applySeamlessTransition(request)")
                        < admitBody.indexOf("LevelFrameStep.admit("),
                "a seamless load must arm its setup token before frame classification");
    }

    @Test
    public void stepInternalDelegatesBootScreensToExtractedController() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));

        // Boot-screen update sequencing now lives in BootScreenModeController.
        assertTrue(source.contains("bootScreenModeController.updateLegalDisclaimer("),
                "GameLoop must delegate the legal-disclaimer frame to BootScreenModeController");
        assertTrue(source.contains("bootScreenModeController.updateMasterTitle("),
                "GameLoop must delegate the master-title frame to BootScreenModeController");

        // The screen-update body must no longer be inlined in the dispatcher.
        int stepStart = source.indexOf("private void stepInternal()");
        int firstHandler = source.indexOf("public boolean commitDeferredTraceRunModeBoundaryIfReady()");
        assertTrue(stepStart >= 0 && firstHandler > stepStart,
                "stepInternal and the extracted handlers must both exist");
        String stepBody = source.substring(stepStart, firstHandler);
        assertFalse(stepBody.contains("masterScreen.update(inputHandler)"),
                "stepInternal must not inline the master-title screen update after extraction");
        assertFalse(stepBody.contains("disclaimer.update(inputHandler)"),
                "stepInternal must not inline the legal-disclaimer screen update after extraction");
    }

    @Test
    public void stepInternalDelegatesGameplayModesToCohesiveHandlers() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/GameLoop.java"));

        // Each large mode group is owned by a dedicated extracted handler rather
        // than the monolithic dispatcher.
        for (String handler : new String[] {
                "specialStageLifecycle.updateSpecialStageMode()",
                "specialStageLifecycle.updateSpecialStageResultsMode()",
                "private boolean updateTitleCardMode(",
                "private void updateTitleScreenMode()",
                "private void updateLevelSelectMode()",
                "private void updateDataSelectMode()",
                "private boolean updateLevelMode(",
                "private void updateBonusStageMode(" }) {
            assertTrue(source.contains(handler),
                    "GameLoop must own the extracted mode handler: " + handler);
        }

        // The canonical gameplay frame step and bonus-stage glowing-sphere
        // bootstrap must no longer be inlined inside stepInternal itself.
        int stepStart = source.indexOf("private void stepInternal()");
        int firstHandler = source.indexOf("public boolean commitDeferredTraceRunModeBoundaryIfReady()");
        String stepBody = source.substring(stepStart, firstHandler);
        assertFalse(stepBody.contains("LevelFrameStep.execute("),
                "stepInternal must route the gameplay frame step through extracted mode handlers");
        assertFalse(stepBody.contains("ZONE_GLOWING_SPHERE"),
                "stepInternal must not inline the bonus-stage bootstrap check");
    }

    @Test
    public void testMasterTitleScreenStepDoesNotRequireGameplayRuntime() {
        SessionManager.clear();

        InputHandler inputHandler = mock(InputHandler.class);
        MasterTitleScreen masterTitleScreen = mock(MasterTitleScreen.class);
        GameLoop loop = new GameLoop(inputHandler);
        loop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
        loop.setMasterTitleScreenSupplier(() -> masterTitleScreen);

        assertDoesNotThrow(loop::step);
        verify(masterTitleScreen).update(inputHandler);
        verify(inputHandler).update();
    }

    @Test
    public void testMasterTitleScreenSelectionStartsBootstrapFadeWithoutGameplayRuntime() {
        SessionManager.clear();

        InputHandler inputHandler = mock(InputHandler.class);
        MasterTitleScreen masterTitleScreen = mock(MasterTitleScreen.class);
        when(masterTitleScreen.isGameSelected()).thenReturn(true);
        when(masterTitleScreen.getSelectedGameId()).thenReturn("s1");

        FadeManager fadeManager = EngineServices.current().graphics().getFadeManager();
        fadeManager.cancel();

        GameLoop loop = new GameLoop(inputHandler);
        loop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
        loop.setMasterTitleScreenSupplier(() -> masterTitleScreen);
        loop.setMasterTitleExitHandler(gameId -> fail("Master title exit should wait for fade completion"));

        assertDoesNotThrow(loop::step);
        assertTrue(fadeManager.isActive(), "Bootstrap fade should start while no gameplay mode exists");
    }

    @Test
    void escapeHoldFadesAudioAndScreenBeforeReturningToMasterTitle() throws Exception {
        InputHandler input = new InputHandler();
        GameLoop loop = new GameLoop(input);
        AudioManager audioManager = mock(AudioManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        AtomicBoolean returnedToMasterTitle = new AtomicBoolean(false);

        when(fadeManager.isActive()).thenReturn(false);
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(loop, "audioManager", audioManager);
        setPrivateField(loop, "fadeManager", fadeManager);
        loop.setReturnToMasterTitleHandler(() -> returnedToMasterTitle.set(true));

        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        for (int frame = 0; frame < EscapeToMasterTitleController.HOLD_FRAMES; frame++) {
            loop.getEscapeToMasterTitleController().update(GameMode.LEVEL, input);
            input.update();
        }

        verify(audioManager).fadeOutMusic();
        verify(fadeManager).startFadeToBlack(any());
        assertFalse(returnedToMasterTitle.get(), "return should wait for fade-to-black callback");

        assertNotNull(fadeCallback.get());
        fadeCallback.get().run();
        assertTrue(returnedToMasterTitle.get());
    }

    @Test
    void escapeHoldOnMasterTitleLeavesQuittingToTheTitleDialog() throws Exception {
        SessionManager.clear();

        AudioManager audioManager = mock(AudioManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        com.openggf.graphics.GraphicsManager graphicsManager = mock(com.openggf.graphics.GraphicsManager.class);
        EngineContext engineContext = new EngineContext(
                SonicConfigurationService.getInstance(),
                graphicsManager,
                audioManager,
                com.openggf.data.RomManager.getInstance(),
                com.openggf.debug.PerformanceProfiler.getInstance(),
                com.openggf.debug.DebugOverlayManager.getInstance(),
                com.openggf.debug.playback.PlaybackDebugManager.getInstance(),
                com.openggf.game.RomDetectionService.getInstance(),
                com.openggf.game.CrossGameFeatureProvider.getInstance());
        InputHandler input = new InputHandler();
        GameLoop loop = new GameLoop(engineContext, input);
        MasterTitleScreen masterTitleScreen = mock(MasterTitleScreen.class);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        AtomicBoolean exitedApplication = new AtomicBoolean(false);

        when(fadeManager.isActive()).thenReturn(false);
        when(graphicsManager.getFadeManager()).thenReturn(fadeManager);
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        loop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
        loop.setMasterTitleScreenSupplier(() -> masterTitleScreen);
        loop.setApplicationExitHandler(() -> exitedApplication.set(true));

        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        for (int frame = 0; frame < EscapeToMasterTitleController.HOLD_FRAMES * 3; frame++) {
            loop.step();
        }

        assertFalse(loop.getEscapeToMasterTitleController().visible(),
                "the title's own Quit dialog owns Escape; no hold toast is drawn over it");
        verify(audioManager, never()).fadeOutMusic();
        assertNull(fadeCallback.get());
        assertFalse(exitedApplication.get());
    }

    @Test
    void escapePromptRendersAsTheSharedMenuHoldToast() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/openggf/Engine.java"));
        int promptRenderer = source.indexOf("private void renderEscapeToMasterTitlePrompt");
        int nextMethod = source.indexOf("static int escapeToastY(", promptRenderer);

        assertTrue(promptRenderer >= 0, "Engine must render the Escape prompt overlay");
        assertTrue(nextMethod > promptRenderer, "toast placement follows the prompt renderer");
        String escapeOverlaySource = source.substring(promptRenderer, nextMethod);
        assertTrue(escapeOverlaySource.contains("MenuChrome.holdToast"),
                "Escape prompt should use the host-menu chrome, not diagnostic text");
        assertFalse(escapeOverlaySource.contains("drawShadowedText"),
                "Escape prompt should not render as debug HUD text");
    }

    @Test
    public void userMasterTitleExitClearsStaleOverridesAppliesProfileAndResolvesBeforeHandler() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");

        TrackingLaunchProfileStore store = new TrackingLaunchProfileStore(config,
                new LaunchProfile(true, "s1", true, "WIDE_16_9", "sonic", "none"));
        installLaunchCoordinator(config, store);

        AtomicReference<String> handled = new AtomicReference<>();
        gameLoop.setMasterTitleExitHandler(gameId -> {
            handled.set(gameId);
            assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
            assertEquals("", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
            assertEquals(true, config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED));
            assertEquals("s1", config.getString(SonicConfiguration.CROSS_GAME_SOURCE));
            assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        });

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s2", false);

        assertEquals("s2", handled.get());
        assertEquals(MasterTitleScreen.GameEntry.SONIC_2, store.loadedEntry);
    }

    @Test
    public void programmaticMasterTitleExitClearsOverridesSkipsProfileAndResolvesBeforeHandler() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();

        TrackingLaunchProfileStore store = new TrackingLaunchProfileStore(config,
                new LaunchProfile(true, "s3k", true, "WIDE_16_9", "knuckles", "none"));
        installLaunchCoordinator(config, store);

        gameLoop.setMasterTitleExitHandler(gameId -> {
            assertEquals("s3k", gameId);
            assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
            assertEquals("tails", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
            assertFalse(config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED));
            assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        });

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s3k", true);

        assertNull(store.loadedEntry, "programmatic launch must not load/apply a launch profile");
    }

    @Test
    void standaloneMasterTitleExitUsesTypedHandlerAndNeverStockHandler() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        String baseMain = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        MasterTitleEntry.Launch launch = new MasterTitleEntry.Launch(
                new MasterTitleEntry.Standalone("sample-game", "Sample Game", true),
                MasterTitleEntry.Action.CONTINUE);
        AtomicReference<MasterTitleEntry.Launch> handled = new AtomicReference<>();
        gameLoop.setMasterTitleExitHandler(gameId -> fail("standalone must not use the stock string handler"));
        gameLoop.setStandaloneMasterTitleExitHandler(handled::set);

        invokePrivateMethod(gameLoop, "doExitStandaloneMasterTitle",
                new Class<?>[] {MasterTitleEntry.Launch.class}, launch);

        assertSame(launch, handled.get());
        assertEquals(baseMain, config.getString(SonicConfiguration.MAIN_CHARACTER_CODE),
                "standalone launch clears prior session overrides");
    }

    @Test
    public void programmaticLaunchAfterUserLaunchSeesBaseMapValuesNotPreviousSessionProfile() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        TrackingLaunchProfileStore store = new TrackingLaunchProfileStore(config,
                new LaunchProfile(true, "s1", true, "WIDE_16_9", "sonic", "none"));
        installLaunchCoordinator(config, store);

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s2", false);
        assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
        assertEquals("", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));

        gameLoop.setMasterTitleExitHandler(gameId -> {
            assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
            assertEquals("tails", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
            assertFalse(config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED));
            assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        });

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s1", true);
    }

    @Test
    public void failedMasterTitleExitRestoresMasterTitleAndClearsLaunchProfileState() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();

        TrackingLaunchProfileStore store = new TrackingLaunchProfileStore(config,
                new LaunchProfile(true, "s1", true, "WIDE_16_9", "knuckles", "none"));
        MasterTitleLaunchCoordinator coordinator = installLaunchCoordinator(config, store);
        SessionManager.clear();
        gameLoop.setGameplayMode(null);
        setPrivateField(gameLoop, "currentGameMode", GameMode.MASTER_TITLE_SCREEN);
        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "fadeManager", fadeManager);
        AtomicBoolean callbackRan = new AtomicBoolean(false);
        coordinator.setPendingLaunchCallback(() -> callbackRan.set(true));

        gameLoop.setMasterTitleExitHandler(gameId -> {
            assertEquals("s2", gameId);
            assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE),
                    "profile is sanitized and applied before the engine attempts startup");
            gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
        });

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s2", false);
        invokePrivateMethod(gameLoop, "runAfterStepMasterTitleLaunchCallbackIfPresent");

        assertEquals(GameMode.MASTER_TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
        assertEquals("tails", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        assertFalse(config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED));
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertFalse(callbackRan.get(), "failed startup must not run the staged trace launch callback");
        assertNull(getPrivateField(coordinator, "pendingLaunchCallback"));
        assertNull(getPrivateField(coordinator, "afterStepLaunchCallback"));
        verify(fadeManager).startFadeFromBlack(any());
    }

    /**
     * The hub's Start exit applies the profile through the same patch-character availability the
     * hub screen offers: a patch-backed Sonic 2 main (Knuckles in Sonic 2) reaches the engine,
     * while a hub without that availability still falls back to the stock main.
     */
    @Test
    public void hubExitKeepsPatchBackedMainCharacterTheHubOffers() throws Exception {
        assertEquals("knuckles", hubExitMainCharacter(true, "knuckles", "none")[0]);
        assertEquals("", hubExitMainCharacter(true, "knuckles", "none")[1], "Knuckles in Sonic 2 starts alone");
        assertEquals("sonic", hubExitMainCharacter(false, "knuckles", "none")[0],
                "an unavailable patch-backed main still falls back to Sonic");
        String[] stockTails = hubExitMainCharacter(true, "tails", "tails");
        assertEquals("tails", stockTails[0], "stock Sonic 2 choices are unchanged");
        assertEquals("tails", stockTails[1]);
    }

    private String[] hubExitMainCharacter(boolean patchAvailable, String main, String sidekick) throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        Object[] saved = {config.getConfigValue(SonicConfiguration.LAUNCH_S2_MAIN_CHARACTER),
                config.getConfigValue(SonicConfiguration.LAUNCH_S2_SIDEKICK),
                config.getConfigValue(SonicConfiguration.LAUNCH_S2_CROSS_GAME_SOURCE)};
        try {
            config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_MAIN_CHARACTER, main);
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_SIDEKICK, sidekick);
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_CROSS_GAME_SOURCE, "off");
            LaunchProfileStore hubStore = patchAvailable ? kis2AwareStore(config) : new LaunchProfileStore(config);
            MasterTitleScreen hub = new MasterTitleScreen(config, hubStore);
            gameLoop.setMasterTitleScreenSupplier(() -> hub);
            SessionManager.clear();
            gameLoop.setGameplayMode(null);
            setPrivateField(gameLoop, "currentGameMode", GameMode.MASTER_TITLE_SCREEN);
            setPrivateField(gameLoop, "fadeManager", mock(FadeManager.class));
            String[] seen = new String[2];
            gameLoop.setMasterTitleExitHandler(gameId -> {
                seen[0] = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
                seen[1] = config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
                gameLoop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
            });

            invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                    new Class<?>[] {String.class, boolean.class}, "s2", false);
            return seen;
        } finally {
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_MAIN_CHARACTER, saved[0]);
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_SIDEKICK, saved[1]);
            config.setConfigValue(SonicConfiguration.LAUNCH_S2_CROSS_GAME_SOURCE, saved[2]);
        }
    }

    /** A hub store whose only patch offers Knuckles for Sonic 2 with its S&K prerequisite present. */
    private static LaunchProfileStore kis2AwareStore(SonicConfigurationService config) {
        var service = new com.openggf.game.patch.ModuleResolutionService(java.util.List.of(),
                com.openggf.game.patch.PatchEnablement.ALL_ENABLED,
                new com.openggf.game.patch.LogicalRomResolver(() -> new byte[0x200000]), config);
        var context = service.newContext(java.util.List.of(new com.openggf.game.patch.RegisteredPatch(
                new com.openggf.game.patch.PatchOwner.Mod("kis2"), "kis2:main", new com.openggf.game.patch.GamePatch() {
                    @Override public String id() { return "main"; }
                    @Override public String displayName() { return "Knuckles in Sonic 2"; }
                    @Override public String baseGameId() { return "s2"; }
                    @Override public boolean activatesFor(com.openggf.game.patch.GameplayLaunchRequest request) {
                        return "knuckles".equals(request.mainCharacter());
                    }
                    @Override public java.util.Set<com.openggf.game.patch.LogicalRom> romPrerequisites() {
                        return java.util.Set.of(com.openggf.game.patch.LogicalRom.SK);
                    }
                    @Override public java.util.List<String> providedMainCharacters() { return java.util.List.of("knuckles"); }
                    @Override public com.openggf.game.GameModule apply(com.openggf.game.GameModule base,
                            com.openggf.game.patch.PatchContext context) { return base; }
                }, 0)), java.util.Map.of());
        return new LaunchProfileStore(config, service, context);
    }

    @Test
    public void successfulDirectGameplayExitCanFallbackFromMasterTitleToLevel() throws Exception {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();

        TrackingLaunchProfileStore store = new TrackingLaunchProfileStore(config,
                new LaunchProfile(true, "s1", true, "WIDE_16_9", "sonic", "none"));
        MasterTitleLaunchCoordinator coordinator = installLaunchCoordinator(config, store);
        SessionManager.clear();
        gameLoop.setGameplayMode(null);
        setPrivateField(gameLoop, "currentGameMode", GameMode.MASTER_TITLE_SCREEN);
        AtomicBoolean callbackRan = new AtomicBoolean(false);
        coordinator.setPendingLaunchCallback(() -> callbackRan.set(true));

        gameLoop.setMasterTitleExitHandler(gameId -> {
            assertEquals("s2", gameId);
            gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());
        });

        invokePrivateMethod(gameLoop, "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s2", false);

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        assertEquals("sonic", config.getString(SonicConfiguration.MAIN_CHARACTER_CODE));
        assertEquals("", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        assertEquals(true, config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED));
        assertEquals("s1", config.getString(SonicConfiguration.CROSS_GAME_SOURCE));
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertFalse(callbackRan.get(), "callback should be staged until the end-of-step hook runs");

        invokePrivateMethod(gameLoop, "runAfterStepMasterTitleLaunchCallbackIfPresent");

        assertTrue(callbackRan.get(), "successful direct gameplay launch should keep callback staging");
        assertNull(getPrivateField(coordinator, "pendingLaunchCallback"));
        assertNull(getPrivateField(coordinator, "afterStepLaunchCallback"));
    }

    @Test
    public void returnToMasterTitleClearsSessionOverridesAndResolvesBeforeHandler() {
        SonicConfigurationService config = EngineServices.current().configuration();
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();

        gameLoop.setReturnToMasterTitleHandler(() -> {
            assertFalse(config.hasSessionOverride(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals("NATIVE_4_3", config.getString(SonicConfiguration.DISPLAY_ASPECT));
            assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        });

        gameLoop.returnToMasterTitle();
    }

    @Test
    public void testSetGameplayModeNullClearsCachedFadeManagerSoBootstrapTakesOver() throws Exception {
        // Regression: trace test mode left GameLoop holding a reference to
        // the destroyed gameplay mode's FadeManager after teardown, so the next
        // master-title fade-to-black ran on an orphaned manager that the UI
        // pipeline never ticked — leaving the user stuck on the master title.
        FadeManager gameplayFade = (FadeManager) getPrivateField(gameLoop, "fadeManager");
        assertNotNull(gameplayFade, "Test setup binds a gameplay mode, so fadeManager should be cached");

        SessionManager.clear();
        gameLoop.setGameplayMode(null);

        assertNull(getPrivateField(gameLoop, "fadeManager"),
                "After gameplay mode teardown the cached FadeManager must be cleared");
        assertNull(getPrivateField(gameLoop, "gameplayMode"),
                "After gameplay mode teardown the cached gameplay mode must be cleared");

        FadeManager bootstrapFade = EngineServices.current().graphics().getFadeManager();
        Method resolve = GameLoop.class.getDeclaredMethod("resolveFadeManager");
        resolve.setAccessible(true);
        assertSame(bootstrapFade, resolve.invoke(gameLoop),
                "resolveFadeManager must fall back to the bootstrap FadeManager once gameplay is gone");
    }

    @Test
    public void testSetGameplayModeRejectsTornDownContextWithNonNullManagers() throws Exception {
        GameplayModeContext gameplayMode = TestEnvironment.activeGameplayMode();
        gameLoop.setGameplayMode(gameplayMode);
        assertNotNull(getPrivateField(gameLoop, "camera"),
                "Test setup should bind runtime managers before teardown");

        gameplayMode.tearDownManagers();
        gameLoop.setGameplayMode(gameplayMode);

        assertNull(getPrivateField(gameLoop, "gameplayMode"),
                "Torn-down gameplay contexts must not stay cached even if manager fields remain non-null");
        assertNull(getPrivateField(gameLoop, "camera"),
                "Torn-down gameplay contexts must not rebind stale camera references");
        assertNull(getPrivateField(gameLoop, "fadeManager"),
                "Torn-down gameplay contexts must not rebind stale fade managers");
    }

    @Test
    public void testModuleScopedTitleCardProviderCanBeResetAfterModuleSwitch() {
        GameModule module1 = new Sonic1GameModule();
        TitleCardProvider provider1 = module1.getTitleCardProvider();
        TestEnvironment.configureGameModuleFixture(module1);

        GameLoop loop = new GameLoop(mockInputHandler);
        assertSame(provider1, loop.getTitleCardProvider());

        GameModule module2 = new Sonic2GameModule();
        TitleCardProvider provider2 = module2.getTitleCardProvider();
        TestEnvironment.configureGameModuleFixture(module2);

        loop.resetModuleScopedProviders();

        assertSame(provider2, loop.getTitleCardProvider(),
                "module reset must clear cached title-card provider so the new module supplies it");
    }

    @Test
    void traceReplayActivationPreservesPresentationAndRetainedModuleState() {
        Sonic2GameModule module = spy(new Sonic2GameModule());
        @SuppressWarnings("unchecked")
        RewindSnapshottable<Object> retained = mock(RewindSnapshottable.class);
        when(retained.key()).thenReturn("test-retained-plc");
        when(module.rewindAdapters()).thenReturn(List.of(retained));
        TitleCardProvider titleCard = mock(TitleCardProvider.class);
        when(module.getTitleCardProvider()).thenReturn(titleCard);
        TestEnvironment.configureGameModuleFixture(module);
        // This retained-module mock has no snapshot payload; live history is unrelated.
        SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        GameLoop loop = new GameLoop(mockInputHandler);
        assertSame(titleCard, loop.getTitleCardProvider());
        GameplayModeContext presentation =
                SessionManager.getCurrentGameplayMode();
        presentation.dynamicArtLifecycle().observeRamDplc(
                "sonic", 1,
                List.of(new com.openggf.level.render.TileLoadRequest(0, 1)),
                0x1000, 0xF000);
        assertFalse(presentation.dynamicArtLifecycle()
                .capture().ledger().isEmpty());
        assertEquals(HardwareReadinessAdmissionPolicy.LIVE,
                presentation.hardwareTiming().admissionPolicy());

        GameplayModeContext replay = presentation;
        replay.activateRecordedHardwareAdmission();

        assertSame(presentation, replay);
        assertTrue(presentation.isGameplayRuntimeReady());
        verify(titleCard, never()).reset();
        verify(retained, never()).resetForMissingSnapshot();
        assertEquals(HardwareReadinessAdmissionPolicy.RECORDED,
                replay.hardwareTiming().admissionPolicy());
        assertTrue(replay.isGameplayRuntimeReady());
        assertFalse(replay.dynamicArtLifecycle().capture().ledger().isEmpty(),
                "production dynamic-art state must remain in the same context");
        assertSame(replay, SessionManager.getCurrentGameplayMode());
    }

    // ==================== Game Mode Listener Tests ====================

    @Test
    public void testGameModeChangeListenerReceivesOldAndNewModes() {
        GameLoop.GameModeChangeListener listener = mock(GameLoop.GameModeChangeListener.class);
        gameLoop.setGameModeChangeListener(listener);

        gameLoop.setGameMode(GameMode.DATA_SELECT);
        gameLoop.setGameMode(GameMode.LEVEL);

        InOrder notifications = inOrder(listener);
        notifications.verify(listener).onGameModeChanged(GameMode.LEVEL, GameMode.DATA_SELECT);
        notifications.verify(listener).onGameModeChanged(GameMode.DATA_SELECT, GameMode.LEVEL);
        verifyNoMoreInteractions(listener);
    }

    // ==================== Mode Transition Guard Tests ====================

    @Test
    public void testGameModeStartsInLevelMode() {
        // When starting, should be in LEVEL mode
        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode(), "Should be in LEVEL mode");

        // Verify no results screen is active
        assertNull(gameLoop.getResultsScreen(), "Results screen should be null initially");
    }

    @Test
    public void testResolveBonusStageDebugShortcutShiftB() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);

        assertEquals(BonusStageType.GUMBALL, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageDebugShortcutCtrlB() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);

        assertEquals(BonusStageType.GLOWING_SPHERE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageDebugShortcutAltB() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);

        assertEquals(BonusStageType.SLOT_MACHINE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageDebugShortcutRequiresExactlyOneModifier() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);

        assertEquals(BonusStageType.NONE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageDebugShortcutIgnoresPlainB() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);

        assertEquals(BonusStageType.NONE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    /**
     * Shift and Ctrl already answered from the logical override here; Alt now
     * answers from the same source, so the shortcut cannot pick a stage from a
     * mixture of recorded and live modifiers.
     *
     * <p>No production caller evaluates this with an override installed today --
     * {@code stepInternal:994} reaches it before any override window opens, and
     * every window (LiveRewindStepper, RecordingFrameDriver, TraceSessionLauncher)
     * both opens and closes later in the same frame. So this pins the contract,
     * not a reachable defect. The reachable reader of the same override is
     * {@code updateSpecialStageInput()}, inside TraceSessionLauncher's window.
     */
    @Test
    public void testResolveBonusStageDebugShortcutReadsAltFromTheLogicalOverride() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);
        handler.setLogicalOverride(LogicalInputSnapshot.neutral()
                .withDebugInput(false, false, false, true, false));

        assertEquals(BonusStageType.SLOT_MACHINE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageDebugShortcutIgnoresLiveAltWhileAnOverrideIsInstalled() {
        InputHandler handler = new InputHandler();
        handler.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);
        handler.setLogicalOverride(LogicalInputSnapshot.neutral()
                .withDebugInput(false, false, false, false, false));

        assertEquals(BonusStageType.NONE, GameLoopDebugShortcuts.resolveBonusStageDebugShortcut(handler));
    }

    @Test
    public void testResolveBonusStageBootstrapSpawnForPachinko() {
        SessionManager.clear();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());

        ObjectSpawn spawn = GameLoop.resolveBonusStageBootstrapSpawn(BonusStageType.GLOWING_SPHERE);

        assertNotNull(spawn);
        assertEquals(0x78, spawn.x());
        assertEquals(0x0F30, spawn.y());
        assertEquals(Sonic3kObjectIds.PACHINKO_ENERGY_TRAP, spawn.objectId());
    }

    @Test
    public void testResolveBonusStageBootstrapSpawnOnlyForPachinko() {
        SessionManager.clear();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());

        assertNull(GameLoop.resolveBonusStageBootstrapSpawn(BonusStageType.GUMBALL));
        assertNull(GameLoop.resolveBonusStageBootstrapSpawn(BonusStageType.SLOT_MACHINE));
        assertNull(GameLoop.resolveBonusStageBootstrapSpawn(BonusStageType.NONE));
    }

    @Test
    void resultsReturnInstallsFreshLevelTitleOwner() throws Exception {
        TitleCardProvider titleCard = installBonusStageReturnMocks(mock(FadeManager.class));
        SpecialStageLifecycleTestAccess.invoke(gameLoop, "enterTitleCardFromResults", new Class<?>[]{int.class, int.class}, 0, 0);
        verify(titleCard).initializeFreshLevelTransition(0, 0);
        verify(titleCard, never()).initialize(anyInt(), anyInt());
    }

    @Test
    void stageOwnedExitFadeEntersResultsWithoutAnotherBlockingFade() throws Exception {
        FadeManager fade = mock(FadeManager.class);
        installBonusStageReturnMocks(fade);
        var provider = mock(com.openggf.game.SpecialStageProvider.class, withSettings().extraInterfaces(
                com.openggf.game.internal.SpecialStageResultsEntry.class));
        when(((com.openggf.game.internal.SpecialStageResultsEntry) provider)
                .hasCompletedResultsEntryFade()).thenReturn(true);
        when(provider.getResultsMusicId()).thenReturn(-1);
        SpecialStageLifecycleTestAccess.write(gameLoop, "activeSpecialStageProvider", provider);
        setPrivateField(gameLoop, "currentGameMode", GameMode.SPECIAL_STAGE);
        SpecialStageLifecycleTestAccess.invoke(gameLoop, "enterResultsScreen", new Class<?>[]{boolean.class}, false);
        assertEquals(GameMode.SPECIAL_STAGE_RESULTS, gameLoop.getCurrentGameMode());
        verify(fade, never()).startFadeToWhite(any());
    }

    @Test
    void immediateFreshTitlePaletteDoesNotClaimBlockingFadeVblanks() throws Exception {
        FadeManager fade = mock(FadeManager.class);
        installBonusStageReturnMocks(fade);
        TitleCardProvider title = mock(TitleCardProvider.class, withSettings().extraInterfaces(
                com.openggf.game.internal.FreshLevelTitleBoundaryPublication.class));
        when(((com.openggf.game.internal.FreshLevelTitleBoundaryPublication) title)
                .hasImmediateFreshLevelPalette()).thenReturn(true);
        com.openggf.TitleCardLifecycleTestAccess.provider(gameLoop, title);
        invokePrivateMethod(gameLoop, "startResultsReturnFadeIn");
        verify(fade).clearOverlayForImmediatePaletteLoad();
        verify(fade, never()).startFadeFromBlack(any());
        verify(fade, never()).startFadeFromWhite(any());
    }

    @Test
    void titleResourceBoundaryReleasesGameplayBeforeOverlayExit() {
        TitleCardProvider titleCard = mock(TitleCardProvider.class);
        when(titleCard.shouldReleaseControl()).thenReturn(false);
        when(titleCard.shouldCompleteFreshLevelTransitionBoundary()).thenReturn(true);
        var level = mock(com.openggf.level.LevelManager.class);
        var sprites = mock(com.openggf.sprites.managers.SpriteManager.class);
        var frame = mock(com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame.class);
        Runnable exit = mock(Runnable.class);
        var host = mock(GameLoopTitleCardLifecycle.Host.class);
        when(host.currentMode()).thenReturn(GameMode.TITLE_CARD);
        when(host.level()).thenReturn(level);
        when(host.module()).thenReturn(mock(GameModule.class));
        doAnswer(c -> { exit.run(); return null; }).when(host).notifyModeChanged(any());
        var lifecycle = new GameLoopTitleCardLifecycle(host);
        boolean released = lifecycle.update(
                true, titleCard, frame, TestEnvironment.activeGameplayMode(), level, sprites,
                mock(com.openggf.camera.Camera.class), mockInputHandler,
                PostTitleCardDestination.LEVEL,
                () -> {}, () -> {}, phase -> {}, (name, step) -> step.run());
        assertEquals(LevelFrameResult.SETUP_ONLY, lifecycle.releaseResult());
        assertTrue(released, "loc_64DC enters LevelLoop while the title pieces remain visible");
        InOrder order = inOrder(titleCard, exit);
        order.verify(titleCard).completeFreshLevelRuntimeArtHandoff();
        order.verify(exit).run();
    }

    @Test
    public void testExitTitleCardAppliesDeferredBonusStageSetupWithoutSavedState() throws Exception {
        BonusStageProvider provider = mock(BonusStageProvider.class);

        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_CARD);
        TitleCardLifecycleTestAccess.destination(gameLoop, PostTitleCardDestination.BONUS_STAGE);
        BonusStageSessionTestAccess.deferred(gameLoop, provider);

        TitleCardLifecycleTestAccess.release(gameLoop);

        verify(provider).onDeferredSetupComplete();
        assertNull(BonusStageSessionTestAccess.deferred(gameLoop), "Deferred provider should be cleared after setup");
        BonusStageSessionTestAccess.completeDeferred(gameLoop);
        verify(provider, times(1)).onDeferredSetupComplete();
        assertEquals(GameMode.BONUS_STAGE, gameLoop.getCurrentGameMode(), "GameLoop should switch to bonus stage mode");
    }

    @Test
    public void testBonusStageExitFadeIsNotRestartedAfterProviderCompletedFade() {
        BonusStageProvider provider = mock(BonusStageProvider.class);
        when(provider.hasCompletedExitFadeToBlack()).thenReturn(true);

        assertFalse(GameLoop.shouldStartBonusStageExitFade(provider), "provider-owned GOAL fade should be reused instead of starting a second generic fade");
    }

    @Test
    void testExitDataSelectDispatchesPendingAction() throws Exception {
        SessionManager.clear();

        StubDataSelectProvider provider = new StubDataSelectProvider(new DataSelectAction(
                DataSelectActionType.NEW_SLOT_START, 2, 0, 0,
                new SelectedTeam("sonic", List.of("tails"))));
        GameModule module = neutralGameModule();
        when(module.getDataSelectProvider()).thenReturn(provider);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module);
        TestEnvironment.activeGameplayMode();

        AtomicReference<DataSelectAction> handled = new AtomicReference<>();
        gameLoop.setDataSelectActionHandler(handled::set);
        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "fadeManager", fadeManager);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());

        invokePrivateMethod(gameLoop, "exitDataSelect");

        assertNotNull(fadeCallback.get());
        fadeCallback.get().run();
        assertNotNull(handled.get());
        assertEquals(DataSelectActionType.NEW_SLOT_START, handled.get().type());
        assertEquals(2, handled.get().slot());
        assertEquals(new SelectedTeam("sonic", List.of("tails")), handled.get().team());
    }

    @Test
    void testExitDataSelectDispatchesPendingActionFromNativeS3kPresentationProvider() throws Exception {
        SessionManager.clear();

        Sonic3kGameModule module = new Sonic3kGameModule();
        DataSelectProvider provider = module.getDataSelectProvider();
        assertInstanceOf(DataSelectPresentationProvider.class, provider);
        assertInstanceOf(S3kDataSelectManager.class, ((DataSelectPresentationProvider) provider).delegate(),
                "S3K data select should resolve to the native S3K manager");
        ((DataSelectPresentationProvider) provider).controller().queuePendingAction(new DataSelectAction(
                DataSelectActionType.NEW_SLOT_START, 3, 0, 0,
                new SelectedTeam("sonic", List.of("tails"))));

        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        AtomicReference<DataSelectAction> handled = new AtomicReference<>();
        gameLoop.setDataSelectActionHandler(handled::set);
        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "fadeManager", fadeManager);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());

        invokePrivateMethod(gameLoop, "exitDataSelect");

        assertNotNull(fadeCallback.get());
        fadeCallback.get().run();
        assertNotNull(handled.get(), "Wrapped S3K presentation should still dispatch queued actions");
        assertEquals(DataSelectActionType.NEW_SLOT_START, handled.get().type());
        assertEquals(3, handled.get().slot());
    }

    @Test
    void testExitDataSelectStartsFadeBeforeDispatchingGameplayAction() throws Exception {
        SessionManager.clear();

        StubDataSelectProvider provider = new StubDataSelectProvider(new DataSelectAction(
                DataSelectActionType.LOAD_SLOT, 2, 3, 1,
                new SelectedTeam("tails", List.of())));
        GameModule module = neutralGameModule();
        when(module.getDataSelectProvider()).thenReturn(provider);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module);
        TestEnvironment.activeGameplayMode();

        AtomicReference<DataSelectAction> handled = new AtomicReference<>();
        gameLoop.setDataSelectActionHandler(handled::set);

        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());

        invokePrivateMethod(gameLoop, "exitDataSelect");

        assertNull(handled.get(), "gameplay action should wait for fade completion");
        verify(fadeManager).startFadeToBlack(any());
        assertNotNull(fadeCallback.get(), "fade callback should capture the deferred Data Select launch");
        assertEquals(com.openggf.game.DataSelectProvider.State.EXITING, provider.getState(),
                "Data Select should stay in its exiting state until fade completion");

        fadeCallback.get().run();

        assertNotNull(handled.get());
        assertEquals(DataSelectActionType.LOAD_SLOT, handled.get().type());
        assertEquals(2, handled.get().slot());
        verify(fadeManager).startFadeFromBlack(isNull(), eq(0));
        assertEquals(com.openggf.game.DataSelectProvider.State.INACTIVE, provider.getState(),
                "Data Select should reset only after the fade callback runs");
    }

    @Test
    void testExitDataSelectRunsHostTransitionAudioBeforeTheRomVisualFade() throws Exception {
        DataSelectExitTransition transition = new DataSelectExitTransition(0xAF, 0x28, 6, 1);
        StubDataSelectProvider provider = new StubDataSelectProvider(new DataSelectAction(
                DataSelectActionType.LOAD_SLOT, 2, 0, 0,
                new SelectedTeam("sonic", List.of())), transition);
        GameModule module = neutralGameModule();
        when(module.getDataSelectProvider()).thenReturn(provider);
        SessionManager.openGameplaySession(module);

        AudioManager audio = mock(AudioManager.class);
        FadeManager fade = mock(FadeManager.class);
        setPrivateField(gameLoop, "audioManager", audio);
        setPrivateField(gameLoop, "fadeManager", fade);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fade).startFadeToBlack(any());
        gameLoop.setDataSelectActionHandler(action -> { });

        invokePrivateMethod(gameLoop, "exitDataSelect");

        InOrder order = inOrder(audio, fade);
        order.verify(audio).playSfx(0xAF);
        order.verify(audio).fadeOutMusic(0x28, 6);
        order.verify(fade).startFadeToBlack(any());

        assertNotNull(fadeCallback.get());
        fadeCallback.get().run();
        verify(fade).startFadeFromBlack(isNull(), eq(1));
    }

    @Test
    void testExitDataSelectRestoresScreenWhenGameplayLaunchFailsAfterFade() throws Exception {
        SessionManager.clear();

        StubDataSelectProvider provider = new StubDataSelectProvider(new DataSelectAction(
                DataSelectActionType.LOAD_SLOT, 2, 3, 1,
                new SelectedTeam("tails", List.of())));
        GameModule module = neutralGameModule();
        when(module.getDataSelectProvider()).thenReturn(provider);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module);
        TestEnvironment.activeGameplayMode();

        AtomicReference<DataSelectAction> handled = new AtomicReference<>();
        gameLoop.setDataSelectActionHandler(action -> {
            handled.set(action);
            gameLoop.setGameMode(GameMode.LEVEL);
            throw new RuntimeException("save loader failed");
        });

        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "fadeManager", fadeManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.DATA_SELECT);

        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());

        invokePrivateMethod(gameLoop, "exitDataSelect");

        assertNotNull(fadeCallback.get(), "gameplay launch should still wait for fade completion");
        assertDoesNotThrow(() -> fadeCallback.get().run(),
                "launch failures should be handled inside the fade callback");

        assertNotNull(handled.get());
        assertEquals(DataSelectActionType.LOAD_SLOT, handled.get().type());
        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode(),
                "failed launch should restore the Data Select mode even after partial gameplay setup");
        assertEquals(com.openggf.game.DataSelectProvider.State.ACTIVE, provider.getState(),
                "Data Select should remain active instead of resetting inactive on launch failure");
        assertEquals("Unable to load selected save.", provider.launchErrorMessage().orElseThrow());
        verify(fadeManager).startFadeFromBlack(isNull(), eq(0));
    }

    @Test
    void testExitDataSelectDoesNotResetWhileFadeAlreadyActive() throws Exception {
        SessionManager.clear();

        StubDataSelectProvider provider = new StubDataSelectProvider(new DataSelectAction(
                DataSelectActionType.LOAD_SLOT, 2, 3, 1,
                new SelectedTeam("tails", List.of())));
        GameModule module = neutralGameModule();
        when(module.getDataSelectProvider()).thenReturn(provider);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SessionManager.openGameplaySession(module);
        TestEnvironment.activeGameplayMode();

        gameLoop.setDataSelectActionHandler(action -> fail("No dispatch should occur while fade is already active"));

        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(true);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitDataSelect");

        assertEquals(com.openggf.game.DataSelectProvider.State.EXITING, provider.getState(),
                "Provider should remain in EXITING while the fade is still active");
        verify(fadeManager, never()).startFadeToBlack(any());
    }

    @Test
    void testDoExitBonusStageDoesNotWriteSaveForActiveSlot() throws Exception {
        SessionManager.clear();

        String gameCode = "test_bonus_stage_return";
        Path saveDir = Path.of("saves").resolve(gameCode);
        deleteRecursively(saveDir);

        GameModule module = neutralGameModule();
        when(module.getSaveSnapshotProvider()).thenReturn((reason, ctx) -> Map.of("marker", "bonus"));
        when(module.getTitleCardProvider()).thenReturn(null);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                gameCode, 1, new SelectedTeam("sonic", List.of()), 0, 0);
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module, saveContext);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        when(levelManager.getCurrentLevelMusicId()).thenReturn(-1);
        when(levelManager.getCheckpointState()).thenReturn(null);
        when(levelManager.getFeatureZoneId()).thenReturn(0);
        when(levelManager.getFeatureActId()).thenReturn(0);

        com.openggf.sprites.managers.SpriteManager spriteManager = mock(com.openggf.sprites.managers.SpriteManager.class);
        when(spriteManager.getSprite(anyString())).thenReturn(null);
        when(spriteManager.getSidekicks()).thenReturn(List.of());

        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "spriteManager", spriteManager);
        setPrivateField(gameLoop, "camera", mock(com.openggf.camera.Camera.class));
        setPrivateField(gameLoop, "fadeManager", mock(FadeManager.class));

        BonusStageProvider provider = mock(BonusStageProvider.class);
        when(provider.getRewards()).thenReturn(BonusStageProvider.BonusStageRewards.none());
        BonusStageState savedState = new BonusStageState(
                0, 0, 0, 0, -1, 0, 0, 0,
                0, 0, 0, 0, (byte) 0, (byte) 0, 0, 0L, 0);

        BonusStageSessionTestAccess.exited(gameLoop, provider, savedState);

        assertTrue(Files.notExists(saveDir.resolve("slot1.json")));
        deleteRecursively(saveDir);
    }

    /**
     * Mocked managers for a bonus-stage return: the saved zone reloads, the
     * title-card provider is observable, and the fade is the given manager.
     */
    private TitleCardProvider installBonusStageReturnMocks(FadeManager fade) throws Exception {
        GameModule module = neutralGameModule();
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module, SaveSessionContext.noSave(
                "test_bonus_stage_exit", new SelectedTeam("sonic", List.of()), 0, 0));
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        when(levelManager.getCurrentLevelMusicId()).thenReturn(-1);
        when(levelManager.getCheckpointState()).thenReturn(null);
        com.openggf.sprites.managers.SpriteManager spriteManager =
                mock(com.openggf.sprites.managers.SpriteManager.class);
        when(spriteManager.getSprite(anyString())).thenReturn(null);
        when(spriteManager.getSidekicks()).thenReturn(List.of());
        TitleCardProvider titleCard = mock(TitleCardProvider.class);

        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "spriteManager", spriteManager);
        setPrivateField(gameLoop, "camera", mock(com.openggf.camera.Camera.class));
        setPrivateField(gameLoop, "fadeManager", fade);
        com.openggf.TitleCardLifecycleTestAccess.provider(gameLoop, titleCard);
        return titleCard;
    }

    private static BonusStageState bonusReturnState(int savedZoneAndAct, int savedApparentZoneAndAct) {
        return new BonusStageState(
                savedZoneAndAct, savedApparentZoneAndAct, 0, 0, -1, 0, 0, 0,
                0, 0, 0, 0, (byte) 0, (byte) 0, 0, 0L, 0);
    }

    @Test
    void bonusStageExitHoldsTheStageForPalFadeToBlacksTwentyTwoVints() throws Exception {
        FadeManager fade = new FadeManager();
        installBonusStageReturnMocks(fade);
        BonusStageProvider provider = mock(BonusStageProvider.class);
        when(provider.getRewards()).thenReturn(BonusStageProvider.BonusStageRewards.none());
        when(provider.getSavedState()).thenReturn(bonusReturnState(0x0000, 0x0000));
        BonusStageSessionTestAccess.provider(gameLoop, provider);
        setPrivateField(gameLoop, "currentGameMode", GameMode.BONUS_STAGE);

        BonusStageSessionTestAccess.exit(gameLoop);

        // loc_61076 raises Restart_level_flag; LevelLoop branches to Level:
        // (sonic3k.asm:7927-7928), whose Pal_FadeToBlack loops $15 + dbf = 22
        // V-ints before the reload begins (sonic3k.asm:7555-7556, 5074-5083).
        final int palFadeToBlackVints = 0x15 + 1;
        for (int vint = 1; vint < palFadeToBlackVints; vint++) {
            fade.update();
            assertEquals(GameMode.BONUS_STAGE, gameLoop.getCurrentGameMode(),
                    "the stage stays held through V-int " + vint);
            assertTrue((Boolean) BonusStageSessionTestAccess.pending(gameLoop));
        }
        fade.update();
        assertEquals(GameMode.TITLE_CARD, gameLoop.getCurrentGameMode(),
                "the reload follows the fade's last V-int");
        verify(provider).onExit();
    }

    @Test
    void bonusStageReturnShowsTheApparentZoneTitleCard() throws Exception {
        TitleCardProvider titleCard = installBonusStageReturnMocks(mock(FadeManager.class));
        BonusStageProvider provider = mock(BonusStageProvider.class);
        when(provider.getRewards()).thenReturn(BonusStageProvider.BonusStageRewards.none());
        setPrivateField(gameLoop, "currentGameMode", GameMode.BONUS_STAGE);

        BonusStageSessionTestAccess.exited(gameLoop, provider, bonusReturnState(0x0001, 0x0000));

        // Level/loc_62B6 installs Obj_TitleCard unless the zone is $1701 or
        // Act3_flag is set (sonic3k.asm:7762-7767); Obj_TitleCardInit draws the
        // apparent zone and act (sonic3k.asm:62171-62195). The recorded gumball
        // exit spawns Obj_TitleCard ($2D690) on its reload.
        assertEquals(GameMode.TITLE_CARD, gameLoop.getCurrentGameMode());
        verify(titleCard).initialize(0, 0);
    }

    @Test
    void testDoExitResultsScreenWritesSaveForActiveSlot() throws Exception {
        SessionManager.clear();

        String gameCode = "test_special_stage_return";
        Path saveDir = Path.of("saves").resolve(gameCode);
        deleteRecursively(saveDir);

        GameModule module = neutralGameModule();
        when(module.getSaveSnapshotProvider()).thenReturn((reason, ctx) -> Map.of("marker", "special"));
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                gameCode, 1, new SelectedTeam("sonic", List.of()), 0, 0);
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.openGameplaySession(module, saveContext);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        when(levelManager.getCurrentLevel()).thenReturn(mock(com.openggf.level.AbstractLevel.class));
        when(levelManager.getCurrentZone()).thenReturn(0);
        when(levelManager.getCurrentAct()).thenReturn(0);
        when(levelManager.getCurrentLevelMusicId()).thenReturn(-1);
        when(levelManager.getCheckpointState()).thenReturn(null);
        when(levelManager.hasBigRingReturn()).thenReturn(false);

        com.openggf.sprites.managers.SpriteManager spriteManager = mock(com.openggf.sprites.managers.SpriteManager.class);
        when(spriteManager.getSprite(anyString())).thenReturn(null);
        when(spriteManager.getSidekicks()).thenReturn(List.of());

        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "spriteManager", spriteManager);
        setPrivateField(gameLoop, "camera", mock(com.openggf.camera.Camera.class));
        setPrivateField(gameLoop, "fadeManager", mock(FadeManager.class));
        SpecialStageLifecycleTestAccess.write(gameLoop, "resultsScreen", mock(com.openggf.game.ResultsScreen.class));
        setPrivateField(gameLoop, "currentGameMode", GameMode.SPECIAL_STAGE_RESULTS);

        invokePrivateMethod(gameLoop, "doExitResultsScreen");

        com.openggf.game.save.SessionSaveRequests.flushPendingSaves(); // in-game saves write off-frame
        assertTrue(Files.exists(saveDir.resolve("slot1.json")));
        deleteRecursively(saveDir);
    }

    @Test
    void testStepDoesNotWriteSaveForActiveSlotOnSeamlessTransition() throws Exception {
        SessionManager.clear();
        gameLoop.setGameplayMode(null);

        String gameCode = "test_seamless_transition";
        Path saveDir = Path.of("saves").resolve(gameCode);
        deleteRecursively(saveDir);

        GameModule module = neutralGameModule();
        when(module.getSaveSnapshotProvider()).thenReturn((reason, ctx) -> Map.of("marker", "seamless"));
        when(module.getTitleCardProvider()).thenReturn(null);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                gameCode, 1, new SelectedTeam("sonic", List.of()), 0, 0);
        SessionManager.openGameplaySession(module, saveContext);

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        // Run the real constructor so final rewind-adapter owners exist; every
        // method stays a mock default unless stubbed.
        com.openggf.sprites.managers.SpriteManager spriteManager = mock(com.openggf.sprites.managers.SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        SeamlessLevelTransitionRequest request = SeamlessLevelTransitionRequest
                .builder(SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .targetZoneAct(1, 0)
                .build();
        when(levelManager.consumeSeamlessTransitionRequest()).thenReturn(request);
        when(levelManager.consumeInLevelTitleCardRequest()).thenReturn(false);

        bindMockGameplay(levelManager, spriteManager, mock(FadeManager.class));

        setPrivateField(gameLoop, "currentGameMode", GameMode.LEVEL);

        gameLoop.step();

        verify(levelManager).applySeamlessTransition(request);
        assertTrue(Files.notExists(saveDir.resolve("slot1.json")));
        deleteRecursively(saveDir);
    }

    @Test
    void testStepWritesSaveForS2CreditsTransition() throws Exception {
        SessionManager.clear();
        gameLoop.setGameplayMode(null);

        String gameCode = "test_s2_credits_transition";
        Path saveDir = Path.of("saves").resolve(gameCode);
        deleteRecursively(saveDir);

        GameModule module = neutralGameModule();
        EndingProvider endingProvider = mock(EndingProvider.class);
        when(module.getSaveSnapshotProvider()).thenReturn((reason, ctx) -> Map.of("marker", "credits"));
        when(module.getEndingProvider()).thenReturn(endingProvider);
        when(endingProvider.saveReasonOnEndingStart()).thenReturn(
                java.util.Optional.of(com.openggf.game.save.SaveReason.PROGRESSION_SAVE));
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                gameCode, 1, new SelectedTeam("sonic", List.of()), 10, 0);
        SessionManager.openGameplaySession(module, saveContext);

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        com.openggf.sprites.managers.SpriteManager spriteManager = mock(com.openggf.sprites.managers.SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        FadeManager fadeManager = mock(FadeManager.class);
        when(levelManager.consumeSeamlessTransitionRequest()).thenReturn(null);
        when(levelManager.consumeInLevelTitleCardRequest()).thenReturn(false);
        when(levelManager.consumeTitleCardRequest()).thenReturn(false);
        when(levelManager.consumeRespawnRequest()).thenReturn(false);
        when(levelManager.consumeNextActRequest()).thenReturn(false);
        when(levelManager.consumeNextZoneRequest()).thenReturn(false);
        when(levelManager.consumeZoneActRequest()).thenReturn(false);
        when(levelManager.consumeCreditsRequest()).thenReturn(true);
        when(fadeManager.isActive()).thenReturn(false);

        EngineContext existing = EngineServices.current();
        EngineContext injected = new EngineContext(existing.configuration(), existing.graphics(),
                mock(com.openggf.audio.AudioManager.class), existing.roms(), existing.profiler(),
                existing.debugOverlay(), existing.playbackDebug(), existing.romDetection(),
                existing.crossGameFeatures(), existing.moduleResolutionService());
        gameLoop = new GameLoop(injected, mockInputHandler);
        bindMockGameplay(levelManager, spriteManager, fadeManager);

        setPrivateField(gameLoop, "currentGameMode", GameMode.LEVEL);

        gameLoop.step();

        com.openggf.game.save.SessionSaveRequests.flushPendingSaves(); // in-game saves write off-frame
        assertTrue(Files.exists(saveDir.resolve("slot1.json")));
        deleteRecursively(saveDir);
    }

    @Test
    void testDoEnterEndingDoesNotWriteSaveForActiveSlot() throws Exception {
        SessionManager.clear();

        String gameCode = "test_ending_clear";
        Path saveDir = Path.of("saves").resolve(gameCode);
        deleteRecursively(saveDir);

        EndingProvider endingProvider = mock(EndingProvider.class);
        when(endingProvider.getCurrentPhase()).thenReturn(EndingPhase.CUTSCENE);

        GameModule module = neutralGameModule();
        when(module.getEndingProvider()).thenReturn(endingProvider);
        when(module.getSaveSnapshotProvider()).thenReturn(
                (reason, ctx) -> Map.of("clear", ctx.isClear(), "marker", "ending"));
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                gameCode, 1, new SelectedTeam("sonic", List.of()), 0, 0);
        SessionManager.openGameplaySession(module, saveContext);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        invokePrivateMethod(getPrivateField(gameLoop, "endingSession"), "doEnterEnding");

        Path slotFile = saveDir.resolve("slot1.json");
        assertTrue(Files.notExists(slotFile));
        assertFalse(saveContext.isClear());
        verify(endingProvider).initialize();
        deleteRecursively(saveDir);
    }

    @Test
    void doEnterEndingStartsRevealWhenPreviousFadeIsHoldingWhite() throws Exception {
        SessionManager.clear();

        EndingProvider endingProvider = mock(EndingProvider.class);
        when(endingProvider.getCurrentPhase()).thenReturn(EndingPhase.CUTSCENE);

        GameModule module = neutralGameModule();
        when(module.getEndingProvider()).thenReturn(endingProvider);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);

        SaveSessionContext saveContext = SaveSessionContext.forSlot(
                "test_ending_hold_white_reveal", 1, new SelectedTeam("sonic", List.of()), 10, 0);
        SessionManager.openGameplaySession(module, saveContext);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(true);
        when(fadeManager.getState()).thenReturn(FadeManager.FadeState.HOLD_WHITE);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(getPrivateField(gameLoop, "endingSession"), "doEnterEnding");

        verify(endingProvider).initialize();
        verify(fadeManager).startFadeFromWhite(any());
        assertEquals(GameMode.ENDING_CUTSCENE, gameLoop.getCurrentGameMode());
    }

    @Test
    void testDoExitTitleScreenRoutesOnePlayerToNativeDataSelect() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        assertEquals(1, nativeDelegate.initializeCalls);
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testDoExitTitleScreenRoutesS1OnePlayerToDonatedDataSelectWhenPresentationResolvesToS3k() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_SOURCE, "s3k");

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                S3kDataSelectManager::new,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S1);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        assertInstanceOf(S3kDataSelectManager.class, dataSelect.delegate(),
                "Donated S1 data select should resolve to the native S3K manager");

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testDoExitTitleScreenRoutesS2OnePlayerToDonatedDataSelectWhenPresentationResolvesToS3k() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                S3kDataSelectManager::new,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        assertInstanceOf(S3kDataSelectManager.class, dataSelect.delegate(),
                "Donated S2 data select should resolve to the native S3K manager");

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testDoExitTitleScreenRejectsUnsupportedTwoPlayerWithoutStartingLevel() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.TWO_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertEquals(1, titleScreen.initializeCalls);

        titleScreen.triggerExitHandler();

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertEquals(2, titleScreen.initializeCalls);
        assertEquals(0, nativeDelegate.initializeCalls);
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testDoExitTitleScreenRoutesToLevelWhenPresentationIsNotS3k() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        com.openggf.game.TitleScreenProvider titleScreen = mock(com.openggf.game.TitleScreenProvider.class);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(titleScreen).reset();
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        assertTrue(dataSelect.isActive(), "Provider presence alone should not trigger Data Select");
    }

    @Test
    void testDoExitTitleScreenDoesNotUseGenericFadeToBlackWhenRoutingToLevel() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        com.openggf.game.TitleScreenProvider titleScreen = mock(com.openggf.game.TitleScreenProvider.class);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(titleScreen).reset();
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager, never()).startFadeToBlack(any());
    }

    @Test
    void testDoExitTitleScreenStartsFadeFromBlackWhenRoutingToLevel() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        com.openggf.game.TitleScreenProvider titleScreen = mock(com.openggf.game.TitleScreenProvider.class);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(titleScreen).reset();
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager).startFadeFromBlack(any());
    }

    @Test
    void testRealSonic2TitleScreenProducesOnePlayerOnlyAfterStartAndConsumesItOnce() throws Exception {
        Sonic2GameModule module = new Sonic2GameModule();
        var title = module.getTitleScreenProvider();
        assertEquals(TitleScreenAction.OTHER, title.consumeExitAction());
        // Match TestSonic2NativeTitleControls.activeTitle's ready-state fixture;
        // the action itself must still be produced by the real Start branch.
        setPrivateField(title, "state", TitleScreenProvider.State.ACTIVE);
        setPrivateField(title, "introComplete", true);
        setPrivateField(title, "musicPlaying", true);
        setPrivateField(title, "sonicPaletteLoaded", true);
        var input = new InputHandler();
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        assertFalse(title.isExiting());
        assertEquals(TitleScreenAction.OTHER, title.consumeExitAction());

        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                com.openggf.control.PlayerInputState.of(0, 0, 0, 0, true, true),
                com.openggf.control.PlayerInputState.of(0, 0, 0, 0, false, false)));
        title.update(input);

        assertTrue(title.isExiting());
        assertEquals(TitleScreenAction.ONE_PLAYER, title.consumeExitAction());
        assertEquals(TitleScreenAction.OTHER, title.consumeExitAction());
    }

    @Test
    void testRealSonic1TitleScreenAdvertisesOnePlayerExitAction() {
        Sonic1GameModule module = new Sonic1GameModule();

        assertEquals(TitleScreenAction.ONE_PLAYER,
                module.getTitleScreenProvider().consumeExitAction());
    }

    @Test
    void testOtherTitleExitHandlerUsesExplicitLevelFallbackWithoutStartingSecondFade() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.OTHER);
        StubDataSelectProvider dataSelect = spy(new StubDataSelectProvider(DataSelectAction.none()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        gameLoop.getTitleScreenProvider();
        titleScreen.triggerExitHandler();

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager, never()).startFadeToBlack(any());
        verify(dataSelect, never()).initialize();
        assertTrue(dataSelect.isActive(), "The explicit OTHER fallback must leave Data Select unentered");
    }

    @Test
    void testTitleScreenExitHandlerEntersDataSelectThroughBlackFade() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_SOURCE, "s3k");

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        gameLoop.getTitleScreenProvider();
        titleScreen.triggerExitHandler();

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        assertEquals(0, nativeDelegate.initializeCalls);

        fadeCallback.get().run();

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        assertEquals(1, nativeDelegate.initializeCalls);
        verify(fadeManager).startFadeFromBlack(any());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testTitleScreenExitHandlerRoutesLevelThroughBlackFadeWhenDonationDisabled() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S1);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        gameLoop.getTitleScreenProvider();
        titleScreen.triggerExitHandler();

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());

        fadeCallback.get().run();

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager).startFadeFromBlack(any());
    }

    @Test
    void testOtherTitleExitRoutesLevelWithoutGenericFade() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_SOURCE, "s3k");

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.OTHER);
        StubDataSelectProvider dataSelect = spy(new StubDataSelectProvider(DataSelectAction.none()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager, never()).startFadeToBlack(any());
        verify(dataSelect, never()).initialize();
    }

    @Test
    void testExitTitleScreenRoutesLevelThroughBlackFadeWhenDonationDisabled() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());

        fadeCallback.get().run();

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager).startFadeFromBlack(any());
    }

    @Test
    void testExitTitleScreenDoesNotRouteToDonatedDataSelectWhenCrossGameFeaturesDisabled() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_SOURCE, "s3k");
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S1);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
        assertEquals(0, nativeDelegate.initializeCalls);

        fadeCallback.get().run();

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(fadeManager).startFadeFromBlack(any());
    }

    @Test
    void testExitTitleScreenRoutesDataSelectThroughBlackFade() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        verify(fadeManager).startFadeToBlack(any());
        assertEquals(0, nativeDelegate.initializeCalls);

        fadeCallback.get().run();

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        assertEquals(1, nativeDelegate.initializeCalls);
        verify(fadeManager).startFadeFromBlack(any());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testExitTitleScreenDoesNotStartS2PreviewWarmupWhenRoutingToDonatedDataSelect() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        var warmupManager = mock(com.openggf.game.sonic2.dataselect.S2DataSelectImageCacheManager.class,
                withSettings().extraInterfaces(Sonic2GameModule.S2DataSelectImageWarmup.class));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S2);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        when(module.getGameService(com.openggf.game.sonic2.dataselect.S2DataSelectImageCacheManager.class))
                .thenReturn(warmupManager);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        try (var donor = mockStatic(com.openggf.game.CrossGameFeatureProvider.class)) {
            donor.when(com.openggf.game.CrossGameFeatureProvider::isS3kDonorActive).thenReturn(true);

            invokePrivateMethod(gameLoop, "exitTitleScreen");

            assertNotNull(fadeCallback.get());
            assertEquals(0, nativeDelegate.initializeCalls);
            verify((Sonic2GameModule.S2DataSelectImageWarmup) warmupManager, never()).ensureGenerationStarted();

            fadeCallback.get().run();

            assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
            assertEquals(1, nativeDelegate.initializeCalls);
            verify((Sonic2GameModule.S2DataSelectImageWarmup) warmupManager, never()).ensureGenerationStarted();
        }

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        assertEquals(1, nativeDelegate.initializeCalls);
        verify(fadeManager).startFadeFromBlack(any());
    }

    @Test
    void testExitTitleScreenDoesNotRestartDataSelectFadeWhileActive() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false, true);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        invokePrivateMethod(gameLoop, "exitTitleScreen");
        invokePrivateMethod(gameLoop, "exitTitleScreen");

        verify(fadeManager, times(1)).startFadeToBlack(any());
        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertEquals(0, nativeDelegate.initializeCalls);
    }

    @Test
    void testTitleScreenExitHandlerRoutesDataSelectThroughBlackFade() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        TrackingNativeDataSelectProvider nativeDelegate = new TrackingNativeDataSelectProvider();
        DataSelectPresentationProvider dataSelect = new DataSelectPresentationProvider(
                nativeDelegate,
                new DataSelectSessionController(new S3kDataSelectProfile()));
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        FadeManager fadeManager = mock(FadeManager.class);
        when(fadeManager.isActive()).thenReturn(false);
        AtomicReference<Runnable> fadeCallback = new AtomicReference<>();
        doAnswer(invocation -> {
            fadeCallback.set(invocation.getArgument(0));
            return null;
        }).when(fadeManager).startFadeToBlack(any());
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", fadeManager);

        GameModuleRegistry.setCurrent(module);
        gameLoop.getTitleScreenProvider();
        titleScreen.triggerExitHandler();

        assertEquals(GameMode.TITLE_SCREEN, gameLoop.getCurrentGameMode());
        assertNotNull(fadeCallback.get());
        assertEquals(0, nativeDelegate.initializeCalls);

        fadeCallback.get().run();

        assertEquals(GameMode.DATA_SELECT, gameLoop.getCurrentGameMode());
        assertEquals(1, nativeDelegate.initializeCalls);
        verify(fadeManager).startFadeFromBlack(any());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
    }

    @Test
    void testDoExitTitleScreenDefaultsUnknownActionToOtherInsteadOfDataSelect() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);

        com.openggf.game.TitleScreenProvider titleScreen = mock(com.openggf.game.TitleScreenProvider.class);
        StubDataSelectProvider dataSelect = new StubDataSelectProvider(DataSelectAction.none());
        GameModule module = neutralGameModule();
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getDataSelectProvider()).thenReturn(dataSelect);
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S3K);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S3K);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        assertTrue(dataSelect.isActive(), "Unknown title actions must fail closed instead of entering Data Select");
    }

    @Test
    void testTitleScreenExitHandlerUsesOverlayPathWhenLevelSelectOverlayApplies() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, true);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.ONE_PLAYER);
        titleScreen.supportsLevelSelectOverlay = true;
        GameModule module = neutralGameModule();
        com.openggf.game.LevelSelectProvider levelSelect = mock(com.openggf.game.LevelSelectProvider.class);
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getLevelSelectProvider()).thenReturn(levelSelect);
        when(module.getDataSelectProvider()).thenReturn(new StubDataSelectProvider(DataSelectAction.none()));
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S1);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);
        setPrivateField(gameLoop, "fadeManager", mock(FadeManager.class));

        GameModuleRegistry.setCurrent(module);
        gameLoop.getTitleScreenProvider();
        titleScreen.triggerExitHandler();

        assertEquals(GameMode.LEVEL_SELECT, gameLoop.getCurrentGameMode());
        verify(levelManager, never()).loadZoneAndActForFreshRuntime(anyInt(), anyInt());
        verify(levelSelect).initializeFromTitleScreen();
        verify(levelSelect, never()).initialize();
        verify((FadeManager) getPrivateField(gameLoop, "fadeManager"), never()).startFadeToBlack(any());
    }

    @Test
    void testTitleScreenExitStartsLevelWhenModuleSuppressesLevelSelect() throws Exception {
        SessionManager.clear();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, true);

        StubTitleScreenProvider titleScreen = new StubTitleScreenProvider(TitleScreenAction.LEVEL_SELECT);
        titleScreen.supportsLevelSelectOverlay = true;
        GameModule module = neutralGameModule();
        com.openggf.game.LevelSelectProvider levelSelect = mock(com.openggf.game.LevelSelectProvider.class);
        when(module.suppressesLevelSelect()).thenReturn(true);
        when(module.getTitleScreenProvider()).thenReturn(titleScreen);
        when(module.getLevelSelectProvider()).thenReturn(levelSelect);
        when(module.getDataSelectProvider()).thenReturn(new StubDataSelectProvider(DataSelectAction.none()));
        when(module.getGameId()).thenReturn(com.openggf.game.GameId.S1);
        when(module.rngFlavour()).thenReturn(GameRng.Flavour.S1_S2);
        SessionManager.openGameplaySession(module);
        gameLoop.setGameplayMode(TestEnvironment.activeGameplayMode());

        com.openggf.level.LevelManager levelManager = mock(com.openggf.level.LevelManager.class);
        setPrivateField(gameLoop, "levelManager", levelManager);
        setPrivateField(gameLoop, "currentGameMode", GameMode.TITLE_SCREEN);

        GameModuleRegistry.setCurrent(module);
        invokePrivateMethod(gameLoop, "doExitTitleScreen");

        assertEquals(GameMode.LEVEL, gameLoop.getCurrentGameMode());
        verify(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        verify(levelSelect, never()).initializeFromTitleScreen();
        verify(levelSelect, never()).initialize();
        com.openggf.configuration.SonicConfigurationService.getInstance()
                .setConfigValue(com.openggf.configuration.SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
    }

    private MasterTitleLaunchCoordinator installLaunchCoordinator(SonicConfigurationService config,
                                                                  TrackingLaunchProfileStore store)
            throws Exception {
        MasterTitleLaunchCoordinator coordinator = new MasterTitleLaunchCoordinator(
                config, store, new LaunchProfileApplier(config));
        setPrivateField(gameLoop, "masterTitleLaunchCoordinator", coordinator);
        return coordinator;
    }

    private static Object invokePrivateResult(Object target, String methodName) throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static void invokePrivateMethod(Object target, String methodName) throws Exception {
        if (target instanceof GameLoop loop && SpecialStageLifecycleTestAccess.isOwnerMethod(methodName)) {
            SpecialStageLifecycleTestAccess.invoke(loop, methodName, new Class<?>[0]); return;
        }
        Method method = target.getClass().getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(target);
    }

    private static void invokePrivateMethod(Object target, String methodName, Class<?>[] parameterTypes, Object... args)
            throws Exception {
        if (target instanceof GameLoop loop && SpecialStageLifecycleTestAccess.isOwnerMethod(methodName)) {
            SpecialStageLifecycleTestAccess.invoke(loop, methodName, parameterTypes, args); return;
        }
        Method method = target.getClass().getDeclaredMethod(methodName, parameterTypes);
        method.setAccessible(true);
        method.invoke(target, args);
    }

    private static void setPrivateField(Object target, String fieldName, Object value) throws Exception {
        Field field = (target instanceof GameLoop ? GameLoop.class : target.getClass())
                .getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object getPrivateField(Object target, String fieldName) throws Exception {
        Field field = (target instanceof GameLoop ? GameLoop.class : target.getClass())
                .getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    private static com.openggf.physics.CollisionSystem mockCollisionSystem() {
        com.openggf.physics.CollisionSystem collisionSystem =
                mock(com.openggf.physics.CollisionSystem.class);
        // The gameplay context registers the collision system for rewind, so the
        // mock needs the same stable key the real one reports.
        when(collisionSystem.key()).thenReturn("collision-system");
        when(collisionSystem.capture()).thenReturn(
                new com.openggf.game.rewind.snapshot.CollisionSystemSnapshot(0, 0));
        return collisionSystem;
    }

    private void bindMockGameplay(com.openggf.level.LevelManager levelManager,
                                  com.openggf.sprites.managers.SpriteManager spriteManager,
                                  FadeManager fadeManager) {
        GameplayModeContext gameplayMode = SessionManager.getCurrentGameplayMode();
        gameplayMode.tearDownManagers();
        when(fadeManager.key()).thenReturn("fademanager");
        when(fadeManager.capture()).thenReturn(new com.openggf.graphics.FadeManagerSnapshot(
                FadeManager.FadeState.NONE,
                0,
                0.0f,
                0.0f,
                0.0f,
                0.0f,
                FadeManager.FadeType.BLACK,
                0,
                0,
                1,
                0.0f,
                0,
                false,
                false));
        when(spriteManager.rewindSnapshottable()).thenReturn(
                new com.openggf.game.rewind.RewindSnapshottable<com.openggf.game.rewind.snapshot.SpriteManagerSnapshot>() {
            @Override
            public String key() {
                return "sprites";
            }

            @Override
            public com.openggf.game.rewind.snapshot.SpriteManagerSnapshot capture() {
                return new com.openggf.game.rewind.snapshot.SpriteManagerSnapshot(
                        0,
                        new com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry[0]);
            }

            @Override
            public void restore(com.openggf.game.rewind.snapshot.SpriteManagerSnapshot snapshot) {
            }
        });
        gameplayMode.attachGameplayManagers(
                new com.openggf.camera.Camera(),
                new com.openggf.timer.TimerManager(),
                new com.openggf.game.GameStateManager(),
                fadeManager,
                new GameRng(GameRng.Flavour.S1_S2),
                new DefaultSolidExecutionRegistry());
        gameplayMode.attachLevelManagers(
                new com.openggf.level.WaterSystem(),
                new com.openggf.level.ParallaxManager(),
                mock(com.openggf.physics.TerrainCollisionManager.class),
                mockCollisionSystem(),
                spriteManager,
                levelManager);
        gameplayMode.attachSharedRegistries(
                new com.openggf.game.zone.ZoneRuntimeRegistry(),
                new com.openggf.game.palette.PaletteOwnershipRegistry(),
                new com.openggf.game.animation.AnimatedTileChannelGraph(),
                new com.openggf.game.render.SpecialRenderEffectRegistry(),
                new com.openggf.game.render.AdvancedRenderModeController(),
                new com.openggf.game.mutation.ZoneLayoutMutationPipeline());
        gameLoop.setGameplayMode(gameplayMode);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object enumConstant(Class<?> ownerClass, String nestedTypeName, String constantName)
            throws Exception {
        Class<?> nestedType = Class.forName(ownerClass.getName() + "$" + nestedTypeName);
        return Enum.valueOf((Class<? extends Enum>) nestedType.asSubclass(Enum.class), constantName);
    }

    private static void deleteRecursively(Path path) throws Exception {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    private static final class StubDataSelectProvider extends com.openggf.game.dataselect.AbstractDataSelectProvider {
        private final DataSelectExitTransition exitTransition;

        private StubDataSelectProvider(DataSelectAction action) {
            this(action, DataSelectExitTransition.defaultTransition());
        }

        private StubDataSelectProvider(DataSelectAction action, DataSelectExitTransition exitTransition) {
            this.pendingAction = action;
            this.state = State.EXITING;
            this.exitTransition = exitTransition;
        }

        @Override
        public DataSelectExitTransition exitTransition() {
            return exitTransition;
        }

        @Override
        public void initialize() {
        }

        @Override
        public void update(InputHandler input) {
        }

        @Override
        public void draw() {
        }

        @Override
        public void setClearColor() {
        }

        @Override
        public void reset() {
            state = State.INACTIVE;
            pendingAction = DataSelectAction.none();
        }

        @Override
        public State getState() {
            return state;
        }

        @Override
        public boolean isExiting() {
            return state == State.EXITING;
        }

        @Override
        public boolean isActive() {
            return state != State.INACTIVE;
        }
    }

    private static final class StubTitleScreenProvider implements TitleScreenProvider {
        private final TitleScreenAction exitAction;
        private int initializeCalls;
        private boolean supportsLevelSelectOverlay;
        private boolean exiting;
        private Runnable exitHandler = () -> {};

        private StubTitleScreenProvider(TitleScreenAction exitAction) {
            this.exitAction = exitAction;
        }

        private void triggerExitHandler() {
            exitHandler.run();
        }

        private void setExiting(boolean exiting) {
            this.exiting = exiting;
        }

        @Override
        public TitleScreenAction consumeExitAction() {
            return exitAction;
        }

        @Override
        public boolean supportsLevelSelectOverlay() {
            return supportsLevelSelectOverlay;
        }

        @Override
        public void initialize() {
            initializeCalls++;
        }

        @Override
        public void update(InputHandler input) {
        }

        @Override
        public void draw() {
        }

        @Override
        public void setClearColor() {
        }

        @Override
        public void reset() {
        }

        @Override
        public State getState() {
            return State.ACTIVE;
        }

        @Override
        public boolean isExiting() {
            return exiting;
        }

        @Override
        public boolean isActive() {
            return true;
        }

        @Override
        public void setExitToLevelHandler(Runnable handler) {
            exitHandler = handler != null ? handler : () -> {};
        }
    }

    private static final class TrackingNativeDataSelectProvider
            extends com.openggf.game.dataselect.AbstractDataSelectProvider {
        private int initializeCalls;

        @Override
        public void initialize() {
            initializeCalls++;
            state = State.FADE_IN;
        }

        @Override
        public void update(InputHandler input) {
        }

        @Override
        public void draw() {
        }

        @Override
        public void setClearColor() {
        }

        @Override
        public void reset() {
            state = State.INACTIVE;
        }

        @Override
        public State getState() {
            return state;
        }

        @Override
        public boolean isExiting() {
            return state == State.EXITING;
        }

        @Override
        public boolean isActive() {
            return state != State.INACTIVE;
        }
    }

    private static final class TrackingLaunchProfileStore extends LaunchProfileStore {
        private final LaunchProfile profile;
        private MasterTitleScreen.GameEntry loadedEntry;

        private TrackingLaunchProfileStore(SonicConfigurationService configService, LaunchProfile profile) {
            super(configService);
            this.profile = profile;
        }

        @Override
        public LaunchProfile load(MasterTitleScreen.GameEntry entry) {
            loadedEntry = entry;
            return profile;
        }
    }
}
