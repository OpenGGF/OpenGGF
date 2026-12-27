package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestMechaSensor {
    @Test
    void activeSensorHurtsOnTheTouchPass() {
        var boss = ObjectConstructionContext.construct(new TestObjectServices().withIsolatedObjectManager(),
                () -> new Sonic2MechaSonicInstance(new ObjectSpawn(160, 112, 0xAF, 0, 0, false, 0)));
        boss.getState().x = 160;
        boss.getState().y = 112;
        var sensor = new Sonic2MechaSonicInstance.MechaSonicTargetingSensor(boss);
        sensor.syncPositionWithParent();
        sensor.setCollisionEnabled(true);
        TestMechaSonic.checkContact(sensor);
    }
}
