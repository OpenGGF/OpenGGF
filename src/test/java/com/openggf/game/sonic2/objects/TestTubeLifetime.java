package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestTubeLifetime {
    @Test
    void tubeStaysResidentUntilTheThirdRiderIsReleased() {
        var tube = new MTZSpinTubeObjectInstance(new ObjectSpawn(160, 112, 0x67, 0, 0, false, 0));
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var partner = mock(AbstractPlayableSprite.class);
        var extra = mock(AbstractPlayableSprite.class);
        when(services.gameState()).thenReturn(null);
        when(services.playerQuery().mainPlayerOrNull()).thenReturn(main);
        when(services.playerQuery().playersFor(any())).thenReturn(List.of(main, partner, extra));
        when(extra.getCentreX()).thenReturn((short) 160);
        when(extra.getCentreY()).thenReturn((short) 112);
        tube.setServices(services);
        tube.update(0, main);
        assertTrue(tube.isPersistent());
        tube.releasePlayersForVisualDirection();
        verify(extra).applyObjectControlState(ObjectControlState.NONE);
        assertFalse(tube.isPersistent());
    }
}
