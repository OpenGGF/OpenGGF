package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCluckerRise {
    @Test
    void riseTerminatorShowsTheGunBeforeTheShootingScriptStarts() {
        var bird = new CluckerBadnikInstance(new ObjectSpawn(
                0xA10, 0x620, 0xAE, 0x44, 0, true, 0x8620));
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x9C0);
        bird.update(1, player);
        for (int tick = 2; tick <= 17; tick++) bird.update(tick, player);
        assertEquals(0, bird.getCollisionFlags());
        assertEquals(7, bird.captureRewindState().badnikExtra().animFrame());
        for (int tick = 18; tick <= 21; tick++) {
            bird.update(tick, player);
            assertEquals(6, bird.getCollisionFlags());
            assertEquals(tick == 21 ? 9 : 8, bird.captureRewindState().badnikExtra().animFrame());
        }
    }
}
