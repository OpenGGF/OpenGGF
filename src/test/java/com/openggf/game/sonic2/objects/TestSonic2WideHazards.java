package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestSonic2WideHazards {
    @Test void wallViewport() throws Exception {
        var wall = new MTZSpringWallObjectInstance(new ObjectSpawn(0x280, 100, 0x66, 0, 0, false, 0), "wall") {
            @Override protected int viewportWidth() { return 528; }
        };
        wall.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        wall.update(0, null);
        assertFalse(wall.isDestroyed());
    }

    @Test
    void slidingSpikesStayWhileEitherEndpointIsWithinTheWideLoadingWindow() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.camera().getWidth()).thenReturn((short) 528);
        // Subtype zero has a $68 travel radius. Only the nearer end is within range.
        var spikes = new SlidingSpikeObjectInstance(new ObjectSpawn(0x2E8, 120, 0x43, 0, 0, false, 0), "spikes");
        spikes.setServices(services);
        spikes.update(1, null);
        assertFalse(spikes.isDestroyed());
        when(services.camera().getWidth()).thenReturn((short) 320);
        spikes.update(2, null);
        assertTrue(spikes.isDestroyed());
    }
}
