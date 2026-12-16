package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestIczMinibossSlots {
    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14})
    void onlyAdmittedChildrenUseRandomNumbersAndBecomeHazards(int available) {
        var room = new Arena(available);
        var boss = room.boss();
        int orbs = Math.min(8, available);
        var expected = new GameRng(GameRng.Flavour.S3K);
        for (int i = 0; i < orbs; i++) expected.nextRaw();
        assertEquals(expected.getSeed(), room.services.rng().getSeed(), "one random draw per admitted orb");
        assertEquals(orbs, boss.getOrbCountForTesting());
        assertEquals(available - orbs, boss.getShardCountForTesting());
        var slots = room.manager.occupiedDynamicSlotIdsWithReservations();
        for (int i = 1; i <= available; i++) {
            assertEquals(ObjectManager.SLOT_STATE_RESERVED_CHILD, slots.get(room.bodySlot + i));
        }
        var saved = room.rewind.capture();
        room.restoreFresh(saved);
        assertNotSame(boss, room.boss());
        assertEquals(available - orbs, room.boss().getShardCountForTesting());
        room.tick(400);
        assertEquals(1 + orbs, room.boss().getMultiTouchRegions().length, "body plus admitted orbs only");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void explosionAndSignUseTheBodySlotAsTheirAllocationBoundaryAcrossRewind() {
        var room = new Arena(32);
        room.defeat();
        assertEquals(room.bodySlot + 15, room.manager.activeObjectsOfType(IczMinibossExplosionControllerChild.class)
                .getFirst().getSlotIndex());
        assertEquals(room.bodySlot + 16, room.manager.activeObjectsOfType(S3kBossExplosionChild.class)
                .getFirst().getSlotIndex());
        room.tick(63);
        var waiting = room.rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) room.restoreFresh(waiting);
            assertEquals(room.bodySlot, room.boss().getSlotIndex());
            room.tick(1);
            assertEquals(room.bodySlot, room.manager.activeObjectsOfType(S3kBossDefeatSignpostFlow.class)
                    .getFirst().getSlotIndex());
            assertEquals(4, room.manager.activeObjectsOfType(IczMinibossDebrisChild.class).size());
            room.tick(119);
            assertTrue(room.manager.activeObjectsOfType(S3kSignpostInstance.class).isEmpty());
            room.tick(1);
            var sign = room.manager.activeObjectsOfType(S3kSignpostInstance.class).getFirst();
            assertEquals(room.bodySlot + 1, sign.getSlotIndex());
            assertEquals(room.camera.getY() - 0x20, sign.getY(), "sign initialized in this same pass");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6, 11, 14})
    void aFailedExplosionAllocationCannotKeepTheDetachedBodyAlive(int available) {
        var room = new Arena(available);
        var boss = room.boss();
        room.defeat();
        assertTrue(room.manager.activeObjectsOfType(IczMinibossExplosionControllerChild.class).isEmpty());
        room.tick(63);
        assertEquals(room.bodySlot, boss.getSlotIndex());
        room.tick(1);
        assertEquals(room.bodySlot, room.manager.activeObjectsOfType(S3kBossDefeatSignpostFlow.class)
                .getFirst().getSlotIndex());
        assertTrue(room.manager.activeObjectsOfType(IczMinibossDebrisChild.class).isEmpty());
        room.tick(100);
        assertTrue(room.manager.activeObjectsOfType(IczMinibossInstance.class).isEmpty(),
                "all folded shards and orbs retired, no explosion child remains to signal the body");
        assertFalse(room.manager.occupiedDynamicSlotIdsWithReservations()
                .containsValue(ObjectManager.SLOT_STATE_RESERVED_CHILD));
    }

    @Test
    void orbRiseFollowsTheDispatchClockAcrossAnExtraVerticalInterrupt() {
        var room = new Arena(22);
        var boss = room.boss();
        for (int i = 0; i < 400 && boss.getOrbRoutineForTesting(0) != 4; i++) room.tick(1);
        assertEquals(4, boss.getOrbRoutineForTesting(0));
        for (int i = 0; i < 3; i++) {
            if (i == 1) room.manager.advanceVblaCounter();
            int start = boss.getOrbXForTesting(0);
            room.tick(1);
            int delta = (boss.getState().lastUpdatedVIntRunCount & 1) == 0 ? 1 : -1;
            assertEquals(start + delta, boss.getOrbXForTesting(0));
        }
    }

    private static final class Arena {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final TestObjectServices services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        };
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();
        final int bodySlot;

        Arena(int availableAfterBody) {
            camera.setX((short) 0x6F0);
            camera.setY((short) 0x2B8);
            services.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                    null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(camera.getX());
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            bodySlot = manager.getLastDynamicSlotExclusive() - availableAfterBody - 1;
            // Leave lower slots free so wrapping a failed after-current search is observable.
            var spawn = new ObjectSpawn(0x790, 0x280, Sonic3kObjectIds.ICZ_MINIBOSS, 0, 0, false, 0);
            var body = manager.createDynamicObjectAtSlot(() -> new IczMinibossInstance(spawn), bodySlot);
            rewind.register(manager.rewindSnapshottable());
            rewind.register(services.rng());
            rewind.register(services.gameState());
            rewind.register(camera);
            for (int i = 0; i < 180 && body.getCurrentRoutine() == 0; i++) tick(1);
            assertEquals(2, body.getCurrentRoutine(), "arena admitted the miniboss");
        }

        IczMinibossInstance boss() {
            return manager.activeObjectsOfType(IczMinibossInstance.class).getFirst();
        }

        void tick(int count) {
            for (int i = 0; i < count; i++) manager.update(camera.getX(), null, List.of(), 0, false);
        }

        void defeat() {
            boss().collapseToFinalHit();
            boss().onPlayerAttack(null, null);
            tick(1);
        }

        void restoreFresh(CompositeSnapshot saved) {
            manager.resetForSynchronousActTransition(camera.getX());
            rewind.restore(saved);
        }
    }
}
