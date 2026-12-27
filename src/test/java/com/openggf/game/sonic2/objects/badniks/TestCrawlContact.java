package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestCrawlContact {
    private final TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);

    private CrawlBadnikInstance walkingEnemy() {
        var enemy = new CrawlBadnikInstance(new ObjectSpawn(160, 112, 0xC8, 0, 1, false, 0));
        enemy.setServices(new TestObjectServices());
        player.setCentreY((short) 112);
        enemy.updateMovement(1, player);
        return enemy;
    }

    @Test
    void rightEdgeEntersAttackAndNextContactKeepsItsPose() {
        var enemy = walkingEnemy();
        player.setCentreX((short) 224);
        enemy.updateMovement(2, player);
        assertEquals(0xD7, enemy.getCollisionFlags());
        player.setCentreX((short) 160);
        enemy.updateMovement(3, player);
        assertEquals(0x97, enemy.getCollisionFlags());
        assertEquals(1, enemy.captureRewindState().badnikExtra().animFrame());
    }

    @Test
    void eachWalkingFrameLastsTwentyPasses() {
        var enemy = walkingEnemy();
        player.setCentreX((short) 96);
        for (int tick = 2; tick <= 21; tick++) enemy.updateMovement(tick, player);
        assertEquals(0, enemy.captureRewindState().badnikExtra().animFrame());
        enemy.updateMovement(22, player);
        assertEquals(1, enemy.captureRewindState().badnikExtra().animFrame());
    }
}
