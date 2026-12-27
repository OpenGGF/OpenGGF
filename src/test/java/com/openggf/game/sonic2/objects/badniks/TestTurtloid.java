package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.ParallaxManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestTurtloid {
    @Test
    void bodyStillFiresAfterTheRiderIsGone() {
        var services = new TestObjectServices().withParallaxManager(mock(ParallaxManager.class))
                .withIsolatedObjectManager();
        var turtle = new TurtloidBadnikInstance(new ObjectSpawn(160, 112, 0x9A, 0, 0, false, 0));
        turtle.setServices(services);
        services.objectManager().addDynamicObjectAtSlot(turtle, 0x30);
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 140);
        player.setCentreY((short) 120);
        turtle.updateMovement(1, player);
        turtle.onRiderDestroyed();
        for (int tick = 2; tick <= 6; tick++) turtle.updateMovement(tick, player);
        assertTrue(services.objectManager().activeObjectsOfType(BadnikProjectileInstance.class).isEmpty());
        turtle.updateMovement(7, player);
        assertEquals(1, services.objectManager().activeObjectsOfType(BadnikProjectileInstance.class).size());
    }
}
