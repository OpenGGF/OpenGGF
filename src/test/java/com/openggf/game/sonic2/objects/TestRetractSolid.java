package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestRetractSolid {
    @Test
    void extendedCannonStopsSupportingLandingsWhenItRetracts() {
        var cannon = new LateralCannonObjectInstance(
                new ObjectSpawn(160, 112, 0xBE, 0, 0, false, 0), "cannon");
        cannon.setServices(new TestObjectServices().withIsolatedObjectManager());
        for (int tick = 0; tick < 50; tick++) cannon.update(tick, null);
        assertTrue(cannon.isSolidFor(null));
        for (int tick = 50; tick < 215; tick++) cannon.update(tick, null);
        assertFalse(cannon.isSolidFor(null));
    }
}
