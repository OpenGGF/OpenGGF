package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestTiltLoad {
    @Test
    void loadedPlatformWaitsOneTickBeforeTheTimedRoutine() {
        var item = new TiltingPlatformObjectInstance(new ObjectSpawn(160, 112, 0xB6, 0, 0, false, 0));
        item.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        item.update(1, null);
        assertFalse(item.isSolidFor(null));
        item.update(2, null);
        assertTrue(item.isSolidFor(null));
    }
}
