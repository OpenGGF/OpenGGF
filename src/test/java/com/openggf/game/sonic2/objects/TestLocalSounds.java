package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestLocalSounds {
    @Test
    void localSounds() throws Exception {
        var item = spy(new OOZPoppingPlatformObjectInstance(new ObjectSpawn(160, 112, 0x33, 0, 0, false, 0),"lid"));
        var s = mock(ObjectServices.class);
        item.setServices(s);
        doReturn(false).when(item).isWithinSolidContactBounds();
        var timer = OOZPoppingPlatformObjectInstance.class.getDeclaredField("timer");
        timer.setAccessible(true);
        timer.set(item, 0);
        var step = OOZPoppingPlatformObjectInstance.class.getDeclaredMethod("updateTimerCountdown");
        step.setAccessible(true);
        step.invoke(item);
        verify(s,never()).playSfx(anyInt());
    }
}
