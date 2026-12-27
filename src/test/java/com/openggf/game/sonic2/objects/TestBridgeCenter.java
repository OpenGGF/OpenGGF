package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.ButtonVineTriggerManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestBridgeCenter {
    @Test
    void invertedLeftMovingBridgeEndsOnTheRightOfItsPivot() {
        var before = ButtonVineTriggerManager.snapshot();
        try {
            var bridge = new MCZDrawbridgeObjectInstance(
                    new ObjectSpawn(160, 112, 0x81, 0, 3, false, 0), "bridge");
            bridge.setServices(new TestObjectServices().withIsolatedObjectManager());
            ButtonVineTriggerManager.setTrigger(0, true);
            bridge.update(0, null);
            int early = bridge.getX();
            for (int tick = 1; tick <= 64; tick++) bridge.update(tick, null);
            assertAll(() -> assertEquals(160, early), () -> assertEquals(232, bridge.getX()));
        } finally {
            ButtonVineTriggerManager.restore(before);
        }
    }
}
