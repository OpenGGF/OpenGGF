package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.mockito.Mockito.*;

class TestNebulaTarget {
    @Test
    void closerPartnerStartsBombing() throws Exception {
        var item = new NebulaBadnikInstance(new ObjectSpawn(160, 112, 0x99, 0, 0, false, 0));
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);

        item.setServices(services);
        when(main.getCentreX()).thenReturn((short)0);
        when(other.getCentreX()).thenReturn((short)150);
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> main, () -> List.of(other)));
        var initialized = NebulaBadnikInstance.class.getDeclaredField("initialized");
        initialized.setAccessible(true);
        initialized.set(item, true);
        var state = NebulaBadnikInstance.class.getDeclaredField("state");
        state.setAccessible(true);
        item.updateMovement(2, main);
        assertEquals("BOMBING",state.get(item).toString());
    }
}
