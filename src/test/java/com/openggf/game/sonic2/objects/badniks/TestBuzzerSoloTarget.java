package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestBuzzerSoloTarget {
    @Test
    void oddTickWithNoPartnerDoesNotStartShooting() {
        var player = mock(AbstractPlayableSprite.class);
        var buzzer = new BuzzerBadnikInstance(new ObjectSpawn(0x330, 0x1F8, 0x4B, 0, 1, true, 0x91F8));
        buzzer.setServices(new TestObjectServices());
        when(player.getCentreX()).thenReturn((short) 0x35C);
        buzzer.update(0, player);
        buzzer.update(1, player);
        buzzer.update(2, player);
        assertEquals(0x332, buzzer.getX());
        buzzer.update(3, player);
        assertEquals(0x332, buzzer.getX());
    }
}
