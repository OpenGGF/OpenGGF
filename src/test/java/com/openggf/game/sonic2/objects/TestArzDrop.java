package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestArzDrop {
    @Test void fallingPlatformReleasesOnlyItsStandingPartnerBeforeGravity() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));
        var platform = new ARZPlatformObjectInstance(new ObjectSpawn(160, 112, 0x18, 3, 0, false, 0), "drop");
        platform.setServices(services);
        when(services.objectManager().hasObjectStandingBit(other, platform)).thenReturn(true);
        when(other.isOnObject()).thenReturn(true);
        for (int frame = 0; frame < 62; frame++) platform.update(frame, main);
        verify(other, never()).setAir(true);
        platform.update(62, main);
        verify(services.objectManager()).releaseRidingObject(other, platform);
        verify(other).setYSpeed((short) (31 * 0x38));
        verify(other).setAir(true);
        verify(main, never()).setAir(true);
        assertFalse(platform.isSolidFor(main));
    }
}
