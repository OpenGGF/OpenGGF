package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestFireballBottom {
    @Test
    void fireballSurvivesBelowViewUntilItCrossesTheLevelBottom() {
        var shot = new HtzFireProjectileObjectInstance(120, 800, 0, -0x100, false);
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.camera().getMaxY()).thenReturn((short) 700);
        shot.setServices(services);
        shot.update(1, null);
        assertFalse(shot.isDestroyed());
        var edge = new HtzFireProjectileObjectInstance(120, 925, 0, -0x100, false);
        edge.setServices(services);
        edge.update(1, null);
        assertFalse(edge.isDestroyed());
        var below = new HtzFireProjectileObjectInstance(120, 926, 0, -0x100, false);
        below.setServices(services);
        below.update(1, null);
        assertTrue(below.isDestroyed());
    }
}
