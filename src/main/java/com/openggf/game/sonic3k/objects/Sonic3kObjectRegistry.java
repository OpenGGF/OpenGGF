package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.objects.badniks.EggRoboBadnikInstance;

import com.openggf.game.sonic3k.objects.badniks.BlastoidBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.BlasterBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.BatbotBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.BuggernautBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.CaterkillerJrBodyInstance;
import com.openggf.game.sonic3k.objects.badniks.ButterdroidBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.CaterkillerJrHeadInstance;
import com.openggf.game.sonic3k.objects.badniks.CluckoidBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.SkorpBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.SandwormBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.RocknBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.CorkeyBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.Flybot767BadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.FirewormBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.IwamodokiBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.JawzBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MadmoleBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MantisBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MonkeyDudeBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.MushmeanieBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.BubblesBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.OrbinautBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.PenguinatorBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.PoindexterBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.RibotBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.TunnelbotBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.ToxomisterBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.TurboSpikerBadnikInstance;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.competition.objects.CompetitionArenaObjectInstance;
import com.openggf.game.sonic3k.competition.objects.CompetitionGoalObjectInstance;
import com.openggf.game.sonic3k.competition.objects.CompetitionItemObjectInstance;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.objects.badniks.BloominatorBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.RhinobotBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.S3kBadnikProjectileInstance;
import com.openggf.game.sonic3k.objects.badniks.SpikerBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.SparkleBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.ChainspikeBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.SpikebonkerBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.SnaleBlasterBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.StarPointerBadnikInstance;
import com.openggf.game.sonic3k.objects.badniks.TechnoSqueekBadnikInstance;
import com.openggf.game.sonic3k.objects.bosses.CnzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossArenaHelperInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossDefeatFragmentChild;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossEggCapsuleInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.level.objects.AbstractObjectRegistry;
import com.openggf.level.objects.FixedSstSlotSink;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectFactory;
import com.openggf.level.objects.ObjectRegistryCatalog.Role;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlaceholderObjectInstance;
import com.openggf.level.LevelOrigin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Object registry for Sonic 3 &amp; Knuckles.
 *
 * <p>Route-critical objects, bosses, badniks, and cutscene controllers are
 * registered as concrete factories as they are ported. Remaining unknown or
 * low-priority object IDs still fall back to {@link PlaceholderObjectInstance}
 * for debug rendering. Object names are derived from the SK Set 1 pointer
 * table ({@code Object pointers - SK Set 1.asm}) in the S3K disassembly.
 *
 * <p>S3K uses two zone-set pointer tables (SK Set 1 for S&amp;K zones,
 * S3 Set for S3 zones) which remap some IDs above 110. The names here
 * use SK Set 1 as the canonical source; S3-only remappings share the
 * same underlying object names in most cases.
 */
public class Sonic3kObjectRegistry extends AbstractObjectRegistry implements com.openggf.level.objects.MutatorPlacementClassifier, com.openggf.level.objects.HostObjectKeyRegistry , com.openggf.level.metadata.ObjectPropertyProvider, com.openggf.level.metadata.EditorPalettePolicyProvider, com.openggf.level.metadata.ObjectPreviewProvider, com.openggf.level.metadata.ObjectTableNameProvider, com.openggf.game.internal.DeferredLevelFixedObjectInstallation {
    @Override public boolean isPaletteCellEditable(int line, int color) {
        return com.openggf.game.sonic3k.Sonic3kEditorPalettePolicy.isEditable(line, color);
    }
    @Override public com.openggf.level.metadata.ObjectPropertySchema objectProperties(int stockObjectId) {
        return Sonic3kObjectProperties.schema(stockObjectId);
    }
    private final Map<Integer, FactoryEntry> factoryEntries = new HashMap<>();
    private final Map<Integer, List<FactoryEntry>> stockRomZoneFactoryEntries = new HashMap<>();
    private final Set<Integer> stockZoneBoundFactoryIds = new HashSet<>();
    private S3kObjectCreationContext activeCreationContext;
    private final com.openggf.game.sonic3k.Sonic3kFreshTitleCardSst freshTitleCardSst;

    public Sonic3kObjectRegistry() { this(null); }
    public Sonic3kObjectRegistry(com.openggf.game.sonic3k.Sonic3kFreshTitleCardSst freshTitleCardSst) {
        this.freshTitleCardSst=freshTitleCardSst;
    }

    private record FactoryEntry(ObjectFactory factory,
                                Predicate<S3kObjectCreationContext> compatibility,
                                Role s3klRole, Role sklRole) {
        FactoryEntry(ObjectFactory factory, Predicate<S3kObjectCreationContext> compatibility) {
            this(factory, compatibility, Role.UNRESOLVED, Role.UNRESOLVED);
        }

        Role role(S3kObjectCreationContext context) {
            return context.zoneSet() == S3kZoneSet.S3KL ? s3klRole : sklRole;
        }
    }

    @Override public boolean hasObjectKey(String key) { return hasHostObjectKey(key); }
    @Override public boolean hasHostObjectKey(String key) { return S3kAuthoredGoalInstance.OBJECT_KEY.equals(key) || super.hasHostObjectKey(key); }
    @Override public boolean ownsHostObject(ObjectSpawn spawn,ObjectInstance instance) {
        return super.ownsHostObject(spawn, instance) || spawn!=null && hasHostObjectKey(spawn.objectKey())
                && instance instanceof S3kAuthoredGoalInstance
                && instance.getClass().getClassLoader()==Sonic3kObjectRegistry.class.getClassLoader()
                && spawn.equals(instance.getSpawn());
    }
    @Override public List<String> browsableObjectKeys() { return java.util.stream.Stream.concat(super.browsableObjectKeys().stream(), java.util.stream.Stream.of(S3kAuthoredGoalInstance.OBJECT_KEY)).toList(); }
    @Override public java.util.Optional<String> editorPreviewArtKey(String key) {
        return S3kAuthoredGoalInstance.OBJECT_KEY.equals(key)?java.util.Optional.of(com.openggf.game.sonic3k.Sonic3kObjectArtKeys.END_SIGN):java.util.Optional.empty();
    }

    @Override public com.openggf.level.metadata.ObjectPreview objectPreview(ObjectSpawn spawn) {
        if (spawn.objectKey() != null) return editorPreviewArtKey(spawn.objectKey())
                .map(key -> com.openggf.level.metadata.ObjectPreview.frame(key, 0))
                .orElseGet(com.openggf.level.metadata.ObjectPreview::empty);
        return staticPlacementPreview(spawn);
    }

    public static com.openggf.level.metadata.ObjectPreview staticPlacementPreview(ObjectSpawn spawn) {
        return Sonic3kObjectPreviews.preview(spawn);
    }

    @Override public java.util.Optional<String> editorPreviewArtKey(int objectId) {
        return switch(objectId) {
            case com.openggf.game.sonic3k.constants.Sonic3kObjectIds.MONITOR -> java.util.Optional.of(com.openggf.game.sonic3k.Sonic3kObjectArtKeys.MONITOR);
            case com.openggf.game.sonic3k.constants.Sonic3kObjectIds.SPRING -> java.util.Optional.of(com.openggf.game.sonic3k.Sonic3kObjectArtKeys.SPRING_VERTICAL);
            default -> java.util.Optional.empty();
        };
    }

    @Override
    public ObjectSlotLayout objectSlotLayout() {
        return ObjectSlotLayout.SONIC_3K;
    }

    @Override
    public void installFixedSstObjects(
            int romZoneId,
            int act,
            FixedSstSlotSink slots) {
        if (freshTitleCardSst!=null) freshTitleCardSst.install(romZoneId,act,slots);
        if (!defersFixedLevelObjects()) installDeferredFixedLevelObjects(romZoneId, act, slots);
    }

    @Override public boolean defersFixedLevelObjects() {
        return freshTitleCardSst != null && freshTitleCardSst.isPrefixOnly();
    }

    @Override public void installDeferredFixedLevelObjects(int romZoneId, int act, FixedSstSlotSink slots) {
        if (freshTitleCardSst != null) freshTitleCardSst.completePrefixOnly();
        if (romZoneId == Sonic3kZoneIds.ZONE_HCZ) {
            // SpawnLevelMainSprites installs Obj_HCZWaterSplash subtype 1 at
            // Dynamic_object_RAM+2 (absolute SST slot 5). The player-facing
            // routine is coordinated by HCZWaterSkimHandler, but the native
            // record must remain allocated before Load_Sprites scans the pool.
            slots.install(5, HCZWaterSkimSlotObjectInstance::new);
        }
        if (romZoneId == Sonic3kZoneIds.ZONE_MHZ) {
            slots.install(4, MhzPollenSpawnerInstance::new);
        }
    }

    @Override
    public void reportCoverage(List<ObjectSpawn> spawns) {
        // ObjectManager calls this during level setup, before materializing placements.
        ensureLoaded();
    }

    @Override
    protected void registerDefaultFactories() {
        factories.put(Sonic3kObjectIds.RING,
                nativeFactory(() -> Sonic3kPlacedRingObjectInstance.class,
                        (spawn, registry) -> new Sonic3kPlacedRingObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.MONITOR,
                nativeFactory(() -> Sonic3kMonitorObjectInstance.class,
                        (spawn, registry) -> new Sonic3kMonitorObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.PATH_SWAP, nativeFactory(() -> Sonic3kPathSwapObjectInstance.class, (spawn, registry) -> new Sonic3kPathSwapObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.AIZ_HOLLOW_TREE,
                nativeFactoryVariants(() -> List.of(MhzTwistedVineObjectInstance.class, AizHollowTreeObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzTwistedVineObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizHollowTreeObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.COLLAPSING_PLATFORM,
                nativeFactory(() -> Sonic3kCollapsingPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic3kCollapsingPlatformObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.AIZLRZ_ROCK,
                nativeFactory(() -> AizLrzRockObjectInstance.class,
                        (spawn, registry) -> new AizLrzRockObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.AIZ_RIDE_VINE,
                nativeFactoryVariants(() -> List.of(MhzPulleyLiftObjectInstance.class, AizRideVineObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzPulleyLiftObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizRideVineObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.SPRING,
                nativeFactory(() -> Sonic3kSpringObjectInstance.class,
                        (spawn, registry) -> new Sonic3kSpringObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.RETRACTING_SPRING,
                nativeFactory(() -> Sonic3kRetractingSpringObjectInstance.class,
                        (spawn, registry) -> new Sonic3kRetractingSpringObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.SPIKES,
                nativeFactory(() -> Sonic3kSpikeObjectInstance.class,
                        (spawn, registry) -> new Sonic3kSpikeObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.AIZ1_TREE,
                nativeFactoryVariants(() -> List.of(MhzCurledVineObjectInstance.class, Aiz1TreeObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzCurledVineObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new Aiz1TreeObjectInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.AIZ1_ZIPLINE_PEG,
                nativeFactoryVariants(() -> List.of(MhzStickyVineObjectInstance.class, Aiz1ZiplinePegObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzStickyVineObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new Aiz1ZiplinePegObjectInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.MHZ_SWING_BAR_HORIZONTAL,
                nativeFactory(() -> MhzSwingBarHorizontalObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzSwingBarHorizontalObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.AIZ_GIANT_RIDE_VINE,
                nativeFactoryVariants(() -> List.of(MhzSwingBarVerticalObjectInstance.class, AizGiantRideVineObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzSwingBarVerticalObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizGiantRideVineObjectInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_TUBE_ELEVATOR,
                nativeFactoryVariants(() -> List.of(MhzSwingVineObjectInstance.class, LbzTubeElevatorInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzSwingVineObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzTubeElevatorInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.BREAKABLE_WALL,
                nativeFactory(() -> BreakableWallObjectInstance.class,
                        (spawn, registry) -> new BreakableWallObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.TWISTED_RAMP,
                nativeFactory(() -> Sonic3kTwistedRampObjectInstance.class,
                        (spawn, registry) -> new Sonic3kTwistedRampObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.FBZ_DEZ_PLAYER_LAUNCHER,
                nativeFactory(() -> FbzDezPlayerLauncherInstance.class,
                        (spawn, registry) -> new FbzDezPlayerLauncherInstance(spawn)));
        factories.put(Sonic3kObjectIds.COLLAPSING_BRIDGE,
                nativeFactory(() -> CollapsingBridgeObjectInstance.class,
                        (spawn, registry) -> new CollapsingBridgeObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.MHZ_MUSHROOM_PLATFORM,
                nativeFactoryVariants(() -> List.of(MhzMushroomPlatformObjectInstance.class, LbzMovingPlatformObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzMushroomPlatformObjectInstance(spawn);
                    }
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzMovingPlatformObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.MHZ_MUSHROOM_PARACHUTE,
                nativeFactory(() -> MhzMushroomParachuteObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzMushroomParachuteObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.MHZ_MUSHROOM_CATAPULT,
                nativeFactoryVariants(() -> List.of(MhzMushroomCatapultObjectInstance.class, LbzExplodingTriggerInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzMushroomCatapultObjectInstance(spawn);
                    }
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzExplodingTriggerInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.UPDRAFT,
                nativeFactoryVariants(() -> List.of(UpdraftObjectInstance.class, LbzTriggerBridgeInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        return new UpdraftObjectInstance(spawn);
                    }
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzTriggerBridgeInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.LBZ_PLAYER_LAUNCHER,
                nativeFactory(() -> LbzPlayerLauncherInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzPlayerLauncherInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.LBZ_FLAME_THROWER,
                nativeFactory(() -> LbzFlameThrowerObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzFlameThrowerObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.LBZ_RIDE_GRAPPLE,
                nativeFactory(() -> LbzRideGrappleInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzRideGrappleInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.LBZ_CUP_ELEVATOR,
                nativeFactory(() -> LbzCupElevatorInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzCupElevatorInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.LBZ_CUP_ELEVATOR_POLE,
                nativeFactory(() -> LbzCupElevatorPoleInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzCupElevatorPoleInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_PIPE_PLUG,
                nativeFactory(() -> LbzPipePlugObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzPipePlugObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_SPIN_LAUNCHER,
                nativeFactory(() -> LbzSpinLauncherObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzSpinLauncherObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_LOWERING_GRAPPLE,
                nativeFactory(() -> LbzLoweringGrappleObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzLoweringGrappleObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.AUTOMATIC_TUNNEL,
                nativeFactory(() -> AutomaticTunnelObjectInstance.class,
                        (spawn, registry) -> new AutomaticTunnelObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.MHZ_MUSHROOM_CAP,
                nativeFactory(() -> MhzMushroomCapObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                        return new MhzMushroomCapObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.LBZ_ROLLING_DRUM,
                nativeFactoryVariants(() -> List.of(LrzCollapsingBridgeInstance.class, LbzRollingDrumInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // Id $31 in the SKL pointer set is Obj_LRZCollapsingBridge
                        // (sonic3k.asm:77424), an unrelated object.
                        return new LrzCollapsingBridgeInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzRollingDrumInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AUTO_SPIN,
                nativeFactory(() -> AutoSpinObjectInstance.class,
                        (spawn, registry) -> new AutoSpinObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.CORK_FLOOR,
                nativeFactory(() -> CorkFloorObjectInstance.class,
                        (spawn, registry) -> new CorkFloorObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.AIZ_FLIPPING_BRIDGE,
                nativeFactory(() -> AizFlippingBridgeObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizFlippingBridgeObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_DRAW_BRIDGE,
                nativeFactoryVariants(() -> List.of(LrzTurbineSpritesObjectInstance.class, AizDrawBridgeObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new LrzTurbineSpritesObjectInstance(spawn);
                    }
                    return new AizDrawBridgeObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.SINKING_MUD,
                nativeFactoryVariants(() -> List.of(S3kDezStaircaseObjectInstance.class, SinkingMudObjectInstance.class),
                        (spawn, registry) -> {
                    // $4F is Obj_SinkingMud only in Sprite_Listing3 (SK Set 1);
                    // Sprite_ListingK (SK Set 2) routes the same id to Obj_DEZStaircase.
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezStaircaseObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new SinkingMudObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_COLLAPSING_LOG_BRIDGE,
                nativeFactory(() -> AizCollapsingLogBridgeObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizCollapsingLogBridgeObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_FALLING_LOG,
                nativeFactory(() -> AizFallingLogObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizFallingLogObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_SPIKED_LOG,
                nativeFactory(() -> AizSpikedLogObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizSpikedLogObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_DISAPPEARING_FLOOR,
                nativeFactory(() -> AizDisappearingFloorObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizDisappearingFloorObjectInstance(spawn);
                }));
        registerStockZoneBound(0x25, nativeFactory(() -> LrzChainedPlatformObjectInstance.class, (spawn, registry) -> {
            S3kZoneSet zoneSet = getCurrentZoneSet();
            if (zoneSet == S3kZoneSet.SKL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LRZ) {
                return new LrzChainedPlatformObjectInstance(spawn);
            }
            return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
        }));
        factories.put(Sonic3kObjectIds.INVISIBLE_BLOCK,
                nativeFactory(() -> Sonic3kInvisibleBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic3kInvisibleBlockObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.INVISIBLE_HURT_BLOCK_H,
                nativeFactory(() -> Sonic3kInvisibleHurtBlockHObjectInstance.class,
                        (spawn, registry) -> new Sonic3kInvisibleHurtBlockHObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.INVISIBLE_HURT_BLOCK_V,
                nativeFactory(() -> Sonic3kInvisibleHurtBlockVObjectInstance.class,
                        (spawn, registry) -> new Sonic3kInvisibleHurtBlockVObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.FLOATING_PLATFORM,
                nativeFactory(() -> FloatingPlatformObjectInstance.class,
                        (spawn, registry) -> new FloatingPlatformObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.MGZ_SWINGING_PLATFORM,
                nativeFactoryVariants(() -> List.of(S3kDezConveyorPadObjectInstance.class, MGZSwingingPlatformObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new S3kDezConveyorPadObjectInstance(spawn);
                    }
                    return new MGZSwingingPlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZLBZ_SMASHING_PILLAR,
                nativeFactoryVariants(() -> List.of(S3kDezLightningObjectInstance.class, MGZLBZSmashingPillarObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        return new S3kDezLightningObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZLBZSmashingPillarObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZLBZ_SMASHING_PILLAR_ALT,
                nativeFactory(() -> MGZLBZSmashingPillarObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZLBZSmashingPillarObjectInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_GATE_LASER,
                nativeFactory(() -> LbzGateLaserObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzGateLaserObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.LBZ_ALARM,
                nativeFactory(() -> LbzAlarmObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new LbzAlarmObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_TWISTING_LOOP,
                nativeFactoryVariants(() -> List.of(S3kDezConveyorBeltObjectInstance.class, MGZTwistingLoopObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezConveyorBeltObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZTwistingLoopObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                nativeFactoryVariants(() -> List.of(S3kDezTunnelLauncherObjectInstance.class, MGZTriggerPlatformObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezTunnelLauncherObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZTriggerPlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_HEAD_TRIGGER,
                nativeFactoryVariants(() -> List.of(S3kDezEnergyBridgeObjectInstance.class, MGZHeadTriggerObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $55 is Obj_DEZEnergyBridge (sonic3k.asm:93955); S3KL $55 is
                        // Obj_MGZHeadTrigger. The two object tables share the number.
                        return new S3kDezEnergyBridgeObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZHeadTriggerObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_MOVING_SPIKE_PLATFORM,
                nativeFactoryVariants(() -> List.of(S3kDezCurvedEnergyBridgeObjectInstance.class, MGZMovingSpikePlatformObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezCurvedEnergyBridgeObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZMovingSpikePlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_SWINGING_SPIKE_BALL,
                nativeFactoryVariants(() -> List.of(S3kDezGravitySwitchObjectInstance.class, MGZSwingingSpikeBallObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $58 is Obj_DEZGravitySwitch (sonic3k.asm:94846); S3KL $58 is
                        // Obj_MGZSwingingSpikeBall. The two object tables share the number.
                        return new S3kDezGravitySwitchObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZSwingingSpikeBallObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_DASH_TRIGGER,
                nativeFactoryVariants(() -> List.of(S3kDezTeleporterObjectInstance.class, MGZDashTriggerObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $59 is Obj_DEZTeleporter (sonic3k.asm:94959); S3KL $59 is
                        // Obj_MGZDashTrigger. The two object tables share the number.
                        return new S3kDezTeleporterObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZDashTriggerObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_PULLEY,
                nativeFactoryVariants(() -> List.of(S3kDezGravityTubeObjectInstance.class, MGZPulleyObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $5A is Obj_DEZGravityTube (sonic3k.asm:95219); S3KL $5A is
                        // Obj_MGZPulley. The two object tables share the number.
                        return new S3kDezGravityTubeObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZPulleyObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_TOP_PLATFORM,
                nativeFactoryVariants(() -> List.of(S3kDezGravitySwapObjectInstance.class, MGZTopPlatformObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $5B is Obj_DEZGravitySwap (sonic3k.asm:95518); S3KL $5B is
                        // Obj_MGZTopPlatform. The two object tables share the number.
                        return new S3kDezGravitySwapObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZTopPlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_TOP_LAUNCHER,
                nativeFactoryVariants(() -> List.of(S3kDezGravityHubObjectInstance.class, MGZTopLauncherObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $5C is Obj_DEZGravityHub (sonic3k.asm:95591); S3KL $5C is
                        // Obj_MGZTopLauncher. The two object tables share the number.
                        return new S3kDezGravityHubObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MGZTopLauncherObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.DEZ_RETRACTING_SPRING,
                nativeFactory(() -> S3kDezRetractingSpringObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $5D is Obj_DEZRetractingSpring (sonic3k.asm:94144); S3KL $5D is
                        // Obj_CGZTriangleBumpers, which no zone 0-6 layout places.
                        return new S3kDezRetractingSpringObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.DEZ_HOVER_MACHINE,
                nativeFactory(() -> S3kDezHoverMachineObjectInstance.class,
                        (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.SKL
                        ? new S3kDezHoverMachineObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.DEZ_GRAVITY_ROOM,
                nativeFactory(() -> S3kDezGravityRoomObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $5F is Obj_DEZGravityRoom (sonic3k.asm:95860); the S3KL table
                        // has no object at this number.
                        return new S3kDezGravityRoomObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.DEZ_BUMPER_WALL,
                nativeFactory(() -> S3kDezBumperWallObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $60 is Obj_DEZBumperWall (sonic3k.asm:96004); the S3KL table
                        // has no object at this number.
                        return new S3kDezBumperWallObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        factories.put(Sonic3kObjectIds.DEZ_GRAVITY_PUZZLE,
                nativeFactory(() -> S3kDezGravityPuzzleObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $61 is Obj_DEZGravityPuzzle (sonic3k.asm:96133); S3KL $61 is
                        // Obj_BPZBalloon, which no zone 0-6 layout places.
                        return new S3kDezGravityPuzzleObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.BUMPER,
                nativeFactoryVariants(() -> List.of(PachinkoBumperObjectInstance.class, S3kDezFloatingPlatformObjectInstance.class, CnzBumperObjectInstance.class),
                        (spawn, registry) -> {
                    // The bonus-stage placement table reuses $62. Its explicit
                    // identity wins over the ordinary SKL-half fallback for DEZ.
                    if (currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE) {
                        return new PachinkoBumperObjectInstance(spawn);
                    }
                    if (getCurrentZoneSet() == S3kZoneSet.SKL) return new S3kDezFloatingPlatformObjectInstance(spawn);
                    if (currentRomZoneId() == Sonic3kZoneIds.ZONE_CNZ) {
                        return new CnzBumperObjectInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()));
                }));
        registerStockZoneBound(Sonic3kObjectIds.CNZ_TRIANGLE_BUMPER,
                nativeFactoryVariants(() -> List.of(S3kDezTiltingBridgeObjectInstance.class, CnzTriangleBumperObjectInstance.class),
                        (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.SKL
                        ? new S3kDezTiltingBridgeObjectInstance(spawn)
                        : currentRomZoneId() == Sonic3kZoneIds.ZONE_CNZ
                        ? new CnzTriangleBumperObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.BUBBLER,
                nativeFactory(() -> BubblerObjectInstance.class,
                        (spawn, registry) -> new BubblerObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.ICZ_BREAKABLE_WALL,
                nativeFactory(() -> IczBreakableWallObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczBreakableWallObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.BUTTON,
                nativeFactory(() -> Sonic3kButtonObjectInstance.class,
                        (spawn, registry) -> new Sonic3kButtonObjectInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.CUTSCENE_BUTTON,
                nativeFactoryVariants(() -> List.of(Cnz2CutsceneButtonInstance.class, Hcz2CutsceneButtonInstance.class, S3kCutsceneButtonObjectInstance.class),
                        (spawn, registry) -> {
                    // ROM: Obj_CutsceneButton dispatches on subtype via off_65C40
                    // (sonic3k.asm:134004): $00 -> loc_65C56, $02 -> loc_65C72,
                    // $04 -> loc_65C78 (CNZ water/geyser/flash), $06 -> loc_65CAC
                    // (CNZ vacuum tubes). The CNZ2 layout (Levels/CNZ/Object Pos/2.bin)
                    // places the first-encounter button at X=$1E00 with subtype $04
                    // and the second-encounter (vacuum-tube) button at X=$4780 with
                    // subtype $06. Route both CNZ2 cutscene button variants here.
                    if (currentRomZoneId() == Sonic3kZoneIds.ZONE_CNZ
                            && (spawn.subtype() == 4 || spawn.subtype() == 6)) {
                        return new Cnz2CutsceneButtonInstance(spawn);
                    }
                    if (currentRomZoneId() == Sonic3kZoneIds.ZONE_HCZ) {
                        return new Hcz2CutsceneButtonInstance(spawn);
                    }
                    return new S3kCutsceneButtonObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.STAR_POST,
                nativeFactory(() -> Sonic3kStarPostObjectInstance.class,
                        (spawn, registry) -> new Sonic3kStarPostObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.HCZ_TWISTING_LOOP,
                nativeFactory(() -> HCZTwistingLoopObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZTwistingLoopObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_WATER_SPLASH,
                nativeFactoryVariants(() -> List.of(Sonic3kInvisibleShockBlockObjectInstance.class, HCZWaterSplashObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        return new Sonic3kInvisibleShockBlockObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZWaterSplashObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_WATER_DROP,
                nativeFactoryVariants(() -> List.of(Sonic3kInvisibleLavaBlockObjectInstance.class, HCZWaterDropObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SK Set 2 names $6E Obj_InvisibleLavaBlock.
                        return new Sonic3kInvisibleLavaBlockObjectInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZWaterDropObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.TENSION_BRIDGE,
                nativeFactory(() -> TensionBridgeObjectInstance.class,
                        (spawn, registry) -> new TensionBridgeObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.HCZ_WATER_RUSH,
                nativeFactory(() -> HCZWaterRushObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZWaterRushObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_CGZ_FAN,
                nativeFactoryVariants(() -> List.of(SozQuicksandObjectInstance.class, HCZCGZFanObjectInstance.class,
                        HCZCGZFanObjectInstance.FanPlatformChild.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozQuicksandObjectInstance(spawn);
                    }
                    return HCZCGZFanObjectInstance.create(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_LARGE_FAN,
                nativeFactoryVariants(() -> List.of(SozSpawningSandBlocksObjectInstance.class, HCZLargeFanObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozSpawningSandBlocksObjectInstance(spawn);
                    }
                    return new HCZLargeFanObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_HAND_LAUNCHER,
                nativeFactoryVariants(() -> List.of(SozPathSwapObjectInstance.class, HCZHandLauncherObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozPathSwapObjectInstance(spawn);
                    }
                    return new HCZHandLauncherObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_CONVEYOR_BELT,
                nativeFactoryVariants(() -> List.of(SozPushableRockObjectInstance.class, HCZConveyorBeltObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozPushableRockObjectInstance(spawn);
                    }
                    return new HCZConveyorBeltObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_CONVEYOR_SPIKE,
                nativeFactoryVariants(() -> List.of(SozSpringVineObjectInstance.class, HCZConveyorSpikeObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozSpringVineObjectInstance(spawn);
                    }
                    return new HCZConveyorSpikeObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_BLOCK,
                nativeFactoryVariants(() -> List.of(SozRisingSandWallObjectInstance.class, HCZBlockObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozRisingSandWallObjectInstance(spawn);
                    }
                    return new HCZBlockObjectInstance(spawn);
                }));
        registerStockZoneBound(0x8B, nativeFactory(() -> SozSpriteMaskObjectInstance.class, (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.SKL
                ? new SozSpriteMaskObjectInstance(spawn)
                : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.CNZ_BALLOON,
                nativeFactoryVariants(() -> List.of(SozLightSwitchObjectInstance.class, CnzBalloonInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozLightSwitchObjectInstance(spawn);
                    }
                    return new CnzBalloonInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_CANNON,
                nativeFactoryVariants(() -> List.of(SozFloatingPillarObjectInstance.class, CnzCannonInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozFloatingPillarObjectInstance(spawn);
                    }
                    return new CnzCannonInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_RISING_PLATFORM,
                nativeFactoryVariants(() -> List.of(SozSwingingPlatformObjectInstance.class, CnzRisingPlatformInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozSwingingPlatformObjectInstance(spawn);
                    }
                    return new CnzRisingPlatformInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_TRAP_DOOR,
                nativeFactoryVariants(() -> List.of(SozBreakableSandRockObjectInstance.class, CnzTrapDoorInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozBreakableSandRockObjectInstance(spawn);
                    }
                    return new CnzTrapDoorInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_LIGHT_BULB,
                nativeFactoryVariants(() -> List.of(SozPushSwitchObjectInstance.class, CnzLightBulbInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozPushSwitchObjectInstance(spawn);
                    }
                    return new CnzLightBulbInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_HOVER_FAN,
                nativeFactoryVariants(() -> List.of(SozDoorObjectInstance.class, CnzHoverFanInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozDoorObjectInstance(spawn);
                    }
                    return new CnzHoverFanInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_CYLINDER,
                nativeFactoryVariants(() -> List.of(SozSandCorkObjectInstance.class, CnzCylinderInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozSandCorkObjectInstance(spawn);
                    }
                    return new CnzCylinderInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_VACUUM_TUBE,
                nativeFactoryVariants(() -> List.of(SozRapelWireObjectInstance.class, CnzVacuumTubeInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozRapelWireObjectInstance(spawn);
                    }
                    return new CnzVacuumTubeInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_GIANT_WHEEL,
                nativeFactoryVariants(() -> List.of(SozSolidSpritesObjectInstance.class, CnzGiantWheelInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozSolidSpritesObjectInstance(spawn);
                    }
                    return new CnzGiantWheelInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_SPIRAL_TUBE,
                nativeFactoryVariants(() -> List.of(S3kDezHangCarrierObjectInstance.class, CnzSpiralTubeInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezHangCarrierObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new CnzSpiralTubeInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_BARBER_POLE,
                nativeFactoryVariants(() -> List.of(S3kDezTorpedoLauncherObjectInstance.class, CnzBarberPoleObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new S3kDezTorpedoLauncherObjectInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new CnzBarberPoleObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CNZ_WIRE_CAGE,
                nativeFactoryVariants(() -> List.of(S3kDezLiftPadObjectInstance.class, CnzWireCageObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new S3kDezLiftPadObjectInstance(spawn);
                    }
                    return new CnzWireCageObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_SPINNING_COLUMN,
                nativeFactory(() -> HCZSpinningColumnObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZSpinningColumnObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_SNAKE_BLOCKS,
                nativeFactory(() -> HCZSnakeBlocksObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZSnakeBlocksObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_FREEZER,
                nativeFactory(() -> IczFreezerObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczFreezerObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM, S3kZoneSet.S3KL,
                nativeFactory(() -> IczPathFollowPlatformObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczPathFollowPlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_CRUSHING_COLUMN,
                nativeFactory(() -> IczCrushingColumnObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczCrushingColumnObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_SEGMENT_COLUMN,
                nativeFactoryVariants(() -> List.of(S3kStartNewLevelObjectInstance.class, IczSegmentColumnObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new S3kStartNewLevelObjectInstance(spawn);
                    }
                    return new IczSegmentColumnObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_SWINGING_PLATFORM, S3kZoneSet.S3KL,
                nativeFactory(() -> IczSwingingPlatformObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczSwingingPlatformObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_STALAGTITE, S3kZoneSet.S3KL,
                nativeFactory(() -> IczStalagtiteObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczStalagtiteObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_ICE_CUBE, S3kZoneSet.S3KL,
                nativeFactory(() -> IczIceCubeObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczIceCubeObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_ICE_SPIKES, S3kZoneSet.S3KL,
                nativeFactory(() -> IczIceSpikesObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczIceSpikesObjectInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.ICZ_HARMFUL_ICE, S3kZoneSet.S3KL,
                nativeFactory(() -> IczHarmfulIceObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczHarmfulIceObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_SNOW_PILE,
                nativeFactory(() -> IczSnowPileObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczSnowPileObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_TENSION_PLATFORM,
                nativeFactory(() -> IczTensionPlatformObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczTensionPlatformObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_ICE_BLOCK,
                nativeFactory(() -> IczIceBlockObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczIceBlockObjectInstance(spawn);
                }));
        factories.put(0x3C,
                nativeFactory(() -> DoorObjectInstance.class,
                        (spawn, registry) -> new DoorObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.STILL_SPRITE,
                nativeFactory(() -> StillSpriteInstance.class,
                        (spawn, registry) -> new StillSpriteInstance(spawn)));
        factories.put(Sonic3kObjectIds.ANIMATED_STILL_SPRITE,
                nativeFactory(() -> AnimatedStillSpriteInstance.class,
                        (spawn, registry) -> new AnimatedStillSpriteInstance(spawn)));
        factories.put(Sonic3kObjectIds.HCZ_BREAKABLE_BAR,
                nativeFactory(() -> HCZBreakableBarObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HCZBreakableBarObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_WATER_WALL,
                nativeFactoryVariants(() -> List.of(SozLoopFallthroughObjectInstance.class, HCZWaterWallObjectInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozLoopFallthroughObjectInstance(spawn);
                    }
                    return new HCZWaterWallObjectInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.AIZ_FOREGROUND_PLANT,
                nativeFactory(() -> AizForegroundPlantInstance.class,
                        (spawn, registry) -> new AizForegroundPlantInstance(spawn)));
        factories.put(Sonic3kObjectIds.HIDDEN_MONITOR,
                nativeFactory(() -> S3kHiddenMonitorInstance.class,
                        (spawn, registry) -> new S3kHiddenMonitorInstance(spawn)));
        factories.put(Sonic3kObjectIds.SS_ENTRY_RING,
                nativeFactory(() -> Sonic3kSSEntryRingObjectInstance.class,
                        (spawn, registry) -> new Sonic3kSSEntryRingObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.GUMBALL_MACHINE,
                nativeFactory(() -> GumballMachineObjectInstance.class,
                        (spawn, registry) -> new GumballMachineObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.GUMBALL_TRIANGLE_BUMPER,
                nativeFactory(() -> GumballTriangleBumperObjectInstance.class,
                        (spawn, registry) -> new GumballTriangleBumperObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.CNZ_WATER_LEVEL_CORK_FLOOR,
                nativeFactory(() -> CnzWaterLevelCorkFloorInstance.class,
                        (spawn, registry) -> new CnzWaterLevelCorkFloorInstance(spawn)));
        factories.put(Sonic3kObjectIds.CNZ_WATER_LEVEL_BUTTON,
                nativeFactory(() -> CnzWaterLevelButtonInstance.class,
                        (spawn, registry) -> new CnzWaterLevelButtonInstance(spawn)));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_TRIANGLE_BUMPER,
                nativeFactory(() -> PachinkoTriangleBumperObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoTriangleBumperObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_FLIPPER,
                nativeFactory(() -> PachinkoFlipperObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoFlipperObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_ENERGY_TRAP,
                nativeFactory(() -> PachinkoEnergyTrapObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoEnergyTrapObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_PLATFORM,
                nativeFactory(() -> PachinkoPlatformObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoPlatformObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_ITEM_ORB,
                nativeFactory(() -> PachinkoItemOrbObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoItemOrbObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerStockZoneBound(Sonic3kObjectIds.PACHINKO_MAGNET_ORB,
                nativeFactory(() -> PachinkoMagnetOrbObjectInstance.class,
                        (spawn, registry) -> currentRomZoneId() == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                        ? new PachinkoMagnetOrbObjectInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.GUMBALL_ITEM,
                nativeFactory(() -> GumballItemObjectInstance.class,
                        (spawn, registry) -> new GumballItemObjectInstance(spawn)));
        registerBadnikFactory(Sonic3kObjectIds.BLOOMINATOR,
                nativeFactoryVariants(() -> List.of(MadmoleBadnikInstance.class, BloominatorBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new MadmoleBadnikInstance(spawn);
                    }
                    return new BloominatorBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.RHINOBOT,
                nativeFactoryVariants(() -> List.of(MushmeanieBadnikInstance.class, RhinobotBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new MushmeanieBadnikInstance(spawn);
                    }
                    return new RhinobotBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.MONKEY_DUDE,
                nativeFactoryVariants(() -> List.of(DragonflyBadnikInstance.class, MonkeyDudeBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new DragonflyBadnikInstance(spawn);
                    }
                    return new MonkeyDudeBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.CATERKILLER_JR,
                nativeFactoryVariants(() -> List.of(ButterdroidBadnikInstance.class, CaterkillerJrHeadInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new ButterdroidBadnikInstance(spawn);
                    }
                    return new CaterkillerJrHeadInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.JAWZ, Role.BADNIK, Role.UNRESOLVED,
                nativeFactoryVariants(() -> List.of(MhzEndBossInstance.class, JawzBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        if (currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                            return new MhzEndBossInstance(spawn);
                        }
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new JawzBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.BLASTOID,
                nativeFactoryVariants(() -> List.of(SkorpBadnikInstance.class, BlastoidBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SkorpBadnikInstance(spawn);
                    }
                    return new BlastoidBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.BUGGERNAUT,
                nativeFactoryVariants(() -> List.of(SandwormBadnikInstance.class, BuggernautBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SandwormBadnikInstance(spawn);
                    }
                    return new BuggernautBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.TURBO_SPIKER,
                nativeFactoryVariants(() -> List.of(RocknBadnikInstance.class, TurboSpikerBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new RocknBadnikInstance(spawn);
                    }
                    return new TurboSpikerBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.MEGA_CHOPPER, S3kZoneSet.S3KL,
                nativeFactoryVariants(() -> List.of(SozMinibossInstance.class, MegaChopperBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozMinibossInstance(spawn);
                    }
                    return new MegaChopperBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.POINDEXTER, S3kZoneSet.S3KL,
                nativeFactoryVariants(() -> List.of(SozEndBossInstance.class, PoindexterBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) return new SozEndBossInstance(spawn);
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new PoindexterBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.SPIKER, S3kZoneSet.S3KL,
                nativeFactory(() -> SpikerBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new SpikerBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.BUBBLES_BADNIK, S3kZoneSet.S3KL,
                nativeFactory(() -> BubblesBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new BubblesBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.MANTIS, S3kZoneSet.S3KL,
                nativeFactory(() -> MantisBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MantisBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.TUNNELBOT, S3kZoneSet.S3KL,
                nativeFactory(() -> TunnelbotBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new TunnelbotBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.AIZ_MINIBOSS_CUTSCENE, S3kZoneSet.SKL,
                nativeFactoryVariants(() -> List.of(CluckoidBadnikInstance.class, AizMinibossCutsceneInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new CluckoidBadnikInstance(spawn);
                    }
                    return new AizMinibossCutsceneInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.AIZ_MINIBOSS,
                nativeFactoryVariants(() -> List.of(MhzMinibossTreeInstance.class, AizMinibossInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        if (currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                            return new MhzMinibossTreeInstance(spawn);
                        }
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizMinibossInstance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.AIZ_END_BOSS,
                nativeFactoryVariants(() -> List.of(MhzMinibossInstance.class, AizEndBossInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        if (currentRomZoneId() == Sonic3kZoneIds.ZONE_MHZ) {
                            return new MhzMinibossInstance(spawn);
                        }
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new AizEndBossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_MINIBOSS,
                nativeFactory(() -> HczMinibossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HczMinibossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.HCZ_END_BOSS,
                nativeFactory(() -> HczEndBossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new HczEndBossInstance(spawn);
                }));
        registerZoneSetBound(Sonic3kObjectIds.CNZ_MINIBOSS, S3kZoneSet.S3KL,
                nativeFactory(() -> CnzMinibossInstance.class,
                        (spawn, registry) -> new CnzMinibossInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.CNZ_MINIBOSS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DEZ,
                nativeFactory(() -> DezMinibossInstance.class,
                        (spawn, registry) -> new DezMinibossInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.CNZ_END_BOSS, S3kZoneSet.S3KL,
                nativeFactory(() -> CnzEndBossInstance.class,
                        (spawn, registry) -> new CnzEndBossInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.CNZ_END_BOSS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DEZ,
                nativeFactory(() -> DezEndBossInstance.class,
                        (spawn, registry) -> new DezEndBossInstance(spawn)));
        factories.put(Sonic3kObjectIds.FBZ_MINIBOSS,
                nativeFactoryVariants(() -> List.of(SozHyudoroControllerObjectInstance.class, FbzMinibossInstance.class),
                        (spawn, registry) -> {
                    if (getCurrentZoneSet() != S3kZoneSet.S3KL) {
                        return new SozHyudoroControllerObjectInstance(spawn);
                    }
                    return new FbzMinibossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.FBZ2_SUBBOSS,
                nativeFactoryVariants(() -> List.of(SozHyudoroArtTriggerObjectInstance.class, Fbz2SubbossInstance.class),
                        (spawn, registry) -> {
                    if (getCurrentZoneSet() != S3kZoneSet.S3KL) {
                        return new SozHyudoroArtTriggerObjectInstance(spawn);
                    }
                    return new Fbz2SubbossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.FBZ_END_BOSS,
                nativeFactoryVariants(() -> List.of(SozHyudoroCapsuleObjectInstance.class, FbzEndBossInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new SozHyudoroCapsuleObjectInstance(spawn);
                    }
                    return new FbzEndBossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.FBZ_EXIT_HALL,
                nativeFactory(() -> FbzExitHallInstance.class,
                        (spawn, registry) -> new FbzExitHallInstance(spawn)));
        factories.put(Sonic3kObjectIds.FBZ_EXIT_DOOR,
                nativeFactory(() -> FbzExitDoorInstance.class,
                        (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.S3KL ? new FbzExitDoorInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.FBZ_EGG_PRISON,
                nativeFactory(() -> FbzEggPrisonInstance.class,
                        (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.S3KL ? new FbzEggPrisonInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        factories.put(Sonic3kObjectIds.FBZ_SPRING_PLUNGER,
                nativeFactory(() -> FbzSpringPlungerInstance.class,
                        (spawn, registry) -> getCurrentZoneSet() == S3kZoneSet.S3KL ? new FbzSpringPlungerInstance(spawn)
                        : new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), getCurrentZoneSet()))));
        registerSetBadnikFactory(Sonic3kObjectIds.CLAMER, S3kZoneSet.S3KL,
                nativeFactory(() -> ClamerObjectInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new ClamerObjectInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.SPARKLE,
                nativeFactoryVariants(() -> List.of(SpikebonkerBadnikInstance.class, SparkleBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $A4 is Obj_Spikebonker (sonic3k.asm:199000); S3KL $A4 is
                        // Obj_Sparkle. The two object tables share the number.
                        return new SpikebonkerBadnikInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new SparkleBadnikInstance(spawn);
                }));
        registerBadnikFactory(Sonic3kObjectIds.BATBOT,
                nativeFactoryVariants(() -> List.of(ChainspikeBadnikInstance.class, BatbotBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        // SKL $A5 is Obj_Chainspike (sonic3k.asm:199239); S3KL $A5 is
                        // Obj_Batbot. The two object tables share the number.
                        return new ChainspikeBadnikInstance(spawn);
                    }
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new BatbotBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.PENGUINATOR, S3kZoneSet.S3KL,
                nativeFactory(() -> PenguinatorBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new PenguinatorBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.STAR_POINTER, S3kZoneSet.S3KL,
                nativeFactoryVariants(() -> List.of(LrzBoulderCutsceneObjectInstance.class, StarPointerBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new LrzBoulderCutsceneObjectInstance(spawn);
                    }
                    return new StarPointerBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.SNALE_BLASTER, S3kZoneSet.S3KL,
                nativeFactory(() -> SnaleBlasterBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new SnaleBlasterBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.ORBINAUT, S3kZoneSet.S3KL,
                nativeFactory(() -> OrbinautBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new OrbinautBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.RIBOT, S3kZoneSet.S3KL,
                nativeFactory(() -> RibotBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new RibotBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.CORKEY, S3kZoneSet.S3KL,
                nativeFactory(() -> CorkeyBadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new CorkeyBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.FLYBOT_767, S3kZoneSet.S3KL,
                nativeFactory(() -> Flybot767BadnikInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new Flybot767BadnikInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_MINIBOSS,
                nativeFactory(() -> IczMinibossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczMinibossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.ICZ_END_BOSS,
                nativeFactory(() -> IczEndBossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new IczEndBossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_MINIBOSS,
                nativeFactory(() -> MgzMinibossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MgzMinibossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_END_BOSS,
                nativeFactory(() -> MgzEndBossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MgzEndBossInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.MGZ_END_BOSS_KNUX,
                nativeFactory(() -> MgzEndBossKnuxInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet != S3kZoneSet.S3KL) {
                        return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                    }
                    return new MgzEndBossKnuxInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.MHZ1_CUTSCENE_KNUCKLES, S3kZoneSet.S3KL,
                nativeFactoryVariants(() -> List.of(Mhz1CutsceneKnucklesInstance.class, BlasterBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        return new Mhz1CutsceneKnucklesInstance(spawn);
                    }
                    return new BlasterBadnikInstance(spawn);
                }));
        registerSetBadnikFactory(Sonic3kObjectIds.MHZ1_CUTSCENE_BUTTON, S3kZoneSet.S3KL,
                nativeFactoryVariants(() -> List.of(Mhz1CutsceneButtonInstance.class, TechnoSqueekBadnikInstance.class),
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.SKL) {
                        return new Mhz1CutsceneButtonInstance(spawn);
                    }
                    return new TechnoSqueekBadnikInstance(spawn);
                }));
        factories.put(Sonic3kObjectIds.CUTSCENE_KNUCKLES,
                nativeFactoryVariants(() -> List.of(CutsceneKnucklesHcz2Instance.class, CutsceneKnucklesCnz2AInstance.class, CutsceneKnucklesCnz2BInstance.class, CutsceneKnucklesLbz1Instance.class, CutsceneKnucklesLbz2Instance.class, CutsceneKnucklesMhz1Instance.class, CutsceneKnucklesMhz2Instance.class, CutsceneKnucklesLrz2Instance.class, CutsceneKnucklesHpzInstance.class, CutsceneKnucklesSkIntroInstance.class, CutsceneKnucklesAiz2Instance.class),
                        (spawn, registry) -> {
                    // ROM: Obj_CutsceneKnuckles uses subtype as longword index into
                    // CutsceneKnuckles_Index: 0=AIZ1, 4=AIZ2, 8=HCZ2, 12=CNZ2A, 16=CNZ2B, etc.
                    int subtype = spawn.subtype();
                    if (subtype == 8) {
                        return new CutsceneKnucklesHcz2Instance(spawn);
                    }
                    if (subtype == 12) {
                        return new CutsceneKnucklesCnz2AInstance(spawn);
                    }
                    if (subtype == 16) {
                        return new CutsceneKnucklesCnz2BInstance(spawn);
                    }
                    if (subtype == 0x14) {
                        return new CutsceneKnucklesLbz1Instance(spawn);
                    }
                    if (subtype == 0x18) {
                        return new CutsceneKnucklesLbz2Instance(spawn);
                    }
                    if (subtype == 0x1C) {
                        return new CutsceneKnucklesMhz1Instance(spawn);
                    }
                    if (subtype == 0x20) {
                        return new CutsceneKnucklesMhz2Instance(spawn);
                    }
                    if (subtype == 0x24) {
                        return new CutsceneKnucklesLrz2Instance(spawn);
                    }
                    if (subtype == 0x28) {
                        return new CutsceneKnucklesHpzInstance(spawn);
                    }
                    if (subtype == 0x30) {
                        return new CutsceneKnucklesSkIntroInstance(spawn);
                    }
                    // Default: AIZ2 variant (handles subtypes 0 and 4)
                    return new CutsceneKnucklesAiz2Instance(spawn);
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ1_ROBOTNIK,
                nativeFactory(() -> Lbz1RobotnikEventController.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new Lbz1RobotnikEventController(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ2_ROBOTNIK_SHIP,
                nativeFactory(() -> Lbz2RobotnikShipInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new Lbz2RobotnikShipInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_KNUX_PILLAR,
                nativeFactory(() -> LbzKnuxPillarInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzKnuxPillarInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_MINIBOSS,
                nativeFactory(() -> LbzMinibossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzMinibossInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_FINAL_BOSS_1,
                nativeFactory(() -> LbzFinalBoss1Instance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzFinalBoss1Instance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_END_BOSS,
                nativeFactory(() -> LbzEndBossInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzEndBossInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_FINAL_BOSS_2,
                nativeFactory(() -> LbzFinalBoss2Instance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzFinalBoss2Instance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_FINAL_BOSS_KNUX,
                nativeFactory(() -> LbzFinalBoss1Instance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzFinalBoss1Instance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_MINIBOSS_BOX,
                nativeFactory(() -> LbzMinibossBoxInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzMinibossBoxInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerStockZoneBound(Sonic3kObjectIds.LBZ_MINIBOSS_BOX_KNUX,
                nativeFactory(() -> LbzMinibossBoxKnuxInstance.class,
                        (spawn, registry) -> {
                    S3kZoneSet zoneSet = getCurrentZoneSet();
                    if (zoneSet == S3kZoneSet.S3KL && currentRomZoneId() == Sonic3kZoneIds.ZONE_LBZ) {
                        return new LbzMinibossBoxKnuxInstance(spawn);
                    }
                    return new PlaceholderObjectInstance(spawn, getPrimaryName(spawn.objectId(), zoneSet));
                }));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_WIRE_CAGE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzWireCageObjectInstance.class,
                        (spawn, registry) -> new FbzWireCageObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_WIRE_CAGE_STATIONARY, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzWireCageStationaryObjectInstance.class,
                        (spawn, registry) -> new FbzWireCageStationaryObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_FLOATING_PLATFORM, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzFloatingPlatformObjectInstance.class,
                        (spawn, registry) -> new FbzFloatingPlatformObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_CHAIN_LINK, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzChainLinkObjectInstance.class,
                        (spawn, registry) -> new FbzChainLinkObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.FBZ_MAGNETIC_SPIKE_BALL,
                S3kZoneSet.S3KL, Sonic3kZoneIds.ZONE_FBZ,
                nativeFactory(() -> FbzMagneticSpikeBallObjectInstance.class,
                        (spawn, registry) -> new FbzMagneticSpikeBallObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.FBZ_MAGNETIC_PLATFORM,
                S3kZoneSet.S3KL, Sonic3kZoneIds.ZONE_FBZ,
                nativeFactory(() -> FbzMagneticPlatformObjectInstance.class,
                        (spawn, registry) -> new FbzMagneticPlatformObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_SNAKE_PLATFORM, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzSnakePlatformObjectInstance.class,
                        (spawn, registry) -> new FbzSnakePlatformObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_BENT_PIPE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzBentPipeObjectInstance.class,
                        (spawn, registry) -> new FbzBentPipeObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_ROTATING_PLATFORM, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzRotatingPlatformObjectInstance.class,
                        (spawn, registry) -> new FbzRotatingPlatformObjectInstance(spawn)));
        factories.put(Sonic3kObjectIds.FBZ_DEZ_PLAYER_LAUNCHER,
                nativeFactory(() -> FbzDezPlayerLauncherObjectInstance.class,
                        (spawn, registry) -> new FbzDezPlayerLauncherObjectInstance(spawn)));
        ObjectFactory disappearingPlatformOrHpzTeleporter = (spawn, registry) -> {
            if (getCurrentZoneSet() == S3kZoneSet.S3KL) {
                return new FbzDisappearingPlatformObjectInstance(spawn);
            }
            return new SSZHPZTeleporterObjectInstance(spawn);
        };
        factories.put(Sonic3kObjectIds.FBZ_DISAPPEARING_PLATFORM,
                disappearingPlatformOrHpzTeleporter);
        factoryEntries.put(Sonic3kObjectIds.FBZ_DISAPPEARING_PLATFORM,
                new FactoryEntry(disappearingPlatformOrHpzTeleporter,
                        context -> context.zoneSet() == S3kZoneSet.S3KL
                                || (context.source() == S3kObjectCreationContext.Source.STOCK
                                && context.zoneSet() == S3kZoneSet.SKL
                                && (context.stockRomZoneId().orElse(-1)
                                        == Sonic3kZoneIds.ZONE_HPZ
                                || context.stockRomZoneId().orElse(-1)
                                        == Sonic3kZoneIds.ZONE_SSZ))));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_SCREW_DOOR, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzScrewDoorObjectInstance.class,
                        (spawn, registry) -> new FbzScrewDoorObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_SPINNING_POLE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzSpinningPoleObjectInstance.class,
                        (spawn, registry) -> new FbzSpinningPoleObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_PROPELLER, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzPropellerObjectInstance.class,
                        (spawn, registry) -> new FbzPropellerObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_PISTON, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzPistonObjectInstance.class,
                        (spawn, registry) -> new FbzPistonObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_PLATFORM_BLOCKS, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzPlatformBlocksObjectInstance.class,
                        (spawn, registry) -> new FbzPlatformBlocksObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_MISSILE_LAUNCHER, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzMissileLauncherObjectInstance.class,
                        (spawn, registry) -> new FbzMissileLauncherObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_WALL_MISSILE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzWallMissileObjectInstance.class,
                        (spawn, registry) -> new FbzWallMissileObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_MINE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzMineObjectInstance.class,
                        (spawn, registry) -> new FbzMineObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_ELEVATOR, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzElevatorObjectInstance.class,
                        (spawn, registry) -> new FbzElevatorObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_TRAP_SPRING, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzTrapSpringObjectInstance.class,
                        (spawn, registry) -> new FbzTrapSpringObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_FLAMETHROWER, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzFlamethrowerObjectInstance.class,
                        (spawn, registry) -> new FbzFlamethrowerObjectInstance(spawn)));
        registerZoneSetBound(Sonic3kObjectIds.FBZ_SPIDER_CRANE, S3kZoneSet.S3KL,
                nativeFactory(() -> FbzSpiderCraneObjectInstance.class,
                        (spawn, registry) -> new FbzSpiderCraneObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.FBZ_MAGNETIC_PENDULUM,
                S3kZoneSet.S3KL, Sonic3kZoneIds.ZONE_FBZ,
                nativeFactory(() -> FbzMagneticPendulumObjectInstance.class,
                        (spawn, registry) -> new FbzMagneticPendulumObjectInstance(spawn)));
        // Lava Reef's SKL object set reuses ids the S3KL set spends on Launch Base.
        // Id $1E is Obj_LRZDashElevator there (sonic3k.asm:88427).
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_SPIN_LAUNCHER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzDashElevatorObjectInstance.class,
                        (spawn, registry) -> new LrzDashElevatorObjectInstance(spawn)));
        // Id $19 is Obj_LRZDoor in the SKL set (sonic3k.asm:88061); $1A, $1C and $1D are
        // Obj_LRZBigDoor, Obj_LRZButtonHorizontal and Obj_LRZShootingTrigger, which the S3KL set
        // does not spend at all.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_CUP_ELEVATOR_POLE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzDoorObjectInstance.class,
                        (spawn, registry) -> new LrzDoorObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.LRZ_BIG_DOOR,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzBigDoorObjectInstance.class,
                        (spawn, registry) -> new LrzBigDoorObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.LRZ_BUTTON_HORIZONTAL,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzButtonHorizontalObjectInstance.class,
                        (spawn, registry) -> new LrzButtonHorizontalObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.LRZ_SHOOTING_TRIGGER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzShootingTriggerObjectInstance.class,
                        (spawn, registry) -> new LrzShootingTriggerObjectInstance(spawn)));
        // Id $15 is Obj_LRZCorkscrew in the SKL set (sonic3k.asm:87540); the S3KL set spends it on
        // Obj_LBZPlayerLauncher.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_PLAYER_LAUNCHER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzCorkscrewObjectInstance.class,
                        (spawn, registry) -> new LrzCorkscrewObjectInstance(spawn)));
        // Id $17 is Obj_LRZSinkingRock in the SKL set (sonic3k.asm:87944); the S3KL set spends it
        // on Obj_LBZRideGrapple.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_RIDE_GRAPPLE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSinkingRockObjectInstance.class,
                        (spawn, registry) -> new LrzSinkingRockObjectInstance(spawn)));
        // Id $16 is Obj_LRZWallRide in the SKL set (sonic3k.asm:87739); the S3KL set spends it on
        // Obj_LBZFlameThrower.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_FLAME_THROWER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzWallRideObjectInstance.class,
                        (spawn, registry) -> new LrzWallRideObjectInstance(spawn)));
        // Id $18 is Obj_LRZFallingSpike in the SKL set (sonic3k.asm:87992); the S3KL set spends it
        // on Obj_LBZCupElevator.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_CUP_ELEVATOR,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzFallingSpikeObjectInstance.class,
                        (spawn, registry) -> new LrzFallingSpikeObjectInstance(spawn)));
        // Id $1B is Obj_LRZFireballLauncher in the SKL set (sonic3k.asm:88197); the S3KL set
        // spends it on Obj_LBZPipePlug.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_PIPE_PLUG,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzFireballLauncherObjectInstance.class,
                        (spawn, registry) -> new LrzFireballLauncherObjectInstance(spawn)));
        // Id $1F is Obj_LRZLavaFall in the SKL set (sonic3k.asm:88816); the S3KL set spends it on
        // Obj_LBZLoweringGrapple.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_LOWERING_GRAPPLE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzLavaFallObjectInstance.class,
                        (spawn, registry) -> new LrzLavaFallObjectInstance(spawn)));
        // Id $20 is Obj_LRZSwingingSpikeBall in the SKL set (sonic3k.asm:88698); the S3KL set
        // spends it on the MGZ/LBZ smashing pillar.
        registerStockRomZoneBound(Sonic3kObjectIds.MGZLBZ_SMASHING_PILLAR_ALT,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSwingingSpikeBallObjectInstance.class,
                        (spawn, registry) -> new LrzSwingingSpikeBallObjectInstance(spawn)));
        // Id $21 is Obj_LRZSmashingSpikePlatform in the SKL set (sonic3k.asm:88584); the S3KL
        // set spends it on Obj_LBZGateLaser.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_GATE_LASER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSmashingSpikePlatformObjectInstance.class,
                        (spawn, registry) -> new LrzSmashingSpikePlatformObjectInstance(spawn)));
        // Id $99 is Obj_Fireworm in the SKL set (sonic3k.asm:196297); the S3KL set spends it on
        // Obj_HCZMiniboss, which is the name the id constant carries.
        registerStockBadnikRomZoneBound(Sonic3kObjectIds.HCZ_MINIBOSS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> FirewormBadnikInstance.class,
                        (spawn, registry) -> new FirewormBadnikInstance(spawn)));
        // Id $9A is Obj_Iwamodoki in the SKL set (sonic3k.asm:188133); the S3KL set spends it on
        // Obj_HCZEndBoss, which is the name the id constant carries.
        registerStockBadnikRomZoneBound(Sonic3kObjectIds.HCZ_END_BOSS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> IwamodokiBadnikInstance.class,
                        (spawn, registry) -> new IwamodokiBadnikInstance(spawn)));
        // Id $9B is Obj_Toxomister in the SKL set (sonic3k.asm, ROM $8FD48); the S3KL set spends
        // it on Obj_Bubbles, which is the name the id constant carries.
        registerStockBadnikRomZoneBound(Sonic3kObjectIds.BUBBLES_BADNIK,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> ToxomisterBadnikInstance.class,
                        (spawn, registry) -> new ToxomisterBadnikInstance(spawn)));
        // Id $9C is Obj_LRZRockCrusher in the SKL set (sonic3k.asm:197095); the S3KL set spends
        // it on Obj_Spiker, which is the name the id constant carries.
        registerStockRomZoneBound(Sonic3kObjectIds.SPIKER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzRockCrusherObjectInstance.class,
                        (spawn, registry) -> new LrzRockCrusherObjectInstance(spawn)));
        // Id $9D is Obj_LRZMiniboss in the SKL set (sonic3k.asm:160077); the S3KL set spends it
        // on Obj_Mantis, which is the name the id constant carries. Its one placement is in
        // act 1, far past the current cold-route frontier.
        registerStockRomZoneBound(Sonic3kObjectIds.MANTIS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> com.openggf.game.sonic3k.objects.bosses.LrzMinibossInstance.class,
                        (spawn, registry) -> new com.openggf.game.sonic3k.objects.bosses
                        .LrzMinibossInstance(spawn)));
        // Ids $2B and $2C are Obj_LRZOrbitingSpikeBallHorizontal and
        // Obj_LRZOrbitingSpikeBallVertical in the SKL set (sonic3k.asm:89195, :89195); the S3KL
        // set spends them on Obj_AIZFlippingBridge and Obj_AIZCollapsingLogBridge, which are the
        // names the id constants carry. Both place only in Lava Reef act 2.
        registerStockRomZoneBound(Sonic3kObjectIds.AIZ_FLIPPING_BRIDGE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzOrbitingSpikeBallObjectInstance.class,
                        (spawn, registry) -> new LrzOrbitingSpikeBallObjectInstance(
                        spawn, LrzOrbitingSpikeBallObjectInstance.Axis.HORIZONTAL)));
        registerStockRomZoneBound(Sonic3kObjectIds.AIZ_COLLAPSING_LOG_BRIDGE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzOrbitingSpikeBallObjectInstance.class,
                        (spawn, registry) -> new LrzOrbitingSpikeBallObjectInstance(
                        spawn, LrzOrbitingSpikeBallObjectInstance.Axis.VERTICAL)));
        // Id $29 is Obj_LRZFlameThrower in the SKL set (sonic3k.asm:89273); the S3KL set spends
        // it on Obj_AIZDisappearingFloor, which is the name the id constant carries. Its own
        // subtype bit 7 picks the variant, exactly as bpl.s loc_43DC4 does (:89297).
        registerStockRomZoneBound(Sonic3kObjectIds.AIZ_DISAPPEARING_FLOOR,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzFlameThrowerObjectInstance.class,
                        (spawn, registry) -> new LrzFlameThrowerObjectInstance(spawn)));
        // Id $2D is Obj_LRZSolidMovingPlatforms in the SKL set (sonic3k.asm:51052); the S3KL set
        // spends it on Obj_AIZFallingLog, which is the name the id constant carries.
        registerStockRomZoneBound(Sonic3kObjectIds.AIZ_FALLING_LOG,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSolidMovingPlatformObjectInstance.class,
                        (spawn, registry) -> new LrzSolidMovingPlatformObjectInstance(spawn)));
        // Id $37 is Obj_LRZSpikeBallLauncher in the SKL set (sonic3k.asm:89894); the S3KL set
        // spends it on Obj_HCZWaterRush, which is the name the id constant carries. Its nine
        // placements are all in act 2.
        registerStockRomZoneBound(Sonic3kObjectIds.HCZ_WATER_RUSH,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSpikeBallLauncherObjectInstance.class,
                        (spawn, registry) -> new LrzSpikeBallLauncherObjectInstance(spawn)));
        // Id $22 is Obj_LRZSpikeBall in the SKL set (sonic3k.asm:88884); the S3KL set spends it
        // on Obj_LBZAlarm.
        registerStockRomZoneBound(Sonic3kObjectIds.LBZ_ALARM,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ,
                nativeFactory(() -> LrzSpikeBallObjectInstance.class,
                        (spawn, registry) -> new LrzSpikeBallObjectInstance(spawn)));
        registerStockRomZoneBound(0xAD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ,
                nativeFactory(() -> LrzBossPlatformObjectInstance.class,
                        (spawn, registry) -> new LrzBossPlatformObjectInstance(spawn)));
        registerStockRomZoneBound(0x9E,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ,
                nativeFactory(() -> LrzAutoscrollObjectInstance.class,
                        (spawn, registry) -> new LrzAutoscrollObjectInstance(spawn)));
        // SKL $B2: Obj_KnuxFinalBossCrane, placed in SSZ act 2.
        registerStockRomZoneBound(0xB2, S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCraneShip.class,
                        (spawn, registry) -> new SszCraneShip(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_MASTER_EMERALD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_HPZ,
                nativeFactory(() -> HPZMasterEmeraldObjectInstance.class,
                        (spawn, registry) -> new HPZMasterEmeraldObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_SUPER_EMERALD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_HPZ,
                nativeFactory(() -> HPZSuperEmeraldObjectInstance.class,
                        (spawn, registry) -> new HPZSuperEmeraldObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_SS_ENTRY_CONTROL,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_HPZ,
                nativeFactory(() -> HPZSSEntryControlObjectInstance.class,
                        (spawn, registry) -> new HPZSSEntryControlObjectInstance(spawn)));

        // Sky Sanctuary's SKL object set. The same numeric IDs carry S3KL names
        // (FBZ_ROTATING_PLATFORM $77, ICZ_CRUSHING_COLUMN $AF) whose factories are
        // S3KL-bound, so these are additional stock-zone entries rather than edits.
        registerStockRomZoneBound(Sonic3kObjectIds.FBZ_ROTATING_PLATFORM,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCutsceneBridgeObjectInstance.class,
                        (spawn, registry) -> new SszCutsceneBridgeObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.ICZ_CRUSHING_COLUMN,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCutsceneButtonObjectInstance.class,
                        (spawn, registry) -> new SszCutsceneButtonObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_FLOATING_PLATFORM,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszFloatingPlatformObjectInstance.class,
                        (spawn, registry) -> new SszFloatingPlatformObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_COLLAPSING_COLUMN,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCollapsingColumnObjectInstance.class,
                        (spawn, registry) -> new SszCollapsingColumnObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_COLLAPSING_BRIDGE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCollapsingBridgeObjectInstance.class,
                        (spawn, registry) -> new SszCollapsingBridgeObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_COLLAPSING_BRIDGE_DIAGONAL,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszCollapsingBridgeDiagonalObjectInstance.class,
                        (spawn, registry) -> new SszCollapsingBridgeDiagonalObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_BOUNCY_CLOUD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszBouncyCloudObjectInstance.class,
                        (spawn, registry) -> new SszBouncyCloudObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_ELEVATOR_BAR,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszElevatorBarObjectInstance.class,
                        (spawn, registry) -> new SszElevatorBarObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_ROTATING_PLATFORM,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszRotatingPlatformObjectInstance.class,
                        (spawn, registry) -> new SszRotatingPlatformObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_SWINGING_CARRIER,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszSwingingCarrierObjectInstance.class,
                        (spawn, registry) -> new SszSwingingCarrierObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.SSZ_RETRACTING_SPRING,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> SszRetractingSpringObjectInstance.class,
                        (spawn, registry) -> new SszRetractingSpringObjectInstance(spawn)));
        registerStockBadnikRomZoneBound(Sonic3kObjectIds.SSZ_EGG_ROBO,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_SSZ,
                nativeFactory(() -> EggRoboBadnikInstance.class,
                        (spawn, registry) -> new EggRoboBadnikInstance(spawn)));

        // The Doomsday Zone's SKL object set.
        registerStockRomZoneBound(Sonic3kObjectIds.DDZ_END_BOSS,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DDZ,
                nativeFactory(() -> DdzEndBossObjectInstance.class,
                        (spawn, registry) -> new DdzEndBossObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.DDZ_ASTEROID,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DDZ,
                nativeFactory(() -> DdzAsteroidObjectInstance.class,
                        (spawn, registry) -> new DdzAsteroidObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.DDZ_MISSILE,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DDZ,
                nativeFactory(() -> DdzMissileObjectInstance.class,
                        (spawn, registry) -> new DdzMissileObjectInstance(spawn)));

        // Obj_HPZSSEntryControl and its children belong to the $1701
        // sanctuary reached by SSEntryFlash_GoSS, as well as its engine alias.
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_MASTER_EMERALD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA,
                nativeFactory(() -> HPZMasterEmeraldObjectInstance.class,
                        (spawn, registry) -> new HPZMasterEmeraldObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_SUPER_EMERALD,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA,
                nativeFactory(() -> HPZSuperEmeraldObjectInstance.class,
                        (spawn, registry) -> new HPZSuperEmeraldObjectInstance(spawn)));
        registerStockRomZoneBound(Sonic3kObjectIds.HPZ_SS_ENTRY_CONTROL,
                S3kZoneSet.SKL, Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA,
                nativeFactory(() -> HPZSSEntryControlObjectInstance.class,
                        (spawn, registry) -> new HPZSSEntryControlObjectInstance(spawn)));

        registerCompetitionFactories();
        factories.forEach(this::registerSetOnly);
    }

    /**
     * Native arena placements use Sprite_Listing3, including IDs shared with
     * campaign objects. Restrict miniature consumers to the five real ROM arenas;
     * the campaign and custom-zone factories retain their own participant contract.
     */
    private void registerCompetitionFactories() {
        for (int zone = 0x0E; zone <= 0x12; zone++) {
            registerCompetitionArenaObject(zone, 0x02, CompetitionArenaObjectInstance.Kind.PATH_SWAP);
            registerCompetitionArenaObject(zone, 0x05, CompetitionArenaObjectInstance.Kind.ROCK);
            registerCompetitionArenaObject(zone, 0x07, CompetitionArenaObjectInstance.Kind.SPRING);
            registerCompetitionArenaObject(zone, 0x28, CompetitionArenaObjectInstance.Kind.INVISIBLE_PLATFORM);
            registerCompetitionArenaObject(zone, 0x33, CompetitionArenaObjectInstance.Kind.FLOOR_BUTTON);
            registerCompetitionArenaObject(zone, 0x38, CompetitionArenaObjectInstance.Kind.FAN);
            registerCompetitionArenaObject(zone, 0x4A, CompetitionArenaObjectInstance.Kind.BUMPER);
            registerCompetitionArenaObject(zone, 0x4F, CompetitionArenaObjectInstance.Kind.MUD);
            registerCompetitionArenaObject(zone, 0x5D, CompetitionArenaObjectInstance.Kind.TRIANGLE);
            registerCompetitionArenaObject(zone, 0x5E, CompetitionArenaObjectInstance.Kind.BLADE);
            registerCompetitionArenaObject(zone, 0x5F, CompetitionArenaObjectInstance.Kind.RETRACTING_SPRING);
            registerCompetitionArenaObject(zone, 0x60, CompetitionArenaObjectInstance.Kind.ELEPHANT);
            registerCompetitionArenaObject(zone, 0x61, CompetitionArenaObjectInstance.Kind.BALLOON);
            registerCompetitionArenaObject(zone, 0x62, CompetitionArenaObjectInstance.Kind.SAND_BAR);
            registerCompetitionArenaObject(zone, 0x63, CompetitionArenaObjectInstance.Kind.BUTTON);
            registerStockRomZoneBound(0x64, S3kZoneSet.S3KL, zone,
                    nativeFactory(() -> CompetitionItemObjectInstance.class,
                            (spawn, registry) -> new CompetitionItemObjectInstance(spawn)));
            registerStockRomZoneBound(0x65, S3kZoneSet.S3KL, zone,
                    nativeFactory(() -> CompetitionGoalObjectInstance.class,
                            (spawn, registry) -> new CompetitionGoalObjectInstance(spawn)));
            registerCompetitionArenaObject(zone, 0x66, CompetitionArenaObjectInstance.Kind.DRIPPER);
        }
    }

    private void registerCompetitionArenaObject(int zone, int id, CompetitionArenaObjectInstance.Kind kind) {
        registerStockRomZoneBound(id, S3kZoneSet.S3KL, zone,
                nativeFactory(() -> CompetitionArenaObjectInstance.class,
                        (spawn, registry) -> new CompetitionArenaObjectInstance(spawn, kind)));
    }

    @Override
    public ObjectInstance create(ObjectSpawn spawn) {
        if(spawn.objectKey()!=null) {
            if(!hasHostObjectKey(spawn.objectKey())) throw new IllegalArgumentException("No host factory registered for "+spawn.objectKey());
            return com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(spawn.objectKey())
                    ? com.openggf.level.objects.authored.AuthoredGizmos.create(spawn) : new S3kAuthoredGoalInstance(spawn);
        }
        ensureLoaded();
        S3kObjectCreationContext context = currentCreationContext();
        FactoryEntry entry = stockRomZoneFactoryEntries.getOrDefault(spawn.objectId(), List.of()).stream()
                .filter(candidate -> candidate.compatibility().test(context))
                .findFirst()
                .orElseGet(() -> factoryEntries.get(spawn.objectId()));
        if (entry == null) {
            return defaultFactory.create(spawn, this);
        }
        if (!entry.compatibility().test(context)) {
            return new PlaceholderObjectInstance(spawn,
                    getPrimaryName(spawn.objectId(), context.zoneSet()));
        }
        S3kObjectCreationContext previous = activeCreationContext;
        activeCreationContext = context;
        try {
            return entry.factory().create(spawn, this);
        } finally {
            activeCreationContext = previous;
        }
    }

    private FactoryEntry factoryEntry(int objectId, S3kObjectCreationContext context) {
        for (FactoryEntry candidate : stockRomZoneFactoryEntries.getOrDefault(objectId, List.of())) {
            if (candidate.compatibility().test(context)) {
                return candidate;
            }
        }
        return factoryEntries.get(objectId);
    }

    @Override
    protected ObjectFactory nativeFactoryFor(com.openggf.level.Level level, int objectId) {
        if (!(LevelOrigin.original(level) instanceof Sonic3kLevel sonic3k)) {
            return null;
        }
        var context = creationContext(sonic3k);
        var entry = factoryEntry(objectId, context);
        return entry != null && entry.compatibility().test(context) ? entry.factory() : null;
    }

    /** Returns whether a stock object factory is safe without a real ROM zone id. */
    public boolean canCreateInCustomZone(S3kZoneSet zoneSet, int objectId) {
        ensureLoaded();
        FactoryEntry entry = factoryEntries.get(objectId);
        return entry != null && entry.compatibility().test(S3kObjectCreationContext.custom(zoneSet));
    }

    @Override
    protected com.openggf.level.objects.ObjectRegistryCatalog.Semantics catalogSemantics(int objectId,
            com.openggf.level.objects.ObjectRegistryCatalog.Context source) {
        if (S3kZoneSet.forZone(source.zone()) == S3kZoneSet.SKL
                && (objectId == Sonic3kObjectIds.CNZ_MINIBOSS || objectId == 0x8B)) {
            // The SKL pointer table aliases $A6 to the DEZ miniboss; S3KL $A6
            // remains CNZ's different boss and must not inherit this restriction.
            var role = objectId == Sonic3kObjectIds.CNZ_MINIBOSS
                    ? com.openggf.level.objects.ObjectRegistryCatalog.Role.BOSS
                    : com.openggf.level.objects.ObjectRegistryCatalog.Role.OBJECT;
            return new com.openggf.level.objects.ObjectRegistryCatalog.Semantics(role,
                    com.openggf.level.objects.ObjectRegistryCatalog.PositionRule.UNVERIFIED,
                    List.of("Obj_SpriteMask / loc_86308 (docs/skdisasm/sonic3k.asm:181335-181376)"), List.of(),
                    List.of("An active native SpriteMask child/control is not representable by the current directed visual template; Puppet/Pose reject this appearance instead of dropping its silhouette/occlusion. Free retains native SAT controls. Obj_SpriteMask / loc_86308 (docs/skdisasm/sonic3k.asm:181335-181376)."));
        }
        // The selected FactoryEntry owns this byte's role. A base registration
        // trait must not leak through a different stock-zone override.
        return com.openggf.level.objects.ObjectRegistryCatalog.Semantics.NONE;
    }

    @Override
    protected java.util.Optional<com.openggf.level.objects.ObjectRegistryCatalog.AuxiliaryFactory> releasedAnimalFactory(
            com.openggf.level.objects.ObjectRegistryCatalog.Context context) {
        return java.util.Optional.of(new com.openggf.level.objects.ObjectRegistryCatalog.AuxiliaryFactory(
                "released-animal", "Native released animal", List.of("loc_2C924 (docs/skdisasm/sonic3k.asm:61089-61102)"),
                com.openggf.game.sonic3k.Sonic3kAnimalCatalog.variants(),
                com.openggf.level.objects.DestructionEffects.deferredAnimalWithoutPopup(-1, false).animalFactory()));
    }

    @Override
    protected com.openggf.level.objects.ObjectRegistryCatalog.Entry catalogEntry(int objectId,
            com.openggf.level.objects.ObjectRegistryCatalog.Context source) {
        ensureLoaded();
        var context = S3kObjectCreationContext.stock(S3kZoneSet.forZone(source.zone()), source.zone());
        var overrides = stockRomZoneFactoryEntries.getOrDefault(objectId, List.of());
        FactoryEntry selected = null;
        String selection = "none";
        for (int index = 0; index < overrides.size(); index++) {
            if (overrides.get(index).compatibility().test(context)) {
                selected = overrides.get(index);
                selection = "stock-zone-override-" + index;
                break;
            }
        }
        if (selected == null) {
            selected = factoryEntries.get(objectId);
            if (selected != null) selection = "pointer-table-entry";
        }
        var status = selected == null
                ? com.openggf.level.objects.ObjectRegistryCatalog.FactoryStatus.ABSENT
                : selected.compatibility().test(context)
                    ? com.openggf.level.objects.ObjectRegistryCatalog.FactoryStatus.REGISTERED
                    : com.openggf.level.objects.ObjectRegistryCatalog.FactoryStatus.CONTEXT_REJECTED;
        var semantics = catalogSemantics(objectId, source);
        if (selected != null && selected.role(context) != Role.UNRESOLVED && semantics.role() == Role.UNRESOLVED)
            semantics = new com.openggf.level.objects.ObjectRegistryCatalog.Semantics(selected.role(context),
                    semantics.positionRule(), semantics.routineCitations(), semantics.heldAppearanceRestrictions(),
                    semantics.unsupportedAppearanceRestrictions());
        return new com.openggf.level.objects.ObjectRegistryCatalog.Entry(objectId,
                getPrimaryName(objectId, context.zoneSet()), context.zoneSet().name(), status, selection,
                editorPreviewArtKey(objectId).orElse(""), true, semantics);
    }

    Set<Integer> stockZoneBoundFactoryIds() {
        ensureLoaded();
        return Set.copyOf(stockZoneBoundFactoryIds);
    }

    private void registerSetOnly(int objectId, ObjectFactory factory) {
        var role = registeredFactoryRole(objectId);
        factoryEntries.putIfAbsent(objectId, new FactoryEntry(factory, ignored -> true, role, role));
    }

    /** The same pointer-table byte can be an enemy in one set and a boss/controller in the other. */
    private void registerSetBadnikFactory(int objectId, S3kZoneSet badnikSet, ObjectFactory factory) {
        factories.put(objectId, factory);
        factoryEntries.put(objectId, new FactoryEntry(factory, ignored -> true,
                badnikSet == S3kZoneSet.S3KL ? Role.BADNIK : Role.UNRESOLVED,
                badnikSet == S3kZoneSet.SKL ? Role.BADNIK : Role.UNRESOLVED));
    }

    /** Registers a factory whose pointer-table identity is sufficient in custom zones. */
    private void registerZoneSetBound(int objectId, S3kZoneSet zoneSet, ObjectFactory factory) {
        factories.put(objectId, factory);
        factoryEntries.put(objectId, new FactoryEntry(factory,
                context -> context.zoneSet() == zoneSet));
    }

    private void registerStockZoneBound(int objectId, ObjectFactory factory) {
        registerStockZoneBound(objectId, Role.UNRESOLVED, Role.UNRESOLVED, factory);
    }

    private void registerStockZoneBound(int objectId, Role s3klRole, Role sklRole, ObjectFactory factory) {
        factories.put(objectId, factory);
        factoryEntries.put(objectId, new FactoryEntry(factory,
                context -> context.source() != S3kObjectCreationContext.Source.CUSTOM, s3klRole, sklRole));
        stockZoneBoundFactoryIds.add(objectId);
    }

    private void registerStockRomZoneBound(int objectId, S3kZoneSet zoneSet,
                                           int romZoneId, ObjectFactory factory) {
        registerStockRomZoneBound(objectId, zoneSet, romZoneId, factory, Role.UNRESOLVED);
    }

    private void registerStockBadnikRomZoneBound(int objectId, S3kZoneSet zoneSet,
                                                int romZoneId, ObjectFactory factory) {
        registerStockRomZoneBound(objectId, zoneSet, romZoneId, factory, Role.BADNIK);
    }

    private void registerStockRomZoneBound(int objectId, S3kZoneSet zoneSet,
                                           int romZoneId, ObjectFactory factory, Role role) {
        stockRomZoneFactoryEntries.computeIfAbsent(objectId, ignored -> new ArrayList<>())
                .add(new FactoryEntry(factory,
                        context -> context.source() == S3kObjectCreationContext.Source.STOCK
                                && context.zoneSet() == zoneSet
                                && context.stockRomZoneId().orElse(-1) == romZoneId, role, role));
        stockZoneBoundFactoryIds.add(objectId);
    }

    private S3kObjectCreationContext currentCreationContext() {
        com.openggf.level.Level current = currentLevel();
        if (current != null && LevelOrigin.original(current) instanceof Sonic3kLevel level) {
            return creationContext(level);
        }
        int romZoneId = currentRomZoneId();
        return romZoneId < 0
                ? S3kObjectCreationContext.legacy(S3kZoneSet.S3KL)
                : S3kObjectCreationContext.stock(S3kZoneSet.forZone(romZoneId), romZoneId);
    }

    private static S3kObjectCreationContext creationContext(Sonic3kLevel level) {
        return level.hasStockRomZoneIdentity()
                ? S3kObjectCreationContext.stock(level.getObjectZoneSet(), level.getZoneIndex())
                : S3kObjectCreationContext.custom(level.getObjectZoneSet());
    }

    @Override
    protected int currentRomZoneId() {
        return activeCreationContext == null
                ? super.currentRomZoneId()
                : activeCreationContext.stockRomZoneId().orElse(-1);
    }

    private S3kZoneSet getCurrentZoneSet() {
        if (activeCreationContext != null) {
            return activeCreationContext.zoneSet();
        }
        if (currentLevel() instanceof Sonic3kLevel level) {
            return level.getObjectZoneSet();
        }
        int romZoneId = currentRomZoneId();
        if (romZoneId < 0) {
            return S3kZoneSet.S3KL;
        }
        return S3kZoneSet.forZone(romZoneId);
    }

    /**
     * Returns the object name for the given zone set.
     * For S3KL (zones 0-6), delegates to {@link #getPrimaryName(int)}.
     * For SKL (zones 7-13), uses the SK Set 2 pointer table names.
     */
    public String getPrimaryName(int objectId, S3kZoneSet zoneSet) {
        if (zoneSet == S3kZoneSet.SKL) {
            return getSklName(objectId);
        }
        return getPrimaryName(objectId);
    }

    @Override
    public String objectTableName(int stockObjectId, com.openggf.game.modzone.ModObjectZoneSet table) {
        return getPrimaryName(stockObjectId, S3kZoneSet.valueOf(table.name()));
    }

    /**
     * Returns the object name from the SK Set 1 pointer table (S3KL).
     * Names match the disassembly label with the {@code Obj_} prefix stripped.
     * Used for zones 0-6 (AIZ, HCZ, MGZ, CNZ, FBZ, ICZ, LBZ).
     */
    @Override
    public String getPrimaryName(int objectId) {
        return switch (objectId) {
            case 0x00 -> "Ring";
            case 0x01 -> "Monitor";
            case 0x02 -> "PathSwap";
            case 0x03 -> "AIZHollowTree";
            case 0x04 -> "CollapsingPlatform";
            case 0x05 -> "AIZLRZEMZRock";
            case 0x06 -> "AIZRideVine";
            case 0x07 -> "Spring";
            case 0x08 -> "Spikes";
            case 0x09 -> "AIZ1Tree";
            case 0x0A -> "AIZ1ZiplinePeg";
            case 0x0C -> "AIZGiantRideVine";
            case 0x0D -> "BreakableWall";
            case 0x0E -> "TwistedRamp";
            case 0x0F -> "CollapsingBridge";
            case 0x10 -> "LBZTubeElevator";
            case 0x11 -> "LBZMovingPlatform";
            case 0x12 -> "LBZUnusedElevator";
            case 0x13 -> "LBZExplodingTrigger";
            case 0x14 -> "LBZTriggerBridge";
            case 0x15 -> "LBZPlayerLauncher";
            case 0x16 -> "LBZFlameThrower";
            case 0x17 -> "LBZRideGrapple";
            case 0x18 -> "LBZCupElevator";
            case 0x19 -> "LBZCupElevatorPole";
            case 0x1A -> "LBZUnusedTiltingBridge";
            case 0x1B -> "LBZPipePlug";
            case 0x1D -> "LBZUnusedBarPlatform";
            case 0x1E -> "LBZSpinLauncher";
            case 0x1F -> "LBZLoweringGrapple";
            case 0x20 -> "MGZLBZSmashingPillar";
            case 0x21 -> "LBZGateLaser";
            case 0x22 -> "LBZAlarm";
            case 0x23 -> "LBZUnusedForceFall";
            case 0x24 -> "AutomaticTunnel";
            case 0x26 -> "AutoSpin";
            case 0x27 -> "S2LavaMarker";
            case 0x28 -> "InvisibleBlock";
            case 0x29 -> "AIZDisappearingFloor";
            case 0x2A -> "CorkFloor";
            case 0x2B -> "AIZFlippingBridge";
            case 0x2C -> "AIZCollapsingLogBridge";
            case 0x2D -> "AIZFallingLog";
            case 0x2E -> "AIZSpikedLog";
            case 0x2F -> "StillSprite";
            case 0x30 -> "AnimatedStillSprite";
            case 0x31 -> "LBZRollingDrum";
            case 0x32 -> "AIZDrawBridge";
            case 0x33 -> "Button";
            case 0x34 -> "StarPost";
            case 0x35 -> "AIZForegroundPlant";
            case 0x36 -> "HCZBreakableBar";
            case 0x37 -> "HCZWaterRush";
            case 0x38 -> "HCZCGZFan";
            case 0x39 -> "HCZLargeFan";
            case 0x3A -> "HCZHandLauncher";
            case 0x3B -> "HCZWaterWall";
            case 0x3C -> "Door";
            case 0x3D -> "RetractingSpring";
            case 0x3E -> "HCZConveyorBelt";
            case 0x3F -> "HCZConveyorSpike";
            case 0x40 -> "HCZBlock";
            case 0x41 -> "CNZBalloon";
            case 0x42 -> "CNZCannon";
            case 0x43 -> "CNZRisingPlatform";
            case 0x44 -> "CNZTrapDoor";
            case 0x45 -> "CNZLightBulb";
            case 0x46 -> "CNZHoverFan";
            case 0x47 -> "CNZCylinder";
            case 0x48 -> "CNZVacuumTube";
            case 0x49 -> "CNZGiantWheel";
            case 0x4A -> "Bumper";
            case 0x4B -> "CNZTriangleBumpers";
            case 0x4C -> "CNZSpiralTube";
            case 0x4D -> "CNZBarberPoleSprite";
            case 0x4E -> "CNZWireCage";
            case 0x4F -> "SinkingMud";
            case 0x50 -> "MGZTwistingLoop";
            case 0x51 -> "FloatingPlatform";
            case 0x52 -> "MGZSmashingPillar";
            case 0x53 -> "MGZSwingingPlatform";
            case 0x54 -> "Bubbler";
            case 0x55 -> "MGZHeadTrigger";
            case 0x56 -> "MGZMovingSpikePlatform";
            case 0x57 -> "MGZTriggerPlatform";
            case 0x58 -> "MGZSwingingSpikeBall";
            case 0x59 -> "MGZDashTrigger";
            case 0x5A -> "MGZPulley";
            case 0x5B -> "MGZTopPlatform";
            case 0x5C -> "MGZTopLauncher";
            case 0x5D -> "CGZTriangleBumpers";
            case 0x5E -> "CGZBladePlatform";
            case 0x5F -> "2PRetractingSpring";
            case 0x60 -> "BPZElephantBlock";
            case 0x61 -> "BPZBalloon";
            case 0x62 -> "DPZDisolvingSandBar";
            case 0x63 -> "DPZButton";
            case 0x64 -> "2PItem";
            case 0x65 -> "2PGoalMarker";
            case 0x66 -> "EMZDripper";
            case 0x67 -> "HCZSnakeBlocks";
            case 0x68 -> "HCZSpinningColumn";
            case 0x69 -> "HCZTwistingLoop";
            case 0x6A -> "InvisibleHurtBlockHorizontal";
            case 0x6B -> "InvisibleHurtBlockVertical";
            case 0x6C -> "TensionBridge";
            case 0x6D -> "HCZWaterSplash";
            case 0x6E -> "WaterDrop";
            case 0x6F -> "FBZWireCage";
            case 0x70 -> "FBZWireCageStationary";
            case 0x71 -> "FBZFloatingPlatform";
            case 0x72 -> "FBZChainLink";
            case 0x73 -> "FBZMagneticSpikeBall";
            case 0x74 -> "FBZMagneticPlatform";
            case 0x75 -> "FBZSnakePlatform";
            case 0x76 -> "FBZBentPipe";
            case 0x77 -> "FBZRotatingPlatform";
            case 0x78 -> "FBZDEZPlayerLauncher";
            case 0x79 -> "FBZDisappearingPlatform";
            case 0x7A -> "FBZScrewDoor";
            case 0x7B -> "FBZSpinningPole";
            case 0x7C -> "FBZPropeller";
            case 0x7D -> "FBZPiston";
            case 0x7E -> "FBZPlatformBlocks";
            case 0x7F -> "FBZMissileLauncher";
            case 0x80 -> "HiddenMonitor";
            case 0x81 -> "EggCapsule";
            case 0x82 -> "CutsceneKnuckles";
            case 0x83 -> "CutsceneButton";
            case 0x84 -> "AIZPlaneIntro";
            case 0x85 -> "SSEntryRing";
            case 0x86 -> "GumballMachine";
            case 0x87 -> "GumballTriangleBumper";
            case 0x88 -> "CNZWaterLevelCorkFloor";
            case 0x89 -> "CNZWaterLevelButton";
            case 0x8A -> "FBZExitHall";
            case 0x8B -> "SpriteMask";
            case 0x8C -> "Bloominator";
            case 0x8D -> "Rhinobot";
            case 0x8E -> "MonkeyDude";
            case 0x8F -> "CaterKillerJr";
            case 0x90 -> "AIZMinibossCutscene";
            case 0x91 -> "AIZMiniboss";
            case 0x92 -> "AIZEndBoss";
            case 0x93 -> "Jawz";
            case 0x94 -> "Blastoid";
            case 0x95 -> "Buggernaut";
            case 0x96 -> "TurboSpiker";
            case 0x97 -> "MegaChopper";
            case 0x98 -> "Poindexter";
            case 0x99 -> "HCZMiniboss";
            case 0x9A -> "HCZEndBoss";
            case 0x9B -> "BubblesBadnik";
            case 0x9C -> "Spiker";
            case 0x9D -> "Mantis";
            case 0x9E -> "Tunnelbot";
            case 0x9F -> "MGZMiniboss";
            case 0xA0 -> "MGZ2DrillingRobotnik";
            case 0xA1 -> "MGZEndBoss";
            case 0xA2 -> "MGZEndBossKnux";
            case 0xA3 -> "Clamer";
            case 0xA4 -> "Sparkle";
            case 0xA5 -> "Batbot";
            case 0xA6 -> "CNZMiniboss";
            case 0xA7 -> "CNZEndBoss";
            case 0xA8 -> "Blaster";
            case 0xA9 -> "TechnoSqueek";
            case 0xAA -> "FBZMiniboss";
            case 0xAB -> "FBZ2Subboss";
            case 0xAC -> "FBZEndBoss";
            case 0xAD -> "Penguinator";
            case 0xAE -> "StarPointer";
            case 0xAF -> "ICZCrushingColumn";
            case 0xB0 -> "ICZPathFollowPlatform";
            case 0xB1 -> "ICZBreakableWall";
            case 0xB2 -> "ICZFreezer";
            case 0xB3 -> "ICZSegmentColumn";
            case 0xB4 -> "ICZSwingingPlatform";
            case 0xB5 -> "ICZStalagtite";
            case 0xB6 -> "ICZIceCube";
            case 0xB7 -> "ICZIceSpikes";
            case 0xB8 -> "ICZHarmfulIce";
            case 0xB9 -> "ICZSnowPile";
            case 0xBA -> "ICZTensionPlatform";
            case 0xBB -> "ICZIceBlock";
            case 0xBC -> "ICZMiniboss";
            case 0xBD -> "ICZEndBoss";
            case 0xBE -> "SnaleBlaster";
            case 0xBF -> "Ribot";
            case 0xC0 -> "Orbinaut";
            case 0xC1 -> "Corkey";
            case 0xC2 -> "Flybot767";
            case 0xC3 -> "LBZ1Robotnik";
            case 0xC4 -> "LBZMinibossBox";
            case 0xC5 -> "LBZMinibossBoxKnux";
            case 0xC6 -> "LBZ2RobotnikShip";
            case 0xC8 -> "LBZKnuxPillar";
            case 0xC9 -> "LBZMiniboss";
            case 0xCA -> "LBZFinalBoss1";
            case 0xCB -> "LBZEndBoss";
            case 0xCC -> "LBZFinalBoss2";
            case 0xCD -> "LBZFinalBossKnux";
            case 0xCE -> "FBZExitDoor";
            case 0xCF -> "FBZEggPrison";
            case 0xD0 -> "FBZSpringPlunger";
            case 0xE0 -> "FBZWallMissile";
            case 0xE1 -> "FBZMine";
            case 0xE2 -> "FBZElevator";
            case 0xE3 -> "FBZTrapSpring";
            case 0xE4 -> "FBZFlamethrower";
            case 0xE5 -> "FBZSpiderCrane";
            case 0xE6 -> "PachinkoTriangleBumper";
            case 0xE7 -> "PachinkoFlipper";
            case 0xE8 -> "PachinkoEnergyTrap";
            case 0xE9 -> "PachinkoInvisibleUnknown";
            case 0xEA -> "PachinkoPlatform";
            case 0xEB -> "GumballItem";
            case 0xEC -> "PachinkoMagnetOrb";
            case 0xED -> "PachinkoItemOrb";
            case 0xFF -> "FBZMagneticPendulum";
            default -> String.format("S3K_Obj_%02X", objectId & 0xFF);
        };
    }

    /**
     * Returns the object name from the SK Set 2 pointer table (SKL).
     * Used for zones 7-13 (MHZ, SOZ, LRZ, SSZ, DEZ, DDZ).
     * Shared objects (Ring, Monitor, Spring, etc.) return the same name as S3KL.
     */
    private String getSklName(int objectId) {
        return switch (objectId) {
            case 0x00 -> "Ring";
            case 0x01 -> "Monitor";
            case 0x02 -> "PathSwap";
            case 0x03 -> "MHZTwistedVine";
            case 0x04 -> "CollapsingPlatform";
            case 0x05 -> "AIZLRZEMZRock";
            case 0x06 -> "MHZPulleyLift";
            case 0x07 -> "Spring";
            case 0x08 -> "Spikes";
            case 0x09 -> "MHZCurledVine";
            case 0x0A -> "MHZStickyVine";
            case 0x0B -> "MHZSwingBarHorizontal";
            case 0x0C -> "MHZSwingBarVertical";
            case 0x0D -> "BreakableWall";
            case 0x0E -> "TwistedRamp";
            case 0x0F -> "CollapsingBridge";
            case 0x10 -> "MHZSwingVine";
            case 0x11 -> "MHZMushroomPlatform";
            case 0x12 -> "MHZMushroomParachute";
            case 0x13 -> "MHZMushroomCatapult";
            case 0x14 -> "Updraft";
            case 0x15 -> "LRZCorkscrew";
            case 0x16 -> "LRZWallRide";
            case 0x17 -> "LRZSinkingRock";
            case 0x18 -> "LRZFallingSpike";
            case 0x19 -> "LRZDoor";
            case 0x1A -> "LRZBigDoor";
            case 0x1B -> "LRZFireballLauncher";
            case 0x1C -> "LRZButtonHorizontal";
            case 0x1D -> "LRZShootingTrigger";
            case 0x1E -> "LRZDashElevator";
            case 0x1F -> "LRZLavaFall";
            case 0x20 -> "LRZSwingingSpikeBall";
            case 0x21 -> "LRZSmashingSpikePlatform";
            case 0x22 -> "LRZSpikeBall";
            case 0x23 -> "MHZMushroomCap";
            case 0x24 -> "AutomaticTunnel";
            case 0x25 -> "LRZChainedPlatforms";
            case 0x26 -> "AutoSpin";
            case 0x27 -> "S2LavaMarker";
            case 0x28 -> "InvisibleBlock";
            case 0x29 -> "LRZFlameThrower";
            case 0x2A -> "CorkFloor";
            case 0x2B -> "LRZOrbitingSpikeBallH";
            case 0x2C -> "LRZOrbitingSpikeBallV";
            case 0x2D -> "LRZSolidMovingPlatforms";
            case 0x2E -> "LRZSolidRock";
            case 0x2F -> "StillSprite";
            case 0x30 -> "AnimatedStillSprite";
            case 0x31 -> "LRZCollapsingBridge";
            case 0x32 -> "LRZTurbineSprites";
            case 0x33 -> "Button";
            case 0x34 -> "StarPost";
            case 0x35 -> "AIZForegroundPlant";
            case 0x36 -> "HCZBreakableBar";
            case 0x37 -> "LRZSpikeBallLauncher";
            case 0x38 -> "SOZQuicksand";
            case 0x39 -> "SOZSpawningSandBlocks";
            case 0x3A -> "SOZPathSwap";
            case 0x3B -> "SOZLoopFallthrough";
            case 0x3C -> "Door";
            case 0x3D -> "RetractingSpring";
            case 0x3E -> "SOZPushableRock";
            case 0x3F -> "SOZSpringVine";
            case 0x40 -> "SOZRisingSandWall";
            case 0x41 -> "SOZLightSwitch";
            case 0x42 -> "SOZFloatingPillar";
            case 0x43 -> "SOZSwingingPlatform";
            case 0x44 -> "SOZBreakableSandRock";
            case 0x45 -> "SOZPushSwitch";
            case 0x46 -> "SOZDoor";
            case 0x47 -> "SOZSandCork";
            case 0x48 -> "SOZRapelWire";
            case 0x49 -> "SOZSolidSprites";
            case 0x4A -> "DEZFloatingPlatform";
            case 0x4B -> "DEZTiltingBridge";
            case 0x4C -> "DEZHangCarrier";
            case 0x4D -> "DEZTorpedoLauncher";
            case 0x4E -> "DEZLiftPad";
            case 0x4F -> "DEZStaircase";
            case 0x50 -> "DEZConveyorBelt";
            case 0x51 -> "FloatingPlatform";
            case 0x52 -> "DEZLightning";
            case 0x53 -> "DEZConveyorPad";
            case 0x54 -> "Bubbler";
            case 0x55 -> "DEZEnergyBridge";
            case 0x56 -> "DEZEnergyBridgeCurved";
            case 0x57 -> "DEZTunnelLauncher";
            case 0x58 -> "DEZGravitySwitch";
            case 0x59 -> "DEZTeleporter";
            case 0x5A -> "DEZGravityTube";
            case 0x5B -> "DEZGravitySwap";
            case 0x5C -> "DEZGravityHub";
            case 0x5D -> "DEZRetractingSpring";
            case 0x5E -> "DEZHoverMachine";
            case 0x5F -> "DEZGravityRoom";
            case 0x60 -> "DEZBumperWall";
            case 0x61 -> "DEZGravityPuzzle";
            case 0x6A -> "InvisibleHurtBlockHorizontal";
            case 0x6B -> "InvisibleHurtBlockVertical";
            case 0x6C -> "TensionBridge";
            case 0x6D -> "InvisibleShockBlock";
            case 0x6E -> "InvisibleLavaBlock";
            case 0x74 -> "SSZRetractingSpring";
            case 0x75 -> "SSZSwingingCarrier";
            case 0x76 -> "SSZRotatingPlatform";
            case 0x77 -> "SSZCutsceneBridge";
            case 0x78 -> "FBZDEZPlayerLauncher";
            case 0x79 -> "SSZHPZTeleporter";
            case 0x7A -> "SSZElevatorBar";
            case 0x7B -> "SSZCollapsingBridgeDiagonal";
            case 0x7C -> "SSZCollapsingBridge";
            case 0x7D -> "SSZBouncyCloud";
            case 0x7E -> "SSZCollapsingColumn";
            case 0x7F -> "SSZFloatingPlatform";
            case 0x80 -> "HiddenMonitor";
            case 0x81 -> "EggCapsule";
            case 0x82 -> "CutsceneKnuckles";
            case 0x83 -> "CutsceneButton";
            case 0x84 -> "AIZPlaneIntro";
            case 0x85 -> "SSEntryRing";
            case 0x86 -> "GumballMachine";
            case 0x87 -> "GumballTriangleBumper";
            case 0x88 -> "CNZWaterLevelCorkFloor";
            case 0x89 -> "CNZWaterLevelButton";
            case 0x8A -> "FBZExitHall";
            case 0x8B -> "SpriteMask";
            case 0x8C -> "Madmole";
            case 0x8D -> "Mushmeanie";
            case 0x8E -> "Dragonfly";
            case 0x8F -> "Butterdroid";
            case 0x90 -> "Cluckoid";
            case 0x91 -> "MHZMinibossTree";
            case 0x92 -> "MHZMiniboss";
            case 0x93 -> "MHZEndBoss";
            case 0x94 -> "Skorp";
            case 0x95 -> "Sandworm";
            case 0x96 -> "Rockn";
            case 0x97 -> "SOZMiniboss";
            case 0x98 -> "SOZEndBoss";
            case 0x99 -> "Fireworm";
            case 0x9A -> "Iwamodoki";
            case 0x9B -> "Toxomister";
            case 0x9C -> "LRZRockCrusher";
            case 0x9D -> "LRZMiniboss";
            case 0x9E -> "LRZ3Autoscroll";
            case 0xA0 -> "EggRobo";
            case 0xA1 -> "SSZGHZBoss";
            case 0xA2 -> "SSZMTZBoss";
            case 0xA3 -> "SSZEndBoss";
            case 0xA4 -> "Spikebonker";
            case 0xA5 -> "Chainspike";
            case 0xA6 -> "DEZMiniboss";
            case 0xA7 -> "DEZEndBoss";
            case 0xA8 -> "MHZ1CutsceneKnuckles";
            case 0xA9 -> "MHZ1CutsceneButton";
            case 0xAA -> "Hyudoro";
            case 0xAB -> "SOZCapsuleHyudoro";
            case 0xAC -> "SOZCapsule";
            case 0xAD -> "LRZ3Platform";
            case 0xAE -> "LRZ2CutsceneKnuckles";
            case 0xAF -> "SSZCutsceneButton";
            case 0xB0 -> "HPZMasterEmerald";
            case 0xB1 -> "HPZPaletteControl";
            case 0xB2 -> "KnuxFinalBossCrane";
            case 0xB3 -> "StartNewLevel";
            case 0xB4 -> "HPZSuperEmerald";
            case 0xB5 -> "HPZSSEntryControl";
            case 0xB6 -> "DDZEndBoss";
            case 0xB7 -> "DDZAsteroid";
            case 0xB8 -> "DDZMissile";
            default -> String.format("S3K_Obj_%02X", objectId & 0xFF);
        };
    }

    @Override
    public com.openggf.game.mutators.MonitorContent monitorContent(ObjectSpawn spawn) {
        if (spawn.objectId() != Sonic3kObjectIds.MONITOR && spawn.objectId() != Sonic3kObjectIds.HIDDEN_MONITOR) return null;
        return switch (spawn.subtype() & 0xF) {
            case 0 -> com.openggf.game.mutators.MonitorContent.EGGMAN;
            case 1 -> com.openggf.game.mutators.MonitorContent.LIFE;
            case 2 -> com.openggf.game.mutators.MonitorContent.EGGMAN;
            case 3 -> com.openggf.game.mutators.MonitorContent.RINGS;
            case 4 -> com.openggf.game.mutators.MonitorContent.SPEED_SHOES;
            case 5 -> com.openggf.game.mutators.MonitorContent.FIRE_SHIELD;
            case 6 -> com.openggf.game.mutators.MonitorContent.LIGHTNING_SHIELD;
            case 7 -> com.openggf.game.mutators.MonitorContent.BUBBLE_SHIELD;
            case 8 -> com.openggf.game.mutators.MonitorContent.INVINCIBILITY;
            case 9 -> com.openggf.game.mutators.MonitorContent.SUPER;
            default -> com.openggf.game.mutators.MonitorContent.EGGMAN;
        };
    }

    @Override
    public boolean isRingInstance(ObjectInstance object) {
        return object instanceof Sonic3kPlacedRingObjectInstance;
    }

    @Override
    public boolean isRingPlacement(ObjectSpawn spawn) {
        return spawn.objectId() == Sonic3kObjectIds.RING;
    }
}
