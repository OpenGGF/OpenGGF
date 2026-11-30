package com.openggf.level.objects;

import com.openggf.graphics.RenderPriority;
import com.openggf.game.rewind.schema.RewindCaptureContext;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.IdentityHashMap;
import java.util.function.Supplier;
import java.util.function.Function;

/** Session-bound router for creator-owned object callbacks. */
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
        var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
        String owner = owners.get(instance);
        T result = callWithOwner(owner, callback);
        InitialObjectDispatchController.requireCurrent(original);
        return result;
    }

    /** Native reads avoid allocating a bound callback. Creator reads still cross their boundary. */
    int slotIndex(AbstractObjectInstance object) {
        var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
        String owner = owners.get(object);
        int slot = owner == null || boundary == null ? object.getSlotIndex()
                : callWithOwner(owner, object::getSlotIndex);
        InitialObjectDispatchController.requireCurrent(original);
        return slot;
    }

    boolean isDestroyed(ObjectInstance object) {
        var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
        String owner = owners.get(object);
        boolean destroyed = owner == null || boundary == null ? object.isDestroyed()
                : callWithOwner(owner, object::isDestroyed);
        InitialObjectDispatchController.requireCurrent(original);
        return destroyed;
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

    void register(ObjectInstance instance, ObjectSpawn spawn) {
        Objects.requireNonNull(instance, "instance");
        createdOwner.apply(instance);
        String owner = placementOwner(Objects.requireNonNull(spawn, "spawn"),instance);
        if (owner == null) owners.remove(instance);
        else owners.put(instance, owner);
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
        var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
        String previous = currentOwner;
        currentOwner = owner;
        try {
            T instance = owner == null || boundary == null
                    ? factory.get() : boundary.call(owner, factory);
            InitialObjectDispatchController.requireCurrent(original);
            if (instance != null) {
                createdOwner.apply(instance);
                if (owner == null) owners.remove(instance);
                else owners.put(instance, owner);
            }
            return instance;
        } finally {
            currentOwner = previous;
        }
    }

    void registerInherited(ObjectInstance instance) {
        Objects.requireNonNull(instance, "instance");
        String rememberedOwner = createdOwner.apply(instance);
        String owner = currentOwner != null ? currentOwner
                : rememberedOwner != null ? rememberedOwner : scopedOwner.get();
        if (owner != null) owners.put(instance, owner);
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
            var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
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

    void runAndUnregister(ObjectInstance instance, Runnable callback) {
        var original = initialDispatch != null ? initialDispatch.currentReservation() : null;
        try { run(instance, callback); }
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
            String owner = source.owner(instance);
            if (owner != null) owners.put(instance, owner);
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
