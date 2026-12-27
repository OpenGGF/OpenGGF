package com.openggf.game.rewind;

import com.openggf.camera.Camera;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameStateManager;
import com.openggf.game.RespawnState;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1LamppostObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1LamppostTwirlInstance;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.CheckpointDongleInstance;
import com.openggf.game.sonic2.objects.CheckpointObjectInstance;
import com.openggf.game.sonic2.objects.CheckpointStarInstance;
import com.openggf.game.sonic2.objects.Sonic2ObjectRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.Sonic3kStarPostBonusStarChild;
import com.openggf.game.sonic3k.objects.Sonic3kStarPostObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kStarPostStarChild;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checkpoint children across all three cartridges. Sonic 2’s four special-stage
 * stars (Obj79_Star) carry no parent pointer and move their dynamic spawn along the
 * orbit every frame. Restore must use their recorded owner. The dongle
 * (Obj79_Dongle) only pokes its post on expiry and outlives an unloaded post
 * (docs/s2disasm/s2.asm:44704-44713, 44842-44947).
 */
@ExtendWith(SingletonResetExtension.class)
class TestCheckpointStarpostGraphRewind {

    /** Two posts at the same centre: identity, not position, must pick the owner. */
    private static final ObjectSpawn TWIN_A =
            new ObjectSpawn(0x0100, 0x00A0, Sonic2ObjectIds.CHECKPOINT, 1, 0, false, 20);
    private static final ObjectSpawn TWIN_B =
            new ObjectSpawn(0x0100, 0x00A0, Sonic2ObjectIds.CHECKPOINT, 2, 0, false, 21);
    private static final ObjectSpawn LONE_POST =
            new ObjectSpawn(0x00C0, 0x00B0, Sonic2ObjectIds.CHECKPOINT, 3, 0, false, 22);

    @BeforeEach
    void initHeadless() {
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lamppostWaitsForDebugOrSignedPlayerControlToEnd(boolean debug) {
        var harness = Harness.create(SonicGame.SONIC_1, new Sonic1ObjectRegistry(), List.of(
                new ObjectSpawn(0x100, 0xA0, Sonic1ObjectIds.LAMPPOST, 1, 0, false, 10)));
        var pole = only(harness.manager, Sonic1LamppostObjectInstance.class);
        var sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x100);
        sonic.setCentreY((short) 0xA0);
        sonic.setDebugMode(debug);
        sonic.setObjectControlled(!debug);
        int before = harness.checkpointState.getLastCheckpointIndex();
        pole.update(0, sonic);
        assertEquals(before, harness.checkpointState.getLastCheckpointIndex());

        sonic.setDebugMode(false);
        sonic.setObjectControlled(true);
        sonic.setObjectControlAllowsCpu(true);
        pole.update(1, sonic);
        assertEquals(1, harness.checkpointState.getLastCheckpointIndex(), "sign-clear control still allows interaction");
    }

    @Test
    void lamppostTwirlFinishesOnTheRecreatedPoleAfterMidSwingRestore() {
        var world = Harness.create(SonicGame.SONIC_1, new Sonic1ObjectRegistry(), List.of(
                new ObjectSpawn(0x100, 0xA0, Sonic1ObjectIds.LAMPPOST, 1, 0, false, 10))).manager;
        var pole = only(world, Sonic1LamppostObjectInstance.class);
        var twirl = world.createDynamicObject(() -> new Sonic1LamppostTwirlInstance(pole));
        for (int frame = 0; frame < 12; frame++) twirl.update(frame, null);
        var rewind = registryFor(world);
        var snapshot = rewind.capture();
        world.removeDynamicObject(twirl);
        rewind.restore(snapshot);
        var restored = only(world, Sonic1LamppostTwirlInstance.class);
        assertNotSame(twirl, restored);
        assertNotSame(pole, only(world, Sonic1LamppostObjectInstance.class));
        assertSame(only(world, Sonic1LamppostObjectInstance.class), readObjectField(restored, "parent"));
        for (int frame = 12; frame <= 0x20; frame++) {
            assertEquals(false, readObjectField(restored, "finished"));
            restored.update(frame, null);
        }
        assertEquals(true, readObjectField(restored, "finished"));
        assertFalse(restored.isDestroyed(), "the centred ball remains on the pole");
    }

    @Test
    void starPostRetainsItsTurningStarAndBonusStageChoice() {
        var world = Harness.create(SonicGame.SONIC_3K, new Sonic3kObjectRegistry(), List.of(
                new ObjectSpawn(0x100, 0xA0, Sonic3kObjectIds.STAR_POST, 1, 0, false, 30))).manager;
        var post = only(world, Sonic3kStarPostObjectInstance.class);
        var star = world.createDynamicObject(() -> new Sonic3kStarPostStarChild(post));
        var red = Sonic3kStarPostObjectInstance.BonusStarVariant.RED;
        var bonus = world.createDynamicObject(() -> new Sonic3kStarPostBonusStarChild(post, 0x40, red));
        for (int frame = 0; frame < 12; frame++) {
            star.update(frame, null);
            bonus.update(frame, null);
        }
        var rewind = registryFor(world);
        var snapshot = rewind.capture();
        world.removeDynamicObject(star);
        world.removeDynamicObject(bonus);
        rewind.restore(snapshot);
        var live = only(world, Sonic3kStarPostObjectInstance.class);
        var turning = only(world, Sonic3kStarPostStarChild.class);
        var orbiting = only(world, Sonic3kStarPostBonusStarChild.class);
        assertNotSame(post, live);
        assertNotSame(star, turning);
        assertNotSame(bonus, orbiting);
        assertSame(live, readObjectField(turning, "parent"));
        assertSame(live, readObjectField(orbiting, "parentStarPost"));
        assertSame(red, readObjectField(orbiting, "variant"));
        assertEquals(bonus.getX(), orbiting.getX());
        assertEquals(bonus.getY(), orbiting.getY());
        for (int frame = 12; frame <= 0x20; frame++) {
            assertFalse(turning.isDestroyed());
            turning.update(frame, null);
        }
        assertTrue(turning.isDestroyed());
    }

    @Test
    void orbitingStarsRestoreRepeatedlyWithTheirCapturedPostAndStillEnterTheSpecialStage() {
        Harness harness = Harness.create(List.of(TWIN_A, TWIN_B));
        ObjectManager objectManager = harness.objectManager();
        CheckpointObjectInstance owner = liveCheckpoint(objectManager, TWIN_B.subtype());
        activate(owner, 50);
        List<CheckpointStarInstance> stars = liveObjects(objectManager, CheckpointStarInstance.class);
        assertEquals(4, stars.size(), "Obj79_MakeSpecialStars allocates four stars");
        // Run past loc_1F5BE so collision_flags is $D8 and every star has left the
        // post centre: its dynamic spawn x/y now follows the orbit.
        for (int frame = 0; frame < 0x90; frame++) {
            for (CheckpointStarInstance star : stars) {
                star.update(frame, null);
            }
        }
        for (CheckpointStarInstance star : stars) {
            assertEquals(0xD8, star.getCollisionFlags());
            assertNotEquals(owner.getCenterY(), star.getSpawn().y(),
                    "fixture must move the star's dynamic spawn off the post centre");
        }

        RewindRegistry registry = registryFor(objectManager);
        List<ObjectRefId> starIds = stars.stream().map(star -> objectId(objectManager, star)).toList();
        CompositeSnapshot snapshot = registry.capture();
        for (CheckpointStarInstance star : stars) {
            objectManager.removeDynamicObject(star);
        }
        registry.restore(snapshot);

        List<CheckpointStarInstance> restored = liveObjects(objectManager, CheckpointStarInstance.class);
        assertEquals(4, restored.size(), "every orbiting star must survive restore");
        assertNotSame(owner, liveCheckpoint(objectManager, TWIN_B.subtype()));
        assertRestoredStars(objectManager, stars, starIds, restored);

        // Repeated restore: advance, capture the restored population, perturb, restore.
        for (CheckpointStarInstance star : restored) {
            star.update(0x90, null);
        }
        List<ObjectRefId> secondIds = restored.stream().map(star -> objectId(objectManager, star)).toList();
        CompositeSnapshot second = registry.capture();
        for (CheckpointStarInstance star : restored) {
            objectManager.removeDynamicObject(star);
        }
        registry.restore(second);
        List<CheckpointStarInstance> again = liveObjects(objectManager, CheckpointStarInstance.class);
        assertEquals(4, again.size(), "stars must survive a second restore of a restored population");
        assertRestoredStars(objectManager, restored, secondIds, again);

        // Obj79_Star checks bit 0, so a sidekick touch alone cannot enter (s2.asm:44872-44880).
        TestablePlayableSprite sidekick = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        sidekick.setCpuControlled(true);
        CheckpointStarInstance touched = again.getFirst();
        touched.onTouchResponse(sidekick, new TouchResponseResult(0, 0, 0, TouchCategory.SPECIAL), 1);
        touched.update(0x91, null);
        assertEquals(0, harness.specialStageRequests);

        // Knuckles as main character: +1 enters and marks the post used.
        TestablePlayableSprite knuckles = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        touched.onTouchResponse(knuckles, new TouchResponseResult(0, 0, 0, TouchCategory.SPECIAL), 2);
        touched.update(0x92, null);
        assertEquals(1, harness.specialStageRequests, "restored star must still enter the special stage");
        assertTrue(harness.checkpointState.isUsedForSpecialStage(),
                "special stage entry must mark the post used so its stars do not respawn");
    }

    @Test
    void childrenOfAnAbsentPostStillRestoreAndRunWithoutBorrowingAnotherPost() {
        Harness harness = Harness.create(List.of(LONE_POST));
        ObjectManager objectManager = harness.objectManager();
        CheckpointObjectInstance unrelated = liveCheckpoint(objectManager, LONE_POST.subtype());
        // The owning post is dynamic so it can leave the population before capture,
        // modelling a post unloaded while its dongle and stars still run.
        CheckpointObjectInstance owner = objectManager.createDynamicObject(
                () -> new CheckpointObjectInstance(
                        new ObjectSpawn(LONE_POST.x(), LONE_POST.y(), Sonic2ObjectIds.CHECKPOINT, 4, 0, false, 23),
                        "Checkpoint"));
        activate(owner, 50);
        List<CheckpointStarInstance> stars = liveObjects(objectManager, CheckpointStarInstance.class);
        CheckpointDongleInstance dongle = only(objectManager, CheckpointDongleInstance.class);
        for (int frame = 0; frame < 0x81; frame++) {
            for (CheckpointStarInstance star : stars) {
                star.update(frame, null);
            }
        }
        // Obj79_Dongle (s2.asm:44704-44713) still moves on the zero tick.
        for (int frame = 0; frame < 0x20; frame++) {
            dongle.update(frame, null);
        }
        assertFalse(dongle.isDestroyed());
        assertEquals(0, readIntField(dongle, "lifetime"));
        objectManager.removeDynamicObject(owner);

        RewindRegistry registry = registryFor(objectManager);
        CompositeSnapshot snapshot = registry.capture();
        for (CheckpointStarInstance star : stars) {
            objectManager.removeDynamicObject(star);
        }
        objectManager.removeDynamicObject(dongle);
        registry.restore(snapshot);

        List<CheckpointStarInstance> restoredStars = liveObjects(objectManager, CheckpointStarInstance.class);
        CheckpointDongleInstance restoredDongle = only(objectManager, CheckpointDongleInstance.class);
        assertEquals(4, restoredStars.size(), "Obj79_Star has no parent pointer and outlives its post");
        for (CheckpointStarInstance star : restoredStars) {
            assertNull(readObjectField(star, "parentCheckpoint"), "an absent post must not be replaced");
            assertEquals(0xD8, star.getCollisionFlags());
        }
        assertNull(readObjectField(restoredDongle, "parent"),
                "the dongle must not adopt the unrelated post at the same centre");
        assertNotSame(unrelated, liveCheckpoint(objectManager, LONE_POST.subtype()));
        unrelated = liveCheckpoint(objectManager, LONE_POST.subtype());
        int unrelatedAnim = readIntField(unrelated, "animId");
        assertEquals(0, readIntField(restoredDongle, "lifetime"));
        assertFalse(restoredDongle.isDestroyed());
        restoredDongle.update(0, null);
        assertTrue(restoredDongle.isDestroyed(), "an orphaned dongle still expires");
        assertEquals(unrelatedAnim, readIntField(unrelated, "animId"));

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        CheckpointStarInstance touched = restoredStars.getFirst();
        touched.onTouchResponse(sonic, new TouchResponseResult(0, 0, 0, TouchCategory.SPECIAL), 1);
        touched.update(0x81, null);
        assertEquals(1, harness.specialStageRequests);
        assertTrue(harness.checkpointState.isUsedForSpecialStage());
    }

    @Test
    void dongleRestoresWithItsCapturedTwinAndCallsBackOnExpiry() {
        Harness harness = Harness.create(List.of(TWIN_A, TWIN_B));
        ObjectManager objectManager = harness.objectManager();
        CheckpointObjectInstance owner = liveCheckpoint(objectManager, TWIN_B.subtype());
        CheckpointObjectInstance twin = liveCheckpoint(objectManager, TWIN_A.subtype());
        activate(owner, 0);
        CheckpointDongleInstance dongle = only(objectManager, CheckpointDongleInstance.class);
        for (int frame = 0; frame < 0x1F; frame++) {
            dongle.update(frame, null);
        }
        assertFalse(dongle.isDestroyed());
        assertEquals(1, readIntField(dongle, "lifetime"));

        RewindRegistry registry = registryFor(objectManager);
        CompositeSnapshot snapshot = registry.capture();
        objectManager.removeDynamicObject(dongle);
        registry.restore(snapshot);

        CheckpointDongleInstance restored = only(objectManager, CheckpointDongleInstance.class);
        assertNotSame(dongle, restored);
        assertNotSame(owner, liveCheckpoint(objectManager, TWIN_B.subtype()));
        owner = liveCheckpoint(objectManager, TWIN_B.subtype());
        twin = liveCheckpoint(objectManager, TWIN_A.subtype());
        assertSame(owner, readObjectField(restored, "parent"));
        int twinAnim = readIntField(twin, "animId");
        assertEquals(1, readIntField(restored, "lifetime"));
        int ownerAnim = readIntField(owner, "animId");
        restored.update(0, null);
        assertEquals(0, readIntField(restored, "lifetime"));
        assertFalse(restored.isDestroyed());
        assertEquals(ownerAnim, readIntField(owner, "animId"));
        int lastX = restored.getX();
        int lastY = restored.getY();
        restored.update(1, null);
        assertTrue(restored.isDestroyed());
        assertEquals(lastX, restored.getX(), "expiry bypasses Obj79_MoveDonglyThing");
        assertEquals(lastY, restored.getY());
        assertEquals(2, readIntField(owner, "animId"), "Obj79_Dongle sets its own post's anim to 2");
        assertEquals(twinAnim, readIntField(twin, "animId"));
    }

    private static void assertRestoredStars(ObjectManager objectManager, List<CheckpointStarInstance> before,
            List<ObjectRefId> beforeIds, List<CheckpointStarInstance> restored) {
        var owner = liveCheckpoint(objectManager, TWIN_B.subtype());
        var twin = liveCheckpoint(objectManager, TWIN_A.subtype());
        List<ObjectRefId> restoredIds = new ArrayList<>();
        for (CheckpointStarInstance star : restored) {
            restoredIds.add(objectId(objectManager, star));
            assertFalse(before.contains(star), "restore must recreate the removed star");
            Object parent = readObjectField(star, "parentCheckpoint");
            assertSame(owner, parent, "star must relink to its captured post, not the twin at the same centre");
            assertNotSame(twin, parent);
            assertEquals(0xD8, star.getCollisionFlags(), "restored star keeps its special stage collision");
        }
        assertEquals(beforeIds, restoredIds, "star identities and slot order must be preserved");
        for (int i = 0; i < before.size(); i++) {
            for (String field : List.of("centerX", "centerY", "angle", "lifetime", "animFrame",
                    "currentX", "currentY", "mappingFrame", "collisionEnabled")) {
                assertEquals(readObjectField(before.get(i), field), readObjectField(restored.get(i), field),
                        "CheckpointStarInstance." + field + " must restore exactly");
            }
        }
    }

    private static final class Harness {
        ObjectManager manager;
        final CheckpointState checkpointState = new CheckpointState();
        final GameStateManager state = new GameStateManager();
        int specialStageRequests;

        static Harness create(List<ObjectSpawn> spawns) {
            return create(SonicGame.SONIC_2, new Sonic2ObjectRegistry(), spawns);
        }

        static Harness create(SonicGame game, ObjectRegistry registry, List<ObjectSpawn> spawns) {
            TestEnvironment.configureGameModuleFixture(game);
            Harness harness = new Harness();
            Camera camera = mockCameraAtOrigin();
            ObjectServices services = new StubObjectServices() {
                private final WaterSystem water = new WaterSystem();
                @Override public WaterSystem waterSystem() { return water; }
                @Override public ObjectManager objectManager() { return harness.manager; }
                @Override public GameStateManager gameState() { return harness.state; }
                @Override public Camera camera() { return camera; }
                @Override public RespawnState checkpointState() { return harness.checkpointState; }
                @Override public void requestSpecialStageEntry() { harness.specialStageRequests++; }
            };
            ObjectManager objectManager = new ObjectManager(spawns, registry, 0, null, null,
                    GraphicsManager.getInstance(), camera, services);
            harness.manager = objectManager;
            objectManager.reset(0);
            objectManager.setRewindInPlaceRestoreEnabledForTest(false);
            return harness;
        }

        ObjectManager objectManager() {
            return manager;
        }
    }

    private static void activate(CheckpointObjectInstance post, int rings) {
        var sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0) {
            @Override public int getRingCount() { return rings; }
        };
        sonic.setCentreX((short) post.getCenterX());
        sonic.setCentreY((short) post.getCenterY());
        post.update(0, sonic);
    }

    private static CheckpointObjectInstance liveCheckpoint(ObjectManager objectManager, int subtype) {
        List<CheckpointObjectInstance> matches = liveObjects(objectManager, CheckpointObjectInstance.class).stream()
                .filter(post -> post.getCheckpointIndex() == subtype)
                .toList();
        assertEquals(1, matches.size(), "expected one live checkpoint with subtype " + subtype);
        return matches.getFirst();
    }

    private static RewindRegistry registryFor(ObjectManager objectManager) {
        RewindRegistry rewindRegistry = new RewindRegistry();
        rewindRegistry.register(objectManager.rewindSnapshottable());
        return rewindRegistry;
    }

    private static ObjectRefId objectId(ObjectManager objectManager, ObjectInstance object) {
        RewindIdentityTable table = objectManager.captureIdentityContext().requireIdentityTable();
        ObjectRefId id = table.idFor(object);
        assertNotNull(id, "ObjectManager capture identity table must register " + object.getClass());
        return id;
    }

    private static <T extends ObjectInstance> T only(ObjectManager objectManager, Class<T> type) {
        List<T> matches = liveObjects(objectManager, type);
        assertEquals(1, matches.size(), "expected exactly one live " + type.getSimpleName());
        return matches.getFirst();
    }

    private static <T extends ObjectInstance> List<T> liveObjects(ObjectManager objectManager, Class<T> type) {
        return objectManager.getActiveObjects().stream()
                .filter(object -> object.getClass() == type && !object.isDestroyed())
                .map(type::cast)
                .toList();
    }

    private static int readIntField(Object target, String fieldName) {
        return (Integer) readObjectField(target, fieldName);
    }

    private static Object readObjectField(Object target, String fieldName) {
        try {
            return findField(target.getClass(), fieldName).get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read " + fieldName + " from " + target.getClass(), e);
        }
    }

    private static Field findField(Class<?> type, String fieldName) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // keep walking
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static Camera mockCameraAtOrigin() {
        return new Camera() {
            @Override public short getX() { return 0; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 320; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
    }
}
