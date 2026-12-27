package com.openggf.level.objects;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.camera.Camera;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.badniks.Sonic1BurrobotBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1OrbinautBadnikInstance;
import com.openggf.game.sonic3k.objects.Aiz2BossEndSequenceState;
import com.openggf.game.sonic3k.objects.AizDrawBridgeObjectInstance;
import com.openggf.game.session.SessionManager;
import com.openggf.debug.DebugRenderContext;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.Level;
import com.openggf.level.WaterSystem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

public class TestObjectManagerCounterBasedDynamicUnload {

    private ObjectManager objectManager;
    private Camera camera;

    @BeforeEach
    public void setUp() {
        SessionManager.clear();
        SonicConfigurationService configuration = SonicConfigurationService.createStandalone();
        configuration.resetToDefaults();
        camera = new Camera(configuration);
        camera.resetState();
        camera.setX((short) 0);
        camera.setY((short) 0);

        ObjectServices services = new StubObjectServices() {
            @Override
            public com.openggf.camera.Camera camera() {
                return camera;
            }
        };

        objectManager = new ObjectManager(List.of(), new ObjectRegistry() {
            @Override
            public ObjectInstance create(ObjectSpawn spawn) {
                return null;
            }

            @Override
            public void reportCoverage(List<ObjectSpawn> spawns) {
            }

            @Override
            public String getPrimaryName(int objectId) {
                return "Test";
            }
        }, 0, null, null, null, camera, services);
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
    }

    @Test
    public void counterBasedUpdateRemovesOutOfRangeDynamicObjects() {
        TestDynamicObject object = new TestDynamicObject(new ObjectSpawn(0x2000, 0x0100, 0x01, 0, 0, false, 0));
        objectManager.addDynamicObject(object);

        assertTrue(objectManager.getActiveObjects().contains(object), "Sanity check: dynamic object should be tracked before update");

        objectManager.update(0, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(object),
                "Counter-based S1 updates should unload out-of-range dynamic objects to preserve slot parity");
    }

    @Test
    public void counterBasedUpdateIgnoresSpawnlessFallbackDynamicsForOutOfRangeChecks() {
        SpawnlessFallbackObject object = new SpawnlessFallbackObject();
        objectManager.addDynamicObject(object);

        assertTrue(objectManager.getActiveObjects().contains(object),
                "Sanity check: spawnless fallback object should be tracked before update");

        assertDoesNotThrow(() -> objectManager.update(0, null, List.of(), 1),
                "Fallback dynamic objects without spawn-backed positions should not enter S1 out_of_range unload");

        assertTrue(objectManager.getActiveObjects().contains(object),
                "Spawnless fallback objects should remain active when counter-based unload only applies to spawned objects");
        assertTrue(object.updated, "Fallback object should still be updated normally");
    }

    @Test
    public void counterBasedResetPreloadsInWindowObjectsBeforeFirstExecuteObjectsPass() {
        ObjectSpawn spawn = new ObjectSpawn(0x0100, 0x0100, 0x31, 0, 0, false, 0);
        TrackingRegistry registry = new TrackingRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);

        TrackingObjectInstance instance = registry.instance;
        assertNotNull(instance, "Reset should preload in-window counter-based spawns");
        assertEquals(0, instance.updateCount,
                "Preloaded S1 counter-based objects should still wait for the first ExecuteObjects pass");

        objectManager.update(0, null, List.of(), 1);

        assertEquals(1, instance.updateCount,
                "Object should execute on the first gameplay frame after reset preload");
    }

    @Test
    public void counterBasedNonTrackedSpawnUnloadsWhenCameraMovesOutOfRange() {
        ObjectSpawn spawn = new ObjectSpawn(0x0100, 0x0100, 0x31, 0, 0, false, 0);
        TrackingRegistry registry = new TrackingRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);

        TrackingObjectInstance first = registry.instance;
        assertNotNull(first, "Initial reset should preload the in-window non-tracked spawn");
        assertEquals(1, registry.createCount, "Initial preload should create exactly one instance");

        objectManager.update(0x0400, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(first),
                "Non-tracked S1 objects should unload once their spawn leaves the placement window");
    }

    @Test
    public void counterBasedNonTrackedSpawnStaysAliveWhileCurrentPositionRemainsInRange() {
        ObjectSpawn spawn = new ObjectSpawn(0x0100, 0x0100, 0x31, 0, 0, false, 0);
        InRangeButMovedRegistry registry = new InRangeButMovedRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);

        InRangeButMovedObject instance = registry.instance;
        assertNotNull(instance, "Initial reset should preload the non-tracked spawn");

        objectManager.update(0, null, List.of(), 1);
        objectManager.postCameraPlacementUpdate(0x0200);
        objectManager.update(0x0200, null, List.of(), 2);

        assertTrue(objectManager.getActiveObjects().contains(instance),
                "Counter-based S1 updates should keep non-tracked objects alive until ROM out_of_range "
                        + "fails against the object's current/reference X");
    }

    private InRangeButMovedRegistry startCounterLayout(List<ObjectSpawn> entries) {
        var registry = new InRangeButMovedRegistry();
        objectManager = new ObjectManager(entries, registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        ObjectManagerInternalAccess.configureCounterSpawner(
                objectManager, new com.openggf.game.sonic1.Sonic1GameModule());
        objectManager.reset(0);
        return registry;
    }

    @Test
    void maskedUpdatesKeepTheLiveCounterAndIgnoreUntrackedNeighbours() {
        var loose = new ObjectSpawn(0x100, 0x100, 0x56, 0, 0, false, 0x0100, 0);
        var saved = new ObjectSpawn(0x120, 0x100, 0x56, 0, 0, true, 0x0100, 1);
        startCounterLayout(List.of(loose, saved));
        ObjectManagerInternalAccess.writeSpawnLowBits(objectManager, saved, 0xFF, 0x42);
        ObjectManagerInternalAccess.writeSpawnLowBits(objectManager, saved, 0x0F, 0x09);
        ObjectManagerInternalAccess.writeSpawnLowBits(objectManager, loose, 0xFF, 0xFF);
        assertEquals(0, ObjectManagerInternalAccess.readSpawnLowBits(objectManager, loose));
        assertEquals(0x49, ObjectManagerInternalAccess.readSpawnLowBits(objectManager, saved));
        assertTrue(objectManager.isSpawnStateBitSet(saved, 7));
        objectManager.postCameraPlacementUpdate(0x200);
        objectManager.postCameraPlacementUpdate(0x180);
        assertEquals(0x49, ObjectManagerInternalAccess.readSpawnLowBits(objectManager, saved));
    }

    @Test
    void returningToTheOriginDoesNotLoadTheFirstEntryTwice() {
        var origin = new ObjectSpawn(0, 0x0100, 0x5C, 0, 0, false, 0x0100, 0);
        var next = new ObjectSpawn(1, 0x0100, 0x56, 0, 0, false, 0x0100, 1);
        var registry = startCounterLayout(List.of(origin, next));
        objectManager.postCameraPlacementUpdate(0x80);
        objectManager.postCameraPlacementUpdate(0x100);
        objectManager.postCameraPlacementUpdate(0x80);
        assertEquals(3, objectManager.getActiveObjects().size());
        assertEquals(next, registry.instance.getSpawn(), "the edge at zero admits X = 1");
        objectManager.postCameraPlacementUpdate(0x7F);
        assertEquals(3, objectManager.getActiveObjects().size(), "underflow skips the backward scan");
        assertFalse(objectManager.placement.isBetweenLoadCursors(origin));
    }

    @Test
    void sonicOneOnlySkipsTheReturningEntryWithASavedFlag() {
        var loose = new ObjectSpawn(0x0100, 0x0100, 0x56, 0x37, 0, false, 0x0100, 0);
        var saved = new ObjectSpawn(0x0120, 0x0100, 0x56, 0x37, 0, true, 0x0100, 1);
        var registry = startCounterLayout(List.of(loose, saved));
        var originals = List.copyOf(objectManager.getActiveObjects());
        assertEquals(2, originals.size());
        // Both placements are now behind the cursor. Both objects have moved
        // to $0200, still inside the live range when the cursor comes back.
        for (int x = 0x0080; x <= 0x0200; x += 0x0080) {
            objectManager.postCameraPlacementUpdate(x);
        }
        objectManager.update(0x0200, null, List.of(), 1);
        assertTrue(objectManager.getActiveObjects().containsAll(originals));
        assertFalse(objectManager.placement.isBetweenLoadCursors(loose));
        objectManager.postCameraPlacementUpdate(0x0180);
        objectManager.postCameraPlacementUpdate(0x0100);
        assertTrue(objectManager.placement.isBetweenLoadCursors(loose));
        var copy = registry.instance;
        assertEquals(3, objectManager.getActiveObjects().size());
        assertFalse(originals.contains(copy));
        assertEquals(loose, copy.getSpawn());
        assertTrue(objectManager.usesOccurrenceSolidStateKey(copy));
        objectManager.postCameraPlacementUpdate(0x0100);
        assertEquals(3, objectManager.getActiveObjects().size(), "resting cursor");
        int slot = copy.getSlotIndex();
        var rewind = objectManager.rewindSnapshottable();
        var savedPass = rewind.capture();
        copy.setDestroyed(true);
        objectManager.update(0x0100, null, List.of(), 2);
        assertEquals(2, objectManager.getActiveObjects().size());
        assertTrue(objectManager.getActiveObjects().containsAll(originals));
        assertFalse(objectManager.placement.isNoncanonicalOccurrence(copy.getSpawn()));

        rewind.restore(savedPass);
        var restored = objectManager.currentNativeSstOwner(slot);
        assertEquals(3, objectManager.getActiveObjects().size());
        assertNotNull(restored);
        assertTrue(objectManager.usesOccurrenceSolidStateKey(restored));
        assertEquals(0, objectManager.placement.getSpawnIndex(restored.getSpawn()));

        objectManager.postCameraPlacementUpdate(0x0180);
        objectManager.postCameraPlacementUpdate(0x0200);
        objectManager.reserveAllButNFreeSlots(0);
        objectManager.postCameraPlacementUpdate(0x0180);
        objectManager.postCameraPlacementUpdate(0x0100);
        assertEquals(3, objectManager.getActiveObjects().size(), "a full pool cannot replace either copy");
    }

    @Test
    public void counterBasedBurrobotUnloadsWithRomRememberStateWindow() {
        ObjectSpawn spawn = new ObjectSpawn(0x0650, 0x00D0, Sonic1ObjectIds.BURROBOT, 0, 0, true, 0);
        BurrobotRegistry registry = new BurrobotRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
        });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0x0600);

        Sonic1BurrobotBadnikInstance burrobot = registry.instance;
        assertNotNull(burrobot, "Reset should preload the Burrobot before the exec pass");

        objectManager.postCameraPlacementUpdate(0x0704);
        objectManager.update(0x0704, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(burrobot),
                "Burrobot uses RememberState; docs/s1disasm/s1disasm/Macros.asm out_of_range "
                        + "deletes x=$0650 when screen x=$0704 rounds the window base to $0680");
    }

    @Test
    public void s3kAizDrawBridgeUnloadsAndClearsItsRespawnLatchAtTheRomTail() {
        ObjectSpawn spawn = new ObjectSpawn(0x0200, 0x0100, 0x32, 0, 2, true, 0x8100, 0);
        AizDrawBridgeRegistry registry = new AizDrawBridgeRegistry();
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0x0300);
        camera.setY((short) 0x0080);
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
        });
        objectManager.enableExecThenLoadPlacement();
        objectManager.reset(0);
        objectManager.postCameraPlacementUpdate(0);

        AizDrawBridgeObjectInstance bridge = registry.instance;
        assertNotNull(bridge, "the AIZ2 layout bridge should load inside its native range window");
        assertEquals(1, registry.createCount, "the initial S3K X/Y cursor pass should allocate one bridge");

        objectManager.update(0x0480, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(bridge),
                "Obj_AIZDrawBridge's unconditional coarse-X tail must release the dynamic slot");

        objectManager.update(0, null, List.of(), 2);

        assertEquals(2, registry.createCount,
                "AIZDrawBridge_ClearRespawn lets the S3K two-axis cursor recreate the layout entry");
        assertTrue(objectManager.getActiveObjects().contains(registry.instance),
                "the recreated bridge must own a live dynamic slot after the camera returns");
    }

    @Test
    public void s3kAizDrawBridgeCollapseCountdownSurvivesOutOfRangeUntilItsTimedDelete() {
        AizDrawBridgeRegistry registry = new AizDrawBridgeRegistry();
        objectManager = new ObjectManager(List.of(), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableExecThenLoadPlacement();
        objectManager.reset(0x4D80);

        AizDrawBridgeObjectInstance bridge = AizDrawBridgeObjectInstance.createCutsceneOverride();
        objectManager.addDynamicObject(bridge);
        try {
            Aiz2BossEndSequenceState.pressButton();

            objectManager.update(0x4D80, null, List.of(), 0);
            assertTrue(objectManager.getActiveObjects().contains(bridge),
                    "the out-of-range bridge must enter loc_2B452 before post-routine culling");

            for (int frame = 1; frame <= 14; frame++) {
                objectManager.update(0x4D80, null, List.of(), frame);
            }
            assertTrue(objectManager.getActiveObjects().contains(bridge),
                    "loc_2B452 has no range tail during its $0E-entry collapse countdown");

            objectManager.update(0x4D80, null, List.of(), 15);

            assertFalse(objectManager.getActiveObjects().contains(bridge),
                    "loc_2B45E ejects riders and deletes the parent when the countdown reaches zero");
        } finally {
            Aiz2BossEndSequenceState.reset();
        }
    }

    @Test
    public void counterBasedOrbinautUnloadsWithRomOutOfRangeWindow() {
        ObjectSpawn spawn = new ObjectSpawn(0x09E0, 0x06E0, Sonic1ObjectIds.ORBINAUT, 0, 0, true, 0);
        OrbinautRegistry registry = new OrbinautRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
        });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0x0980);

        Sonic1OrbinautBadnikInstance orbinaut = registry.instance;
        assertNotNull(orbinaut, "Reset should preload the Orbinaut before the exec pass");

        camera.setX((short) 0x0A81);
        objectManager.update(0x0A81, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(orbinaut),
                "Obj60 Orb_ChkDel uses docs/s1disasm/s1disasm/Macros.asm out_of_range, "
                        + "so x=$09E0 deletes when screen x=$0A81 rounds the window base to $0A00");
    }

    @Test
    public void launchedOrbinautSpikeDeletesWhenPreviousRenderFlagWouldBeClear() throws ReflectiveOperationException {
        Sonic1OrbinautBadnikInstance parent = new Sonic1OrbinautBadnikInstance(
                new ObjectSpawn(0x0100, 0x0060, Sonic1ObjectIds.ORBINAUT, 0, 0, true, 0));
        ObjectInstance spike = newOrbinautSpike(parent);
        setPrivateField(spike, "launched", true);
        setPrivateField(spike, "x", 0x0190);
        setPrivateField(spike, "y", 0x0060);
        setPrivateField(spike, "xVelocity", 0);
        objectManager.addDynamicObject(spike);

        assertTrue(objectManager.getActiveObjects().contains(spike), "Sanity check: launched spike should be active");

        objectManager.update(0, null, List.of(), 1);

        assertFalse(objectManager.getActiveObjects().contains(spike),
                "Obj60 Orb_ChkDel2 tests obRender after SpeedToPos; BuildSprites clears bit 7 "
                        + "when x=$0190 is beyond the 320px viewport plus width_pixels");
    }

    @Test
    public void numberedBreathingBubbleSurvivesRomAppearAndFlashWindow() {
        camera.setX((short) 0x0BA5);
        camera.setY((short) 0x058C);
        BreathingBubbleInstance bubble = new BreathingBubbleInstance(
                0x0C2F, 0x05EB, true, 4, "test", new int[] { 13, 18, 17, 16, 15, 14 }, 6, -0x88);
        objectManager.addDynamicObject(bubble);

        for (int frame = 0; frame < 92; frame++) {
            objectManager.update(0x0BA5, null, List.of(), frame);
        }

        assertTrue(objectManager.getActiveObjects().contains(bubble),
                "S1 Obj0A numbered bubbles use Ani_Drown appear/flash scripts before Drown_Delete; "
                        + "the SBZ3 trace keeps the f2762 number bubble in slot $5B through frame 2852");

        objectManager.update(0x0BA5, null, List.of(), 92);

        assertFalse(objectManager.getActiveObjects().contains(bubble),
                "S1 Obj0A numbered bubbles delete after the ROM appear/flash display window completes");
    }

    @Test
    public void breathingBubbleSkipsMovementOnAllocationFrame() {
        BreathingBubbleInstance bubble = new BreathingBubbleInstance(
                0x0676, 0x0515, false, -1, ObjectArtKeys.BUBBLES, new int[] { 11, 10, 9, 8, 7, 6 }, 3, -0x88);
        objectManager.addDynamicObject(bubble);

        bubble.update(0, null);

        assertEquals(0x0515, bubble.getY() & 0xFFFF,
                "Obj0A child allocated by the countdown sidecar should not run its own movement on the allocation frame");

        bubble.update(1, null);

        assertEquals(0x0514, bubble.getY() & 0xFFFF,
                "The following update should begin the ROM y_vel=-$88 rise");
    }

    @Test
    public void breathingBubbleSurfacePopFreesSlotOnNextExecuteObjectsPass() {
        camera.setX((short) 0x0600);
        ObjectServices waterServices = new StubObjectServices() {
            private final Level level = mock(Level.class);
            private final WaterSystem water = new SurfaceAtBubbleWaterSystem(0x0510);

            @Override
            public com.openggf.camera.Camera camera() {
                return camera;
            }

            @Override
            public Level currentLevel() {
                return level;
            }

            @Override
            public WaterSystem waterSystem() {
                return water;
            }
        };
        objectManager = new ObjectManager(List.of(), new TrackingRegistry(), 0, null, null,
                null, camera, waterServices);
        objectManager.reset(0);

        BreathingBubbleInstance bubble = new BreathingBubbleInstance(
                0x06F2, 0x0510, false, -1, ObjectArtKeys.BUBBLES, new int[] { 11, 10, 9, 8, 7, 6 }, 3, -0x88);
        objectManager.addDynamicObject(bubble);

        objectManager.update(0x0600, null, List.of(), 0);
        objectManager.update(0x0600, null, List.of(), 1);

        assertTrue(objectManager.getActiveObjects().contains(bubble),
                "Obj0A_ChkWater changes to Obj0A_Display at the surface but does not call DeleteObject yet "
                        + "(docs/s2disasm/s2.asm:41913-41921)");

        objectManager.update(0x0600, null, List.of(), 2);

        assertFalse(objectManager.getActiveObjects().contains(bubble),
                "The following Obj0A_Display animation tail reaches DeleteObject and frees the SST slot "
                        + "(docs/s2disasm/s2.asm:41966-41980,30330-30346)");
    }

    @Test
    public void counterBasedDirectDeleteWithoutRememberStateDoesNotReloadLatchedSpawn() {
        ObjectSpawn spawn = new ObjectSpawn(0x0100, 0x0100, 0x52, 0, 0, true, 0);
        DirectDeleteRegistry registry = new DirectDeleteRegistry();
        objectManager = new ObjectManager(List.of(spawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);

        DirectDeleteObjectInstance first = registry.instance;
        assertNotNull(first, "Reset should preload the remembered spawn");
        assertEquals(1, registry.createCount, "Initial preload should create one object");
        assertTrue(objectManager.isSpawnStateBitSet(spawn, 7),
                "S1 ObjPosLoad bset should latch bit 7 when the object is loaded");

        for (int cameraX = 0x0080; cameraX <= 0x0400; cameraX += 0x0080) {
            objectManager.update(cameraX, null, List.of(), cameraX / 0x80);
        }

        assertFalse(objectManager.getActiveObjects().contains(first),
                "The direct-delete object should unload once the S1 out_of_range macro fails");
        assertFalse(objectManager.getActiveSpawns().contains(spawn),
                "Objects that skip RememberState must not leave a stale active placement behind");
        assertEquals(1, registry.createCount,
                "Deleting without RememberState keeps bit 7 set and must not allocate a replacement");

        for (int cameraX = 0x0380; cameraX >= 0; cameraX -= 0x0080) {
            objectManager.update(cameraX, null, List.of(), 20 + cameraX / 0x80);
        }

        assertFalse(objectManager.getActiveSpawns().contains(spawn),
                "A later cursor re-scan should hit the ROM bset skip instead of reactivating the spawn");
        assertEquals(1, registry.createCount,
                "Latched direct-delete spawns should not materialize through syncActiveSpawnsLoad");
    }

    @Test
    public void counterBasedPostCameraPlacementCatchesUpAfterLargeCameraJump() {
        ObjectSpawn farSpawn = new ObjectSpawn(0x1000, 0x0100, 0x31, 0, 0, false, 0);
        TrackingRegistry registry = new TrackingRegistry();
        objectManager = new ObjectManager(List.of(farSpawn), registry, 0, null, null,
                null, camera, new StubObjectServices() {
                    @Override
                    public com.openggf.camera.Camera camera() {
                        return camera;
                    }
                });
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);

        assertEquals(0, registry.createCount,
                "Sanity check: far spawn should not preload into the initial window");

        objectManager.postCameraPlacementUpdate(0x1000);

        assertNotNull(registry.instance,
                "A large post-camera jump should populate the current counter-based window immediately");
        assertTrue(objectManager.getActiveSpawns().contains(farSpawn),
                "Placement active set should catch up to the jumped camera position");
    }

    private static final class TestDynamicObject extends AbstractObjectInstance {
        private TestDynamicObject(ObjectSpawn spawn) {
            super(spawn, "TestDynamicObject");
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class SpawnlessFallbackObject implements ObjectInstance {
        private boolean updated;

        @Override
        public ObjectSpawn getSpawn() {
            return null;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updated = true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public void appendDebugRenderCommands(DebugRenderContext ctx) {
        }
    }

    private static final class TrackingRegistry implements ObjectRegistry {
        private TrackingObjectInstance instance;
        private int createCount;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            createCount++;
            instance = new TrackingObjectInstance(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "Tracking";
        }
    }

    private static final class AizDrawBridgeRegistry implements ObjectRegistry {
        private AizDrawBridgeObjectInstance instance;
        private int createCount;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            createCount++;
            instance = new AizDrawBridgeObjectInstance(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "AIZDrawBridge";
        }

        @Override
        public ObjectSlotLayout objectSlotLayout() {
            return ObjectSlotLayout.SONIC_3K;
        }
    }

    private static final class TrackingObjectInstance extends AbstractObjectInstance {
        private int updateCount;

        private TrackingObjectInstance(ObjectSpawn spawn) {
            super(spawn, "TrackingObject");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updateCount++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class DirectDeleteRegistry implements ObjectRegistry {
        private DirectDeleteObjectInstance instance;
        private int createCount;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            createCount++;
            instance = new DirectDeleteObjectInstance(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "DirectDelete";
        }
    }

    private static final class DirectDeleteObjectInstance extends AbstractObjectInstance {
        private DirectDeleteObjectInstance(ObjectSpawn spawn) {
            super(spawn, "DirectDeleteObject");
        }

        @Override
        public boolean clearsRespawnStateOnCounterBasedOutOfRange() {
            return false;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class InRangeButMovedRegistry implements ObjectRegistry {
        private InRangeButMovedObject instance;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            instance = new InRangeButMovedObject(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "InRangeMoved";
        }
    }

    private static final class InRangeButMovedObject extends AbstractObjectInstance {
        private static final int CURRENT_X = 0x0200;

        private InRangeButMovedObject(ObjectSpawn spawn) {
            super(spawn, "InRangeMoved");
        }

        @Override
        public int getX() {
            return CURRENT_X;
        }

        @Override
        public int getOutOfRangeReferenceX() {
            return CURRENT_X;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static ObjectInstance newOrbinautSpike(Sonic1OrbinautBadnikInstance parent)
            throws ReflectiveOperationException {
        Class<?> spikeClass = Class.forName(
                "com.openggf.game.sonic1.objects.badniks.Sonic1OrbinautBadnikInstance$OrbSpikeObjectInstance");
        Constructor<?> constructor = spikeClass.getDeclaredConstructor(Sonic1OrbinautBadnikInstance.class, int.class);
        constructor.setAccessible(true);
        return (ObjectInstance) constructor.newInstance(parent, 0x40);
    }

    private static void setPrivateField(Object target, String fieldName, Object value)
            throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static final class BurrobotRegistry implements ObjectRegistry {
        private Sonic1BurrobotBadnikInstance instance;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            instance = new Sonic1BurrobotBadnikInstance(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "Burrobot";
        }
    }

    private static final class OrbinautRegistry implements ObjectRegistry {
        private Sonic1OrbinautBadnikInstance instance;

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            instance = new Sonic1OrbinautBadnikInstance(spawn);
            return instance;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "Orbinaut";
        }
    }

    private static final class SurfaceAtBubbleWaterSystem extends WaterSystem {
        private final int surfaceY;

        private SurfaceAtBubbleWaterSystem(int surfaceY) {
            this.surfaceY = surfaceY;
        }

        @Override
        public boolean hasWater(int zoneId, int actId) {
            return true;
        }

        @Override
        public int getGameplayWaterLevelY(int zoneId, int actId) {
            return surfaceY;
        }
    }
}
