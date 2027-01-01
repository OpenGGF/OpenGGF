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
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.CnzEggCapsuleInstance;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RequiresRom(SonicGame.SONIC_3K)
class TestCnzShipEscape {
    private final OwnedMocks mocks = new OwnedMocks();
    private final ObjectRenderManager art = mocks.mock(ObjectRenderManager.class);
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
        @Override public ObjectRenderManager renderManager() { return art; }
    };
    private final RewindRegistry rewind = new RewindRegistry();
    private ObjectManager objects;
    private int pass;

    @BeforeEach
    void setup() {
        services.withGameModule(new Sonic3kGameModule()).withGameState(new GameStateManager())
                .withCamera(camera).withAudioManager(mocks.mock(AudioManager.class));
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        camera.setX((short) 0x45C0);
        camera.setY((short) 0x240);
        objects.reset(camera.getX());
        rewind.register(objects.rewindSnapshottable());
        rewind.register(services.rng());
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        mocks.close();
    }

    @Test
    void admittedShipUsesTheCurrentLeaderEvenWhenKnucklesWouldNormallyBypassIt() {
        // Exercise the ship itself. Knuckles' regular route takes the teleporter.
        camera.setFocusedSprite(new Knuckles("knuckles", (short) 0, (short) 0));
        var eggRobo = mocks.mock(PatternSpriteRenderer.class);
        when(art.getRenderer(Sonic3kObjectArtKeys.EGG_ROBO_HEAD)).thenReturn(eggRobo);
        when(eggRobo.isReady()).thenReturn(true);
        var ship = lastHit(0x282, 6);
        var head = objects.activeObjectsOfType(CnzEndBossRobotnikHeadChild.class).getFirst();
        head.appendRenderCommands(List.of());
        verify(eggRobo).drawFrameIndex(0, ship.getCentreX(), ship.getCentreY() - 0x1C,
                ship.isFacingRight(), false);
        var queue = services.kosinskiModuleQueue();
        assertEquals(Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR, queue.queuedArchives().getFirst().archiveAddress());
        step();
        head.appendRenderCommands(List.of());
        verify(eggRobo).drawFrameIndex(3, ship.getCentreX(), ship.getCentreY() - 0x1C,
                ship.isFacingRight(), false);
        assertEquals(1, queue.queuedArchiveCount());
    }

    @Test
    void scatterStartsTheEscapeWhileTheCapsuleWaitIsStillRunning() {
        // Two pixels below the target makes the finish pass coincide with
        // a scheduled explosion. The ship's earlier slot must cancel it.
        var ship = lastHit(0x282, 6);
        var expected = new GameRng(GameRng.Flavour.S3K, services.rng().getSeed());
        for (int tick = 0; tick <= 323; tick++) {
            step();
            if (tick % 3 == 0) expected.nextRaw();
            assertEquals(expected.getSeed(), services.rng().getSeed(), "explosion cadence at +" + tick);
            switch (tick) {
                case 63 -> assertEquals(9, ship.frameForTest());
                case 64 -> {
                    assertEquals(10, ship.frameForTest());
                    assertEquals(0x282, ship.getCentreY());
                }
                case 65 -> assertEquals(0x281, ship.getCentreY());
                case 66 -> assertEquals(0x280, ship.getCentreY());
                case 67 -> {
                    assertTrue(ship.isEscaping());
                    assertEquals(1, objects.activeObjectsOfType(CnzEndBossRobotnikFlameChild.class).size());
                    assertTrue(objects.activeObjectsOfType(CnzEggCapsuleInstance.class).isEmpty());
                }
                case 68 -> assertEquals(0x4663, ship.getCentreX());
                case 184 -> assertEquals(1, objects.activeObjectsOfType(CnzEggCapsuleInstance.class).size());
            }
        }
        var controller = objects.activeObjectsOfType(CnzEndBossExplosionControllerChild.class).getFirst();
        int controllerSlot = controller.getSlotIndex();
        var beforeFinish = rewind.capture();
        int finishPass = pass;
        for (int replay = 0; replay < 2; replay++) {
            if (replay != 0) {
                rewind.restore(beforeFinish);
                pass = finishPass;
                assertNotSame(ship, objects.activeObjectsOfType(CnzEndBossRobotnikShipChild.class).getFirst());
                var restored = objects.activeObjectsOfType(CnzEndBossExplosionControllerChild.class).getFirst();
                assertNotSame(controller, restored);
                assertEquals(controllerSlot, restored.getSlotIndex());
            }
            step();
            assertEquals(expected.getSeed(), services.rng().getSeed(), "no burst on the finish pass");
            assertTrue(objects.activeObjectsOfType(CnzEndBossRobotnikFlameChild.class).isEmpty());
            assertEquals(1, objects.activeObjectsOfType(CnzEndBossRobotnikShipChild.class).size());
            assertEquals(1, objects.activeObjectsOfType(CnzEndBossRobotnikHeadChild.class).size());
            assertEquals(1, objects.activeObjectsOfType(CnzEndBossExplosionControllerChild.class).size());
            step();
            assertTrue(objects.activeObjectsOfType(CnzEndBossRobotnikShipChild.class).isEmpty());
            assertTrue(objects.activeObjectsOfType(CnzEndBossRobotnikHeadChild.class).isEmpty());
            assertTrue(objects.activeObjectsOfType(CnzEndBossExplosionControllerChild.class).isEmpty());
        }
    }

    @Test
    void aHighShipLeavesWithoutDroppingToTheCameraTarget() {
        var ship = lastHit(0x270, 6);
        for (int tick = 0; tick <= 65; tick++) step();
        assertTrue(ship.isEscaping());
        assertEquals(0x270, ship.getCentreY());
    }

    @Test
    void aControllerInTheLastSlotSpendsNoRandomNumbers() {
        lastHit(0x282, objects.getLastDynamicSlotExclusive() - 3);
        long initial = services.rng().getSeed();
        for (int tick = 0; tick < 7; tick++) step();
        var controller = objects.activeObjectsOfType(CnzEndBossExplosionControllerChild.class).getFirst();
        assertEquals(objects.getLastDynamicSlotExclusive() - 1, controller.getSlotIndex());
        assertEquals(initial, services.rng().getSeed());
        assertTrue(objects.activeObjectsOfType(S3kBossExplosionChild.class).isEmpty());
    }

    private CnzEndBossRobotnikShipChild lastHit(int shipY, int slot) {
        // Enter at the externally owned arena seam, before the camera gate.
        var spawn = new ObjectSpawn(0x4660, shipY + 8, Sonic3kObjectIds.CNZ_END_BOSS, 0, 0, false, 0);
        var boss = objects.createDynamicObjectAtSlot(() -> new CnzEndBossInstance(spawn), 5);
        var ship = objects.createDynamicObjectAtSlot(() -> new CnzEndBossRobotnikShipChild(boss), slot);
        step();
        services.gameState().setCurrentBossId(Sonic3kObjectIds.CNZ_END_BOSS);
        boss.collapseToFinalHit();
        boss.onPlayerAttack(null, null);
        return ship;
    }

    private void step() {
        objects.update(camera.getX(), null, List.of(), pass++, false);
    }
}
