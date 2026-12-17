package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestHczEndBossLastSpin {
    private static final int X = 0x4608;
    private static final int Y = 0x2DD;
    private static final int WATER = 0x360;
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
    };
    private final RewindRegistry rewind = new RewindRegistry();
    private ObjectManager objects;
    private HczEndBossInstance boss;
    private HczEndBossTurbine fan;
    private int tick;

    @BeforeEach
    void setUp() {
        var water = mock(WaterSystem.class);
        when(water.hasWater(anyInt(), anyInt())).thenReturn(true);
        when(water.getWaterLevelY(anyInt(), anyInt())).thenReturn(WATER);
        var config = SonicConfigurationService.createStandalone();
        services.withGameModule(new Sonic3kGameModule()).withGameState(new GameStateManager())
                .withCamera(camera).withConfiguration(config).withAudioManager(mock(AudioManager.class))
                .withWaterSystem(water);
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        camera.setX((short) (X - 140));
        camera.setY((short) (WATER - 168));
        objects.reset(camera.getX());
        rewind.register(objects.rewindSnapshottable());
        rewind.register(services.rng());
        var spawn = new ObjectSpawn(X, Y, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0);
        boss = objects.createDynamicObjectAtSlot(() -> new HczEndBossInstance(spawn), 4);
        objects.createDynamicObjectAtSlot(() -> new HczEndBossLowerHousing(boss), 10);
        fan = objects.createDynamicObjectAtSlot(() -> new HczEndBossTurbine(boss, 0, 0x24), 11);
        // Isolate the two parts from the other children and the camera lock.
        boss.getState().routine = 0x0A;
        boss.collapseToFinalHit();
        fan.update(++tick, null);
        boss.setPropellerActive(true);
        fan.update(++tick, null);
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void aSpinningFanCanFinishButCannotHurtThePlayerDuringTheFade() {
        // The delay sequence in HCZEndBossFan_SpinUpAnim (sonic3k.asm:142311-142312)
        // takes 165 updates from the initial cursor. Hit with 40 still to run.
        for (int i = 0; i < 125; i++) fan.update(++tick, null);
        assertNotEquals(0, fan.getCollisionFlags());
        var expected = new GameRng(GameRng.Flavour.S3K, services.rng().getSeed());
        boss.onPlayerAttack(null, null);
        step();
        assertEquals(0, fan.getCollisionFlags());
        assertFalse(fan.isDestroyed());
        assertTrue(boss.isDefeatSignal());
        assertFalse(boss.partsReleased());
        for (int i = 1; i < 39; i++) step();
        assertEquals(expected.getSeed(), services.rng().getSeed());
        assertTrue(objects.activeObjectsOfType(HczEndBossWaterColumn.class).isEmpty());
        var snapshot = rewind.capture();
        int nextTick = tick;
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(snapshot);
                tick = nextTick;
                assertNotSame(fan, only(HczEndBossTurbine.class));
            }
            step();
            var column = only(HczEndBossWaterColumn.class);
            assertFalse(column.isSolidFor(null));
            assertEquals(WATER - 8, column.getY());
            assertEquals(2, objects.activeObjectsOfType(HczEndBossWaterSurfaceChild.class).size());
            var bubbles = objects.activeObjectsOfType(HczEndBossBubbleParticle.class).stream()
                    .sorted(java.util.Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
            assertEquals(20, bubbles.size());
            var draws = new GameRng(GameRng.Flavour.S3K, expected.getSeed());
            for (var bubble : bubbles) {
                int v = draws.nextRaw();
                assertEquals(X + (byte) v, bubble.getX());
                assertEquals(WATER + ((v >>> 16) & 31), bubble.getY());
            }
            assertEquals(draws.getSeed(), services.rng().getSeed());
            step();
            assertEquals(WATER - 7, column.getY());
            assertFalse(column.isDestroyed());
            step();
            assertTrue(objects.activeObjectsOfType(HczEndBossWaterColumn.class).isEmpty());
            assertTrue(objects.activeObjectsOfType(HczEndBossBubbleParticle.class).isEmpty());
            assertTrue(objects.activeObjectsOfType(HczEndBossWaterSurfaceChild.class).isEmpty());
            assertEquals(draws.getSeed(), services.rng().getSeed());
        }
    }

    @Test
    void theEscapeSeparatesBothPartsBeforeTheFanCanFinishSpinning() {
        long seed = services.rng().getSeed();
        int yFixed = boss.getState().yFixed;
        int swingVelocity = boss.getState().yVel - 0x10;
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isDefeatSignal());
        assertFalse(boss.playingDefeat());
        step();
        assertTrue(boss.playingDefeat());
        assertEquals(swingVelocity, boss.getState().yVel);
        assertEquals(yFixed + (swingVelocity << 8), boss.getState().yFixed);
        for (int i = 0; i < 63; i++) step();
        assertTrue(objects.activeObjectsOfType(SongFadeTransitionInstance.class).isEmpty());
        assertFalse(boss.partsReleased());
        step();
        assertTrue(boss.partsReleased());
        only(SongFadeTransitionInstance.class);
        // The killing pass still ran SwingMoveWait before StartDefeat.
        int releasedY = boss.getY();
        int releasedYFixed = boss.getState().yFixed;
        assertEquals(X, fan.getX());
        assertEquals(boss.getY() + 0x24, fan.getY());
        var snapshot = rewind.capture();
        int releaseTick = tick;
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(snapshot);
                tick = releaseTick;
            }
            var root = only(HczEndBossInstance.class);
            var housing = only(HczEndBossLowerHousing.class);
            var turbine = only(HczEndBossTurbine.class);
            for (int i = 1; i <= 8; i++) {
                step();
                int moved = -0x200 * i + 0x38 * i * (i - 1) / 2;
                // The root keeps its swing fraction; each part starts its own
                // whole-pixel track from the refreshed word at release.
                assertEquals(X + 2 * i, root.getX());
                assertEquals((releasedYFixed + (moved << 8)) >> 16, root.getY());
                assertEquals(X + 2 * i, housing.getX());
                assertEquals(releasedY + 0x1C + (moved >> 8), housing.getY());
                assertEquals(X - 3 * i, turbine.getX());
                assertEquals(releasedY + 0x24 + (moved >> 8), turbine.getY());
                assertEquals(0, turbine.getCollisionFlags());
            }
            for (int i = 8; i < 75; i++) step();
            assertTrue(turbine.isDestroyed());
            assertTrue(housing.isDestroyed());
            assertFalse(root.isDestroyed());
            assertEquals(seed, services.rng().getSeed());
        }
    }

    private <T extends AbstractObjectInstance> T only(Class<T> type) {
        var live = objects.activeObjectsOfType(type);
        assertEquals(1, live.size(), type.getSimpleName());
        return live.getFirst();
    }

    private void step() {
        objects.update(camera.getX(), null, List.of(), ++tick, false);
    }
}
