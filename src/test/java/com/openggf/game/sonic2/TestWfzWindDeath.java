package com.openggf.game.sonic2;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestWfzWindDeath {
    @Test
    void dyingInsideDoesNotSwitchToWalk() throws Exception {
        var zone = new Sonic2ZoneFeatureProvider();
        var player = new com.openggf.tests.TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x2200);
        player.setCentreY((short) 0x640);
        var wind = Sonic2ZoneFeatureProvider.class.getDeclaredMethod("updateWfzWindTunnel",
                com.openggf.sprites.playable.AbstractPlayableSprite.class);
        wind.setAccessible(true);
        wind.invoke(zone, player);
        player.setDead(true);
        player.setAnimationId(0x18);
        wind.invoke(zone, player);
        assertEquals(0x18, player.getAnimationId());
    }
}
