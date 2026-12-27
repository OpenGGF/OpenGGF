package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestShooterHold {
    @Test
    void shooterHold() throws Exception {
        var item = new HtzFireShooterObjectInstance(new ObjectSpawn(160, 112, 0x20, 0, 0, false, 0));
        item.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        var animFrame = HtzFireShooterObjectInstance.class.getDeclaredField("animFrame");
        animFrame.setAccessible(true);
        animFrame.set(item, 4);
        var animTimer = HtzFireShooterObjectInstance.class.getDeclaredField("animTimer");
        animTimer.setAccessible(true);
        animTimer.set(item, 5);
        var hasFired = HtzFireShooterObjectInstance.class.getDeclaredField("hasFired");
        hasFired.setAccessible(true);
        hasFired.set(item, false);
        var step = HtzFireShooterObjectInstance.class.getDeclaredMethod("updateFiring");
        step.setAccessible(true);
        step.invoke(item);
        assertTrue(hasFired.getBoolean(item));
        assertEquals(4,animFrame.getInt(item));
    }
}
