package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.graphics.GLCommand;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestSonic2ReturningPlacement {
    private static ObjectSpawn entry(int index, int x, boolean saved) {
        return new ObjectSpawn(x, 0x0100, 0x9A, 0x16, 0, saved, saved ? 0x8100 : 0x0100, index);
    }

    // Keep the moving owner in range after its layout X has fallen behind the cursor.
    private static final class MovingOwner extends AbstractObjectInstance {
        MovingOwner(ObjectSpawn spawn) { super(spawn, "MovingOwner"); }
        @Override public int getX() { return 0x0200; }
        @Override public int getOutOfRangeReferenceX() { return getX(); }
        @Override public void appendRenderCommands(List<GLCommand> commands) {}
    }

    private static ObjectManager start(int x, ObjectSpawn... entries) {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.resetState();
        var registry = new ObjectRegistry() {
            @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_2; }
            @Override public ObjectWindowingStrategy objectWindowingStrategy() { return S2ObjectWindowing.INSTANCE; }
            @Override public ObjectInstance create(ObjectSpawn spawn) { return new MovingOwner(spawn); }
            @Override public String getPrimaryName(int id) { return "MovingOwner"; }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) {}
        };
        var manager = new ObjectManager(List.of(entries), registry, 0, null, null, null, camera,
                new StubObjectServices() {
                    @Override public Camera camera() { return camera; }
                });
        ObjectManagerInternalAccess.configureStoredLayoutOrder(manager, new Sonic2GameModule(), null, 0);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.reset(x);
        return manager;
    }

    @Test
    void reverseScanAllocatesUntrackedEntriesInReverseStoredOrderOncePerCrossing() {
        var edge = entry(0, 0x100, false);
        var loose = entry(1, 0x120, false);
        var saved = entry(2, 0x128, true);
        var twin = entry(3, 0x128, false);
        var manager = start(0, edge, loose, saved, twin);
        var originals = List.copyOf(manager.getActiveObjects());
        assertEquals(4, originals.size());
        manager.postCameraPlacementUpdate(0x200);
        manager.update(0x200, null, List.of(), 1);
        assertTrue(manager.getActiveObjects().containsAll(originals));
        manager.postCameraPlacementUpdate(0x180);
        assertEquals(6, manager.getActiveObjects().size());
        assertEquals(twin, manager.currentNativeSstOwner(20).getSpawn());
        assertEquals(loose, manager.currentNativeSstOwner(21).getSpawn());
        manager.postCameraPlacementUpdate(0x180);
        manager.update(0x180, null, List.of(), 2);
        assertEquals(6, manager.getActiveObjects().size(), "post-camera and next object pass share one cursor");
        manager.postCameraPlacementUpdate(0x100);
        assertEquals(edge, manager.currentNativeSstOwner(22).getSpawn(), "equality waited for the next chunk");
    }

    @Test
    void retiringEitherOccurrenceAndRewindingPreserveTheOtherSlot() {
        var loose = entry(0, 0x120, false);
        var manager = start(0, loose);
        manager.postCameraPlacementUpdate(0x200);
        manager.postCameraPlacementUpdate(0x180);
        var original = (MovingOwner) manager.currentNativeSstOwner(16);
        var copy = (MovingOwner) manager.currentNativeSstOwner(17);
        assertNotNull(copy);
        assertNotSame(original.getSpawn(), copy.getSpawn());
        var rewind = manager.rewindSnapshottable();
        var both = rewind.capture();
        copy.setDestroyed(true);
        manager.update(0x180, null, List.of(), 1);
        assertEquals(List.of(original), List.copyOf(manager.getActiveObjects()));
        assertFalse(manager.placement.isNoncanonicalOccurrence(copy.getSpawn()));

        rewind.restore(both);
        var restored = manager.currentNativeSstOwner(17);
        assertTrue(manager.usesOccurrenceSolidStateKey(restored));
        assertEquals(0, manager.placement.getSpawnIndex(restored.getSpawn()));
        ((MovingOwner) manager.currentNativeSstOwner(16)).setDestroyed(true);
        manager.update(0x180, null, List.of(), 1);
        assertEquals(List.of(restored), List.copyOf(manager.getActiveObjects()));
        manager.postCameraPlacementUpdate(0x200);
        manager.postCameraPlacementUpdate(0x180);
        assertEquals(2, manager.getActiveObjects().size());
        assertSame(restored, manager.currentNativeSstOwner(17));
        assertSame(loose, manager.currentNativeSstOwner(16).getSpawn());
    }

    @Test
    void fullSlotTableStopsTheCursorUntilAnotherChunkIsCrossed() {
        var loose = entry(0, 0x120, false);
        var manager = start(0, loose);
        manager.postCameraPlacementUpdate(0x200);
        manager.reserveAllButNFreeSlots(0);
        manager.postCameraPlacementUpdate(0x180);
        assertEquals(1, manager.getActiveObjects().size());
        assertFalse(manager.placement.isBetweenLoadCursors(loose));
        manager.releaseSlot(17);
        manager.postCameraPlacementUpdate(0x181);
        assertEquals(1, manager.getActiveObjects().size(), "stationary coarse X skips the load pass");
        manager.postCameraPlacementUpdate(0x100);
        assertEquals(2, manager.getActiveObjects().size());
        assertEquals(loose, manager.currentNativeSstOwner(17).getSpawn());
    }

    @Test
    void fullTableKeepsTheSavedBitAndParksBeforeLaterEntries() {
        var loose = entry(0, 0x120, false);
        var saved = entry(1, 0x128, true);
        var manager = start(0x200, loose, saved);
        manager.reserveAllButNFreeSlots(0);
        manager.postCameraPlacementUpdate(0x180);
        assertTrue(manager.getActiveObjects().isEmpty());
        assertFalse(manager.placement.isBetweenLoadCursors(saved));
        manager.releaseSlot(16);
        manager.postCameraPlacementUpdate(0x100);
        assertEquals(1, manager.getActiveObjects().size());
        assertSame(loose, manager.currentNativeSstOwner(16).getSpawn());
    }

    @Test
    void fullTableOnForwardScanLeavesTheRecordEligibleAtTheNextSavedIndex() {
        var saved = entry(0, 0x280, true);
        var manager = start(0, saved);
        manager.reserveAllButNFreeSlots(0);
        manager.postCameraPlacementUpdate(0x80);
        assertTrue(manager.getActiveObjects().isEmpty());
        manager.releaseSlot(16);
        manager.postCameraPlacementUpdate(0x81);
        assertTrue(manager.getActiveObjects().isEmpty());
        manager.postCameraPlacementUpdate(0x100);
        assertNotNull(manager.currentNativeSstOwner(16));
        assertSame(saved, manager.currentNativeSstOwner(16).getSpawn());
    }

    @Test
    void positionedScanUsesTheSlotJustReleasedByARetiringChild() {
        var arriving = entry(0, 0x280, false);
        var manager = start(0, arriving);
        var child = new MovingOwner(entry(-1, 0x200, false));
        manager.addDynamicObject(child);
        manager.reserveAllButNFreeSlots(0);
        int slot = child.getSlotIndex();
        manager.update(0x80, null, List.of(), 1, false, false, false, () -> child.setDestroyed(true));
        assertNotNull(manager.currentNativeSstOwner(slot));
        assertSame(arriving, manager.currentNativeSstOwner(slot).getSpawn());
    }

    @Test
    void positionedObjectPassUsesTheSameCursorWithoutAPostCameraStep() {
        var manager = start(0, entry(0, 0x120, false));
        manager.update(0x200, null, List.of(), 1);
        manager.update(0x180, null, List.of(), 2);
        manager.postCameraPlacementUpdate(0x180);
        assertEquals(2, manager.getActiveObjects().size());
    }

    @Test
    void switchingToAnEditedLayoutRestoresSpatialLoadingWithoutLiveCopies() {
        var manager = start(0, entry(0, 0x120, false));
        ObjectManagerInternalAccess.configureStoredLayoutOrder(manager, new Sonic2GameModule(),
                org.mockito.Mockito.mock(com.openggf.level.MutableLevel.class), 0);
        manager.reset(0);
        manager.postCameraPlacementUpdate(0x200);
        manager.update(0x200, null, List.of(), 1);
        manager.postCameraPlacementUpdate(0x180);
        assertEquals(1, manager.getActiveObjects().size());
    }

    @Test
    void leftEdgeBorrowRelocationAndNegativeOriginDoNotRevisitLiveEntries() {
        var manager = start(0, entry(0, 0, false), entry(1, 1, false));
        manager.postCameraPlacementUpdate(0x100);
        manager.postCameraPlacementUpdate(0x80);
        assertEquals(3, manager.getActiveObjects().size(), "only X = 1 is strictly beyond the edge");
        manager.postCameraPlacementUpdate(0x7F);
        manager.postCameraPlacementUpdate(-1);
        manager.postCameraPlacementUpdate(0);
        manager.postCameraPlacementUpdate(0x800);
        manager.postCameraPlacementUpdate(0);
        assertEquals(3, manager.getActiveObjects().size());
    }

    @Test
    void rightEdgeIsExclusiveAndReturningForwardCanAllocateAnotherLiveEntry() {
        var manager = start(0x80, entry(0, 0x280, false));
        assertEquals(1, manager.getActiveObjects().size());
        manager.postCameraPlacementUpdate(0);
        assertEquals(1, manager.getActiveObjects().size());
        manager.postCameraPlacementUpdate(0x80);
        assertEquals(2, manager.getActiveObjects().size());
    }
}
