package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestRisingPartner {
    @Test void partnerStartsTheRise() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.gameState()).thenReturn(null);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));
        var pillar = new RisingPillarObjectInstance(new ObjectSpawn(160, 112, 0x2B, 0, 0, false, 0), "pillar");
        pillar.setServices(services);
        when(other.getCentreX()).thenReturn((short) 160);
        pillar.update(1, main);
        pillar.update(2, main);
        assertEquals(108, pillar.getY());
    }
}
