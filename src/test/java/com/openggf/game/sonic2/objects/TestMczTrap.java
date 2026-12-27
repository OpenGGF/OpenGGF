package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestMczTrap {
    @Test
    void trapDamagesOnContactButPlainPlatformDoesNot() {
        assertEquals(0xA7, assertInstanceOf(TouchResponseProvider.class, platform(0x48)).getCollisionFlags());
        assertEquals(0, assertInstanceOf(TouchResponseProvider.class, platform(8)).getCollisionFlags());
    }

    @Test
    void leftEdgeStartsAnAcceleratingSwingThatResumesAfterThePause() {
        var trap = platform(0x48);
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) (160 - 32));
        trap.update(1, player);
        player.setCentreX((short) 0);
        for (int i = 2; i <= 32; ++i) trap.update(i, player);
        assertTrue(trap.getY() > 160);
        for (int i = 33; i <= 64; ++i) trap.update(i, player);
        assertEquals(248, trap.getY());
        for (int i = 65; i <= 124; ++i) trap.update(i, player);
        assertEquals(248, trap.getY());
        for (int i = 125; i <= 156; ++i) trap.update(i, player);
        assertTrue(trap.getX() < 160);
        assertTrue(trap.getY() < 248);
    }

    private SwingingPlatformObjectInstance platform(int subtype) {
        var trap = new SwingingPlatformObjectInstance(
                new ObjectSpawn(160, 112, 0x15, subtype, 0, false, 0), "swing");
        trap.setServices(new TestObjectServices().withIsolatedObjectManager());
        return trap;
    }
}
