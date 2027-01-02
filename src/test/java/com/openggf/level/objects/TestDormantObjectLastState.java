package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.objects.Sonic1RingInstance;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.HCZBreakableBarObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kCollapsingPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.objects.CdObjectWindowing;
import com.openggf.graphics.GLCommand;
import com.openggf.level.rings.RingSpawn;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NATIVE widescreen last states: an unloaded stationary object's last render state replaces
 * its frozen pose; moving objects keep the spawn pose; the derived cache never outlives a
 * reset or a rewind restore and recording it runs no object logic.
 */
class TestDormantObjectLastState {
    private static final ObjectSpawn STILL = new ObjectSpawn(0x400, 0x100, 0x31, 0, 0, false, 0x100, 0);
    private static final ObjectSpawn WALKER = new ObjectSpawn(0x440, 0x100, 0x32, 0, 0, false, 0x100, 1);

    private SonicConfigurationService configuration;
    private Camera camera;
    private ObjectManager manager;
    private final List<TestObject> created = new ArrayList<>();

    /** Counts logic and draw calls so recording can prove it ran neither. */
    private static class TestObject extends AbstractObjectInstance {
        final int step;
        int x;
        int updates;
        int draws;

        TestObject(ObjectSpawn spawn, int step) {
            super(spawn, "dormant-last-state");
            this.step = step;
            this.x = spawn.x();
        }

        @Override public int getX() { return x; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { updates++; x += step; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { draws++; }
    }

    @BeforeEach
    void setUp() {
        configuration = SonicConfigurationService.createStandalone();
        configuration.resetToDefaults();
        configuration.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");
        configuration.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        configuration.resolveDisplayAspect();
        camera = new Camera(configuration);
        camera.resetState();
        ObjectServices services = new StubObjectServices() {
            @Override public Camera camera() { return camera; }
            @Override public SonicConfigurationService configuration() { return configuration; }
        };
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) {
                var object = new TestObject(spawn, spawn == WALKER ? 1 : 0);
                created.add(object);
                return object;
            }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "dormant-last-state"; }
        };
        manager = new ObjectManager(List.of(STILL, WALKER), registry, 0, null, null, null, camera, services);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    private void step(int cameraX, int frame) {
        camera.setX((short) cameraX);
        AbstractObjectInstance.updateCameraBounds(cameraX, 0, cameraX + camera.getWidth(), 224, 0);
        manager.update(cameraX, null, null, frame);
    }

    /** Loads both objects at the camera, then walks the camera far right until both unload. */
    private void loadThenUnload() {
        assertEquals(320, camera.getWidth());
        assertTrue(CameraPresentationAccess.hasMargin(camera), "32:9 NATIVE presents a margin");
        manager.prepareDormantPresentation(null); // no registry: no poses, but the layout is current
        manager.reset(0x300);
        for (int frame = 1; frame <= 4; frame++) step(0x300, frame);
        assertEquals(2, manager.getActiveObjects().size(), "both objects are live");
        step(0x1400, 5);
        assertTrue(manager.getActiveObjects().isEmpty(), "both objects unloaded");
    }

    @Test
    void unloadRecordsTheStationaryObjectOnlyWithoutRunningItsLogic() {
        loadThenUnload();
        assertEquals(1, manager.dormantLayer.lastStateCount(), "only the stationary object keeps a last state");
        TestObject still = created.stream().filter(o -> o.getSpawn() == STILL).findFirst().orElseThrow();
        int updates = still.updates;
        assertEquals(0, still.draws, "recording a last state draws nothing");

        // A frozen pose for the still object is replaced by its recorded last state.
        var frozen = new DormantObjectLayer.Frame(new TestObject(STILL, 0), new List[0]);
        var pose = new DormantObjectLayer.Pose(STILL, new DormantObjectLayer.Frame[]{frozen}, new int[]{0});
        assertSame(still, manager.dormantLayer.frameFor(pose).instance());
        var walkerPose = new DormantObjectLayer.Pose(WALKER, new DormantObjectLayer.Frame[]{frozen}, new int[]{0});
        assertSame(frozen, manager.dormantLayer.frameFor(walkerPose), "a moving object returns to its spawn pose");
        // A looping pose keeps looping even with a last state.
        var second = new DormantObjectLayer.Frame(new TestObject(STILL, 0), new List[0]);
        var looped = new DormantObjectLayer.Pose(STILL, new DormantObjectLayer.Frame[]{frozen, second}, new int[]{0, 1});
        var drawn = manager.dormantLayer.frameFor(looped);
        assertTrue(drawn == frozen || drawn == second);
        assertEquals(updates, still.updates, "recording ran no object logic");
    }

    @Test
    void resetForgetsLastStates() {
        loadThenUnload();
        assertEquals(1, manager.dormantLayer.lastStateCount());
        manager.reset(0);
        assertEquals(0, manager.dormantLayer.lastStateCount());
    }

    @Test
    void rewindRestoreForgetsLastStatesRecordedAfterTheSnapshot() {
        manager.prepareDormantPresentation(null);
        manager.reset(0x300);
        for (int frame = 1; frame <= 4; frame++) step(0x300, frame);
        var rewind = manager.rewindSnapshottable();
        var saved = rewind.capture();
        step(0x1400, 5);
        assertEquals(1, manager.dormantLayer.lastStateCount());
        rewind.restore(saved);
        assertEquals(0, manager.dormantLayer.lastStateCount(), "a restored past cannot show a future last state");
        assertFalse(manager.getActiveObjects().isEmpty(), "the restore brought the live objects back");
    }

    @Test
    void destructionHidesASinglePoseButLeavesAFormationToCheckItsMembers() {
        var group = new ObjectSpawn(0x440, 96, 0x25, 1, 0, false, 96, 1);
        var placement = new ObjectPlacementController(List.of(STILL, group), () -> 320);
        placement.reset(0x300);
        var object = new TestObject(STILL, 0);
        var anchor = new Sonic1RingInstance(group, List.of(new RingSpawn(0x440, 96), new RingSpawn(0x458, 96)));
        object.setDestroyed(true);
        anchor.setDestroyed(true);
        placement.dispatchDestroyRemoveFromActive(object, STILL, false);
        placement.dispatchDestroyRemoveFromActive(anchor, group, false);
        placement.update(0x800);
        assertTrue(placement.isRetiredForPresentation(STILL));
        assertFalse(placement.isRetiredForPresentation(group), "the second ring can still be visible");
        placement.reset(0x300);
        assertFalse(placement.isRetiredForPresentation(STILL));
    }

    @ParameterizedTest
    @ValueSource(ints = {Sonic3kObjectIds.COLLAPSING_PLATFORM, Sonic3kObjectIds.HCZ_BREAKABLE_BAR})
    void brokenObjectStaysOutOfTheMarginsUntilTheLoaderRespawnsIt(int objectId) {
        var spawn = new ObjectSpawn(0x400, 96, objectId, 0, 0, false, 96, 0);
        var services = new TestObjectServices().withCamera(camera).withConfiguration(configuration)
                .withGameModule(new Sonic3kGameModule());
        manager = new ObjectManager(List.of(spawn), new Sonic3kObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.enablePermanentDestroyLatch();
        manager.prepareDormantPresentation(new RewindRegistry());
        camera.setX((short) 0x420);
        camera.setY((short) 0);
        int bucket = manager.dormantLayer.poses().getFirst().frames()[0].instance().getPriorityBucket();
        assertEquals(1, manager.dormantLayer.withDormantEmissions(bucket, null, List.of()).size());

        camera.setX((short) 0x300);
        manager.reset(0x300);
        step(0x300, 1);
        var original = manager.getActiveObjectForRewind(spawn);
        var rider = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        camera.setFocusedSprite(rider);
        camera.setX((short) 0x300);
        if (objectId == Sonic3kObjectIds.HCZ_BREAKABLE_BAR) {
            var bar = assertInstanceOf(HCZBreakableBarObjectInstance.class, original);
            rider.setCentreX((short) (spawn.x() + 25));
            rider.setCentreY((short) spawn.y());
            bar.update(2, rider);
            assertTrue(rider.isObjectControlled());
            rider.setJumpInputPressed(true, true);
        } else {
            var platform = assertInstanceOf(Sonic3kCollapsingPlatformObjectInstance.class, original);
            manager.forceRidingObjectForBootstrap(rider, platform);
            platform.update(2, rider);
            manager.clearRidingObject(rider);
        }
        for (int frame = 3; frame <= 140; frame++) {
            step(0x300, frame);
            manager.refreshPostCameraRenderState();
        }
        assertTrue(original.isDestroyed());
        assertNull(manager.getActiveObjectForRewind(spawn));
        var rewind = manager.rewindSnapshottable();
        var collapsed = rewind.capture();
        for (int x : new int[]{0x420, 0x2B0}) {
            camera.setX((short) x);
            assertTrue(manager.dormantLayer.withDormantEmissions(bucket, null, List.of()).isEmpty(),
                    "the original must stay gone on both edges");
        }

        step(0x800, 141);
        step(0x300, 142);
        var reloaded = assertInstanceOf(original.getClass(), manager.getActiveObjectForRewind(spawn));
        assertNotSame(original, reloaded);
        step(0x800, 143);
        camera.setX((short) 0x420);
        assertEquals(1, manager.dormantLayer.withDormantEmissions(bucket, null, List.of()).size(),
                "an intact object unloaded by distance is still visible");
        rewind.restore(collapsed);
        assertTrue(manager.dormantLayer.withDormantEmissions(bucket, null, List.of()).isEmpty());
    }

    /** The production loader configurations: layout cursors, slot tables and unload windows. */
    enum Loader {
        S1(new Sonic1GameModule(), ObjectSlotLayout.SONIC_1, ObjectWindowingStrategy.LEGACY),
        S2(new Sonic2GameModule(), ObjectSlotLayout.SONIC_2, S2ObjectWindowing.INSTANCE),
        S3K(new Sonic3kGameModule(), ObjectSlotLayout.SONIC_3K, ObjectWindowingStrategy.LEGACY),
        CD(new SonicCdGameModule(), ObjectSlotLayout.SONIC_1, CdObjectWindowing.INSTANCE);

        final GameModule module;
        final ObjectSlotLayout slots;
        final ObjectWindowingStrategy windowing;

        Loader(GameModule module, ObjectSlotLayout slots, ObjectWindowingStrategy windowing) {
            this.module = module;
            this.slots = slots;
            this.windowing = windowing;
        }
    }

    /**
     * An enemy that walked out of range stays out of both margins while the loader has passed
     * its entry. Turning round puts the entry ahead of the loader, which then brings it back.
     */
    @ParameterizedTest
    @EnumSource(Loader.class)
    void enemyThatWalkedAwayStaysOutOfTheMarginsUntilTheLoaderCanBringItBack(Loader loader) {
        camera.setMaxX((short) 0x4000);
        for (boolean right : new boolean[]{true, false}) {
            // Each entry sits on the margin row one camera chunk before its loader reaches it.
            var spawn = new ObjectSpawn(right ? 0x900 : 0x540, 96, 0x1F, 0, 0, true, 0x8060, 0);
            int ahead = right ? 0x6FF : 0x600;
            int passed = right ? 0x700 : 0x5FF;
            manager = loaderManager(loader, spawn);
            camera.setX((short) (right ? 0x680 : 0x780));
            manager.reset(camera.getX());
            for (int x = camera.getX(); x != ahead; x += Integer.signum(ahead - x) * Math.min(0x40, Math.abs(ahead - x)))
                frame(x);
            frame(ahead);
            assertNull(manager.getActiveObjectForRewind(spawn));
            assertEquals(1, drawn(), "an entry ahead of the loader is still visible");

            frame(passed);
            frame(passed);
            var enemy = assertInstanceOf(TestObject.class, manager.getActiveObjectForRewind(spawn));
            assertEquals(0, drawn(), "the live enemy draws itself");
            var live = manager.rewindSnapshottable().capture();
            enemy.x += right ? 0x100 : -0x100;
            frame(passed);
            frame(passed);
            assertNull(manager.getActiveObjectForRewind(spawn), "the enemy left the load window");
            assertEquals(0, drawn(), "the loader has passed the entry and will not recreate it");
            frame(passed + (right ? 0x30 : -0x30));
            assertNull(manager.getActiveObjectForRewind(spawn));
            assertEquals(0, drawn(), "approaching it cannot bring it back");

            frame(ahead);
            frame(ahead);
            assertNull(manager.getActiveObjectForRewind(spawn));
            assertEquals(1, drawn(), "after turning round the entry is ahead of the loader again");
            frame(passed);
            frame(passed);
            assertNotNull(manager.getActiveObjectForRewind(spawn), "the loader brought it back");

            manager.rewindSnapshottable().restore(live);
            camera.setX((short) passed);
            assertEquals(0, drawn());
        }
    }

    private ObjectManager loaderManager(Loader loader, ObjectSpawn spawn) {
        var services = new TestObjectServices().withCamera(camera).withConfiguration(configuration)
                .withGameModule(loader.module);
        var built = new ObjectManager(List.of(spawn), new ObjectRegistry() {
            @Override public ObjectSlotLayout objectSlotLayout() { return loader.slots; }
            @Override public ObjectWindowingStrategy objectWindowingStrategy() { return loader.windowing; }
            @Override public ObjectInstance create(ObjectSpawn entry) { return new TestObject(entry, 0); }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "dormant-last-state"; }
        }, 0, null, null, null, camera, services);
        services.withDirectObjectManager(built);
        ObjectManagerInternalAccess.configureStoredLayoutOrder(built, loader.module, null, 0);
        if (loader == Loader.S1 || loader == Loader.CD) {
            built.enableCounterBasedRespawn();
            ObjectManagerInternalAccess.configureCounterSpawner(built, loader.module);
        } else {
            built.enableExecThenLoadPlacement();
            built.enforceSlotLimit();
            if (loader == Loader.S3K) built.enablePermanentDestroyLatch();
        }
        built.prepareDormantPresentation(new RewindRegistry());
        return built;
    }

    /** One level frame: objects run, the camera moves, then the post-camera loader pass. */
    private void frame(int cameraX) {
        step(cameraX, 1);
        manager.postCameraPlacementUpdate(cameraX);
    }

    private int drawn() {
        int bucket = manager.dormantLayer.poses().getFirst().frames()[0].instance().getPriorityBucket();
        return manager.dormantLayer.withDormantEmissions(bucket, null, List.of()).size();
    }

    @Test
    void nothingIsRecordedWithoutAPresentationMargin() {
        configuration.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        configuration.resolveDisplayAspect();
        camera.refreshViewportDimensions(configuration);
        assertFalse(CameraPresentationAccess.hasMargin(camera));
        manager.prepareDormantPresentation(null);
        manager.reset(0x300);
        for (int frame = 1; frame <= 4; frame++) step(0x300, frame);
        step(0x1400, 5);
        assertEquals(0, manager.dormantLayer.lastStateCount(), "NATIVE_4_3 records no presentation state");
    }
}
