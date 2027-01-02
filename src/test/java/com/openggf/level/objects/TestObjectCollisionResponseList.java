package com.openggf.level.objects;

import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.graphics.GLCommand;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;
import static org.mockito.Mockito.when;

class TestObjectCollisionResponseList {

    @Test
    void resetClearsOnlyTheCurrentBuildAndPreservesTheFrozenPlayerReadView() {
        ObjectInstance special = publisher();
        ObjectInstance enemy = publisher();
        ObjectInstance newlyLoaded = publisher();
        ObjectCollisionResponseList list = new ObjectCollisionResponseList();
        list.captureCompletedBuild(List.of(special, enemy));
        list.freezePreviousReadView();

        list.addToCurrentBuild(newlyLoaded);
        list.resetCurrentBuild();

        assertTrue(list.usesPrevious());
        assertEquals(List.of(special, enemy), list.playerReadView());
        assertTrue(list.currentBuildView().isEmpty());
    }

    @Test
    void completedBuildBecomesTheNextOrdinaryPlayerReadViewInPublicationOrder() {
        ObjectInstance old = publisher();
        ObjectInstance dynamic = publisher();
        ObjectInstance fixed = publisher();
        ObjectCollisionResponseList list = new ObjectCollisionResponseList();
        list.captureCompletedBuild(List.of(old));
        list.freezePreviousReadView();
        list.resetCurrentBuild();

        list.addToCurrentBuild(dynamic);
        list.addToCurrentBuild(fixed);
        assertEquals(List.of(old), list.playerReadView(),
                "LOAD and this pass's publications cannot enter the already-frozen view");

        list.captureCompletedBuild();

        assertEquals(List.of(dynamic, fixed), list.playerReadView());
        assertSame(dynamic, list.playerReadView().get(0));
        assertSame(fixed, list.playerReadView().get(1));
    }

    @Test
    void ordinaryCaptureDoesNotSelectThePreviousListForSharedGameLoops() {
        ObjectInstance current = publisher();
        ObjectCollisionResponseList list = new ObjectCollisionResponseList();
        list.setUsePrevious(false);

        list.captureForNextFrame(List.of(current));

        assertFalse(list.usesPrevious(),
                "ordinary S1/S2 capture must retain their live-list selection");
        assertEquals(List.of(current), list.playerReadView(),
                "the snapshot is still available if a later semantic owner selects it");
    }

    @Test
    void rewindRestoresBothOrderedBuildsAndTheSelectedReadView() {
        ObjectInstance previousDynamic = publisher();
        ObjectInstance previousFixed = publisher();
        ObjectInstance partialCurrent = publisher();
        ObjectRefId dynamicId = ObjectRefId.dynamic(4, 1, 1);
        ObjectRefId fixedId = ObjectRefId.dynamic(100, 1, 2);
        ObjectRefId partialId = ObjectRefId.dynamic(8, 1, 3);
        Map<ObjectInstance, ObjectRefId> ids = Map.of(
                previousDynamic, dynamicId,
                previousFixed, fixedId,
                partialCurrent, partialId);
        Map<ObjectRefId, ObjectInstance> objects = Map.of(
                dynamicId, previousDynamic,
                fixedId, previousFixed,
                partialId, partialCurrent);
        ObjectCollisionResponseList list = new ObjectCollisionResponseList();
        list.captureCompletedBuild(List.of(previousDynamic, previousFixed));
        list.resetCurrentBuild();
        list.addToCurrentBuild(partialCurrent);

        var state = list.captureRewindState(ids::get);
        list.captureCompletedBuild(List.of(partialCurrent));
        list.setUsePrevious(false);

        list.restoreRewindState(state, objects::get);

        assertTrue(list.usesPrevious());
        assertEquals(List.of(previousDynamic, previousFixed), list.playerReadView());
        assertEquals(List.of(partialCurrent), list.currentBuildView());
    }

    @Test
    void rewindCaptureRejectsAResponderWithoutIdentityInsteadOfDroppingIt() {
        ObjectCollisionResponseList list = new ObjectCollisionResponseList();
        list.captureCompletedBuild(List.of(publisher()));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> list.captureRewindState(object -> null));

        assertTrue(failure.getMessage().startsWith(
                "collision response publisher has no rewind identity:"));
    }

    @Test
    void slotWordsReadThePopulationOnceAndFollowReplacementsBetweenPlayers() {
        var module = new Sonic3kGameModule();
        var services = new TestObjectServices().withGameModule(module);
        var manager = new ObjectManager(List.of(), module.createObjectRegistry(), 0, null, null,
                null, null, services);
        services.withDirectObjectManager(manager);
        var placed = new Responder();
        placed.setSlotIndex(12);
        manager.registerActiveObject(placed.getSpawn(), placed);
        var moving = new Responder();
        manager.addDynamicObjectAtSlot(moving, 30);

        var list = manager.initialCollisionResponseList();
        list.addToCurrentBuild(moving);
        list.addAttractedRingToCurrentBuild(40);
        list.addToCurrentBuild(placed);
        list.addToCurrentBuild(moving);
        list.captureCompletedBuild();

        placed.slotReads = moving.slotReads = 0;
        assertEquals(List.of(moving, placed, moving), list.playerReadView());
        assertEquals(1, placed.slotReads);
        assertEquals(1, moving.slotReads);
        assertEquals(1, list.playerRingReadView().getFirst().precedingObjects());

        moving.setSlotIndex(31);
        assertEquals(List.of(placed), list.playerReadView());
        assertEquals(0, list.playerRingReadView().getFirst().precedingObjects());
        var replacement = new Responder();
        manager.addDynamicObjectAtSlot(replacement, 30);
        placed.setDestroyed(true);
        assertEquals(List.of(replacement, replacement), list.playerReadView());
        assertEquals(List.of(replacement, replacement), list.currentBuildView());
        assertEquals(List.of(30, -1, 12, 30), list.currentBuildEntrySlots());

        moving.setSlotIndex(30);
        var error = assertThrows(IllegalStateException.class, list::playerReadView);
        assertEquals("Multiple native SST dispatch owners: 30", error.getMessage());
        replacement.setDestroyed(true);
        assertEquals(List.of(moving, moving), list.playerReadView());

        manager.removeDynamicObject(moving);
        var scenery = new AbstractObjectInstance(replacement.getSpawn(), "scenery") {
            @Override public void appendRenderCommands(List<GLCommand> commands) { }
        };
        manager.addDynamicObjectAtSlot(scenery, 30);
        assertTrue(list.playerReadView().isEmpty(), "reusing a listed slot for scenery offers no touch");
        assertEquals(List.of(30, -1, 12, 30), list.currentBuildEntrySlots());
    }

    @Test
    void creatorCallbackCanMoveAnOwnerBetweenWordsOfTheSameRead() {
        class Registry implements ObjectRegistry, Supplier<ObjectCallbackBoundary>, ObjectCallbackBoundary {
            Runnable afterLiveness;
            @Override public ObjectInstance create(ObjectSpawn spawn) { throw new UnsupportedOperationException(); }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "probe"; }
            @Override public ObjectCallbackBoundary get() { return this; }
            @Override public <T> T call(String owner, Supplier<T> callback) {
                T result = callback.get();
                if (result instanceof Boolean && afterLiveness != null) {
                    var move = afterLiveness;
                    afterLiveness = null;
                    move.run();
                }
                return result;
            }
        }
        var registry = new Registry();
        var services = new TestObjectServices().withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), registry, 0, null, null, null, null, services);
        services.withDirectObjectManager(manager);
        var actor = new Responder();
        manager.addDynamicObjectAtSlot(actor, 30);
        manager.objectCallbacks().registerOwnerIfAbsent(actor, "creator");
        var list = manager.initialCollisionResponseList();
        list.captureCompletedBuild(List.of(actor, actor, actor));
        registry.afterLiveness = () -> actor.setSlotIndex(31);
        assertEquals(List.of(actor), list.playerReadView());
        assertTrue(list.playerReadView().isEmpty());
    }

    private static final class Responder extends AbstractObjectInstance implements TouchResponseProvider {
        int slotReads;

        Responder() { super(new ObjectSpawn(96, 64, 1, 0, 0, false, 64), "responder"); }
        @Override public int getSlotIndex() { slotReads++; return super.getSlotIndex(); }
        @Override public int getCollisionFlags() { return 0x11; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }

    private static ObjectInstance publisher() {
        ObjectInstance instance = mock(ObjectInstance.class,
                withSettings().extraInterfaces(TouchResponseProvider.class));
        when(instance.publishesTouchResponseListEntryThisFrame()).thenReturn(true);
        return instance;
    }
}
