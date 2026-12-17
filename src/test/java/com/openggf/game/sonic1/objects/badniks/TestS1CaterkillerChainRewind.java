package com.openggf.game.sonic1.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Restoring a Caterkiller snapshot and replaying must reproduce the original run.
 * Each body segment follows its own cat_parent (the head or the segment ahead of it),
 * so the chain must survive a head reused in place and a head that has already left
 * the population (fragment debris, or segments waiting out a destroyed head's delete).
 * Origin: December 2026 held-rewind probe in MZ1, where restored segments followed
 * discarded pre-restore segments and detached debris vanished on restore.
 */
class TestS1CaterkillerChainRewind {

    private static final int REPLAY_FRAMES = 48;

    @BeforeEach
    void initHeadless() {
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void debrisOfADespawnedCaterkillerDoesNotJoinAWalkingNeighboursChain() throws Exception {
        // Facing left, a fragmented head flies left at -$200 and leaves the screen first,
        // while its rear segments fly right at $180/$200 (Cat_FragSpeed) towards the
        // walking neighbour, whose head is then the nearest live Caterkiller head.
        ObjectSpawn debrisSpawn = new ObjectSpawn(0x0030, 0x00A0, Sonic1ObjectIds.CATERKILLER, 0, 0, false, 20);
        ObjectSpawn walkerSpawn = new ObjectSpawn(0x00C0, 0x0080, Sonic1ObjectIds.CATERKILLER, 0, 0, false, 21);
        ObjectManager manager = harness(debrisSpawn, walkerSpawn);
        Sonic1CaterkillerBadnikInstance debrisHead = head(manager, debrisSpawn);
        landHead(debrisHead);
        landHead(head(manager, walkerSpawn));
        step(manager, 2);
        debrisHead.triggerFragmentFromBodyHit();
        despawn(manager, debrisHead);
        assertEquals(1, heads(manager).size(), "only the walking neighbour's head remains");
        assertEquals(6, bodies(manager).size(), "three walking segments and three pieces of debris");

        ObjectManagerSnapshot snapshot = manager.rewindSnapshottable().capture();
        List<String> original = record(manager, REPLAY_FRAMES);
        for (int restore = 0; restore < 3; restore++) {
            manager.setRewindInPlaceRestoreEnabledForTest(restore != 1);
            manager.rewindSnapshottable().restore(snapshot);
            snapshot = manager.rewindSnapshottable().capture();
            assertEquals(original, record(manager, REPLAY_FRAMES),
                    "replay after restore " + restore + " diverged from the original run");
        }
    }

    @Test
    void fragmentDebrisSurvivesRestoreAfterItsHeadHasDespawned() throws Exception {
        // Facing left, the head fragments leftwards at -$200 and leaves the screen first;
        // the rear segments fly right at $180/$200 (Cat_FragSpeed) and remain.
        ObjectManager manager = harness(new ObjectSpawn(0x0030, 0x00A0, Sonic1ObjectIds.CATERKILLER,
                0, 0, false, 21));
        Sonic1CaterkillerBadnikInstance head = only(manager, Sonic1CaterkillerBadnikInstance.class);
        landHead(head);
        step(manager, 2);
        head.triggerFragmentFromBodyHit();
        despawn(manager, head);
        List<Sonic1CaterkillerBodyInstance> debris = bodies(manager);
        assertFalse(debris.isEmpty(), "fragment debris outlives its head");
        assertTrue(debris.stream().allMatch(Sonic1CaterkillerBodyInstance::isFragmenting));

        ObjectManagerSnapshot snapshot = manager.rewindSnapshottable().capture();
        List<String> original = record(manager, REPLAY_FRAMES);
        for (int restore = 0; restore < 2; restore++) {
            manager.rewindSnapshottable().restore(snapshot);
            assertEquals(debris.size(), bodies(manager).size(),
                    "restore " + restore + " must keep head-less debris");
            assertEquals(original, record(manager, REPLAY_FRAMES),
                    "debris replay after restore " + restore + " diverged");
        }
    }

    @Test
    void segmentsWaitingOutADestroyedHeadReplayIdenticallyWithoutTheHead() throws Exception {
        ObjectManager manager = harness(new ObjectSpawn(0x00A0, 0x0080, Sonic1ObjectIds.CATERKILLER,
                0, 0, false, 22));
        Sonic1CaterkillerBadnikInstance head = only(manager, Sonic1CaterkillerBadnikInstance.class);
        landHead(head);
        step(manager, 9);
        // A touch response destroys the head before the object pass; that pass retires
        // its slot while the segments still follow it until the deferred delete latch.
        head.destroyBadnik(null);
        step(manager, 1);
        assertFalse(manager.getActiveObjects().contains(head), "the destroyed head has left the population");
        assertEquals(3, bodies(manager).size(), "segments outlive the head until its deferred delete");

        ObjectManagerSnapshot snapshot = manager.rewindSnapshottable().capture();
        List<String> original = record(manager, 6);
        assertTrue(bodies(manager).isEmpty(), "segments delete after the head's deferred latch");
        manager.rewindSnapshottable().restore(snapshot);
        assertEquals(3, bodies(manager).size(), "restore keeps the segments of a destroyed head");
        assertEquals(original, record(manager, 6), "segments diverged after restoring without their head");
    }

    private static void despawn(ObjectManager manager, Sonic1CaterkillerBadnikInstance head) {
        for (int frame = 0; manager.getActiveObjects().contains(head) && frame < 120; frame++) {
            step(manager, 1);
        }
        assertFalse(manager.getActiveObjects().contains(head), "the fragmented head despawns off-screen");
    }

    private static List<String> record(ObjectManager manager, int frames) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            step(manager, 1);
            StringBuilder row = new StringBuilder();
            for (ObjectInstance object : caterkillerObjects(manager)) {
                AbstractObjectInstance actor = (AbstractObjectInstance) object;
                row.append(actor.getSlotIndex()).append(':').append(object.getClass().getSimpleName())
                        .append('@').append(object.getX()).append(',').append(object.getY());
                if (object instanceof Sonic1CaterkillerBodyInstance body) {
                    row.append(body.isFragmenting() ? "F" : "").append('/').append(body.getMappingFrame());
                }
                row.append(' ');
            }
            rows.add(row.toString());
        }
        return rows;
    }

    private static void step(ObjectManager manager, int frames) {
        for (int i = 0; i < frames; i++) {
            manager.update(0, null, List.of(), 0, false);
        }
    }

    private static List<ObjectInstance> caterkillerObjects(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(object -> object instanceof Sonic1CaterkillerBadnikInstance
                        || object instanceof Sonic1CaterkillerBodyInstance)
                .filter(object -> !object.isDestroyed())
                .sorted(Comparator.comparingInt(object -> ((AbstractObjectInstance) object).getSlotIndex()))
                .toList();
    }

    private static List<Sonic1CaterkillerBodyInstance> bodies(ObjectManager manager) {
        return caterkillerObjects(manager).stream()
                .filter(Sonic1CaterkillerBodyInstance.class::isInstance)
                .map(Sonic1CaterkillerBodyInstance.class::cast)
                .toList();
    }

    private static List<Sonic1CaterkillerBadnikInstance> heads(ObjectManager manager) {
        return caterkillerObjects(manager).stream()
                .filter(Sonic1CaterkillerBadnikInstance.class::isInstance)
                .map(Sonic1CaterkillerBadnikInstance.class::cast)
                .toList();
    }

    private static Sonic1CaterkillerBadnikInstance head(ObjectManager manager, ObjectSpawn spawn) {
        // Heads have not moved yet when this is called.
        return heads(manager).stream().filter(head -> head.getX() == spawn.x()).findFirst().orElseThrow();
    }

    private static <T> T only(ObjectManager manager, Class<T> type) {
        List<T> matches = manager.getActiveObjects().stream().filter(type::isInstance).map(type::cast).toList();
        assertEquals(1, matches.size(), "expected one " + type.getSimpleName());
        return matches.getFirst();
    }

    /**
     * Cat_Main lands the head before creating its segments. This harness has no level
     * terrain, so complete that landing directly and run the real segment creation.
     */
    private static void landHead(Sonic1CaterkillerBadnikInstance head) throws Exception {
        Field initialized = Sonic1CaterkillerBadnikInstance.class.getDeclaredField("initialized");
        initialized.setAccessible(true);
        initialized.setBoolean(head, true);
        Method spawn = Sonic1CaterkillerBadnikInstance.class.getDeclaredMethod("spawnBodySegments");
        spawn.setAccessible(true);
        spawn.invoke(head);
    }

    private static ObjectManager harness(ObjectSpawn... spawns) {
        ObjectManager[] holder = new ObjectManager[1];
        Camera camera = new Camera() {
            @Override public short getX() { return 0; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 320; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
        GameStateManager gameState = new GameStateManager();
        ObjectServices services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return holder[0]; }
            @Override public Camera camera() { return camera; }
            @Override public GameStateManager gameState() { return gameState; }
        };
        ObjectManager manager = new ObjectManager(List.of(spawns), new Sonic1ObjectRegistry(), 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;
        manager.reset(0);
        assertEquals(spawns.length, heads(manager).size());
        return manager;
    }
}
