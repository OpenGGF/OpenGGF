package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestLbzFlameThrower {
    @Test
    void everyFrameIncludingTheFirstStaysHazardousForFourPasses() {
        var flame = new LbzFlameThrowerFlameInstance(
                new ObjectSpawn(192, 128, Sonic3kObjectIds.LBZ_FLAME_THROWER, 0, 0, false, 0));
        int[] frames = {1, 2, 3, 4, 5, 3, 4, 6, 7, 8};
        for (int tick = 0; tick < 40; tick++) {
            flame.update(tick, null);
            assertEquals(frames[tick / 4], flame.getMappingFrameForTesting());
            assertEquals(0x9D, flame.getCollisionFlags());
        }
        flame.update(40, null);
        assertTrue(flame.isDestroyed());
        assertEquals(0, flame.getCollisionFlags());
    }
}
