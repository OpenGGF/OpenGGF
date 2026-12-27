package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestWhispWingCadence {
    @Test
    void eachWingFrameLastsTwoUpdatesAfterInit() {
        var camera = mock(com.openggf.camera.Camera.class);
        when(camera.getX()).thenReturn((short) 0x1400);
        when(camera.getY()).thenReturn((short) 0x260);
        var player = mock(AbstractPlayableSprite.class);
        when(player.getCentreX()).thenReturn((short) 0x14A0);
        var whisp = new WhispBadnikInstance(new ObjectSpawn(0x14E4, 0x2A5, 0x8C, 0, 0, true, 0x82A5));
        whisp.setServices(new TestObjectServices().withCamera(camera));
        whisp.update(6, player);
        for (int tick = 0; tick < 8; tick++) {
            whisp.update(7 + tick, player);
            assertEquals((tick >> 1) & 1, whisp.captureRewindState().badnikExtra().animFrame());
        }
    }
}
