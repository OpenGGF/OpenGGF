package com.openggf.level.rings;

import com.openggf.camera.Camera;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link com.openggf.game.internal.LostRingSpillAtOwnerTurn} on the shared object loop: an object's hurt claims
 * only the owner slot ({@code HurtPlayer}, Palmtree Panic/Player Object Collision.asm:229-238), and the owner's
 * {@code ObjLostRing_Init} (Level/_Objects/Ring/Main.asm:332-405) allocates the rest with first-free
 * {@code FindObjSlot} when the loop reaches it.
 */
class TestLostRingSpillAtOwnerTurn {
    private static final int X = 100;

    private ObjectManager objects;
    private TestSonic sonic;

    @BeforeEach
    void setUp() throws Exception {
        var module = new SonicCdGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        GraphicsManager.getInstance().initHeadless();
        sonic = new TestSonic();
        sonic.setRingCount(3);
        var level = GameServices.level();
        var camera = mock(Camera.class);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        var table = mock(com.openggf.level.objects.TouchResponseTable.class);
        when(table.getWidthRadius(anyInt())).thenReturn(8);
        when(table.getHeightRadius(anyInt())).thenReturn(8);
        var sprites = mock(com.openggf.sprites.managers.SpriteManager.class);
        when(sprites.getMainPlayable()).thenReturn(sonic);
        when(sprites.getAllSprites()).thenReturn(List.of(sonic));
        var services = new TestObjectServices() {
            @Override public void spawnLostRingsAfterCurrentFrame(PlayableEntity player, int frameCounter) {
                level.spawnLostRingsAfterCurrentFrame((AbstractPlayableSprite) player, frameCounter);
            }
        };
        services.withLevelManager(level).withCamera(camera).withSpriteManager(sprites).withGameModule(module)
                .withDebugOverlay(mock(com.openggf.debug.DebugOverlayManager.class));
        objects = new ObjectManager(List.of(), new SlotOnlyRegistry(), 0, null, table,
                GraphicsManager.getInstance(), camera, services);
        services.withDirectObjectManager(objects);
        objects.enableCounterBasedRespawn();
        com.openggf.level.objects.ObjectManagerInternalAccess.configureCounterSpawner(objects, module);
        objects.reset(0);
        setField(level, "objectManager", objects);
        setField(level, "ringManager", ringManager(level));
    }

    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
        SessionManager.clear();
    }

    @Test
    void ownerAheadOfTheLoopSpillsOnItsTurnIntoASlotFreedAfterTheHurt() {
        objects.addDynamicObjectAtSlot(new HurtsOnce(), 32);
        objects.addDynamicObjectAtSlot(new Inert() {
            @Override public void update(int clock, PlayableEntity player) {
                var pending = objects.activeObjectsOfType(LostRingObjectInstance.class);
                assertEquals(1, pending.size(), "the hurt stamps only the owner");
                assertTrue(pending.getFirst().isPendingSpillOwner());
                assertEquals(35, pending.getFirst().getSlotIndex());
                assertEquals(3, sonic.getRingCount(), "the bank waits for ObjLostRing_Init");
                setDestroyed(true);
            }
        }, 33);
        objects.addDynamicObjectAtSlot(new Inert(), 34);

        objects.update(0, sonic, List.of(), 1, false);

        assertEquals(0, sonic.getRingCount(), "the owner's init ran in the hurt's own pass");
        var rings = objects.activeObjectsOfType(LostRingObjectInstance.class);
        assertEquals(List.of(33, 35, 36), slots(rings),
                "the owner keeps slot 35; FindObjSlot then reuses 33, freed after the hurt");
        for (var ring : rings) {
            assertEquals((X << 8) + (ring.getSlotIndex() < 35 ? 0 : ring.getXVelForTest()), ring.getXSubpixelForTest(),
                    "only the owner and later slots run ObjLostRing_Main on this pass");
        }
    }

    @Test
    void playerTouchBeforeTheObjectPassClaimsOnlyOneSlot() {
        objects.addDynamicObjectAtSlot(new Inert() {
            @Override public void update(int clock, PlayableEntity player) { setDestroyed(true); }
        }, 32);
        GameServices.level().spawnLostRings(sonic, 1);

        var owners = objects.activeObjectsOfType(LostRingObjectInstance.class);
        assertEquals(1, owners.size(), "HurtPlayer must leave room for intervening objects");
        assertTrue(owners.getFirst().isPendingSpillOwner());
        assertEquals(33, owners.getFirst().getSlotIndex());
        assertEquals(3, sonic.getRingCount());

        objects.update(0, sonic, List.of(), 1, false);

        assertEquals(0, sonic.getRingCount());
        assertEquals(List.of(32, 33, 34), slots(objects.activeObjectsOfType(LostRingObjectInstance.class)),
                "An earlier slot can free between the player's turn and ObjLostRing_Init");
    }

    @Test
    void genericHazardAlsoSpillsOnItsOwnerTurn() {
        class Hazard extends Inert implements com.openggf.level.objects.TouchResponseProvider {
            @Override public int getCollisionFlags() { return 0x87; }
            @Override public int getCollisionProperty() { return 0; }
        }
        objects.addDynamicObjectAtSlot(new Hazard(), 32);
        objects.addDynamicObjectAtSlot(new Inert() {
            @Override public void update(int clock, PlayableEntity player) { setDestroyed(true); }
        }, 33);
        objects.snapshotTouchResponseState();
        objects.runTouchResponsesForPlayer(sonic, 1, true);
        assertTrue(sonic.getInvulnerable());
        assertEquals(3, sonic.getRingCount());
        assertEquals(List.of(34), slots(objects.activeObjectsOfType(LostRingObjectInstance.class)));

        objects.update(0, sonic, List.of(), 1, false);
        assertEquals(0, sonic.getRingCount());
        assertEquals(List.of(33, 34, 35), slots(objects.activeObjectsOfType(LostRingObjectInstance.class)));
    }

    @Test
    void ownerBehindTheLoopWaitsForTheNextPass() {
        objects.addDynamicObjectAtSlot(new HurtsOnce(), 33);

        objects.update(0, sonic, List.of(), 1, false);

        var pending = objects.activeObjectsOfType(LostRingObjectInstance.class);
        assertEquals(1, pending.size());
        assertTrue(pending.getFirst().isPendingSpillOwner());
        assertEquals(32, pending.getFirst().getSlotIndex());
        assertEquals(3, sonic.getRingCount());

        objects.update(0, sonic, List.of(), 2, false);

        assertEquals(0, sonic.getRingCount());
        assertEquals(List.of(32, 34, 35), slots(objects.activeObjectsOfType(LostRingObjectInstance.class)));
    }

    @Test
    void pendingOwnerReadsTheBankOnItsOwnTurn() {
        objects.addDynamicObjectAtSlot(new HurtsOnce(), 33);
        objects.update(0, sonic, List.of(), 1, false);
        assertEquals(3, sonic.getRingCount());
        sonic.addRings(1);
        objects.update(0, sonic, List.of(), 2, false);

        assertEquals(4, objects.activeObjectsOfType(LostRingObjectInstance.class).size(),
                "ObjLostRing_Init reads rings after the intervening pickup");
        assertEquals(0, sonic.getRingCount());
    }

    @Test
    void fullTableLeavesTheBankAndSpillsNothing() {
        objects.addDynamicObjectAtSlot(new HurtsOnce(), 32);
        objects.reserveAllButNFreeSlots(0);

        objects.update(0, sonic, List.of(), 1, false);
        objects.update(0, sonic, List.of(), 2, false);

        assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
        assertEquals(3, sonic.getRingCount(), "FindObjSlot failed, so HurtPlayer skips to .ClearCharge");
    }

    private static List<Integer> slots(List<LostRingObjectInstance> rings) {
        return rings.stream().map(AbstractObjectInstance::getSlotIndex).sorted().toList();
    }

    private RingManager ringManager(com.openggf.level.LevelManager level) {
        Pattern pattern = new Pattern();
        pattern.setPixel(0, 0, (byte) 1);
        RingFrame frame = new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, 0, false, false, 0)));
        List<RingFrame> frames = new ArrayList<>(List.of(frame, frame, frame));
        Pattern[] patterns = new Pattern[16];
        java.util.Arrays.fill(patterns, pattern);
        var rings = new RingManager(List.of(), new RingSpriteSheet(patterns, frames, 1, 1, 1, 2), level, null,
                GameServices.audio());
        rings.ensurePatternsCached(GraphicsManager.getInstance(), 0);
        return rings;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static class Inert extends AbstractObjectInstance {
        Inert() { super(new ObjectSpawn(X, X, 0x52, 0, 0, false, 0), "Inert"); }
        @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) {}
        @Override public void update(int clock, PlayableEntity player) {}
    }

    /** A CD object whose own turn reaches {@code HurtPlayer} (e.g. a spike or boss part). */
    private final class HurtsOnce extends Inert {
        private boolean hit;
        @Override public void update(int clock, PlayableEntity player) {
            if (hit) return;
            hit = true;
            GameServices.level().spawnLostRings(sonic, clock);
        }
    }

    private static final class SlotOnlyRegistry implements ObjectRegistry {
        @Override public ObjectInstance create(ObjectSpawn spawn) { return null; }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) {}
        @Override public String getPrimaryName(int objectId) { return "slot-only"; }
        @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_1; }
    }

    private static final class TestSonic extends AbstractPlayableSprite {
        private int rings;

        TestSonic() {
            super("TEST", (short) X, (short) X);
            setWidth(16);
            setHeight(32);
            setCentreX((short) X);
            setCentreY((short) X);
        }

        @Override protected void defineSpeeds() {}
        @Override protected void createSensorLines() {
            groundSensors = new com.openggf.physics.Sensor[0];
            ceilingSensors = new com.openggf.physics.Sensor[0];
            pushSensors = new com.openggf.physics.Sensor[0];
        }
        @Override public void draw() {}
        @Override public void addRings(int delta) { rings += delta; }
        @Override public int getRingCount() { return rings; }
        @Override public void setRingCount(int ringCount) { rings = ringCount; }
    }
}
