package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestWfzPlatformSpin {
    @Test
    void resumesMidPictureAndLoopsOnPlatformUpdates() {
        var services = new TestObjectServices();
        var boss = ObjectConstructionContext.construct(services, () -> new Sonic2WFZBossInstance(
                new ObjectSpawn(0x2900, 0x420, Sonic2ObjectIds.WFZ_BOSS, 0x92, 0, false, 0)));
        boss.setServices(services);
        var platform = ObjectConstructionContext.construct(services,
                () -> new Sonic2WFZBossInstance.WFZFloatingPlatform(boss, boss.getX(), boss.getY()));
        platform.setServices(services);
        platform.update(1, null); // Load
        for (int i = 0; i < 7; i++) {
            platform.update(i + 2, null);
            assertEquals(7 + i / 4, platform.platformFrame());
        }
        var saved = platform.captureRewindState();
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 7; i < 24; i++) {
                platform.update(i + 2, null);
                assertEquals(7 + (i / 4) % 5, platform.platformFrame());
            }
            platform.restoreRewindState(saved);
        }
    }
}
