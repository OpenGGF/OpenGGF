package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestSpiralTransfer {
    @Test void spiralTransfer() throws Exception {
        var item = new SpiralObjectInstance(new ObjectSpawn(400,112,6,0,0,false,0),"spiral");
        item.setServices(mock(ObjectServices.class));
        var p=mock(AbstractPlayableSprite.class);
        when(p.getCentreX()).thenReturn((short)216);
        when(p.getCentreY()).thenReturn((short)144);
        when(p.isOnObject()).thenReturn(true);
        when(p.isObjectControlled()).thenReturn(true);
        var m = SpiralObjectInstance.class.getDeclaredMethod("tryActivate",int.class,AbstractPlayableSprite.class);
        m.setAccessible(true);
        m.invoke(item,1,p);
        verify(p).markSpiralActive(1);
    }
}
