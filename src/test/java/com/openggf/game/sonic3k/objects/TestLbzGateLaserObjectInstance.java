package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLbzGateLaserObjectInstance {
    /**
     * Both falling halves from {@code sub_293D0} must come back from a restore that
     * has lost the live instances, still mid-fall and with the hurt half still
     * publishing its touch entry, then fall and warp away on the same frames.
     */
    @Test
    void fallingBeamsComeBackFromDestructiveRestoreMidFall() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            StubObjectServices services = new StubObjectServices().withIsolatedObjectManager();
            ObjectManager manager = services.objectManager();
            // Subtype $02: target y_pos = $80 + ($2 << 3) = $90, four frames of fall.
            LbzGateLaserObjectInstance laser = manager.createDynamicObject(() -> new LbzGateLaserObjectInstance(
                    new ObjectSpawn(0x100, 0x80, Sonic3kObjectIds.LBZ_GATE_LASER, 0x02, 0, false, 0)));
            laser.update(0, null);
            List<LbzGateLaserBeamInstance> live = beams(manager);
            assertEquals(2, live.size(), "loc_29386 allocates the safe and the hurt half");
            for (int frame = 1; frame <= 2; frame++) {
                for (LbzGateLaserBeamInstance beam : live) {
                    beam.update(frame, null);
                }
            }
            LbzGateLaserBeamInstance liveHurt = live.get(1);
            assertEquals(0x88, liveHurt.getY());
            assertTrue(liveHurt.publishesTouchResponseListEntryThisFrame());

            var snapshot = manager.rewindSnapshottable().capture();
            live.forEach(manager::removeDynamicObject);
            assertTrue(beams(manager).isEmpty());
            manager.rewindSnapshottable().restore(snapshot);

            List<LbzGateLaserBeamInstance> restored = beams(manager);
            assertEquals(2, restored.size(), "both captured halves must be recreated");
            for (int i = 0; i < 2; i++) {
                LbzGateLaserBeamInstance before = live.get(i);
                LbzGateLaserBeamInstance after = restored.get(i);
                assertNotSame(before, after);
                assertBeamEquals(before, after);
            }
            assertTrue(restored.get(1).publishesTouchResponseListEntryThisFrame());
            assertFalse(restored.get(0).publishesTouchResponseListEntryThisFrame());
            assertEquals(1, restored.get(1).getPriorityBucket(), "the hurt half keeps priority $80");

            // Old y_pos $90 reaches target on frame 5; the warp lands on that update.
            for (int frame = 3; frame <= 6; frame++) {
                for (int i = 0; i < 2; i++) {
                    live.get(i).update(frame, null);
                    restored.get(i).update(frame, null);
                    assertBeamEquals(live.get(i), restored.get(i));
                }
            }
            assertEquals(0x7FF0, restored.get(1).getX());
            assertEquals(0, restored.get(1).getCollisionFlags());
            assertFalse(restored.get(1).publishesTouchResponseListEntryThisFrame());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static void assertBeamEquals(LbzGateLaserBeamInstance expected, LbzGateLaserBeamInstance actual) {
        assertEquals(expected.getX(), actual.getX(), "x_pos");
        assertEquals(expected.getY(), actual.getY(), "y_pos");
        assertEquals(expected.targetYForTesting(), actual.targetYForTesting(), "target y_pos");
        assertEquals(expected.mappingFrameForTesting(), actual.mappingFrameForTesting(), "mapping_frame");
        assertEquals(expected.renderFlagsForTesting(), actual.renderFlagsForTesting(), "render_flags");
        assertEquals(expected.getCollisionFlags(), actual.getCollisionFlags(), "collision_flags");
        assertEquals(expected.getPriorityBucket(), actual.getPriorityBucket(), "priority");
    }

    private static List<LbzGateLaserBeamInstance> beams(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(LbzGateLaserBeamInstance.class::isInstance)
                .map(LbzGateLaserBeamInstance.class::cast)
                .sorted(Comparator.comparingInt(LbzGateLaserBeamInstance::mappingFrameForTesting))
                .toList();
    }
}
