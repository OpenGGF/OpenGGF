package com.openggf.level.objects;

import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.AttractedRingTouchEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

final class ObjectCollisionResponseList {
    private final int maxEntries;

    ObjectCollisionResponseList() {
        this(ObjectSlotCapacityPolicy.NATIVE_TOUCH_ENTRIES);
    }

    ObjectCollisionResponseList(int maxEntries) {
        this.maxEntries = maxEntries;
    }

    private void checkCapacity(int objects, int rings) {
        if (objects + rings > maxEntries) {
            throw new IllegalArgumentException("Collision response pointer list exceeds level capacity");
        }
    }

    private final List<ObjectInstance> previousObjects = new ArrayList<>();
    private final List<ObjectInstance> currentObjects = new ArrayList<>();
    // Capture RAM addresses at publication, before Java deletion can detach an
    // owner's slot. Empty addresses still occupy native list capacity.
    private final List<Integer> previousSlots = new ArrayList<>();
    private final List<Integer> currentSlots = new ArrayList<>();
    private final List<AttractedRingTouchEntry> previousRings = new ArrayList<>();
    private final List<AttractedRingTouchEntry> currentRings = new ArrayList<>();
    private IntFunction<ObjectInstance> nativePointerResolver;
    // Every entry is an SST address: an eligible publisher must own a slot.
    private boolean slotAddressedEntries;
    private boolean nativeSlotsAuthoritative;
    private final List<ObjectRefId> restoredPreviousOrder = new ArrayList<>();
    private final List<ObjectRefId> restoredCurrentOrder = new ArrayList<>();
    private List<AttractedRingTouchEntry> restoredPreviousRings = List.of();
    private List<AttractedRingTouchEntry> restoredCurrentRings = List.of();
    private final Map<ObjectRefId, ObjectInstance> restoredObjects = new HashMap<>();
    private boolean usePrevious;
    private int currentBuildCursor;
    private ObjectManagerSnapshot.CollisionBuildStage buildStage =
            ObjectManagerSnapshot.CollisionBuildStage.IDLE;

    void setUsePrevious(boolean usePrevious) {
        this.usePrevious = usePrevious;
    }

    boolean usesPrevious() {
        return usePrevious;
    }

    List<ObjectInstance> touchResponseObjects(List<ObjectInstance> currentObjects) {
        return usePrevious ? playerReadView() : currentObjects;
    }

    private ObjectCallbackRouter eligibilityCallbacks;

    void freezePreviousReadView() {
        usePrevious = true;
        buildStage = ObjectManagerSnapshot.CollisionBuildStage.PREVIOUS_READ_FROZEN;
    }

    void resetCurrentBuild() {
        currentObjects.clear();
        currentSlots.clear();
        currentRings.clear();
        restoredCurrentOrder.clear();
        restoredCurrentRings = List.of();
        currentBuildCursor = 0;
        buildStage = ObjectManagerSnapshot.CollisionBuildStage.CURRENT_BUILD_RESET;
    }

    void abortCurrentBuild() {
        // The dispatch scope is closed by the caller, but the partially built ROM
        // list remains represented runtime state. Rewind may capture this seam and
        // must retain both its ordered ids and its build cursor/stage.
    }

    void markDynamicBuildComplete() {
        buildStage = ObjectManagerSnapshot.CollisionBuildStage.DYNAMIC_BUILD_COMPLETE;
    }

    void addToCurrentBuild(ObjectInstance instance) {
        addToCurrentBuild(instance, eligibilityCallbacks);
    }

    void addToCurrentBuild(ObjectInstance instance, ObjectCallbackRouter callbacks) {
        if (isEligible(instance, callbacks) && currentSlots.size() + currentRings.size() < maxEntries) {
            int slot = addressOf(instance, callbacks);
            currentObjects.add(instance);
            currentSlots.add(slot);
            advanceBuildCursor();
        }
    }

    /**
     * A routine that replaced its own SST's code mid-dispatch still reaches its
     * original tail, which adds the SST whatever now runs in it; the
     * replacement's own publication rule does not apply to that word.
     */
    void addRetypedSstToCurrentBuild(ObjectInstance replacement, ObjectCallbackRouter callbacks) {
        if (replacement instanceof TouchResponseProvider
                && currentSlots.size() + currentRings.size() < maxEntries) {
            currentObjects.add(replacement);
            currentSlots.add(addressOf(replacement, callbacks));
            advanceBuildCursor();
        }
    }

    void addAttractedRingToCurrentBuild(int slot) {
        // Add_SpriteToCollisionResponseList (sonic3k.asm:21236-21246) gives
        // the ring pointer the same capacity and order as ordinary objects.
        if (currentSlots.size() + currentRings.size() < maxEntries) {
            currentRings.add(new AttractedRingTouchEntry(slot, currentSlots.size()));
            advanceBuildCursor();
        }
    }

    private void advanceBuildCursor() {
        currentBuildCursor++;
        buildStage = ObjectManagerSnapshot.CollisionBuildStage.CURRENT_BUILDING;
    }

    void captureCompletedBuild() {
        refreshNativePointerOwners();
        previousSlots.clear();
        previousSlots.addAll(currentSlots);
        nativeSlotsAuthoritative = nativePointerResolver != null;
        previousObjects.clear();
        previousObjects.addAll(currentObjects);
        previousRings.clear();
        previousRings.addAll(currentRings);
        restoredPreviousOrder.clear();
        restoredCurrentOrder.clear();
        restoredPreviousRings = List.of();
        restoredCurrentRings = List.of();
        restoredObjects.clear();
        usePrevious = true;
        buildStage = ObjectManagerSnapshot.CollisionBuildStage.COMPLETED;
    }

    void captureCompletedBuild(List<ObjectInstance> objects) {
        resetCurrentBuild();
        for (ObjectInstance instance : objects) {
            addToCurrentBuild(instance);
        }
        captureCompletedBuild();
    }

    /** Explicit transient admission before the player slot, preserving the relative order of existing entries. */
    boolean admitBeforePlayer(ObjectInstance instance) {
        return admitBeforePlayer(instance, eligibilityCallbacks);
    }

    boolean admitBeforePlayer(ObjectInstance instance, ObjectCallbackRouter callbacks) {
        if (!isEligible(instance, callbacks)
                || previousSlots.size() + previousRings.size() >= maxEntries) return false;
        if (!playerReadView().contains(instance)) {
            int slot = addressOf(instance, callbacks);
            previousObjects.addFirst(instance);
            previousSlots.addFirst(slot);
            previousRings.replaceAll(entry ->
                    new AttractedRingTouchEntry(entry.slot(), entry.precedingObjects() + 1));
        }
        return true;
    }

    void rebindRetainedAddress(int slot, ObjectInstance replacement) {
        // Touch_Loop (sonic3k.asm:20694-20699) dereferences the same SST after
        // its routine changes. Keep each entry's position relative to rings.
        if (nativePointerResolver == null) {
            replaceAtSlot(previousSlots, previousObjects, slot, replacement);
            replaceAtSlot(currentSlots, currentObjects, slot, replacement);
        }
    }

    private static void replaceAtSlot(List<Integer> slots, List<ObjectInstance> objects,
                                      int slot, ObjectInstance replacement) {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i) == slot) {
                objects.set(i, replacement);
            }
        }
    }

    List<ObjectInstance> playerReadView() {
        if (nativePointerResolver != null) project(previousSlots, previousObjects);
        return previousObjects;
    }

    List<ObjectInstance> currentBuildView() {
        if (nativePointerResolver != null) project(currentSlots, currentObjects);
        return currentObjects;
    }

    /**
     * The list being built, in native entry order, as the SST slot each pointer
     * word names; an attracted ring's entry is {@code -1}. Unlike
     * {@link #currentBuildView()}, an entry whose SST was cleared later in the
     * pass stays: the ROM's word still counts toward the list's byte count
     * (Add_SpriteToCollisionResponseList, sonic3k.asm:21236-21246).
     */
    List<Integer> currentBuildEntrySlots() {
        List<Integer> entries = new ArrayList<>(currentSlots.size() + currentRings.size());
        int ring = 0;
        for (int object = 0; object <= currentSlots.size(); object++) {
            while (ring < currentRings.size() && currentRings.get(ring).precedingObjects() == object) {
                entries.add(-1);
                ring++;
            }
            if (object < currentSlots.size()) {
                entries.add(currentSlots.get(object));
            }
        }
        return entries;
    }

    List<AttractedRingTouchEntry> playerRingReadView() {
        return projectRingOrder(previousSlots, previousRings);
    }

    ObjectManagerSnapshot.CollisionResponseState captureRewindState(
            Function<ObjectInstance, ObjectRefId> encoder) {
        if (slotAddressedEntries) {
            // The list holds SST words (Add_SpriteToCollisionResponseList,
            // sonic3k.asm:21236-21246), so a word whose SST was deleted after
            // listing (Sprite_OnScreen_Test, sonic3k.asm:37302-37318) is still
            // an entry. Store the addresses; restore resolves them by slot.
            return new ObjectManagerSnapshot.CollisionResponseState(
                    List.of(), List.of(), usePrevious, currentBuildCursor, buildStage,
                    previousRings, currentRings, previousSlots, currentSlots, true);
        }
        refreshNativePointerOwners();
        return new ObjectManagerSnapshot.CollisionResponseState(
                encode(previousObjects, encoder),
                encode(currentObjects, encoder),
                usePrevious,
                currentBuildCursor,
                buildStage,
                playerRingReadView(),
                projectRingOrder(currentSlots, currentRings));
    }

    void restoreRewindState(
            ObjectManagerSnapshot.CollisionResponseState state,
            Function<ObjectRefId, ObjectInstance> resolver) {
        previousObjects.clear();
        currentObjects.clear();
        previousSlots.clear();
        currentSlots.clear();
        previousRings.clear();
        currentRings.clear();
        nativeSlotsAuthoritative = false;
        restoredPreviousOrder.clear();
        restoredCurrentOrder.clear();
        restoredPreviousRings = List.of();
        restoredCurrentRings = List.of();
        restoredObjects.clear();
        if (state == null) {
            usePrevious = false;
            currentBuildCursor = 0;
            buildStage = ObjectManagerSnapshot.CollisionBuildStage.IDLE;
            return;
        }
        if (state.slotAddressed()) {
            if (!slotAddressedEntries) {
                throw new IllegalStateException("slot-addressed collision list restored without slot resolution");
            }
            checkCapacity(state.previousCollisionSlots().size(), state.previousAttractedRingEntries().size());
            checkCapacity(state.currentCollisionSlots().size(), state.currentAttractedRingEntries().size());
            previousSlots.addAll(state.previousCollisionSlots());
            currentSlots.addAll(state.currentCollisionSlots());
            previousRings.addAll(state.previousAttractedRingEntries());
            currentRings.addAll(state.currentAttractedRingEntries());
            nativeSlotsAuthoritative = true;
            refreshNativePointerOwners();
            usePrevious = state.usePreviousCollisionList();
            currentBuildCursor = state.currentCollisionBuildCursor();
            buildStage = state.collisionBuildStage();
            return;
        }
        restoredPreviousOrder.addAll(state.previousCollisionObjectIds());
        restoredCurrentOrder.addAll(state.currentCollisionBuildObjectIds());
        restoredPreviousRings = state.previousAttractedRingEntries();
        restoredCurrentRings = state.currentAttractedRingEntries();
        resolveKnown(restoredPreviousOrder, resolver);
        resolveKnown(restoredCurrentOrder, resolver);
        rebuildRestoredLists();
        usePrevious = state.usePreviousCollisionList();
        currentBuildCursor = state.currentCollisionBuildCursor();
        buildStage = state.collisionBuildStage();
    }

    void bindRestoredObject(ObjectRefId id, ObjectInstance object) {
        if (id == null || object == null) {
            throw new IllegalArgumentException("restored collision responder identity is required");
        }
        if (nativeSlotsAuthoritative && nativePointerResolver != null) {
            refreshNativePointerOwners();
            return;
        }
        if (restoredPreviousOrder.contains(id) || restoredCurrentOrder.contains(id)) {
            restoredObjects.put(id, object);
            rebuildRestoredLists();
        }
    }

    void captureForNextFrame(List<ObjectInstance> currentObjects) {
        captureForNextFrame(currentObjects, null);
    }

    /**
     * Eligibility asks each object whether it publishes this frame, so creator
     * objects are consulted through the fault router when one is supplied.
     */
    void captureForNextFrame(List<ObjectInstance> currentObjects,
            ObjectCallbackRouter callbacks) {
        captureForNextFrame(currentObjects, List.of(), callbacks);
    }

    void captureForNextFrame(List<ObjectInstance> objects, List<Integer> ringSlots,
            ObjectCallbackRouter callbacks) {
        boolean selectedReadView = usePrevious;
        ObjectCallbackRouter previousRouter = eligibilityCallbacks;
        eligibilityCallbacks = callbacks;
        try {
            resetCurrentBuild();
            int ringIndex = 0;
            for (ObjectInstance instance : objects) {
                if (ringIndex < ringSlots.size()) {
                    int slot = instance instanceof AbstractObjectInstance
                            ? physicalSlot(instance, callbacks) : Integer.MAX_VALUE;
                    while (ringIndex < ringSlots.size()
                            && ringSlots.get(ringIndex) < slot) {
                        addAttractedRingToCurrentBuild(ringSlots.get(ringIndex++));
                    }
                }
                addToCurrentBuild(instance);
            }
            while (ringIndex < ringSlots.size()) {
                addAttractedRingToCurrentBuild(ringSlots.get(ringIndex++));
            }
            captureCompletedBuild();
        } finally {
            eligibilityCallbacks = previousRouter;
        }
        usePrevious = selectedReadView;
    }

    void configureNativePointerProjection(IntFunction<ObjectInstance> resolver) {
        nativePointerResolver = java.util.Objects.requireNonNull(resolver, "native pointer resolver");
    }

    /**
     * Makes every entry the SST address its word names, resolved to the slot's
     * occupant whenever the list is read, as Touch_Loop dereferences each word
     * (sonic3k.asm:20694-20699): a slot freed after listing resolves to nothing,
     * and a reused slot to its new occupant.
     */
    void configureSlotAddressedEntries(ObjectManager manager, IntPredicate processedSlot) {
        configureNativePointerProjection(new SlotOwners(manager, processedSlot));
        slotAddressedEntries = true;
    }

    /** The slot address is stable within one native list read. Its occupant can
     * change before the next read, even between the two players in one frame. */
    private static final class SlotOwners implements IntFunction<ObjectInstance> {
        private final ObjectManager manager;
        private final IntPredicate processedSlot;
        private final ObjectNativeSstOverwrite.OwnerIndex index = new ObjectNativeSstOverwrite.OwnerIndex();

        SlotOwners(ObjectManager manager, IntPredicate processedSlot) {
            this.manager = manager;
            this.processedSlot = processedSlot;
        }

        @Override
        public ObjectInstance apply(int slot) {
            var owner = processedSlot.test(slot) ? manager.currentNativeSstOwner(slot) : null;
            return owner instanceof TouchResponseProvider ? owner : null;
        }

        void project(List<Integer> slots, List<ObjectInstance> objects) {
            var population = manager.population();
            index.rebuild(population.placed.values(), population.dynamic, manager.objectCallbacks());
            try {
                for (int slot : slots) {
                    if (!processedSlot.test(slot)) continue;
                    var owner = index.owner(slot);
                    if (owner instanceof TouchResponseProvider) objects.add(owner);
                }
            } finally {
                index.clear();
            }
        }
    }

    private int addressOf(ObjectInstance instance, ObjectCallbackRouter callbacks) {
        int slot = physicalSlot(instance, callbacks);
        if (slotAddressedEntries && slot < 0) {
            throw new IllegalStateException("collision response publisher has no SST slot: "
                    + instance.getClass().getName());
        }
        return slot;
    }

    void refreshNativePointerOwners() {
        if (nativePointerResolver != null) {
            project(previousSlots, previousObjects);
            project(currentSlots, currentObjects);
        }
    }

    private void project(List<Integer> slots, List<ObjectInstance> objects) {
        objects.clear();
        // With only one or two words the scans are cheap enough to skip building the index.
        if (slots.size() > 2 && nativePointerResolver instanceof SlotOwners owners
                && owners.manager.objectCallbacks().canIndexNativeSlots()) {
            owners.project(slots, objects);
            return;
        }
        for (int slot : slots) {
            ObjectInstance owner = slot < 0 ? null : nativePointerResolver.apply(slot);
            if (owner != null) objects.add(owner);
        }
    }

    private List<AttractedRingTouchEntry> projectRingOrder(
            List<Integer> slots, List<AttractedRingTouchEntry> rings) {
        if (nativePointerResolver == null || rings.isEmpty()) return rings;
        return reindexRingEntries(rings, slots.size(),
                index -> slots.get(index) >= 0 && nativePointerResolver.apply(slots.get(index)) != null);
    }

    private static List<AttractedRingTouchEntry> reindexRingEntries(
            List<AttractedRingTouchEntry> entries, int objectCount,
            IntPredicate hasResolvedOwner) {
        if (entries.isEmpty()) return entries;
        List<AttractedRingTouchEntry> resolved = new ArrayList<>(entries.size());
        int index = 0;
        int preceding = 0;
        for (AttractedRingTouchEntry entry : entries) {
            while (index < Math.min(objectCount, entry.precedingObjects())) {
                if (hasResolvedOwner.test(index++)) preceding++;
            }
            resolved.add(new AttractedRingTouchEntry(entry.slot(), preceding));
        }
        return resolved;
    }

    private int physicalSlot(ObjectInstance instance) {
        return physicalSlot(instance, eligibilityCallbacks);
    }

    private int physicalSlot(ObjectInstance instance, ObjectCallbackRouter callbacks) {
        if (!(instance instanceof AbstractObjectInstance object)) return -1;
        return callbacks != null ? callbacks.slotIndex(object) : object.getSlotIndex();
    }

    Object captureNativePointers() {
        return new State(toArray(previousSlots), toArray(currentSlots),
                previousRings, currentRings);
    }

    void restoreNativePointers(Object snapshot) {
        if (!(snapshot instanceof State state)) {
            throw new IllegalArgumentException("Invalid native collision pointer snapshot");
        }
        if (nativePointerResolver == null) {
            throw new IllegalStateException("Native collision pointer projection is not configured");
        }
        checkCapacity(state.previousSlots.length, state.previousRings.size());
        checkCapacity(state.currentSlots.length, state.currentRings.size());
        previousSlots.clear();
        for (int slot : state.previousSlots) previousSlots.add(slot);
        currentSlots.clear();
        for (int slot : state.currentSlots) currentSlots.add(slot);
        previousRings.clear();
        previousRings.addAll(state.previousRings);
        currentRings.clear();
        currentRings.addAll(state.currentRings);
        // All addresses, including unresolved/empty SSTs, are now authoritative.
        // Later player-bound owner registration resolves by address, not old ids.
        nativeSlotsAuthoritative = true;
        restoredPreviousOrder.clear();
        restoredCurrentOrder.clear();
        restoredPreviousRings = List.of();
        restoredCurrentRings = List.of();
        restoredObjects.clear();
        refreshNativePointerOwners();
    }

    private static int[] toArray(List<Integer> slots) {
        return slots.stream().mapToInt(Integer::intValue).toArray();
    }

    private record State(int[] previousSlots, int[] currentSlots,
            List<AttractedRingTouchEntry> previousRings, List<AttractedRingTouchEntry> currentRings) {
        private State {
            previousSlots = checkedCopy(previousSlots);
            currentSlots = checkedCopy(currentSlots);
            previousRings = List.copyOf(previousRings);
            currentRings = List.copyOf(currentRings);
        }
        private static int[] checkedCopy(int[] slots) {
            java.util.Objects.requireNonNull(slots, "native collision addresses");
            for (int slot : slots) {
                if (slot < -1 || slot > 0xFFFF) {
                    throw new IllegalArgumentException("Invalid native collision SST address");
                }
            }
            return slots.clone();
        }
    }

    private boolean isEligible(ObjectInstance instance) {
        return isEligible(instance, eligibilityCallbacks);
    }

    private boolean isEligible(ObjectInstance instance, ObjectCallbackRouter callbacks) {
        // Add_SpriteToCollisionResponseList has no camera-range gate; the
        // object routine decides whether to publish, and this helper only
        // enforces the level's list capacity (native $7E bytes in ROM mode)
        // (docs/skdisasm/sonic3k.asm:21236-21246).
        if (!(instance instanceof TouchResponseProvider)) {
            return false;
        }
        if (callbacks == null) {
            return !instance.isDestroyed()
                    && instance.publishesTouchResponseListEntryThisFrame();
        }
        return !callbacks.isDestroyed(instance)
                && callbacks.publishesTouchResponse(instance);
    }

    private static List<ObjectRefId> encode(
            List<ObjectInstance> objects,
            Function<ObjectInstance, ObjectRefId> encoder) {
        List<ObjectRefId> ids = new ArrayList<>(objects.size());
        for (ObjectInstance object : objects) {
            ObjectRefId id = encoder.apply(object);
            if (id == null) {
                throw new IllegalStateException(
                        "collision response publisher has no rewind identity: "
                                + object.getClass().getName());
            }
            ids.add(id);
        }
        return ids;
    }

    private void resolveKnown(
            List<ObjectRefId> ids,
            Function<ObjectRefId, ObjectInstance> resolver) {
        for (ObjectRefId id : ids) {
            ObjectInstance object = resolver.apply(id);
            if (object != null) {
                restoredObjects.put(id, object);
            }
        }
    }

    private void rebuildRestoredLists() {
        previousObjects.clear();
        currentObjects.clear();
        previousSlots.clear();
        currentSlots.clear();
        appendResolved(restoredPreviousOrder, previousObjects, previousSlots);
        appendResolved(restoredCurrentOrder, currentObjects, currentSlots);
        previousRings.clear();
        currentRings.clear();
        previousRings.addAll(reindexRingEntries(restoredPreviousRings, restoredPreviousOrder.size(),
                index -> restoredObjects.containsKey(restoredPreviousOrder.get(index))));
        currentRings.addAll(reindexRingEntries(restoredCurrentRings, restoredCurrentOrder.size(),
                index -> restoredObjects.containsKey(restoredCurrentOrder.get(index))));
    }

    private void appendResolved(List<ObjectRefId> order, List<ObjectInstance> target, List<Integer> slots) {
        for (ObjectRefId id : order) {
            ObjectInstance object = restoredObjects.get(id);
            if (object != null) {
                target.add(object);
                slots.add(physicalSlot(object));
            }
        }
    }
}
