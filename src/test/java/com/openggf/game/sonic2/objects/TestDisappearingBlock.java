package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestDisappearingBlock {
    @Test void disappearingBlockDropsOnlyItsStandingPartner() {
        var item = new CNZRectBlocksObjectInstance(new ObjectSpawn(160, 112, 0xD2, 0, 0, false, 0),"block");
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));

        item.setServices(services);
        when(services.objectManager().hasObjectStandingBit(other,item)).thenReturn(true);
        for (int frame = 0; frame < 240; frame++) item.update(frame, main);
        verify(other, never()).setAir(true);
        item.update(240, main);
        verify(services.objectManager()).releaseRidingObject(other, item);
        verify(other).setOnObject(false);
        verify(other).setAir(true);
        verify(main,never()).setAir(true);
    }
}
