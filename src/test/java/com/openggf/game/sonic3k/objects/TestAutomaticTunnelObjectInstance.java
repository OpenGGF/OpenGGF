package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestAutomaticTunnelObjectInstance {
    private static final int RESTORE_FRAME = 6;
    private static final int LAST_FRAME = 61;

    /**
     * The same side exit emits smoke in Act 1 and water in Act 2.
     * Water velocity depends on how long the controller has been running.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void sideExitExhaustMatchesUninterruptedTwinAfterDestructiveRestore(int act) {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            World reference = new World(0, act);
            World restored = new World(0, act);
            for (int frame = 0; frame <= RESTORE_FRAME; frame++) {
                reference.step(frame);
                restored.step(frame);
            }
            Class<?> emitted = act == 0 ? FireShieldDissipateInstance.class : TunnelExhaustParticleInstance.class;
            assertEquals(2, restored.activeCount(emitted), "emissions at frames 0 and 4");

            var snapshot = restored.manager.rewindSnapshottable().capture();
            for (ObjectInstance object : List.copyOf(restored.manager.getActiveObjects())) {
                restored.manager.removeDynamicObject(object);
            }
            assertTrue(restored.manager.getActiveObjects().isEmpty());
            restored.manager.rewindSnapshottable().restore(snapshot);

            assertEquals(1, restored.controls().size(), "the controller must be recreated");
            assertEquals(2, restored.activeCount(emitted), "both emitted particles must be recreated");
            assertEquals(snapshot.dynamicObjects(), restored.manager.rewindSnapshottable().capture().dynamicObjects());

            for (int frame = RESTORE_FRAME + 1; frame <= LAST_FRAME; frame++) {
                reference.step(frame);
                restored.step(frame);
                assertEquals(reference.manager.rewindSnapshottable().capture().dynamicObjects(),
                        restored.manager.rewindSnapshottable().capture().dynamicObjects(),
                        "frame " + frame);
                assertEquals(frame >= 60, restored.controls().getFirst().isDestroyed(),
                        "53 lifetime frames remain at the restore, so x $7FF0 lands on frame 60");
            }
            assertTrue(restored.activeCount(emitted) > 0, "late emissions survive their controller");
            if (act == 1) {
                assertTrue(restored.particles().size() > 2, "the restored spray keeps emitting");
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void continuousExhaustRetiresTheOldestParticleOnItsOriginalTurn() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            World world = new World(1, 1);
            for (int frame = 0; frame <= RESTORE_FRAME; frame++) world.step(frame);
            assertEquals(2, world.particles().size());
            var particle = world.particles().getFirst();
            var rewind = world.manager.rewindSnapshottable();
            var snapshot = rewind.capture();
            world.manager.setRewindInPlaceRestoreEnabledForTest(false);
            world.step(RESTORE_FRAME + 1);
            rewind.restore(snapshot);
            assertEquals(2, world.particles().size(), "restore both ages of timed exhaust");
            var first = world.particles().getFirst();
            assertNotSame(particle, first);
            // This fixture dispatches each child from the turn after its creation.
            // The first particle gets 12 turns. The second is four turns younger.
            for (int frame = RESTORE_FRAME + 1; frame < 12; frame++) {
                world.step(frame);
                assertEquals(0x100, first.getX());
            }
            world.step(12);
            assertEquals(0x7FF0, first.getX());
            assertEquals(0x100, world.particles().get(1).getX());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static final class World {
        private final ObjectManager manager;

        private World(int subtype, int act) {
            StubObjectServices services = new StubObjectServices() {
                @Override public int currentAct() { return act; }
            };
            services.withIsolatedObjectManager();
            manager = services.objectManager();
            // Subtype zero uses the horizontal spray from a leftward exit.
            manager.createDynamicObject(() -> new TunnelExhaustControlObjectInstance(
                    new ObjectSpawn(0x100, 0x80, 0, subtype, 0, false, 0), subtype, -0x1000, 0));
        }

        private long activeCount(Class<?> type) {
            return manager.getActiveObjects().stream().filter(type::isInstance).filter(o -> !o.isDestroyed()).count();
        }

        private void step(int frame) {
            for (ObjectInstance object : List.copyOf(manager.getActiveObjects())) {
                if (!object.isDestroyed()) {
                    object.update(frame, null);
                }
            }
        }

        private List<TunnelExhaustControlObjectInstance> controls() {
            return manager.getActiveObjects().stream()
                    .filter(TunnelExhaustControlObjectInstance.class::isInstance)
                    .map(TunnelExhaustControlObjectInstance.class::cast)
                    .toList();
        }

        private List<TunnelExhaustParticleInstance> particles() {
            return manager.getActiveObjects().stream()
                    .filter(TunnelExhaustParticleInstance.class::isInstance)
                    .map(TunnelExhaustParticleInstance.class::cast)
                    .toList();
        }
    }
}
