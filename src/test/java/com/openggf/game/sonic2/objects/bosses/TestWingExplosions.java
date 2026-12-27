package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.objects.bosses.Sonic2WFZBossInstance.WFZFloatingPlatform;
import com.openggf.game.sonic2.objects.bosses.Sonic2WFZBossInstance.WFZPlatformReleaser;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.boss.BossExplosionObjectInstance;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestWingExplosions {
    private final TestObjectServices services = new TestObjectServices().withCamera(new Camera())
            .withIsolatedObjectManager();
    private final Sonic2WFZBossInstance boss = services.objectManager().createDynamicObject(
            () -> new Sonic2WFZBossInstance(new ObjectSpawn(160, 112, 0xC5, 0, 0, false, 0)));

    @Test
    void releaserKeepsExplodingUntilTheCaseRetires() {
        var objects = services.objectManager();
        var dispenser = objects.createDynamicObject(() -> new WFZPlatformReleaser(boss));
        dispenser.signalDefeat();
        dispenser.update(7, null);
        assertFalse(dispenser.isDestroyed());
        assertTrue(objects.activeObjectsOfType(BossExplosionObjectInstance.class).isEmpty());
        dispenser.update(8, null);
        dispenser.update(16, null);
        assertEquals(2, objects.activeObjectsOfType(BossExplosionObjectInstance.class).size());
        boss.setDestroyed(true);
        dispenser.update(24, null);
        assertTrue(dispenser.isDestroyed());
        assertEquals(2, objects.activeObjectsOfType(BossExplosionObjectInstance.class).size());
    }

    @Test
    void fullPoolStillReusesThePlatformSlot() {
        var objects = services.objectManager();
        var platform = objects.createDynamicObject(() -> new WFZFloatingPlatform(boss, 160, 112));
        var dispenser = objects.createDynamicObject(() -> new WFZPlatformReleaser(boss));
        int slot = platform.getSlotIndex();
        objects.reserveAllButNFreeSlots(0);
        boss.getState().defeated = true;
        dispenser.signalDefeat();
        dispenser.update(7, null);
        dispenser.update(8, null);
        assertTrue(objects.activeObjectsOfType(BossExplosionObjectInstance.class).isEmpty());
        platform.update(8, null);
        assertTrue(platform.isDestroyed());
        var explosions = objects.activeObjectsOfType(BossExplosionObjectInstance.class);
        assertEquals(1, explosions.size());
        assertEquals(slot, explosions.getFirst().getSlotIndex());
    }
}
