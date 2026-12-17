package com.openggf.game;

import com.openggf.camera.Camera;
import com.openggf.game.animation.AnimatedTileChannelGraph;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.snapshot.GameStateSnapshot;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.objects.Sonic1SignpostObjectInstance;
import com.openggf.game.sonic3k.S3kEmeraldProgression;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.LevelManager;
import com.openggf.level.Map;
import com.openggf.level.Palette;
import com.openggf.level.ParallaxManager;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.rewind.LevelRewindSnapshotAdapter;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.timer.TimerManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestGameStateRewindSnapshot {
    private GameStateManager gameState;

    @BeforeEach
    void setUp() {
        TestEnvironment.resetEngineOnly();
        gameState = new GameStateManager();
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @Test
    void testGameStateSnapshotRoundTrip() {
        // Configure and set up initial state
        gameState.configureSpecialStageProgress(7, 7);
        gameState.addScore(5000);
        gameState.addLife();
        gameState.addContinue();
        gameState.markEmeraldCollected(0);
        gameState.markEmeraldCollected(3);
        gameState.markSuperEmeraldCollected(1);
        gameState.setEmeraldsConverted(true);
        gameState.setCurrentBossId(42);
        gameState.setScreenShakeActive(true);
        gameState.setBackgroundCollisionFlag(true);
        gameState.setBigRingCollected(true);
        gameState.setWfzFireToggle(true);
        gameState.setItemBonus(10);
        gameState.setReverseGravityActive(true);
        gameState.markSpecialRingCollected(5);
        gameState.setEndOfLevelActive(true);
        gameState.setEndOfLevelFlag(true);

        // Capture snapshot
        GameStateSnapshot snapshot = gameState.capture();

        // Mutate state
        gameState.addScore(1000);
        gameState.loseLife();
        gameState.setCurrentBossId(0);
        gameState.setScreenShakeActive(false);
        gameState.setWfzFireToggle(false);
        gameState.setEmeraldsConverted(false);

        // Restore from snapshot
        gameState.restore(snapshot);

        // Verify all fields match captured state
        assertEquals(5000, gameState.getScore());
        assertEquals(4, gameState.getLives()); // 3 initial + 1 added
        assertEquals(1, gameState.getContinues());
        assertTrue(gameState.hasEmerald(0));
        assertTrue(gameState.hasEmerald(3));
        // ROM state 3 (Super Emerald) remains a nonzero collected emerald state.
        assertTrue(gameState.hasEmerald(1));
        assertTrue(gameState.hasSuperEmerald(1));
        assertTrue(gameState.isEmeraldsConverted());
        assertEquals(3, gameState.getEmeraldCount());
        assertEquals(42, gameState.getCurrentBossId());
        assertTrue(gameState.isScreenShakeActive());
        assertTrue(gameState.isBackgroundCollisionFlag());
        assertTrue(gameState.isBigRingCollected());
        assertTrue(gameState.isWfzFireToggle());
        assertEquals(10, gameState.getItemBonus());
        assertTrue(gameState.isReverseGravityActive());
        assertTrue(gameState.isSpecialRingCollected(5));
        assertTrue(gameState.isEndOfLevelActive());
        assertTrue(gameState.isEndOfLevelFlag());
    }

    @Test
    void testGameStateSnapshotKey() {
        assertEquals("gamestate", gameState.key());
    }

    @Test
    void testEmeraldArraysImmutable() {
        gameState.configureSpecialStageProgress(7, 7);
        gameState.markEmeraldCollected(2);
        GameStateSnapshot snapshot = gameState.capture();

        // Mutate captured arrays (should not affect state)
        boolean[] capturedEmeralds = snapshot.gotEmeralds();
        capturedEmeralds[2] = false;

        // Verify state is unchanged
        assertTrue(gameState.hasEmerald(2));
    }

    @Test
    void emeraldConversionRoundTripsWithoutAnySuperEmeralds() {
        gameState.setEmeraldsConverted(true);

        GameStateSnapshot snapshot = gameState.capture();
        gameState.setEmeraldsConverted(false);
        gameState.restore(snapshot);

        assertTrue(gameState.isEmeraldsConverted());
        assertTrue(gameState.getCollectedSuperEmeraldIndices().isEmpty());
    }

    @Test
    void mixedEmeraldStatesRoundTripDuringSanctuaryConversion() {
        S3kEmeraldProgression.restore(
                gameState, java.util.List.of(0, 2, 1, 3, 0, 1, 2), true);

        GameStateSnapshot snapshot = gameState.capture();
        S3kEmeraldProgression.restore(
                gameState, java.util.List.of(0, 0, 0, 0, 0, 0, 0), false);
        gameState.restore(snapshot);

        assertEquals(java.util.List.of(0, 2, 1, 3, 0, 1, 2),
                S3kEmeraldProgression.from(gameState).states());
        assertTrue(gameState.isEmeraldsConverted());
    }

    @Test
    void signpostActCompletionSignalAndNeighbouringStateRestoreAcrossRewind() {
        GameplayModeContext ctx = SessionManager.openGameplaySession(new Sonic1GameModule());

        Camera camera = new Camera();
        camera.setMinX((short) 0);
        camera.setMaxX((short) 0x2500);
        camera.setX((short) 0x2460);
        camera.setY((short) 700);

        LevelGamestate levelGamestate = new LevelGamestate();
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getCurrentLevel()).thenReturn(new MinimalLevel());
        when(levelManager.getLevelGamestate()).thenReturn(levelGamestate);

        ctx.attachGameplayManagers(
                camera,
                new TimerManager(),
                gameState,
                new FadeManager(),
                new GameRng(GameRng.Flavour.S1_S2),
                new DefaultSolidExecutionRegistry());

        SpriteManager sprites = new SpriteManager();
        Sonic player = new Sonic("sonic", (short) 9500, (short) 800);
        player.setCentreX((short) 9500);
        player.setCentreY((short) 800);
        player.setAir(false);
        sprites.addSprite(player);
        camera.setFocusedSprite(player);

        ObjectSpawn signpostSpawn = new ObjectSpawn(9572, 800, 0x0D, 0, 0, false, 800);
        ObjectManager[] objectManagerRef = new ObjectManager[1];
        StubObjectServices services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return objectManagerRef[0]; }
            @Override public LevelState levelGamestate() { return levelGamestate; }
            @Override public Camera camera() { return camera; }
            @Override public GameStateManager gameState() { return gameState; }
            @Override public SpriteManager spriteManager() { return sprites; }
            @Override public int currentAct() { return 0; }
        };
        ObjectRegistry registryFactory = new ObjectRegistry() {
            @Override
            public com.openggf.level.objects.ObjectInstance create(ObjectSpawn spawn) {
                return new Sonic1SignpostObjectInstance(spawn);
            }

            @Override
            public void reportCoverage(List<ObjectSpawn> spawns) {
            }

            @Override
            public String getPrimaryName(int objectId) {
                return "Signpost";
            }
        };
        ObjectManager objects = new ObjectManager(
                List.of(signpostSpawn), registryFactory, 0, null, null, null, camera, services);
        objectManagerRef[0] = objects;
        when(levelManager.getObjectManager()).thenReturn(objects);
        TerrainCollisionManager terrain = new TerrainCollisionManager();
        ctx.attachLevelManagers(
                new WaterSystem(),
                new ParallaxManager(),
                terrain,
                new CollisionSystem(terrain),
                sprites,
                levelManager);
        ctx.attachSharedRegistries(
                new ZoneRuntimeRegistry(),
                new PaletteOwnershipRegistry(),
                new AnimatedTileChannelGraph(),
                new SpecialRenderEffectRegistry(),
                new AdvancedRenderModeController(),
                new ZoneLayoutMutationPipeline());
        objects.reset(camera.getX());
        assertEquals(1, objects.getActiveObjects().size(), "Signpost should spawn in active camera window");

        RewindRegistry registry = ctx.getRewindRegistry();
        registry.register(LevelRewindSnapshotAdapter.create(levelManager));
        registry.register(objects.rewindSnapshottable());

        // Pre-signpost baseline: act not complete, timer running, camera unlocked, controls free.
        objects.update(camera.getX(), player, List.of(), 1, false);
        assertFalse(gameState.isActCompletionSignalActive());
        assertFalse(levelGamestate.isTimerPaused());
        assertEquals((short) 0, camera.getMinX());
        assertFalse(player.isControlLocked());
        assertFalse(player.isForceInputRight());

        CompositeSnapshot beforeSignpost = registry.capture();

        // Cross the signpost: signal raises, timer pauses, left camera locks to maxX.
        player.setCentreX((short) 9580);
        objects.update(camera.getX(), player, List.of(), 2, false);
        assertTrue(gameState.isActCompletionSignalActive(), "Crossing signpost must raise actCompletionSignalActive");
        assertTrue(levelGamestate.isTimerPaused(), "Crossing signpost must pause the level timer");
        assertEquals((short) 0x2500, camera.getMinX(), "Crossing signpost must lock camera minX to maxX");

        CompositeSnapshot afterSignpost = registry.capture();

        // Advance through the signpost spin cycles into walk-off so player controls lock.
        for (int frame = 3; frame <= 200 && !player.isControlLocked(); frame++) {
            objects.update(camera.getX(), player, List.of(), frame, false);
        }
        assertTrue(player.isControlLocked(), "Walk-off must lock player controls");
        assertTrue(player.isForceInputRight(), "Walk-off must force right input");

        // Restore the pre-signpost snapshot: act completion and every neighbouring act-end latch revert.
        registry.restore(beforeSignpost);
        assertFalse(gameState.isActCompletionSignalActive(),
                "Restoring a pre-signpost snapshot must clear actCompletionSignalActive");
        assertFalse(levelGamestate.isTimerPaused(),
                "Restoring a pre-signpost snapshot must resume the level timer");
        assertEquals((short) 0, camera.getMinX(),
                "Restoring a pre-signpost snapshot must unlock camera minX");
        assertFalse(player.isControlLocked(),
                "Restoring a pre-signpost snapshot must clear player control lock");
        assertFalse(player.isForceInputRight(),
                "Restoring a pre-signpost snapshot must clear forced right input");

        // Stepping before the signpost must keep act-completion off; crossing again must re-trigger it.
        objects.update(camera.getX(), player, List.of(), 2, false);
        assertFalse(gameState.isActCompletionSignalActive());
        assertFalse(levelGamestate.isTimerPaused());
        assertEquals((short) 0, camera.getMinX());

        player.setCentreX((short) 9580);
        objects.update(camera.getX(), player, List.of(), 3, false);
        assertTrue(gameState.isActCompletionSignalActive());
        assertTrue(levelGamestate.isTimerPaused());
        assertEquals((short) 0x2500, camera.getMinX());

        // Restoring the post-signpost snapshot from an uncompleted state must restore the signal back to true.
        registry.restore(beforeSignpost);
        assertFalse(gameState.isActCompletionSignalActive());
        registry.restore(afterSignpost);
        assertTrue(gameState.isActCompletionSignalActive(),
                "Restoring a post-signpost snapshot must restore actCompletionSignalActive to true");
        assertTrue(levelGamestate.isTimerPaused());
        assertEquals((short) 0x2500, camera.getMinX());
    }

    @Test
    void missingActCompletionSignalSnapshotEntryResetsToFalse() {
        GameplayModeContext ctx = SessionManager.openGameplaySession(new Sonic1GameModule());
        ctx.attachGameplayManagers(
                new Camera(),
                new TimerManager(),
                gameState,
                new FadeManager(),
                new GameRng(GameRng.Flavour.S1_S2),
                new DefaultSolidExecutionRegistry());

        RewindRegistry registry = ctx.getRewindRegistry();
        CompositeSnapshot full = registry.capture();
        var withoutSignal = new LinkedHashMap<>(full.entries());
        withoutSignal.remove("act-completion-signal");
        CompositeSnapshot legacy = new CompositeSnapshot(withoutSignal);

        gameState.setActCompletionSignalActive(true);
        registry.restore(legacy);

        assertFalse(gameState.isActCompletionSignalActive(),
                "Restoring a snapshot without the act-completion-signal entry must reset it to false");
    }

    private static final class MinimalLevel extends AbstractLevel {
        MinimalLevel() {
            super(0);
            this.palettes = new Palette[PALETTE_COUNT];
            this.patterns = new Pattern[0];
            this.chunks = new Chunk[] {new Chunk()};
            this.blocks = new Block[] {new Block()};
            this.solidTiles = new SolidTile[0];
            this.map = new Map(1, 2, 1, new byte[] {0x01, 0x02});
            this.objects = List.of();
            this.rings = List.of();
        }
    }
}
