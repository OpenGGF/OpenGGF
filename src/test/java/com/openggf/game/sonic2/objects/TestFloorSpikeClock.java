package com.openggf.game.sonic2.objects;

import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestFloorSpikeClock {
    @Test
    void rearmUsesLevelFrameEvenIfVintCrossesTheBoundaryFirst() {
        var level = mock(LevelManager.class);
        var spike = new FloorSpikeObjectInstance(
                new ObjectSpawn(0xD20, 0x21C, 0x6D, 0, 0, false, 0x21C), "FloorSpike");
        spike.setServices(new TestObjectServices().withLevelManager(level));
        for (int frame = 107; frame <= 126; frame++) {
            spike.update(frame + 1, null);
        }
        when(level.getFrameCounter()).thenReturn(127);
        spike.update(128, null);
        assertEquals(0x21C, spike.getY());
        when(level.getFrameCounter()).thenReturn(128);
        spike.update(129, null);
        assertEquals(0x218, spike.getY());
    }
}
