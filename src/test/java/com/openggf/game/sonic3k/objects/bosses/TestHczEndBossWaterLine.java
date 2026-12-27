package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.GameId;
import com.openggf.game.rewind.RewindRoundTripHarness;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestHczEndBossWaterLine {
    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void remainingBladesDriftOnePixelPerPassThroughRewind() {
        var harness = RewindRoundTripHarness.build(GameId.S3K);
        var objects = harness.objectManager();
        var boss = objects.createDynamicObject(() -> new HczEndBossInstance(
                new ObjectSpawn(0x4080, 0x770, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0)));
        var middle = objects.createDynamicObject(() -> new HczEndBossBlade(boss, 2, 27, 10));
        var top = objects.createDynamicObject(() -> new HczEndBossBlade(boss, 4, 19, 10));
        for (var blade : List.of(middle, top)) blade.update(1, null);
        boss.setBladeFireSignal(true);
        for (var blade : List.of(middle, top)) blade.update(2, null);
        boss.clearBladeFireSignal();
        for (var blade : List.of(middle, top)) blade.update(3, null);
        int direction = boss.isFacingRight() ? -1 : 1;
        int x = boss.getState().x;
        int y = boss.getState().y;
        int middleSlot = middle.getSlotIndex();
        for (int i = 1; i <= 8; i++) {
            if (i == 5) {
                harness.roundTrip();
                var blades = objects.activeObjectsOfType(HczEndBossBlade.class);
                assertEquals(2, blades.size());
                middle = blades.stream().filter(b -> b.getSlotIndex() == middleSlot).findFirst().orElseThrow();
                top = blades.stream().filter(b -> b.getSlotIndex() != middleSlot).findFirst().orElseThrow();
            }
            middle.update(3 + i, null);
            top.update(3 + i, null);
            assertEquals(x + direction * (27 + i), middle.getX());
            assertEquals(y + 10 + i, middle.getY());
            assertEquals(x + direction * (19 + i), top.getX());
            assertEquals(y + 10, top.getY());
        }
        assertEquals(3, objects.activeObjectsOfType(HczEndBossBlade.class).size());
    }

    @Test
    void onlyTheBottomChuteCreatesWaterLineChildrenAndTheyFollowItsLifetime() {
        var harness = RewindRoundTripHarness.build(GameId.S3K);
        var objects = harness.objectManager();
        var boss = objects.createDynamicObject(() -> new HczEndBossInstance(
                new ObjectSpawn(0x4080, 0x770, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0)));
        var bottom = objects.createDynamicObject(() -> new HczEndBossBladeWaterChute(boss, 0x4100, 0));
        var higher = objects.createDynamicObject(() -> new HczEndBossBladeWaterChute(boss, 0x4120, 1));
        higher.update(1, null);
        assertTrue(children(objects).isEmpty());
        bottom.update(1, null);
        var pair = children(objects);
        assertEquals(2, pair.size());
        assertTrue(pair.stream().allMatch(child -> child.getSlotIndex() > higher.getSlotIndex()));
        pair.forEach(child -> child.update(1, null));
        assertEquals(List.of(0x40FC, 0x4104), pair.stream().map(HczEndBossWaterSurfaceChild::getX).sorted().toList());
        assertTrue(pair.stream().allMatch(child -> child.getY() == bottom.getY() + 4));
        var slots = pair.stream().map(HczEndBossWaterSurfaceChild::getSlotIndex).sorted().toList();
        harness.roundTrip();
        var restored = children(objects);
        assertEquals(slots, restored.stream().map(HczEndBossWaterSurfaceChild::getSlotIndex).sorted().toList());
        var source = objects.getActiveObjects().stream()
                .filter(HczEndBossBladeWaterChute.class::isInstance).map(HczEndBossBladeWaterChute.class::cast)
                .filter(chute -> chute.getX() == 0x4100).findFirst().orElseThrow();
        assertNotSame(bottom, source);
        for (int tick = 2; tick <= 100; tick++) {
            source.update(tick, null);
            for (var child : restored) {
                child.update(tick, null);
                assertEquals(source.isDestroyed(), child.isDestroyed(), "water line at tick " + tick);
            }
            if (source.isDestroyed()) return;
        }
        fail("The debris animation never retired the chute");
    }

    private static List<HczEndBossWaterSurfaceChild> children(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(HczEndBossWaterSurfaceChild.class::isInstance)
                .map(HczEndBossWaterSurfaceChild.class::cast).toList();
    }
}
