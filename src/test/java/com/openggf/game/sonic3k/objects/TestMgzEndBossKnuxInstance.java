package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameId;
import com.openggf.game.rewind.RewindRoundTripHarness;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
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
    void drillFightReservesThePilotSlotAcrossRewind() {
        var harness = RewindRoundTripHarness.build(GameId.S3K);
        var objects = harness.objectManager();
        ((StubObjectServices) objects.getObjectServices())
                .withPlayerQuery(new ObjectPlayerQuery(() -> null, java.util.List::of));
        var boss = ObjectConstructionContext.construct(objects.getObjectServices(), () -> new MgzEndBossInstance(
                new ObjectSpawn(0x3F40, 0x80, Sonic3kObjectIds.MGZ_END_BOSS, 0, 0, false, 0)));
        objects.addDynamicObject(boss);
        boss.update(1, null);

        var parts = drillParts(objects);
        // loc_6C354 creates the pod and four body parts. The ship, angled
        // drill and both lower units then each create one child.
        assertEquals(9, parts.size());
        assertEquals(MgzEndBossRenderChild.ROLE_POD, parts.getFirst().role());
        assertEquals(boss.getSlotIndex() + 1, parts.getFirst().getSlotIndex());
        var pilot = parts.get(5);
        assertEquals(MgzEndBossRenderChild.ROLE_PILOT, pilot.role());
        assertEquals(boss.getSlotIndex() + 6, pilot.getSlotIndex());
        assertEquals(5, pilot.getPriorityBucket());
        assertEquals(boss.getSlotIndex() + 9, parts.getLast().getSlotIndex());
        var slots = parts.stream().map(part -> java.util.List.of(part.getSlotIndex(), part.role())).toList();

        harness.roundTrip();
        var restored = restored(objects, MgzEndBossInstance.class);
        assertNotSame(boss, restored);
        restored.update(2, null);
        assertEquals(slots, drillParts(objects).stream()
                .map(part -> java.util.List.of(part.getSlotIndex(), part.role())).toList());
    }

    private static java.util.List<MgzEndBossRenderChild> drillParts(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(MgzEndBossRenderChild.class::isInstance)
                .map(MgzEndBossRenderChild.class::cast)
                .sorted(java.util.Comparator.comparingInt(MgzEndBossRenderChild::getSlotIndex)).toList();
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
