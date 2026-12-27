package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.objects.HCZSnakeBlocksObjectInstance;
import com.openggf.graphics.GLCommand;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestObjectManagerVerticalPlacement {

    @Test
    void snakeCoarseCullReleasesPlacementForCameraReturnAndRewind() {
        var nativeViewport = mock(SonicConfigurationService.class);
        when(nativeViewport.getShort(SonicConfiguration.SCREEN_WIDTH_PIXELS)).thenReturn((short) 320);
        when(nativeViewport.getShort(SonicConfiguration.SCREEN_HEIGHT_PIXELS)).thenReturn((short) 224);
        Camera camera = new Camera(nativeViewport);
        camera.setMinY((short) 0);
        camera.setX((short) 0x2800);
        camera.setY((short) 0x0600);
        ObjectSpawn spawn = new ObjectSpawn(0x2848, 0x0738, 0x67, 0xD8, 1,
                false, 0x2738, 0);
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn entry) {
                return new HCZSnakeBlocksObjectInstance(entry);
            }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "HCZSnakeBlocks"; }
            @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_3K; }
        };
        ObjectManager manager = new ObjectManager(List.of(spawn), registry, -1, null, null,
                null, camera, new StubObjectServices() {
                    @Override public Camera camera() { return camera; }
                });
        manager.enableExecThenLoadPlacement();
        manager.enablePermanentDestroyLatch();
        manager.reset(0x2800);
        var original = assertInstanceOf(HCZSnakeBlocksObjectInstance.class,
                manager.getActiveObjects().iterator().next());
        assertEquals(1, manager.getActiveObjects().size());

        // The native saved base remains on the allowed $280 fringe, while
        // this right-edge phase animates into the next $300 bucket. A second
        // generic current-X cull must not override the object's base-X check.
        camera.setX((short) 0x2600);
        manager.update(0x2600, null, List.of(), 0, false);
        assertEquals(0x2888, original.getX(), "actual right-edge motion phase");
        assertFalse(original.isDestroyed(), "the native saved-base predicate still admits this object");
        assertEquals(1, manager.getActiveObjects().size(), "animated X must not add a second lifetime gate");
        assertTrue(manager.getActiveObjects().contains(original));
        assertEquals(1, manager.getAllocatedSlotCount());

        ObjectManagerInternalAccess.writeSpawnLowBits(manager, spawn, 0xFF, 0x25);
        // ExecuteObjects runs the object's own coarse cull before Load_Sprites.
        // HCZSnakeBlocks_DeleteAndClearRespawn clears bit7 before deleting
        // (sonic3k.asm:50957-50964), so this is not a permanent destruction.
        camera.setX((short) 0x2B80);
        manager.update(0x2B80, null, List.of(), 1, false);
        assertTrue(original.isDestroyed(), "the real snake's coarse cull must execute");
        assertEquals(0, manager.getAllocatedSlotCount(), "the retired SST slot is released");
        assertTrue(manager.getActiveObjects().isEmpty());
        assertFalse(BitSet.valueOf(manager.capturePersistentRespawn().destroyedInWindowBits()).get(0),
                "offscreen retirement must not latch the layout entry as permanently destroyed");
        var unloaded = manager.rewindSnapshottable().capture();

        int expectedX = 0, expectedY = 0, expectedSlot = -1;
        ObjectInstance previous = original;
        for (int cycle = 0; cycle < 3; cycle++) {
            if (cycle > 0) {
                camera.setX((short) 0x2B80);
                manager.rewindSnapshottable().restore(unloaded);
                assertTrue(manager.getActiveObjects().isEmpty(), "restored post-cull boundary");
            }
            camera.setX((short) 0x2800);
            manager.update(0x2800, null, List.of(), 2, false);
            manager.update(0x2800, null, List.of(), 3, false);
            assertEquals(1, manager.getActiveObjects().size(), "camera return reloads exactly one snake");
            var returned = assertInstanceOf(HCZSnakeBlocksObjectInstance.class,
                    manager.getActiveObjects().iterator().next());
            assertNotSame(original, returned);
            assertNotSame(previous, returned, "the layout gets a fresh live instance");
            assertEquals(0x25, ObjectManagerInternalAccess.readSpawnLowBits(manager, spawn));
            ObjectManagerInternalAccess.writeSpawnLowBits(manager, spawn, 0x0F, 0);
            assertEquals(0x20, ObjectManagerInternalAccess.readSpawnLowBits(manager, spawn));
            assertFalse(returned.isDestroyed());
            assertTrue(returned.getSlotIndex() >= 0);
            if (cycle == 0) {
                expectedX = returned.getX(); expectedY = returned.getY(); expectedSlot = returned.getSlotIndex();
            } else {
                assertEquals(expectedX, returned.getX(), "restored motion phase X");
                assertEquals(expectedY, returned.getY(), "restored motion phase Y");
                assertEquals(expectedSlot, returned.getSlotIndex(), "restored native allocation order");
            }
            previous = returned;
        }
    }

    @Test
    void nonCounterPlacementDefersObjectUntilCameraYWindowIncludesSpawn() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setY((short) 0x0923);

        ObjectSpawn spawn = new ObjectSpawn(0x17C0, 0x0860, 0x41, 0, 0, false, 0x0860);
        ObjectManager manager = new ObjectManager(
                List.of(spawn),
                new TestRegistry(),
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });

        manager.reset(0x186B);
        assertEquals(0, manager.getActiveObjects().size());

        camera.setY((short) 0x08F6);
        manager.update(0x181F, null, List.of(), 0, false);

        assertEquals(1, manager.getActiveObjects().size());
    }

    @Test
    void signedRawYWordBypassesVerticalFilterLikeRom() {
        ObjectSpawn alwaysLoad = new ObjectSpawn(0x17C0, 0x0860, 0x41, 0, 0, false, 0x8860);
        ObjectSpawn gated = new ObjectSpawn(0x17C0, 0x0860, 0x41, 0, 0, false, 0x0860);

        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(alwaysLoad, 0x0923, 0));
        assertFalse(ObjectManager.isNonCounterSpawnVerticallyEligible(gated, 0x0923, 0));
        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(gated, 0x08F6, 0));
    }

    @Test
    void negativeCameraMinYStillAppliesNonWrappingVerticalBand() {
        ObjectSpawn mgzBridge = new ObjectSpawn(0x04F0, 0x0834, 0x0F, 0x12, 0, false, 0x0834);

        assertFalse(ObjectManager.isNonCounterSpawnVerticallyEligible(mgzBridge, 0x045D, 0xFF00, 0x1000));
        assertFalse(ObjectManager.isNonCounterSpawnVerticallyEligible(mgzBridge, 0x0602, 0xFF00, 0x1000));
        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(mgzBridge, 0x06B0, 0xFF00, 0x1000));
    }

    @Test
    void negativeCameraMinYUsesSplitBandOnlyAcrossWrapBoundary() {
        ObjectSpawn nearTop = new ObjectSpawn(0x04F0, 0x0180, 0x0F, 0, 0, false, 0x0180);
        ObjectSpawn nearBottom = new ObjectSpawn(0x04F0, 0x0F90, 0x0F, 0, 0, false, 0x0F90);
        ObjectSpawn middle = new ObjectSpawn(0x04F0, 0x0834, 0x0F, 0, 0, false, 0x0834);

        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(nearTop, 0x0040, 0xFF00, 0x1000));
        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(nearBottom, 0x0040, 0xFF00, 0x1000));
        assertFalse(ObjectManager.isNonCounterSpawnVerticallyEligible(middle, 0x0040, 0xFF00, 0x1000));
    }

    @Test
    void negativeWrappedCameraYUsesSixteenBitCoarseBand() {
        // SOZ2 wraps at $800 with Camera_Y_pos=$FF09: d3=$FE80 is negative, so loc_1B7F2 masks
        // it to $680 and loc_1BA40 loads the breakable rock at y=$770 (soz_completerun row 43202).
        ObjectSpawn rock = new ObjectSpawn(0x1EC0, 0x0770, 0x44, 0, 0, false, 0x0770);
        ObjectSpawn middle = new ObjectSpawn(0x1EC0, 0x0400, 0x44, 0, 0, false, 0x0400);

        assertTrue(ObjectManager.isNonCounterSpawnVerticallyEligible(rock, (short) 0xFF09, 0xFF00, 0x800));
        assertFalse(ObjectManager.isNonCounterSpawnVerticallyEligible(middle, (short) 0xFF09, 0xFF00, 0x800));
    }

    @Test
    void s3kCursorLoadsNewXPassEntriesBeforeDeferredYPassEntries() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn deferredLowX = new ObjectSpawn(0x0200, 0x0280, 0x41, 0, 0, false, 0x0280);
        ObjectSpawn newlyEnteredHighX = new ObjectSpawn(0x02C0, 0x0100, 0x42, 0, 0, false, 0x0100);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(deferredLowX, newlyEnteredHighX),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0);
        assertEquals(0, manager.getActiveObjects().size(),
                "Low-X spawn is horizontally cursor-passed but still outside the S3K vertical load band");

        camera.setY((short) 0x0100);
        manager.update(0x0080, null, List.of(), 1, false);

        DummyObject high = registry.instances.get(newlyEnteredHighX);
        DummyObject low = registry.instances.get(deferredLowX);
        assertEquals(4, high.getSlotIndex(),
                "S3K Load_Sprites runs the new X-pass allocation before the deferred Y-pass "
                        + "(docs/skdisasm/sonic3k.asm:37640-37762)");
        assertEquals(5, low.getSlotIndex(),
                "The earlier low-X entry is created by the later Y-camera pass, after X-pass slots are consumed");
    }

    @Test
    void s3kOffscreenSelfDeleteRemainsEligibleForLaterVerticalCursorPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn spawn = new ObjectSpawn(0x0200, 0x0280, 0x71, 0x38, 0, false, 0x0280);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(spawn),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0);
        assertEquals(0, manager.getActiveObjects().size());

        camera.setY((short) 0x0100);
        manager.update(0x0080, null, List.of(), 1, false);
        DummyObject first = registry.instances.get(spawn);
        assertEquals(1, manager.getActiveObjects().size());

        first.setDestroyedByOffscreen();
        manager.update(0x0080, null, List.of(), 2, false);
        assertEquals(0, manager.getActiveObjects().size());

        camera.setY((short) 0);
        manager.update(0x0080, null, List.of(), 3, false);
        assertEquals(0, manager.getActiveObjects().size());

        camera.setY((short) 0x0100);
        manager.update(0x0080, null, List.of(), 4, false);

        assertEquals(1, manager.getActiveObjects().size(),
                "An S3K out_of_range delete clears the live respawn bit, but its layout entry remains "
                        + "inside the X-cursor range for a later Load_Sprites Y pass");
        assertNotSame(first, registry.instances.get(spawn),
                "The later Y strip must allocate a fresh SST instance for the immutable layout entry");
    }

    @Test
    void s3kGenericOutOfRangeUnloadRemainsEligibleForLaterVerticalCursorPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0x0100);

        ObjectSpawn spawn = new ObjectSpawn(0x0200, 0x0280, 0x71, 0x38, 0, false, 0x0280);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(spawn),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0);
        DummyObject first = registry.instances.get(spawn);
        assertEquals(1, manager.getActiveObjects().size());

        first.moveTo(0x1000, 0x0280);
        manager.update(0x0080, null, List.of(), 1, false);
        assertEquals(0, manager.getActiveObjects().size(),
                "The shared out_of_range tail must delete the live SST instance");

        camera.setY((short) 0);
        manager.update(0x0080, null, List.of(), 2, false);
        camera.setY((short) 0x0100);
        manager.update(0x0080, null, List.of(), 3, false);

        assertEquals(1, manager.getActiveObjects().size(),
                "S3K Load_Sprites must reconsider a cursor-owned layout entry when its Y strip re-enters");
        assertNotSame(first, registry.instances.get(spawn),
                "The later Y pass must allocate a fresh SST instance after generic out_of_range deletion");
    }

    @Test
    void s3kTwoAxisPendingLoadsSurviveRewindRestore() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn deferredLowX = new ObjectSpawn(0x0200, 0x0280, 0x41, 0, 0, false, 0x0280);
        ObjectSpawn newlyEnteredHighX = new ObjectSpawn(0x02C0, 0x0100, 0x42, 0, 0, false, 0x0100);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(deferredLowX, newlyEnteredHighX),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0);
        var snapshot = manager.rewindSnapshottable().capture();

        camera.setY((short) 0x0100);
        manager.update(0x0080, null, List.of(), 1, false);
        assertEquals(4, registry.instances.get(newlyEnteredHighX).getSlotIndex());
        assertEquals(5, registry.instances.get(deferredLowX).getSlotIndex());

        registry.instances.clear();
        manager.rewindSnapshottable().restore(snapshot);
        manager.update(0x0080, null, List.of(), 1, false);

        assertEquals(4, registry.instances.get(newlyEnteredHighX).getSlotIndex(),
                "Pending X-pass load order must rewind with ObjectManager placement state");
        assertEquals(5, registry.instances.get(deferredLowX).getSlotIndex(),
                "Deferred Y-pass membership must rewind with ObjectManager placement state");
    }

    @Test
    void s3kTwoAxisCursorRetriesPendingEntryAfterFindFreeObjFailure() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn late = new ObjectSpawn(0x02C0, 0x0100, 0x41, 0, 0, false, 0x0100);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(late),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();
        manager.reset(0);

        DummyObject firstOccupant = null;
        for (int slot = ObjectSlotLayout.SONIC_3K.firstDynamicSlot();
                slot < ObjectSlotLayout.SONIC_3K.lastDynamicSlotExclusive(); slot++) {
            DummyObject occupant = new DummyObject(null);
            manager.addDynamicObjectAtSlot(occupant, slot);
            if (firstOccupant == null) {
                firstOccupant = occupant;
            }
        }

        manager.update(0x0080, null, List.of(), 1, false);
        assertFalse(registry.instances.containsKey(late),
                "the X cursor may cross the entry while FindFreeObj has no slot");
        assertEquals(0, manager.rewindSnapshottable().capture().placement().cursorIndex(),
                "FindFreeObj failure must leave the native front cursor on the unprocessed entry");

        manager.removeDynamicObject(firstOccupant);
        manager.update(0x0080, null, List.of(), 2, false);
        assertFalse(registry.instances.containsKey(late),
                "loc_1B864 skips the X loop while Camera_X_pos_coarse is unchanged, so the "
                        + "parked Object_load_addr_front entry waits even with a free SST");
        assertEquals(0, manager.rewindSnapshottable().capture().placement().cursorIndex(),
                "same-coarse calls preserve the parked native front cursor");

        manager.update(0x0100, null, List.of(), 3, false);

        assertTrue(registry.instances.containsKey(late),
                "the next coarse-X loader pass resumes at the parked entry (loc_1B8D2-loc_1B8E8)");
        assertEquals(ObjectSlotLayout.SONIC_3K.firstDynamicSlot(),
                registry.instances.get(late).getSlotIndex());
    }

    @Test
    void s3kTwoAxisCursorParksAfterConsumingTheLastFreeSlot() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn first = new ObjectSpawn(0x02C0, 0x0100, 0x41, 0, 0, false, 0x0100);
        ObjectSpawn second = new ObjectSpawn(0x02D0, 0x0100, 0x42, 0, 0, false, 0x0100);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(first, second),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();
        manager.reset(0);

        DummyObject lastOccupant = null;
        for (int slot = ObjectSlotLayout.SONIC_3K.firstDynamicSlot() + 1;
                slot < ObjectSlotLayout.SONIC_3K.lastDynamicSlotExclusive(); slot++) {
            DummyObject occupant = new DummyObject(null);
            manager.addDynamicObjectAtSlot(occupant, slot);
            lastOccupant = occupant;
        }

        manager.update(0x0080, null, List.of(), 1, false);
        assertTrue(registry.instances.containsKey(first), "the one free SST takes the first cursor entry");
        assertFalse(registry.instances.containsKey(second),
                "CreateNewSprite4 finds no further slot, so loc_1B8E8 exits before the next entry");

        manager.removeDynamicObject(lastOccupant);
        manager.update(0x0080, null, List.of(), 2, false);
        assertFalse(registry.instances.containsKey(second), "unchanged coarse X keeps the cursor parked");
        manager.update(0x0100, null, List.of(), 3, false);
        assertTrue(registry.instances.containsKey(second), "the next coarse-X pass resumes the parked entry");
    }

    @Test
    void s3kRestoredPreLoaderBoundaryStillRunsTheInitialXPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0);

        ObjectSpawn spawn = new ObjectSpawn(0x00C0, 0x0100, 0x41, 0, 0, false, 0x0100);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(spawn),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();
        // FBZ ScreenInit-style deferral: cursors are reset, but the first
        // Load_Sprites pass (Object_load_routine 0) has not run yet.
        manager.resetForSynchronousActTransition(0);
        assertFalse(registry.instances.containsKey(spawn));
        var preLoader = manager.rewindSnapshottable().capture();

        manager.update(0, null, List.of(), 1, false);
        assertTrue(registry.instances.containsKey(spawn), "the first loader pass runs the X loop");

        manager.rewindSnapshottable().restore(preLoader);
        registry.instances.clear();
        manager.update(0, null, List.of(), 1, false);
        assertTrue(registry.instances.containsKey(spawn),
                "loc_1B7D8 writes Camera_X_pos_coarse = -1, so a replay from the restored "
                        + "pre-loader boundary must run the same initial X loop");
    }

    @Test
    void s3kReleasedPlacementRespawnsOnLaterCameraYPassWhileTransformedObjectLives() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0x0180);

        ObjectSpawn bridgeSpawn = new ObjectSpawn(0x1900, 0x0340, 0x0F, 0x80, 0, false, 0x0340);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(bridgeSpawn),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0x182E);
        DummyObject transformed = registry.instances.get(bridgeSpawn);
        assertTrue(manager.getActiveObjects().contains(transformed));

        ObjectLifetimeOps.releaseSpawnForRespawn(manager, transformed, bridgeSpawn);
        camera.setY((short) 0x0100);
        manager.update(0x182E, null, List.of(), 1, false);
        camera.setY((short) 0x0180);
        manager.update(0x182E, null, List.of(), 2, false);

        DummyObject replacement = registry.instances.get(bridgeSpawn);
        assertNotSame(transformed, replacement,
                "S3K Camera_Y pass must recreate a placement whose respawn bit was cleared in-place");
        assertTrue(manager.getActiveObjects().contains(transformed),
                "The original transformed SST object must keep executing as a dynamic fragment");
        assertTrue(manager.getActiveObjects().contains(replacement),
                "The fresh placement instance must coexist with the transformed fragment");
    }

    @Test
    void s3kRespawnableSelfDeleteRemainsEligibleForLaterCameraYPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0x0180);

        ObjectSpawn balloonSpawn = new ObjectSpawn(0x1920, 0x0340, 0x41, 0, 0, false, 0x0340);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(balloonSpawn),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0x182E);
        DummyObject original = registry.instances.get(balloonSpawn);
        original.setDestroyedByOffscreen();
        manager.update(0x182E, null, List.of(), 1, false);
        assertFalse(manager.getActiveObjects().contains(original));

        camera.setY((short) 0x0100);
        manager.update(0x182E, null, List.of(), 2, false);
        camera.setY((short) 0x0180);
        manager.update(0x182E, null, List.of(), 3, false);

        DummyObject replacement = registry.instances.get(balloonSpawn);
        assertNotSame(original, replacement,
                "S3K loc_1B982 must rescan an X-cursor-passed entry after "
                        + "Sprite_CheckDeleteTouch3 clears its respawn bit");
        assertTrue(manager.getActiveObjects().contains(replacement));
    }

    @Test
    void levelLoopReservesTheTwoAxisWindowBeforePlayerAllocationsOnlyOnce() {
        Camera camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setY((short) 0x0200);
        var entering = new ObjectSpawn(0x0280, 0x0300, 0x74, 0, 0, false, 0x0300);
        var nextWindow = new ObjectSpawn(0x0300, 0x0300, 0x74, 0, 0, false, 0x0300);
        TrackingRegistry registry = new TrackingRegistry();
        var manager = new ObjectManager(List.of(entering, nextWindow), registry,
                -1, null, null, null, camera, new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();
        manager.reset(0);
        var placed = ObjectManagerInternalAccess.placeBeforePlayerSlots(manager, 0x80);
        assertEquals(4, registry.instances.get(entering).getSlotIndex());
        int playerAllocation = manager.allocateDynamicSlot();
        assertEquals(5, playerAllocation);
        // A camera change during player dispatch must not open another load.
        ObjectManagerInternalAccess.runAfterPlayerSlots(placed, 0x100, null, List.of(), 1, null);
        assertFalse(registry.instances.containsKey(nextWindow));
        ObjectManagerInternalAccess.placeBeforePlayerSlots(manager, 0x100);
        assertEquals(6, registry.instances.get(nextWindow).getSlotIndex());
    }

    @Test
    void s3kPostCameraCatchupDoesNotPreemptNextLoadSpritesPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0x0200);

        ObjectSpawn lowBarberPole = new ObjectSpawn(0x0280, 0x0300, 0x74, 0, 0, false, 0x0300);
        ObjectSpawn highBarberPole = new ObjectSpawn(0x02C0, 0x0300, 0x74, 0, 0, false, 0x0300);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(lowBarberPole, highBarberPole),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0);
        assertEquals(0, manager.getActiveObjects().size());

        manager.postCameraPlacementUpdate(0x0080);
        assertEquals(0, manager.getActiveObjects().size(),
                "S3K Load_Sprites runs before the later camera/deform step; post-camera catch-up must not "
                        + "create the next X-window objects early (docs/skdisasm/sonic3k.asm:7884-7895)");

        manager.update(0x0080, null, List.of(), 1, false);

        DummyObject low = registry.instances.get(lowBarberPole);
        DummyObject high = registry.instances.get(highBarberPole);
        assertEquals(4, low.getSlotIndex(),
                "The next S3K Load_Sprites X pass scans newly accepted entries in object-list order");
        assertEquals(5, high.getSlotIndex(),
                "The higher-X barber-pole entry must not preempt the lower-X entry via post-camera catch-up");
    }

    @Test
    void s3kCnzBarberPoleOrderUsesNarrowYPassAfterBroadXPass() {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setY((short) 0x0580);

        ObjectSpawn blocker1 = new ObjectSpawn(0x0D00, 0x0600, 0x10, 0, 0, false, 0x0600);
        ObjectSpawn blocker2 = new ObjectSpawn(0x0D10, 0x0600, 0x11, 0, 0, false, 0x0600);
        ObjectSpawn blocker3 = new ObjectSpawn(0x0D20, 0x0600, 0x12, 0, 0, false, 0x0600);
        ObjectSpawn blocker4 = new ObjectSpawn(0x0D30, 0x0600, 0x13, 0, 0, false, 0x0600);
        ObjectSpawn lowBarberPole = new ObjectSpawn(0x0EF0, 0x0790, 0x4D, 0, 0, false, 0x0790);
        ObjectSpawn highBarberPole = new ObjectSpawn(0x0F70, 0x0810, 0x4D, 0, 0, false, 0x0810);
        TrackingRegistry registry = new TrackingRegistry();
        ObjectManager manager = new ObjectManager(
                List.of(blocker1, blocker2, blocker3, blocker4, lowBarberPole, highBarberPole),
                registry,
                -1,
                null,
                null,
                null,
                camera,
                new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        manager.enableExecThenLoadPlacement();

        manager.reset(0x0C80);
        assertEquals(4, registry.instances.get(blocker1).getSlotIndex());
        assertEquals(7, registry.instances.get(blocker4).getSlotIndex());
        assertFalse(registry.instances.containsKey(lowBarberPole),
                "The low CNZ pole is X-cursor-passed but just below the broad X-pass Y band");

        camera.setY((short) 0x0600);
        manager.update(0x0C80, null, List.of(), 1, false);

        DummyObject low = registry.instances.get(lowBarberPole);
        assertEquals(8, low.getSlotIndex(),
                "S3K Load_Sprites Y pass scans the newly exposed 0x0780..0x0800 strip in object-list order "
                        + "(docs/skdisasm/sonic3k.asm:37723-37762)");

        manager.update(0x0D00, null, List.of(), 2, false);
        assertFalse(registry.instances.containsKey(highBarberPole),
                "The high CNZ pole is horizontally accepted, but y=0x0810 is outside the current X-pass band");

        camera.setY((short) 0x0680);
        manager.update(0x0D00, null, List.of(), 3, false);

        DummyObject high = registry.instances.get(highBarberPole);
        assertEquals(9, high.getSlotIndex(),
                "The later high-X CNZ pole must allocate after the earlier low-X pole");
    }

    private static final class TestRegistry implements ObjectRegistry {
        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            return new DummyObject(spawn);
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "Dummy";
        }

        @Override
        public ObjectSlotLayout objectSlotLayout() {
            return ObjectSlotLayout.SONIC_3K;
        }
    }

    private static final class TrackingRegistry implements ObjectRegistry {
        private final Map<ObjectSpawn, DummyObject> instances = new IdentityHashMap<>();

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            DummyObject object = new DummyObject(spawn);
            instances.put(spawn, object);
            return object;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "Dummy";
        }

        @Override
        public ObjectSlotLayout objectSlotLayout() {
            return ObjectSlotLayout.SONIC_3K;
        }
    }

    private static final class DummyObject extends AbstractObjectInstance {
        private DummyObject(ObjectSpawn spawn) {
            super(spawn, "Dummy");
        }

        private void moveTo(int x, int y) {
            updateDynamicSpawn(x, y);
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }
    }
}
