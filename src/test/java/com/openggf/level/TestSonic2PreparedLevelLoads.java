package com.openggf.level;

import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2;
import com.openggf.game.sonic2.Sonic2Level;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.rings.RingSpriteSheet;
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
        assertEquals(expected.getZoneIndex(), actual.getZoneIndex());
        assertEquals(expected.getMap().getWidth(), actual.getMap().getWidth());
        assertEquals(expected.getMap().getHeight(), actual.getMap().getHeight());
        assertEquals(expected.getMap().getLayerCount(), actual.getMap().getLayerCount());
        assertArrayEquals(expected.getMap().getData(), actual.getMap().getData(), "layout");
        assertEquals(expected.getChunkCount(), actual.getChunkCount());
        for (int i = 0; i < expected.getChunkCount(); i++) {
            assertArrayEquals(expected.getChunk(i).saveState(), actual.getChunk(i).saveState(), "chunk " + i);
        }
        assertEquals(expected.getBlockCount(), actual.getBlockCount());
        for (int i = 0; i < expected.getBlockCount(); i++) {
            assertArrayEquals(expected.getBlock(i).saveState(), actual.getBlock(i).saveState(), "block " + i);
        }
        assertEquals(expected.getPatternCount(), actual.getPatternCount());
        assertEquals(((Sonic2Level) expected).getZoneTileArtByteSize(),
                ((Sonic2Level) actual).getZoneTileArtByteSize());
        for (int i = 0; i < expected.getPatternCount(); i++) {
            assertPatternEquals(expected.getPattern(i), actual.getPattern(i), "level pattern " + i);
        }
        assertEquals(expected.getPaletteCount(), actual.getPaletteCount());
        for (int i = 0; i < expected.getPaletteCount(); i++) {
            assertTrue(expected.getPalette(i).dataEquals(actual.getPalette(i)), "palette " + i);
        }
        assertEquals(expected.getSolidTileCount(), actual.getSolidTileCount());
        for (int i = 0; i < expected.getSolidTileCount(); i++) {
            SolidTile reference = expected.getSolidTile(i);
            SolidTile installed = actual.getSolidTile(i);
            assertEquals(reference.getIndex(), installed.getIndex());
            assertEquals(reference.getAngle(), installed.getAngle(), "collision angle " + i);
            assertArrayEquals(reference.heights, installed.heights, "collision heights " + i);
            assertArrayEquals(reference.widths, installed.widths, "collision widths " + i);
        }
        assertEquals(expected.getMinX(), actual.getMinX());
        assertEquals(expected.getMaxX(), actual.getMaxX());
        assertEquals(expected.getMinY(), actual.getMinY());
        assertEquals(expected.getMaxY(), actual.getMaxY());
        assertEquals(expected.getObjects(), actual.getObjects());
        assertEquals(expected.getRings(), actual.getRings());
        assertRingArtEquals(expected.getRingSpriteSheet(), actual.getRingSpriteSheet());
    }

    private static void assertRingArtEquals(RingSpriteSheet expected, RingSpriteSheet actual) {
        assertEquals(expected.getPaletteIndex(), actual.getPaletteIndex());
        assertEquals(expected.getFrameDelay(), actual.getFrameDelay());
        assertEquals(expected.getSparkleFrameDelay(), actual.getSparkleFrameDelay());
        assertEquals(expected.getSpinFrameCount(), actual.getSpinFrameCount());
        assertEquals(expected.getSparkleFrameCount(), actual.getSparkleFrameCount());
        assertEquals(expected.getFrameCount(), actual.getFrameCount());
        for (int i = 0; i < expected.getFrameCount(); i++) {
            assertEquals(expected.getFrame(i), actual.getFrame(i), "ring frame " + i);
        }
        Pattern[] referencePatterns = expected.getPatterns();
        Pattern[] installedPatterns = actual.getPatterns();
        assertEquals(referencePatterns.length, installedPatterns.length);
        for (int i = 0; i < referencePatterns.length; i++) {
            assertPatternEquals(referencePatterns[i], installedPatterns[i], "ring pattern " + i);
        }
    }

    private static void assertPatternEquals(Pattern expected, Pattern actual, String message) {
        assertNotNull(expected, message);
        assertNotNull(actual, message);
        byte[] reference = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        byte[] installed = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        expected.copyInto(reference, 0);
        actual.copyInto(installed, 0);
        assertArrayEquals(reference, installed, message);
    }
}
