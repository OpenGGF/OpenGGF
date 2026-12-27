package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestAsteronAnimation {
    @Test
    void centreFlashStartsOnTheThirdMovement() {
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x130);
        player.setCentreY((short) 0x140);
        var star = new AsteronBadnikInstance(
                new ObjectSpawn(0x160, 0x140, 0xA4, 0x2E, 0, true, 0));
        star.update(1, player);
        for (int tick = 2; tick <= 9; tick++) {
            star.update(tick, player);
            int expected = tick == 5 || tick == 6 || tick == 9 ? 1 : 0;
            assertEquals(expected, star.captureRewindState().badnikExtra().animFrame(), "tick " + tick);
        }
    }
}
