package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.data.RomByteReader;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModFaultBoundary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestObjectTouchResponseCallbacks {
    private final Registry registry = new Registry();
    private final ObjectManager manager = new ObjectManager(List.of(), registry, -1, null, null,
            null, new Camera(), new StubObjectServices());
    private final ObjectTouchResponseController touches = new ObjectTouchResponseController(manager,
            new TouchResponseTable(new RomByteReader(new byte[]{6, 6}), 0, 1));
    private final PlayableEntity player = mock(PlayableEntity.class);

    @Test void snapshotAndLiveReadsPreserveFirstHitAndMultiRegionDispatch() {
        when(player.getCentreX()).thenReturn((short) 160);
        when(player.getCentreY()).thenReturn((short) 112);
        var first = addProbe();
        var second = addProbe();
        second.multi = true;
        touches.getDebugState().setEnabled(true);
        touches.update(player, 1, true);
        assertEquals(List.of(1), first.contacts);
        assertTrue(second.contacts.isEmpty());
        assertEquals(160, touches.getDebugState().getHits().getFirst().objectX());

        touches.update(player, 2, false);
        assertEquals(List.of(2), second.contacts);
        assertEquals(List.of(480, 160), touches.getDebugState().getHits().stream()
                .map(TouchResponseDebugHit::objectX).toList());
        touches.update(player, 3, false);
        assertEquals(List.of(2), second.contacts, "a continuing SPECIAL overlap is edge triggered");
    }

    @Test void failedTouchReadsOnlyQuarantineRegisteredCreatorsAndAbortTheScan() {
        var first = addProbe();
        var later = addProbe();
        var failure = new IllegalStateException("touch position");
        first.failure = failure;
        assertSame(failure, assertThrows(IllegalStateException.class, () -> touches.update(player, 1, false)));
        assertTrue(registry.boundary.isOwnerAvailable("creator"));

        manager.objectCallbacks().registerOwnerIfAbsent(first, "creator");
        var abort = assertThrows(ModFaultBoundary.CallbackAborted.class, () -> touches.update(player, 2, false));
        assertSame(failure, abort.getCause());
        assertEquals("creator", abort.owner());
        assertEquals(Set.of("creator", "dependent"), abort.disabledOwners());
        assertFalse(registry.boundary.isOwnerAvailable("creator"));
        assertEquals(0, later.regionReads);
        var outside = new Probe();
        manager.objectCallbacks().registerInherited(outside);
        assertNull(manager.objectCallbacks().owner(outside), "the failed read must restore the surrounding owner");
    }

    private Probe addProbe() {
        var probe = new Probe();
        manager.addDynamicObject(probe);
        probe.clearSpawnTouchSkip();
        return probe;
    }

    private static final class Registry implements ObjectRegistry, Supplier<ObjectCallbackBoundary> {
        final ModFaultBoundary boundary = new ModFaultBoundary(Map.of("dependent", Set.of("creator")),
                new ModRuntimeFindingStore(), owners -> new ModStateSaveResult.Saved(), owners -> {});
        @Override public ObjectCallbackBoundary get() { return boundary; }
        @Override public ObjectInstance create(ObjectSpawn spawn) { throw new UnsupportedOperationException(); }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int objectId) { return "probe"; }
    }

    private static final class Probe extends AbstractObjectInstance
            implements TouchResponseProvider, TouchResponseListener {
        final List<Integer> contacts = new ArrayList<>();
        int regionReads;
        boolean multi;
        RuntimeException failure;

        Probe() { super(new ObjectSpawn(160, 112, 1, 0, 0, false, 112), "probe"); }
        @Override public boolean isOnScreenForTouch() { return true; }
        @Override public int getCollisionX() {
            if (failure != null) throw failure;
            return 480;
        }
        @Override public int getCollisionFlags() { return 0x47; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public TouchRegion[] getMultiTouchRegions() {
            regionReads++;
            return multi ? new TouchRegion[]{new TouchRegion(160, 112, 0x47)} : null;
        }
        @Override public void onTouchResponse(PlayableEntity player, TouchResponseResult result, int frame) {
            assertEquals(TouchCategory.SPECIAL, result.category());
            contacts.add(frame);
        }
        @Override public void update(int tick, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
