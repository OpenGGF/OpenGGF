package com.openggf.game.sonic3k.specialstage;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioTestFixtures;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.camera.Camera;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.animation.AnimatedTileChannelGraph;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.level.Palette;
import com.openggf.level.ParallaxManager;
import com.openggf.level.WaterSystem;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.timer.TimerManager;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TestSonic3kSpecialStageManagerSnapshot {
    private GameStateManager gameState;

    @BeforeEach
    void configureServices() {
        TestEnvironment.resetAll();
        GraphicsManager.getInstance().initHeadless();
        AudioManager.getInstance().resetState();
        AudioManager.getInstance().setBackend(new AudioTestFixtures.RecordingAudioBackend());
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @AfterEach
    void clearServices() {
        TestEnvironment.resetAll();
        AudioManager.getInstance().resetState();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @Test
    void customPlayerPaletteParticipatesInNativeWhiteFadeAndRewind() {
        var owner=new Sonic3kSpecialStagePalette();
        var context=com.openggf.graphics.RenderContext.createSidekickContext(com.openggf.game.GameId.S3K);
        var custom=new com.openggf.level.Palette();
        custom.setColor(1,new com.openggf.level.Palette.Color((byte)30,(byte)80,(byte)120));
        context.setPalette(0,custom);
        owner.bindCharacterContext(context);
        var snapshot=owner.captureRewindSnapshot();
        owner.fadeTowardWhiteOneStep(37);
        assertEquals(67,context.getPalette(0).getColor(1).r & 255);
        assertEquals(80,context.getPalette(0).getColor(1).g & 255);
        owner.restoreRewindSnapshot(snapshot);
        assertEquals(30,context.getPalette(0).getColor(1).r & 255);
        owner.fadeTowardWhiteOneStep(37);
        assertEquals(30,snapshot.characterPalette().getColor(1).r & 255);
    }

    @Test
    void managerSnapshotRestoresScalarsAndSubsystemsWithoutInitializationReload() {
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedManagerWithDistinctScalars(manager);
        manager.getGrid().setCellByIndex(0x44, Sonic3kSpecialStageConstants.CELL_RING);
        manager.getPlayer().initialize(0x8000, 0x2222, 0x3333, false);

        Sonic3kSpecialStageSnapshot snapshot = manager.captureRewindSnapshot();

        mutateManagerScalarsToWrongValues(manager);
        manager.getGrid().setCellByIndex(0x44, Sonic3kSpecialStageConstants.CELL_RED);

        manager.restoreRewindSnapshot(snapshot);

        assertManagerScalarsRestored(manager);
        assertAll(
                () -> assertEquals(Sonic3kSpecialStageConstants.CELL_RING, manager.getGrid().getCellByIndex(0x44)),
                () -> assertEquals(0x2222, manager.getPlayer().getXPos()));
    }

    @Test
    void emeraldExitUsesSixtyWaitsAndRewindsWhileSpinIsStillActive() throws Exception {
        attachRuntime();
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        set(manager, "stagePalettesUploaded", true);
        set(manager, "preBootFadeHoldFrames", 0);
        set(manager, "postBootFadeHoldFrames", 0);
        set(manager, "firstUpdateCall", false);
        manager.getPlayer().initialize(0x8000, 0x2222, 0x3333, false);
        manager.getBanner().initialize();
        Method collect = Sonic3kSpecialStageManager.class.getDeclaredMethod("collectEmerald");
        collect.setAccessible(true);
        collect.invoke(manager);
        for (int i = 0; i < 30; i++) manager.update();
        Sonic3kSpecialStageSnapshot halfway = manager.captureRewindSnapshot();
        assertEquals(30, halfway.exitWaitFramesRemaining());
        for (int i = 0; i < 29; i++) manager.update();
        assertFalse(manager.isFinished());
        manager.update();
        assertTrue(manager.isFinished(), "loc_8588 exits when Demo_timer reaches zero");
        assertTrue(manager.getPlayer().getFadeTimer() > 0,
                "the native exit does not wait for the 0x61 spin timer");
        manager.restoreRewindSnapshot(halfway);
        for (int i = 0; i < 30; i++) manager.update();
        assertTrue(manager.isFinished());
    }

    @Test
    void finalFadeLatchRestoresAcrossBootWithoutOverwritingTheNextSample() {
        attachRuntime();
        var manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        set(manager, "preBootFadeHoldFrames", 1);
        set(manager, "postBootFadeHoldFrames", 22);
        set(manager, "firstUpdateCall", true);
        set(manager, "stagePalettesUploaded", true);
        manager.getPlayer().initialize(0x8000, 0x1000, 0x1000, false);
        manager.getBanner().initialize();
        var beforeFinalFade = manager.captureRewindSnapshot();
        manager.handleInput(0x11, 0x10); // Up + a newly pressed jump
        manager.handlePlayer2Input(0x10, 0x10);
        manager.update();
        assertEquals(0, manager.getFrameCounter(), "the fade itself never runs sprites");
        manager.handleInput(0, 0);
        manager.handlePlayer2Input(0, 0);
        var beforeBoot = manager.captureRewindSnapshot();
        manager.update();
        var boot = manager.captureRewindSnapshot();
        assertTrue(manager.getPlayer().isStarted());
        assertEquals(0x200, manager.getPlayer().getVelocity());
        assertEquals(0x80, manager.getPlayer().getJumping(), "the pre-load pressed edge also survives");
        assertEquals(0x80, boot.tailsJumping(), "P2 reads its final fade sample at the same boundary");
        assertEquals(0, boot.heldButtons(), "the boot latch must not overwrite the following sampled input");
        assertEquals(0, boot.pressedButtons());
        assertEquals(0, boot.p2HeldButtons());
        manager.restoreRewindSnapshot(beforeBoot);
        manager.update();
        assertSameSnapshot(boot, manager.captureRewindSnapshot(), "restore pending latch then boot");
        manager.restoreRewindSnapshot(beforeFinalFade);
        manager.handleInput(0x11, 0x10);
        manager.handlePlayer2Input(0x10, 0x10);
        manager.update();
        manager.handleInput(0, 0);
        manager.handlePlayer2Input(0, 0);
        manager.update();
        assertSameSnapshot(boot, manager.captureRewindSnapshot(), "restore before latch then replay");
        for (int i = 0; i < 22; i++) {
            manager.handleInput(0, 0);
            manager.update();
            assertEquals(boot.player(), manager.captureRewindSnapshot().player(), "all 22 fade holds freeze the player");
        }
        var beforeMain = manager.captureRewindSnapshot();
        manager.handleInput(8, 0); // new Right sample, independent of the latched Up/jump
        manager.update();
        var main = manager.captureRewindSnapshot();
        assertEquals(0x400, manager.getPlayer().getVelocity());
        assertEquals(-4, manager.getPlayer().getTurning());
        manager.restoreRewindSnapshot(beforeMain);
        manager.handleInput(8, 0);
        manager.update();
        assertSameSnapshot(main, manager.captureRewindSnapshot(), "restore post-boot then resume normal input");
    }

    @Test
    void fastEntryWithoutSampledFadeUsesItsFirstInputNormally() {
        attachRuntime();
        var manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        set(manager, "preBootFadeHoldFrames", 22);
        set(manager, "firstUpdateCall", true);
        set(manager, "stagePalettesUploaded", true);
        manager.getPlayer().initialize(0x8000, 0x1000, 0x1000, false);
        manager.getBanner().initialize();
        manager.advanceThroughEntryFade();
        manager.handleInput(1, 0);
        manager.update();
        assertEquals(0x200, manager.getPlayer().getVelocity());
    }

    private static void assertSameSnapshot(Sonic3kSpecialStageSnapshot expected,
                                           Sonic3kSpecialStageSnapshot actual, String label) {
        var diff = com.openggf.game.rewind.RewindSnapshotDiff.diffKey("specialStage", expected, actual);
        assertTrue(diff.isEmpty(), () -> label + ": " + diff);
    }

    @Test
    void managerRestoreRejectsUninitializedLiveOrSnapshotState() {
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        assertThrows(IllegalStateException.class, manager::captureRewindSnapshot);
        assertThrows(IllegalStateException.class,
                () -> manager.restoreRewindSnapshot(Sonic3kSpecialStageSnapshot.uninitializedForTest()));
    }

    @Test
    void managerRestoreRejectsUninitializedSnapshotIntoInitializedManager() {
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);

        assertThrows(IllegalStateException.class,
                () -> manager.restoreRewindSnapshot(Sonic3kSpecialStageSnapshot.uninitializedForTest()));
    }

    @Test
    void managerSnapshotRestoresDurableEmeraldGameState() {
        attachRuntime();
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        manager.getPlayer().initialize(0x8000, 0x2222, 0x3333, false);

        gameState.markEmeraldCollected(0);
        gameState.markSuperEmeraldCollected(1);
        Sonic3kSpecialStageSnapshot snapshot = manager.captureRewindSnapshot();

        gameState.markEmeraldCollected(2);
        gameState.markSuperEmeraldCollected(3);
        manager.restoreRewindSnapshot(snapshot);

        assertTrue(gameState.hasEmerald(0));
        assertFalse(gameState.hasEmerald(2));
        assertTrue(gameState.hasSuperEmerald(1));
        assertFalse(gameState.hasSuperEmerald(3));
        assertEquals(2, gameState.getEmeraldCount(),
                "the durable count includes the restored chaos and super emerald identities");
    }

    @Test
    void managerRestoreSetsAudioSpeedFromMusicSpeedFlag() {
        attachRuntime();
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        manager.getPlayer().initialize(0x8000, 0x2222, 0x3333, false);

        set(manager, "musicSpedUp", false);
        Sonic3kSpecialStageSnapshot normalSpeed = manager.captureRewindSnapshot();
        manager.restoreRewindSnapshot(normalSpeed);
        assertTrue(hasSpeedMultiplier(1));
        assertOnlyAudioSpeedRestoreCalls();

        AudioManager.getInstance().commandTimeline().clear();
        set(manager.getPlayer(), "rate", 0x1800);
        set(manager, "musicSpedUp", true);
        Sonic3kSpecialStageSnapshot spedUp = manager.captureRewindSnapshot();
        set(manager.getPlayer(), "rate", 0x1000);
        set(manager, "musicSpedUp", false);
        manager.restoreRewindSnapshot(spedUp);

        assertTrue(hasSpeedMultiplier(24));
        assertOnlyAudioSpeedRestoreCalls();
    }

    @ParameterizedTest
    @CsvSource({"50,3", "100,4", "200,5"})
    void specialStageRingAwardRoundTripsWithStageProgress(int threshold, int lives) throws Exception {
        attachRuntime();
        var manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        set(manager, "stagePalettesUploaded", true);
        set(manager, "firstUpdateCall", false);
        manager.getBanner().initialize();

        for (int earlier : new int[]{50, 100}) {
            if (earlier >= threshold) break;
            set(manager, "ringsCollected", earlier - 1);
            touchRingOnNextUpdate(manager, earlier);
            manager.update();
            assertEquals(earlier, manager.getRingsCollected());
        }
        set(manager, "ringsCollected", threshold - 1);
        touchRingOnNextUpdate(manager, threshold);
        var before = manager.captureRewindSnapshot();
        manager.update();
        var after = manager.captureRewindSnapshot();
        assertEquals(threshold, after.hud().displayedRingCount());
        assertEquals(lives, gameState.getLives());
        assertEquals(1, gameState.getContinues());

        manager.restoreRewindSnapshot(before);
        assertEquals(lives - (threshold == 50 ? 0 : 1), gameState.getLives());
        assertEquals(threshold == 50 ? 0 : 1, gameState.getContinues());
        manager.update();
        assertEquals(lives, gameState.getLives());
        assertEquals(1, gameState.getContinues());

        manager.restoreRewindSnapshot(after);
        touchRingOnNextUpdate(manager, threshold + 1);
        manager.update();
        assertEquals(threshold + 1, manager.getRingsCollected());
        assertEquals(lives, gameState.getLives());
        assertEquals(1, gameState.getContinues());
    }

    private static void touchRingOnNextUpdate(Sonic3kSpecialStageManager manager, int column) {
        int x = (column & 31) << 8;
        int y = 0x1000;
        manager.getPlayer().initialize(0, x, y, false);
        manager.getGrid().setCellByIndex(Sonic3kSpecialStageGrid.positionToIndex(x, y),
                Sonic3kSpecialStageConstants.CELL_RING);
        manager.handleInput(1, 0);
    }

    @Test
    void specialStageRingCollectionAppliesTheZ80SpeakerAlternation() throws Exception {
        AudioManager audio = AudioManager.getInstance();
        audio.setSoundMap(new Sonic3kAudioProfile().getSoundMap());
        audio.resetRingSound();
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        set(manager, "ringsLeft", 3);
        set(manager, "ringsCollected", 0);

        Method collectRing = Sonic3kSpecialStageManager.class
                .getDeclaredMethod("collectRing", int.class);
        collectRing.setAccessible(true);
        collectRing.invoke(manager, 0x44);
        collectRing.invoke(manager, 0x45);

        var ringNames = audio.commandTimeline().entries().stream()
                .map(entry -> entry.command())
                .filter(AudioCommand.PlaySfx.class::isInstance)
                .map(AudioCommand.PlaySfx.class::cast)
                .map(AudioCommand.PlaySfx::sfxName)
                .toList();
        assertEquals(java.util.List.of("RING_LEFT", "RING_RIGHT"), ringNames,
                "zPlaySound_CheckRing toggles the table index before each ring SFX load");
    }

    @Test
    void managerRestoreRecachesRestoredPaletteAndDoesNotReplayAudio() {
        GraphicsManager graphics = mock(GraphicsManager.class);
        configureEngineServices(graphics);
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        seedInitializedManager(manager);
        manager.getPlayer().initialize(0x8000, 0x2222, 0x3333, false);
        Sonic3kSpecialStagePalette palette = seededPalette(16);
        set(manager, "palette", palette);

        Sonic3kSpecialStageSnapshot snapshot = manager.captureRewindSnapshot();

        palette.getPalette(0).getColor(0).r = (byte) 99;
        AudioManager.getInstance().commandTimeline().clear();
        manager.restoreRewindSnapshot(snapshot);

        verify(graphics).cachePaletteTexture(any(Palette.class), eq(0));
        verify(graphics).cachePaletteTexture(any(Palette.class), eq(1));
        verify(graphics).cachePaletteTexture(any(Palette.class), eq(2));
        verify(graphics).cachePaletteTexture(any(Palette.class), eq(3));
        assertEquals(16, palette.getPalette(0).getColor(0).r & 0xFF);
        assertTrue(hasSpeedMultiplier(1));
        assertOnlyAudioSpeedRestoreCalls();
    }

    private void attachRuntime() {
        GameplayModeContext context = SessionManager.openGameplaySession(new Sonic3kGameModule());
        gameState = new GameStateManager();
        context.attachGameplayManagers(
                new Camera(),
                new TimerManager(),
                gameState,
                new FadeManager(),
                new GameRng(GameRng.Flavour.S3K),
                new DefaultSolidExecutionRegistry());
        context.attachSharedRegistries(
                new ZoneRuntimeRegistry(),
                new PaletteOwnershipRegistry(),
                new AnimatedTileChannelGraph(),
                new SpecialRenderEffectRegistry(),
                new AdvancedRenderModeController(),
                new ZoneLayoutMutationPipeline());
        WaterSystem water = new WaterSystem();
        ParallaxManager parallax = new ParallaxManager();
        TerrainCollisionManager terrain = new TerrainCollisionManager();
        CollisionSystem collision = new CollisionSystem(terrain);
        SpriteManager sprites = new SpriteManager();
        LevelManager level = mock(LevelManager.class);
        context.attachLevelManagers(water, parallax, terrain, collision, sprites, level);
    }

    private static void configureEngineServices(GraphicsManager graphics) {
        EngineContext base = EngineContext.fromLegacySingletonsForBootstrap();
        EngineServices.configure(new EngineContext(
                base.configuration(),
                graphics,
                base.audio(),
                base.roms(),
                base.profiler(),
                base.debugOverlay(),
                base.playbackDebug(),
                base.romDetection(),
                base.crossGameFeatures()));
    }

    private static void seedInitializedManager(Sonic3kSpecialStageManager manager) {
        set(manager, "initialized", true);
        set(manager, "finished", false);
        set(manager, "currentStage", 2);
        set(manager, "emeraldCollected", false);
        set(manager, "superEmeraldMode", false);
        set(manager, "tailsEnabled", true);
        set(manager, "playerCharacter", com.openggf.game.PlayerCharacter.SONIC_AND_TAILS);
    }

    private static void seedManagerWithDistinctScalars(Sonic3kSpecialStageManager manager) {
        set(manager, "currentStage", 5);
        set(manager, "initialized", true);
        set(manager, "finished", true);
        set(manager, "emeraldCollected", true);
        set(manager, "superEmeraldMode", true);
        set(manager, "ringsCollected", 17);
        set(manager, "spheresLeft", 88);
        set(manager, "ringsLeft", 5);
        set(manager, "frameCounter", 1234);
        set(manager, "heldButtons", 0x0F);
        set(manager, "pressedButtons", 0x70);
        set(manager, "p2HeldButtons", 0x10);
        set(manager, "clearRoutine", 3);
        set(manager, "clearTimer", 9);
        set(manager, "emeraldTimer", 7);
        set(manager, "emeraldInteractIndex", 0x155);
        set(manager, "exitSpinStarted", true);
        set(manager, "exitWaitFramesRemaining", 17);
        set(manager, "palFadeDelay", 1);
        set(manager, "musicSpedUp", true);
        set(manager, "ringAnimTimer", 2);
        set(manager, "ringAnimFrame", 1);
        set(manager, "bannerPhase", 4);
        set(manager, "bannerTimer", 31);
        set(manager, "bannerOffset", -12);
        set(manager, "tailsAnimTimer", 0x1200);
        set(manager, "tailsMappingFrame", 4);
        set(manager, "tailsTailsAnimTimer", 0x3400);
        set(manager, "tailsTailsMappingFrame", 6);
        set(manager, "tailsJumping", 0x80);
        set(manager, "tailsJumpHeight", -0x10000L);
        set(manager, "tailsJumpVelocity", -0x2000L);
        set(manager, "tailsEnabled", false);
        set(manager, "playerCharacter", PlayerCharacter.KNUCKLES);
        set(manager, "spriteDebugMode", true);
        set(manager, "useSkLayouts", true);
    }

    private static void mutateManagerScalarsToWrongValues(Sonic3kSpecialStageManager manager) {
        set(manager, "currentStage", 1);
        set(manager, "initialized", false);
        set(manager, "finished", false);
        set(manager, "emeraldCollected", false);
        set(manager, "superEmeraldMode", false);
        set(manager, "ringsCollected", 0);
        set(manager, "spheresLeft", 0);
        set(manager, "ringsLeft", 0);
        set(manager, "frameCounter", 0);
        set(manager, "heldButtons", 0x22);
        set(manager, "pressedButtons", 0x11);
        set(manager, "p2HeldButtons", 0x44);
        set(manager, "clearRoutine", 1);
        set(manager, "clearTimer", 77);
        set(manager, "emeraldTimer", 66);
        set(manager, "emeraldInteractIndex", 0x011);
        set(manager, "exitSpinStarted", false);
        set(manager, "exitWaitFramesRemaining", 0);
        set(manager, "palFadeDelay", 8);
        set(manager, "musicSpedUp", false);
        set(manager, "ringAnimTimer", 6);
        set(manager, "ringAnimFrame", 2);
        set(manager, "bannerPhase", 1);
        set(manager, "bannerTimer", 2);
        set(manager, "bannerOffset", 3);
        set(manager, "tailsAnimTimer", 0x2100);
        set(manager, "tailsMappingFrame", 9);
        set(manager, "tailsTailsAnimTimer", 0x4300);
        set(manager, "tailsTailsMappingFrame", 10);
        set(manager, "tailsJumping", 0);
        set(manager, "tailsJumpHeight", 0L);
        set(manager, "tailsJumpVelocity", 0L);
        set(manager, "tailsEnabled", true);
        set(manager, "playerCharacter", PlayerCharacter.SONIC_AND_TAILS);
        set(manager, "spriteDebugMode", false);
        set(manager, "useSkLayouts", false);
        assertEquals(false, get(manager, "initialized"));
        set(manager, "initialized", true);
    }

    private static void assertManagerScalarsRestored(Sonic3kSpecialStageManager manager) {
        assertAll(
                () -> assertEquals(5, manager.getCurrentStage()),
                () -> assertEquals(true, get(manager, "initialized")),
                () -> assertEquals(true, manager.isFinished()),
                () -> assertEquals(true, manager.hasEmeraldCollected()),
                () -> assertEquals(true, get(manager, "superEmeraldMode")),
                () -> assertEquals(17, manager.getRingsCollected()),
                () -> assertEquals(88, manager.getSpheresLeft()),
                () -> assertEquals(5, manager.getRingsLeft()),
                () -> assertEquals(1234, manager.getFrameCounter()),
                () -> assertEquals(0x0F, get(manager, "heldButtons")),
                () -> assertEquals(0x70, get(manager, "pressedButtons")),
                () -> assertEquals(0x10, get(manager, "p2HeldButtons")),
                () -> assertEquals(3, manager.getClearRoutine()),
                () -> assertEquals(9, manager.getClearTimer()),
                () -> assertEquals(7, get(manager, "emeraldTimer")),
                () -> assertEquals(0x155, get(manager, "emeraldInteractIndex")),
                () -> assertEquals(true, get(manager, "exitSpinStarted")),
                () -> assertEquals(17, get(manager, "exitWaitFramesRemaining")),
                () -> assertEquals(1, get(manager, "palFadeDelay")),
                () -> assertEquals(true, get(manager, "musicSpedUp")),
                () -> assertEquals(2, get(manager, "ringAnimTimer")),
                () -> assertEquals(1, manager.getRingAnimFrame()),
                () -> assertEquals(4, manager.getBannerPhase()),
                () -> assertEquals(31, get(manager, "bannerTimer")),
                () -> assertEquals(-12, manager.getBannerOffset()),
                () -> assertEquals(0x1200, get(manager, "tailsAnimTimer")),
                () -> assertEquals(4, manager.getTailsMappingFrame()),
                () -> assertEquals(0x3400, get(manager, "tailsTailsAnimTimer")),
                () -> assertEquals(6, manager.getTailsTailsMappingFrame()),
                () -> assertEquals(0x80, get(manager, "tailsJumping")),
                () -> assertEquals(-0x10000L, manager.getTailsJumpHeight()),
                () -> assertEquals(-0x2000L, get(manager, "tailsJumpVelocity")),
                () -> assertEquals(false, manager.isTailsEnabled()),
                () -> assertEquals(PlayerCharacter.KNUCKLES, manager.getPlayerCharacter()),
                () -> assertEquals(true, manager.isSpriteDebugMode()),
                () -> assertEquals(true, get(manager, "useSkLayouts")));
    }

    private static Sonic3kSpecialStagePalette seededPalette(int baseColor) {
        Sonic3kSpecialStagePalette palette = new Sonic3kSpecialStagePalette();
        for (int line = 0; line < 4; line++) {
            Palette linePalette = new Palette();
            linePalette.getColor(0).r = (byte) (baseColor + line);
            palette.getPalettes()[line] = linePalette;
        }
        return palette;
    }

    private void assertOnlyAudioSpeedRestoreCalls() {
        var commands = AudioManager.getInstance().commandTimeline().entries().stream()
                .map(entry -> entry.command()).toList();
        assertFalse(commands.isEmpty());
        assertTrue(commands.stream().allMatch(AudioCommand.SetSpeedMultiplier.class::isInstance),
                () -> "Unexpected audio replay/fade commands: " + commands);
    }

    private boolean hasSpeedMultiplier(int multiplier) {
        return AudioManager.getInstance().commandTimeline().entries().stream()
                .map(entry -> entry.command())
                .anyMatch(command -> command.equals(new AudioCommand.SetSpeedMultiplier(multiplier)));
    }

    private static Object get(Object target, String field) {
        try {
            Field f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void set(Object target, String field, Object value) {
        try {
            Field f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
