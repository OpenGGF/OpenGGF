package com.openggf.level;

import com.openggf.game.internal.PlayerStageRoutines;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.rings.RingManagerInternalAccess;
import com.openggf.game.mutators.GameplayMutatorPolicy;
import com.openggf.game.mutators.GameplayMutatorPolicySource;
import com.openggf.game.mutators.LevelMutatorPolicyAccess;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * Owns lost-ring scattering and the deferred spawn queue behind it.
 *
 * <p>Native damage can admit a live ring owner whose slot determines when
 * the rest of the spill runs. Queued spawns instead retain their reservations
 * here until the deferred pass.
 */
final class LevelLostRingSpawnCoordinator
        implements RewindSnapshottable<LevelLostRingSpawnCoordinator.Snapshot> {
    private final LevelManager levelManager;
    private final List<PendingLostRingSpawn> pending = new ArrayList<>();

    LevelLostRingSpawnCoordinator(LevelManager levelManager) {
        this.levelManager = levelManager;
    }

    void spawnImmediately(AbstractPlayableSprite player, int frameCounter) {
        spawnImmediately(player, frameCounter, 0);
    }

    void spawnImmediately(AbstractPlayableSprite player, int frameCounter, int ownerDeltaX16_16) {
        if (levelManager.ringManager == null || player == null) {
            return;
        }
        Scatter scatter = resolveScatter(player);
        if (scatter.count() <= 0) {
            return;
        }
        if (scatter.beyondNativeLimit()) {
            RingManagerInternalAccess.spawnLostRingsBeyondNativeLimit(
                    levelManager.ringManager, player, scatter.count(), frameCounter);
        } else if (ownerDeltaX16_16 != 0
                || (ObjectManagerInternalAccess.dispatchesPlainSpillOwner(levelManager.objectManager)
                    && ObjectManagerInternalAccess.isDispatchingObjectSlots(levelManager.objectManager))) {
            // Touch_ChkHurt2 (s2.asm:29494-29512) can hit from a later slot.
            // RunNextObject (s2.asm:29844-29846) reaches a lower owner only on the next pass.
            RingManagerInternalAccess.admitNativeSpillOwner(
                    levelManager.ringManager, player, scatter.count(), ownerDeltaX16_16);
        } else {
            levelManager.ringManager.spawnLostRings(player, scatter.count(), frameCounter);
        }
    }

    void spawnFromNativePlayerTouch(AbstractPlayableSprite player, int scheduledFrame) {
        if (levelManager.ringManager == null) return;
        Scatter scatter = resolveScatter(player);
        if (scatter.beyondNativeLimit()) {
            queue(player, scheduledFrame, false);
        } else if (scatter.count() > 0) {
            RingManagerInternalAccess.admitNativeSpillOwner(levelManager.ringManager, player, scatter.count(), 0);
        }
    }

    void queue(AbstractPlayableSprite player, int scheduledFrame, boolean deferOwnerRingClear) {
        if (player == null || levelManager.ringManager == null) {
            return;
        }
        Scatter scatter = resolveScatter(player);
        int count = scatter.count();
        if (count <= 0) {
            return;
        }
        ObjectManager objectManager = levelManager.objectManager;
        int preallocatedFirstSlot = -1;
        if (objectManager != null && objectManager.preallocatesLostRingOwnerSlot()) {
            preallocatedFirstSlot = objectManager.allocateDynamicSlotAvoidingCurrentPassFrees();
        }
        int[] preallocatedSlots = preallocatedFirstSlot >= 0
                ? new int[] {preallocatedFirstSlot}
                : new int[0];
        boolean slotsFullyReserved = false;
        if (preallocatedFirstSlot >= 0 && objectManager != null
                && objectManager.lostRingRemainderAllocatesAfterOwnerSlot()) {
            // Every spill entry, including Ringfall's full-inventory extras, needs an SST;
            // the reservation stops at the shared truncation seam.
            int requested = scatter.beyondNativeLimit() ? count : Math.min(count, 32);
            int[] reserved = new int[requested];
            reserved[0] = preallocatedFirstSlot;
            int reservedCount = 1;
            int previousSlot = preallocatedFirstSlot;
            while (reservedCount < requested) {
                int slot = ObjectManagerInternalAccess.allocateLostRingSpillSlot(objectManager, previousSlot);
                if (slot < 0) {
                    break;
                }
                reserved[reservedCount++] = slot;
                previousSlot = slot;
            }
            preallocatedSlots = Arrays.copyOf(reserved, reservedCount);
            slotsFullyReserved = true;
        }
        pending.add(new PendingLostRingSpawn(
                player, count, scatter.beyondNativeLimit(), player.getCentreX(), player.getCentreY(),
                scheduledFrame, preallocatedSlots, slotsFullyReserved, deferOwnerRingClear,
                PlayerStageRoutines.captureLostRingTouchLayer(player)));
    }

    void processPending() {
        if (pending.isEmpty() || levelManager.ringManager == null) {
            return;
        }
        int frameCounter = levelManager.frameCounter;
        Iterator<PendingLostRingSpawn> iterator = pending.iterator();
        while (iterator.hasNext()) {
            PendingLostRingSpawn spawn = iterator.next();
            if (frameCounter <= spawn.frameCounter()) {
                continue;
            }
            if (allowSpill(spawn.player()) && spawn.player().getRingCount() > 0) {
                if (spawn.touchLayer() >= 0) {
                    RingManagerInternalAccess.spawnLayeredLostRingsWithInitialObjectStep(
                            levelManager.ringManager, spawn.player(), spawn.ringCount(), frameCounter,
                            spawn.x(), spawn.y(), spawn.preallocatedSlots(), spawn.slotsFullyReserved(),
                            spawn.deferOwnerRingClear(), spawn.beyondNativeLimit(), spawn.touchLayer());
                } else if (spawn.beyondNativeLimit()) {
                    RingManagerInternalAccess.spawnLostRingsBeyondNativeLimitWithInitialObjectStep(
                            levelManager.ringManager, spawn.player(), spawn.ringCount(), frameCounter,
                            spawn.x(), spawn.y(), spawn.preallocatedSlots(),
                            spawn.slotsFullyReserved(), spawn.deferOwnerRingClear());
                } else {
                    levelManager.ringManager.spawnLostRingsWithInitialObjectStep(
                            spawn.player(), spawn.ringCount(), frameCounter,
                            spawn.x(), spawn.y(), spawn.preallocatedSlots(),
                            spawn.slotsFullyReserved(), spawn.deferOwnerRingClear());
                }
            } else if (levelManager.objectManager != null) {
                for (int slot : spawn.preallocatedSlots()) {
                    levelManager.objectManager.releaseDynamicSlot(slot);
                }
            }
            iterator.remove();
        }
    }

    /**
     * Latches the scatter before allocation. Stock defers the native $20 ceiling to
     * Obj37_Init; Ringfall's full-inventory choice lifts it, so the percentage applies to
     * every held ring and only the ring counter bounds the count.
     */
    private Scatter resolveScatter(AbstractPlayableSprite player) {
        int held = player.getRingCount();
        if (held <= 0 || !allowSpill(player)) return Scatter.NONE;
        ObjectManager objects = levelManager.objectManager;
        var services = objects == null ? null : objects.getObjectServices();
        GameplayMutatorPolicySource source = services == null ? null
                : WorldSessionPolicyAccess.getService(services.worldSession(), GameplayMutatorPolicySource.class);
        GameplayMutatorPolicy policy = source == null ? GameplayMutatorPolicy.STOCK : source.policy();
        boolean fullInventory = policy.ringfallFullInventory();
        if (!fullInventory && policy.ringfallPercent() == 100 && policy.ringfallCap() == 0) {
            return new Scatter(held, false);
        }
        int basis = fullInventory ? held : Math.min(held, 32);
        int count = Math.min(basis, Math.max(1, basis * policy.ringfallPercent() / 100));
        if (policy.ringfallCap() != 0) count = Math.min(count, policy.ringfallCap());
        return new Scatter(count, fullInventory && count > 32);
    }

    private record Scatter(int count, boolean beyondNativeLimit) {
        static final Scatter NONE = new Scatter(0, false);
    }

    private boolean allowSpill(AbstractPlayableSprite player) {
        var objects = levelManager.objectManager;
        var services = objects == null ? null : objects.getObjectServices();
        if (LevelMutatorPolicyAccess.ringsAllowed(services)) return true;
        if (player.getRingCount() > 0) {
            var state = com.openggf.game.coop.CoopRoster.from(levelManager.getWorldSession()) != null
                    ? player.currentLevelState() : levelManager.getLevelGamestate();
            if (state != null) state.resetRingsForLoss();
            else player.setRingCount(0);
        }
        return false;
    }

    void reset() {
        releaseReservedSlots();
        pending.clear();
    }

    @Override
    public String key() {
        return "level-lost-ring-spawns";
    }

    @Override
    public Snapshot capture() {
        PendingLostRingSpawnSnapshot[] pendingSnapshots = new PendingLostRingSpawnSnapshot[pending.size()];
        for (int i = 0; i < pending.size(); i++) {
            PendingLostRingSpawn spawn = pending.get(i);
            pendingSnapshots[i] = new PendingLostRingSpawnSnapshot(
                    spawn.player().getCode(), spawn.ringCount(), spawn.beyondNativeLimit(), spawn.x(), spawn.y(),
                    spawn.frameCounter(), spawn.preallocatedSlots(), spawn.slotsFullyReserved(),
                    spawn.deferOwnerRingClear(), spawn.touchLayer());
        }
        return new Snapshot(pendingSnapshots);
    }

    @Override
    public void restore(Snapshot snapshot) {
        // The object-manager snapshot deliberately owns only object-backed slots,
        // not these queue reservations. During rewind it rebuilds its own slot
        // bitmap later in the registry, so releasing the current reservations
        // here would mutate an allocator that is about to be restored anyway.
        // Keep lifecycle reset separate: it still releases live reservations.
        pending.clear();
        for (PendingLostRingSpawnSnapshot saved : snapshot.pending()) {
            Sprite sprite = levelManager.spriteManager != null
                    ? levelManager.spriteManager.getSprite(saved.playerCode()) : null;
            if (!(sprite instanceof AbstractPlayableSprite player)) {
                throw new IllegalStateException(
                        "Lost-ring rewind owner is unavailable: " + saved.playerCode());
            }
            pending.add(new PendingLostRingSpawn(
                    player, saved.ringCount(), saved.beyondNativeLimit(), saved.x(), saved.y(),
                    saved.frameCounter(), saved.preallocatedSlots(), saved.slotsFullyReserved(),
                    saved.deferOwnerRingClear(), saved.touchLayer()));
        }
    }

    @Override
    public void resetForMissingSnapshot() {
        // See restore: ObjectManager restores its authoritative occupancy as part
        // of the same rewind operation. A missing queue snapshot means no queued
        // external reservations should be reclaimed afterwards.
        pending.clear();
    }

    /**
     * Reclaims saved queue-owned slots after all rewindable subsystem owners
     * have restored their own state. Kept separate from {@link #restore(Snapshot)}
     * because ObjectManager intentionally excludes external reservations from its
     * slot snapshot.
     */
    void reconcileReservationsAfterRewindRestore() {
        ObjectManager objectManager = levelManager.objectManager;
        if (objectManager == null) {
            return;
        }
        for (PendingLostRingSpawn spawn : pending) {
            for (int slot : spawn.preallocatedSlots()) {
                if (!objectManager.reserveDynamicSlot(slot)) {
                    throw new IllegalStateException(
                            "Lost-ring rewind reservation is occupied: " + slot);
                }
            }
        }
    }

    private void releaseReservedSlots() {
        if (levelManager.objectManager == null) {
            return;
        }
        for (PendingLostRingSpawn spawn : pending) {
            for (int slot : spawn.preallocatedSlots()) {
                levelManager.objectManager.releaseDynamicSlot(slot);
            }
        }
    }

    private record PendingLostRingSpawn(
            AbstractPlayableSprite player, int ringCount, boolean beyondNativeLimit, int x, int y, int frameCounter,
            int[] preallocatedSlots, boolean slotsFullyReserved, boolean deferOwnerRingClear, int touchLayer) {
        private PendingLostRingSpawn {
            preallocatedSlots = preallocatedSlots.clone();
        }

        @Override
        public int[] preallocatedSlots() {
            return preallocatedSlots.clone();
        }
    }

    record Snapshot(PendingLostRingSpawnSnapshot[] pending) {
        Snapshot {
            pending = pending.clone();
        }

        @Override
        public PendingLostRingSpawnSnapshot[] pending() {
            return pending.clone();
        }
    }

    private record PendingLostRingSpawnSnapshot(
            String playerCode, int ringCount, boolean beyondNativeLimit, int x, int y, int frameCounter,
            int[] preallocatedSlots, boolean slotsFullyReserved, boolean deferOwnerRingClear, int touchLayer) {
        private PendingLostRingSpawnSnapshot {
            preallocatedSlots = preallocatedSlots.clone();
        }

        @Override
        public int[] preallocatedSlots() {
            return preallocatedSlots.clone();
        }
    }
}
