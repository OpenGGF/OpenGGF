package com.openggf.game.rewind.snapshot;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.solid.ContactKind;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PerObjectRewindSnapshot;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Composite snapshot of ObjectManager state — slot inventory + per-slot captured
 * object state, dynamic children, placement cursors, and
 * scalar counters.
 *
 * <p>v1 stores live {@link ObjectSpawn} refs (in-memory {@code KeyframeStore});
 * v2 will need a stable ID scheme for disk-spill serialization, because live
 * Java references will not survive process boundaries or save-game persistence.
 *
 * <p>The snapshot covers:
 * <ul>
 *   <li>The owned {@code usedSlots} BitSet as a {@code long[]} (serialization-friendly).
 *       It is derived from active objects, dynamic objects, and reserved child slots so
 *       rewind preserves live slot occupants without preserving ownerless allocator bits.</li>
 *   <li>Per-active-slot entries: spawn identity + captured per-instance state.</li>
 *   <li>Scalar counters: {@code frameCounter}, {@code vblaCounter},
 *       {@code currentExecSlot}, {@code peakSlotCount}.</li>
 *   <li>Render-cache dirty flag ({@code bucketsDirty}).</li>
 *   <li>Reserved child-slot mapping entries ({@code childSpawns}).</li>
 *   <li>Dynamic object entries. Restore recreates supported entries through generic
 *       dynamic restore; unsupported entries remain diagnostic-only until a recreate
 *       path is added.</li>
 *   <li>Placement cursor/window state needed by the next replayed frame.</li>
 * </ul>
 */
public record ObjectManagerSnapshot(
        long[] usedSlotsBits,
        List<PerSlotEntry> slots,
        int frameCounter,
        int vblaCounter,
        int currentExecSlot,
        int peakSlotCount,
        boolean bucketsDirty,
        List<ChildSpawnEntry> childSpawns,
        List<DynamicObjectEntry> dynamicObjects,
        PlacementSnapshot placement,
        List<SolidContactRidingEntry> solidContactRiding,
        SolidContactState solidContactState,
        PlaneSwitcherSnapshot planeSwitchers,
        TouchResponseOverlapState touchResponseOverlap,
        /**
         * Captured value of {@code ObjectManager.dynamicObjectIdCounter} at capture time.
         * Restored verbatim so any new dynamics spawned after a restore get non-colliding
         * ids. {@code 0} for legacy snapshots (default-null-tolerant: the restore path
         * uses the captured value if present, or leaves the live counter unchanged if
         * the snapshot was captured before this field existed).
         */
        int dynamicObjectIdCounter,
        CollisionResponseState collisionResponseState,
        int sineCosineInputFraction,
        long[] overflowUsedSlotsBits,
        Map<Integer, Integer> pendingAnimationSteps,
        com.openggf.level.objects.CreationProgress progress
) {
    public ObjectManagerSnapshot {
        sineCosineInputFraction &= 0xFFFF;
        usedSlotsBits = usedSlotsBits == null ? new long[0] : Arrays.copyOf(usedSlotsBits, usedSlotsBits.length);
        overflowUsedSlotsBits = overflowUsedSlotsBits == null ? new long[0] : overflowUsedSlotsBits.clone();
        pendingAnimationSteps = Map.copyOf(pendingAnimationSteps);
        slots = List.copyOf(slots);
        childSpawns = List.copyOf(childSpawns);
        dynamicObjects = List.copyOf(dynamicObjects);
        solidContactRiding = solidContactRiding == null ? List.of() : List.copyOf(solidContactRiding);
        solidContactState = solidContactState == null
                ? SolidContactState.fromRiding(solidContactRiding)
                : solidContactState;
        planeSwitchers = planeSwitchers == null ? PlaneSwitcherSnapshot.empty() : planeSwitchers;
        touchResponseOverlap = touchResponseOverlap == null
                ? TouchResponseOverlapState.empty() : touchResponseOverlap;
        collisionResponseState = collisionResponseState == null
                ? CollisionResponseState.empty() : collisionResponseState;
    }

    /** Compatibility for snapshots predating overflow slot occupancy. */
    public ObjectManagerSnapshot(long[] usedSlotsBits, List<PerSlotEntry> slots,
            int frameCounter, int vblaCounter, int currentExecSlot, int peakSlotCount,
            boolean bucketsDirty, List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects, PlacementSnapshot placement,
            List<SolidContactRidingEntry> solidContactRiding, SolidContactState solidContactState,
            PlaneSwitcherSnapshot planeSwitchers, TouchResponseOverlapState touchResponseOverlap,
            int dynamicObjectIdCounter, CollisionResponseState collisionResponseState,
            int sineCosineInputFraction) {
        this(usedSlotsBits, slots, frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement, solidContactRiding,
                solidContactState, planeSwitchers, touchResponseOverlap, dynamicObjectIdCounter,
                collisionResponseState, sineCosineInputFraction, null, Map.of(), com.openggf.level.objects.CreationProgress.EMPTY);
    }

    /** Compatibility for snapshots predating the fractional arithmetic input. */
    public ObjectManagerSnapshot(long[] usedSlotsBits, List<PerSlotEntry> slots,
            int frameCounter, int vblaCounter, int currentExecSlot, int peakSlotCount,
            boolean bucketsDirty, List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects, PlacementSnapshot placement,
            List<SolidContactRidingEntry> solidContactRiding, SolidContactState solidContactState,
            PlaneSwitcherSnapshot planeSwitchers, TouchResponseOverlapState touchResponseOverlap,
            int dynamicObjectIdCounter, CollisionResponseState collisionResponseState) {
        this(usedSlotsBits, slots, frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement, solidContactRiding,
                solidContactState, planeSwitchers, touchResponseOverlap, dynamicObjectIdCounter,
                collisionResponseState, 0);
    }

    /** Backward-compatible constructor before collision-list rewind state. */
    public ObjectManagerSnapshot(
            long[] usedSlotsBits,
            List<PerSlotEntry> slots,
            int frameCounter,
            int vblaCounter,
            int currentExecSlot,
            int peakSlotCount,
            boolean bucketsDirty,
            List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects,
            PlacementSnapshot placement,
            List<SolidContactRidingEntry> solidContactRiding,
            SolidContactState solidContactState,
            PlaneSwitcherSnapshot planeSwitchers,
            TouchResponseOverlapState touchResponseOverlap,
            int dynamicObjectIdCounter
    ) {
        this(
                usedSlotsBits, slots,
                frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement,
                solidContactRiding, solidContactState,
                planeSwitchers, touchResponseOverlap,
                dynamicObjectIdCounter,
                CollisionResponseState.empty()
        );
    }

    /** Backward-compatible 14-arg constructor (pre-Task-2 callers; counter defaults to 0). */
    public ObjectManagerSnapshot(
            long[] usedSlotsBits,
            List<PerSlotEntry> slots,
            int frameCounter,
            int vblaCounter,
            int currentExecSlot,
            int peakSlotCount,
            boolean bucketsDirty,
            List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects,
            PlacementSnapshot placement,
            List<SolidContactRidingEntry> solidContactRiding,
            SolidContactState solidContactState,
            PlaneSwitcherSnapshot planeSwitchers,
            TouchResponseOverlapState touchResponseOverlap
    ) {
        this(
                usedSlotsBits, slots,
                frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement,
                solidContactRiding, solidContactState,
                planeSwitchers, touchResponseOverlap,
                0,
                CollisionResponseState.empty()
        );
    }

    public ObjectManagerSnapshot(
            long[] usedSlotsBits,
            List<PerSlotEntry> slots,
            int frameCounter,
            int vblaCounter,
            int currentExecSlot,
            int peakSlotCount,
            boolean bucketsDirty,
            List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects,
            PlacementSnapshot placement,
            List<SolidContactRidingEntry> solidContactRiding
    ) {
        this(
                usedSlotsBits, slots,
                frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement,
                solidContactRiding,
                SolidContactState.fromRiding(solidContactRiding),
                PlaneSwitcherSnapshot.empty(),
                TouchResponseOverlapState.empty()
        );
    }

    public ObjectManagerSnapshot(
            long[] usedSlotsBits,
            List<PerSlotEntry> slots,
            int frameCounter,
            int vblaCounter,
            int currentExecSlot,
            int peakSlotCount,
            boolean bucketsDirty,
            List<ChildSpawnEntry> childSpawns,
            List<DynamicObjectEntry> dynamicObjects,
            PlacementSnapshot placement
    ) {
        this(
                usedSlotsBits, slots,
                frameCounter, vblaCounter, currentExecSlot, peakSlotCount,
                bucketsDirty, childSpawns, dynamicObjects, placement,
                List.of()
        );
    }

    /**
     * Snapshot of one active slot.
     *
     * @param slotIndex slot index in the Object Status Table (0-based, game-specific range)
     * @param spawn     the {@link ObjectSpawn} that produced this instance; live ref, stable
     *                  in-memory across rewind (v1 in-memory KeyframeStore only)
     * @param className concrete class name of the captured instance; used by the in-place
     *                  restore path to verify the live instance matches before reusing it.
     *                  May be {@code null} for legacy snapshot constructions, in which case
     *                  restore always falls back to recreate.
     * @param state     captured per-instance state from
     *                  {@link com.openggf.level.objects.AbstractObjectInstance#captureRewindState()}
     * @param objectId  the stable rewind identity for this instance, minted at spawn time and
     *                  captured here so the restore path can register it in the identity table.
     *                  {@code null} for legacy snapshot entries captured before Task 2.
     */
    public record PerSlotEntry(
            int slotIndex,
            ObjectSpawn spawn,
            String className,
            PerObjectRewindSnapshot state,
            ObjectRefId objectId
    ) {
        /** Backward-compatible constructor (pre-Task-2 callers; objectId defaults to null). */
        public PerSlotEntry(int slotIndex, ObjectSpawn spawn, String className, PerObjectRewindSnapshot state) {
            this(slotIndex, spawn, className, state, null);
        }

        /** Backward-compatible 3-arg constructor (pre-className callers). */
        public PerSlotEntry(int slotIndex, ObjectSpawn spawn, PerObjectRewindSnapshot state) {
            this(slotIndex, spawn, null, state, null);
        }
    }

    /**
     * One entry in the reserved-child-slot mapping.
     *
     * <p>The ObjectManager keeps a {@code Map<ObjectSpawn, int[]>} of pre-allocated
     * child slots (used for objects like S1 rings that allocate sibling SST slots before
     * ObjPosLoad). This record captures one parent→slot-array pair.
     *
     * @param parentSpawn  the parent object's spawn (live ref, stable in-memory)
     * @param reservedSlots the slot indices that were pre-allocated for this parent
     */
    public record ChildSpawnEntry(
            ObjectSpawn parentSpawn,
            int[] reservedSlots
    ) {
        public ChildSpawnEntry {
            reservedSlots = reservedSlots == null ? new int[0] : Arrays.copyOf(reservedSlots, reservedSlots.length);
        }
    }

    /** Structural adoption evidence. A known null parent was absent from the captured population;
     * an unknown family came through an uninstrumented admission. Null metadata on an entry
     * is reserved for legacy snapshots and retains their historical FIFO compatibility. */
    public record ConstructionFamily(boolean known, ObjectRefId parentId) {
        public ConstructionFamily {
            if (!known && parentId != null) throw new IllegalArgumentException("Unknown family has a parent id");
        }
    }

    public record DynamicObjectEntry(
            String className,
            ObjectSpawn spawn,
            int slotIndex,
            PerObjectRewindSnapshot state,
            PlayableEntity playerOwner,
            /**
             * Stable rewind identity for this dynamic object, minted at spawn time and
             * captured here so the restore path can register it in the identity table after
             * the object is reconstructed. {@code null} for legacy snapshot entries.
             */
            ObjectRefId objectId,
            /** Owning compiled-mod id, or {@code null} for engine-defined classes. */
            String ownerModId,
            boolean rewindableAuxiliary,
            /** Captured registered player role; null retains the legacy unregistered-owner reference. */
            PlayerRefId playerOwnerId,
            ConstructionFamily constructionFamily,
            boolean awaitingFirstTouchExecution
    ) {
        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId, String ownerModId, boolean rewindableAuxiliary,
                                  PlayerRefId playerOwnerId, ConstructionFamily constructionFamily) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, ownerModId,
                    rewindableAuxiliary, playerOwnerId, constructionFamily, false);
        }

        /** Preserve the former canonical constructor ABI and its legacy semantics. */
        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId, String ownerModId, boolean rewindableAuxiliary,
                                  PlayerRefId playerOwnerId) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, ownerModId,
                    rewindableAuxiliary, playerOwnerId, null);
        }

        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId, String ownerModId, boolean rewindableAuxiliary) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, ownerModId, rewindableAuxiliary, null);
        }

        /** Backward-compatible constructor (pre-loader-aware rewind). */
        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, null, false);
        }
        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId, String ownerModId) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, ownerModId, false);
        }

        public DynamicObjectEntry(String className, ObjectSpawn spawn, int slotIndex,
                                  PerObjectRewindSnapshot state, PlayableEntity playerOwner,
                                  ObjectRefId objectId, boolean rewindableAuxiliary) {
            this(className, spawn, slotIndex, state, playerOwner, objectId, null, rewindableAuxiliary);
        }
        /** Backward-compatible constructor that includes playerOwner but not objectId. */
        public DynamicObjectEntry(
                String className,
                ObjectSpawn spawn,
                int slotIndex,
                PerObjectRewindSnapshot state,
                PlayableEntity playerOwner
        ) {
            this(className, spawn, slotIndex, state, playerOwner, null, null, false);
        }

        /** Backward-compatible 4-arg constructor (no playerOwner, no objectId). */
        public DynamicObjectEntry(
                String className,
                ObjectSpawn spawn,
                int slotIndex,
                PerObjectRewindSnapshot state
        ) {
            this(className, spawn, slotIndex, state, null, null, null, false);
        }
    }

    public record CollisionResponseState(
            List<ObjectRefId> previousCollisionObjectIds,
            List<ObjectRefId> currentCollisionBuildObjectIds,
            boolean usePreviousCollisionList,
            int currentCollisionBuildCursor,
            CollisionBuildStage collisionBuildStage,
            List<AttractedRingTouchEntry> previousAttractedRingEntries,
            List<AttractedRingTouchEntry> currentAttractedRingEntries,
            List<Integer> previousCollisionSlots,
            List<Integer> currentCollisionSlots,
            boolean slotAddressed
    ) {
        /**
         * A slot-addressed list stores each entry as the SST slot its word names,
         * in place of object ids: Touch_Loop dereferences the word, not an object
         * (sonic3k.asm:20694-20699), so restore resolves each slot to whatever
         * occupies it, and a slot freed after listing resolves to nothing.
         */
        public CollisionResponseState {
            previousCollisionSlots = previousCollisionSlots == null
                    ? List.of() : List.copyOf(previousCollisionSlots);
            currentCollisionSlots = currentCollisionSlots == null
                    ? List.of() : List.copyOf(currentCollisionSlots);
            previousCollisionObjectIds = previousCollisionObjectIds == null
                    ? List.of() : List.copyOf(previousCollisionObjectIds);
            currentCollisionBuildObjectIds = currentCollisionBuildObjectIds == null
                    ? List.of() : List.copyOf(currentCollisionBuildObjectIds);
            collisionBuildStage = collisionBuildStage == null
                    ? CollisionBuildStage.IDLE : collisionBuildStage;
            previousAttractedRingEntries = previousAttractedRingEntries == null
                    ? List.of() : List.copyOf(previousAttractedRingEntries);
            currentAttractedRingEntries = currentAttractedRingEntries == null
                    ? List.of() : List.copyOf(currentAttractedRingEntries);
        }

        public CollisionResponseState(
                List<ObjectRefId> previousCollisionObjectIds,
                List<ObjectRefId> currentCollisionBuildObjectIds,
                boolean usePreviousCollisionList,
                int currentCollisionBuildCursor,
                CollisionBuildStage collisionBuildStage,
                List<AttractedRingTouchEntry> previousAttractedRingEntries,
                List<AttractedRingTouchEntry> currentAttractedRingEntries) {
            this(previousCollisionObjectIds, currentCollisionBuildObjectIds,
                    usePreviousCollisionList, currentCollisionBuildCursor, collisionBuildStage,
                    previousAttractedRingEntries, currentAttractedRingEntries,
                    List.of(), List.of(), false);
        }

        public CollisionResponseState(
                List<ObjectRefId> previousCollisionObjectIds,
                List<ObjectRefId> currentCollisionBuildObjectIds,
                boolean usePreviousCollisionList,
                int currentCollisionBuildCursor,
                CollisionBuildStage collisionBuildStage) {
            this(previousCollisionObjectIds, currentCollisionBuildObjectIds,
                    usePreviousCollisionList, currentCollisionBuildCursor, collisionBuildStage,
                    List.of(), List.of());
        }

        public CollisionResponseState(
                List<ObjectRefId> previousCollisionObjectIds,
                List<ObjectRefId> currentCollisionBuildObjectIds,
                boolean usePreviousCollisionList) {
            this(previousCollisionObjectIds, currentCollisionBuildObjectIds,
                    usePreviousCollisionList,
                    currentCollisionBuildObjectIds != null
                            ? currentCollisionBuildObjectIds.size() : 0,
                    CollisionBuildStage.IDLE);
        }

        public static CollisionResponseState empty() {
            return new CollisionResponseState(
                    List.of(), List.of(), false, 0, CollisionBuildStage.IDLE);
        }
    }

    /** A subsystem-owned SST at its original position among ordinary publishers. */
    public record AttractedRingTouchEntry(int slot, int precedingObjects) { }

    public enum CollisionBuildStage {
        IDLE,
        PREVIOUS_READ_FROZEN,
        CURRENT_BUILD_RESET,
        CURRENT_BUILDING,
        DYNAMIC_BUILD_COMPLETE,
        COMPLETED
    }

    public record SolidContactRidingEntry(
            PlayableEntity player,
            ObjectSpawn objectSpawn,
            int objectSlotIndex,
            int pieceIndex,
            PlayerRefId playerId
    ) {
        public SolidContactRidingEntry {
            validateContactPlayer(player, playerId);
        }

        public SolidContactRidingEntry(PlayableEntity player, ObjectSpawn objectSpawn,
                int objectSlotIndex, int pieceIndex) {
            this(player, objectSpawn, objectSlotIndex, pieceIndex, null);
        }
    }

    /**
     * Complete snapshot of the solid-contact collaborator's state: the ROM-shaped
     * contact registers (each player's {@code interact} ride and each object's
     * per-player standing/pushing bits) plus the collaborator frame counter
     * handed to listener callbacks.
     */
    public record SolidContactState(
            int frameCounter,
            List<SolidContactRidingEntry> riding,
            List<SolidContactLatchEntry> standingBits,
            List<SolidContactLatchEntry> pushingBits,
            List<SolidContactRidingEntry> pushTargets
    ) {
        public SolidContactState {
            riding = riding == null ? List.of() : List.copyOf(riding);
            standingBits = standingBits == null ? List.of() : List.copyOf(standingBits);
            pushingBits = pushingBits == null ? List.of() : List.copyOf(pushingBits);
            pushTargets = pushTargets == null ? List.of() : List.copyOf(pushTargets);
        }

        /** State without push targets (only the re-evaluating solid family writes them). */
        public SolidContactState(int frameCounter, List<SolidContactRidingEntry> riding,
                List<SolidContactLatchEntry> standingBits, List<SolidContactLatchEntry> pushingBits) {
            this(frameCounter, riding, standingBits, pushingBits, List.of());
        }

        public static SolidContactState empty() {
            return fromRiding(List.of());
        }

        public static SolidContactState fromRiding(List<SolidContactRidingEntry> riding) {
            return new SolidContactState(0, riding, List.of(), List.of());
        }
    }

    public record SolidContactLatchEntry(
            PlayableEntity player,
            List<SolidContactLatchKey> keys,
            PlayerRefId playerId
    ) {
        public SolidContactLatchEntry {
            validateContactPlayer(player, playerId);
            keys = keys == null ? List.of() : List.copyOf(keys);
        }

        public SolidContactLatchEntry(PlayableEntity player, List<SolidContactLatchKey> keys) {
            this(player, keys, null);
        }
    }

    /** A membership retains either its captured registered role or its standalone identity. */
    public record SolidContactPlayerBinding(PlayableEntity player, PlayerRefId playerId) {
        public SolidContactPlayerBinding {
            validateContactPlayer(player, playerId);
            if (player == null && playerId == null) {
                throw new IllegalArgumentException("Contact membership requires a player binding");
            }
        }
    }

    private static void validateContactPlayer(PlayableEntity player, PlayerRefId playerId) {
        if (playerId != null && (player != null || playerId.isNull())) {
            throw new IllegalArgumentException("Registered contact player requires only a non-null role id");
        }
    }

    public record SolidContactLatchKey(
            ObjectSpawn spawn,
            int slotIndex,
            boolean instanceKey,
            int pieceIndex
    ) {
        /** Legacy single-owner latches have no folded child scope. */
        public SolidContactLatchKey(ObjectSpawn spawn, int slotIndex, boolean instanceKey) {
            this(spawn, slotIndex, instanceKey, -1);
        }
    }

    /**
     * Snapshot of {@code ObjectManager.Placement}'s cursor/window state.
     *
     * <p>Active object instances alone are not enough for deterministic rewind:
     * the next replayed frame runs placement update/load against cursor state,
     * dormant/remembered latches, and active spawn membership. Leaving those at
     * the later live frame makes seek+replay diverge immediately.
     */
    public record PlacementSnapshot(
            int[] activeSpawnIndices,
            long[] rememberedBits,
            long[] stayActiveBits,
            long[] destroyedInWindowBits,
            long[] dormantBits,
            long[] destroyedForPresentationBits,
            int cursorIndex,
            int lastCameraX,
            int lastCameraChunk,
            boolean counterBasedRespawn,
            boolean execThenLoadPlacement,
            boolean permanentDestroyLatch,
            int maxDynamicSlots,
            boolean lastScrollBackward,
            int leftCursorIndex,
            int fwdCounter,
            int bwdCounter,
            byte[] objState,
            List<SpawnCounterEntry> spawnCounters,
            long[] pendingCursorLoadBits,
            int[] pendingCursorLoadOrder,
            long[] deferredVerticalLoadBits,
            int twoAxisCameraYCoarse,
            /**
             * Captured value of {@code ObjectManager.s2LatchedObjectManagerCameraX}
             * — the S2 post-camera coarse-X latch consumed by object-side
             * MarkObjGone/MarkObjGone2 unload checks on the NEXT RunObjects pass
             * (docs/s2disasm/s2.asm:5111-5112, 33033-33036). Leaving it at the
             * later live frame after a seek makes the first replayed frames
             * unload against a future camera edge, permuting slot allocation.
             * {@code Integer.MIN_VALUE} for legacy snapshots (restore falls back
             * to the live camera value, matching pre-latch behavior).
             */
            int s2LatchedCameraX
    ) {
        public PlacementSnapshot {
            activeSpawnIndices = activeSpawnIndices == null
                    ? new int[0] : Arrays.copyOf(activeSpawnIndices, activeSpawnIndices.length);
            rememberedBits = rememberedBits == null
                    ? new long[0] : Arrays.copyOf(rememberedBits, rememberedBits.length);
            stayActiveBits = stayActiveBits == null
                    ? new long[0] : Arrays.copyOf(stayActiveBits, stayActiveBits.length);
            destroyedInWindowBits = destroyedInWindowBits == null
                    ? new long[0] : Arrays.copyOf(destroyedInWindowBits, destroyedInWindowBits.length);
            dormantBits = dormantBits == null
                    ? new long[0] : Arrays.copyOf(dormantBits, dormantBits.length);
            destroyedForPresentationBits = destroyedForPresentationBits == null
                    ? new long[0] : destroyedForPresentationBits.clone();
            objState = objState == null ? new byte[0] : Arrays.copyOf(objState, objState.length);
            spawnCounters = List.copyOf(spawnCounters);
            pendingCursorLoadBits = pendingCursorLoadBits == null
                    ? new long[0] : Arrays.copyOf(pendingCursorLoadBits, pendingCursorLoadBits.length);
            pendingCursorLoadOrder = pendingCursorLoadOrder == null
                    ? new int[0] : Arrays.copyOf(pendingCursorLoadOrder, pendingCursorLoadOrder.length);
            deferredVerticalLoadBits = deferredVerticalLoadBits == null
                    ? new long[0] : Arrays.copyOf(deferredVerticalLoadBits, deferredVerticalLoadBits.length);
        }

        public PlacementSnapshot(
                int[] activeSpawnIndices,
                long[] rememberedBits,
                long[] stayActiveBits,
                long[] destroyedInWindowBits,
                long[] dormantBits,
                int cursorIndex,
                int lastCameraX,
                int lastCameraChunk,
                boolean counterBasedRespawn,
                boolean execThenLoadPlacement,
                boolean permanentDestroyLatch,
                int maxDynamicSlots,
                boolean lastScrollBackward,
                int leftCursorIndex,
                int fwdCounter,
                int bwdCounter,
                byte[] objState,
                List<SpawnCounterEntry> spawnCounters
        ) {
            this(
                    activeSpawnIndices,
                    rememberedBits,
                    stayActiveBits,
                    destroyedInWindowBits,
                    dormantBits,
                    new long[0],
                    cursorIndex,
                    lastCameraX,
                    lastCameraChunk,
                    counterBasedRespawn,
                    execThenLoadPlacement,
                    permanentDestroyLatch,
                    maxDynamicSlots,
                    lastScrollBackward,
                    leftCursorIndex,
                    fwdCounter,
                    bwdCounter,
                    objState,
                    spawnCounters,
                    new long[0],
                    new int[0],
                    new long[0],
                    Integer.MIN_VALUE,
                    Integer.MIN_VALUE);
        }
    }

    public record SpawnCounterEntry(int spawnIndex, int counter) {}

    /**
     * Snapshot of {@code ObjectPlaneSwitcherController}' per-spawn, per-player
     * side latches. Plane switchers trigger only on side transitions, so
     * restoring player layer/top/lrb bits is not enough; the hidden previous
     * side controls whether the next frame crosses or only seeds the latch.
     */
    public record PlaneSwitcherSnapshot(
            List<PlaneSwitcherEntry> entries
    ) {
        public PlaneSwitcherSnapshot {
            entries = entries == null ? List.of() : List.copyOf(entries);
        }

        public static PlaneSwitcherSnapshot empty() {
            return new PlaneSwitcherSnapshot(List.of());
        }
    }

    public record PlaneSwitcherEntry(
            ObjectSpawn spawn,
            int lastSideState,
            boolean hasLastSideState,
            List<PlaneSwitcherPlayerSideEntry> playerSides
    ) {
        public PlaneSwitcherEntry {
            playerSides = playerSides == null ? List.of() : List.copyOf(playerSides);
        }
    }

    public record PlaneSwitcherPlayerSideEntry(
            PlayableEntity player,
            int sideState
    ) {}

    /**
     * Snapshot of {@code ObjectManager.TouchResponses}' double-buffer overlap
     * state. Edge-trigger collision detection in {@code TouchResponses.update}
     * reads {@code overlapping} (last frame's overlap set) and writes to
     * {@code building}, then swaps. Without capturing this state, a
     * {@code seekTo} restore loses both the overlap set CONTENT (which
     * objects the player was overlapping last frame) and the buffer-swap
     * PARITY (which buffer is currently {@code overlapping} vs
     * {@code building}). The parity offset persists frame-after-frame and
     * causes edge-trigger logic to fire/miss at different moments in
     * forward-only vs rewind-replay runs, surfacing as the iter-1631
     * divergence in {@code TestRewindTorture}.
     *
     * <p>Buffer content is encoded as slot indices (the buffers contain
     * live {@code ObjectInstance} refs that change identity across restore;
     * slot index is stable). Restore looks up by slot via the
     * post-instantiation active-objects view.
     *
     * @param mainOverlappingSlotIndices  slot ids in main player's
     *                                    {@code overlapping} buffer
     * @param mainBuildingSlotIndices     slot ids in main player's
     *                                    {@code building} buffer
     * @param mainParitySwapped           true when {@code overlapping=bufferB}
     *                                    (after odd number of swaps)
     * @param sidekickEntries             per-sidekick overlap state
     */
    public record TouchResponseOverlapState(
            int[] mainOverlappingSlotIndices,
            int[] mainBuildingSlotIndices,
            boolean mainParitySwapped,
            List<SidekickOverlapEntry> sidekickEntries
    ) {
        public TouchResponseOverlapState {
            mainOverlappingSlotIndices = mainOverlappingSlotIndices == null
                    ? new int[0]
                    : Arrays.copyOf(mainOverlappingSlotIndices, mainOverlappingSlotIndices.length);
            mainBuildingSlotIndices = mainBuildingSlotIndices == null
                    ? new int[0]
                    : Arrays.copyOf(mainBuildingSlotIndices, mainBuildingSlotIndices.length);
            sidekickEntries = sidekickEntries == null ? List.of() : List.copyOf(sidekickEntries);
        }

        public static TouchResponseOverlapState empty() {
            return new TouchResponseOverlapState(new int[0], new int[0], false, List.of());
        }
    }

    /**
     * One per-sidekick overlap-buffer entry inside a
     * {@link TouchResponseOverlapState}. Sidekick is identified by
     * {@code Sprite#getCode} so the entry round-trips even though
     * sidekick {@code PlayableEntity} refs may be re-bound after restore.
     */
    public record SidekickOverlapEntry(
            String sidekickCode,
            int[] overlappingSlotIndices,
            int[] buildingSlotIndices,
            boolean paritySwapped
    ) {
        public SidekickOverlapEntry {
            overlappingSlotIndices = overlappingSlotIndices == null
                    ? new int[0]
                    : Arrays.copyOf(overlappingSlotIndices, overlappingSlotIndices.length);
            buildingSlotIndices = buildingSlotIndices == null
                    ? new int[0]
                    : Arrays.copyOf(buildingSlotIndices, buildingSlotIndices.length);
        }
    }
}
