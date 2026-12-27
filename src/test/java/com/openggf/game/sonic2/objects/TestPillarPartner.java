package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestPillarPartner {
    @Test void partnerStartsTheFallingPillarShake() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.gameState()).thenReturn(null);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));
        var child = new FallingPillarObjectInstance(new ObjectSpawn(160, 112, 0x23, 0, 0, false, 0), "pillar", false).createChild();
        child.setServices(services);
        when(other.getCentreX()).thenReturn((short) 160);
        child.update(1, main);
        child.update(2, main);
        assertEquals(161, child.getX(), "first shake offset");
    }
}
