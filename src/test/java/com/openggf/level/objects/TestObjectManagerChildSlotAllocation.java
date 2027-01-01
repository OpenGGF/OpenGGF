package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.SlidingSpikeObjectInstance;
import com.openggf.game.sonic2.objects.Sonic2ObjectRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.camera.Camera;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class TestObjectManagerChildSlotAllocation {

    @BeforeEach
    public void setUp() {
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    public void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void childSpawnedDuringUpdate_allocatesAfterParentSlot(boolean counterBased) {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;
        if (counterBased) manager.enableCounterBasedRespawn();

        ParentObject parent = new ParentObject(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 40);

        manager.update(0, null, null, 1);

        assertNotNull(parent.child);
        assertTrue(parent.child.getSlotIndex() > parent.getSlotIndex());
        assertFalse(parent.childWaitsForNextPass,
                "a child in a later SST slot remains executable in the current pass");
        assertEquals(1, parent.child.updateCount);
    }

    @Test
    public void childOptingOutOfSameFrameUpdate_waitsUntilNextFrameButSkipsTouch() {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;

        OptOutParentObject parent =
                new OptOutParentObject(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 40);

        manager.update(0, null, null, 1);

        assertNotNull(parent.child);
        assertTrue(parent.child.getSlotIndex() > parent.getSlotIndex());
        assertEquals(0, parent.child.updateCount);
        assertTrue(parent.child.isSkipTouchThisFrame());

        manager.update(0, null, null, 2);

        assertEquals(1, parent.child.updateCount);
    }

    @Test
    public void childSpawnedAfterLastSlot_isDiscardedLikeAllocateObjectAfterCurrentFailure() {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;

        ParentObject parent = new ParentObject(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 127);

        manager.update(0, null, null, 1);

        assertNotNull(parent.child, "the Java factory still constructs before manager insertion");
        assertEquals(-1, parent.child.getSlotIndex(),
                "AllocateObjectAfterCurrent has no slot after the final SST entry");
        assertTrue(parent.child.isDestroyed(),
                "ROM allocation failure leaves no live child object");
        assertEquals(0, parent.child.updateCount,
                "slotless overflow children must not execute through the fallback loop");
    }

    @Test
    void slidingSpikeInTheLastSlotRewindsWithoutAChild() {
        var manager = new StubObjectServices().withIsolatedObjectManager().objectManager();
        var spike = new SlidingSpikeObjectInstance(new ObjectSpawn(
                160, 96, Sonic2ObjectIds.SLIDING_SPIKE, 6, 0, false, 96), "SlidingSpike");
        int last = manager.getLastDynamicSlotExclusive() - 1;
        manager.addDynamicObjectAtSlot(spike, last);
        spike.update(1, null);

        var rewind = manager.rewindSnapshottable();
        var before = rewind.capture();
        manager.removeDynamicObject(spike);
        rewind.restore(before);
        assertEquals(java.util.Map.of(last, Sonic2ObjectIds.SLIDING_SPIKE), manager.occupiedDynamicSlotIds());
    }

    @Test
    public void independentSiblingUsesAfterCurrentOrderingAndDoesNotCascadeWithAllocator() {
        ManagerFixture fixture = newManagerFixture();
        SiblingParentObject parent = new SiblingParentObject(
                new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        fixture.manager().addDynamicObjectAtSlot(parent, 40);

        fixture.manager().update(0, null, null, 1);

        assertNotNull(parent.sibling);
        assertTrue(parent.sibling.getSlotIndex() > parent.getSlotIndex());
        assertEquals(1, parent.sibling.updateCount,
                "AllocateObjectAfterCurrent sibling executes later in the same frame");

        parent.setDestroyed(true);
        fixture.manager().update(0, null, null, 2);

        assertFalse(parent.sibling.isDestroyed(),
                "independent sibling has no allocator lifetime cascade");
        assertEquals(2, parent.sibling.updateCount);
    }

    @Test
    public void independentSiblingAtLastSlotFailsAllocationAndProbeConstructionDoesNotRegister() {
        ManagerFixture fixture = newManagerFixture();
        SiblingParentObject parent = new SiblingParentObject(
                new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        fixture.manager().addDynamicObjectAtSlot(parent, 127);

        fixture.manager().update(0, null, null, 1);

        assertEquals(-1, parent.sibling.getSlotIndex());
        assertTrue(parent.sibling.isDestroyed());
        assertEquals(0, parent.sibling.updateCount);

        ObjectManager manager = mock(ObjectManager.class);
        SiblingParentObject probeParent = new SiblingParentObject(
                new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        probeParent.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return manager;
            }
        });
        ObjectConstructionContext.withProbeConstruction(probeParent::spawnSibling);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void childSpawnedWithFindFreeObj_usesLowestFreeSlotAndWaitsUntilNextFrame(boolean counterBased) {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;
        if (counterBased) manager.enableCounterBasedRespawn();

        FindFreeParentObject parent =
                new FindFreeParentObject(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 40);

        manager.update(0, null, null, 1);

        assertNotNull(parent.child);
        assertEquals(32, parent.child.getSlotIndex());
        assertTrue(parent.child.getSlotIndex() < parent.getSlotIndex());
        assertTrue(parent.childWaitsForNextPass,
                "a first-free child behind the live SST cursor waits for the next pass");
        assertEquals(0, parent.child.updateCount,
                "FindFreeObj child in an earlier slot should not run again this frame");

        manager.update(0, null, null, 2);

        assertEquals(1, parent.child.updateCount);
    }

    @Test
    public void childSpawnedWithFindFreeObj_usesSonic2DynamicSlotBase() {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), new Sonic2ObjectRegistry(), 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;

        FindFreeParentObject parent =
                new FindFreeParentObject(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 40);

        manager.update(0, null, null, 1);

        assertNotNull(parent.child);
        assertEquals(16, parent.child.getSlotIndex(),
                "Sonic 2 FindFreeObj should start allocating at dynamic slot 0x10");
    }

    @Test
    public void reservedSlotChildrenPersistAfterParentInit() {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.isVerticalWrapEnabled()).thenReturn(false);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;

        ReservedParentObject parent =
                new ReservedParentObject(new ObjectSpawn(0x100, 0x100, 0x25, 0x12, 0, false, 0));
        manager.addDynamicObjectAtSlot(parent, 40);
        manager.allocateChildSlots(parent.getSpawn(), 2);

        manager.update(0, null, null, 1);

        assertEquals(List.of(32, 33), parent.spawnedChildSlots(),
                "reserved children should consume the next free reserved slots");
        assertFalse(manager.getActiveObjects().stream()
                        .filter(ReservedChildObject.class::isInstance)
                        .collect(Collectors.toList())
                        .isEmpty(),
                "reserved children should remain in the live object set after insertion");

        manager.update(0, null, null, 2);

        List<ReservedChildObject> children = manager.getActiveObjects().stream()
                .filter(ReservedChildObject.class::isInstance)
                .map(ReservedChildObject.class::cast)
                .collect(Collectors.toList());
        assertEquals(2, children.size(), "reserved children should still exist on the next frame");
        assertEquals(List.of(32, 33), children.stream()
                .map(ReservedChildObject::getSlotIndex)
                .sorted()
                .toList());
    }

    private static final class ParentObject extends AbstractObjectInstance {
        private ChildObject child;
        private boolean childWaitsForNextPass;

        private ParentObject(ObjectSpawn spawn) {
            super(spawn, "Parent");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (child == null) {
                child = spawnChild(() -> new ChildObject(buildSpawnAt(spawn.x(), spawn.y())));
                childWaitsForNextPass = services().objectManager()
                        .reservedSlotWaitsForNextObjectPass(child.getSlotIndex());
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class SiblingParentObject extends AbstractObjectInstance {
        private ChildObject sibling;

        private SiblingParentObject(ObjectSpawn spawn) {
            super(spawn, "SiblingParent");
        }

        private ChildObject spawnSibling() {
            return spawnAfterCurrentSibling(
                    () -> new ChildObject(buildSpawnAt(spawn.x(), spawn.y())));
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (sibling == null) {
                sibling = spawnSibling();
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static ManagerFixture newManagerFixture() {
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        when(camera.getY()).thenReturn((short) 0);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        ObjectManager manager = new ObjectManager(
                List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;
        return new ManagerFixture(manager);
    }

    private record ManagerFixture(ObjectManager manager) {
    }

    private static final class ChildObject extends AbstractObjectInstance {
        private int updateCount;

        private ChildObject(ObjectSpawn spawn) {
            super(spawn, "Child");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updateCount++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class OptOutParentObject extends AbstractObjectInstance {
        private OptOutChildObject child;

        private OptOutParentObject(ObjectSpawn spawn) {
            super(spawn, "OptOutParent");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (child == null) {
                child = spawnChild(() -> new OptOutChildObject(buildSpawnAt(spawn.x(), spawn.y())));
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class OptOutChildObject extends AbstractObjectInstance {
        private int updateCount;

        private OptOutChildObject(ObjectSpawn spawn) {
            super(spawn, "OptOutChild");
        }

        @Override
        protected boolean skipsSameFrameUpdateAfterSpawn() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updateCount++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class FindFreeParentObject extends AbstractObjectInstance {
        private FindFreeChildObject child;
        private boolean childWaitsForNextPass;

        private FindFreeParentObject(ObjectSpawn spawn) {
            super(spawn, "FindFreeParent");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (child == null) {
                child = spawnFreeChild(() -> new FindFreeChildObject(buildSpawnAt(spawn.x(), spawn.y())));
                childWaitsForNextPass = services().objectManager()
                        .reservedSlotWaitsForNextObjectPass(child.getSlotIndex());
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class FindFreeChildObject extends AbstractObjectInstance {
        private int updateCount;

        private FindFreeChildObject(ObjectSpawn spawn) {
            super(spawn, "FindFreeChild");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updateCount++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class ReservedParentObject extends AbstractObjectInstance {
        private final java.util.List<ReservedChildObject> children = new java.util.ArrayList<>();

        private ReservedParentObject(ObjectSpawn spawn) {
            super(spawn, "ReservedParent");
        }

        @Override
        public int getReservedChildSlotCount() {
            return 2;
        }

        @Override
        public boolean needsPreAllocatedChildSlots() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!children.isEmpty()) {
                return;
            }
            ObjectManager manager = services().objectManager();
            for (int i = 0; i < 2; i++) {
                ReservedChildObject child =
                        new ReservedChildObject(buildSpawnAt(spawn.x() + ((i + 1) * 0x10), spawn.y()));
                manager.addDynamicObjectToReservedSlot(child, spawn, i);
                children.add(child);
            }
        }

        private java.util.List<Integer> spawnedChildSlots() {
            return children.stream().map(ReservedChildObject::getSlotIndex).sorted().toList();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class ReservedChildObject extends AbstractObjectInstance {
        private ReservedChildObject(ObjectSpawn spawn) {
            super(spawn, "ReservedChild");
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
