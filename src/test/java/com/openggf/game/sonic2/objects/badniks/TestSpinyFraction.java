package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestSpinyFraction {
    @Test
    void setupPrecedesTheFirstQuarterPixelAndThePatrolLockout() {
        var item = new SpinyBadnikInstance(new ObjectSpawn(160, 112, 0xA5, 0, 0, false, 0));
        var services = new TestObjectServices().withIsolatedObjectManager();
        item.setServices(services);
        item.setSlotIndex(0x30);
        var player = new TestablePlayableSprite("sonic", (short) 140, (short) 112);
        item.update(0, player);
        assertEquals(160, item.getX(), "initialization");
        for (int tick = 1; tick <= 128; tick++) {
            item.update(tick, player);
            assertEquals(160 - (tick + 3) / 4, item.getX(), "patrol tick " + tick);
        }
        // loc_38B4E and loc_38B62 (s2.asm:76599-76614) enter the attack
        // without moving, then fire when the remaining duration reaches $14.
        for (int tick = 129; tick <= 148; tick++) item.update(tick, player);
        assertTrue(services.objectManager().getActiveObjects().isEmpty());
        item.update(149, player);
        var shot = (BadnikProjectileInstance) services.objectManager().getActiveObjects().iterator().next();
        assertTrue(shot.getSlotIndex() > item.getSlotIndex());
        shot.update(149, player);
        assertEquals(128, shot.getX());
        assertEquals(112, shot.getY());
        shot.update(150, player);
        assertEquals(129, shot.getX());
        assertEquals(109, shot.getY());
    }
}
