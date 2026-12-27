package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.mockito.Mockito.*;

class TestBarrierControl {
    @Test
    void controlledPlayerCannotRaiseBarrierUntilReleased() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));
        var barrier = new BarrierObjectInstance(new ObjectSpawn(160, 112, 0x2D, 0, 0, false, 0), "gate");
        barrier.setServices(services);
        when(main.getCentreX()).thenReturn((short) 150);
        when(main.getCentreY()).thenReturn((short) 112);
        when(main.isTouchResponseSuppressedByObjectControl()).thenReturn(true);
        barrier.update(1, main);
        assertEquals(112, barrier.getY());
        when(main.isTouchResponseSuppressedByObjectControl()).thenReturn(false);
        barrier.update(2, main);
        assertEquals(104, barrier.getY());
    }
}
