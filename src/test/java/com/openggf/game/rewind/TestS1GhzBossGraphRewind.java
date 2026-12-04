package com.openggf.game.rewind;

import com.openggf.camera.Camera;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.sonic1.objects.bosses.GHZBossWreckingBall;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.DynamicObjectRecreateContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRewindDynamicCodecs;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.boss.BossChildComponent;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS1GhzBossGraphRewind {

    private static final int APPROACH_TARGET_X = 0x2A00;
    private static final int DESCENT_TARGET_Y = 0x338;

    // Defeat conversion pass, following Obj3F init pass, then five eight-pass frames.
    private static final int ANCHOR_RETIRE_UPDATES = 42;

    private static final ObjectSpawn BOSS_SPAWN = new ObjectSpawn(
            0x0100,
            0x0100,
            Sonic1ObjectIds.GHZ_BOSS,
            0,
            0,
            false,
            10);

    @BeforeEach
    void initHeadless() {
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void finalHitCompletesTheSweepBeforeFreezingTheShipDuringExplosions() {
        var boss = new Sonic1GHZBossInstance(BOSS_SPAWN);
        var gameState = new GameStateManager();
        boss.setServices(new StubObjectServices() {
            @Override public GameStateManager gameState() { return gameState; }
        });
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        boss.getState().routineSecondary = 6;
        boss.getState().xVel = 0x100;
        boss.getState().yVel = 0;
        writeInt(boss, "timer", 20);
        writeInt(boss, "sineAngle", 0x3E);

        boss.collapseToFinalHit();
        boss.onPlayerAttack(player, null);
        boss.update(1, player);

        assertEquals(BOSS_SPAWN.x() + 1, boss.getX(), "BGHZ_ChgDir still calls BossMove");
        assertEquals(8, boss.getState().routineSecondary);
        assertEquals(0xB3, readInt(boss, "timer"), "BGHZ_Defeated seeds the next dispatch");
        assertEquals(0x40, readInt(boss, "sineAngle"));

        int frozenY = boss.getY();
        for (int pass = 0; pass < 0xB4; pass++) {
            boss.update(pass + 2, player);
            assertEquals(frozenY, boss.getY());
            assertEquals(0x40, readInt(boss, "sineAngle"));
        }
        assertEquals(10, boss.getState().routineSecondary);
        boss.update(0xB6, player);
        assertEquals(0x42, readInt(boss, "sineAngle"), "BGHZ_Recover resumes ShipUpdate");
    }

    @Test
    void ghzBossGraphRestoresWreckingBallAndParentSideLinks() {
        Harness harness = Harness.createWithBoss();
        ObjectManager objectManager = harness.objectManager();
        objectManager.setRewindInPlaceRestoreEnabledForTest(false);
        TestablePlayableSprite player = new TestablePlayableSprite(
                "sonic", (short) APPROACH_TARGET_X, (short) DESCENT_TARGET_Y);

        Sonic1GHZBossInstance boss = only(objectManager, Sonic1GHZBossInstance.class);
        spawnWreckingBallThroughBossUpdate(objectManager, boss, player);
        GHZBossWreckingBall ball = only(objectManager, GHZBossWreckingBall.class);
        seedBallScalars(ball);

        GhzGraph before = GhzGraph.fromLiveObjects(objectManager);
        assertEquals(5, before.parts().size(), "native anchor must own four links and the final ball");
        List<Integer> beforeSlots = before.parts().stream().map(GHZBossWreckingBall.NativeComponent::getSlotIndex).toList();
        Map<String, ObjectRefId> beforeIds = before.ids(objectManager);
        Map<String, Integer> beforeScalars = before.scalarSnapshot();
        RewindRegistry registry = new RewindRegistry();
        registry.register(objectManager.rewindSnapshottable());
        CompositeSnapshot snapshot = registry.capture();

        objectManager.removeDynamicObject(ball);
        GHZBossWreckingBall divergentBall = objectManager.createDynamicObject(
                () -> new GHZBossWreckingBall(boss));
        assertNotEquals(beforeIds.get("ball"), objectId(objectManager, divergentBall),
                "post-snapshot divergent dynamic child must not alias captured GHZ ball identity");

        registry.restore(snapshot);

        GhzGraph restored = GhzGraph.fromLiveObjects(objectManager);
        assertEquals(before.counts(), restored.counts(),
                "restore must not drop or duplicate the GHZ boss wrecking ball");
        assertEquals(beforeIds, restored.ids(objectManager),
                "restore must preserve captured GHZ wrecking ball identity");
        assertEquals(beforeScalars, restored.scalarSnapshot(),
                "compact restore must round-trip meaningful GHZ wrecking ball scalar state");
        assertEquals(beforeSlots, restored.parts().stream().map(GHZBossWreckingBall.NativeComponent::getSlotIndex).toList());
        for (int index = 0; index < before.parts().size(); index++) {
            assertNotSame(before.parts().get(index), restored.parts().get(index),
                    "each captured native component must be reconstructed with its original identity");
        }

        assertNotSame(before.boss(), restored.boss(),
                "test harness disables in-place restore so stale parent refs are observable");
        assertNotSame(before.ball(), restored.ball(),
                "restore must recreate the removed GHZ wrecking ball");
        assertSame(restored.boss(), readObject(restored.ball(), "parent"),
                "restored GHZ ball must point at the restored live GHZ boss");
        assertNotSame(before.boss(), readObject(restored.ball(), "parent"),
                "restored GHZ ball must not retain a stale pre-restore boss reference");
        assertSame(restored.ball(), readObject(restored.boss(), "wreckingBall"),
                "GHZ boss wreckingBall field must point at the restored live ball");
        assertEquals(0, identityFrequency(childComponents(restored.boss()), restored.ball()),
                "native anchor runs in its own SST slot rather than the ship's synthetic update list");
        assertEquals(restored.parts(), List.of((GHZBossWreckingBall.NativeComponent[])
                        readObject(restored.ball(), "components")),
                "the restored anchor must position the restored live component identities");
        for (GHZBossWreckingBall.NativeComponent part : restored.parts()) {
            assertSame(restored.boss(), readObject(part, "parent"));
            assertFalse(childComponents(restored.boss()).contains(part));
        }

        int ballCount = liveObjects(objectManager, GHZBossWreckingBall.class).size();
        spawnWreckingBallThroughBossUpdate(objectManager, restored.boss(), player);
        assertEquals(ballCount, liveObjects(objectManager, GHZBossWreckingBall.class).size(),
                "post-restore boss update must not spawn a duplicate wrecking ball");
        assertSame(restored.ball(), readObject(restored.boss(), "wreckingBall"),
                "post-restore update must keep the restored ball as the boss-owned child");
    }

    @Test
    void anchorRetirementClearsOnlyItsGraphEdgeWhileTheNativeBallSurvives() {
        Harness harness = Harness.createWithBoss();
        ObjectManager objectManager = harness.objectManager();
        objectManager.setRewindInPlaceRestoreEnabledForTest(false);
        TestablePlayableSprite player = new TestablePlayableSprite(
                "sonic", (short) APPROACH_TARGET_X, (short) DESCENT_TARGET_Y);
        Sonic1GHZBossInstance boss = only(objectManager, Sonic1GHZBossInstance.class);
        spawnWreckingBallThroughBossUpdate(objectManager, boss, player);
        GHZBossWreckingBall anchor = only(objectManager, GHZBossWreckingBall.class);
        for (int n = 0; n < 96; n++) objectManager.update(0, player, List.of(), 0, false);
        boss.getState().defeated = true;
        boss.getState().renderFlags |= 0x80;
        for (int n = 0; n < ANCHOR_RETIRE_UPDATES; n++) {
            objectManager.update(0, player, List.of(), 0, false);
        }
        assertTrue(anchor.isDestroyed(), "GBall_UpdateBase converts the anchor before the delayed ball");
        assertFalse(objectManager.getActiveObjects().contains(anchor));
        assertNull(readObject(boss, "wreckingBall"), "retirement must clear the dedicated anchor graph edge");
        assertEquals(1, liveObjects(objectManager, GHZBossWreckingBall.NativeComponent.class).size(),
                "the final ball independently survives the anchor and four links' Obj3F animations");
        assertTrue(childComponents(boss).isEmpty());
        GHZBossWreckingBall.NativeComponent survivingBall = only(
                objectManager, GHZBossWreckingBall.NativeComponent.class);
        ObjectRefId capturedId = objectId(objectManager, survivingBall);
        int capturedSlot = survivingBall.getSlotIndex();

        RewindRegistry registry = new RewindRegistry();
        registry.register(objectManager.rewindSnapshottable());
        CompositeSnapshot snapshot = registry.capture();
        List<String> expectedForward = remainingBallLifetime(objectManager, player);
        assertFalse(expectedForward.isEmpty(), "capture precedes the surviving ball's own remaining animation");
        assertDoesNotThrow(() -> registry.restore(snapshot),
                "capture at anchor retirement must retain the live ball without a stale root reference");
        Sonic1GHZBossInstance restoredBoss = only(objectManager, Sonic1GHZBossInstance.class);
        assertNull(readObject(restoredBoss, "wreckingBall"));
        GHZBossWreckingBall.NativeComponent restoredBall = only(
                objectManager, GHZBossWreckingBall.NativeComponent.class);
        assertNotSame(survivingBall, restoredBall);
        assertNotSame(boss, restoredBoss);
        assertEquals(capturedId, objectId(objectManager, restoredBall));
        assertEquals(capturedSlot, restoredBall.getSlotIndex());
        assertSame(restoredBoss, readObject(restoredBall, "parent"));
        assertTrue(childComponents(restoredBoss).isEmpty());
        assertEquals(expectedForward, remainingBallLifetime(objectManager, player),
                "the final native ball must independently finish the same Obj3F lifetime after anchor retirement");
    }

    private static List<String> remainingBallLifetime(ObjectManager manager, TestablePlayableSprite player) {
        List<String> rows = new java.util.ArrayList<>();
        for (int clock = 1; clock <= 100; clock++) {
            manager.update(0, player, List.of(), clock, false);
            List<GHZBossWreckingBall.NativeComponent> remaining = liveObjects(
                    manager, GHZBossWreckingBall.NativeComponent.class);
            if (remaining.isEmpty()) return rows;
            assertEquals(1, remaining.size());
            var ball = remaining.getFirst();
            rows.add(ball.getX() + ":" + ball.getY() + ":" + readInt(ball, "ballFrame")
                    + ":" + readInt(ball, "explosionFrame") + ":" + readInt(ball, "explosionDuration"));
        }
        throw new AssertionError("surviving native ball must release its slot after its remaining animation");
    }

    @Test
    void genericRecreateDropsGhzWreckingBallWhenRequiredLiveParentIsMissing() {
        Harness harness = Harness.create(List.of());
        ObjectManager objectManager = harness.objectManager();

        assertNull(genericRecreate(objectManager),
                "GHZ wrecking ball generic recreate must drop when no live GHZ boss exists");
    }

    @Test
    void ghzWreckingBallUsesRewindRecreatableWithoutExplicitS1DynamicCodec() {
        assertTrue(RewindRecreatable.class.isAssignableFrom(GHZBossWreckingBall.class),
                "GHZ wrecking ball must restore through RewindRecreatable");

    }

    @Test
    void ghzBossParentUsesGenericRecreateWithoutExplicitS1DynamicCodec() {
        assertTrue(RewindRecreatable.class.isAssignableFrom(Sonic1GHZBossInstance.class),
                "Sonic1GHZBossInstance must restore through RewindRecreatable graph recreate");

    }

    private static void spawnWreckingBallThroughBossUpdate(
            ObjectManager objectManager,
            Sonic1GHZBossInstance boss,
            TestablePlayableSprite player) {
        boss.getState().routineSecondary = 2;
        boss.getState().xFixed = APPROACH_TARGET_X << 16;
        boss.getState().yFixed = DESCENT_TARGET_Y << 16;
        boss.getState().x = APPROACH_TARGET_X;
        boss.getState().y = DESCENT_TARGET_Y;
        boss.getState().xVel = 0;
        boss.getState().yVel = 0;
        boss.update(boss.getState().lastUpdatedVIntRunCount + 1, player);
        objectManager.update(0, player, List.of(), 0, false);
    }

    private static ObjectInstance genericRecreate(ObjectManager objectManager) {
        ObjectSpawn spawn = new ObjectSpawn(
                APPROACH_TARGET_X,
                DESCENT_TARGET_Y,
                Sonic1ObjectIds.BOSS_BALL,
                0,
                0,
                false,
                0);
        return ObjectRewindDynamicCodecs.genericRecreate(
                new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.DynamicObjectEntry(
                        GHZBossWreckingBall.class.getName(), spawn, 0, emptyState()),
                new DynamicObjectRecreateContext(objectManager));
    }

    private static PerObjectRewindSnapshot emptyState() {
        return new PerObjectRewindSnapshot(
                false, false, false, 0, 0, 0, 0, false, 0,
                false, false, 0, -1, null, null, null);
    }

    private static void seedBallScalars(GHZBossWreckingBall ball) {
        writeInt(ball, "angle", 0x3456);
        writeInt(ball, "swingParam", 0x0120);
        writeBoolean(ball, "swingForward", true);
        writeBoolean(ball, "chainFullyExtended", true);
        writeInt(ball, "verticalOffset", 0x20);
        writeInt(ball, "anchorX", 0x2A10);
        writeInt(ball, "anchorY", 0x0348);
        writeInt(ball, "anchorFrame", 1);
        writeBoolean(ball, "parentDefeated", false);
    }

    private static ObjectRefId objectId(ObjectManager objectManager, ObjectInstance object) {
        ObjectRefId id = objectManager.captureIdentityContext().requireIdentityTable().idFor(object);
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

    @SuppressWarnings("unchecked")
    private static List<BossChildComponent> childComponents(Sonic1GHZBossInstance boss) {
        return (List<BossChildComponent>) readObject(boss, "childComponents");
    }

    private static int identityFrequency(List<?> values, Object expected) {
        int count = 0;
        for (Object value : values) {
            if (value == expected) {
                count++;
            }
        }
        return count;
    }

    private static Object readObject(Object target, String fieldName) {
        try {
            return findField(target.getClass(), fieldName).get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read " + fieldName + " from " + target.getClass(), e);
        }
    }

    private static int readInt(Object target, String fieldName) {
        try {
            return findField(target.getClass(), fieldName).getInt(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read " + fieldName + " from " + target.getClass(), e);
        }
    }

    private static boolean readBoolean(Object target, String fieldName) {
        try {
            return findField(target.getClass(), fieldName).getBoolean(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read " + fieldName + " from " + target.getClass(), e);
        }
    }

    private static void writeInt(Object target, String fieldName, int value) {
        try {
            findField(target.getClass(), fieldName).setInt(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to write " + fieldName + " on " + target.getClass(), e);
        }
    }

    private static void writeBoolean(Object target, String fieldName, boolean value) {
        try {
            findField(target.getClass(), fieldName).setBoolean(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to write " + fieldName + " on " + target.getClass(), e);
        }
    }

    private static Field findField(Class<?> type, String fieldName) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Walk superclass chain.
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private record GhzGraph(Sonic1GHZBossInstance boss, GHZBossWreckingBall ball,
                            List<GHZBossWreckingBall.NativeComponent> parts) {
        static GhzGraph fromLiveObjects(ObjectManager objectManager) {
            return new GhzGraph(
                    only(objectManager, Sonic1GHZBossInstance.class),
                    only(objectManager, GHZBossWreckingBall.class),
                    liveObjects(objectManager, GHZBossWreckingBall.NativeComponent.class));
        }

        Map<Class<?>, Integer> counts() {
            Map<Class<?>, Integer> counts = new LinkedHashMap<>();
            counts.put(Sonic1GHZBossInstance.class, 1);
            counts.put(GHZBossWreckingBall.class, 1);
            counts.put(GHZBossWreckingBall.NativeComponent.class, parts.size());
            return counts;
        }

        Map<String, ObjectRefId> ids(ObjectManager objectManager) {
            Map<String, ObjectRefId> ids = new LinkedHashMap<>();
            ids.put("boss", objectId(objectManager, boss));
            ids.put("ball", objectId(objectManager, ball));
            for (int index = 0; index < parts.size(); index++) {
                ids.put("component" + index, objectId(objectManager, parts.get(index)));
            }
            return ids;
        }

        Map<String, Integer> scalarSnapshot() {
            Map<String, Integer> scalars = new LinkedHashMap<>();
            scalars.put("angle", readInt(ball, "angle"));
            scalars.put("swingParam", readInt(ball, "swingParam"));
            scalars.put("swingForward", readBoolean(ball, "swingForward") ? 1 : 0);
            scalars.put("chainFullyExtended", readBoolean(ball, "chainFullyExtended") ? 1 : 0);
            scalars.put("verticalOffset", readInt(ball, "verticalOffset"));
            scalars.put("anchorX", readInt(ball, "anchorX"));
            scalars.put("anchorY", readInt(ball, "anchorY"));
            scalars.put("anchorFrame", readInt(ball, "anchorFrame"));
            for (int index = 0; index < parts.size(); index++) {
                scalars.put("componentFrame" + index, readInt(parts.get(index), "ballFrame"));
                scalars.put("componentDistance" + index, readInt(parts.get(index), "distance"));
            }
            scalars.put("parentDefeated", readBoolean(ball, "parentDefeated") ? 1 : 0);
            return scalars;
        }
    }

    private record Harness(ObjectManager objectManager) {
        static Harness createWithBoss() {
            return create(List.of(BOSS_SPAWN));
        }

        static Harness create(List<ObjectSpawn> spawns) {
            ObjectManager[] holder = new ObjectManager[1];
            Camera camera = mockCameraAtOrigin();
            ObjectServices services = new StubObjectServices() {
                @Override public ObjectManager objectManager() { return holder[0]; }
                @Override public Camera camera() { return camera; }
                @Override public RomByteReader romReader() { return null; }
            };
            ObjectManager objectManager = new ObjectManager(
                    spawns,
                    new Sonic1ObjectRegistry(),
                    0,
                    null,
                    null,
                    GraphicsManager.getInstance(),
                    camera,
                    services);
            holder[0] = objectManager;
            objectManager.reset(0);
            return new Harness(objectManager);
        }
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
