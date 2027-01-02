package com.openggf.level;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.rings.RingManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import com.openggf.game.mutators.GameplayMutatorPolicy;
import com.openggf.level.objects.ObjectServices;
import com.openggf.tests.MutatorPhysicsWorld;
import java.util.concurrent.atomic.AtomicReference;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestLevelLostRingSpawnCoordinator {
    private LevelManager manager;
    private RingManager rings;
    private ObjectManager objects;
    private LevelLostRingSpawnCoordinator coordinator;
    private AbstractPlayableSprite player;

    private AtomicReference<GameplayMutatorPolicy> bindPolicy(int percent, int cap, ObjectSlotLayout layout) {
        return bindPolicy(new GameplayMutatorPolicy(percent, cap, 100, 0xC00, 100, false),
                layout, "ROM");
    }

    private AtomicReference<GameplayMutatorPolicy> bindPolicy(GameplayMutatorPolicy initial,
            ObjectSlotLayout layout, String capacity) {
        var policy = new AtomicReference<>(initial);
        var services = mock(ObjectServices.class);
        var config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.OBJECT_SLOT_CAPACITY)).thenReturn(capacity);
        when(services.configuration()).thenReturn(config);
        var world = MutatorPhysicsWorld.create(policy::get);
        when(services.worldSession()).thenReturn(world);
        var registry = mock(ObjectRegistry.class);
        when(registry.objectSlotLayout()).thenReturn(layout);
        objects = new ObjectManager(List.of(), registry, 0, null, null, null, null, services);
        manager.objectManager = objects;
        return policy;
    }

    @ParameterizedTest
    @CsvSource({"0,10,0,0", "1,10,0,1", "5,10,0,1", "32,10,0,3", "100,10,0,3",
            "100,50,0,16", "100,50,2,2", "5,100,1,1", "32,100,32,32", "100,100,0,100"})
    void resolvesStockScatterBasisBeforeTheProductionSpawn(int held, int percent, int cap, int expected) {
        bindPolicy(percent, cap, ObjectSlotLayout.SONIC_3K);
        when(player.getRingCount()).thenReturn(held);
        coordinator.spawnImmediately(player, 50);
        if (held == 0) verify(rings, never()).spawnLostRings(any(), anyInt(), anyInt());
        else verify(rings).spawnLostRings(player, expected, 50);
        verify(player, never()).setRingCount(anyInt());
    }

    @ParameterizedTest
    @CsvSource({"100,100,0,100,true", "100,50,0,50,true", "100,100,20,20,false", "20,100,0,20,false",
            "999,100,0,999,true", "33,10,0,3,false"})
    void fullInventoryAppliesThePercentageToEveryHeldRing(int held, int percent, int cap, int expected,
                                                          boolean beyondNative) {
        var policy = bindPolicy(percent, cap, ObjectSlotLayout.SONIC_2);
        policy.set(new GameplayMutatorPolicy(percent, cap, true, 100, 0xC00, 100, false));
        when(player.getRingCount()).thenReturn(held);
        coordinator.spawnImmediately(player, 50);
        if (beyondNative) {
            assertEquals(List.of(player, expected, 50), invocation("spawnLostRingsBeyondNativeLimit"));
            verify(rings, never()).spawnLostRings(any(), anyInt(), anyInt());
        } else {
            verify(rings).spawnLostRings(player, expected, 50);
            assertEquals(List.of(), invocation("spawnLostRingsBeyondNativeLimit"));
        }
        verify(player, never()).setRingCount(anyInt());
    }

    /** The full-inventory seams are package-private; read their recorded mock arguments. */
    private List<Object> invocation(String method) {
        return org.mockito.Mockito.mockingDetails(rings).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals(method))
                .map(call -> List.<Object>of(call.getArguments())).findFirst().orElse(List.of());
    }

    @ParameterizedTest
    @CsvSource({"ROM,90", "AUTO,150"})
    void deferredFullInventoryReservesToCapacityAndLatchesAcrossRewind(String capacity, int expected) {
        var policy = bindPolicy(new GameplayMutatorPolicy(100, 0, true, 100, 0xC00, 100, false),
                ObjectSlotLayout.SONIC_3K, capacity);
        when(player.getRingCount()).thenReturn(150);
        coordinator.queue(player, 40, true);
        assertEquals(expected, objects.getAllocatedSlotCount());
        var saved = coordinator.capture();
        coordinator.reset();
        assertEquals(0, objects.getAllocatedSlotCount());
        // A later LIVE edit back to the native ceiling cannot shrink an already latched spill.
        policy.set(GameplayMutatorPolicy.STOCK);
        var recreated = mock(AbstractPlayableSprite.class);
        when(recreated.getCode()).thenReturn("p1");
        when(recreated.getRingCount()).thenReturn(150);
        manager.spriteManager.addSprite(recreated);
        coordinator.restore(saved);
        coordinator.reconcileReservationsAfterRewindRestore();
        assertEquals(expected, objects.getAllocatedSlotCount());
        manager.frameCounter = 41;
        coordinator.processPending();
        List<Object> call = invocation("spawnLostRingsBeyondNativeLimitWithInitialObjectStep");
        assertEquals(List.of(recreated, 150, 41, 0x120, 0x90), call.subList(0, 5));
        assertEquals(expected, ((int[]) call.get(5)).length);
        assertEquals(List.of(true, true), call.subList(6, 8));
        verify(rings, never()).spawnLostRingsWithInitialObjectStep(
                any(), anyInt(), anyInt(), anyInt(), anyInt(), any(), anyBoolean(), anyBoolean());
    }

    @ParameterizedTest
    @CsvSource({"SONIC_1", "SONIC_2", "SONIC_3K"})
    void pendingCountSurvivesEditsAndRecreatedOwnerRestoreAcrossNativeAllocators(String game) {
        ObjectSlotLayout layout = switch (game) {
            case "SONIC_1" -> ObjectSlotLayout.SONIC_1;
            case "SONIC_3K" -> ObjectSlotLayout.SONIC_3K;
            default -> ObjectSlotLayout.SONIC_2;
        };
        var policy = bindPolicy(50, 0, layout);
        when(player.getRingCount()).thenReturn(100);
        coordinator.queue(player, 40, true);
        var saved = coordinator.capture();
        int reservations = objects.getAllocatedSlotCount();
        if (layout == ObjectSlotLayout.SONIC_3K) assertEquals(16, reservations);
        policy.set(new GameplayMutatorPolicy(10, 2, 100, 0xC00, 100, false));
        var recreated = mock(AbstractPlayableSprite.class);
        when(recreated.getCode()).thenReturn("p1");
        when(recreated.getRingCount()).thenReturn(100);
        manager.spriteManager.addSprite(recreated);
        coordinator.restore(saved);
        manager.frameCounter = 41;
        coordinator.processPending();
        verify(rings).spawnLostRingsWithInitialObjectStep(eq(recreated), eq(16), eq(41),
                eq(0x120), eq(0x90), any(), anyBoolean(), eq(true));
        verify(player, never()).setRingCount(anyInt());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void noRingsDeniesSpillBeforeAnyReservationAndClearsFullInventory(boolean deferred, boolean useLevelState) {
        var services = mock(ObjectServices.class);
        var denial = new com.openggf.game.mutators.LevelMutatorPolicy(java.util.Set.of(), true, false, false, false);
        var world = MutatorPhysicsWorld.create(() -> GameplayMutatorPolicy.STOCK, denial);
        when(services.worldSession()).thenReturn(world);
        when(services.bonusStageProviderOrNull()).thenReturn(com.openggf.game.NoOpBonusStageProvider.INSTANCE);
        var registry = mock(ObjectRegistry.class);
        when(registry.objectSlotLayout()).thenReturn(ObjectSlotLayout.SONIC_3K);
        objects = new ObjectManager(List.of(), registry, 0, null, null, null, null, services);
        manager.objectManager = objects;
        when(player.getRingCount()).thenReturn(100);
        var state = mock(com.openggf.game.LevelState.class);
        var otherBank = mock(com.openggf.game.LevelState.class);
        when(manager.getLevelGamestate()).thenReturn(otherBank);
        if (useLevelState) when(player.currentLevelState()).thenReturn(state);
        if (deferred) coordinator.queue(player, 40, true); else coordinator.spawnImmediately(player, 40);
        assertEquals(0, objects.getAllocatedSlotCount());
        Object[] pending = coordinator.capture().pending();
        assertEquals(0, pending.length);
        org.mockito.Mockito.verifyNoInteractions(rings);
        org.mockito.Mockito.verifyNoInteractions(otherBank);
        if (useLevelState) verify(state).resetRingsForLoss(); else verify(player).setRingCount(0);
    }

    @BeforeEach
    void setUp() {
        manager = mock(LevelManager.class);
        rings = mock(RingManager.class);
        ObjectRegistry registry = mock(ObjectRegistry.class);
        when(registry.objectSlotLayout()).thenReturn(ObjectSlotLayout.SONIC_3K);
        // Explicit services keep this fixture independent of an ambient gameplay runtime
        // left behind by an earlier class in the same fork.
        var services = mock(ObjectServices.class);
        when(services.bonusStageProviderOrNull()).thenReturn(com.openggf.game.NoOpBonusStageProvider.INSTANCE);
        objects = new ObjectManager(List.of(), registry, 0, null, null, null, null, services);
        manager.ringManager = rings;
        manager.objectManager = objects;
        player = mock(AbstractPlayableSprite.class);
        when(player.getCode()).thenReturn("p1");
        when(player.getRingCount()).thenReturn(3);
        when(player.getCentreX()).thenReturn((short) 0x120);
        when(player.getCentreY()).thenReturn((short) 0x90);
        manager.spriteManager = new com.openggf.sprites.managers.SpriteManager();
        manager.spriteManager.addSprite(player);
        coordinator = new LevelLostRingSpawnCoordinator(manager);
    }

    @Test
    void deferredQueueWaitsUntilTheFollowingFrameAndUsesItsReservedSlots() {
        coordinator.queue(player, 40, true);
        assertEquals(3, objects.getAllocatedSlotCount());

        manager.frameCounter = 40;
        coordinator.processPending();
        verify(rings, never()).spawnLostRingsWithInitialObjectStep(
                any(), anyInt(), anyInt(), anyInt(), anyInt(), any(), anyBoolean(), anyBoolean());

        manager.frameCounter = 41;
        coordinator.processPending();
        verify(rings).spawnLostRingsWithInitialObjectStep(
                player, 3, 41, 0x120, 0x90, new int[] {4, 5, 6}, true, true);
    }

    @Test
    void cancelledDeferredQueueReleasesEveryReservation() {
        coordinator.queue(player, 40, false);
        assertEquals(3, objects.getAllocatedSlotCount());
        when(player.getRingCount()).thenReturn(0);

        manager.frameCounter = 41;
        coordinator.processPending();

        assertEquals(0, objects.getAllocatedSlotCount());
        verify(rings, never()).spawnLostRingsWithInitialObjectStep(
                any(), anyInt(), anyInt(), anyInt(), anyInt(), any(), anyBoolean(), anyBoolean());
    }

    @Test
    void resetReleasesPendingReservations() {
        coordinator.queue(player, 40, false);
        assertEquals(3, objects.getAllocatedSlotCount());

        coordinator.reset();

        assertEquals(0, objects.getAllocatedSlotCount());
    }

    @Test
    void rewindRestoreUsesTheCurrentPlayerForTheCapturedPendingQueue() {
        coordinator.queue(player, 40, true);
        var registry = new com.openggf.game.rewind.RewindRegistry();
        when(manager.createLostRingSpawnRewindAdapterInternal()).thenReturn(coordinator);
        LevelLostRingSpawnRewindAccess.register(manager, registry);
        registry.register(objects.rewindSnapshottable());
        var snapshot = registry.capture();
        coordinator.reset();

        AbstractPlayableSprite restoredPlayer = mock(AbstractPlayableSprite.class);
        when(restoredPlayer.getCode()).thenReturn("p1");
        when(restoredPlayer.getRingCount()).thenReturn(3);
        manager.spriteManager.addSprite(restoredPlayer);
        // Production restores the player graph before the queue and object slot occupancy.
        registry.restore(snapshot);
        assertEquals(3, objects.getAllocatedSlotCount());

        manager.frameCounter = 41;
        coordinator.processPending();

        verify(rings).spawnLostRingsWithInitialObjectStep(
                restoredPlayer, 3, 41, 0x120, 0x90, new int[] {4, 5, 6}, true, true);
    }

    @Test
    void exhaustedSlotsDoNotBecomeQueueReservationsOrGetReleasedByReset() {
        while (objects.allocateDynamicSlot() >= 0) {
            // Fill every available slot with unrelated owners.
        }
        int occupied = objects.getAllocatedSlotCount();
        coordinator.queue(player, 40, false);
        manager.frameCounter = 41;
        coordinator.processPending();
        verify(rings).spawnLostRingsWithInitialObjectStep(
                player, 3, 41, 0x120, 0x90, new int[0], false, false);
        coordinator.reset();
        assertEquals(occupied, objects.getAllocatedSlotCount());
    }

    @Test
    void activeRingfallWithExhaustedSlotsKeepsLatchedCountWithoutClaimingOrReleasingForeignSlots() {
        bindPolicy(50, 0, ObjectSlotLayout.SONIC_3K);
        when(player.getRingCount()).thenReturn(100);
        while (objects.allocateDynamicSlot() >= 0) { }
        int occupied = objects.getAllocatedSlotCount();
        coordinator.queue(player, 40, true);
        manager.frameCounter = 41;
        coordinator.processPending();
        verify(rings).spawnLostRingsWithInitialObjectStep(player, 16, 41, 0x120, 0x90, new int[0], false, true);
        coordinator.reset();
        assertEquals(occupied, objects.getAllocatedSlotCount());
    }

    @Test
    void partialReservationSurvivesRegistryRestoreWithoutAllocatingBeyondItsBoundary() {
        int previousSlot = -1;
        int lastSlot = -1;
        int slot;
        while ((slot = objects.allocateDynamicSlot()) >= 0) {
            previousSlot = lastSlot;
            lastSlot = slot;
        }
        int capacity = objects.getAllocatedSlotCount();
        objects.releaseDynamicSlot(previousSlot);
        objects.releaseDynamicSlot(lastSlot);
        coordinator.queue(player, 40, true);
        assertEquals(capacity, objects.getAllocatedSlotCount());

        var registry = new com.openggf.game.rewind.RewindRegistry();
        when(manager.createLostRingSpawnRewindAdapterInternal()).thenReturn(coordinator);
        LevelLostRingSpawnRewindAccess.register(manager, registry);
        registry.register(objects.rewindSnapshottable());
        var snapshot = registry.capture();
        coordinator.reset();
        assertEquals(capacity - 2, objects.getAllocatedSlotCount());
        registry.restore(snapshot);
        assertEquals(2, objects.getAllocatedSlotCount(),
                "ObjectManager only persists object-backed occupancy; the callback restores the two queue slots");

        manager.frameCounter = 41;
        coordinator.processPending();
        verify(rings).spawnLostRingsWithInitialObjectStep(
                player, 3, 41, 0x120, 0x90, new int[] {previousSlot, lastSlot}, true, true);
    }

}
