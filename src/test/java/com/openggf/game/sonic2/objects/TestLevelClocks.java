package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestLevelClocks {
    @Test
    void levelClocks() throws Exception {
        var s = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(s.levelManager().getFrameCounter()).thenReturn(2);
        var booster = new SpeedBoosterObjectInstance(new ObjectSpawn(160, 112, 0x1B, 0, 0, false, 0),"boost");
        booster.setServices(s);
        booster.update(4, null);
        var f = SpeedBoosterObjectInstance.class.getDeclaredField("mappingFrame");
        f.setAccessible(true);
        assertEquals(2,f.getInt(booster));
    }
}
