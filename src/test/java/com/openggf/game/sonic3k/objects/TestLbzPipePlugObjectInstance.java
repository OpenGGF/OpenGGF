package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLbzPipePlugObjectInstance {
    @Test
    void brokenPiecesLoseTheHeightOfTheOriginalPlug() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            var below = spawn(120, 224);
            assertTrue(new LbzPipePlugObjectInstance(below).isWithinSolidContactBounds());
            for (boolean animated : new boolean[]{true, false}) {
                assertFalse(retiredAfterUpdate(spawn(335, 223), animated));
                assertTrue(retiredAfterUpdate(below, animated));
                assertTrue(retiredAfterUpdate(spawn(336, 80), animated));
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private boolean retiredAfterUpdate(ObjectSpawn origin, boolean animated) {
        var shard = new LbzPipePlugShardInstance(origin, animated ? 0 : 7, animated ? -1 : 1, 0, 0, animated);
        shard.update(1, null);
        return shard.isDestroyed();
    }

    private ObjectSpawn spawn(int x, int y) {
        return new ObjectSpawn(x, y, Sonic3kObjectIds.LBZ_PIPE_PLUG, 0, 0, false, 0);
    }
}
