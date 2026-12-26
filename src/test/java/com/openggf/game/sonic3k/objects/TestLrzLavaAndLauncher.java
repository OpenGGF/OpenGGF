package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestLrzLavaAndLauncher {
    private final ObjectServices services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);

    @Test
    void domeStartsWithPositiveVelocityAndPublishesTheSamePhaseAsTheSolid() {
        var zone = new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ, 0, PlayerCharacter.SONIC_ALONE);
        zone.setDomeRegionLocked(true);
        when(services.zoneRuntimeRegistry().currentAs(LrzZoneRuntimeState.class)).thenReturn(Optional.of(zone));
        var lava = new LrzDomeLavaPlatformObjectInstance(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        lava.setServices(services);
        lava.update(1, null);
        assertEquals(0xBF00, lava.velocity());
        assertEquals(0, zone.domePlatformPhase());
        lava.update(2, null);
        assertEquals(1, zone.domePlatformPhase());
        assertEquals(0x987, lava.getCentreY());
    }

    @Test
    void launcherBallRetiresWithItsLauncherEvenAtRest() {
        for (boolean inFlight : new boolean[]{false, true}) {
            var ball = new LrzSpikeBallLauncherBallInstance(2048, 128);
            ball.setServices(services);
            if (inFlight) ball.launch(-0x500);
            ball.update(1, null);
            assertTrue(ball.isDestroyed());
        }
    }

    @Test
    void landingPreservesFractionForTheNextLaunch() {
        var ball = new LrzSpikeBallLauncherBallInstance(128, 128);
        ball.setServices(services);
        ball.launch(0x140);
        ball.update(1, null);
        assertFalse(ball.isInFlight());
        assertEquals(128, ball.getY());
        ball.launch(-0x140);
        ball.update(2, null);
        assertEquals(127, ball.getY());
    }
}
