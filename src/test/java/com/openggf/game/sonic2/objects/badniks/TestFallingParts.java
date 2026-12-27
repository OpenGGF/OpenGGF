package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestFallingParts {
    @Test
    void pincerMovesBeforeGravityOnTheTurnThatEndsHoming() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        var pincer = new SlicerPincerInstance(new ObjectSpawn(160, 112, 0xA2, 0, 0, false, 0),
                null, 160, 112, 0x100, false, 0);
        pincer.update(1, null);
        assertEquals(161, pincer.getX());
        pincer.update(2, null);
        pincer.update(3, null);
        assertEquals(112, pincer.getY());
        pincer.update(4, null);
        assertEquals(113, pincer.getY());
    }

    @Test
    void detachedClawStartsMovingOneTurnAfterParentLoss() {
        var claw = new ShellcrackerClawInstance(new ObjectSpawn(160, 112, 0x9F, 0, 0, false, 0),
                null, 160, 112, 0, false);
        int y = claw.getY();
        for (int i = 1; i <= 5; ++i) claw.update(i, null);
        assertEquals(y, claw.getY());
        claw.update(6, null);
        assertEquals(y + 1, claw.getY());
    }

    @Test
    void detachedRexonHeadUsesItsPreviousVerticalSpeed() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        var head = new RexonHeadObjectInstance(new ObjectSpawn(160, 112, 0x97, 0, 0, false, 0),
                null, 160, 112, 0, false);
        head.triggerDeathDrop();
        int y = head.getY();
        for (int i = 1; i <= 3; ++i) head.update(i, null);
        assertEquals(y, head.getY());
        head.update(4, null);
        assertEquals(y + 1, head.getY());
    }
}
