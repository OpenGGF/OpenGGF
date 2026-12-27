package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestCpzWallSpiny {
    @Test
    void firstShotUsesThePatrolClockAndALaterStationarySlot() {
        var wall = new SpinyOnWallBadnikInstance(
                new ObjectSpawn(0x474, 0x64A, 0xA6, 0x32, 1, true, 0xA64A));
        var services = new TestObjectServices().withIsolatedObjectManager();
        wall.setServices(services);
        wall.setSlotIndex(0x30);
        var player = mock(AbstractPlayableSprite.class);
        when(player.getCentreX()).thenReturn((short) 0x444);
        wall.update(0, player);
        assertEquals(0x64A, wall.getY());
        wall.update(1, player);
        assertEquals(0x649, wall.getY());
        for (int tick = 2; tick <= 148; tick++) wall.update(tick, player);
        assertTrue(services.objectManager().getActiveObjects().isEmpty());
        wall.update(149, player);
        var spike = (BadnikProjectileInstance) services.objectManager().getActiveObjects().iterator().next();
        assertTrue(spike.getSlotIndex() > wall.getSlotIndex());
        spike.update(149, player);
        assertEquals(0x474, spike.getX());
        assertEquals(0x62A, spike.getY());
        spike.update(150, player);
        assertEquals(0x471, spike.getX());
        for (int tick = 150; tick <= 170; tick++) wall.update(tick, player);
        assertEquals(0x62A, wall.getY());
        wall.update(171, player);
        assertEquals(0x629, wall.getY());
    }
}
