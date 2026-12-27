package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.mockito.Mockito.*;

class TestSeesawFacing {
    @Test
    void seesawFacing() throws Exception {
        var item = new SeesawBallObjectInstance(160,112,160,112,null,false);
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));

        when(services.playerQuery().mainPlayerOrNull()).thenReturn(main);
        when(main.getCentreX()).thenReturn((short)200);
        item.setServices(services);
        var facing=SeesawBallObjectInstance.class.getDeclaredMethod("nativeFacingRight");
        facing.setAccessible(true);
        assertEquals(true,facing.invoke(item));
    }
}
