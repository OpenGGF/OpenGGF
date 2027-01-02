package com.openggf.level.rings;

import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Engine-only ring seams, deliberately outside the creator-facing Mod API. */
public final class RingManagerInternalAccess {
    private RingManagerInternalAccess() { }

    /** A runway's ground replaces the layout outside {@code left}..{@code right}. */
    public static void retireOutside(RingManager rings, int left, int right) {
        if (rings != null) rings.retireOutside(left, right);
    }

    public static void rebaseAttracted(RingManager rings, int dx) {
        if (rings != null) rings.rebaseAttracted(dx);
    }

    /** Process_Sprites adds its descending slot counter to V_int_run_count
     * for the ring probe. Include the fixed tail after the dynamic slots
     * (sonic3k.asm:35664-35672,36005-36020). Overflow slots extend the count
     * past zero and leave the phase of the original slots unchanged. */
    public static int spillPhaseForSlot(ObjectManager manager, int slot) {
        int end = manager != null ? manager.getLastProcessSlotExclusive() : 128;
        return end - 1 - slot;
    }

    public static void initializeActPlacement(RingManager manager, int cameraX) {
        manager.initializeActPlacement(cameraX);
    }

    public static void inheritAttractedRings(RingManager manager, RingManager previous,
            com.openggf.level.SeamlessLevelTransitionRequest request) {
        manager.inheritAttractedRings(previous, request);
    }

    public static boolean touchRetainedAttractedRing(RingManager manager, int slot,
            AbstractPlayableSprite player, int left, int top, int height, int width,
            int invulnerableFrames) {
        return manager != null
                && manager.touchRetainedAttractedRing(slot, player, left, top, height, width, invulnerableFrames);
    }

    /**
     * Collects a placed ring whose object runs later in the same object pass as the collecting touch, so
     * its first sparkle execution is the touch's own frame (not the next, as for Sonic 1's ring).
     */
    public static boolean collectPlacedRingBeforeItsPass(RingManager manager, RingSpawn ring,
                                                         AbstractPlayableSprite player, int frameCounter) {
        return manager.collectPlacedRing(ring, player, frameCounter, frameCounter);
    }

    /** The object ID a spilled ring carries in this game (see {@link com.openggf.game.internal.LostRingObjectId}). */
    public static int lostRingObjectId(RingManager manager) {
        return manager.lostRingObjectId();
    }

    /** Observe the existing ring/sparkle draw without primary-camera culling or advancing clocks. */
    public static void appendLostRingNativeDisplayArt(LostRingObjectInstance ring) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(RingManagerInternalAccess.class);
        if (caller.getClassLoader() != RingManagerInternalAccess.class.getClassLoader())
            throw new SecurityException("Native display observation belongs to the engine renderer");
        java.util.Objects.requireNonNull(ring).appendNativeDisplayArt();
    }

    /** Retires stale mirrors without advancing a loop's undispatched shared animation clock. */
    public static void updateLostRingHousekeeping(RingManager manager) {
        manager.updateLostRingHousekeeping();
    }

    /** Bind before reset(); native Init seeds both cursor pairs from the first camera. */
    public static void enableNativeCompetitionStreaming(RingManager manager,
                                                         NativeCompetitionRingStreaming streaming) {
        manager.enableNativeCompetitionStreaming(streaming);
    }

    public static com.openggf.game.rewind.RewindSnapshottable<Object> nativeCompetitionStreamingRewindAdapter(
            RingManager manager) {
        return new com.openggf.game.rewind.RewindSnapshottable<>() {
            @Override public String key() { return "native_competition_ring_streaming"; }
            @Override public Object capture() { return manager.captureNativeCompetitionStreaming(); }
            @Override public void restore(Object snapshot) { manager.restoreNativeCompetitionStreaming(snapshot); }
        };
    }

    public static void swapNativeCompetitionStreamingSlots(RingManager manager) {
        manager.swapNativeCompetitionStreamingSlots();
    }

    /** Capture the placement index used by collection, including equal legacy records. */
    public static boolean awardDynamicStageRing(RingManager rings, AbstractPlayableSprite player) {
        return rings.awardDynamicStageRing(player);
    }

    public static int spawnIndexForRewind(RingManager rings, RingSpawn spawn) {
        return rings.spawnIndexForRewind(spawn);
    }

    /** Rebind a copied placement value to the restore-time collection owner. */
    public static RingSpawn resolveSpawnForRewind(RingManager rings, RingSpawn value, int index) {
        return rings.resolveSpawnForRewind(value, index);
    }

    /** The spill of an owner left by an earlier hurt, on the owner's own turn (see {@link LostRingObjectInstance#pendingSpillOwner}). */
    static void spillFromPendingOwner(RingManager rings, LostRingObjectInstance owner, AbstractPlayableSprite player,
                                      int ringCount, int frameCounter, int x, int y) {
        rings.spillFromPendingOwner(owner, player, ringCount, frameCounter, x, y);
    }

    public static void admitNativeSpillOwner(RingManager rings, AbstractPlayableSprite player,
                                             int ringCount, int ownerDeltaX16_16) {
        rings.admitNativeSpillOwner(player, ringCount, ownerDeltaX16_16);
    }

    /** Immediate spill that may exceed Obj37_Init's native 32-ring ceiling. */
    public static void spawnLostRingsBeyondNativeLimit(RingManager rings, AbstractPlayableSprite player,
                                                       int ringCount, int frameCounter) {
        rings.spawnLostRingsBeyondNativeLimit(player, ringCount, frameCounter);
    }

    public static void spawnLayeredLostRingsWithInitialObjectStep(
            RingManager rings, AbstractPlayableSprite player, int ringCount, int frameCounter, int x, int y,
            int[] preallocatedSlots, boolean slotsFullyReserved, boolean forceDeferredOwnerRingClear,
            boolean beyondNativeLimit, int touchLayer) {
        rings.spawnLayeredLostRingsWithInitialObjectStep(player, ringCount, frameCounter, x, y,
                preallocatedSlots, slotsFullyReserved, forceDeferredOwnerRingClear, beyondNativeLimit, touchLayer);
    }

    /** Deferred spill that may exceed the native ceiling; only native entries use reserved slots. */
    public static void spawnLostRingsBeyondNativeLimitWithInitialObjectStep(
            RingManager rings, AbstractPlayableSprite player, int ringCount, int frameCounter, int x, int y,
            int[] preallocatedSlots, boolean slotsFullyReserved, boolean forceDeferredOwnerRingClear) {
        rings.spawnLostRingsBeyondNativeLimitWithInitialObjectStep(player, ringCount, frameCounter, x, y,
                preallocatedSlots, slotsFullyReserved, forceDeferredOwnerRingClear);
    }
}
