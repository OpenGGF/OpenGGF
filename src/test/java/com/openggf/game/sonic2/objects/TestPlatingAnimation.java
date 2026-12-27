package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestPlatingAnimation {
    @Test
    void platingAnimation() throws Exception {
        var item = new BreakablePlatingObjectInstance(new ObjectSpawn(160, 112, 0xC1, 0, 0, false, 0),"item");
        item.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        var animTimer = BreakablePlatingObjectInstance.class.getDeclaredField("animTimer");
        animTimer.setAccessible(true);
        animTimer.set(item, 0);
        var animIndex = BreakablePlatingObjectInstance.class.getDeclaredField("animIndex");
        animIndex.setAccessible(true);
        animIndex.set(item, 0);
        var mappingFrame = BreakablePlatingObjectInstance.class.getDeclaredField("mappingFrame");
        mappingFrame.setAccessible(true);
        var step = BreakablePlatingObjectInstance.class.getDeclaredMethod("updateFragmentAnimation");
        step.setAccessible(true);
        step.invoke(item);
        assertEquals(2,mappingFrame.getInt(item));
    }
}
