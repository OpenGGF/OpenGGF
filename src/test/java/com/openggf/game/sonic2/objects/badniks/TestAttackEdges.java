package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestAttackEdges {
    @Test
    void rightFacingSlicerStartsWindupOnEitherNegativeEdge() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        for (int[] offset : new int[][] {{128, 0}, {32, 64}}) {
            var slicer = new SlicerBadnikInstance(
                    new ObjectSpawn(80, 80, 0xA1, 0x28, 1, true, 0xA050));
            player.setCentreX((short) (80 + offset[0]));
            player.setCentreY((short) (80 + offset[1]));
            slicer.update(1, player);
            slicer.update(2, player);
            assertEquals(3, slicer.captureRewindState().badnikExtra().animFrame());
        }
    }

    @Test
    void cluckerAcceptsOnlyTheRightHandLimit() {
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        for (int offset : new int[] {-128, 128}) {
            var bird = new CluckerBadnikInstance(
                    new ObjectSpawn(0xA10, 0x620, 0xAE, 0x44, 0, true, 0x8620));
            player.setCentreX((short) (0xA10 + offset));
            for (int tick = 1; tick <= 20; tick++) bird.update(tick, player);
            assertEquals(offset > 0 ? 6 : 0, bird.getCollisionFlags());
        }
    }
}
