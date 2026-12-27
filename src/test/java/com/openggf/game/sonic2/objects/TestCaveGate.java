package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestCaveGate {
    @Test void gateIsSolidOnlyAfterAllFourClosingFrames() {
        var item = new MCZBridgeObjectInstance(new ObjectSpawn(160, 112, 0x77, 0, 0, false, 0),"gate");
        item.update(1,null);
        assertFalse(item.isSolidFor(null));
        for (int tick = 2; tick <= 16; tick++) item.update(tick, null);
        assertFalse(item.isSolidFor(null));
        item.update(17, null);
        assertTrue(item.isSolidFor(null));
    }
}
