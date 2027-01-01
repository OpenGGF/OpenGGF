package com.openggf.mods.code;

import com.openggf.game.GameServices;
import com.openggf.game.internal.DeferredLevelFixedObjectInstallation;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.level.objects.MutatorPlacementClassifier;
import com.openggf.level.objects.FixedSstSlotSink;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectFactory;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectWindowingStrategy;

import java.util.List;
import java.util.Objects;

/** Routes tagged mod spawns by namespaced key while leaving stock registry behavior untouched. */
public final class ModDecoratedObjectRegistry implements ObjectRegistry, MutatorPlacementClassifier,
        com.openggf.level.objects.PlaneSwitcherSlotPolicy, DeferredLevelFixedObjectInstallation,
        java.util.function.Supplier<Object>, com.openggf.level.objects.HostObjectKeyRegistry, com.openggf.level.metadata.ObjectPropertyProvider, com.openggf.level.metadata.EditorPalettePolicyProvider, com.openggf.level.metadata.ObjectPreviewProvider {
    private final ObjectRegistry base;
    private final ModObjectKeyRegistry modKeys;
    private final java.util.Map<String,String> previewArtKeys;
    private final ModFaultBoundary boundary;
    private final ObjectCallbackOwnerLookup ownerLookup = new ObjectCallbackOwnerLookup();

    public ModDecoratedObjectRegistry(ObjectRegistry base, ModObjectKeyRegistry modKeys) {
        this(base, modKeys, java.util.Map.of(), null);
    }

    public ModDecoratedObjectRegistry(ObjectRegistry base, ModObjectKeyRegistry modKeys,
                                      java.util.Map<String,String> previewArtKeys) {
        this(base, modKeys, previewArtKeys, null);
    }

    ModDecoratedObjectRegistry(ObjectRegistry base, ModObjectKeyRegistry modKeys,
                               java.util.Map<String,String> previewArtKeys,
                               ModFaultBoundary boundary) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(modKeys, "modKeys");
        this.boundary = boundary;
        if (base instanceof ModDecoratedObjectRegistry decorated) {
            this.base = decorated.base;
            this.modKeys = decorated.modKeys.mergedWith(modKeys);
            java.util.LinkedHashMap<String,String> merged=new java.util.LinkedHashMap<>(decorated.previewArtKeys);
            merged.putAll(previewArtKeys);this.previewArtKeys=java.util.Map.copyOf(merged);
        } else {
            this.base = base;
            this.modKeys = modKeys;
            this.previewArtKeys=java.util.Map.copyOf(previewArtKeys);
        }
    }

    @Override
    public ObjectInstance create(ObjectSpawn spawn) {
        Objects.requireNonNull(spawn, "spawn");
        if (spawn.objectKey() == null) {
            if (boundary == null || spawn.ownerModId() != null
                    || base.getClass().getClassLoader() != getClass().getClassLoader()) {
                return base.create(spawn);
            }
            // A creator may ask the native registry to create a stock placement dynamically.
            // Only the trusted factory can establish this origin, never a spawn's claimed ID.
            var instance = OwnerCallbackScope.current() == null ? base.create(spawn)
                    : OwnerCallbackScope.withoutOwner(() -> base.create(spawn));
            return instance != null && instance.getClass().getClassLoader() == getClass().getClassLoader()
                    ? ownerLookup.remember(null, instance) : instance;
        }
        if(hasHostObjectKey(spawn.objectKey())) return base.create(spawn);
        String owner = spawn.ownerModId();
        ObjectFactory factory = modKeys.requireFactory(owner, spawn.objectKey());
        if (boundary == null) return factory.create(spawn, this);
        return boundary.call(owner, () -> ownerLookup.remember(owner, factory.create(spawn, this)));
    }

    @Override public boolean isPaletteCellEditable(int line, int color) {
        return base instanceof com.openggf.level.metadata.EditorPalettePolicyProvider provider
                && provider.isPaletteCellEditable(line, color);
    }

    @Override public com.openggf.level.metadata.ObjectPropertySchema objectProperties(int stockObjectId) {
        return base instanceof com.openggf.level.metadata.ObjectPropertyProvider provider
                ? provider.objectProperties(stockObjectId) : com.openggf.level.metadata.ObjectPropertySchema.FALLBACK;
    }

    @Override public List<SignPiece> supplySign() {
        return base instanceof MutatorPlacementClassifier classifier ? classifier.supplySign() : List.of();
    }
    @Override public SupplyPlatform supplyPlatform(int zone, int act) {
        return base instanceof MutatorPlacementClassifier classifier ? classifier.supplyPlatform(zone, act) : null;
    }
    @Override public ObjectSpawn supplyMonitor(int x, int y, MonitorContent content) {
        return base instanceof MutatorPlacementClassifier classifier ? classifier.supplyMonitor(x, y, content) : null;
    }
    @Override public MonitorContent monitorContent(ObjectSpawn spawn) {
        return spawn.ownerModId() == null && base instanceof MutatorPlacementClassifier classifier
                ? classifier.monitorContent(spawn) : null;
    }
    @Override public boolean isGoalCapsule(ObjectSpawn spawn) {
        return base instanceof MutatorPlacementClassifier classifier && classifier.isGoalCapsule(spawn);
    }
    @Override public boolean isRingPlacement(ObjectSpawn spawn) {
        return spawn.ownerModId() == null && base instanceof MutatorPlacementClassifier classifier
                && classifier.isRingPlacement(spawn);
    }

    @Override public void reportCoverage(List<ObjectSpawn> spawns) { base.reportCoverage(spawns); }
    @Override public String getPrimaryName(int objectId) { return base.getPrimaryName(objectId); }
    @Override public ObjectSlotLayout objectSlotLayout() { return base.objectSlotLayout(); }
    @Override public ObjectWindowingStrategy objectWindowingStrategy() { return base.objectWindowingStrategy(); }
    @Override public boolean planeSwitcherRequiresObjectSlot(ObjectSpawn spawn) {
        return base instanceof com.openggf.level.objects.PlaneSwitcherSlotPolicy policy
                && policy.planeSwitcherRequiresObjectSlot(spawn);
    }
    /** The stock game's fixed SST occupants (HCZ's water-skim record, MHZ's pollen spawner) still install. */
    @Override public void installFixedSstObjects(int romZoneId, int act, FixedSstSlotSink slots) {
        base.installFixedSstObjects(romZoneId, act, slots);
    }

    // The title-card prefix and the later fixed slots are one installation. A zone
    // and its object factories can come from different patches, so check the
    // effective registry. Keep the existing timing for runs without added zones.
    @Override public boolean defersFixedLevelObjects() {
        return base instanceof DeferredLevelFixedObjectInstallation deferred
                && deferred.defersFixedLevelObjects()
                && GameServices.hasRuntime() && GameServices.module().getZoneRegistry() instanceof ModZoneRegistry;
    }

    @Override public void installDeferredFixedLevelObjects(int romZoneId, int act, FixedSstSlotSink slots) {
        if (base instanceof DeferredLevelFixedObjectInstallation deferred) {
            deferred.installDeferredFixedLevelObjects(romZoneId, act, slots);
        }
    }

    @Override public List<String> getAliases(int objectId) { return base.getAliases(objectId); }
    @Override public boolean hasObjectKey(String objectKey) { return hasHostObjectKey(objectKey) || modKeys.contains(objectKey); }
    @Override public boolean hasHostObjectKey(String key) {
        var authority=com.openggf.level.objects.HostObjectKeyRegistry.trusted(base);
        return authority!=null && authority.hasHostObjectKey(key);
    }
    @Override public boolean ownsHostObject(ObjectSpawn spawn,ObjectInstance instance) {
        var authority=com.openggf.level.objects.HostObjectKeyRegistry.trusted(base);
        return authority!=null && authority.ownsHostObject(spawn,instance);
    }
    @Override public List<String> browsableObjectKeys() {
        var keys=new java.util.LinkedHashSet<String>(base.browsableObjectKeys()); keys.addAll(modKeys.keys());
        return List.copyOf(keys);
    }
    @Override public com.openggf.level.metadata.ObjectPreview objectPreview(ObjectSpawn spawn) {
        if ((spawn.objectKey() == null || hasHostObjectKey(spawn.objectKey()))
                && base instanceof com.openggf.level.metadata.ObjectPreviewProvider provider)
            return provider.objectPreview(spawn);
        var key = spawn.objectKey() == null ? editorPreviewArtKey(spawn.objectId()) : editorPreviewArtKey(spawn.objectKey());
        return key.map(value -> com.openggf.level.metadata.ObjectPreview.frame(value, 0))
                .orElseGet(com.openggf.level.metadata.ObjectPreview::empty);
    }
    @Override public java.util.Optional<String> editorPreviewArtKey(int stockObjectId) {
        return base.editorPreviewArtKey(stockObjectId);
    }
    @Override public java.util.Optional<String> editorPreviewArtKey(String objectKey) {
        return hasHostObjectKey(objectKey)?base.editorPreviewArtKey(objectKey):java.util.Optional.ofNullable(previewArtKeys.get(objectKey));
    }

    @Override public Object get() {
        return boundary == null ? null : java.util.Map.entry(boundary, ownerLookup);
    }
}
