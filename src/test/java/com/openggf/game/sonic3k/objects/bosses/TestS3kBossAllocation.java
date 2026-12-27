package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.objects.Lbz2RobotnikShipInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestS3kBossAllocation {
    private final TestObjectServices services = new TestObjectServices()
            .withGameModule(new Sonic3kGameModule()).withIsolatedObjectManager();

    @Test
    void shipWithoutExhaustWaitsForABossSlot() {
        var ship = new Lbz2RobotnikShipInstance(new ObjectSpawn(128, 128, 0, 0, 0, false, 0));
        var objects = services.objectManager();
        objects.addDynamicObject(ship);
        ship.forceOffscreenForTest();
        int reserved = objects.allocateDynamicSlot();
        objects.reserveAllButNFreeSlots(0);
        ship.update(1, null);
        assertFalse(ship.isDestroyed());
        assertTrue(ship.spawnedChildrenForTest().isEmpty());

        objects.releaseDynamicSlot(reserved);
        ship.update(2, null);
        assertTrue(ship.isDestroyed());
        var children = ship.spawnedChildrenForTest();
        assertEquals(1, children.size());
        assertEquals(reserved, assertInstanceOf(LbzFinalBoss1Instance.class, children.getFirst()).getSlotIndex());
    }

    @Test
    void rejectedFinalFadeCannotBecomeARewindReference() throws Exception {
        var boss = new SszMechaSonicObjectInstance(new ObjectSpawn(128, 128, 0, 0, 0, false, 0));
        var objects = services.objectManager();
        objects.addDynamicObject(boss);
        objects.reserveAllButNFreeSlots(0);
        // Enter the final wait at expiry, before the one fade allocation attempt.
        var stage = SszMechaSonicObjectInstance.class.getDeclaredField("finalDefeatStage");
        stage.setAccessible(true);
        stage.setInt(boss, 2);
        var tick = SszMechaSonicObjectInstance.class.getDeclaredMethod("updateFinalDefeat");
        tick.setAccessible(true);
        tick.invoke(boss);
        assertEquals(3, boss.finalDefeatStageForTest());
        var fade = SszMechaSonicObjectInstance.class.getDeclaredField("finalFade");
        fade.setAccessible(true);
        assertNull(fade.get(boss));
        assertNotNull(objects.rewindSnapshottable().capture());
    }
}
