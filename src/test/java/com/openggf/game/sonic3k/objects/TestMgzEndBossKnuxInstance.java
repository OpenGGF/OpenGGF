package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameId;
import com.openggf.game.rewind.RewindRoundTripHarness;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestMgzEndBossKnuxInstance {
    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void restoredTrailRetiresWithTheRestoredDrill() {
        var harness = RewindRoundTripHarness.build(GameId.S3K);
        var objects = harness.objectManager();
        var services = objects.getObjectServices();
        var boss = ObjectConstructionContext.construct(services, () -> new MgzEndBossKnuxInstance(
                new ObjectSpawn(0x3F40, 0x80, Sonic3kObjectIds.MGZ_END_BOSS_KNUX, 0, 0, false, 0)));
        objects.addDynamicObject(boss);
        var drill = ObjectConstructionContext.construct(services, () -> new MgzEndBossKnuxDrillChild(boss));
        objects.addDynamicObject(drill);
        var part = ObjectConstructionContext.construct(services, () -> new MgzEndBossRenderChild(
                boss, MgzEndBossRenderChild.ROLE_DRILL_HEAD));
        objects.addDynamicObject(part);
        var trail = ObjectConstructionContext.construct(services, () -> new MgzEndBossKnuxDrillTrail(
                drill, drill.getX(), drill.getY(), -4, 4));
        objects.addDynamicObject(trail);
        trail.update(1, null);
        var counts = harness.countByType();

        harness.roundTrip();

        assertEquals(counts, harness.countByType());
        var restoredDrill = restored(objects, MgzEndBossKnuxDrillChild.class);
        var restoredTrail = restored(objects, MgzEndBossKnuxDrillTrail.class);
        assertNotSame(drill, restoredDrill);
        assertNotSame(trail, restoredTrail);
        assertEquals(part.role(), restored(objects, MgzEndBossRenderChild.class).role());
        assertEquals(trail.getY(), restoredTrail.getY());
        ObjectLifetimeOps.expireDynamic(drill);
        restoredTrail.update(2, null);
        assertFalse(restoredTrail.isDestroyed());
        ObjectLifetimeOps.expireDynamic(restoredDrill);
        restoredTrail.update(3, null);
        assertTrue(restoredTrail.isDestroyed());
    }

    private static <T> T restored(ObjectManager objects, Class<T> type) {
        return objects.getActiveObjects().stream().filter(type::isInstance)
                .map(type::cast).findFirst().orElseThrow();
    }
}
