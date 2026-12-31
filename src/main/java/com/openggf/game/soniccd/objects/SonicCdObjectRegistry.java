package com.openggf.game.soniccd.objects;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdZone;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.objects.art.CdObjectCatalogue;
import com.openggf.game.soniccd.objects.shared.SharedObjectCatalogue;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.metadata.ObjectPreviewProvider;
import com.openggf.level.objects.AbstractObjectRegistry;
import com.openggf.level.objects.MutatorPlacementClassifier;
import com.openggf.level.objects.ObjectFactory;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectRegistryCatalog;
import com.openggf.level.objects.ObjectSpawn;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Sonic CD object registry. Factories come from the common fragment, the shared fragment and one
 * fragment per zone; an ID resolves as the stage's zone fragment, then the shared fragment (at the ID
 * the stage's ObjectIndex gives the routine), then the common fragment. A zone registration may be
 * stage-scoped: in the zone's stages its predicate rejects, the ID falls through to shared and common.
 * An ID without a factory spawns the shared placeholder, as in the other modules.
 */
public final class SonicCdObjectRegistry extends AbstractObjectRegistry implements MutatorPlacementClassifier, ObjectPreviewProvider {
    private final Map<Integer, ObjectFactory> common = new HashMap<>();
    private final Map<CdZone, Map<Integer, ObjectFactory>> zones = new EnumMap<>(CdZone.class);
    /** The stages a zone's stage-scoped registration applies in (absent: every stage of the zone). */
    private final Map<CdZone, Map<Integer, java.util.function.Predicate<com.openggf.game.soniccd.CdStagePayload>>> zoneScopes =
            new EnumMap<>(CdZone.class);
    /** Each zone's boss fragment, consulted first on that zone's act 3 stages (objects/boss). */
    private final Map<CdZone, Map<Integer, ObjectFactory>> bosses = new EnumMap<>(CdZone.class);
    private final Map<Integer, String> names = new HashMap<>();
    private final Map<ObjectFactory, String> factoryNames = new java.util.IdentityHashMap<>();
    private final Map<ObjectFactory, ObjectRegistryCatalog.Role> factoryRoles = new java.util.IdentityHashMap<>();
    private final CdObjectPreviews previews = new CdObjectPreviews();
    private final CdObjectArtProvider art;
    /** Common routines placed by the stage's ObjectIndex (catalogue ID column -> factory). */
    private final Map<String, ObjectFactory> stageMapped = new java.util.LinkedHashMap<>();
    /** Shared routines (several zones, not all) placed by the stage's ObjectIndex (shared catalogue ID column). */
    private final Map<String, ObjectFactory> sharedMapped = new java.util.LinkedHashMap<>();

    // Registration runs once. The two catalogues depend only on the stage file, so
    // placement checks can share its index even across a rewind or a time warp.
    private final Map<CdStagePayload, Map<Integer, ObjectFactory>> mappedByStage = new EnumMap<>(CdStagePayload.class);

    public SonicCdObjectRegistry() { this(null); }

    /** @param art the module's object art, which pictures of placements are taken from; null where none are shown */
    public SonicCdObjectRegistry(CdObjectArtProvider art) { this.art = art; }

    /** The common fragment. */
    private static CdObjectRegistration commonFragment() {
        return new com.openggf.game.soniccd.objects.common.CommonObjects();
    }

    /** The shared fragment: objects several zones assemble. */
    private static CdObjectRegistration sharedFragment() {
        return new com.openggf.game.soniccd.objects.shared.SharedObjects();
    }

    /** The zone's fragment. */
    private static CdObjectRegistration zoneFragment(CdZone zone) {
        return switch (zone) {
            case PALMTREE_PANIC -> new com.openggf.game.soniccd.objects.ppz.PpzObjects();
            case COLLISION_CHAOS -> new com.openggf.game.soniccd.objects.ccz.CczObjects();
            case TIDAL_TEMPEST -> new com.openggf.game.soniccd.objects.ttz.TtzObjects();
            case QUARTZ_QUADRANT -> new com.openggf.game.soniccd.objects.qqz.QqzObjects();
            case WACKY_WORKBENCH -> new com.openggf.game.soniccd.objects.wwz.WwzObjects();
            case STARDUST_SPEEDWAY -> new com.openggf.game.soniccd.objects.ssz.SszObjects();
            case METALLIC_MADNESS -> new com.openggf.game.soniccd.objects.mmz.MmzObjects();
        };
    }

    /**
     * The fragments whose sheets a stage of {@code zone} loads: common, shared, the zone's, then the zone's boss
     * fragment (which registers sheets on its act 3 stages only).
     */
    public static java.util.List<CdObjectRegistration> artFragments(CdZone zone) {
        return java.util.List.of(commonFragment(), sharedFragment(), zoneFragment(zone),
                com.openggf.game.soniccd.objects.boss.CdBossObjects.fragment(zone));
    }

    @Override
    protected void registerDefaultFactories() {
        commonFragment().register(registrar(common));
        sharedFragment().register(registrar(new HashMap<>(), sharedMapped));
        for (CdZone zone : CdZone.values()) register(zone, zoneFragment(zone));
        for (CdZone zone : CdZone.values()) {
            Map<Integer, ObjectFactory> factories = new HashMap<>();
            com.openggf.game.soniccd.objects.boss.CdBossObjects.fragment(zone).register(registrar(factories));
            bosses.put(zone, factories);
        }
    }

    private void register(CdZone zone, CdObjectRegistration fragment) {
        Map<Integer, ObjectFactory> factories = new HashMap<>();
        Map<Integer, java.util.function.Predicate<com.openggf.game.soniccd.CdStagePayload>> scopes = new HashMap<>();
        fragment.register(registrar(factories, stageMapped, scopes));
        zones.put(zone, factories);
        zoneScopes.put(zone, scopes);
    }

    private CdObjectRegistration.Registrar registrar(Map<Integer, ObjectFactory> target) {
        return registrar(target, stageMapped);
    }

    private CdObjectRegistration.Registrar registrar(Map<Integer, ObjectFactory> target, Map<String, ObjectFactory> mapped) {
        return registrar(target, mapped, null);
    }

    private CdObjectRegistration.Registrar registrar(Map<Integer, ObjectFactory> target, Map<String, ObjectFactory> mapped,
            Map<Integer, java.util.function.Predicate<com.openggf.game.soniccd.CdStagePayload>> scopes) {
        return new CdObjectRegistration.Registrar() {
            @Override public void object(int objectId, String name, ObjectFactory factory) {
                target.put(objectId, factory);
                factoryNames.put(factory, name);
                names.putIfAbsent(objectId, name);
            }

            @Override public void object(int objectId, String name,
                                         java.util.function.Predicate<com.openggf.game.soniccd.CdStagePayload> indexedIn,
                                         ObjectFactory factory) {
                if (scopes == null) throw new UnsupportedOperationException("stage-scoped objects belong to zone fragments");
                object(objectId, name, factory);
                scopes.put(objectId, indexedIn);
            }

            @Override public void badnik(int objectId, String name, ObjectFactory factory) {
                object(objectId, name, factory);
                factoryRoles.put(factory, ObjectRegistryCatalog.Role.BADNIK);
            }

            @Override public void badnik(int objectId, String name,
                                         java.util.function.Predicate<com.openggf.game.soniccd.CdStagePayload> indexedIn,
                                         ObjectFactory factory) {
                object(objectId, name, indexedIn, factory);
                factoryRoles.put(factory, ObjectRegistryCatalog.Role.BADNIK);
            }

            @Override public void boss(int objectId, String name, ObjectFactory factory) {
                object(objectId, name, factory);
                factoryRoles.put(factory, ObjectRegistryCatalog.Role.BOSS);
            }

            @Override public void stageObject(String idColumn, String name, ObjectFactory factory) {
                mapped.put(idColumn, factory);
                factoryNames.put(factory, name);
            }

            @Override public void stageBadnik(String idColumn, String name, ObjectFactory factory) {
                stageObject(idColumn, name, factory);
                factoryRoles.put(factory, ObjectRegistryCatalog.Role.BADNIK);
            }
        };
    }

    @Override
    public ObjectInstance create(ObjectSpawn spawn) {
        if (spawn.objectKey() != null) return super.create(spawn);
        ObjectFactory factory = nativeFactory(spawn.objectId());
        return (factory != null ? factory : defaultFactory).create(spawn, this);
    }

    private ObjectFactory nativeFactory(int objectId) {
        ensureLoaded();
        ObjectFactory factory = currentLevel() instanceof CdLevel level ? stageFactory(level.payload(), objectId) : null;
        return factory != null ? factory : common.get(objectId);
    }

    @Override
    public MonitorContent monitorContent(ObjectSpawn spawn) {
        if (spawn.objectKey() != null || spawn.objectId() != 0x19
                || nativeFactory(spawn.objectId()) != common.get(0x19)) return null;
        // Subtypes 5 and 6 have CD-specific contents. Subtype 8 onwards is a time post.
        return switch (spawn.subtype()) {
            case 0 -> MonitorContent.LIFE;
            case 1 -> MonitorContent.RINGS;
            case 2 -> MonitorContent.BASIC_SHIELD;
            case 3 -> MonitorContent.INVINCIBILITY;
            case 4 -> MonitorContent.SPEED_SHOES;
            case 7 -> MonitorContent.S_MONITOR;
            default -> null;
        };
    }

    @Override
    public boolean isRingPlacement(ObjectSpawn spawn) {
        return spawn.objectKey() == null && spawn.objectId() == 0x10
                && nativeFactory(spawn.objectId()) == common.get(0x10);
    }

    @Override
    public boolean isRingInstance(ObjectInstance object) {
        return object instanceof com.openggf.game.soniccd.objects.common.CdRing;
    }

    /**
     * The loaded stage's factory for {@code objectId}: its zone fragment (scoped registrations only in the
     * stages they apply to), then the shared and common routines at the IDs the stage's ObjectIndex gives them.
     * Null where only a fixed common ID, or nothing, applies.
     */
    ObjectFactory stageFactory(com.openggf.game.soniccd.CdStagePayload payload, int objectId) {
        ObjectFactory factory = null;
        // A zone's boss fragment is consulted first on its act 3 stages (objects/boss).
        if (com.openggf.game.soniccd.objects.boss.CdBossObjects.bossStage(payload)) {
            factory = bosses.getOrDefault(payload.stage().zone(), Map.of()).get(objectId);
        }
        if (factory == null) factory = zoneFactory(payload, objectId);
        if (factory != null) return factory;
        var index = mappedByStage.get(payload);
        if (index == null) {
            index = indexMappedFactories(payload);
            mappedByStage.put(payload, index);
        }
        return index.get(objectId);
    }

    private Map<Integer, ObjectFactory> indexMappedFactories(CdStagePayload payload) {
        // Keep the first match in fragment registration order, shared before common.
        Map<Integer, ObjectFactory> index = new HashMap<>();
        sharedMapped.forEach((column, factory) ->
                index.putIfAbsent(SharedObjectCatalogue.offset(payload, column), factory));
        var catalogue = CdObjectCatalogue.entry(payload);
        stageMapped.forEach((column, factory) -> index.putIfAbsent(catalogue.offset(column), factory));
        return Map.copyOf(index);
    }

    /** The stage's zone fragment factory for {@code objectId}, or null where none applies in this stage. */
    ObjectFactory zoneFactory(com.openggf.game.soniccd.CdStagePayload payload, int objectId) {
        ensureLoaded();
        CdZone zone = payload.stage().zone();
        ObjectFactory factory = zones.getOrDefault(zone, Map.of()).get(objectId);
        var scope = zoneScopes.getOrDefault(zone, Map.of()).get(objectId);
        return factory != null && scope != null && !scope.test(payload) ? null : factory;
    }

    @Override
    public com.openggf.level.objects.ObjectWindowingStrategy objectWindowingStrategy() {
        return CdObjectWindowing.INSTANCE;
    }

    /** The stage being played, or the one an editor works on a copy of: its art still knows the original. */
    private CdLevel stage() {
        var level = currentLevel();
        if (level instanceof CdLevel stage) return stage;
        var stage = art == null ? null : art.stage();
        return stage != null && (level == null || stage.getZoneIndex() == level.getZoneIndex()) ? stage : null;
    }

    /**
     * The routine the loaded stage runs at this ID. IDs mean different objects in different stages, so a stage that
     * indexes ObjNull there says so instead of borrowing another zone's name.
     */
    @Override
    public String getPrimaryName(int objectId) {
        ensureLoaded();
        CdLevel stage = stage();
        if (stage == null) return names.getOrDefault(objectId, String.format("CD object $%02X", objectId));
        ObjectFactory factory = stageFactory(stage.payload(), objectId);
        if (factory == null) factory = common.get(objectId);
        return factory == null ? CdUnhostedObjects.name(stage.payload(), objectId) : factoryNames.getOrDefault(factory, names.get(objectId));
    }

    /** Badniks and bosses as the stage's fragments declare them; the context's stage when no other one is loaded. */
    @Override
    protected ObjectRegistryCatalog.Semantics catalogSemantics(int objectId, ObjectRegistryCatalog.Context context) {
        ensureLoaded();
        CdLevel stage = stage();
        var payload = stage != null && stage.getZoneIndex() == context.zone() ? stage.payload()
                : SonicCdZoneRegistry.payload(context.zone(), context.act());
        ObjectFactory factory = stageFactory(payload, objectId);
        var role = factoryRoles.get(factory == null ? common.get(objectId) : factory);
        return role == null ? ObjectRegistryCatalog.Semantics.NONE
                : new ObjectRegistryCatalog.Semantics(role, ObjectRegistryCatalog.PositionRule.UNVERIFIED, java.util.List.of());
    }

    /** What a placement looks like in the loaded stage, or in an act built from the common art. */
    @Override
    public ObjectPreview objectPreview(ObjectSpawn spawn) {
        if (spawn.objectKey() != null) return editorPreviewArtKey(spawn.objectKey())
                .map(key -> ObjectPreview.frame(key, 0)).orElseGet(ObjectPreview::empty);
        return previews.preview(stage(), art, getPrimaryName(spawn.objectId()), spawn);
    }
}
