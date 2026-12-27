package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.mockito.Mockito.*;

class TestClucker {
    @Test
    void partnerAtTheRightLimitStartsTheRise() {
        var item = new CluckerBadnikInstance(new ObjectSpawn(160, 112, 0xAE, 0, 0, false, 0));
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);

        when(main.getCentreX()).thenReturn((short)0);
        when(other.getCentreX()).thenReturn((short)288);
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> main, () -> List.of(other)));
        item.setServices(services);
        for (int tick = 1; tick <= 20; tick++) item.update(tick, main);
        assertEquals(6, item.getCollisionFlags());
    }
}
