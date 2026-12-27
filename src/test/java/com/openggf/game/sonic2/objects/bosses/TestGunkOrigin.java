package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;

class TestGunkOrigin {
    @Test
    void firstDropletUsesTheSameSplashPointAsTheChildren() throws Exception {
        var drop = new CPZBossGunk(new ObjectSpawn(160, 112, 0x5D, 0, 0, false, 0), null, false);
        var services = new TestObjectServices().withCamera(new com.openggf.camera.Camera()).withIsolatedObjectManager();
        drop.setServices(services);
        var phase = CPZBossGunk.class.getDeclaredField("routineSecondary");
        phase.setAccessible(true);
        phase.setInt(drop, 4);
        drop.update(1, null);
        var children = services.objectManager().getActiveObjects();
        assertEquals(4, children.size());
        var child = children.iterator().next();
        assertEquals(136, child.getY());
        assertEquals(child.getY(), drop.getY());
        assertTrue(Math.abs(child.getX() - drop.getX()) <= 4);
    }
}
