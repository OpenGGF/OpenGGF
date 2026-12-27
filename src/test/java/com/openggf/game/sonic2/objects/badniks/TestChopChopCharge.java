package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestChopChopCharge {
    @Test
    void partnerCanTriggerAndRedirectTheCharge() {
        var sonic = mock(AbstractPlayableSprite.class);
        var tails = mock(AbstractPlayableSprite.class);
        var fish = new ChopChopBadnikInstance(new ObjectSpawn(0xC80, 0x478, 0x91, 8, 0, true, 0x8478));
        fish.setServices(new TestObjectServices().withSidekicks(java.util.List.of(tails)));
        when(sonic.getCentreX()).thenReturn((short) 0xC00);
        when(sonic.getCentreY()).thenReturn((short) 0x430);
        when(tails.getCentreX()).thenReturn((short) 0xC5F);
        when(tails.getCentreY()).thenReturn((short) 0x478);
        fish.update(0, sonic);
        fish.update(1, sonic);
        when(tails.getCentreX()).thenReturn((short) 0xC8F);
        for (int tick = 2; tick <= 18; tick++) fish.update(tick, sonic);
        assertEquals(0xC7F, fish.getX());
        fish.update(19, sonic);
        assertEquals(0xC81, fish.getX());
        assertEquals(0x478, fish.getY());
    }

    @Test
    void mouthStartsOnlyAfterDetectionAndKeepsCyclingDuringCharge() {
        var sonic = mock(AbstractPlayableSprite.class);
        var fish = new ChopChopBadnikInstance(new ObjectSpawn(0xC80, 0x478, 0x91, 8, 0, true, 0x8478));
        fish.setServices(new TestObjectServices());
        when(sonic.getCentreX()).thenReturn((short) 0xC30);
        when(sonic.getCentreY()).thenReturn((short) 0x478);
        fish.update(8, sonic);
        fish.update(9, sonic);
        assertEquals(0, fish.captureRewindState().badnikExtra().animFrame());
        for (int i = 0; i < 25; i++) {
            fish.update(10 + i, sonic);
            assertEquals((i / 5) & 1, fish.captureRewindState().badnikExtra().animFrame());
        }
    }
}
