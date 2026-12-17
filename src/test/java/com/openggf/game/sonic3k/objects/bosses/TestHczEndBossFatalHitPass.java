package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The killing touch only sets status bit 7. HCZEndBoss_Main still runs the
 * current routine before HCZEndBoss_CheckHitOrDefeat reaches StartDefeat
 * (sonic3k.asm:140878-140884, 142077-142113), so the ship that copies the
 * boss on that pass carries the moved Y into its READY rise.
 */
class TestHczEndBossFatalHitPass {
    private static final int X = 0x4608;
    private static final int Y = 0x2DD;
    private static final int WATER = 0x360;
    /**
     * Native HCZ2 ready 30344 to flame 30371: 26 one-pixel READY steps, then
     * the pass that finds the target and allocates the flame.
     */
    private static final int READY_RISE = 26;
    /** Obj_RobotnikShip2 escape $2E=$100 underflows on its 257th dispatch. */
    private static final int ESCAPE_PASSES = 0x101;

    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final List<Integer> sfx = new ArrayList<>();
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
        @Override public void playSfx(int soundId) { sfx.add(soundId); }
    };
    private final GameStateManager gameState = new GameStateManager();
    private final RewindRegistry rewind = new RewindRegistry();
    private ObjectManager objects;
    private int tick;

    @BeforeEach
    void setUp() {
        var water = mock(WaterSystem.class);
        when(water.hasWater(anyInt(), anyInt())).thenReturn(true);
        when(water.getWaterLevelY(anyInt(), anyInt())).thenReturn(WATER);
        services.withGameModule(new Sonic3kGameModule()).withGameState(gameState)
                .withCamera(camera).withConfiguration(SonicConfigurationService.createStandalone())
                .withAudioManager(mock(AudioManager.class)).withWaterSystem(water);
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
        var boss = objects.createDynamicObjectAtSlot(() -> new HczEndBossInstance(spawn), 4);
        // HCZEndBoss_Init allocates the ship first, after the current slot.
        objects.createDynamicObjectAtSlot(() -> new HczEndBossRobotnikShip(boss), 5);
        objects.createDynamicObjectAtSlot(() -> new HczEndBossLowerHousing(boss), 10);
        objects.createDynamicObjectAtSlot(() -> new HczEndBossTurbine(boss, 0, 0x24), 11);
        // HCZEndBoss_SwingMoveWait (routine $A) with no pending Obj_Wait
        // callback; the camera lock is outside this regression.
        boss.getState().routine = 0x0A;
        boss.collapseToFinalHit();
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K) // The ship spawns the cartridge's animated explosions.
    void theKillingPassStillMovesTheBossAndItsShip() {
        // Ship INIT allocates the head; ship MAIN then follows the boss.
        step();
        step();
        // Find a pass on which the swing moves the boss by a whole pixel, using
        // an unhit rewind branch as the independent expectation.
        int expectedY;
        int expectedYFixed;
        int expectedShipY;
        while (true) {
            assertTrue(tick < 64, "swing never crossed a pixel boundary");
            var before = rewind.capture();
            int beforeTick = tick;
            int y = only(HczEndBossInstance.class).getY();
            step();
            var unhit = only(HczEndBossInstance.class);
            if (unhit.getY() == y) continue;
            expectedY = unhit.getState().y;
            expectedYFixed = unhit.getState().yFixed;
            expectedShipY = only(HczEndBossRobotnikShip.class).getY();
            assertEquals(expectedY + 0x0C, expectedShipY);
            rewind.restore(before);
            tick = beforeTick;
            break;
        }
        // The native rise starts from the moved ship Y; an unmoved ship would
        // rise one pass more and push the flame's expiry one pass later.
        camera.setY((short) (expectedShipY - READY_RISE - 0x40));

        var root = only(HczEndBossInstance.class);
        int yFixedBefore = root.getState().yFixed;
        int scoreBefore = gameState.getScore();
        sfx.clear();
        root.onPlayerAttack(null, null);
        // A second toucher on the same frame finds collision_flags already clear.
        root.onPlayerAttack(null, null);
        assertEquals(0, root.getCollisionFlags());
        assertTrue(root.isDefeatSignal());
        assertFalse(root.playingDefeat(), "StartDefeat belongs to the boss's own pass");
        assertEquals(scoreBefore, gameState.getScore());
        // Capture between the touch and the boss pass: the pending StartDefeat
        // must survive a recreating restore.
        var touched = rewind.capture();
        int touchedTick = tick;
        Run first = null;
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(touched);
                tick = touchedTick;
                assertNotSame(root, only(HczEndBossInstance.class));
                root = only(HczEndBossInstance.class);
            }
            int score = gameState.getScore();
            step();
            int fatal = tick;
            // HCZEndBoss_MoveWait-style MoveSprite2 ran with the post-swing velocity.
            assertEquals(expectedY, root.getState().y);
            assertEquals(expectedYFixed, root.getState().yFixed);
            assertEquals(yFixedBefore + (root.getState().yVel << 8), root.getState().yFixed);
            var ship = only(HczEndBossRobotnikShip.class);
            assertEquals(expectedShipY, ship.getY());
            assertTrue(root.playingDefeat());
            assertEquals(score + 1000, gameState.getScore());
            if (pass == 0) {
                assertTrue(services.levelGamestate().isTimerPaused());
                assertFalse(sfx.contains(Sonic3kSfx.BOSS_HIT.id), "the fatal branch precedes sfx_BossHit");
            }
            only(HczEndBossShipExplosionController.class);

            // Wait_FadeToLevelMusic: $3F underflows on the 64th later pass.
            for (int i = 1; i < 64; i++) {
                step();
                assertFalse(root.partsReleased());
                assertEquals(expectedY, root.getY());
            }
            assertEquals(score + 1000, gameState.getScore());
            step();
            assertTrue(root.partsReleased());
            int ready = tick;
            assertEquals(fatal + 64, ready);
            while (objects.activeObjectsOfType(HczEndBossRobotnikFlame.class).isEmpty()) {
                step();
                assertTrue(tick - ready <= READY_RISE + 1, "ship never left READY");
            }
            int flame = tick;
            assertEquals(READY_RISE + 1, flame - ready);

            long seed = services.rng().getSeed();
            int lastDraw = -1;
            while (!objects.activeObjectsOfType(HczEndBossRobotnikFlame.class).isEmpty()) {
                step();
                if (services.rng().getSeed() != seed) {
                    seed = services.rng().getSeed();
                    lastDraw = tick;
                }
                assertTrue(tick - flame <= ESCAPE_PASSES, "flame outlived the escape timer");
            }
            int expiry = tick;
            // Native HCZ2 timeline: death 30280, flame expiry 30628.
            assertEquals(ESCAPE_PASSES, expiry - flame);
            assertEquals(348, expiry - fatal);
            // The explosion controller sees bit 5 on the expiry pass and draws no more.
            assertTrue(lastDraw >= expiry - 3 && lastDraw < expiry, "last draw " + lastDraw + " expiry " + expiry);
            step();
            step();
            assertTrue(objects.activeObjectsOfType(HczEndBossShipExplosionController.class).isEmpty());
            assertEquals(seed, services.rng().getSeed());

            Run run = new Run(fatal - touchedTick, flame - fatal, expiry - fatal, lastDraw - fatal, seed);
            if (first == null) first = run; else assertEquals(first, run);
        }
    }

    private record Run(int fatal, int flame, int expiry, int lastDraw, long seed) { }

    private <T extends AbstractObjectInstance> T only(Class<T> type) {
        var live = objects.activeObjectsOfType(type);
        assertEquals(1, live.size(), type.getSimpleName());
        return live.getFirst();
    }

    private void step() {
        objects.update(camera.getX(), null, List.of(), ++tick, false);
    }
}
