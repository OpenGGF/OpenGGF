package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class TestCapsuleDelay {
    @Test
    void openingHoldsEachPoseForFourPassesIncludingTheTriggerPass() throws Exception {
        var capsule = new EggPrisonObjectInstance(new ObjectSpawn(160, 112, 0x3E, 0, 0, false, 0), "capsule");
        capsule.setServices(new TestObjectServices().withIsolatedObjectManager());
        var player = mock(AbstractPlayableSprite.class);
        capsule.update(0, player);
        var state = EggPrisonObjectInstance.class.getDeclaredField("bodyRoutineSecondary");
        state.setAccessible(true);
        state.setInt(capsule, 2); // break delay expires on the next pass
        var frame = EggPrisonObjectInstance.class.getDeclaredField("bodyAnimFrame");
        frame.setAccessible(true);
        for (int tick = 0; tick < 18; tick++) {
            capsule.update(tick + 1, player);
            assertEquals(Math.min(3, tick / 4), frame.getInt(capsule), "opening tick " + tick);
        }
    }
}
