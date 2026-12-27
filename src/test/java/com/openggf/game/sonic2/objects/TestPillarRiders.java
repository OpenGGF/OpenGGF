package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestPillarRiders {
    @Test void concurrentLandingsLaunchBothRidersAndBreakOnce() {
        var item=new RisingPillarObjectInstance(new ObjectSpawn(160, 112, 0x2B, 0, 0, false, 0),"pillar");
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.gameState()).thenReturn(null);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));

        item.setServices(services);
        var landing = mock(com.openggf.game.solid.PlayerSolidContactResult.class);
        when(landing.standingNow()).thenReturn(true);
        var batch = new com.openggf.game.solid.SolidCheckpointBatch(item,
                java.util.Map.of(main, landing, other, landing));
        when(services.solidExecution().resolveSolidNowAll()).thenReturn(batch);
        item.update(1, main);
        verify(services).playSfx(com.openggf.audio.GameSound.SLOW_SMASH);
        verify(main).setRolling(true);
        verify(main).setAir(true);
        verify(other).setRolling(true);
        verify(other).setAir(true);
    }
}
