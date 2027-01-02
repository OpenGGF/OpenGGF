package com.openggf;

import com.openggf.audio.AudioBackend;
import com.openggf.audio.GameSound;
import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.HeadlessSmpsAudioBackend;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.NoDeviceAudioSink;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.AudioLogicalSnapshot;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.InputActionMasks;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameModule;
import com.openggf.game.RomDetectionService;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.program.CdStageExit;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.game.RomDataSource;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SaveManager;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.soniccd.backupram.CdBackupRam;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.titlescreen.Sonic3kTitleScreenManager;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.trace.replay.runs.RunLevelLoadCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Isolated
class TestEngineConfiguredHeadlessStartup {
    @TempDir
    Path temporaryDirectory;

    private SonicConfigurationService config;
    private AudioManager audio;
    private CrossGameFeatureProvider crossGameFeatures;

    @BeforeEach
    void setUp() {
        config = SonicConfigurationService.createStandalone(temporaryDirectory);
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
        config.setConfigValue(
                SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(
                SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
        audio = AudioManager.getInstance();
        audio.destroy();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        crossGameFeatures = mock(CrossGameFeatureProvider.class);
    }

    @AfterEach
    void tearDown() {
        Engine.clearGlobalInstance();
        SessionManager.clear();
        audio.destroy();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @Test
    void headlessStartupRetainsTheExactInputAndInitializedBackend()
            throws Exception {
        StartupProbeEngine engine = new StartupProbeEngine(context());
        InputHandler input = new InputHandler();
        TrackingBackend backend = new TrackingBackend();

        engine.initializeConfiguredHeadlessSession(input, backend);

        assertSame(input, engine.getGameLoop().getInputHandler());
        assertSame(backend, audio.getBackend());
        assertTrue(backend.initialized);
        assertEquals(1, engine.initializeGameCalls,
                "the shared configured-startup branch must own game startup");
        var ensureBackend = Engine.class.getDeclaredMethod(
                "ensureMasterTitleAudioBackend");
        ensureBackend.setAccessible(true);
        ensureBackend.invoke(engine);
        assertSame(backend, audio.getBackend(),
                "later startup owners must ensure the retained sink, never install LWJGL");
        assertThrows(IllegalStateException.class,
                () -> engine.initializeConfiguredHeadlessSession(
                        new InputHandler(), new TrackingBackend()));

        engine.closeConfiguredHeadlessSession();
        engine.closeConfiguredHeadlessSession();
        assertFalse(input.hasLogicalOverride());
    }

    @Test
    void launchPreparationRetainsTheSuppliedBackendAndRebuildsItsNoDeviceSink() throws Exception {
        StartupProbeEngine engine = new StartupProbeEngine(context());
        TrackingBackend backend = new TrackingBackend();
        engine.initializeConfiguredHeadlessSession(new InputHandler(), backend);
        var prepare = Engine.class.getDeclaredMethod("preparePresentationForLaunch", GameModule.class);
        prepare.setAccessible(true);
        GameModule module = mock(GameModule.class);
        try (var capture = audio.beginLiveCaptureAudio(60)) {
            for (int launch = 0; launch < 2; launch++) {
                audio.resetState(); // the real launch owner resets runtime audio first
                assertEquals(true, prepare.invoke(engine, module));
                assertSame(backend, audio.getBackend());
                assertTrue(audio.hasInstalledBackend(backend));
                assertTrue(backend.lastSink instanceof NoDeviceAudioSink);
                assertEquals(launch + 2, backend.sinkCreations,
                        "each reset rebuilds only the retained backend's no-device sink");
                audio.presentFrame(PresentationMode.FORWARD);
                short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];
                assertTrue(capture.drainPresentationFrame(packet) > 0,
                        "offline capture still receives the production presentation packet");
            }
            assertEquals(1, backend.initCalls);
            assertEquals(0, backend.destroyCalls, "launch must never replace the supplied backend");
        } finally {
            engine.closeConfiguredHeadlessSession();
        }
    }

    @Test
    void productionOfflineBackendRemainsInstalledWhenALaunchRebuildsPresentation() throws Exception {
        EngineContext services = context();
        StartupProbeEngine engine = new StartupProbeEngine(services);
        var backend = new HeadlessSmpsAudioBackend(config, services.profiler(), services.audio());
        engine.initializeConfiguredHeadlessSession(new InputHandler(), backend);
        var prepare = Engine.class.getDeclaredMethod("preparePresentationForLaunch", GameModule.class);
        prepare.setAccessible(true);
        try {
            audio.resetState();
            assertEquals(true, prepare.invoke(engine, mock(GameModule.class)));
            assertTrue(audio.hasInstalledBackend(backend));
            try (var sink = backend.createPresentationSink(failure -> { throw new AssertionError(failure); }, ignored -> { })) {
                assertTrue(sink instanceof NoDeviceAudioSink);
            }
            try (var capture = audio.beginLiveCaptureAudio(60)) {
                audio.presentFrame(PresentationMode.FORWARD);
                assertTrue(capture.drainPresentationFrame(new short[capture.maxStereoFramesPerPacket() * 2]) > 0);
                assertTrue(audio.hasInstalledBackend(backend));
            }
        } finally {
            engine.closeConfiguredHeadlessSession();
        }
    }

    @Test
    void failedBackendInitializationCannotSilentlyInstallAnAlternateBackend() {
        StartupProbeEngine engine = new StartupProbeEngine(context());

        assertThrows(IllegalStateException.class,
                () -> engine.initializeConfiguredHeadlessSession(
                        new InputHandler(), new FailingBackend()));
        assertEquals(0, engine.initializeGameCalls);
    }

    @Test
    void failedConfiguredStartupDestroysTheInstalledBackendAndAllowsRetry() {
        FailingStartupProbeEngine engine =
                new FailingStartupProbeEngine(context());
        InputHandler firstInput = new InputHandler();
        firstInput.setLogicalOverride(LogicalInputSnapshot.neutral());
        TrackingBackend firstBackend = new TrackingBackend();

        assertThrows(IllegalStateException.class,
                () -> engine.initializeConfiguredHeadlessSession(
                        firstInput, firstBackend));

        assertEquals(0, firstBackend.destroyCalls,
                "the caller must retain cleanup ordering after startup fails");
        assertTrue(firstInput.hasLogicalOverride());
        assertFalse(audio.captureLogicalSnapshot().ringLeft());

        engine.closeConfiguredHeadlessSession();

        assertEquals(1, firstBackend.destroyCalls);
        assertFalse(firstInput.hasLogicalOverride());
        assertCleanLogicalAudioState();

        TrackingBackend retryBackend = new TrackingBackend();
        engine.initializeConfiguredHeadlessSession(
                new InputHandler(), retryBackend);
        assertSame(retryBackend, audio.getBackend());
        assertEquals(2, engine.initializeGameCalls);
        assertCleanLogicalAudioState();
        engine.closeConfiguredHeadlessSession();
        assertEquals(1, retryBackend.destroyCalls);
    }

    @Test
    void successiveHeadlessSessionsStartWithFreshAudioAndReleaseInputLast() {
        InputHandler firstInput = new InputHandler();
        firstInput.setLogicalOverride(LogicalInputSnapshot.neutral());
        TrackingBackend firstBackend = new TrackingBackend(firstInput);
        StartupProbeEngine first = new StartupProbeEngine(context());
        first.initializeConfiguredHeadlessSession(firstInput, firstBackend);
        audio.playSfx(GameSound.RING);
        AudioLogicalSnapshot dirty = audio.captureLogicalSnapshot();
        assertFalse(dirty.ringLeft());
        assertTrue(dirty.commandEntryCount() > 0);

        first.closeConfiguredHeadlessSession();

        assertTrue(firstBackend.logicalOverridePresentDuringDestroy,
                "runtime resources must close before the BK2 input override");
        assertFalse(firstInput.hasLogicalOverride());
        assertCleanLogicalAudioState();
        verify(crossGameFeatures).resetState();

        StartupProbeEngine second = new StartupProbeEngine(context());
        TrackingBackend secondBackend = new TrackingBackend();
        second.initializeConfiguredHeadlessSession(
                new InputHandler(), secondBackend);

        assertCleanLogicalAudioState();
        second.closeConfiguredHeadlessSession();
        verify(crossGameFeatures, times(2)).resetState();
    }

    @Test
    void configuredStartupBranchSelectionIsSharedAndComplete() {
        assertEquals(Engine.ConfiguredStartupBranch.GAME,
                Engine.resolveConfiguredStartupBranch(config));

        config.setConfigValue(
                SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, true);
        assertEquals(Engine.ConfiguredStartupBranch.MASTER_TITLE,
                Engine.resolveConfiguredStartupBranch(config));

        config.setConfigValue(
                SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, true);
        assertEquals(Engine.ConfiguredStartupBranch.LEGAL_DISCLAIMER,
                Engine.resolveConfiguredStartupBranch(config));
    }

    @Test
    void closeConfiguredHeadlessSessionClearsGameplaySessionOwnership() {
        StartupProbeEngine engine = new StartupProbeEngine(context());
        engine.initializeConfiguredHeadlessSession(
                new InputHandler(), new TrackingBackend());
        GameModule module = mock(GameModule.class);
        when(module.createRuntimeArtCoordinator(any()))
                .thenReturn(RuntimeArtCoordinator.NONE);
        SessionManager.openGameplaySession(module);

        engine.closeConfiguredHeadlessSession();

        assertNull(SessionManager.getCurrentWorldSession());
        assertNull(SessionManager.getCurrentGameplayMode());
    }

    @Test
    void realS3kConfiguredFrontendLaunchesFreshAizThroughOrdinaryInput()
            throws Exception {
        var romFile = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(romFile != null, "S3K ROM unavailable");
        Path romPath = romFile.toPath().toRealPath();
        assertEquals("cfbf98c36c776677290a872547ac47c53d2761d6",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                        .digest(Files.readAllBytes(romPath))),
                "this control requires the original locked-on World ROM");
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, "s3k");
        config.setConfigValue(SonicConfiguration.SONIC_3K_ROM, romPath.toString());
        config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY,
                temporaryDirectory.toString());
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, true);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.LAUNCH_S3K_CROSS_GAME_SOURCE, "off");
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setConfigValue(SonicConfiguration.REGION, "NTSC");

        GraphicsManager graphics = new GraphicsManager();
        graphics.initHeadless();
        RomManager roms = RomManager.getInstance();
        Rom previousRom = roms.isRomAvailable() ? roms.getRom() : null;
        String previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY,
                temporaryDirectory.resolve("saves").toString());
        roms.setRom(null); // Let production open the configured file and detect its module.
        Engine engine = new Engine(new EngineContext(config, graphics, audio, roms,
                PerformanceProfiler.getInstance(), DebugOverlayManager.getInstance(),
                PlaybackDebugManager.getInstance(), RomDetectionService.getInstance(),
                CrossGameFeatureProvider.getInstance()));
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config));
        NullAudioBackend backend = new NullAudioBackend();
        Rom openedRom = null;
        try {
            engine.initializeConfiguredHeadlessSession(input, backend);
            openedRom = roms.getRom();
            GameLoop loop = engine.getGameLoop();
            assertSame(input, loop.getInputHandler());
            assertSame(backend, audio.getBackend(),
                    "real configured startup must retain the caller-owned headless backend");
            var frontend = SessionManager.getCurrentGameplayMode();
            var frontendWorld = frontend.getWorldSession();
            var source = assertInstanceOf(RomDataSource.class,
                    frontendWorld.getDataSource());
            assertSame(openedRom, source.rom().orElseThrow());
            assertEquals(GameId.S3K, frontendWorld.rootGameModule().getGameId());
            assertSame(frontendWorld.rootGameModule(), frontendWorld.resolvedGameModule());
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
            var title = assertInstanceOf(Sonic3kTitleScreenManager.class,
                    loop.getTitleScreenProvider());
            assertEquals(TitleScreenProvider.State.INTRO_TEXT_FADE_IN, title.getState());
            assertNull(frontendWorld.getCurrentLevel());
            assertEquals(0, frontend.getLevelManager().getCompletedProductionLoadGeneration());
            assertTrue(frontend.runLevelLoads().latest().isEmpty());

            // Safety budgets only: these iterations are not a native reset/movie clock oracle.
            Bk2FrameInput previous = null;
            var titleStates = EnumSet.of(title.getState());
            for (int budget = 3000; title.getState() != TitleScreenProvider.State.ACTIVE
                    && budget > 0; budget--) {
                previous = presentConfiguredInput(loop, input, previous, 0, false);
                titleStates.add(title.getState());
                assertSame(frontend, SessionManager.getCurrentGameplayMode());
                assertNull(frontendWorld.getCurrentLevel());
            }
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
            assertTrue(titleStates.contains(TitleScreenProvider.State.INTRO_TEXT_HOLD));
            previous = presentConfiguredInput(loop, input, previous, 0, true);
            for (int budget = 3000; loop.getCurrentGameMode() == GameMode.TITLE_SCREEN
                    && budget > 0; budget--) {
                previous = presentConfiguredInput(loop, input, previous, 0, false);
            }
            assertEquals(GameMode.DATA_SELECT, loop.getCurrentGameMode());
            var menu = assertInstanceOf(DataSelectPresentationProvider.class,
                    loop.getDataSelectProvider());
            for (int budget = 3000; menu.getState() != DataSelectProvider.State.ACTIVE
                    && budget > 0; budget--) {
                previous = presentConfiguredInput(loop, input, previous, 0, false);
            }
            assertEquals(DataSelectProvider.State.ACTIVE, menu.getState());
            assertEquals(0, menu.controller().menuModel().getSelectedRow(), "NO SAVE row");
            assertTrue(menu.controller().slotSummaries().stream()
                    .noneMatch(summary -> summary.isLoadable()), "isolated blank save root");
            assertSame(frontend, SessionManager.getCurrentGameplayMode());
            assertEquals(0, frontend.getLevelManager().getCompletedProductionLoadGeneration());
            previous = presentConfiguredInput(loop, input, previous, 0, true);
            for (int budget = 3000; loop.getCurrentGameMode() == GameMode.DATA_SELECT
                    && budget > 0 && menu.launchErrorMessage().isEmpty(); budget--) {
                previous = presentConfiguredInput(loop, input, previous, 0, false);
            }
            assertTrue(menu.launchErrorMessage().isEmpty(),
                    () -> "production launch failure: " + menu.launchErrorMessage());
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            var gameplay = SessionManager.getCurrentGameplayMode();
            var world = gameplay.getWorldSession();
            var level = gameplay.getLevelManager();
            assertNotSame(frontend, gameplay);
            assertNotSame(frontendWorld, world);
            assertSame(source, world.getDataSource(), "DataSelect retains the pinned ROM source");
            assertSame(world, level.getWorldSession());
            assertSame(level.getCurrentLevel(), world.getCurrentLevel());
            assertInstanceOf(Sonic3kLevel.class, world.getCurrentLevel());
            assertEquals(0, level.getCurrentZone());
            assertEquals(0, level.getRomZoneId());
            assertEquals(0, level.getCurrentAct());
            assertEquals(1, level.getCompletedProductionLoadGeneration());
            var receipt = gameplay.runLevelLoads().latest().orElseThrow();
            assertEquals(RunLevelLoadCause.ORDINARY, receipt.cause());
            assertEquals(level.getCompletedProductionLoadGeneration(),
                    receipt.identity().loadGeneration());
            assertEquals(level.getCurrentZone(), receipt.identity().progressionZone());
            assertEquals(level.getRomZoneId(), receipt.identity().romZone());
            assertEquals(level.getCurrentAct(), receipt.identity().act());
            assertTrue(world.getSaveSessionContext().activeSlot().isEmpty());
            var sprites = gameplay.getSpriteManager();
            var player = sprites.getMainPlayable();
            assertEquals("sonic", player.characterKey().persisted());
            assertEquals(1, sprites.getSidekicks().size());
            assertEquals("tails", sprites.getSidekicks().getFirst().characterKey().persisted());

            // Observe the genuine first level body, including native intro ownership.
            var objects = gameplay.getObjectManager();
            boolean ordinaryPass = false;
            for (int budget = 3000; !ordinaryPass && budget > 0; budget--) {
                int beforeSprites = sprites.getFrameCounter();
                int beforeObjects = objects.getFrameCounter();
                int beforeLevel = level.getFrameCounter();
                previous = presentConfiguredInput(loop, input, previous,
                        AbstractPlayableSprite.INPUT_RIGHT, false);
                assertSame(gameplay, SessionManager.getCurrentGameplayMode());
                assertSame(player, sprites.getMainPlayable());
                assertSame(input, loop.getInputHandler());
                assertSame(backend, audio.getBackend());
                assertSame(receipt, gameplay.runLevelLoads().latest().orElseThrow());
                ordinaryPass = sprites.getFrameCounter() == beforeSprites + 1
                        && objects.getFrameCounter() == beforeObjects + 1
                        && level.getFrameCounter() == beforeLevel + 1;
            }
            assertTrue(ordinaryPass, "first production input/player/object body must execute");
            int beforeSprites = sprites.getFrameCounter();
            int beforeObjects = objects.getFrameCounter();
            int beforeLevel = level.getFrameCounter();
            var action = new Bk2FrameInput(previous.frameIndex() + 1,
                    AbstractPlayableSprite.INPUT_RIGHT | AbstractPlayableSprite.INPUT_JUMP,
                    InputActionMasks.ACTION_B, false, "ordinary AIZ input edge");
            input.setLogicalOverride(RecordedInputSnapshots.fromBk2(action, previous));
            loop.step();
            Engine.presentOuterAudioFrame(loop, false, false);
            assertEquals(beforeSprites + 1, sprites.getFrameCounter());
            assertEquals(beforeObjects + 1, objects.getFrameCounter());
            assertEquals(beforeLevel + 1, level.getFrameCounter());
            assertEquals(InputActionMasks.ACTION_B,
                    sprites.getJoypadPressSnapshot().player1ActionPressed());
            assertEquals(AbstractPlayableSprite.INPUT_RIGHT,
                    input.logical().player1().heldMask() & AbstractPlayableSprite.INPUT_RIGHT);
            assertSame(gameplay, SessionManager.getCurrentGameplayMode());
            assertSame(world, SessionManager.getCurrentWorldSession());
            assertSame(world.getCurrentLevel(), level.getCurrentLevel());
            assertSame(player, sprites.getMainPlayable());
            assertSame(input, loop.getInputHandler());
            assertSame(backend, audio.getBackend());
            assertSame(receipt, gameplay.runLevelLoads().latest().orElseThrow());
            assertFalse(player.getDead());
        } finally {
            try {
                engine.closeConfiguredHeadlessSession();
            } finally {
                input.clearLogicalOverride();
                graphics.cleanup();
                if (openedRom != null && openedRom != previousRom) openedRom.close();
                roms.setRom(previousRom);
                if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
                else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
            }
        }
        assertFalse(input.hasLogicalOverride());
        assertNull(SessionManager.getCurrentGameplayMode());
        assertNull(SessionManager.getCurrentWorldSession());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"absent", "empty", "existing", "damaged"})
    void cdCoopNeverOpensTheCampaignSlot(String initial) throws Exception {
        CdTestMedia.usaCue();
        var root = temporaryDirectory.resolve("campaign");
        var file = root.resolve("soniccd/slot0.json");
        if ("existing".equals(initial)) {
            var ram = CdBackupRam.open(new byte[CdSaveRecord.FILE_BYTES], CdBackupRamHost.durable(root), 0);
            assertEquals(CdBackupRam.Init.READY, ram.initialize());
            ram.writeVariables(new CdSaveVariables(0x0401, 0x15, 2, 1, 0, 3, 7));
            new SaveManager(root).flushPendingWrites();
            assertTrue(Files.exists(file));
        } else if (!"absent".equals(initial)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "empty".equals(initial) ? "" : "{damaged");
        }
        byte[] original = Files.exists(file) ? Files.readAllBytes(file) : null;
        var oldRoot = System.setProperty(SavePaths.ROOT_PROPERTY, root.toString());
        var oldTeam = System.getProperty("openggf.coop");
        var oldPreview = System.setProperty("openggf.sharedScreen", "true");
        try {
            var seat = new CoopSession.Seat("sonic", null);
            var lobby = CoopSession.campaign(GameId.SCD, java.util.List.of(seat, seat), CoopSession.CameraRule.PACE);
            System.clearProperty("openggf.coop");
            visitCd(lobby, false, root, original);
            visitCd(lobby, true, root, original);
            System.setProperty("openggf.coop", "sonic,sonic");
            visitCd(null, false, root, original);
            visitCd(null, true, root, original);
            System.clearProperty("openggf.coop");
            // A later solo launch in this JVM must have a real writable host.
            var solo = temporaryDirectory.resolve("solo");
            System.setProperty(SavePaths.ROOT_PROPERTY, solo.toString());
            visitCd(null, false, solo, null);
            var check = CdBackupRam.open(new byte[CdSaveRecord.FILE_BYTES], CdBackupRamHost.durable(solo), 0);
            assertEquals(CdBackupRam.Init.READY, check.initialize());
            assertEquals(new CdSaveVariables(0x0100, 1, 0, 0, 0, 1, 1), check.readVariables());
            assertSlotUnchanged(root, original);
        } finally {
            if (oldRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, oldRoot);
            if (oldPreview == null) System.clearProperty("openggf.sharedScreen");
            else System.setProperty("openggf.sharedScreen", oldPreview);
            if (oldTeam == null) System.clearProperty("openggf.coop");
            else System.setProperty("openggf.coop", oldTeam);
        }
    }

    private void visitCd(CoopSession lobby, boolean fail, Path root, byte[] original) throws Exception {
        boolean party = lobby != null || System.getProperty("openggf.coop") != null;
        config.clearSessionOverrides();
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, "scd");
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        var services = context();
        services.graphics().initHeadless();
        var clock = com.openggf.game.session.EngineTiming.vIntRunCounter(services);
        clock.seed(1237);
        long expectedAfterClose = clock.value();
        var engine = new Engine(services) {
            @Override public void initializeGame() {
                if (lobby == null) super.initializeGame();
                else {
                    lobby.apply(config);
                    initializeGame(null, lobby);
                }
                if (fail) throw new IllegalStateException("failure after media and world setup");
            }
        };
        try {
            if (fail) {
                var error = assertThrows(IllegalStateException.class, () ->
                        engine.initializeConfiguredHeadlessSession(new InputHandler(), new NullAudioBackend()));
                assertEquals("failure after media and world setup", error.getMessage());
                assertSlotUnchanged(root, original);
            } else {
                engine.initializeConfiguredHeadlessSession(new InputHandler(), new NullAudioBackend());
                assertEquals(party, CoopRoster.from(GameServices.level().getWorldSession()) != null);
                if (party) assertSlotUnchanged(root, original);
                var loop = engine.getGameLoop();
                awaitCdStage(loop, CdStagePayload.R11A);
                for (int pass = 0; pass < 60; pass++) loop.step();
                // CD LevelStart clears its stage clock. Solo must keep that live
                // count on close, while co-op must restore the borrowed one.
                if (!party) {
                    expectedAfterClose = clock.value();
                    org.junit.jupiter.api.Assertions.assertNotEquals(1237L, expectedAfterClose);
                }
                var ram = GameServices.module().getGameService(CdSceneCoordinator.class).flow().backupRam();
                // Exercise the device directly even if campaign writes have already been disabled.
                ram.writeVariables(new CdSaveVariables(0x0100, 1, 0, 0, 0, 1, 1));
                if (party) assertSlotUnchanged(root, original);
            }
        } finally {
            engine.closeConfiguredHeadlessSession();
            services.graphics().cleanup();
            new SaveManager(root).flushPendingWrites();
        }
        if (party) assertSlotUnchanged(root, original);
        assertEquals(expectedAfterClose, clock.value(), "Only co-op returns the menu clock");
    }

    private static void assertSlotUnchanged(Path root, byte[] original) throws Exception {
        new SaveManager(root).flushPendingWrites();
        var slot = root.resolve("soniccd/slot0.json");
        if (original == null) assertFalse(Files.exists(slot));
        else org.junit.jupiter.api.Assertions.assertArrayEquals(original, Files.readAllBytes(slot));
        if (Files.isDirectory(slot.getParent())) {
            try (var files = Files.list(slot.getParent())) {
                assertEquals(original == null ? 0 : 1, files.count(), "unexpected quarantine or new slot");
            }
        }
    }

    @Test
    void sonicCdWithoutTitleTravelsInTimeAndAdvancesToTheNextAct() throws Exception {
        CdTestMedia.usaCue();
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, "scd");
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        var services = context();
        services.graphics().initHeadless();
        var engine = new Engine(services);
        var previous = System.setProperty(SavePaths.ROOT_PROPERTY, temporaryDirectory.toString());
        try {
            engine.initializeConfiguredHeadlessSession(new InputHandler(), new NullAudioBackend());
            var loop = engine.getGameLoop();
            assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            awaitCdStage(loop, CdStagePayload.R11A);
            assertEquals(3, GameServices.gameState().getLives());
            warp(loop, true, CdStagePayload.R11B);
            warp(loop, false, CdStagePayload.R11A);
            warp(loop, false, CdStagePayload.R11D);

            // Enter at the results object's final callback and let the loop load act 2.
            CdStageExit.actCleared(GameServices.level().getObjectManager().getObjectServices());
            awaitCdStage(loop, CdStagePayload.R12A);

            var state = GameServices.gameState();
            assertTrue(GameServices.sprites().getMainPlayable().applyPitDeath());
            for (int n = 0; n < 900 && state.getLives() == 3; n++) loop.step();
            assertEquals(2, state.getLives());
            awaitCdStage(loop, CdStagePayload.R12A);
            state.loseLife();
            assertTrue(GameServices.sprites().getMainPlayable().applyPitDeath());
            for (int n = 0; n < 1200 && loop.getCurrentGameMode() != GameMode.TITLE_SCREEN; n++) loop.step();
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        } finally {
            if (previous == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previous);
            engine.closeConfiguredHeadlessSession();
            services.graphics().cleanup();
        }
    }

    private static void warp(GameLoop loop, boolean past, CdStagePayload destination) {
        var time = CdTimeTravel.of(GameServices.module());
        time.touchTimePost(past);
        var player = GameServices.sprites().getMainPlayable();
        // Commit the first warp just past the ramp, then cross back below $900
        // during the 20 ticks before restart. Later trips start clear of it.
        boolean crossRamp = destination == CdStagePayload.R11B;
        short speed = (short) (crossRamp ? -0x600 : 0x600);
        // Sustain speed in open air until the warp takes control.
        for (int n = 0; n < 240 && time.warpTimer() < 210; n++) {
            NativePositionOps.writeXPosResetSubpixel(player, crossRamp ? 0x908 : 0x1200);
            NativePositionOps.writeYPosResetSubpixel(player, 0xB0);
            player.setAir(true);
            player.setYSpeed((short) 0);
            player.setXSpeed(speed);
            player.setGSpeed(speed);
            loop.step();
        }
        assertTrue(time.warpTimer() >= 210);
        awaitCdStage(loop, destination);
    }

    private static void awaitCdStage(GameLoop loop, CdStagePayload destination) {
        for (int n = 0; n < 1500; n++) {
            if (loop.getCurrentGameMode() == GameMode.LEVEL
                    && GameServices.level().getCurrentLevel() instanceof CdLevel level
                    && level.payload() == destination && !level.flags().ctrlLocked
                    && !GameServices.sprites().getMainPlayable().getDead() && !GameServices.fade().isActive()) return;
            loop.step();
        }
        throw new AssertionError("Did not reach playable " + destination + " in " + loop.getCurrentGameMode());
    }

    private static Bk2FrameInput presentConfiguredInput(GameLoop loop, InputHandler input,
            Bk2FrameInput previous, int held, boolean start) {
        var current = new Bk2FrameInput(previous == null ? 0 : previous.frameIndex() + 1,
                held, 0, start, "ordinary configured startup control");
        input.setLogicalOverride(RecordedInputSnapshots.fromBk2(current, previous));
        loop.step();
        Engine.presentOuterAudioFrame(loop, false, false);
        return current;
    }

    private EngineContext context() {
        return new EngineContext(
                config,
                new GraphicsManager(),
                audio,
                mock(RomManager.class),
                mock(PerformanceProfiler.class),
                mock(DebugOverlayManager.class),
                mock(PlaybackDebugManager.class),
                mock(RomDetectionService.class),
                crossGameFeatures);
    }

    private void assertCleanLogicalAudioState() {
        AudioLogicalSnapshot snapshot = audio.captureLogicalSnapshot();
        assertTrue(snapshot.ringLeft());
        assertEquals(0, snapshot.commandEntryCount());
        assertTrue(snapshot.donorGameIds().isEmpty());
        assertTrue(snapshot.donorBindings().isEmpty());
    }

    private static class StartupProbeEngine extends Engine {
        protected int initializeGameCalls;

        protected StartupProbeEngine(EngineContext context) {
            super(context);
        }

        @Override
        public void initializeGame() {
            initializeGameCalls++;
        }
    }

    private static class TrackingBackend extends NullAudioBackend {
        private final InputHandler trackedInput;
        private boolean initialized;
        private int initCalls;
        private int sinkCreations;
        private AudioPresentationSink lastSink;
        private int destroyCalls;
        private boolean logicalOverridePresentDuringDestroy;

        private TrackingBackend() {
            this(null);
        }

        private TrackingBackend(InputHandler trackedInput) {
            this.trackedInput = trackedInput;
        }

        @Override
        public void init() {
            initialized = true;
            initCalls++;
        }

        @Override
        public AudioPresentationSink createPresentationSink(
                java.util.function.Consumer<Throwable> failureHandler,
                java.util.function.Consumer<String> warningHandler) {
            sinkCreations++;
            return lastSink = new NoDeviceAudioSink(outputSampleRate());
        }

        @Override
        public void destroy() {
            destroyCalls++;
            if (trackedInput != null) {
                logicalOverridePresentDuringDestroy =
                        trackedInput.hasLogicalOverride();
            }
        }
    }

    private static final class FailingStartupProbeEngine
            extends StartupProbeEngine {
        private final AudioManager audio;
        private boolean failStartup = true;

        private FailingStartupProbeEngine(EngineContext context) {
            super(context);
            audio = context.audio();
        }

        @Override
        public void initializeGame() {
            super.initializeGame();
            if (failStartup) {
                failStartup = false;
                audio.playSfx(GameSound.RING);
                throw new IllegalStateException("injected startup failure");
            }
        }
    }

    private static final class FailingBackend extends TrackingBackend {
        @Override
        public void init() {
            throw new IllegalStateException("injected initialization failure");
        }
    }
}
