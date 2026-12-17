package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestDezCoreExplosions {
    private static final int CORE_SLOT = 5;
    private static final int ROOT_SLOT = 6;
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final RewindRegistry rewind = new RewindRegistry();
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
    };
    private ObjectManager objects;

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void theLastHitStartsItsOwnBurstThatTracksTheCoreAcrossRewind() {
        var zone = new DezFinalBossZoneRuntimeState(PlayerCharacter.SONIC_ALONE);
        zone.mouthStatus(0x80);
        services.zoneRuntimeRegistry().install(zone);
        services.withGameModule(new Sonic3kGameModule()).withGameState(new GameStateManager()).withCamera(camera);
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        camera.setX((short) 0x3C0);
        objects.reset(camera.getX());
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.register(objects.rewindSnapshottable());
        rewind.register(services.rng());

        // Isolate loc_81206 (sonic3k.asm:173006-173016) from the two root
        // bursts. Use the sinking motion at loc_80102 (sonic3k.asm:171370-171381)
        // without replaying the root's own fatal-hit callback.
        var root = objects.createDynamicObjectAtSlot(DezFinalBossController::new, ROOT_SLOT);
        root.codePointer = 0x80102;
        root.xVelocity = root.yVelocity = 0x80;
        var core = objects.createDynamicObjectAtSlot(() -> new DezFinalCore(root), CORE_SLOT);
        step(1);
        assertNotEquals(0, core.getCollisionFlags());
        core.collisionProperty = 1;
        var expected = new GameRng(GameRng.Flavour.S3K, services.rng().getSeed());
        core.onFlickyAttack();
        step(2);
        expected.nextRaw();
        assertEquals(expected.getSeed(), services.rng().getSeed(), "first explosion on the hit pass");
        var controller = assertInstanceOf(DezMinibossExplosionController.class,
                NativeSstSlotAccess.currentOwner(objects, ROOT_SLOT + 1));
        assertSame(core, controller.parentForTest());
        assertEquals(1, objects.activeObjectsOfType(S3kBossExplosionChild.class).size());

        var saved = rewind.capture();
        expected.nextRaw();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(saved);
                assertNotSame(core, NativeSstSlotAccess.currentOwner(objects, CORE_SLOT));
            }
            var current = assertInstanceOf(DezFinalCore.class, NativeSstSlotAccess.currentOwner(objects, CORE_SLOT));
            var burst = assertInstanceOf(DezMinibossExplosionController.class,
                    NativeSstSlotAccess.currentOwner(objects, ROOT_SLOT + 1));
            assertSame(current, burst.parentForTest());
            int startX = current.getX();
            long previous = services.rng().getSeed();
            step(3);
            step(4);
            assertEquals(previous, services.rng().getSeed());
            step(5);
            assertNotEquals(startX, current.getX());
            assertEquals(current.getX(), burst.getX());
            assertEquals(current.getY(), burst.getY());
            assertEquals(expected.getSeed(), services.rng().getSeed());
            assertEquals(2, objects.activeObjectsOfType(S3kBossExplosionChild.class).size());

            // Child_Draw_Sprite2 (sonic3k.asm:178178-178186) sees the root's
            // release bit. The controller stops when the core leaves its slot.
            var sinking = assertInstanceOf(DezFinalBossController.class,
                    NativeSstSlotAccess.currentOwner(objects, ROOT_SLOT));
            sinking.handControl(0x10);
            step(6);
            step(7);
            step(8);
            assertNull(NativeSstSlotAccess.currentOwner(objects, CORE_SLOT));
            assertNull(NativeSstSlotAccess.currentOwner(objects, ROOT_SLOT + 1));
            assertEquals(expected.getSeed(), services.rng().getSeed());
        }
    }

    private void step(int count) {
        objects.update(camera.getX(), null, List.of(), count, false);
    }
}
