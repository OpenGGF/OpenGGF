package com.openggf.level.objects;


import com.openggf.camera.Camera;
import com.openggf.game.CollisionModel;
import com.openggf.game.GameStateManager;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PlayerStandingState;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.spawn.AbstractPlacementManager;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.game.PlayableEntity;
import com.openggf.game.DamageCause;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.Tails;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.game.GroundMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

final class ObjectPlacementController extends AbstractPlacementManager<ObjectSpawn> {
    private NativeCompetitionObjectStreaming nativeCompetitionStreaming;
    private NativeCompetitionUpfrontPlacement nativeCompetitionUpfrontPlacement;
    private List<ObjectSpawn> nativePlacementSource;
    private int upfrontRespawnIndex = -1;
    private boolean nativeUpfrontActive;
    private static final Logger LOGGER = Logger.getLogger(ObjectPlacementController.class.getName());
    // ROM: ObjectsManager_GoingForward (s2.asm) uses addi.w #$280,d6 for forward load range.
    // Behind-window unload range is one chunk ($80) for forward movement.
    // At native width (320) EXTRA_AHEAD (0x140=320) + width (320) = 0x280 (640) = legacy window.
    private static final int EXTRA_AHEAD = 0x140; // 320; native -> 0x280 (640) window
    private static final int S1_COUNTER_LOAD_AHEAD = 0x280;
    private static final int UNLOAD_BEHIND = 0x80;
    private static final int CHUNK_MASK = 0xFF80;
    /** ROM: OPL_Next advances v_opl_screen by one chunk (0x80) per frame. */
    private static final int CHUNK_STEP = 0x80;

    private final java.util.function.IntSupplier viewportWidthSupplier;

    private final BitSet remembered = new BitSet();
    /** Tracks spawns that should stay in active even when remembered (e.g. broken monitors). */
    private final BitSet stayActive = new BitSet();
    /** Tracks spawns destroyed while in the window - prevents respawn until they leave the window. */
    private final BitSet destroyedInWindow = new BitSet();
    // Layout indices whose last occupant broke. The loader can still respawn
    // them. Only a successful admission should bring back the margin picture.
    private final BitSet destroyedForPresentation = new BitSet();
    private final BitSet pendingCursorLoad = new BitSet();
    /**
     * S3K Load_Sprites runs its X-cursor loop only on a Camera_X_pos_coarse
     * change (loc_1B864 {@code beq.w loc_1B91A}); level init loads the entry
     * window. Set by those passes and consumed by the loader, so an entry left
     * pending by FindFreeObj failure waits for the next coarse change exactly as
     * the parked Object_load_addr_front does (sonic3k.asm loc_1B8D2-loc_1B8F2).
     */
    private boolean cursorLoadPassPending;
    private final ArrayList<Integer> pendingCursorLoadOrder = new ArrayList<>();
    /** Reused result buffer for {@link #pendingCursorLoadSpawns()}; see its contract. */
    private final ArrayList<ObjectSpawn> drainedCursorLoadScratch = new ArrayList<>();
    private final BitSet deferredVerticalLoad = new BitSet();
    /** Non-canonical occurrence keys inserted into spawnIndexMap; avoids O(N) full-map scans on restore. */
    private final Set<ObjectSpawn> noncanonicalIndexKeys =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private static final int[] EMPTY_INT_ARRAY = new int[0];
    private static final long[] EMPTY_LONG_ARRAY = new long[0];
    /**
     * ROM parity: tracks spawns whose instance was deleted via out_of_range
     * during ExecuteObjects but whose cursor position hasn't changed.
     * In the ROM, DeleteObject zeroes the SST slot but ObjPosLoad's cursors
     * are unaware. The spawn stays "between cursors" as a dead slot. It is
     * NOT re-created until the cursor naturally retreats past it and then
     * re-advances (via the backward/forward scan cycle).
     * <p>
     * syncActiveSpawnsLoad must skip dormant spawns — only the cursor system
     * can clear dormant (when it re-processes the spawn position).
     */
    private final BitSet dormant = new BitSet();
    private int cursorIndex = 0;
    private int lastCameraX = Integer.MIN_VALUE;
    private int lastCameraChunk = Integer.MIN_VALUE;

    private boolean counterBasedRespawn;
    private boolean execThenLoadPlacement;
    /** Sonic CD frame order: the spawner runs before the object pass, not after it. */
    private boolean spawnerBeforeObjectPass;
    /** A reset positioned the first window without creating it; the next frame-start pass creates it first. */
    private boolean firstWindowPending;
    /** See {@link #spawnUntrackedEntriesWhileLive()}. */
    private boolean untrackedEntriesSpawnWhileLive;
    /** See {@link #unmarkEntryOnFailedSpawn()}. */
    private boolean failedSpawnUnmarksEntry;
    private SpawnCallback frameStartCreate;
    private Runnable frameStartLoad;
    private boolean twoAxisCursorPlacement;
    /**
     * ROM parity: per-game windowing strategy. When it
     * {@link ObjectWindowingStrategy#overridesLoadWindow() overrides the load
     * window}, the non-counter load/trim scan sources its load and trim
     * boundaries from the strategy (the final
     * {@code ObjectsManager_GoingForward}/{@code GoingBackward} cursor edges,
     * s2.asm:33095) instead of the symmetric widescreen-capped window. S2 only;
     * S1 (counter path) and S3K (two-axis) use {@link ObjectWindowingStrategy#LEGACY}
     * and keep their existing window source.
     */
    private ObjectWindowingStrategy windowingStrategy = ObjectWindowingStrategy.LEGACY;
    /**
     * ROM parity: when true, destroyedInWindow stays latched permanently
     * after a spawn is destroyed by the player (ROM's bit 7 of
     * Object_respawn_table; see sonic3k.asm loc_1BA40 / loc_1BA64
     * `bset #7,(a3)` which is set on every spawn and cleared only by
     * Sprite_OnScreen_Test family on the live instance going off-screen
     * -- so a player kill, which routes through Obj_Explosion +
     * Delete_Current_Sprite, leaves bit 7 set forever).
     * <p>
     * S3K: true. Every layout entry has its own respawn-table slot and
     * the cursor's spawn helpers always set bit 7, so destroyed badniks
     * never come back until level init wipes the table at loc_1B784.
     * <p>
     * S1 / S2: false. ROM's ObjPosLoad / ObjectsManager_Main only set
     * the bit-7 latch for spawns that explicitly opt in via the
     * "respawn-tracked" flag (S1 obj-id-byte bit 7;
     * S2 yWord bit 15 -- {@code tst.b 2(a0); bpl.s +} in
     * docs/s2disasm/s2.asm:33402); non-tracked spawns always re-spawn on
     * cursor entry. The engine models that opt-in via {@code remembered}.
     */
    private boolean permanentDestroyLatch;
    private java.util.function.IntSupplier usedSlotCounter;
    private int maxDynamicSlots = 96;

    /**
     * ROM parity: tracks scroll direction from last Placement.update().
     * The backward cursor walks the source list in reverse. Preserve the cursor's
     * direction when materializing a batch through syncActiveSpawnsLoad.
     */
    private boolean lastScrollBackward;
    private Comparator<ObjectSpawn> forwardLoadOrder = Comparator
            .comparingInt(ObjectSpawn::x)
            .thenComparingInt(this::getSpawnIndex);
    private Comparator<ObjectSpawn> backwardLoadOrder = Comparator
            .comparingInt(ObjectSpawn::x)
            .reversed()
            .thenComparing(Comparator.comparingInt(this::getSpawnIndex).reversed());

    /**
     * Callback for inline instance creation during cursor advancement.
     * ROM parity: ObjPosLoad creates objects immediately via FindFreeObj
     * during cursor scans. This callback eliminates the 1-frame pipeline
     * delay between cursor advancement and instance creation.
     */
    @FunctionalInterface
    interface SpawnCallback {
        /**
         * @param spawn the spawn to create
         * @param counterValue the counter assigned (-1 for non-tracked)
         * @return true if created successfully (false = FindFreeObj failure → stop scan)
         */
        boolean tryCreate(ObjectSpawn spawn, int counterValue);
    }

    /** Set during updateAndLoad to enable inline creation. Null = deferred mode. */
    private SpawnCallback inlineCallback;

    // ================================================================
    // S1 counter-based respawn state (ROM: v_objstate system)
    // ================================================================
    // ROM: v_opl_data+4 cursor; engine equivalent is leftCursorIndex.
    private int leftCursorIndex;
    // S1: v_objstate[0/1], byte counters starting at 1 after OPL_Main init.
    // Two-axis placement: independent Object_respawn_index_front/back offsets,
    // not byte counters and not necessarily equal to the layout cursor indices.
    // Other counter consumers are guarded by counterBasedRespawn.
    private int fwdCounter;
    private int bwdCounter;
    // ROM: v_objstate[2..255] — per-counter-slot state.
    // Bit 7: set = object loaded or permanently destroyed.
    private int[] objState = new int[256];
    // Maps active spawn (identity) → counter value assigned during load.
    // Used to clear objState bit when the object is normally unloaded.
    private final IdentityHashMap<ObjectSpawn, Integer> spawnToCounter = new IdentityHashMap<>();
    // Derived identity interning, not gameplay state. A replayed native
    // source/ORT/SST occurrence reuses its immutable key while a live object or
    // snapshot retains it. Weak values do not retain retired occurrence keys.
    private record OccurrenceKey(int sourceIndex, int respawnIndex, int slotIndex) { }
    private final Map<OccurrenceKey, java.lang.ref.WeakReference<ObjectSpawn>> occurrenceKeys = new HashMap<>();

    private StageplayActivationPolicy stageplayActivation;
    void setStageplayActivation(StageplayActivationPolicy policy) { stageplayActivation = policy; }

    /** Supplemental cursor entry uses the same ROM d2 and bset-before-create semantics.
     * OPL_Main (_inc/ObjPosLoad.asm:20-35), OPL_MovedRight (_inc/ObjPosLoad.asm:185-203),
     * and OPL_MovedLeft (_inc/ObjPosLoad.asm:123-151).
     * Both held cursor anchors must predict the same byte. FixBugs=0 failed-forward
     * allocation can drift the forward counter; that state is rejected, never repaired.
     */
    boolean admitStageplayPlacement(ObjectSpawn spawn, boolean entered) {
        int index = getSpawnIndex(spawn);
        if (index < 0 || destroyedInWindow.get(index)
                || (remembered.get(index) && !stayActive.get(index))) return false;
        if (dormant.get(index)) {
            if (!entered) return false;
            dormant.clear(index);
        }
        if (!counterBasedRespawn || !spawn.respawnTracked()) return true;
        int counter = projectedCounter(cursorIndex, fwdCounter, index);
        if (counter != projectedCounter(leftCursorIndex, bwdCounter, index))
            throw StageplayActivationPolicy.counterConflict(index, "native cursor anchors disagree (FixBugs=0 counter drift)");
        stageplayActivation.checkCounter(index, counter);
        Integer assigned = spawnToCounter.get(spawn);
        if (assigned != null && assigned != counter)
            throw StageplayActivationPolicy.counterConflict(index, "existing native respawn identity disagrees");
        for (var entry : spawnToCounter.entrySet())
            if (entry.getKey() != spawn && entry.getValue() == counter)
                throw StageplayActivationPolicy.counterConflict(index, "respawn byte belongs to another native placement");
        if (assigned == null && objState[counter] != 0 && !stageplayActivation.ownsCounter(index, counter))
            throw StageplayActivationPolicy.counterConflict(index, "nonzero native respawn byte has no matching owner");
        stageplayActivation.reserveCounter(index, counter);
        // OPL_SpawnObj (_inc/ObjPosLoad.asm:257-270): shipped FixBugs=0
        // TESTS AND SETS before FindFreeObj. Never clear the native loaded/kill bit.
        boolean wasSet = (objState[counter] & 0x80) != 0;
        objState[counter] |= 0x80;
        boolean deliberatelyUnconstructed = stageplayActivation.consumeSkippedFactory(index);
        if (wasSet && !deliberatelyUnconstructed) return false;
        spawnToCounter.put(spawn, counter);
        active.add(spawn);
        return true;
    }

    private int projectedCounter(int anchorIndex, int anchorCounter, int targetIndex) {
        int value = anchorCounter;
        for (int i = Math.min(anchorIndex, targetIndex); i < Math.max(anchorIndex, targetIndex); i++)
            if (spawns.get(i).respawnTracked()) value += targetIndex >= anchorIndex ? 1 : -1;
        return value & 0xFF;
    }


    ObjectPlacementController(List<ObjectSpawn> spawns, java.util.function.IntSupplier widthSupplier) {
        super(spawns, EXTRA_AHEAD, UNLOAD_BEHIND, widthSupplier);
        this.viewportWidthSupplier = widthSupplier;
        this.nativePlacementSource = List.copyOf(spawns);
    }

    /**
     * Adjusts tracking state after a camera wrap-back so that the next
     * {@link #update(int)} call advances from the wrapped coarse position.
     *
     * @param wrapDelta positive distance the camera X was decreased
     */
    void adjustForWrap(int wrapDelta) {
        if (lastCameraX != Integer.MIN_VALUE) {
            lastCameraX -= wrapDelta;
            lastCameraChunk = toCoarseChunk(lastCameraX);
        }
    }

    /**
     * S3K {@code Seek_Object_Manager} (sonic3k.asm:38026-38103): after a direct camera X write, moves
     * the two load cursors to the window around {@code (Camera_X_pos + $400) & $FF80} without loading
     * or unloading anything, and makes that the stored coarse camera. The next {@link #update(int)} then
     * sees the real camera behind (or ahead of) the stored one and runs the ordinary backward (or
     * forward) load step, exactly as {@code Load_Sprites} does on the following frame. Live objects keep
     * their active entries, as the ROM keeps their respawn bits.
     */
    void seekCursors(int cameraX) {
        if (spawns.isEmpty() || counterBasedRespawn) {
            return;
        }
        int d6 = (cameraX + 0x400) & CHUNK_MASK & 0xFFFF;
        int stored = lastCameraX == Integer.MIN_VALUE ? Integer.MIN_VALUE : toCoarseChunk(lastCameraX);
        if (d6 == stored) {
            return;
        }
        if (stored != Integer.MIN_VALUE && d6 < stored) {
            // loc_1BBD0: back cursor retreats while the previous entry lies right of d6 - $80.
            int backEdge = d6 - 0x80;
            if (backEdge >= 0) {
                while (leftCursorIndex > 0 && spawns.get(leftCursorIndex - 1).x() > backEdge) {
                    leftCursorIndex--;
                    if (twoAxisCursorPlacement) bwdCounter--;
                }
            }
            // Front cursor retreats while the previous entry is at or right of d6 - $80 + $300.
            int frontEdge = d6 - 0x80 + 0x300;
            while (cursorIndex > 0 && spawns.get(cursorIndex - 1).x() >= frontEdge) {
                cursorIndex--;
                if (twoAxisCursorPlacement) fwdCounter--;
            }
        } else {
            // loc_1BC1C: front cursor advances over entries left of d6 + $280, back over d6 - $80.
            int frontEdge = d6 + 0x280;
            while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() < frontEdge) {
                cursorIndex++;
                if (twoAxisCursorPlacement) fwdCounter++;
            }
            int backEdge = frontEdge - 0x300;
            if (backEdge >= 0) {
                while (leftCursorIndex < spawns.size() && spawns.get(leftCursorIndex).x() < backEdge) {
                    leftCursorIndex++;
                    if (twoAxisCursorPlacement) bwdCounter++;
                }
            }
        }
        if (!twoAxisCursorPlacement && leftCursorIndex > cursorIndex) {
            leftCursorIndex = cursorIndex;
        }
        lastCameraX = d6;
        lastCameraChunk = d6;
    }

    void enableCounterBasedRespawn() {
        this.counterBasedRespawn = true;
        this.execThenLoadPlacement = true;
    }

    void enableExecThenLoadPlacement() {
        this.execThenLoadPlacement = true;
    }

    /**
     * Binds the owning manager's creation and load passes used by the frame-start
     * spawner. The manager binds them once at construction; they run only while
     * {@link #enableSpawnerBeforeObjectPass()} is in effect.
     */
    void bindFrameStartSpawner(SpawnCallback create, Runnable load) {
        this.frameStartCreate = create;
        this.frameStartLoad = load;
    }

    /**
     * Counter-based placement whose spawner runs before the object pass, as Sonic CD's
     * {@code SpawnObjects; RunObjects} (Level/Main.asm:402-403) with the camera the previous
     * frame left. Its scan uses that camera's coarse X while preserving both layout cursors
     * (SpawnObjects_Main, Level/Object Spawner.asm:109-120).
     *
     * <p>The level's first window loads in that same pass: {@code objSpawnRoutine} 0 runs
     * {@code SpawnObjects_Init} and falls into the forward walk inside the first main-loop
     * iteration's {@code SpawnObjects} (Object Spawner.asm:26-107; Level/Main.asm:400-403), after
     * level initialization has filled its fixed slots, including Tidal Tempest's water surface
     * written straight into the first dynamic slot ({@code move.b #4,object_spawn_pool+obj.id},
     * r4/main.asm:249). A reset therefore positions the cursors without creating the window;
     * {@link #runSpawnerBeforeObjectPass(int)} creates it into the slots those writes left free.
     */
    void enableSpawnerBeforeObjectPass() {
        this.spawnerBeforeObjectPass = true;
    }

    /**
     * Native cursors stop at the first record beyond the edge, even when a later
     * record has a lower X. See OPL_MovedRight (_inc/ObjPosLoad.asm:185-201),
     * ObjectsManager_GoingForward (s2.asm:33101-33117) and
     * loc_1B8D2 (sonic3k.asm:37685-37704). Call before the next window reset.
     */
    void setStoredLayoutOrder(boolean storedOrder) {
        if (storedOrder == usesStoredOrder()) {
            return;
        }
        setStoredOrder(storedOrder);
        replaceSpawns(nativePlacementSource);
        forwardLoadOrder = storedOrder
                ? Comparator.comparingInt(this::getSpawnIndex)
                : Comparator.comparingInt(ObjectSpawn::x).thenComparingInt(this::getSpawnIndex);
        backwardLoadOrder = forwardLoadOrder.reversed();
    }

    /**
     * An entry without a saved-flags bit is spawned every time a cursor walks over it, whether or not an earlier
     * object from it is still live: Sonic CD {@code SpawnObject} skips an entry only through its saved-flags
     * {@code bset #7} (Object Spawner.asm:267-279); otherwise {@code .Spawn} (:281-282) takes the first free slot
     * through {@code FindObjSlot} (:329-340), with no test of the slots already in use. An object that never despawns (or is still in range when its entry
     * leaves the window and comes back) is copied again. Without this rule an entry has at most one live object.
     */
    void spawnUntrackedEntriesWhileLive() {
        this.untrackedEntriesSpawnWhileLive = true;
    }

    /**
     * A saved-flags entry whose spawn finds no free slot has its loaded bit cleared again before the scan stops
     * (Sonic CD {@code .SpawnFailed}, {@code bclr #7,2(a2,d3.w)}, Object Spawner.asm:144-151, 198-201; see
     * {@link com.openggf.game.internal.FailedSpawnUnmarksEntry}). Without the rule the bit stays set, as in Sonic 1.
     */
    void unmarkEntryOnFailedSpawn() {
        this.failedSpawnUnmarksEntry = true;
    }

    /**
     * The key of a further live copy of {@code source}, whose earlier object is still registered, under
     * {@link #spawnUntrackedEntriesWhileLive()}; {@code null} (no new object) for a tracked entry or without the
     * rule. The copy is a new identity bound to the source's layout index, so each copy keeps its own registration.
     */
    ObjectSpawn untrackedLiveCopy(ObjectSpawn source) {
        if (!counterBasedRespawn && (!loadsStoredEntriesInline() || source.ownerModId() != null
                || source.layoutIndex() < 0)) return null;
        int index = untrackedEntriesSpawnWhileLive && !source.respawnTracked() ? getSpawnIndex(source) : -1;
        if (index < 0) return null;
        ObjectSpawn copy = identityCopy(source);
        spawnIndexMap.put(copy, index);
        noncanonicalIndexKeys.add(copy);
        return copy;
    }

    private static ObjectSpawn identityCopy(ObjectSpawn source) {
        return new ObjectSpawn(source.x(), source.y(), source.objectId(), source.subtype(),
                source.renderFlags(), source.respawnTracked(), source.rawYWord(), source.layoutIndex(),
                source.ownerModId(), source.objectKey(), source.authoredProperties());
    }

    /**
     * The order a batch of newly admitted spawns is created in, so FindFreeObj hands out
     * ascending slots in the spawner's walk order: forward scans walk the layout forwards
     * ({@code a0 += 6}), backward scans backwards ({@code a0 -= 6}). By X, then by layout
     * index for sorted layouts. Stored layouts use their source indices.
     */
    Comparator<ObjectSpawn> newSpawnLoadOrder() {
        return lastScrollBackward ? backwardLoadOrder : forwardLoadOrder;
    }

    boolean spawnerBeforeObjectPass() {
        return spawnerBeforeObjectPass;
    }

    /**
     * Runs the frame-start spawner pass. A game whose reserved slots run in its own fixed pass
     * calls this first, because the spawner precedes every slot (Level/Main.asm:402-403); the
     * ordinary object pass then finds the cursors already at this camera and adds nothing.
     * A no-op unless {@link #enableSpawnerBeforeObjectPass()} is in effect.
     */
    void runSpawnerBeforeObjectPass(int cameraX) {
        if (!spawnerBeforeObjectPass) return;
        if (firstWindowPending) {
            // The reset's window is the front of the same layout walk: create it before the cursor
            // continues to this pass's camera, so one walk hands out slots in stored order.
            firstWindowPending = false;
            frameStartLoad.run();
        }
        extendForPostCamera(cameraX, frameStartCreate);
        frameStartLoad.run();
    }

    void setTwoAxisCursorPlacement(boolean twoAxisCursorPlacement) {
        this.twoAxisCursorPlacement = twoAxisCursorPlacement;
        ensureTwoAxisRespawnCapacity();
    }

    private void ensureTwoAxisRespawnCapacity() {
        if (twoAxisCursorPlacement && objState.length < spawns.size()) {
            objState = Arrays.copyOf(objState, spawns.size());
        }
    }

    void setWindowingStrategy(ObjectWindowingStrategy strategy) {
        this.windowingStrategy = strategy != null ? strategy : ObjectWindowingStrategy.LEGACY;
    }

    boolean reallocateToFirstFreeDynamicSlot(AbstractObjectInstance object,
            SlotAllocator slotAllocator, ObjectSlotLayout slotLayout,
            ObjectInstance[] execOrder, boolean updating,
            BitSet slotsFreedDuringObjectPass, java.util.function.IntSupplier plainAllocator) {
        if (object == null || !slotAllocator.isAllocatableSlot(object.getSlotIndex())) {
            return false;
        }
        int oldSlot = object.getSlotIndex();
        if (updating) {
            slotsFreedDuringObjectPass.set(oldSlot);
        }
        slotAllocator.release(oldSlot);
        int newSlot = plainAllocator.getAsInt();
        if (newSlot < 0) {
            slotAllocator.reserve(oldSlot);
            return false;
        }
        object.setSlotIndex(newSlot);
        // The native helper's historical offset is retained for native slots.
        int oldExecIndex = slotAllocator.isOverflowSlot(oldSlot) ? oldSlot
                : slotLayout.toExecIndex(oldSlot);
        if (oldExecIndex >= 0 && oldExecIndex < execOrder.length
                && execOrder[oldExecIndex] == object) {
            execOrder[oldExecIndex] = null;
        }
        return true;
    }

    boolean transferPlacementOwnership(ObjectInstance from, ObjectInstance to,
            Map<ObjectSpawn, ObjectInstance> activeObjects,
            Map<ObjectInstance, ObjectSpawn> instanceToSpawn,
            List<ObjectInstance> dynamicObjects) {
        ObjectSpawn placementSpawn = instanceToSpawn.get(from);
        if (placementSpawn == null || to == null || !dynamicObjects.contains(to)
                || activeObjects.get(placementSpawn) != from) return false;
        activeObjects.put(placementSpawn, to);
        instanceToSpawn.remove(from);
        instanceToSpawn.put(to, placementSpawn);
        dynamicObjects.remove(to);
        dynamicObjects.add(from);
        return true;
    }

    boolean releaseSpawnForRespawn(ObjectInstance transformedInstance, ObjectSpawn spawn,
            Map<ObjectSpawn, ObjectInstance> activeObjects,
            Map<ObjectInstance, ObjectSpawn> instanceToSpawn,
            List<ObjectInstance> dynamicObjects) {
        if (transformedInstance == null || spawn == null
                || activeObjects.get(spawn) != transformedInstance) {
            return false;
        }
        activeObjects.remove(spawn);
        instanceToSpawn.remove(transformedInstance);
        dynamicObjects.add(transformedInstance);
        removeFromActiveForUnload(spawn);
        if (twoAxisCursorPlacement) {
            // Camera_Y re-scans entries between the live X cursors after the
            // transformed instance clears its placement bit.
            markDeferredVerticalLoad(spawn);
        }
        return true;
    }

    boolean dispatchDestroyRemoveFromActive(ObjectInstance instance, ObjectSpawn spawn,
            boolean rememberRespawnTrackedSpawn) {
        if (instance.isDestroyedRespawnable()) {
            boolean retainForTwoAxisYPass = twoAxisCursorPlacement
                    && isBetweenLoadCursors(spawn);
            removeFromActiveForUnload(spawn);
            if (retainForTwoAxisYPass) {
                // ROM loc_1B982 reconsiders every clear respawn-table entry
                // inside the live X window on the next Y-coarse crossing.
                markDeferredVerticalLoad(spawn);
            }
            return false;
        }
        if (rememberRespawnTrackedSpawn && spawn != null && spawn.respawnTracked()) {
            markRemembered(spawn);
        }
        // A formation's root may disappear while other members remain.
        // Each part owns its visibility (for example, uncollected rings).
        if (!(instance instanceof DormantObjectFormation)) recordDestruction(spawn);
        removeFromActive(spawn);
        return true;
    }

    boolean isSpawnVerticallyEligibleForTwoAxisYPass(ObjectSpawn spawn,
            int previousYCoarse, int currentYCoarse, Camera camera) {
        if (spawn == null || currentYCoarse == previousYCoarse) {
            return false;
        }
        boolean wrapping = camera != null && (short) camera.getMinY() < 0;
        int wrapValue = camera != null && camera.isVerticalWrapEnabled()
                ? camera.getVerticalWrapRange() - 1
                : 0xFFFF;
        int bandTop = twoAxisYPassStripTop(previousYCoarse, currentYCoarse, wrapping, wrapValue);
        if (bandTop < 0) {
            return false;
        }
        // loc_1B9A4 masks the layout Y word with $FFF, then rejects y < d3 and
        // y > d3+$80 (sonic3k.asm:37784-37791).
        int spawnY = spawn.rawYWord() & 0x0FFF;
        return spawnY >= bandTop && spawnY <= bandTop + 0x80;
    }

    /**
     * Camera_Y strip start d3 in loc_1B91A (sonic3k.asm:37720-37766), or -1 when
     * the pass loads nothing. The coarse words compare signed ({@code bge}), so a
     * wrapped camera moving from $FF00 to $0680 counts as moving down.
     */
    static int twoAxisYPassStripTop(int previousYCoarse, int currentYCoarse,
            boolean wrapping, int wrapValue) {
        int d6 = currentYCoarse & 0xFFFF;
        int old = previousYCoarse & 0xFFFF;
        boolean down = (short) d6 >= (short) old;
        if (down) {
            if (!wrapping) {
                // loc_1B978
                int d3 = (d6 + 0x180) & 0xFFFF;
                return d3 > wrapValue ? -1 : d3;
            }
            if (old != 0 || d6 == 0x80) {
                return stripBelowWrapped(d6, wrapValue);
            }
            return stripAboveWrapped(d6, wrapValue);
        }
        if (!wrapping) {
            // loc_1B94C
            int d3 = (short) (d6 - 0x80);
            return d3 < 0 ? -1 : d3;
        }
        if (d6 != 0 || old == 0x80) {
            return stripAboveWrapped(d6, wrapValue);
        }
        return stripBelowWrapped(d6, wrapValue);
    }

    private static int stripAboveWrapped(int d6, int wrapValue) {
        // loc_1B940
        int d3 = (d6 - 0x80) & 0xFFFF;
        return (short) d3 >= 0 ? d3 : d3 & wrapValue;
    }

    private static int stripBelowWrapped(int d6, int wrapValue) {
        // loc_1B968
        int d3 = (d6 + 0x180) & 0xFFFF;
        return d3 < wrapValue ? d3 : d3 & wrapValue;
    }

    static boolean isNonCounterSpawnVerticallyEligible(ObjectSpawn spawn,
            int cameraY, int cameraMinY, int verticalWrapRange) {
        if ((spawn.rawYWord() & 0x8000) != 0) {
            return true;
        }
        int spawnY = spawn.rawYWord() & 0x0FFF;
        if ((short) cameraMinY < 0) {
            // loc_1B7F2 works in 16-bit words: a wrapped camera at $FF09 gives d3=$FE80,
            // whose sign selects the split loc_1BA40 band after masking with Screen_Y_wrap_value.
            int wrapRange = verticalWrapRange > 0 ? verticalWrapRange : 0x1000;
            int wrapMask = wrapRange - 1;
            int coarse = cameraY & 0xFF80;
            int top = (coarse - 0x80) & 0xFFFF;
            int bottom = (coarse + 0x200) & 0xFFFF;
            if ((short) top < 0) {
                return spawnY >= (top & wrapMask) || spawnY <= bottom;
            }
            if (bottom > wrapRange) {
                return spawnY >= top || spawnY <= (bottom & wrapMask);
            }
            return spawnY >= top && spawnY <= bottom;
        }
        // loc_1B84A clamps a negative d3 to zero when the level does not wrap.
        int windowTop = Math.max(0, (cameraY & 0xFF80) - 0x80);
        int windowBottom = (cameraY & 0xFF80) + 0x200;
        return spawnY >= windowTop && spawnY <= windowBottom;
    }

    /**
     * ROM-exact native S2 load/trim boundaries with viewport-derived widescreen extension.
     * <p>
     * For S2 the non-counter scan consumes the windowing strategy's final
     * cursor edges directly:
     * <ul>
     *   <li>forward load / right trim edge = {@code loadCoarse + $280} at native width,
     *       widened only to {@code viewportWidth + $80} when that is larger
     *       ({@code ObjectsManager_GoingForward} right cursor, s2.asm:33101-33117;
     *       {@code GoingBackward} right trim, s2.asm:33076)</li>
     *   <li>backward load / left trim edge = {@code loadCoarse - $80}
     *       ({@code GoingBackward} left cursor, s2.asm:33045;
     *       {@code GoingForward} left trim, s2.asm:33117)</li>
     * </ul>
     * Both directions are handled by the existing {@code spawnForward} /
     * {@code spawnBackwardNonCounter} / {@code trimLeftNonCounter} /
     * {@code trimRightNonCounter} strict-{@code <} comparisons, which mirror the
     * ROM {@code bls}/{@code bge}/{@code bgt} branches (exclusive load edge:
     * a spawn loads iff {@code spawn.x < forwardLoadEdge}).
     */
    @Override
    protected int getWindowEnd(int cameraX) {
        if (windowingStrategy.overridesLoadWindow()) {
            if (windowingStrategy instanceof ViewportAwareObjectWindowingStrategy viewportAware) {
                return viewportAware.loadWindowForwardEdge(cameraX, viewportWidth());
            }
            return windowingStrategy.loadWindowForwardEdge(cameraX);
        }
        return super.getWindowEnd(cameraX);
    }

    /**
     * Use the fitted arena's horizontal offset for positioned encounters. Feed it to
     * both the fixed counter cursor and its lifetime checks. Using the wider picture's
     * left edge can exclude the far platform permanently. Keep the original window size.
     */
    int counterOrigin(int visibleLeft, com.openggf.camera.Camera camera, ObjectServices services) {
        if (!counterBasedRespawn || services == null || camera == null || camera.getWidth() <= 320
                || !com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(services.levelManager())) {
            return visibleLeft;
        }
        return visibleLeft + com.openggf.camera.NativeViewportFraming.ratchetX(camera) - camera.getX();
    }

    @Override
    protected int getLoadAhead() {
        if (counterBasedRespawn) {
            // S1 ObjPosLoad uses a fixed native right edge:
            // d6 = (v_opl_screen & $FF80) + $280
            // (docs/s1disasm/s1disasm/_inc/ObjPosLoad.asm, OPL_MovedRight).
            return S1_COUNTER_LOAD_AHEAD;
        }
        // S3K remains byte-exact at the native 320px width, where the shared
        // calculation is also $280. Wider renderers extend the X cursor only to
        // viewport width + one $80 chunk, preventing already-visible objects
        // from being absent while keeping the fixed SST live set tightly capped.
        return super.getLoadAhead();
    }

    @Override
    protected int getWindowStart(int cameraX) {
        if (windowingStrategy.overridesLoadWindow()) {
            int edge = windowingStrategy instanceof ViewportAwareObjectWindowingStrategy viewportAware
                    ? viewportAware.loadWindowLeftTrimEdge(cameraX, viewportWidth())
                    : windowingStrategy.loadWindowLeftTrimEdge(cameraX);
            return Math.max(0, edge);
        }
        return super.getWindowStart(cameraX);
    }

    /** The backward load edge before the level-boundary clamp of {@link #getWindowStart(int)}. */
    private int rawLeftLoadEdge(int cameraX) {
        if (windowingStrategy.overridesLoadWindow()) {
            return windowingStrategy instanceof ViewportAwareObjectWindowingStrategy viewportAware
                    ? viewportAware.loadWindowLeftTrimEdge(cameraX, viewportWidth())
                    : windowingStrategy.loadWindowLeftTrimEdge(cameraX);
        }
        return (cameraX & 0xFF80) - getUnloadBehind();
    }

    private int viewportWidth() {
        return Math.max(320, viewportWidthSupplier.getAsInt());
    }

    /** See {@link #permanentDestroyLatch}. Enable for S3K only. */
    void enablePermanentDestroyLatch() {
        this.permanentDestroyLatch = true;
    }

    void enforceSlotLimit(java.util.function.IntSupplier counter) {
        this.usedSlotCounter = counter;
    }

    com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.PlacementSnapshot captureRewindState(
            int twoAxisCameraYCoarse, int s2LatchedCameraX) {
        int[] activeIndices = collectActiveSpawnIndices();

        List<com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SpawnCounterEntry> counters;
        if (spawnToCounter.isEmpty() || (twoAxisCursorPlacement && !nativeUpfrontActive)) {
            counters = List.of();
        } else {
            counters = new ArrayList<>(spawnToCounter.size());
            for (Map.Entry<ObjectSpawn, Integer> entry : spawnToCounter.entrySet()) {
                int index = getSpawnIndex(entry.getKey());
                if (index >= 0) {
                    counters.add(new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SpawnCounterEntry(
                            index, entry.getValue()));
                }
            }
            if (counters.size() > 1) {
                counters.sort(Comparator.comparingInt(
                        com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SpawnCounterEntry::spawnIndex));
            }
        }

        int[] pendingOrder;
        if (pendingCursorLoadOrder.isEmpty()) {
            pendingOrder = EMPTY_INT_ARRAY;
        } else {
            pendingOrder = new int[pendingCursorLoadOrder.size()];
            for (int i = 0; i < pendingOrder.length; i++) {
                pendingOrder[i] = pendingCursorLoadOrder.get(i);
            }
        }

        return new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.PlacementSnapshot(
                activeIndices,
                remembered.isEmpty() ? EMPTY_LONG_ARRAY : remembered.toLongArray(),
                stayActive.isEmpty() ? EMPTY_LONG_ARRAY : stayActive.toLongArray(),
                destroyedInWindow.isEmpty() ? EMPTY_LONG_ARRAY : destroyedInWindow.toLongArray(),
                dormant.isEmpty() ? EMPTY_LONG_ARRAY : dormant.toLongArray(),
                destroyedForPresentation.isEmpty() ? EMPTY_LONG_ARRAY : destroyedForPresentation.toLongArray(),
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
                compactObjState(),
                counters,
                pendingCursorLoad.isEmpty() ? EMPTY_LONG_ARRAY : pendingCursorLoad.toLongArray(),
                pendingOrder,
                deferredVerticalLoad.isEmpty() ? EMPTY_LONG_ARRAY : deferredVerticalLoad.toLongArray(),
                twoAxisCameraYCoarse,
                s2LatchedCameraX);
    }

    private int[] collectActiveSpawnIndices() {
        if (active.isEmpty()) {
            return EMPTY_INT_ARRAY;
        }
        int[] buf = new int[active.size()];
        int count = 0;
        for (ObjectSpawn spawn : active) {
            int index = getSpawnIndex(spawn);
            if (index >= 0) {
                buf[count++] = index;
            }
        }
        return count == buf.length ? buf : Arrays.copyOf(buf, count);
    }

    private static void restoreBitSet(BitSet target, long[] bits) {
        target.clear();
        if (bits.length != 0) {
            target.or(BitSet.valueOf(bits));
        }
    }

    /**
     * Captures just the persistent respawn-remember state (the engine's
     * {@code Object_respawn_table} model: {@link #remembered} and
     * {@link #stayActive}), excluding the windowing state (active set, cursors,
     * counters) that a reload rebuilds. Used to carry the respawn table across a
     * bonus-stage or special-stage round-trip reload; see
     * {@link PersistentRespawnState}.
     */
    PersistentRespawnState capturePersistentRespawn() {
        // The kept ROM table includes object-owned low bits, not just its load latch.
        byte[] lowerBits = new byte[twoAxisCursorPlacement ? spawns.size() : 0];
        for (int i = 0; i < lowerBits.length; i++) lowerBits[i] = (byte) (objState[i] & 0x7F);
        return new PersistentRespawnState(remembered.toLongArray(), stayActive.toLongArray(),
                destroyedInWindow.toLongArray(), new long[0], lowerBits);
    }

    /**
     * Re-establishes the respawn-remember state captured by
     * {@link #capturePersistentRespawn()} into this (freshly loaded) controller,
     * so a spawn remembered before a stage round-trip is not respawned intact on
     * return. OR-merges the bits, preserving anything the fresh load already
     * marked. Spawn indices are stable because the return reloads the same
     * zone/act, so the layout (and therefore the index of each spawn) is identical.
     */
    void restorePersistentRespawn(PersistentRespawnState state) {
        if (state == null) {
            return;
        }
        remembered.or(BitSet.valueOf(state.rememberedBits()));
        stayActive.or(BitSet.valueOf(state.stayActiveBits()));
        // S3K's permanent-destroy latch lives in destroyedInWindow, not in
        // `remembered`: the ROM keeps the whole Object_respawn_table across a
        // giant-ring special-stage round trip (Respawn_table_keep = 1,
        // docs/skdisasm/sonic3k.asm:128463-128466, which makes the reload skip
        // the table wipe at :37469-37478), so a bit 7 left set by
        // Delete_Current_Sprite must survive the return.
        destroyedInWindow.or(BitSet.valueOf(state.destroyedInWindowBits()));
        if (twoAxisCursorPlacement) {
            byte[] lowerBits = state.objectStateBits();
            for (int i = 0; i < Math.min(lowerBits.length, spawns.size()); i++) {
                objState[i] |= lowerBits[i] & 0x7F;
            }
        }
    }

    int restoreRewindState(
            com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.PlacementSnapshot snapshot) {
        // Load_Sprites keeps no pass flag: loc_1B864 compares Camera_X_pos & $FF80
        // with Camera_X_pos_coarse on every call (sonic3k.asm:37634-37640). In the
        // load-then-exec order the latch therefore spans a frame boundary only
        // between a placement reset and the first loader call: the native
        // Object_load_routine 0 state, whose init writes Camera_X_pos_coarse = -1
        // (loc_1B7D8, sonic3k.asm:37582-37585) so the same call's X loop runs.
        // ObjectManager's captured Camera_Y_pos_coarse keeps its reset sentinel
        // until that first loader pass, so it restores exactly that state. Forcing
        // false here lost the initial window of zones whose ScreenInit defers the
        // first Load_Sprites (FBZ) when rewind replayed from the load boundary.
        cursorLoadPassPending = snapshot.twoAxisCameraYCoarse() == Integer.MIN_VALUE;
        discardOccurrenceIndices();
        active.clear();
        for (int index : snapshot.activeSpawnIndices()) {
            if (index >= 0 && index < spawns.size()) {
                active.add(spawns.get(index));
            }
        }

        restoreBitSet(remembered, snapshot.rememberedBits());
        restoreBitSet(stayActive, snapshot.stayActiveBits());
        restoreBitSet(destroyedInWindow, snapshot.destroyedInWindowBits());
        restoreBitSet(dormant, snapshot.dormantBits());
        restoreBitSet(destroyedForPresentation, snapshot.destroyedForPresentationBits());
        restoreBitSet(pendingCursorLoad, snapshot.pendingCursorLoadBits());
        pendingCursorLoadOrder.clear();
        for (int index : snapshot.pendingCursorLoadOrder()) {
            if (index >= 0 && index < spawns.size() && pendingCursorLoad.get(index)) {
                pendingCursorLoadOrder.add(index);
            }
        }
        restoreBitSet(deferredVerticalLoad, snapshot.deferredVerticalLoadBits());
        int restoredTwoAxisCameraYCoarse = snapshot.twoAxisCameraYCoarse();

        cursorIndex = snapshot.cursorIndex();
        lastCameraX = snapshot.lastCameraX();
        lastCameraChunk = snapshot.lastCameraChunk();
        counterBasedRespawn = snapshot.counterBasedRespawn();
        execThenLoadPlacement = snapshot.execThenLoadPlacement();
        permanentDestroyLatch = snapshot.permanentDestroyLatch();
        maxDynamicSlots = snapshot.maxDynamicSlots();
        lastScrollBackward = snapshot.lastScrollBackward();
        leftCursorIndex = snapshot.leftCursorIndex();
        fwdCounter = snapshot.fwdCounter();
        bwdCounter = snapshot.bwdCounter();
        Arrays.fill(objState, 0);
        byte[] snapObjState = snapshot.objState();
        int copyLen = Math.min(snapObjState.length, objState.length);
        for (int i = 0; i < copyLen; i++) {
            objState[i] = snapObjState[i] & 0xFF;
        }

        spawnToCounter.clear();
        for (com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SpawnCounterEntry entry
                : snapshot.spawnCounters()) {
            int index = entry.spawnIndex();
            if (index >= 0 && index < spawns.size()) {
                spawnToCounter.put(spawns.get(index), (nativeUpfrontActive || twoAxisCursorPlacement)
                        ? entry.counter() : entry.counter() & 0xFF);
            }
        }
        return restoredTwoAxisCameraYCoarse;
    }

    private byte[] compactObjState() {
        byte[] compact = new byte[objState.length];
        for (int i = 0; i < objState.length; i++) {
            compact[i] = (byte) objState[i];
        }
        return compact;
    }

    /** Replaces spawns and clears all tracking state. */
    void replaceSpawnsAndReset(List<ObjectSpawn> newSpawns, boolean upfrontActive) {
        nativeUpfrontActive = upfrontActive;
        replaceSpawns(newSpawns);
        ensureTwoAxisRespawnCapacity();
        occurrenceKeys.clear();
        noncanonicalIndexKeys.clear();
        nativePlacementSource = List.copyOf(newSpawns);
        if (upfrontActive) {
            upfrontRespawnIndex = Math.max(upfrontRespawnIndex, newSpawns.size());
            objState = Arrays.copyOf(objState, upfrontRespawnIndex + 1);
            nativeCompetitionUpfrontPlacement.reset(nativePlacementSource);
            cursorLoadPassPending = false;
        }
        remembered.clear();
        stayActive.clear();
        destroyedInWindow.clear();
        destroyedForPresentation.clear();
        dormant.clear();
        pendingCursorLoad.clear();
        pendingCursorLoadOrder.clear();
        deferredVerticalLoad.clear();
        cursorIndex = 0;
        leftCursorIndex = 0;
        lastCameraX = Integer.MIN_VALUE;
        lastCameraChunk = Integer.MIN_VALUE;
        fwdCounter = 1;
        bwdCounter = 1;
        Arrays.fill(objState, 0);
        spawnToCounter.clear();
    }

    void configureNativeCompetitionStreaming(NativeCompetitionObjectStreaming streaming) {
        if (nativeCompetitionUpfrontPlacement != null) {
            throw new IllegalStateException("Upfront placement and camera streaming are mutually exclusive");
        }
        nativeCompetitionStreaming = java.util.Objects.requireNonNull(streaming);
        execThenLoadPlacement = true;
    }

    boolean hasNativeCompetitionStreaming() { return nativeCompetitionStreaming != null; }

    void configureNativeCompetitionUpfrontPlacement(int maxXExclusive) {
        if (nativeCompetitionStreaming != null || nativeCompetitionUpfrontPlacement != null) {
            throw new IllegalStateException("Native placement policy is already configured");
        }
        nativeCompetitionUpfrontPlacement = new NativeCompetitionUpfrontPlacement(maxXExclusive);
        // _unkF712 is separate from Object_respawn_table. Keep the shared byte in
        // the existing captured state array without aliasing any layout entry.
        upfrontRespawnIndex = objState.length;
        objState = Arrays.copyOf(objState, objState.length + 1);
        execThenLoadPlacement = true;
    }

    boolean hasNativeCompetitionUpfrontPlacement() { return nativeCompetitionUpfrontPlacement != null; }
    NativeCompetitionUpfrontPlacement nativeCompetitionUpfrontPlacement() { return nativeCompetitionUpfrontPlacement; }

    boolean loadNativeCompetitionUpfrontSpawn(ObjectSpawn spawn, java.util.function.BooleanSupplier load) {
        // loc_1B720 -> sub_1BA0C never tests or sets a loaded bit and writes the
        // SAME scratch respawn address to every actor (sonic3k.asm:37499-37514,
        // 37829-37847). The ordinary per-entry respawn table remains untouched.
        spawnToCounter.put(spawn, upfrontRespawnIndex);
        if (!load.getAsBoolean()) {
            spawnToCounter.remove(spawn);
            return false;
        }
        active.add(spawn);
        return true;
    }

    void resetNativeCompetitionStreaming(int cameraX) {
        active.clear();
        pendingCursorLoad.clear();
        pendingCursorLoadOrder.clear();
        nativeCompetitionStreaming.reset(spawns, cameraX);
    }

    void updateNativeCompetitionStreaming(int firstX, int secondX,
            NativeCompetitionObjectStreaming.Loader loader) {
        nativeCompetitionStreaming.update(firstX, secondX, loader);
    }

    int nativeCompetitionGeneralAllocationSlotLimitExclusive() {
        return nativeCompetitionStreaming.generalAllocationSlotLimitExclusive();
    }

    Object captureNativeCompetitionStreaming() { return nativeCompetitionStreaming.capture(); }
    void restoreNativeCompetitionStreaming(Object snapshot) { nativeCompetitionStreaming.restore(snapshot); }
    void swapNativeCompetitionStreamingSlots() { nativeCompetitionStreaming.swapSlots(); }

    boolean loadNativeCompetitionSpawn(ObjectSpawn spawn, int counter, java.util.function.BooleanSupplier load) {
        // ChkLoadObj_2P bset precedes allocation, including failure. Preserve
        // the shipped latch when no instance can be created (s2.asm:33631-33649).
        if (counter >= 0) {
            boolean alreadyLoaded = (objState[counter] & 0x80) != 0;
            objState[counter] |= 0x80;
            if (alreadyLoaded) return true;
            spawnToCounter.put(spawn, counter);
        }
        if (!load.getAsBoolean()) {
            spawnToCounter.remove(spawn);
            return false;
        }
        active.add(spawn);
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            dormant.clear(index);
            destroyedInWindow.clear(index);
        }
        return true;
    }

    void clearNativeCompetitionRespawnLatch(int counter) {
        if (counter > 0 && counter < objState.length) objState[counter] &= ~0x80;
    }

    void reset(int cameraX) {
        reset(cameraX, null);
    }

    /**
     * Resets placement for a level (re)load, re-establishing {@code state}
     * before the initial-window scan runs.
     * <p>
     * The ordering is the point. On a round trip that sets
     * {@code Respawn_table_keep} the ROM never wipes
     * {@code Object_respawn_table} at all -- the wipe at
     * docs/skdisasm/sonic3k.asm:37469-37478 is skipped -- so the table is
     * already populated when {@code Load_Sprites} first scans the entry
     * window. Restoring after that scan instead would let a spawn the ROM
     * still has latched be re-created for the entry window.
     */
    void reset(int cameraX, PersistentRespawnState state) {
        reset(cameraX, state, false);
    }

    void reset(int cameraX, PersistentRespawnState state, boolean upfrontActive) {
        nativeUpfrontActive = upfrontActive;
        discardOccurrenceIndices();
        int scratchState = upfrontActive ? objState[upfrontRespawnIndex] : 0;
        active.clear();
        remembered.clear();
        stayActive.clear();
        destroyedInWindow.clear();
        destroyedForPresentation.clear();
        dormant.clear();
        pendingCursorLoad.clear();
        pendingCursorLoadOrder.clear();
        deferredVerticalLoad.clear();
        spawnToCounter.clear();
        cursorIndex = 0;
        leftCursorIndex = 0;
        fwdCounter = 1;
        bwdCounter = 1;
        Arrays.fill(objState, 0);
        restorePersistentRespawn(state);

        if (upfrontActive) {
            // The common init clears Object_respawn_table, not _unkF712
            // (loc_1B6CA, sonic3k.asm:37469-37480).
            objState[upfrontRespawnIndex] = scratchState;
            lastCameraX = cameraX;
            lastCameraChunk = 0;
            cursorLoadPassPending = false;
            nativeCompetitionUpfrontPlacement.reset(nativePlacementSource);
            return;
        }
        if (counterBasedRespawn) {
            resetCounterBased(cameraX);
            firstWindowPending = spawnerBeforeObjectPass;
        } else {
            lastCameraX = cameraX;
            lastCameraChunk = toCoarseChunk(cameraX);
            if (twoAxisCursorPlacement) {
                resetTwoAxisWindow(cameraX);
            } else {
                refreshWindow(cameraX);
            }
        }
        cursorLoadPassPending = true;
    }

    /**
     * ROM: OPL_Main + first OPL_Next forward pass.
     * <p>
     * Positions both cursors and counters to match the ROM's initialization,
     * then performs the first-frame forward scan to load all objects in the
     * initial camera window.
     */
    private void resetCounterBased(int cameraX) {
        int cameraChunk = cameraX & CHUNK_MASK;
        // ROM: d6 = max(0, cameraX - 0x80) & 0xFF80
        int initD6 = Math.max(0, cameraX - 0x80) & CHUNK_MASK;

        // OPL_Main: Right cursor scan — skip past objects before initD6,
        // counting respawn-tracked entries to build fwdCounter.
        while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() < initD6) {
            if (spawns.get(cursorIndex).respawnTracked()) {
                fwdCounter = (fwdCounter + 1) & 0xFF;
            }
            cursorIndex++;
        }

        // OPL_Main: Left cursor scan — skip past objects before (initD6 - 0x80),
        // counting respawn-tracked entries to build bwdCounter.
        int leftD6 = initD6 - 0x80;
        if (leftD6 > 0) {
            while (leftCursorIndex < spawns.size()
                    && spawns.get(leftCursorIndex).x() < leftD6) {
                if (spawns.get(leftCursorIndex).respawnTracked()) {
                    bwdCounter = (bwdCounter + 1) & 0xFF;
                }
                leftCursorIndex++;
            }
        }

        // First OPL_Next forward scan: load objects from right cursor to
        // the configured forward edge, assigning counter values.
        spawnForwardCountered(cameraChunk);

        // First OPL_Next left cursor trim: advance to cameraChunk - 0x80.
        int leftTrimEdge = cameraChunk - 0x80;
        if (leftTrimEdge > 0) {
            while (leftCursorIndex < spawns.size()
                    && spawns.get(leftCursorIndex).x() < leftTrimEdge) {
                if (spawns.get(leftCursorIndex).respawnTracked()) {
                    bwdCounter = (bwdCounter + 1) & 0xFF;
                }
                leftCursorIndex++;
            }
        }

        lastCameraX = cameraX;
        lastCameraChunk = cameraChunk;
    }

    /**
     * ROM-accurate combined cursor advancement + inline instance creation.
     * Eliminates the 1-frame pipeline delay between cursor scan and instance creation.
     */
    void updateAndLoad(int cameraX, SpawnCallback callback) {
        this.inlineCallback = callback;
        try {
            update(cameraX);
        } finally {
            this.inlineCallback = null;
        }
    }

    void update(int cameraX) {
        if (nativeUpfrontActive) return;
        if (spawns.isEmpty()) {
            return;
        }
        if (lastCameraX == Integer.MIN_VALUE) {
            reset(cameraX);
            return;
        }

        int cameraChunk = toCoarseChunk(cameraX);
        if (counterBasedRespawn && !spawnerBeforeObjectPass
                && Math.abs((long) cameraX - lastCameraX) > (getLoadAhead() + UNLOAD_BEHIND)) {
            // Rebuild the destination window after an engine camera jump.
            lastScrollBackward = cameraX < lastCameraX;
            refreshCounterBased(cameraX);
            return;
        }
        if (cameraChunk == lastCameraChunk) {
            lastCameraX = cameraX;
            return;
        }

        if (twoAxisCursorPlacement && !counterBasedRespawn) {
            int delta = cameraX - lastCameraX;
            boolean discontinuity = (delta > 0 && cameraChunk < lastCameraChunk)
                    || (delta < 0 && cameraChunk > lastCameraChunk);
            if (discontinuity || Math.abs(delta) > getLoadAhead() + getUnloadBehind()) {
                // Existing engine relocation policy; retain live ORT bits and identities.
                resetTwoAxisWindow(cameraX);
                lastScrollBackward = false;
            } else {
                lastScrollBackward = cameraChunk < lastCameraChunk;
            }
            cursorLoadPassPending = true;
            lastCameraX = cameraX;
            lastCameraChunk = cameraChunk;
            return;
        }

        if (counterBasedRespawn && spawnerBeforeObjectPass) {
            // SpawnObjects_Main (Level/Object Spawner.asm:107-127) scans from
            // the live coarse X and keeps the existing layout cursors.
            lastScrollBackward = cameraChunk < lastCameraChunk;
            if (lastScrollBackward) {
                spawnBackwardCountered(cameraChunk);
                trimRightCountered(cameraChunk);
            } else {
                spawnForwardCountered(cameraChunk);
                trimLeftCountered(cameraChunk);
            }
            lastCameraChunk = cameraChunk;
        } else if (counterBasedRespawn) {
            // Engine policy for incremental counter-based cursor advancement.
            if (cameraChunk > lastCameraChunk) {
                lastScrollBackward = false;
                int oplChunk = Math.min(lastCameraChunk + CHUNK_STEP, cameraChunk);
                spawnForwardCountered(oplChunk);
                trimLeftCountered(oplChunk);
                lastCameraChunk = oplChunk;
            } else {
                lastScrollBackward = true;
                int oplChunk = Math.max(lastCameraChunk - CHUNK_STEP, cameraChunk);
                spawnBackwardCountered(oplChunk);
                trimRightCountered(oplChunk);
                lastCameraChunk = oplChunk;
            }
        } else {
            int delta = cameraX - lastCameraX;
            // A negative widescreen origin wraps in the ROM's 16-bit coarse mask.
            // Opposite raw/coarse directions denote that discontinuity, not a ROM
            // backward pass. Rebuild the window through the existing catch-up path.
            boolean coarseDiscontinuity = (delta > 0 && cameraChunk < lastCameraChunk)
                    || (delta < 0 && cameraChunk > lastCameraChunk);
            if (coarseDiscontinuity || Math.abs(delta) > (getLoadAhead() + getUnloadBehind())) {
                lastScrollBackward = cameraX < lastCameraX;
                refreshWindow(cameraX);
            } else if (cameraChunk > lastCameraChunk) {
                lastScrollBackward = false;
                spawnForward(cameraX);
                trimLeftNonCounter(cameraX);
            } else if (cameraChunk < lastCameraChunk) {
                lastScrollBackward = true;
                spawnBackwardNonCounter(cameraX);
                trimRightNonCounter(cameraX);
            }
            cursorLoadPassPending = true;
            // ROM parity: bit 7 of Object_respawn_table (sonic3k.asm
            // Touch_EnemyNormal line 20945; S2/S1 RememberState in
            // sub RememberState.asm) is set by spawn (loc_1BA40 et al.)
            // and cleared only by Sprite_OnScreen_Test family routines
            // when the OBJECT INSTANCE goes off-screen. Cursor advancement
            // and simple window-leave never clear it, so destroyed-by-
            // player badniks stay permanently absent for the rest of the
            // level (until level-init wipes Object_respawn_table at
            // sonic3k.asm loc_1B784). The dormant flag handles the
            // alive-offscreen case; destroyedInWindow stays latched.
            lastCameraChunk = cameraChunk;
        }

        lastCameraX = cameraX;
    }

    private void refreshCounterBased(int cameraX) {
        active.clear();
        dormant.clear();
        spawnToCounter.clear();
        cursorIndex = 0;
        leftCursorIndex = 0;
        fwdCounter = 1;
        bwdCounter = 1;
        Arrays.fill(objState, 0);

        int cameraChunk = cameraX & CHUNK_MASK;
        int initD6 = Math.max(0, cameraX - 0x80) & CHUNK_MASK;

        while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() < initD6) {
            if (spawns.get(cursorIndex).respawnTracked()) {
                fwdCounter = (fwdCounter + 1) & 0xFF;
            }
            cursorIndex++;
        }

        int leftD6 = initD6 - 0x80;
        if (leftD6 > 0) {
            while (leftCursorIndex < spawns.size()
                    && spawns.get(leftCursorIndex).x() < leftD6) {
                if (spawns.get(leftCursorIndex).respawnTracked()) {
                    bwdCounter = (bwdCounter + 1) & 0xFF;
                }
                leftCursorIndex++;
            }
        }

        spawnForwardCountered(cameraChunk);

        int leftTrimEdge = cameraChunk - UNLOAD_BEHIND;
        if (leftTrimEdge > 0) {
            while (leftCursorIndex < spawns.size()
                    && spawns.get(leftCursorIndex).x() < leftTrimEdge) {
                if (spawns.get(leftCursorIndex).respawnTracked()) {
                    bwdCounter = (bwdCounter + 1) & 0xFF;
                }
                leftCursorIndex++;
            }
        }

        // ROM parity: do NOT clear destroyedInWindow on window-leave (see update()).
        lastCameraX = cameraX;
        lastCameraChunk = cameraChunk;
    }

    void rebuildRelocatedWindow(int cameraX, SpawnCallback create) {
        lastCameraX = cameraX;
        lastCameraChunk = toCoarseChunk(cameraX);
        lastScrollBackward = false;
        if (counterBasedRespawn) {
            firstWindowPending = false;
            inlineCallback = create;
            try {
                refreshCounterBased(cameraX);
            } finally {
                inlineCallback = null;
            }
        } else if (twoAxisCursorPlacement) {
            resetTwoAxisWindow(cameraX);
            cursorLoadPassPending = true;
        } else {
            refreshWindow(cameraX);
            cursorLoadPassPending = true;
        }
    }

    public List<ObjectSpawn> getAllSpawns() {
        return spawns;
    }

    void markRemembered(ObjectSpawn spawn, Map<ObjectSpawn, ObjectInstance> activeObjects) {
        // Look up the instance to check if it should stay active.
        // activeObjects is an IdentityHashMap so try identity first.
        ObjectInstance instance = activeObjects.get(spawn);
        if (instance == null) {
            // Fallback: scan by equals() in case the caller's spawn reference
            // differs from the canonical key stored in the IdentityHashMap.
            for (Map.Entry<ObjectSpawn, ObjectInstance> entry : activeObjects.entrySet()) {
                if (entry.getKey().equals(spawn)) {
                    instance = entry.getValue();
                    break;
                }
            }
        }
        if (instance != null) {
            markRemembered(spawn, instance);
        } else {
            markRemembered(spawn);
        }
    }

    void markRemembered(ObjectSpawn spawn) {
        int index = respawnStateIndex(spawn);
        if (index < 0) {
            LOGGER.warning(() -> "markRemembered: spawn not found in placement list at ("
                    + spawn.x() + "," + spawn.y() + ") id=0x" + Integer.toHexString(spawn.objectId()));
            return;
        }
        if (!persistsDestruction(spawn)) {
            return;
        }
        remembered.set(index);
    }

    void markRemembered(ObjectSpawn spawn, ObjectInstance instance) {
        // Some objects (monitors, capsules) need to stay active to complete their
        // destruction/animation sequence even after being marked as remembered
        if (!instance.shouldStayActiveWhenRemembered()) {
            active.remove(spawn);
            clearCursorLoadState(spawn);
        }

        int index = respawnStateIndex(spawn);
        if (index < 0) {
            LOGGER.warning(() -> "markRemembered: spawn not found in placement list at ("
                    + spawn.x() + "," + spawn.y() + ") id=0x" + Integer.toHexString(spawn.objectId()));
            return;
        }
        if (!persistsDestruction(spawn)) {
            return;
        }
        if (instance.shouldStayActiveWhenRemembered()) {
            rememberActiveShell(index);
        } else {
            remembered.set(index);
        }
    }

    void rememberActiveShell(int index) {
        // An in-place shell can outlive the layout that assigned its
        // respawn_addr. Load_Sprites clears the full Object_respawn_table
        // (sonic3k.asm:37472-37479, sonic3k.constants.asm:357), even when
        // the next act has fewer placements. Only its retained bit is
        // addressed here. Loading still requires a real layout entry.
        int capacity = Math.max(objState.length, spawns.size());
        java.util.Objects.checkIndex(index, twoAxisCursorPlacement ? Math.max(0x300, capacity) : capacity);
        remembered.set(index);
        stayActive.set(index);
    }

    /**
     * ROM parity: an object's destruction can only be remembered when its layout
     * entry owns a respawn-table slot.
     * <p>
     * S1 {@code ObjPosLoad} assigns {@code obRespawnNo} only when the layout id
     * byte has its remember bit set (bit 7); non-tracked entries keep
     * {@code obRespawnNo == 0} (docs/s1disasm/_incObj/ObjPosLoad.asm OPL_MakeItem,
     * {@code bpl.s .no_respawn_bit} -> {@code move.b d2,obRespawnNo}). When such an
     * object goes off-screen or is destroyed, {@code RememberState} sees
     * {@code obRespawnNo == 0} and simply branches to {@code DeleteObject} without
     * touching any respawn-table bit (docs/s1disasm/_incObj/sub RememberState.asm:16-21),
     * so the next ObjPosLoad cursor crossing re-creates a fresh copy. S2 mirrors
     * this with its yWord bit 15 respawn-tracked flag. Marking a non-respawn-tracked
     * spawn remembered would wrongly suppress that ROM re-creation (e.g. MZ3's
     * below-screen SmashBlock cluster, which the ROM reloads on the leftward
     * ObjPosLoad pass).
     */
    private boolean persistsDestruction(ObjectSpawn spawn) {
        // S3K Load_Sprites assigns every six-byte layout entry an a3 byte in
        // Object_respawn_table and always stores that address in respawn_addr
        // (sonic3k.asm:37553-37600,37781-37798). Unlike S1/S2, persistence is
        // not conditional on bit 15 of the layout Y word. The shared parser's
        // respawnTracked flag retains the S1/S2 encoding, so the two-axis S3K
        // placement mode must treat every real layout entry as tracked.
        return spawn != null && (twoAxisCursorPlacement || spawn.respawnTracked());
    }

    boolean isRemembered(ObjectSpawn spawn) {
        int index = respawnStateIndex(spawn);
        return index >= 0 && remembered.get(index);
    }

    void recordDestruction(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (index >= 0) destroyedForPresentation.set(index);
    }

    void recordAdmission(ObjectSpawn spawn) {
        if (destroyedForPresentation.isEmpty()) return;
        int index = getSpawnIndex(spawn);
        if (index >= 0) destroyedForPresentation.clear(index);
    }

    /** A broken object can be eligible for a future load while its pose stays hidden. */
    boolean isRetiredForPresentation(ObjectSpawn spawn) {
        int spawnIndex = getSpawnIndex(spawn);
        if (spawnIndex < 0) return false;
        if (destroyedForPresentation.get(spawnIndex)) return true;
        int index = respawnStateIndex(spawn);
        if (index >= 0 && (destroyedInWindow.get(index) || (remembered.get(index) && !stayActive.get(index))))
            return true;
        if (destroyedInWindow.get(spawnIndex) || (remembered.get(spawnIndex) && !stayActive.get(spawnIndex)))
            return true;
        if (counterBasedRespawn && spawn.respawnTracked() && !spawnToCounter.containsKey(spawn)) {
            // S1 ObjPosLoad counters: an unloaded entry's byte is its cursor-projected
            // counter; bit 7 still set while it is not loaded means it was destroyed.
            return (objState[projectedCounter(cursorIndex, fwdCounter, spawnIndex)] & 0x80) != 0;
        }
        return false;
    }

    /**
     * True when the layout cursors have passed an entry and no pass will create it
     * again on the current approach. The caller has established that it has no live
     * instance.
     * <p>
     * Every loader creates an entry only as a cursor crosses it: OPL_Next
     * (docs/s1disasm/_inc/ObjPosLoad.asm:113-237), ObjectsManager_Main
     * (s2.asm:33032-33120), loc_1B892 and loc_1B8D2 (sonic3k.asm:37649-37718), and
     * SpawnObjects_Main (docs/scddisasm/src/Level/Object Spawner.asm:107). An object that
     * walks away and is deleted leaves its entry between the cursors, where it stays
     * gone. A camera that turns round moves the cursor back over the entry, which is
     * then ahead of it and loads again.
     * <p>
     * An entry still in {@code active} and not dormant is waiting for its first
     * creation. S3K also keeps entries outside the vertical band there, but its Y pass
     * (loc_1B982, sonic3k.asm:37768-37812) serves only rows entering from beyond the
     * margins, so an entry on a visible row has already had its chance.
     */
    boolean isPassedByLoader(ObjectSpawn spawn) {
        // Two-player streaming keeps its own cursors and leaves these at their reset values.
        if (nativeCompetitionStreaming != null || !isBetweenLoadCursors(spawn)) return false;
        return twoAxisCursorPlacement || !active.contains(spawn) || isDormant(spawn);
    }

    boolean isStayActive(ObjectSpawn spawn) {
        int index = respawnStateIndex(spawn);
        return index >= 0 && stayActive.get(index);
    }

    /**
     * Clears the stayActive flag for a spawn. Called when a stayActive object
     * (e.g. EggPrison) self-destructs, so the remembered flag alone prevents respawn.
     */
    void clearStayActive(ObjectSpawn spawn) {
        int index = respawnStateIndex(spawn);
        if (index >= 0) {
            stayActive.clear(index);
        }
    }

    void clearRemembered() {
        remembered.clear();
    }

    /**
     * Removes a spawn from the active set.
     * <p>
     * When {@link #permanentDestroyLatch} is enabled (S3K), also latches
     * {@code destroyedInWindow} so the spawn can never re-spawn until
     * level reset. This mirrors ROM bit 7 of {@code Object_respawn_table}
     * (sonic3k.asm Touch_EnemyNormal line 20945; cursor helpers set the bit
     * on spawn at loc_1BA40 / loc_1BA64 and only the alive-offscreen
     * Sprite_OnScreen_Test family clears it -- a player kill leaves bit 7
     * set permanently because the badnik becomes Obj_Explosion which
     * never walks that path).
     * <p>
     * When the flag is disabled (S1 / S2), no latch is set: ROM's
     * ObjectsManager_Main only latches respawn-tracked spawns
     * (docs/s2disasm/s2.asm:33402 {@code tst.b 2(a0); bpl.s +}); the engine
     * models that opt-in via {@code remembered}.
     */
    void removeFromActive(ObjectSpawn spawn) {
        active.remove(spawn);
        clearCursorLoadState(spawn);
        if (permanentDestroyLatch) {
            int index = respawnStateIndex(spawn);
            if (index >= 0) {
                destroyedInWindow.set(index);
            }
        }
    }

    /**
     * Removes a spawn from the active set for normal out-of-range unloading.
     * <p>
     * Unlike {@link #removeFromActive}, does NOT set {@code destroyedInWindow}.
     * The object left naturally (ROM's out_of_range fired), so it can be
     * respawned when it comes back into the placement window.
     * <p>
     * ROM parity: When an object self-destructs via out_of_range, it calls
     * DeleteObject which zeroes the SST slot. If the object has RememberState,
     * it clears its objState bit before deleting. The cursor system's counters
     * are already correct (trimRightCountered/trimLeftCountered adjusted them).
     * The spawn just needs to be removed from the engine's active set so
     * future placement scans can re-create it.
     */
    void removeFromActiveForUnload(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (twoAxisCursorPlacement) clearCounterForSpawn(spawn);
        active.remove(spawn);
        clearCursorLoadState(spawn);
        if (nativeUpfrontActive) {
            // Standard Sprite_OnScreen_Test clears the shared scratch bit;
            // direct Delete_Current_Sprite does not come through this path.
            clearCounterForSpawn(spawn);
            return;
        }
        if (twoAxisCursorPlacement && index >= leftCursorIndex && index < cursorIndex) {
            // S3K Load_Sprites' Y-camera pass scans the layout entries between
            // the horizontal cursors. An out_of_range delete clears the live
            // respawn bit, but it does not move either cursor; keep the layout
            // entry eligible for a later newly-exposed Y strip. Entries truly
            // outside the horizontal cursor range are reconsidered only when
            // an X cursor crosses them again.
            deferredVerticalLoad.set(index);
        }
    }

    /**
     * Removes a counter-based S1 spawn after an object-side {@code DeleteObject}
     * that deliberately leaves its respawn-table bit set.
     * <p>
     * ROM: ObjPosLoad's {@code OPL_SpawnObj} uses {@code bset #7,2(a2,d2.w)}
     * to test-and-set the counter slot. Objects such as Obj52 that delete
     * without {@code RememberState} leave that bit set, so later cursor scans
     * skip the entry instead of materializing a stale placement.
     */
    void removeFromActivePreservingCounterState(ObjectSpawn spawn) {
        active.remove(spawn);
        clearCursorLoadState(spawn);
    }

    /**
     * Marks a spawn as dormant after its instance was deleted via out_of_range.
     * The spawn stays in {@code active} but syncActiveSpawnsLoad will skip it.
     * <p>
     * The dormant bit is cleared when the placement cursor naturally re-processes
     * the spawn position:
     * <ul>
     *   <li>Counter-based (S1): cursor entry helpers clear dormant on forward/backward
     *       scan and trim (see spawnForwardEntry, spawnBackwardCountered,
     *       trimLeftCountered, trimRightCountered).</li>
     *   <li>Non-counter-based (S2/S3K): {@link #trySpawn(int)} clears dormant when
     *       the spawn is re-considered by spawnForward/refreshWindow/extendForPostCamera.
     *       This mirrors the ROM's MarkObjGone_P1 behavior of clearing bit 7 of
     *       Obj_respawn_data, allowing the next ObjPosLoad scan to re-create the object.</li>
     * </ul>
     */
    void markDormant(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            dormant.set(index);
        }
    }

    boolean isDormant(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        return index >= 0 && dormant.get(index);
    }

    private void resetTwoAxisWindow(int cameraX) {
        cursorIndex = lowerBound(getWindowStart(cameraX));
        leftCursorIndex = cursorIndex;
        fwdCounter = cursorIndex;
        bwdCounter = leftCursorIndex;
        lastScrollBackward = false;
        active.clear();
        pendingCursorLoad.clear();
        pendingCursorLoadOrder.clear();
        deferredVerticalLoad.clear();
    }

    /** Native Load_Sprites X pass, synchronized with actual SST consumption.
     * loc_1B892 / loc_1B8A4 (sonic3k.asm:37649-37681),
     * loc_1B8D2 (sonic3k.asm:37685-37718), CreateNewSprite4 (sonic3k.asm:37934-37944).
     * Shipped behavior: the helper advances the layout pointer before finding
     * the NEXT free slot. Backward failure adds one more layout entry but
     * restores only one ORT byte. Do not repair that independent cursor drift.
     */
    boolean loadTwoAxisCursorPass(SpawnCallback callback, java.util.function.BooleanSupplier hasFreeSlot) {
        if (!consumeCursorLoadPass()) return false;
        boolean changed = false;
        if (lastScrollBackward) {
            if (rawLeftLoadEdge(lastCameraX) >= 0 && hasFreeSlot.getAsBoolean()) {
                int edge = getWindowStart(lastCameraX);
                while (leftCursorIndex > 0 && leftCursorIndex <= spawns.size()
                        && spawns.get(leftCursorIndex - 1).x() > edge) {
                    int index = --leftCursorIndex;
                    int respawn = --bwdCounter;
                    boolean loaded = loadTwoAxisEntry(index, respawn, callback);
                    changed |= loaded;
                    if (loaded && !hasFreeSlot.getAsBoolean()) {
                        // a6 consumed six bytes; failure takes loc_1B8A4
                        // instead of the successful subq.w #6,a0 path.
                        leftCursorIndex += 2;
                        bwdCounter++;
                        break;
                    }
                }
            }
            int edge = getWindowEnd(lastCameraX);
            while (cursorIndex > 0 && spawns.get(cursorIndex - 1).x() >= edge) {
                removeFromCursorWindow(cursorIndex - 1);
                cursorIndex--;
                fwdCounter--;
            }
        } else {
            int edge = getWindowEnd(lastCameraX);
            if (hasFreeSlot.getAsBoolean()) {
                while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() < edge) {
                    boolean loaded = loadTwoAxisEntry(cursorIndex, fwdCounter, callback);
                    cursorIndex++;
                    fwdCounter++;
                    changed |= loaded;
                    if (loaded && !hasFreeSlot.getAsBoolean()) break;
                }
            }
            int backEdge = getWindowStart(lastCameraX);
            while (leftCursorIndex < spawns.size() && spawns.get(leftCursorIndex).x() < backEdge) {
                removeFromCursorWindow(leftCursorIndex);
                leftCursorIndex++;
                bwdCounter++;
            }
        }
        return changed;
    }

    /**
     * loc_1B8BC (sonic3k.asm:37671-37681) and
     * loc_1B908 (sonic3k.asm:37708-37713) retire layout entries from the horizontal window.
     * Withdraw their placement-only consumers, including fallback plane switches,
     * while each live SST retains its own lifetime and respawn byte. In particular,
     * cursor trimming must not undo the shipped exhaustion-induced ORT drift.
     */
    private void removeFromCursorWindow(int layoutIndex) {
        ObjectSpawn source = spawns.get(layoutIndex);
        active.remove(source);
        dormant.clear(layoutIndex);
        clearCursorLoadState(source);
    }

    private boolean loadTwoAxisEntry(int layoutIndex, int respawnIndex, SpawnCallback callback) {
        ObjectSpawn source = spawns.get(layoutIndex);
        dormant.clear(layoutIndex);
        if (!canLoadTwoAxisRespawn(respawnIndex)) return false;
        active.add(source);
        return callback.tryCreate(source, respawnIndex);
    }

    boolean canLoadTwoAxisRespawn(int index) {
        if (index < 0 || index >= objState.length) {
            throw new UnsupportedOperationException("Placement respawn cursor left the native ORT: " + index);
        }
        return (objState[index] & 0x80) == 0 && !destroyedInWindow.get(index)
                && (!remembered.get(index) || stayActive.get(index));
    }

    private int respawnStateIndex(ObjectSpawn spawn) {
        if (twoAxisCursorPlacement && !nativeUpfrontActive) {
            Integer assigned = spawnToCounter.get(spawn);
            if (assigned != null) return assigned;
        }
        return getSpawnIndex(spawn);
    }

    ObjectSpawn twoAxisOccurrenceKey(ObjectSpawn source, int respawnIndex, int slotIndex) {
        occurrenceKeys.entrySet().removeIf(entry -> entry.getValue().get() == null);
        var key = new OccurrenceKey(getSpawnIndex(source), respawnIndex, slotIndex);
        var reference = occurrenceKeys.get(key);
        ObjectSpawn occurrence = reference == null ? null : reference.get();
        if (occurrence == null) {
            occurrence = identityCopy(source);
            occurrenceKeys.put(key, new java.lang.ref.WeakReference<>(occurrence));
        }
        return occurrence;
    }

    private void discardOccurrenceIndices() {
        if (!noncanonicalIndexKeys.isEmpty()) {
            for (ObjectSpawn key : noncanonicalIndexKeys) {
                Integer idx = spawnIndexMap.get(key);
                if (idx != null && spawns.get(idx) != key) {
                    spawnIndexMap.remove(key);
                }
            }
            noncanonicalIndexKeys.clear();
        }
    }

    /** A second (or later) live copy's key of one layout entry: two-axis occurrences and untracked live copies. */
    boolean isNoncanonicalOccurrence(ObjectSpawn occurrence) {
        Integer source = occurrence == null ? null : spawnIndexMap.get(occurrence);
        return source != null && spawns.get(source) != occurrence;
    }

    void bindTwoAxisOccurrence(ObjectSpawn occurrence, int respawnIndex) {
        if (!twoAxisCursorPlacement || nativeUpfrontActive) return;
        // Occurrence keys preserve every immutable source field; only their Java
        // identity differs. Canonical layout identity continues to drive policy.
        int source = spawns.indexOf(occurrence);
        if (source < 0) throw new IllegalArgumentException("Occurrence has no canonical placement");
        spawnIndexMap.put(occurrence, source);
        if (spawns.get(source) != occurrence) {
            noncanonicalIndexKeys.add(occurrence);
        }
        spawnToCounter.put(occurrence, respawnIndex);
    }

    void restoreTwoAxisOccurrence(ObjectSpawn occurrence, int respawnIndex, int slotIndex) {
        if (!twoAxisCursorPlacement || nativeUpfrontActive) return;
        bindTwoAxisOccurrence(occurrence, respawnIndex);
        if (isNoncanonicalOccurrence(occurrence)) {
            // Captured keys, including those adopted after a load/reset, own
            // their immutable identity. Reinstall only derived interning data.
            var key = new OccurrenceKey(getSpawnIndex(occurrence), respawnIndex, slotIndex);
            occurrenceKeys.put(key, new java.lang.ref.WeakReference<>(occurrence));
        }
    }

    void setTwoAxisRespawnLoaded(int respawnIndex) {
        objState[respawnIndex] |= 0x80;
    }

    void forgetOccurrence(ObjectSpawn occurrence) {
        if (twoAxisCursorPlacement && !nativeUpfrontActive) {
            spawnToCounter.remove(occurrence);
        }
        if (noncanonicalIndexKeys.remove(occurrence)) {
            spawnIndexMap.remove(occurrence);
        }
    }

    void restoreUntrackedCopies(Iterable<ObjectSpawn> live) {
        if (!untrackedEntriesSpawnWhileLive) return;
        for (ObjectSpawn key : live) {
            if (key.respawnTracked() || spawnIndexMap.containsKey(key)) continue;
            // A snapshot holds each copy's exact key, including the authored
            // layout index. Rebuild only the derived source lookup.
            int source = spawns.indexOf(key);
            if (source < 0) continue;
            spawnIndexMap.put(key, source);
            noncanonicalIndexKeys.add(key);
        }
    }

    int twoAxisYRespawnIndex(ObjectSpawn source) {
        return bwdCounter + getSpawnIndex(source) - leftCursorIndex;
    }

    /**
     * Ordinary one-axis retail loader. ObjectsManager_Main (s2.asm:33032-33065,
     * 33101-33120) visits a record once per cursor crossing. An extra gap scan
     * would issue the same untracked allocation again on the next object pass.
     */
    boolean loadsStoredEntriesInline() {
        return untrackedEntriesSpawnWhileLive && usesStoredOrder() && execThenLoadPlacement
                && !counterBasedRespawn && !twoAxisCursorPlacement && !nativeUpfrontActive;
    }

    private void spawnForward(int cameraX) {
        int spawnLimit = getWindowEnd(cameraX);
        // ROM parity: ObjPosLoad forward scan uses `bls` (branch if lower or same)
        // on the comparison `cmp.w (a0), d6` where d6 = right_edge. This means
        // the loop continues when right_edge > object_x, i.e., object_x < right_edge.
        // Objects exactly AT the right boundary are NOT loaded — strict less-than.
        while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() < spawnLimit) {
            if (!trySpawn(cursorIndex, inlineCallback)) break;
            cursorIndex++;
        }
    }

    private void trimLeftNonCounter(int cameraX) {
        int windowStart = getWindowStart(cameraX);
        int windowEnd = getWindowEnd(cameraX);
        // ROM parity: MarkObjGone_P1 (at $164A6) checks the object's CURRENT
        // x_pos(a0) — not its spawn position — against the camera window.
        // Moving objects (e.g. Buzzer flying 174 pixels west of its spawn)
        // survive as long as their current position is in range. The placement
        // cursor (spawnForward) still advances to track new spawns entering
        // from the right; removal from the active set is the instance's job
        // via its own out_of_range check during ExecuteObjects (see
        // runExecLoop's call to unloadObjectOutOfRange). Previously this
        // method removed spawns whose spawn.x() was out of window, which
        // prematurely killed moving badniks like Buzzer — their engine
        // lifecycle diverged from the ROM (unload/respawn cycling) while
        // the ROM instance stayed alive continuously.
        while (leftCursorIndex < cursorIndex
                && leftCursorIndex < spawns.size()
                && spawns.get(leftCursorIndex).x() < windowStart) {
            active.remove(spawns.get(leftCursorIndex));
            dormant.clear(leftCursorIndex);
            removePendingCursorLoad(leftCursorIndex);
            deferredVerticalLoad.clear(leftCursorIndex);
            leftCursorIndex++;
        }
        // ROM parity: do NOT clear destroyedInWindow here (see update()).
    }

    private void refreshWindow(int cameraX) {
        int windowStart = getWindowStart(cameraX);
        int windowEnd = getWindowEnd(cameraX);
        int start = lowerBound(windowStart);
        // ROM parity: objects exactly AT the right edge are excluded (strict <).
        // lowerBound(windowEnd) gives the first index where x >= windowEnd,
        // so indices [start, end) have windowStart <= x < windowEnd.
        int end = lowerBound(windowEnd);
        leftCursorIndex = start;
        cursorIndex = end;
        active.clear();
        pendingCursorLoad.clear();
        pendingCursorLoadOrder.clear();
        deferredVerticalLoad.clear();
        for (int i = start; i < end; i++) {
            trySpawn(i);
        }
        // ROM parity: do NOT clear destroyedInWindow on refresh (see update()).
    }

    private void spawnBackwardNonCounter(int cameraX) {
        // S3K loc_1B864 and S2 ObjectsManager_GoingBackward subtract $80 from the new coarse X
        // and skip the back cursor on the borrow (sonic3k.asm:37644-37645, s2.asm:33051-33052),
        // so a backward pass into the first chunk loads nothing, however far it jumped.
        if (rawLeftLoadEdge(cameraX) < 0) {
            return;
        }
        int windowStart = getWindowStart(cameraX);
        while (leftCursorIndex > 0) {
            ObjectSpawn previous = spawns.get(leftCursorIndex - 1);
            // ROM loc_1B892 stops when the left edge is greater than or
            // equal to the previous object's X.
            if (windowStart >= previous.x()) {
                break;
            }
            if (!trySpawn(leftCursorIndex - 1, inlineCallback)) break;
            leftCursorIndex--;
        }
    }

    private void trimRightNonCounter(int cameraX) {
        int windowEnd = getWindowEnd(cameraX);
        while (cursorIndex > leftCursorIndex) {
            ObjectSpawn previous = spawns.get(cursorIndex - 1);
            // ROM loc_1B8BC retreats the front pointer while entries are
            // at or beyond the strict right edge.
            if (previous.x() < windowEnd) {
                break;
            }
            cursorIndex--;
            active.remove(previous);
            dormant.clear(cursorIndex);
            removePendingCursorLoad(cursorIndex);
            deferredVerticalLoad.clear(cursorIndex);
        }
        // ROM parity: do NOT clear destroyedInWindow here (see update()).
    }

    private void trySpawn(int index) {
        trySpawn(index, null);
    }

    private boolean trySpawn(int index, SpawnCallback callback) {
        ObjectSpawn spawn = spawns.get(index);
        // Clear dormant: this spawn is being re-considered by the non-counter
        // placement (spawnForward advancing the cursor, refreshWindow rebuilding
        // the active set, or extendForPostCamera extending to post-camera chunk).
        // ROM parity: S2/S3K's ObjectsManager_Main clears `bit #7 of Obj_respawn_data`
        // on unload (MarkObjGone_P1), so the next ObjPosLoad scan can re-create
        // the object. This mirrors the dormant.clear() calls in the counter-based
        // cursor entry helpers (spawnForwardEntry at line ~2541, spawnBackwardCountered
        // at line ~2614, trimLeftCountered at line ~2596, trimRightCountered at line ~2679).
        dormant.clear(index);
        if (remembered.get(index) && !stayActive.get(index)) {
            return true;
        }
        // Don't respawn if destroyed while still in the window
        if (destroyedInWindow.get(index)) {
            return true;
        }
        active.add(spawn);
        queueCursorLoad(index);
        if (callback != null) {
            boolean created = callback.tryCreate(spawn, -1);
            if (!created && loadsStoredEntriesInline()) {
                // ChkLoadObj sets the saved bit before allocation (s2.asm:33598-33610).
                // .fullSST restores the backward index, so the retry sees that
                // same bit (s2.asm:33064-33079). ObjectsManager_GoingForward
                // retains its increment (s2.asm:33111-33120): do not suppress
                // this entry on forward retry using the previous index's bit.
                active.remove(spawn);
                if (lastScrollBackward && spawn.respawnTracked()) remembered.set(index);
                return false;
            }
            if (twoAxisCursorPlacement) {
                // Post-camera extension may see an S3K entry before it is
                // vertically loadable. ROM loc_1BA92 falls through without
                // setting the respawn bit or preserving X-pass priority; the
                // later loc_1B982 Y-camera pass scans the cursor-passed range
                // in object-list order (docs/skdisasm/sonic3k.asm:37763-37802).
                removePendingCursorLoad(index);
                if (created) {
                    deferredVerticalLoad.clear(index);
                } else {
                    deferredVerticalLoad.set(index);
                }
            }
        }
        return true;
    }

    private void queueCursorLoad(int index) {
        if (!twoAxisCursorPlacement || pendingCursorLoad.get(index)) {
            return;
        }
        pendingCursorLoad.set(index);
        pendingCursorLoadOrder.add(index);
    }

    /**
     * Exposes the queued S3K X-cursor loads in queue order. Returns a reused
     * scratch list valid only until the next call: the sole consumer
     * ({@code ObjectManager.syncActiveSpawnsLoad}) iterates it synchronously
     * and must not retain the reference. Cursor ownership is retained until the
     * consumer reports a terminal construction outcome. In particular,
     * FindFreeObj failure must leave the entry pending for the next loader pass
     * instead of advancing past it permanently.
     */
    List<ObjectSpawn> pendingCursorLoadSpawns() {
        drainedCursorLoadScratch.clear();
        for (int i = 0; i < pendingCursorLoadOrder.size(); i++) {
            int index = pendingCursorLoadOrder.get(i);
            if (index >= 0 && index < spawns.size() && pendingCursorLoad.get(index)) {
                drainedCursorLoadScratch.add(spawns.get(index));
            }
        }
        return drainedCursorLoadScratch;
    }

    void completePendingCursorLoad(ObjectSpawn spawn) {
        if (spawn == null) {
            return;
        }
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            pendingCursorLoad.clear(index);
        }
    }

    /** True once per X-cursor loader pass; see {@link #cursorLoadPassPending}. */
    boolean consumeCursorLoadPass() {
        boolean pass = cursorLoadPassPending;
        cursorLoadPassPending = false;
        return pass;
    }

    boolean isPendingCursorLoad(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        return index >= 0 && pendingCursorLoad.get(index);
    }

    void finishPendingCursorLoadBatch() {
        pendingCursorLoadOrder.removeIf(index -> index < 0
                || index >= spawns.size()
                || !pendingCursorLoad.get(index));
    }

    private void removePendingCursorLoad(int index) {
        pendingCursorLoad.clear(index);
        for (int i = pendingCursorLoadOrder.size() - 1; i >= 0; i--) {
            if (pendingCursorLoadOrder.get(i) == index) pendingCursorLoadOrder.remove(i);
        }
    }

    List<ObjectSpawn> twoAxisYPassSpawns() {
        ArrayList<ObjectSpawn> result = new ArrayList<>();
        // loc_1B982 / loc_1B9A4 (sonic3k.asm:37763-37811) scans the
        // held layout range with the independently held backward ORT cursor.
        for (int index = leftCursorIndex; index < cursorIndex && index < spawns.size(); index++) {
            // The load helper reads the live byte at this entry's actual
            // service boundary; enumerating candidates must not pre-read it.
            if (index >= 0) result.add(spawns.get(index));
        }
        return result;
    }

    void markDeferredVerticalLoad(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            deferredVerticalLoad.set(index);
        }
    }

    void clearDeferredVerticalLoad(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            deferredVerticalLoad.clear(index);
        }
    }

    private void clearCursorLoadState(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        if (index >= 0) {
            removePendingCursorLoad(index);
            deferredVerticalLoad.clear(index);
        }
    }

    // ================================================================
    // S1 counter-based respawn methods
    // ================================================================

    /**
     * Forward scan with counters (ROM: loc_D9F6 forward path, loc_DA02 loop).
     * Advances the right cursor to the configured forward edge, spawning
     * new objects entering from the right.
     */
    private void spawnForwardCountered(int oplChunk) {
        int windowEnd = getWindowEnd(oplChunk);
        while (cursorIndex < spawns.size()
                && spawns.get(cursorIndex).x() < windowEnd) {
            if (!spawnForwardEntry(cursorIndex)) {
                break;
            }
            cursorIndex++;
        }
    }

    boolean isBetweenLoadCursors(ObjectSpawn spawn) {
        int index = getSpawnIndex(spawn);
        return index >= leftCursorIndex && index < cursorIndex;
    }

    /**
     * Helper: process one entry during forward scan.
     * ROM: assigns d2 = fwdCounter, then fwdCounter++ for respawn-tracked.
     */
    private boolean spawnForwardEntry(int index) {
        // Clear dormant: the cursor is re-scanning this position, matching
        // ROM behavior where ObjPosLoad re-processes the spawn entry.
        dormant.clear(index);
        ObjectSpawn spawn = spawns.get(index);
        if (spawn.respawnTracked()) {
            // ROM: OPL_MovedRight increments the forward respawn counter
            // before OPL_SpawnObj tests/skips the remembered object
            // (docs/s1disasm/_inc/ObjPosLoad.asm:195-203).
            int counter = fwdCounter & 0xFF;
            fwdCounter = (fwdCounter + 1) & 0xFF;
            boolean canContinue = trySpawnCountered(index, counter);
            // SpawnObjects_Forward (Level/Object Spawner.asm:198-204) also
            // rewinds the saved-flags counter before parking on the failed entry.
            if (!canContinue && failedSpawnUnmarksEntry) fwdCounter = counter;
            return canContinue;
        } else {
            // Non-tracked objects always spawn (ROM: loc_DA3C bpl → OPL_MakeItem)
            if (!(remembered.get(index) && !stayActive.get(index))
                    && !destroyedInWindow.get(index)) {
                active.add(spawn);
                if (inlineCallback != null) {
                    boolean created = inlineCallback.tryCreate(spawn, -1);
                    if (!created) {
                        active.remove(spawn);
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Left cursor trim during forward movement (ROM: loc_DA24 loop).
     * Advances left cursor past objects that have left the window from
     * the left side, incrementing bwdCounter for respawn-tracked entries.
     * <p>
     * ROM parity: loc_DA24 ONLY advances the cursor and increments
     * bwdCounter. It does NOT destroy or unload the loaded objects.
     * Objects remain alive in the SST until they self-destruct via
     * their own out_of_range check in ExecuteObjects.
     * <p>
     * This is critical for moving objects (e.g. Batbrains) whose current
     * position (obX) differs from their spawn position. The engine's
     * cursor trim uses the spawn X, but the ROM's out_of_range uses the
     * object's current position. If a Batbrain has flown toward Sonic,
     * its current position may still be in range even though its spawn
     * position has passed the cursor boundary. Removing from active here
     * would prematurely unload the Batbrain.
     */
    private void trimLeftCountered(int oplChunk) {
        int leftEdge = oplChunk - UNLOAD_BEHIND;
        if (leftEdge <= 0) return;
        // ROM: `cmp.w (a0),d6; bls.s stop` → continues when leftEdge > entry.x
        while (leftCursorIndex < spawns.size()
                && spawns.get(leftCursorIndex).x() < leftEdge) {
            ObjectSpawn spawn = spawns.get(leftCursorIndex);
            if (spawn.respawnTracked()) {
                bwdCounter = (bwdCounter + 1) & 0xFF;
            }
            // ROM: loc_DA24 only advances cursor and bwdCounter.
            // Do NOT remove from active — objects stay alive until out_of_range.
            // ROM parity: destroyedInWindow models bit 7 of v_objstate /
            // objState[], which RememberState (sub RememberState.asm:14)
            // clears only via Sprite_OnScreen_Test on a LIVE object's
            // offscreen check. Cursor advancement past a destroyed badnik
            // must NOT clear the bit; ROM keeps it set permanently after
            // a player kill.
            // ROM: loc_DA24 (OPL_MovedRight's .loop_find_left) only walks the
            // left pointer forward; it never calls OPL_SpawnObj. An entry the
            // right-moving cursor leaves behind cannot be re-created until a
            // leftward pass (loc_D9A6) actually scans back over it, and that
            // path clears dormant itself. Clearing dormant here re-armed the
            // entry for engine-side materialization while both cursors were
            // already past it (SLZ1 f2522: a fresh Orbinaut for the 0xB90
            // layout entry appeared in the slot the 0xB90 staircase had just
            // freed, which ROM leaves empty).
            leftCursorIndex++;
        }
    }

    /**
     * Backward scan with counters (ROM: loc_D9A6 loop).
     * Retreats the left cursor to spawn objects entering the window
     * from the left as the camera scrolls backward.
     */
    private void spawnBackwardCountered(int oplChunk) {
        // OPL_MovedLeft (_inc/ObjPosLoad.asm:123-131) skips only this scan on
        // borrow. The cursor never crosses X = 0, even with a live unflagged entry.
        if (oplChunk < UNLOAD_BEHIND) return;
        int leftEdge = oplChunk - UNLOAD_BEHIND;
        // ROM: `cmp.w -6(a0),d6; bge.s stop` → continues when leftEdge < prev.x
        while (leftCursorIndex > 0) {
            ObjectSpawn prev = spawns.get(leftCursorIndex - 1);
            if (leftEdge >= prev.x()) break;
            // Retreat cursor
            leftCursorIndex--;
            dormant.clear(leftCursorIndex); // cursor re-processing this entry
            if (prev.respawnTracked()) {
                bwdCounter = (bwdCounter - 1) & 0xFF;
                int counter = bwdCounter & 0xFF;
                boolean canContinue = trySpawnCountered(leftCursorIndex, counter);
                if (!canContinue) {
                    // ROM: loc_D9C6 — FindFreeObj failure undoes the cursor
                    // retreat and the counter decrement, then stops the scan.
                    // A bset/remember skip returns success from OPL_SpawnObj
                    // and continues; trySpawnCountered returns false only for
                    // the FindFreeObj-equivalent callback failure.
                    bwdCounter = (bwdCounter + 1) & 0xFF;
                    leftCursorIndex++;
                    break;
                }
            } else {
                if (!(remembered.get(leftCursorIndex) && !stayActive.get(leftCursorIndex))
                        && !destroyedInWindow.get(leftCursorIndex)) {
                    active.add(prev);
                    if (inlineCallback != null) {
                        boolean created = inlineCallback.tryCreate(prev, -1);
                        if (!created) {
                            active.remove(prev);
                            leftCursorIndex++;
                            break;
                        }
                    }
                }
            }
        }
    }

    /**
     * Right cursor trim during backward movement (ROM: loc_D9DE loop).
     * Retreats the right cursor past objects that have left the window
     * from the right side, decrementing fwdCounter for respawn-tracked.
     * <p>
     * ROM parity: loc_D9DE ONLY retreats the cursor and adjusts fwdCounter.
     * It does NOT destroy or unload the objects. The loaded ring/object
     * instances remain alive in the SST and continue executing during
     * ExecuteObjects until they self-destruct via their own out_of_range
     * check (e.g., Ring_Animate → out_of_range → Ring_Delete).
     * <p>
     * Retreat changes cursor accounting only. Retained instances stay active
     * until execution-time object/manager lifetime checks unload them. Removing
     * them here would free SST slots before the native execution boundary and
     * change subsequent slot allocation.
     */
    private void trimRightCountered(int oplChunk) {
        int rightEdge = getWindowEnd(oplChunk);
        // ROM: `cmp.w -6(a0),d6; bgt.s stop` → continues when rightEdge <= prev.x
        while (cursorIndex > 0) {
            ObjectSpawn prev = spawns.get(cursorIndex - 1);
            if (rightEdge > prev.x()) break;
            // Retreat cursor
            cursorIndex--;
            if (prev.respawnTracked()) {
                fwdCounter = (fwdCounter - 1) & 0xFF;
            }
            // ROM: loc_D9DE only retreats cursor and fwdCounter.
            // Do NOT remove from active — objects stay alive until out_of_range.
            // ROM parity: destroyedInWindow models bit 7 of v_objstate /
            // objState[], which RememberState clears only via
            // Sprite_OnScreen_Test on a LIVE object's offscreen check.
            // Cursor retreat past a destroyed badnik must NOT clear the
            // bit; ROM keeps it set permanently after a kill.
            // ROM: loc_D9DE (OPL_MovedLeft's .loop_find_right) only retreats the
            // right pointer; it never calls OPL_SpawnObj. Re-arming happens on
            // the next rightward scan (loc_DA02 -> spawnForwardEntry), which
            // clears dormant itself. See the note in trimLeftCountered.
        }
    }

    /**
     * Counter-aware spawn check (ROM: loc_DA3C with REV01 bset bug).
     * <p>
     * The ROM uses {@code bset #7,2(a2,d2.w)} which both TESTS and SETS
     * bit 7 in a single instruction. This means the first load sets the bit
     * as a side effect. If a later spawn attempt reuses the same counter
     * value (due to counter wrapping or camera backtracking through a
     * different object set), the bit is already set and the spawn is blocked.
     * <p>
     * This is the REV01 "remember sprite" bug documented at:
     * https://info.sonicretro.org/SCHG_How-to:Fix_a_remember_sprite_related_bug
     *
     * @param index   spawn list index
     * @param counter counter value (d2 register in ROM)
     * @return true if the object was added to the active set
     */
    private boolean trySpawnCountered(int index, int counter) {
        if (stageplayActivation != null) stageplayActivation.checkCounter(index, counter & 0xFF);
        ObjectSpawn spawn = spawns.get(index);
        if (remembered.get(index) && !stayActive.get(index)) {
            return true;
        }
        // FLAG: FixBugs (docs/s1disasm/sonic.asm:20 -- 0 in the shipped ROM).
        // ENGINE IMPLEMENTS: the shipped (FixBugs = 0) branch of OPL_SpawnObj --
        // `bset #7,2(a2,d2.w)` TESTS AND SETS in one instruction, so a remembered
        // entry is marked the first time it is merely scanned, not when it is
        // actually destroyed. That is the "remember sprite" bug: such an entry
        // never reloads once the cursor has passed it. The paired FixBugs = 1
        // corrections (btst-only here, `bset` moved into OPL_MakeItem, and a
        // `subq.b #1,(a2)` counter roll-back when the scan loop overshoots) are
        // deliberately NOT implemented -- see docs/s1disasm/_inc/ObjPosLoad.asm:
        // 203-209, 260-266, 287-291.
        // ROM: bset #7,2(a2,d2.w) — test AND set bit 7
        boolean wasSet = (objState[counter & 0xFF] & 0x80) != 0;
        objState[counter & 0xFF] |= 0x80; // Side effect: always sets bit
        if (wasSet) {
            return true; // Bit was already set → skip, but scan continues
        }
        if (destroyedInWindow.get(index)) {
            return true;
        }
        spawnToCounter.put(spawn, counter & 0xFF);
        active.add(spawn);
        // ROM parity: inline instance creation during cursor scan.
        // This eliminates the 1-frame pipeline delay between cursor
        // advancement (placement.update) and instance creation (syncActiveSpawnsLoad).
        if (inlineCallback != null) {
            boolean created = inlineCallback.tryCreate(spawn, counter & 0xFF);
            if (!created) {
                active.remove(spawn);
                spawnToCounter.remove(spawn);
                if (failedSpawnUnmarksEntry) objState[counter & 0xFF] &= ~0x80;
                return false;
            }
        }
        return true;
    }

    /**
     * Clears the objState bit for a normally-unloaded spawn.
     * ROM equivalent: RememberState's {@code bclr #7,2(a2,d0.w)}.
     * Called when an object leaves the camera window (not when destroyed).
     * The spawn-to-counter association is deliberately preserved while the
     * spawn remains between the placement cursors, so a same-window reload can
     * still write the correct obRespawnNo value.
     */
    void clearCounterForSpawn(ObjectSpawn spawn) {
        Integer counter = spawnToCounter.get(spawn);
        if (counter != null) {
            objState[counter] &= ~0x80;
            if (twoAxisCursorPlacement && !nativeUpfrontActive) destroyedInWindow.clear(counter);
        }
    }

    /**
     * Forgets the spawn-to-counter association without clearing bit 7.
     * ROM equivalent: object tails that call {@code DeleteObject} directly
     * instead of {@code RememberState}; their respawn-table bit remains set.
     */
    void forgetCounterForSpawn(ObjectSpawn spawn) {
        spawnToCounter.remove(spawn);
    }

    boolean isCounterStateBitSet(ObjectSpawn spawn, int bit) {
        // Two-axis placement owns one respawn byte per layout entry, not an
        // S1 rolling counter. Lower bits survive ordinary culling and rewind.
        if (!nativeUpfrontActive && twoAxisCursorPlacement && bit >= 0 && bit < 7) {
            int index = respawnStateIndex(spawn);
            return index >= 0 && (objState[index] & (1 << bit)) != 0;
        }
        Integer counter = spawnToCounter.get(spawn);
        if (counter == null || bit < 0 || bit > 7) {
            return false;
        }
        return (objState[counter] & (1 << bit)) != 0;
    }

    void setCounterStateBit(ObjectSpawn spawn, int bit) {
        if (!nativeUpfrontActive && twoAxisCursorPlacement && bit >= 0 && bit < 7) {
            int index = respawnStateIndex(spawn);
            if (index >= 0) objState[index] |= 1 << bit;
            return;
        }
        Integer counter = spawnToCounter.get(spawn);
        if (counter != null && bit >= 0 && bit <= 7) {
            objState[counter] |= 1 << bit;
        }
    }

    /**
     * Returns the counter value assigned to a spawn during loading,
     * or -1 if not tracked. Used by ObjectManager to set respawnStateIndex.
     */
    int getCounterForSpawn(ObjectSpawn spawn) {
        Integer counter = spawnToCounter.get(spawn);
        return counter != null ? counter : -1;
    }

    boolean isCounterBasedRespawn() {
        return counterBasedRespawn;
    }

    boolean usesExecThenLoadPlacement() {
        return execThenLoadPlacement;
    }

    /**
     * ROM parity: true when the last chunk transition was leftward (backward).
     * Used by syncActiveSpawnsLoad to sort new spawns in descending X order,
     * matching ObjPosLoad/ObjectManager backward scan direction (a0 -= 6).
     */
    boolean isLastScrollBackward() {
        return lastScrollBackward;
    }

    // Diagnostic accessors for cursor state comparison
    int getCursorIndex() { return cursorIndex; }
    int getLeftCursorIndex() { return leftCursorIndex; }
    int getFwdCounter() { return fwdCounter; }
    int getBwdCounter() { return bwdCounter; }
    int getLastCameraChunk() { return lastCameraChunk; }

    private int toCoarseChunk(int cameraX) {
        return cameraX & CHUNK_MASK;
    }

    /**
     * Extend the active set for spawns visible with the post-camera position.
     * <p>
     * When the post-camera X is in a different chunk than the last processed
     * chunk, scans spawns in the gap exposed by the camera step and adds
     * eligible ones to the active set. Forward scans use the old/new right
     * edges; backward scans use the old/new left edges and descend through the
     * placement list, matching the ROM's right-to-left backward ObjPosLoad pass.
     * <p>
     * Counter-based and stored inline loaders commit the cursor in this pass:
     * assigning the same counter or allocating a live copy twice is observable.
     * Other loaders retain the gap scan and advance in the primary pass.
     */
    void extendForPostCamera(int postCameraX, SpawnCallback callback) {
        if (counterBasedRespawn || loadsStoredEntriesInline()) {
            updateAndLoad(postCameraX, callback);
            return;
        }
        extendForPostCamera(postCameraX, callback, false);
    }

    void extendForPostCamera(int postCameraX) {
        extendForPostCamera(postCameraX, null, true);
    }

    private void extendForPostCamera(int postCameraX, SpawnCallback callback, boolean legacyNoCreate) {
        if (counterBasedRespawn) {
            update(postCameraX);
            return;
        }
        int postChunk = toCoarseChunk(postCameraX);
        if (postChunk == lastCameraChunk) {
            return; // Camera didn't cross a chunk boundary
        }
        boolean storedLayout = usesStoredOrder();
        if (postChunk > lastCameraChunk) {
            int oldWindowEnd = getWindowEnd(lastCameraX);
            int newWindowEnd = getWindowEnd(postCameraX);
            for (int i = cursorIndex; i < spawns.size(); i++) {
                int sx = spawns.get(i).x();
                if (sx >= newWindowEnd) {
                    break;
                }
                // On a stored layout the cursor can still be behind a blocker.
                // Visit every eligible record after it, even below the previous edge.
                if (storedLayout || sx >= oldWindowEnd) {
                    if (legacyNoCreate) {
                        trySpawn(i);
                    } else {
                        trySpawn(i, callback);
                    }
                }
            }
        } else {
            if (storedLayout && rawLeftLoadEdge(postCameraX) < 0) {
                return;
            }
            int oldWindowStart = getWindowStart(lastCameraX);
            int newWindowStart = getWindowStart(postCameraX);
            for (int i = leftCursorIndex - 1; i >= 0; i--) {
                int sx = spawns.get(i).x();
                if (sx <= newWindowStart) {
                    break;
                }
                // The first backward pass stops on equality, so the catch-up
                // gap includes objects exactly on the previous left edge.
                if (storedLayout || sx <= oldWindowStart) {
                    if (legacyNoCreate) {
                        trySpawn(i);
                    } else {
                        trySpawn(i, callback);
                    }
                }
            }
        }
    }

    /**
     * Returns true if the given spawn index has the destroyedInWindow latch set.
     */
    boolean isDestroyedInWindow(int index) {
        return index >= 0 && destroyedInWindow.get(index);
    }


    /** Extra performer windows share native SST admission without moving the camera cursors. */
    void activateStageplayWindows(List<ObjectSpawn> sourceSpawns, Set<ObjectSpawn> active,
            Camera camera, java.util.function.Predicate<ObjectSpawn> allows,
            java.util.function.BooleanSupplier hasFreeSlot,
            java.util.function.Predicate<ObjectSpawn> load) {
        if (stageplayActivation == null) return;
        var considered = new java.util.HashSet<Integer>();
        for (var spawn : sourceSpawns) {
            int index = getSpawnIndex(spawn);
            if (!stageplayActivation.loads(spawn)) continue;
            considered.add(index);
            boolean entered = stageplayActivation.entered(index);
            if (!allows.test(spawn) || active.contains(spawn) || isDestroyedInWindow(index)) continue;
            // Keep original-window timing native. Supplemental windows only fill its gaps.
            if (camera != null && spawn.x() >= camera.getX() - 128
                    && spawn.x() < camera.getX() + camera.getWidth() + 320
                    && isNonCounterSpawnVerticallyEligible(spawn, camera.getY(), camera.getMinY(),
                            camera.isVerticalWrapEnabled() ? camera.getVerticalWrapRange() : 0)) continue;
            if (!admitStageplayPlacement(spawn, entered)) continue;
            if (!hasFreeSlot.getAsBoolean()) throw new IllegalStateException(
                    "Stageplay ensemble exceeds the native object slot budget near layout "
                            + spawn.layoutIndex() + "; clear objects, reduce the cast or split the shot");
            load.test(spawn);
        }
        stageplayActivation.considered(considered);
    }

}

