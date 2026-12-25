package com.openggf.game.soniccd.objects.ttz;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.schema.RewindSchemaRegistry;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.Sonic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TestTtzRewindRestore {

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void compactSchemaCapturesAllTtzGraphLinksAndSlots() throws Exception {
        assertCompactCaptures(ObjTagaTaga.class, "missiles");
        assertCompactCaptures(ObjTagaTaga.Missile.class, "parentSlot", "parentStateId", "routine", "xFixed", "yFixed");
        assertCompactCaptures(ObjMace.class, "parts", "angle", "step");
        assertCompactCaptures(ObjMacePart.class, "parentSlot", "initialised", "targetX", "targetY");
        assertCompactCaptures(ObjFallSpikes.class, "tip", "routine", "yFixed");
        assertCompactCaptures(ObjFallSpikesTip.class, "parentSlot", "yFixed");
        assertCompactCaptures(TtzHMoveBlock.class, "routine", "xFixed", "var3c", "var3d", "var36", "sheet");
        assertCompactCaptures(ObjPlatformChain.class, "index", "routine", "centreX", "centreY", "angle", "step");
    }

    @Test
    void tagaTagaRestoresCarriedAndLaunchedMissilesAndClearsRetiredReferences() {
        ObjectSpawn spacerSpawn = spawn(0x320, 0x180, 0x37, 0);
        ObjectSpawn tagaSpawn = spawn(0x340, 0x180, 0x2D, 0);
        Harness h = createHarness(List.of(spacerSpawn, tagaSpawn),
                s -> s.objectId() == 0x2D ? new ObjTagaTaga(s) : new ObjStationarySpikeBall(s));
        Sonic player = new Sonic("sonic", (short) 0x200, (short) 0x180);
        h.camera.setFocusedSprite(player);
        // Spacer takes slot 0 and Taga-Taga takes slot 1; retiring spacer frees slot 0 before init
        // so FindObjSlot allocates missiles into lower free slots.
        h.camera.setX((short) 0x2C0);
        h.camera.setY((short) 0x100);
        h.objects.reset(h.camera.getX());
        h.step(1, player);
        ObjStationarySpikeBall spacer = activeSingle(h.objects, ObjStationarySpikeBall.class);
        spacer.setDestroyed(true);
        h.step(2, player);

        ObjTagaTaga taga = activeSingle(h.objects, ObjTagaTaga.class);
        taga.run(player);
        List<ObjTagaTaga.Missile> initialMissiles = activeSorted(h.objects, ObjTagaTaga.Missile.class);
        assertEquals(3, initialMissiles.size());
        assertTrue(initialMissiles.getFirst().getSlotIndex() < taga.getSlotIndex(),
                "FindObjSlot must allocate lower free slots before the parent slot");

        // Real construction owner and FindObjSlot timing (missiles fill from slot 0 before/around parent).
        ObjectManagerSnapshot carrySnap = h.objects.rewindSnapshottable().capture();
        ObjectRefId tagaId = h.objects.captureIdentityContext().requireIdentityTable().encodeObject(taga);
        List<ObjectManagerSnapshot.DynamicObjectEntry> missileEntries = carrySnap.dynamicObjects().stream()
                .filter(e -> e.className().equals(ObjTagaTaga.Missile.class.getName()))
                .toList();
        assertEquals(3, missileEntries.size());
        for (var entry : missileEntries) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertEquals(tagaId, entry.constructionFamily().parentId());
        }

        // Destructive restore during patrol preserves parent->missiles links and motion.
        var savedCarry = h.rewind.capture();
        taga.run(player);
        h.step(1, player);
        List<String> expectedCarry = describePositions(h.objects, ObjTagaTaga.Missile.class);

        h.rewind.restore(savedCarry);
        ObjTagaTaga restoredTaga = activeSingle(h.objects, ObjTagaTaga.class);
        assertNotSame(taga, restoredTaga);
        List<ObjTagaTaga.Missile> restoredMissiles = activeSorted(h.objects, ObjTagaTaga.Missile.class);
        assertEquals(3, restoredMissiles.size());
        for (int i = 0; i < 3; i++) {
            assertNotSame(initialMissiles.get(i), restoredMissiles.get(i));
            assertEquals(initialMissiles.get(i).getSlotIndex(), restoredMissiles.get(i).getSlotIndex());
        }
        restoredTaga.run(player);
        h.step(1, player);
        assertEquals(expectedCarry, describePositions(h.objects, ObjTagaTaga.Missile.class));

        // Unloading a carried missile clears its parent link so capture never sees a stale reference.
        ObjTagaTaga.Missile unloaded = restoredMissiles.getFirst();
        unloaded.setDestroyed(true);
        h.objects.removeDynamicObject(unloaded);
        assertDoesNotThrow(() -> h.rewind.capture());

        // Trigger launch, retire launched missiles off the bottom of the screen, and capture without stale missiles[].
        h.rewind.restore(savedCarry);
        ObjTagaTaga launchTaga = activeSingle(h.objects, ObjTagaTaga.class);
        player.setCentreX((short) (launchTaga.getX() - 0x40));
        player.setCentreY((short) (launchTaga.getY() - 0x10));
        launchTaga.run(player); // enters routine 4 (windUp), timer = 0x3C
        assertEquals(4, launchTaga.routine());
        for (int i = 0; i <= 0x3C; i++) {
            launchTaga.run(player);
            h.step(i + 2, player);
        }
        assertEquals(6, launchTaga.routine());

        // Advance flying missiles until all three drop past player.y + $E0 and unload.
        int frames = 0;
        while (!activeSorted(h.objects, ObjTagaTaga.Missile.class).isEmpty() && frames < 180) {
            launchTaga.run(player);
            h.step(100 + frames, player);
            frames++;
        }
        assertTrue(activeSorted(h.objects, ObjTagaTaga.Missile.class).isEmpty(), "launched missiles should retire");
        // Previously crashed with: Invalid rewind reference at ObjTagaTaga#missiles.
        var afterRetire = assertDoesNotThrow(() -> h.rewind.capture());
        assertDoesNotThrow(() -> h.rewind.restore(afterRetire));
        assertTrue(activeSorted(h.objects, ObjTagaTaga.Missile.class).isEmpty());

        // Destructive restore of an orphan missile (in a lower slot than its despawned parent) destroys it on next tick.
        // Frame 199 updates drawCameraX; frame 200 clears the on-screen bit; frame 201 runs slot-0 missile then despawns slot-1 parent.
        h.rewind.restore(savedCarry);
        h.camera.setX((short) 0x900);
        h.step(199, player);
        h.step(200, player);
        h.step(201, player);
        assertTrue(activeSorted(h.objects, ObjTagaTaga.class).isEmpty(), "parent despawns out of range");
        assertEquals(1, activeSorted(h.objects, ObjTagaTaga.Missile.class).size(),
                "lower-slot missile ran before parent despawn and survives one frame");
        var orphanSnap = h.rewind.capture();
        h.rewind.restore(orphanSnap);
        assertEquals(1, activeSorted(h.objects, ObjTagaTaga.Missile.class).size());
        h.step(202, player);
        assertTrue(activeSorted(h.objects, ObjTagaTaga.Missile.class).isEmpty());
    }

    @Test
    void maceRestoresAllSixPartsAndPositionsWithoutNullPointer() {
        ObjectSpawn maceSpawn = new ObjectSpawn(0x300, 0x180, 0x36, 0, 0, false, 0);
        Harness h = createHarness(List.of(maceSpawn), s -> new ObjMace(s));
        h.camera.setX((short) 0x280);
        h.objects.reset(h.camera.getX());

        // Frame 1 spawns all 6 parts and places them; frame 2 initializes and positions them.
        h.step(1, null);
        h.step(2, null);
        ObjMace mace = activeSingle(h.objects, ObjMace.class);
        List<ObjMacePart> beforeParts = activeSorted(h.objects, ObjMacePart.class);
        assertEquals(6, beforeParts.size());
        assertEquals(1, beforeParts.stream().filter(p -> p.getCollisionFlags() == 0xA9).count());

        ObjectManagerSnapshot omSnap = h.objects.rewindSnapshottable().capture();
        ObjectRefId maceId = h.objects.captureIdentityContext().requireIdentityTable().encodeObject(mace);
        assertEquals(6, omSnap.dynamicObjects().size());
        for (var entry : omSnap.dynamicObjects()) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertEquals(maceId, entry.constructionFamily().parentId());
        }

        var saved = h.rewind.capture();
        h.step(3, null);
        h.step(4, null);
        List<String> expected = describePositions(h.objects, ObjMacePart.class);

        h.rewind.restore(saved);
        ObjMace restoredMace = activeSingle(h.objects, ObjMace.class);
        assertNotSame(mace, restoredMace);
        List<ObjMacePart> restoredParts = activeSorted(h.objects, ObjMacePart.class);
        assertEquals(6, restoredParts.size());
        for (int i = 0; i < 6; i++) {
            assertNotSame(beforeParts.get(i), restoredParts.get(i));
            assertEquals(beforeParts.get(i).getSlotIndex(), restoredParts.get(i).getSlotIndex());
        }
        assertEquals(1, restoredParts.stream().filter(p -> p.getCollisionFlags() == 0xA9).count());

        // Previously threw NPE at ObjMace.update: parts[0] is null.
        assertDoesNotThrow(() -> {
            h.step(3, null);
            h.step(4, null);
        });
        assertEquals(expected, describePositions(h.objects, ObjMacePart.class));

        // Unloading one part during an update clears its slot in ObjMace.parts so recapture stays valid.
        ObjMacePart removed = restoredParts.getFirst();
        removed.setDestroyed(true);
        h.step(5, null);
        assertEquals(5, activeSorted(h.objects, ObjMacePart.class).size());
        assertDoesNotThrow(() -> h.rewind.capture());
    }

    @Test
    void fallSpikesRestoresTipLinkSlotTimingAndLinkedMotion() {
        ObjectSpawn spikesSpawn = new ObjectSpawn(0x340, 0x100, 0x32, 0, 0, false, 0);
        Harness h = createHarness(List.of(spikesSpawn), s -> new ObjFallSpikes(s));
        Sonic player = new Sonic("sonic", (short) 0x340, (short) 0x160);
        h.camera.setFocusedSprite(player);
        h.camera.setX((short) 0x2C0);
        h.camera.setY((short) 0xC0);
        h.objects.reset(h.camera.getX());

        // Frame 1: init spawns tip after parent slot (FindNextFreeObj); end-of-frame pass marks on screen.
        h.step(1, player);
        ObjFallSpikes spikes = activeSingle(h.objects, ObjFallSpikes.class);
        ObjFallSpikesTip tip = activeSingle(h.objects, ObjFallSpikesTip.class);
        assertTrue(tip.getSlotIndex() > spikes.getSlotIndex(), "tip must allocate after parent slot (FindNextFreeObj)");

        ObjectManagerSnapshot omSnap = h.objects.rewindSnapshottable().capture();
        ObjectRefId spikesId = h.objects.captureIdentityContext().requireIdentityTable().encodeObject(spikes);
        assertEquals(1, omSnap.dynamicObjects().size());
        assertEquals(spikesId, omSnap.dynamicObjects().getFirst().constructionFamily().parentId());

        // Step until player triggers accelerate (routine 4) and spikes+tip move down together.
        h.step(2, player);
        h.step(3, player);
        h.step(4, player);
        var saved = h.rewind.capture();
        ObjectRefId tipId = h.objects.captureIdentityContext().requireIdentityTable().encodeObject(tip);

        for (int f = 5; f <= 9; f++) h.step(f, player);
        int expectedSpikesY = activeSingle(h.objects, ObjFallSpikes.class).getY();
        int expectedTipY = activeSingle(h.objects, ObjFallSpikesTip.class).getY();
        assertTrue(expectedTipY > 0x130, "tip should descend with spikes");

        // Destructive restore previously threw Missing required object reference for ObjFallSpikesTip.
        assertDoesNotThrow(() -> h.rewind.restore(saved));
        ObjFallSpikes restoredSpikes = activeSingle(h.objects, ObjFallSpikes.class);
        ObjFallSpikesTip restoredTip = activeSingle(h.objects, ObjFallSpikesTip.class);
        assertNotSame(spikes, restoredSpikes);
        assertNotSame(tip, restoredTip);
        assertEquals(tip.getSlotIndex(), restoredTip.getSlotIndex());
        assertSame(restoredTip, h.objects.captureIdentityContext().requireIdentityTable().resolveObject(tipId, true));

        for (int f = 5; f <= 9; f++) h.step(f, player);
        assertEquals(expectedSpikesY, restoredSpikes.getY());
        assertEquals(expectedTipY, restoredTip.getY());

        // Unloading the tip clears ObjFallSpikes.tip so subsequent capture does not fail.
        restoredTip.setDestroyed(true);
        h.step(10, player);
        assertTrue(activeSorted(h.objects, ObjFallSpikesTip.class).isEmpty());
        assertDoesNotThrow(() -> h.rewind.capture());
    }

    @Test
    void hMoveBlockRestoresCompanionsAndSolidIdentitiesAcrossSubtypes() {
        // Subtype 6 (R42C/R42D fan), subtype 1 (R41B nested twins), subtype 8 (nested subtype 4 + twins).
        ObjectSpawn fan = new ObjectSpawn(0x360, 0x100, 0x24, 6, 0, false, 0);
        ObjectSpawn stack = new ObjectSpawn(0x380, 0x100, 0x24, 8, 0, false, 0);
        Harness h = createHarness(List.of(fan, stack), s -> new TtzHMoveBlock(s));
        h.camera.setX((short) 0x300);
        h.objects.reset(h.camera.getX());

        // Frame 1 spawns companions; test destructive restore right on spawn frame AND after motion.
        h.step(1, null);
        var spawnFrameSnap = h.rewind.capture();
        h.step(2, null);
        h.step(3, null);
        List<String> expectedAfterSpawnFrame = describePositions(h.objects, TtzHMoveBlock.class);

        h.rewind.restore(spawnFrameSnap);
        h.step(2, null);
        h.step(3, null);
        assertEquals(expectedAfterSpawnFrame, describePositions(h.objects, TtzHMoveBlock.class));

        // Capture settled population: 4 fan blocks + 4 subtype-8/4 blocks = 8 active blocks (6 dynamic companions).
        List<TtzHMoveBlock> before = activeSorted(h.objects, TtzHMoveBlock.class);
        assertEquals(8, before.size());
        var identityTable = h.objects.captureIdentityContext().requireIdentityTable();
        Map<Integer, ObjectRefId> idsBySlot = before.stream()
                .collect(Collectors.toMap(AbstractObjectInstance::getSlotIndex, identityTable::encodeObject));
        ObjectManagerSnapshot omSnap = h.objects.rewindSnapshottable().capture();
        assertEquals(6, omSnap.dynamicObjects().size());
        for (var entry : omSnap.dynamicObjects()) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertNotNull(entry.constructionFamily().parentId());
        }

        var settledSnap = h.rewind.capture();
        h.step(4, null);
        h.step(5, null);
        List<String> expectedSettled = describePositions(h.objects, TtzHMoveBlock.class);

        // Destructive restore must preserve every dynamic companion's ObjectRefId (required by DefaultSolidExecutionRegistry).
        h.rewind.restore(settledSnap);
        var restoredTable = h.objects.captureIdentityContext().requireIdentityTable();
        List<TtzHMoveBlock> restored = activeSorted(h.objects, TtzHMoveBlock.class);
        assertEquals(8, restored.size());
        for (int i = 0; i < before.size(); i++) {
            assertNotSame(before.get(i), restored.get(i));
            assertEquals(before.get(i).getSlotIndex(), restored.get(i).getSlotIndex());
            ObjectRefId ref = idsBySlot.get(restored.get(i).getSlotIndex());
            assertSame(restored.get(i), restoredTable.resolveObject(ref, true));
        }

        h.step(4, null);
        h.step(5, null);
        assertEquals(expectedSettled, describePositions(h.objects, TtzHMoveBlock.class));
    }

    @Test
    void platformChainRestoresAllNinePiecesAndPieceIndexBeforeAndAfterInit() {
        ObjectSpawn chainSpawn = new ObjectSpawn(0x360, 0x200, 0x3E, 0x10, 0, false, 0);
        Harness h = createHarness(List.of(chainSpawn), s -> new ObjPlatformChain(s));
        h.camera.setX((short) 0x300);
        h.objects.reset(h.camera.getX());

        // Frame 1: placed head runs init and spawns 8 companions via FindObjSlot (lower slots stay at routine 0).
        h.step(1, null);
        assertEquals(9, activeSorted(h.objects, ObjPlatformChain.class).size());
        var spawnFrameSnap = h.rewind.capture();
        h.step(2, null);
        h.step(3, null);
        List<String> expectedFromSpawn = describePositions(h.objects, ObjPlatformChain.class);
        assertEquals(9, expectedFromSpawn.size());

        // Destructive restore on spawn frame must restore each companion's index so it does not re-spawn 8 duplicates.
        h.rewind.restore(spawnFrameSnap);
        h.step(2, null);
        h.step(3, null);
        assertEquals(9, activeSorted(h.objects, ObjPlatformChain.class).size(),
                "restored companion must keep its piece index and not re-spawn");
        assertEquals(expectedFromSpawn, describePositions(h.objects, ObjPlatformChain.class));

        // Verify all 8 dynamic companions carry real owner identity and resolve by ObjectRefId after restore.
        List<ObjPlatformChain> before = activeSorted(h.objects, ObjPlatformChain.class);
        var tableBefore = h.objects.captureIdentityContext().requireIdentityTable();
        Map<Integer, ObjectRefId> idsBySlot = before.stream()
                .collect(Collectors.toMap(AbstractObjectInstance::getSlotIndex, tableBefore::encodeObject));
        ObjectManagerSnapshot omSnap = h.objects.rewindSnapshottable().capture();
        assertEquals(8, omSnap.dynamicObjects().size());
        for (var entry : omSnap.dynamicObjects()) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertNotNull(entry.constructionFamily().parentId());
        }

        var settledSnap = h.rewind.capture();
        h.step(4, null);
        h.step(5, null);
        List<String> expectedSettled = describePositions(h.objects, ObjPlatformChain.class);

        h.rewind.restore(settledSnap);
        var restoredTable = h.objects.captureIdentityContext().requireIdentityTable();
        List<ObjPlatformChain> restored = activeSorted(h.objects, ObjPlatformChain.class);
        assertEquals(9, restored.size());
        for (int i = 0; i < before.size(); i++) {
            assertNotSame(before.get(i), restored.get(i));
            assertEquals(before.get(i).getSlotIndex(), restored.get(i).getSlotIndex());
            assertSame(restored.get(i), restoredTable.resolveObject(idsBySlot.get(restored.get(i).getSlotIndex()), true));
        }
        h.step(4, null);
        h.step(5, null);
        assertEquals(expectedSettled, describePositions(h.objects, ObjPlatformChain.class));
    }

    private static ObjectSpawn spawn(int x, int y, int objectId, int subtype) {
        return new ObjectSpawn(x, y, objectId, subtype, 0, false, y);
    }

    private static void assertCompactCaptures(Class<? extends AbstractObjectInstance> cls, String... fieldNames) {
        var selection = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(cls).orElseThrow();
        assertTrue(selection.compact(), () -> cls.getSimpleName() + " must stay on the compact rewind schema");
        for (String name : fieldNames) {
            assertTrue(selection.capturedFields().contains(new FieldKey(cls.getName(), name)),
                    () -> cls.getSimpleName() + "#" + name + " must be captured");
        }
    }

    private static <T extends AbstractObjectInstance> T activeSingle(ObjectManager objects, Class<T> cls) {
        List<T> found = activeSorted(objects, cls);
        assertEquals(1, found.size(), () -> "expected 1 " + cls.getSimpleName() + ", got " + found.size()
                + " (active=" + objects.getActiveObjects() + ")");
        return found.getFirst();
    }

    private static <T extends AbstractObjectInstance> List<T> activeSorted(ObjectManager objects, Class<T> cls) {
        return objects.getActiveObjects().stream()
                .filter(cls::isInstance)
                .map(cls::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
    }

    private static <T extends AbstractObjectInstance> List<String> describePositions(ObjectManager objects, Class<T> cls) {
        return activeSorted(objects, cls).stream()
                .map(o -> o.getSlotIndex() + ":" + o.getX() + "," + o.getY() + ":p" + o.getPriorityBucket())
                .toList();
    }

    private record Harness(Camera camera, ObjectManager objects, RewindRegistry rewind) {
        void step(int frameCounter, PlayableEntity player) {
            objects.update(camera.getX(), player, List.of(), frameCounter, false);
            for (ObjectInstance obj : objects.getActiveObjects()) {
                if (obj instanceof AbstractObjectInstance live && !live.isDestroyed()) {
                    live.refreshPostCameraRenderState();
                }
            }
        }
    }

    private static Harness createHarness(List<ObjectSpawn> spawns, Function<ObjectSpawn, ObjectInstance> factory) {
        Camera camera = new Camera(SonicConfigurationService.createStandalone());
        SonicCdGameModule module = new SonicCdGameModule();
        DefaultSolidExecutionRegistry solid = new DefaultSolidExecutionRegistry();
        AtomicReference<ObjectManager> objectsRef = new AtomicReference<>();
        ObjectServices services = (ObjectServices) Proxy.newProxyInstance(
                ObjectServices.class.getClassLoader(),
                new Class<?>[]{ObjectServices.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "objectManager" -> objectsRef.get();
                    case "camera" -> camera;
                    case "gameModule" -> module;
                    case "solidExecution" -> solid.currentObject();
                    case "solidExecutionRegistry" -> solid;
                    case "sidekicks" -> List.of();
                    case "toString" -> "TtzRewindTestServices";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> defaultReturn(method.getReturnType());
                });
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) { return factory.apply(spawn); }
            @Override public void reportCoverage(List<ObjectSpawn> all) { }
            @Override public String getPrimaryName(int objectId) { return Integer.toHexString(objectId); }
        };
        ObjectManager objects = new ObjectManager(spawns, registry, 0, null, null, null, camera, services);
        objectsRef.set(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        RewindRegistry rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        return new Harness(camera, objects, rewind);
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return '\0';
        return null;
    }
}
