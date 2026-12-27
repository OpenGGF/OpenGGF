package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestSpringInertia {
    @Test void springInertia() throws Exception {
        var item = new SpringboardObjectInstance(new ObjectSpawn(160, 112, 0x40, 0, 0, false, 0),"spring");
        item.setServices(mock(ObjectServices.class));
        var p=mock(AbstractPlayableSprite.class);
        var m = SpringboardObjectInstance.class.getDeclaredMethod("applyLaunch",AbstractPlayableSprite.class);
        m.setAccessible(true);
        m.invoke(item,p);
        verify(p,never()).setGSpeed((short)0);
    }
}
