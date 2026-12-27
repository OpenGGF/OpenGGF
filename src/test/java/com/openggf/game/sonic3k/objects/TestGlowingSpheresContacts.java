package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.sprites.playable.Sonic;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestGlowingSpheresContacts {
    private final ObjectSpawn spawn = new ObjectSpawn(128, 128, 0, 0, 0, false, 128);
    private final Sonic player = new Sonic("sonic", (short) 128, (short) 128);

    @Test
    void magnetLeavesTheArtPriorityAloneAndWaitsAllThirtyUpdates() {
        var orb = new PachinkoMagnetOrbObjectInstance(spawn);
        var services = mock(ObjectServices.class);
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> player, List::of));
        orb.setServices(services);
        player.setCentreX((short) 128);
        player.setCentreY((short) 127);
        orb.update(1, player);
        assertTrue(player.isObjectControlled());
        assertFalse(player.isHighPriority());
        orb.forceReleasePlayer(player, 2);
        boolean releasePriority = player.isHighPriority();
        player.setCentreX((short) 128);
        player.setCentreY((short) 127);
        for (int step = 1; step <= 30; step++) {
            orb.update(2 + step, player);
        }
        assertAll(() -> assertFalse(releasePriority),
                () -> assertFalse(player.isHighPriority()),
                () -> assertFalse(player.isObjectControlled()));
        orb.update(33, player);
        assertTrue(player.isObjectControlled());
    }

    @Test
    void triangleBounceRestoresAbilityAndClearsRollJump() {
        var bumper = new PachinkoTriangleBumperObjectInstance(spawn);
        bumper.setServices(mock(ObjectServices.class));
        player.setDoubleJumpFlag(1);
        player.setRollingJump(true);
        bumper.onSolidContact(player, new SolidContact(false, true, false, false, false), 1);
        assertTrue(player.getAir());
        assertEquals(0, player.getDoubleJumpFlag());
        assertFalse(player.getRollingJump());
    }
}
