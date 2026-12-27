package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestLauncherFollower {
    @Test void airbornePartnerEntersUnlessFlyingOrSwimming() throws Exception {
        var launcher = new OOZLauncherObjectInstance(new ObjectSpawn(160, 112, 0x3D, 0, 0, false, 0), "launcher");
        launcher.setServices(mock(ObjectServices.class));
        var p = mock(AbstractPlayableSprite.class, RETURNS_DEEP_STUBS);
        when(p.isCpuControlled()).thenReturn(true);
        when(p.getAir()).thenReturn(true);
        when(p.getCentreX()).thenReturn((short) 160);
        when(p.getCentreY()).thenReturn((short) 112);
        var detect = OOZLauncherObjectInstance.class.getDeclaredMethod("processProximityDetection", AbstractPlayableSprite.class);
        detect.setAccessible(true);
        when(p.getCpuController().isInRomFlySwimCpuRoutine()).thenReturn(true);
        assertEquals(0, detect.invoke(launcher, p));
        when(p.getCpuController().isInRomFlySwimCpuRoutine()).thenReturn(false);
        assertEquals(2, detect.invoke(launcher, p));
    }
}
