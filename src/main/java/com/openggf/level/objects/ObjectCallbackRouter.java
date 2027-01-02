package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.graphics.RenderPriority;
import com.openggf.game.rewind.schema.RewindCaptureContext;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.IdentityHashMap;
import java.util.function.Supplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** Dispatches object callbacks while preserving creator ownership and initial-dispatch lifetime. */
final class ObjectCallbackRouter {
    static {
        if (RenderPriority.MAX - RenderPriority.MIN >= 8) {
            throw new AssertionError("renderBucketKey bucket bits overflow");
        }
    }

    private final InitialObjectDispatchController initialDispatch;
    private final ObjectCallbackBoundary boundary;
    private final HostObjectKeyRegistry hostKeys;
    private final Supplier<String> scopedOwner;
    private final Function<ObjectInstance, String> createdOwner;
    private final ObjectCallbackBoundary.FactoryOrigins factoryOrigins;
    private final IdentityHashMap<ObjectInstance, String> owners = new IdentityHashMap<>();
    private String currentOwner;
    private ObjectInstance[] bucketSnapshotInstances = new ObjectInstance[64];
    private long[] bucketSnapshotKeys = new long[64];
    private int bucketSnapshotCount;

    ObjectCallbackRouter(ObjectRegistry registry) { this(registry, null); }

    ObjectCallbackRouter(ObjectRegistry registry, InitialObjectDispatchController initialDispatch) {
        this.initialDispatch = initialDispatch;
        hostKeys=HostObjectKeyRegistry.trusted(registry);
        Object candidate = registry instanceof Supplier<?> supplier ? supplier.get() : null;
        if (candidate instanceof java.util.Map.Entry<?, ?> entry
                && entry.getKey() instanceof ObjectCallbackBoundary callbackBoundary
                && entry.getValue() instanceof Supplier<?> ownerSupplier) {
            boundary = callbackBoundary;
            factoryOrigins = hostKeys != null && ownerSupplier instanceof ObjectCallbackBoundary.FactoryOrigins origins
                    && origins.getClass().getClassLoader() == getClass().getClassLoader() ? origins : null;
            scopedOwner = () -> (String) ownerSupplier.get();
            createdOwner = entry.getValue() instanceof Function<?, ?> ownerFunction
                    ? instance -> {
                        @SuppressWarnings("unchecked")
                        Function<ObjectInstance, String> lookup =
                                (Function<ObjectInstance, String>) ownerFunction;
                        return lookup.apply(instance);
                    }
                    : instance -> null;
        } else {
            boundary = candidate instanceof ObjectCallbackBoundary callbackBoundary
                    ? callbackBoundary : null;
            factoryOrigins = null;
            scopedOwner = () -> null;
            createdOwner = instance -> null;
        }
    }

    private String placementOwner(ObjectSpawn spawn,ObjectInstance instance) {
        if(hostKeys!=null && hostKeys.hasHostObjectKey(spawn.objectKey())) {
            if(!hostKeys.ownsHostObject(spawn,instance))
                throw new IllegalStateException("Host key object lacks registered engine provenance");
            return null;
        }
        return spawn.ownerModId();
    }

    <T> T call(ObjectInstance instance, Supplier<T> callback) {
        var original = currentReservation();
        String owner = owners.get(instance);
        T result = callWithOwner(owner, callback);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    // Unbound reads for hot scans. Keep each read inside its own reservation and
    // creator boundary, but bind the receiver (and box primitives) only for creators.
    <A, T> T read(ObjectInstance instance, A receiver, Function<A, T> read) {
        var original = currentReservation();
        String owner = boundaryOwner(instance);
        T result = owner == null ? read.apply(receiver)
                : callWithOwner(owner, () -> read.apply(receiver));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    <A> int readInt(ObjectInstance instance, A receiver, ToIntFunction<A> read) {
        var original = currentReservation();
        String owner = boundaryOwner(instance);
        int result = owner == null ? read.applyAsInt(receiver)
                : callWithOwner(owner, () -> read.applyAsInt(receiver));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    <A extends ObjectInstance> boolean test(A instance, Predicate<A> test) {
        var original = currentReservation();
        String owner = boundaryOwner(instance);
        boolean result = owner == null ? test.test(instance)
                : callWithOwner(owner, () -> test.test(instance));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    /** Native reads avoid allocating a bound callback. Creator reads still cross their boundary. */
    int slotIndex(AbstractObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int slot = owner == null ? object.getSlotIndex()
                : callWithOwner(owner, object::getSlotIndex);
        InitialObjectDispatchController.requireCurrent(original);
        return slot;
    }

    // Keep mass retirement on the same callback and reservation boundaries
    // as ordinary placement. Native reads need no per-object bound callback.
    boolean isDestroyedRespawnable(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        boolean result = owner == null ? object.isDestroyedRespawnable()
                : callWithOwner(owner, object::isDestroyedRespawnable);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    boolean removeDestroyed(ObjectManager manager, ObjectInstance object, ObjectSpawn spawn) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        boolean result = owner == null
                ? manager.removeDestroyedSpawn(object, spawn)
                : callWithOwner(owner, () -> manager.removeDestroyedSpawn(object, spawn));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    Object contactOwner(ObjectInstance object, SolidContactMemory contacts) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        Object key = owner == null ? contacts.resolvedOwnerKey(object)
                : callWithOwner(owner, () -> contacts.resolvedOwnerKey(object));
        InitialObjectDispatchController.requireCurrent(original);
        return key;
    }

    boolean isDestroyed(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        boolean destroyed = owner == null ? object.isDestroyed()
                : callWithOwner(owner, object::isDestroyed);
        InitialObjectDispatchController.requireCurrent(original);
        return destroyed;
    }

    // Capture the reservation before dispatch and check it after normal return.
    // A thrown callback keeps its original failure, even if it retired the frame.
    void executeSolid(ObjectExecutionController execution, ObjectInstance object, PlayableEntity player,
            List<? extends PlayableEntity> sidekicks, boolean inlineSolidResolution, boolean postMovement) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        if (owner == null) {
            execution.execute(object, player, sidekicks, inlineSolidResolution, postMovement);
        } else {
            callWithOwner(owner, () -> {
                execution.execute(object, player, sidekicks, inlineSolidResolution, postMovement);
                return null;
            });
        }
        InitialObjectDispatchController.requireCurrent(original);
    }

    void update(ObjectManager manager, ObjectInstance object, PlayableEntity player) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        if (owner == null && factoryOrigins != null && owners.containsKey(object)
                && (currentOwner != null || scopedOwner.get() != null)) {
            // Dispatch of a verified engine object may be nested in a controller callback.
            // Its children belong to that object. A nested creator still enters its own boundary.
            String previous = currentOwner;
            currentOwner = null;
            try {
                com.openggf.ModSubsystem.withoutCreatorOwner(() -> {
                    object.update(manager.vblaCounter(), player);
                    return null;
                });
            } finally {
                currentOwner = previous;
            }
        } else if (owner == null) {
            object.update(manager.vblaCounter(), player);
        } else {
            callWithOwner(owner, () -> {
                object.update(manager.vblaCounter(), player);
                return null;
            });
        }
        InitialObjectDispatchController.requireCurrent(original);
    }

    SolidCheckpointBatch resolveCheckpoint(ObjectSolidContactController contacts, ObjectInstance object,
            PlayableEntity player, List<? extends PlayableEntity> sidekicks, boolean postMovement,
            boolean compatibilityCallbacks, SolidEntryRegisters registers) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        var result = owner == null
                ? contacts.resolveCheckpointBatchInternal(object, player, sidekicks,
                        postMovement, compatibilityCallbacks, registers)
                : callWithOwner(owner, () -> contacts.resolveCheckpointBatchInternal(object, player, sidekicks,
                        postMovement, compatibilityCallbacks, registers));
        return InitialObjectDispatchController.afterCallback(original, result);
    }

    boolean publishesTouchResponse(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        boolean result = owner == null ? object.publishesTouchResponseListEntryThisFrame()
                : callWithOwner(owner, object::publishesTouchResponseListEntryThisFrame);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    SolidExecutionMode solidExecutionMode(ObjectInstance object, SolidObjectProvider provider) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        SolidExecutionMode result = owner == null ? provider.solidExecutionMode()
                : callWithOwner(owner, provider::solidExecutionMode);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    int positionX(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int result = owner == null ? object.getX() : callWithOwner(owner, object::getX);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    int pieceCount(ObjectInstance object, MultiPieceSolidProvider provider) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int result = owner == null ? provider.getPieceCount() : callWithOwner(owner, provider::getPieceCount);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    int pieceX(ObjectInstance object, MultiPieceSolidProvider provider, int piece) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int result = owner == null ? provider.getPieceX(piece)
                : callWithOwner(owner, () -> provider.getPieceX(piece));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    SolidObjectParams solidParams(ObjectInstance object, SolidObjectProvider provider) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        SolidObjectParams result = owner == null ? provider.getSolidParams()
                : callWithOwner(owner, provider::getSolidParams);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    int tailCallD4(ObjectInstance object, SolidObjectProvider provider, int entryX) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int result = owner == null ? provider.tailCallD4(entryX)
                : callWithOwner(owner, () -> provider.tailCallD4(entryX));
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    int executionSlotIndex(AbstractObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        int result = owner == null ? object.getExecutionSlotIndex()
                : callWithOwner(owner, object::getExecutionSlotIndex);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    boolean checksOutOfRangeAfterRoutine(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        boolean result = owner == null ? object.checksOutOfRangeAfterRoutine()
                : callWithOwner(owner, object::checksOutOfRangeAfterRoutine);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    void snapshotPreUpdatePosition(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        if (owner == null) {
            object.snapshotPreUpdatePosition();
        } else {
            callWithOwner(owner, () -> {
                object.snapshotPreUpdatePosition();
                return null;
            });
        }
        InitialObjectDispatchController.requireCurrent(original);
    }

    void snapshotTouchResponseState(ObjectInstance object) {
        var original = currentReservation();
        String owner = boundaryOwner(object);
        if (owner == null) {
            object.snapshotTouchResponseState();
        } else {
            callWithOwner(owner, () -> {
                object.snapshotTouchResponseState();
                return null;
            });
        }
        InitialObjectDispatchController.requireCurrent(original);
    }

    private InitialObjectDispatchController.Reservation currentReservation() {
        return initialDispatch != null ? initialDispatch.currentReservation() : null;
    }

    // A creator or an initial-dispatch callback may change the world while a
    // list is being read. Keep the exact per-entry callback sequence there.
    boolean canIndexNativeSlots() {
        return boundary == null && currentReservation() == null;
    }

    private String boundaryOwner(ObjectInstance object) {
        return boundary != null ? owners.get(object) : null;
    }

    private <T> T callWithOwner(String owner, Supplier<T> callback) {
        if (owner == null || boundary == null) return callback.get();
        String previous = currentOwner;
        currentOwner = owner;
        try { return boundary.call(owner, callback); }
        finally { currentOwner = previous; }
    }

    void run(ObjectInstance instance, Runnable callback) {
        call(instance, () -> { callback.run(); return null; });
    }

    /** A callback whose arguments are passed in, so a non-capturing lambda binds no object. */
    @FunctionalInterface
    interface BoundCallback<A, B> {
        void run(A first, B second, int value);
    }

    /**
     * {@link #run(ObjectInstance, Runnable)} for per-frame passes: native
     * objects run {@code callback} inline with no bound lambda, while creator
     * objects still cross their fault boundary under their owner. The
     * reservation check after normal return is the same.
     */
    <A, B> void run(ObjectInstance instance, A first, B second, int value, BoundCallback<A, B> callback) {
        var original = currentReservation();
        String owner = owners.get(instance);
        if (owner == null || boundary == null) {
            callback.run(first, second, value);
        } else {
            callWithOwner(owner, () -> { callback.run(first, second, value); return null; });
        }
        InitialObjectDispatchController.requireCurrent(original);
    }

    void register(ObjectInstance instance, ObjectSpawn spawn) {
        Objects.requireNonNull(instance, "instance");
        createdOwner.apply(instance);
        String owner = placementOwner(Objects.requireNonNull(spawn, "spawn"),instance);
        registerOrigin(instance, owner);
    }

    <T extends ObjectInstance> T construct(ObjectSpawn spawn, Supplier<T> factory) {
        Objects.requireNonNull(spawn,"spawn");
        boolean host=hostKeys!=null && hostKeys.hasHostObjectKey(spawn.objectKey());
        return construct(host?null:spawn.ownerModId(),()-> {
            T instance=factory.get();
            if(host && instance!=null && !hostKeys.ownsHostObject(spawn,instance))
                throw new IllegalStateException("Host key factory returned an object without engine provenance");
            return instance;
        });
    }

    <T extends ObjectInstance> T construct(String owner, Supplier<T> factory) {
        var original = currentReservation();
        String previous = currentOwner;
        currentOwner = owner;
        try {
            T instance = owner == null || boundary == null
                    ? factory.get() : boundary.call(owner, factory);
            InitialObjectDispatchController.requireCurrent(original);
            if (instance != null) {
                createdOwner.apply(instance);
                registerOrigin(instance, owner);
            }
            return instance;
        } finally {
            currentOwner = previous;
        }
    }

    void registerInherited(ObjectInstance instance) {
        Objects.requireNonNull(instance, "instance");
        if (factoryOrigins != null) {
            var creation = factoryOrigins.takeCreation(instance);
            if (creation != null) {
                registerOrigin(instance, creation.owner());
                return;
            }
            // The slot allocator and the final insertion can both register the same object.
            if (owners.containsKey(instance)) return;
        }
        String rememberedOwner = factoryOrigins == null ? createdOwner.apply(instance) : null;
        String owner = currentOwner != null ? currentOwner
                : rememberedOwner != null ? rememberedOwner : scopedOwner.get();
        if (owner != null || !owners.containsKey(instance)) registerOrigin(instance, owner);
    }

    private void registerOrigin(ObjectInstance instance, String owner) {
        // A present null marks an engine registration. Unregistered receivers still inherit
        // the surrounding callback, as do engine helper objects created directly by mods.
        if (owner != null || (factoryOrigins != null
                && instance.getClass().getClassLoader() == ObjectCallbackRouter.class.getClassLoader())) {
            owners.put(instance, owner);
        } else {
            owners.remove(instance);
        }
    }

    /** Capture before the first unregister; this token never restores registration. */
    RemovalCallback captureRemovalCallback(ObjectInstance receiver) {
        return new RemovalCallback(receiver, owners.get(receiver));
    }

    final class RemovalCallback {
        private final ObjectInstance receiver;
        private final String owner;

        private RemovalCallback(ObjectInstance receiver, String owner) {
            this.receiver = receiver;
            this.owner = owner;
        }

        boolean isFor(ObjectInstance instance) { return receiver == instance; }

        void runRetirement(Runnable callback) {
            var original = currentReservation();
            callWithOwner(owner, () -> { callback.run(); return null; });
            InitialObjectDispatchController.requireCurrent(original);
        }

        void invoke() {
            if (!(receiver instanceof AbstractObjectInstance instance)) return;
            // Only this exact removal receiver may reuse this router's active owner.
            // A second catching boundary would let native full-delete continue to onUnload.
            if (owner != null && owner.equals(currentOwner)) {
                instance.onRemovedFromObjectManager();
            } else {
                callWithOwner(owner, () -> { instance.onRemovedFromObjectManager(); return null; });
            }
        }
    }

    private static final BoundCallback<ObjectInstance, Void> UNLOAD =
            (object, unused, ignored) -> object.onUnload();

    void unloadAndUnregister(ObjectInstance instance) {
        var original = currentReservation();
        try { run(instance, instance, null, 0, UNLOAD); }
        finally { if (original == null || original.ownsManager()) owners.remove(instance); }
    }

    void unregister(ObjectInstance instance) { owners.remove(instance); }

    String owner(ObjectInstance instance) { return owners.get(instance); }

    void registerOwnerIfAbsent(ObjectInstance instance, String owner) {
        if (owner != null) owners.putIfAbsent(instance, owner);
    }

    void unregisterAll(Iterable<? extends ObjectInstance> instances) {
        for (ObjectInstance instance : instances) owners.remove(instance);
    }

    void inheritOwners(ObjectCallbackRouter source, Iterable<? extends ObjectInstance> instances) {
        for (ObjectInstance instance : instances) {
            if (source.owners.containsKey(instance)) registerOrigin(instance, source.owner(instance));
        }
    }

    void clear() {
        owners.clear();
        currentOwner = null;
    }

    long renderBucketKey(ObjectInstance instance) {
        long slot = instance instanceof AbstractObjectInstance object
                ? call(instance, object::getSlotIndex) : Integer.MAX_VALUE;
        int bucket = RenderPriority.clamp(call(instance, instance::getPriorityBucket))
                - RenderPriority.MIN;
        long extra = instance instanceof MultiBucketRenderable parts
                ? call(instance, () -> MultiBucketRenderable.extraBucketSignature(parts)
                        | ((long) MultiBucketRenderable.partSlotSignature(parts) << 16)) : 0L;
        return (extra << 40) | (slot << 8) | (long) (bucket << 1)
                | (call(instance, instance::isHighPriority) ? 1L : 0L);
    }

    void populateRenderBuckets(Collection<? extends ObjectInstance> active,
            Collection<? extends ObjectInstance> dynamic,
            List<ObjectInstance>[] lowPriorityBuckets,
            List<ObjectInstance>[] highPriorityBuckets) {
        for (int i = 0; i < lowPriorityBuckets.length; i++) {
            lowPriorityBuckets[i].clear();
            highPriorityBuckets[i].clear();
        }
        addToRenderBuckets(active, lowPriorityBuckets, highPriorityBuckets);
        addToRenderBuckets(dynamic, lowPriorityBuckets, highPriorityBuckets);

        // ROM parity: lower SST slots render later and therefore in front.
        for (int i = 0; i < lowPriorityBuckets.length; i++) {
            lowPriorityBuckets[i].sort(this::compareRenderSlotsDescending);
            highPriorityBuckets[i].sort(this::compareRenderSlotsDescending);
        }
        captureRenderBucketSnapshot(active, dynamic);
    }

    boolean renderBucketInputsChanged(Collection<? extends ObjectInstance> active,
            Collection<? extends ObjectInstance> dynamic) {
        if (active.size() + dynamic.size() != bucketSnapshotCount) return true;
        int position = 0;
        for (ObjectInstance instance : active) {
            if (renderBucketInputChanged(position++, instance)) return true;
        }
        for (ObjectInstance instance : dynamic) {
            if (renderBucketInputChanged(position++, instance)) return true;
        }
        return position != bucketSnapshotCount;
    }

    private boolean renderBucketInputChanged(int position, ObjectInstance instance) {
        return position >= bucketSnapshotCount
                || bucketSnapshotInstances[position] != instance
                || bucketSnapshotKeys[position] != renderBucketKey(instance);
    }

    private void captureRenderBucketSnapshot(Collection<? extends ObjectInstance> active,
            Collection<? extends ObjectInstance> dynamic) {
        int required = active.size() + dynamic.size();
        if (bucketSnapshotInstances.length < required) {
            int newLength = Math.max(required, bucketSnapshotInstances.length * 2);
            bucketSnapshotInstances = new ObjectInstance[newLength];
            bucketSnapshotKeys = new long[newLength];
        }
        int position = captureRenderBucketSnapshot(active, 0);
        position = captureRenderBucketSnapshot(dynamic, position);
        for (int i = position; i < bucketSnapshotCount; i++) bucketSnapshotInstances[i] = null;
        bucketSnapshotCount = position;
    }

    private int captureRenderBucketSnapshot(Collection<? extends ObjectInstance> instances,
            int position) {
        for (ObjectInstance instance : instances) {
            bucketSnapshotInstances[position] = instance;
            bucketSnapshotKeys[position] = renderBucketKey(instance);
            position++;
        }
        return position;
    }

    private void addToRenderBuckets(Collection<? extends ObjectInstance> instances,
            List<ObjectInstance>[] lowPriorityBuckets,
            List<ObjectInstance>[] highPriorityBuckets) {
        for (ObjectInstance instance : instances) {
            int index = RenderPriority.clamp(call(instance, instance::getPriorityBucket))
                    - RenderPriority.MIN;
            (call(instance, instance::isHighPriority)
                    ? highPriorityBuckets[index] : lowPriorityBuckets[index]).add(instance);
            if (instance instanceof MultiBucketRenderable parts) {
                for (int extra : call(instance, parts::extraRenderBuckets)) {
                    int extraIndex = RenderPriority.clamp(extra) - RenderPriority.MIN;
                    if (extraIndex == index) {
                        continue;
                    }
                    int classes = call(instance, () -> parts.partTilePriorities(extra));
                    if ((classes & MultiBucketRenderable.LOW_PARTS) != 0) {
                        lowPriorityBuckets[extraIndex].add(instance);
                    }
                    if ((classes & MultiBucketRenderable.HIGH_PARTS) != 0) {
                        highPriorityBuckets[extraIndex].add(instance);
                    }
                }
            }
        }
    }

    private int compareRenderSlotsDescending(ObjectInstance first, ObjectInstance second) {
        int firstSlot = first instanceof AbstractObjectInstance object
                ? call(first, object::getSlotIndex) : Integer.MAX_VALUE;
        int secondSlot = second instanceof AbstractObjectInstance object
                ? call(second, object::getSlotIndex) : Integer.MAX_VALUE;
        return Integer.compare(secondSlot, firstSlot);
    }

    PerObjectRewindSnapshot captureRewind(AbstractObjectInstance object, RewindCaptureContext context) {
        return call(object, () -> ObjectRewindTypeSafety.capture(object, context));
    }

    void restoreRewind(AbstractObjectInstance object, PerObjectRewindSnapshot snapshot,
            RewindCaptureContext context) {
        run(object, () -> ObjectRewindTypeSafety.restore(object, snapshot, context));
    }

    String describeCounterBasedUnloadObject(ObjectInstance instance, ObjectSpawn spawn) {
        StringBuilder sb = new StringBuilder("Object out_of_range check failed for ");
        sb.append(instance.getClass().getName());
        if (instance instanceof AbstractObjectInstance aoi) {
            sb.append(" slot=").append(call(instance, aoi::getSlotIndex));
            sb.append(" name=").append(call(instance, aoi::getName));
        }
        sb.append(" managerSpawn=");
        if (spawn == null) {
            sb.append("null");
        } else {
            sb.append(String.format("0x%04X,0x%04X id=0x%02X",
                    spawn.x() & 0xFFFF, spawn.y() & 0xFFFF, spawn.objectId() & 0xFF));
        }
        ObjectSpawn instanceSpawn = call(instance, instance::getSpawn);
        sb.append(" instanceSpawn=");
        if (instanceSpawn == null) {
            sb.append("null");
        } else {
            sb.append(String.format("0x%04X,0x%04X id=0x%02X",
                    instanceSpawn.x() & 0xFFFF, instanceSpawn.y() & 0xFFFF, instanceSpawn.objectId() & 0xFF));
        }
        return sb.toString();
    }

}
