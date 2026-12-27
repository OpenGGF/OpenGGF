package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestGrounder {
    @Test
    void tiedHorizontalPositionFacesLeftAndEachStepLastsFourTicks() throws Exception {
        var grounder = new GrounderBadnikInstance(
                new ObjectSpawn(160, 112, 0x8E, 0, 1, false, 0), true);
        grounder.setServices(new TestObjectServices());
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 160);
        var setup = GrounderBadnikInstance.class.getDeclaredMethod("updateMovementSetup", AbstractPlayableSprite.class);
        setup.setAccessible(true);
        setup.invoke(grounder, player);
        assertEquals(ObjectVisualFacing.Basis.LEFT, grounder.nativeFacing());
        for (int i = 1; i <= 4; ++i) {
            grounder.updateAnimation(i);
            assertEquals(2, grounder.captureRewindState().badnikExtra().animFrame());
        }
        grounder.updateAnimation(5);
        assertEquals(3, grounder.captureRewindState().badnikExtra().animFrame());
        assertEquals(5, grounder.getPriorityBucket());
    }
}
