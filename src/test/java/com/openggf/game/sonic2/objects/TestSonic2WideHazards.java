package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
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
}
