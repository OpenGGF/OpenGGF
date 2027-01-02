package com.openggf.level;

import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.timing.VIntRunCounter;
import com.openggf.game.sonic2.scroll.Sonic2ScrollHandlerProvider;
import com.openggf.game.sonic2.Sonic2;
import com.openggf.game.sonic2.Sonic2Level;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2PreparedLevelLoads {
    private enum BossAct {
        EHZ2(LevelData.EMERALD_HILL_2), CPZ2(LevelData.CHEMICAL_PLANT_2),
        ARZ2(LevelData.AQUATIC_RUIN_2), CNZ2(LevelData.CASINO_NIGHT_2),
        HTZ2(LevelData.HILL_TOP_2), MCZ2(LevelData.MYSTIC_CAVE_2),
        OOZ2(LevelData.OIL_OCEAN_2), MTZ3(LevelData.METROPOLIS_3);

        final int levelIndex;

        BossAct(LevelData level) {
            levelIndex = level.levelIndex();
        }
    }

    @BeforeEach
    void boot() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
    }

    @Test
    void deathUsesAReadyDecodeAndDoesNotWaitForALateOne() throws Exception {
        var manager = GameServices.level();
        int installs = manager.preparedLevelInstallCount();
        var before = manager.getCurrentLevel();
        assertTrue(LevelReloadPreparationAccess.prepareCurrentLevelReload(manager));
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertSame(before, manager.getCurrentLevel());
        manager.restartCurrentLevelAfterDeath();
        var ready = manager.getCurrentLevel();
        assertNotSame(before, ready);
        assertEquals(installs + 1, manager.preparedLevelInstallCount());

        Level fallback;
        try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
            assertTrue(LevelReloadPreparationAccess.prepareCurrentLevelReload(manager));
            manager.restartCurrentLevelAfterDeath();
            fallback = manager.getCurrentLevel();
            assertNotSame(ready, fallback);
            assertEquals(installs + 1, manager.preparedLevelInstallCount());
        }
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertSame(fallback, manager.getCurrentLevel());
        assertNull(manager.preparedLoads.preparer.pendingPurpose());
        PreparedLevelAssertions.assertLevelDataEquals(ready, fallback);
    }

    @ParameterizedTest
    @EnumSource(value = BossAct.class, names = {"CNZ2", "OOZ2"})
    void runwayAndLiveActUseTheSameRipplePhase(BossAct act) throws Exception {
        var game = (Sonic2) GameServices.level().getGame();
        var preview = game.prepareHostedEncounter(act.levelIndex, true).call().runwayBackground();
        int zone = act.ordinal();
        var live = new Sonic2ScrollHandlerProvider();
        live.load(GameServices.rom().getRom());
        live.initForZone(zone, 1, 0, 0);
        preview.scroll().initForZone(zone, 1, 0, 0);
        // Arrive at an eighth interrupt while the level clock is still on frame 3.
        int[] expected = new int[224];
        int[] projected = new int[224];
        try (var timing = mockStatic(EngineTiming.class)) {
            timing.when(EngineTiming::vIntRunCounter).thenReturn(new VIntRunCounter(8));
            live.getHandler(zone).update(expected, 0, 0, 3, 1);
        }
        int arrival = switch (preview.clock()) {
            case VINT -> 8;
            case LEVEL_FRAME -> 3;
        };
        preview.scroll().getHandler(zone).update(projected, 0, 0, arrival, 1);
        assertArrayEquals(expected, projected);
    }

    @ParameterizedTest
    @EnumSource(BossAct.class)
    void preparedInstallEqualsSynchronousLoad(BossAct act) throws Exception {
        Sonic2 game = (Sonic2) GameServices.level().getGame();
        var task = game.prepareHostedEncounter(act.levelIndex, true);
        try (var worker = Executors.newSingleThreadExecutor()) {
            PreparedLevelBuild build = worker.submit(() -> {
                try (var services = mockStatic(GameServices.class)) {
                    PreparedLevelBuild result = task.call();
                    services.verifyNoInteractions();
                    return result;
                }
            }).get(10, TimeUnit.SECONDS);
            assertEquals(act.levelIndex, build.levelIndex());
            var background = assertDoesNotThrow(() -> java.util.Objects.requireNonNull(build.runwayBackground()));
            assertTrue(background.plane().argb().length > 0, "resolved background patterns");
            int zone = act.ordinal();
            int actIndex = act == BossAct.MTZ3 ? 2 : 1;
            assertDoesNotThrow(() -> background.sample(zone, actIndex,
                    build.level().getMaxX() - 320, build.level().getMaxY() - 224, 0, 320, 224));
            assertTrue(game.transitionInputsStillMatch(build, DeferredLevelResourceTracker.none()));
            Level prepared = game.installPreparedLevel(build);
            assertSame(build.level(), prepared);
            Level synchronous = game.loadLevel(act.levelIndex);
            assertLevelDataEquals(synchronous, prepared);

            // Compare the live install and synchronous entry after their native
            // first-frame priming, then compare those pixels to the worker copy.
            game.loadAnimatedPatternManager(prepared, prepared.getZoneIndex());
            game.loadAnimatedPatternManager(synchronous, synchronous.getZoneIndex());
            assertLevelDataEquals(synchronous, prepared);
            int backdrop = act == BossAct.MCZ2 ? 0xff000000 : PlaneRasterizer.argb(synchronous.getBackdropColor());
            var plane = background.plane();
            assertArrayEquals(PlaneRasterizer.rasterize(synchronous, (layer, index, x) -> synchronous.getPattern(index),
                    PlaneRasterizer.BACKGROUND, 0, 0, plane.width(), plane.height(), backdrop), plane.argb());
        }
    }

    @ParameterizedTest
    @EnumSource(value = LevelData.class, names = {"WING_FORTRESS", "DEATH_EGG"})
    void finaleBuildMatchesNativeActIncludingArtAndCollision(LevelData act) throws Exception {
        var manager = GameServices.level();
        var game = (Sonic2) manager.getGame();
        var source = manager.getCurrentLevel();
        int index = act.levelIndex();
        var build = LevelLoadPreparer.submit(game.prepareLevelBuildTask(index, null)).get(10, TimeUnit.SECONDS);
        assertSame(source, manager.getCurrentLevel());
        assertEquals(index, build.levelIndex());
        var installed = game.installPreparedLevel(build);
        assertLevelDataEquals(game.loadLevel(index), installed);
    }

    @Test
    void executeActTransitionPreservesGlobalVintClockAndShake() throws Exception {
        LevelManager manager = GameServices.level();
        manager.getObjectManager().initVblaCounter(0x4567);
        GameServices.gameState().setScreenShakeActive(true);

        manager.executeActTransition(SeamlessLevelTransitionRequest
                .builder(SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .targetZoneAct(0, 1)
                .preserveMusic(true)
                .build());

        assertEquals(0x4567, manager.getObjectManager().getVblaCounter(),
                "Load_Level rebuilds object RAM but must not reset global V_int_run_count");
        assertTrue(GameServices.gameState().isScreenShakeActive(), "in-place Load_Level skips LevelSizeLoad");
    }

    @Test
    void mismatchedTargetLoadsSynchronously() throws Exception {
        LevelManager manager = GameServices.level();
        Sonic2 game = (Sonic2) manager.getGame();
        Level expected = game.loadLevel(BossAct.CPZ2.levelIndex);
        int preparedInstalls = manager.preparedLevelInstallCount();
        assertTrue(manager.prepareActTransitionLevelLoad(0, 1, null));
        try {
            Level installed = manager.loadActTransitionLevelData(
                    BossAct.CPZ2.levelIndex, DeferredLevelResourceTracker.none(), null);
            assertEquals(preparedInstalls, manager.preparedLevelInstallCount());
            assertSame(installed, manager.getCurrentLevel());
            assertLevelDataEquals(expected, installed);
        } finally {
            manager.discardPreparedLevelLoad();
        }
    }

    @Test
    void installUsesLivePaletteAndPublishesGraphics() throws Exception {
        Sonic2 game = (Sonic2) GameServices.level().getGame();
        PreparedLevelBuild build = game.prepareLevelBuildTask(BossAct.CPZ2.levelIndex, null).call();
        Palette donated = new Palette();
        donated.setColor(0, new Palette.Color((byte) 10, (byte) 20, (byte) 30));
        var donor = mock(CrossGameFeatureProvider.class);
        when(donor.loadHostCompatiblePalette(anyString())).thenReturn(donated);
        var graphics = mock(GraphicsManager.class);
        when(graphics.isGlInitialized()).thenReturn(true);

        try (var services = mockStatic(GameServices.class, CALLS_REAL_METHODS);
             var features = mockStatic(CrossGameFeatureProvider.class)) {
            services.when(GameServices::crossGameFeatures).thenReturn(donor);
            services.when(GameServices::graphics).thenReturn(graphics);
            features.when(CrossGameFeatureProvider::isActive).thenReturn(true);
            Level installed = game.installPreparedLevel(build);
            assertSame(donated, installed.getPalette(0));
            verify(graphics).cachePaletteTexture(donated, 0);
            verify(graphics).beginPatternAtlasBatch();
            verify(graphics).cachePatternTexture(installed.getPattern(0), 0);
            verify(graphics).endPatternAtlasBatch();
        }
    }

    @Test
    @Tag("performance-measurement")
    void reportsFrameThreadLoadTimes() throws Exception {
        Sonic2 game = (Sonic2) GameServices.level().getGame();
        try (var worker = Executors.newSingleThreadExecutor()) {
            for (BossAct act : BossAct.values()) {
                long[] synchronous = new long[5];
                long[] install = new long[5];
                for (int sample = -2; sample < synchronous.length; sample++) {
                    PreparedLevelBuild build = worker.submit(game.prepareLevelBuildTask(act.levelIndex, null))
                            .get(10, TimeUnit.SECONDS);
                    long start = System.nanoTime();
                    game.installPreparedLevel(build);
                    long installNanos = System.nanoTime() - start;
                    start = System.nanoTime();
                    game.loadLevel(act.levelIndex);
                    long synchronousNanos = System.nanoTime() - start;
                    if (sample >= 0) {
                        install[sample] = installNanos;
                        synchronous[sample] = synchronousNanos;
                    }
                }
                Arrays.sort(install);
                Arrays.sort(synchronous);
                System.out.printf(Locale.ROOT, "%s median frame-thread ms, prepared %.3f, synchronous %.3f%n",
                        act, install[2] / 1e6, synchronous[2] / 1e6);
            }
        }
    }

    private static void assertLevelDataEquals(Level expected, Level actual) {
        PreparedLevelAssertions.assertLevelDataEquals(expected, actual);
        assertEquals(((Sonic2Level) expected).getZoneTileArtByteSize(),
                ((Sonic2Level) actual).getZoneTileArtByteSize());
    }
}
