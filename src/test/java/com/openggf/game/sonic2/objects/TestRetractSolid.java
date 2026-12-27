package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestRetractSolid {
    private final TestObjectServices services = new TestObjectServices().withIsolatedObjectManager();
    private final LateralCannonObjectInstance cannon = new LateralCannonObjectInstance(
            new ObjectSpawn(160, 112, 0xBE, 0, 0, false, 0), "cannon");

    @Test
    void onlyTheHoldRoutineAcceptsLandings() {
        cannon.setServices(services);
        // Tick zero is the phase match. The last extend pass only advances the routine.
        for (int tick = 0; tick <= 214; tick++) {
            cannon.update(tick, null);
            assertEquals(tick >= 26 && tick <= 184, cannon.isSolidFor(null), "tick " + tick);
        }
    }

    @Test
    void retractionImmediatelyDropsTheRider() {
        cannon.setServices(services);
        var rider = new TestablePlayableSprite("sonic", (short) 160, (short) 68);
        var objects = services.objectManager();
        for (int tick = 0; tick < 184; tick++) cannon.update(tick, rider);
        objects.forceRidingObjectForBootstrap(rider, cannon);
        rider.setOnObject(true);
        rider.setAir(false);
        cannon.update(184, rider);
        assertTrue(objects.isRidingObject(rider, cannon));
        assertTrue(rider.isOnObject());
        assertFalse(rider.getAir());
        cannon.update(185, rider);
        assertFalse(objects.isRidingObject(rider, cannon));
        assertFalse(rider.isOnObject());
        assertTrue(rider.getAir());
    }
}
