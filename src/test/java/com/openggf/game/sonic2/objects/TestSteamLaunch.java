package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestSteamLaunch {
    @Test void steamLaunch() throws Exception {
        var spring = new SteamSpringObjectInstance(new ObjectSpawn(160, 112, 0x42, 0, 0, false, 0));
        spring.setServices(mock(ObjectServices.class));
        var p = mock(AbstractPlayableSprite.class);
        var launch = SteamSpringObjectInstance.class.getDeclaredMethod("applySpring", AbstractPlayableSprite.class);
        launch.setAccessible(true);
        launch.invoke(spring, p);
        verify(p).setHurt(false);
        verify(p, never()).setGSpeed(anyShort());
    }
}
