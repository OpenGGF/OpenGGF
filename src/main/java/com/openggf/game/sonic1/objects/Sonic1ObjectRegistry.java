package com.openggf.game.sonic1.objects;

import com.openggf.game.sonic1.Sonic1Level;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.badniks.Sonic1BallHogBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1BombBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1BurrobotBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1BuzzBomberBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1CaterkillerBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1ChopperBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1CrabmeatBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1JawsBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1MotobugBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1BatbrainBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1NewtronBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1OrbinautBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1RollerBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1YadrinBadnikInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1BossBlockInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1BossFireInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1LZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1MZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1SLZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1SYZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance;
import com.openggf.level.objects.AbstractObjectRegistry;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Object registry for Sonic the Hedgehog 1.
 * Uses factory-based registration following the Sonic 2 pattern.
 */
public class Sonic1ObjectRegistry extends AbstractObjectRegistry implements com.openggf.level.objects.MutatorPlacementClassifier , com.openggf.level.metadata.ObjectPropertyProvider, com.openggf.level.metadata.EditorPalettePolicyProvider, com.openggf.level.metadata.ObjectPreviewProvider {
    @Override public boolean hasHostObjectKey(String key) {
        return Sonic1SignpostObjectInstance.AUTHORED_GOAL_KEY.equals(key) || super.hasHostObjectKey(key);
    }
    @Override public java.util.List<String> browsableObjectKeys() {
        return java.util.stream.Stream.concat(super.browsableObjectKeys().stream(),
                java.util.stream.Stream.of(Sonic1SignpostObjectInstance.AUTHORED_GOAL_KEY)).toList();
    }
    @Override public boolean ownsHostObject(ObjectSpawn spawn, com.openggf.level.objects.ObjectInstance instance) {
        return super.ownsHostObject(spawn, instance) || spawn != null
                && Sonic1SignpostObjectInstance.AUTHORED_GOAL_KEY.equals(spawn.objectKey())
                && instance instanceof Sonic1SignpostObjectInstance
                && instance.getClass().getClassLoader() == Sonic1ObjectRegistry.class.getClassLoader()
                && spawn.equals(instance.getSpawn());
    }
    @Override public java.util.Optional<String> editorPreviewArtKey(String key) {
        return Sonic1SignpostObjectInstance.AUTHORED_GOAL_KEY.equals(key)
                ? java.util.Optional.of(com.openggf.level.objects.ObjectArtKeys.SIGNPOST) : java.util.Optional.empty();
    }
    @Override public com.openggf.level.objects.ObjectInstance create(ObjectSpawn spawn) {
        return Sonic1SignpostObjectInstance.AUTHORED_GOAL_KEY.equals(spawn.objectKey())
                ? new Sonic1SignpostObjectInstance(spawn) : super.create(spawn);
    }
    @Override public boolean isPaletteCellEditable(int line, int color) {
        return com.openggf.game.sonic1.Sonic1EditorPalettePolicy.isEditable(line, color);
    }
    @Override public com.openggf.level.metadata.ObjectPropertySchema objectProperties(int stockObjectId) {
        return Sonic1ObjectProperties.schema(stockObjectId);
    }
    @Override public com.openggf.level.metadata.ObjectPreview objectPreview(ObjectSpawn spawn) {
        if (spawn.objectKey() != null) return editorPreviewArtKey(spawn.objectKey())
                .map(key -> com.openggf.level.metadata.ObjectPreview.frame(key, 0))
                .orElseGet(com.openggf.level.metadata.ObjectPreview::empty);
        return staticPlacementPreview(spawn);
    }

    public static com.openggf.level.metadata.ObjectPreview staticPlacementPreview(ObjectSpawn spawn) {
        return Sonic1ObjectPreviews.preview(spawn);
    }

    @Override public java.util.Optional<String> editorPreviewArtKey(int objectId) {
        return switch(objectId) {
            case com.openggf.game.sonic1.constants.Sonic1ObjectIds.MONITOR -> java.util.Optional.of(com.openggf.level.objects.ObjectArtKeys.MONITOR);
            case com.openggf.game.sonic1.constants.Sonic1ObjectIds.SPRING -> java.util.Optional.of(com.openggf.level.objects.ObjectArtKeys.SPRING_VERTICAL);
            default -> java.util.Optional.empty();
        };
    }

    private Map<ObjectSpawn, List<RingSpawn>> ringSpawnMapping = Map.of();

    public void setRingSpawnMapping(Map<ObjectSpawn, List<RingSpawn>> mapping) {
        this.ringSpawnMapping = mapping != null ? mapping : Map.of();
    }

    /**
     * Returns the ring spawn mapping for the current level by reading from
     * {@link Sonic1Level} via {@link #currentLevel()}. Falls back to the locally-set
     * mapping (e.g. for tests that construct the registry without a live level).
     */
    private Map<ObjectSpawn, List<RingSpawn>> currentRingSpawnMapping() {
        if (currentLevel() instanceof com.openggf.level.objects.RingObjectPlacementMapping provider) {
            return provider.ringObjectPlacementMapping();
        }
        return ringSpawnMapping;
    }

    @Override
    public void reportCoverage(List<ObjectSpawn> spawns) {
        // ObjectManager calls this during level setup, before materializing placements.
        ensureLoaded();
    }

    @Override
    protected void registerDefaultFactories() {
        // ROM parity: each ring layout entry becomes a real ring object that
        // occupies a slot, spawns children via spawnChild (FindFreeObj equivalent),
        // and manages its own sparkle countdown. Rendering/collection by RingManager.
        factories.put(Sonic1ObjectIds.RING,
                nativeFactory(() -> Sonic1RingInstance.class,
                        (spawn, registry) -> {
                    List<RingSpawn> ringSpawns = currentRingSpawnMapping().get(spawn);
                    if (ringSpawns == null || ringSpawns.isEmpty()) {
                        // Fallback: single ring at spawn position
                        RingSpawn currentRing = currentLevel() == null ? null : currentLevel().getRings().stream()
                                .filter(ring -> ring.x() == spawn.x() && ring.y() == spawn.y())
                                .findFirst().orElse(null);
                        ringSpawns = List.of(currentRing != null ? currentRing : new RingSpawn(spawn.x(), spawn.y()));
                    }
                    return new Sonic1RingInstance(spawn, ringSpawns);
                }));
        factories.put(Sonic1ObjectIds.BREAKABLE_POLE,
                nativeFactory(() -> Sonic1PoleThatBreaksObjectInstance.class,
                        (spawn, registry) -> new Sonic1PoleThatBreaksObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.FLAPPING_DOOR,
                nativeFactory(() -> Sonic1FlappingDoorObjectInstance.class,
                        (spawn, registry) -> new Sonic1FlappingDoorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SPINNING_LIGHT,
                nativeFactory(() -> Sonic1SpinningLightObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpinningLightObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAMPPOST,
                nativeFactory(() -> Sonic1LamppostObjectInstance.class,
                        (spawn, registry) -> new Sonic1LamppostObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SIGNPOST,
                nativeFactory(() -> Sonic1SignpostObjectInstance.class,
                        (spawn, registry) -> new Sonic1SignpostObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.MONITOR,
                nativeFactory(() -> Sonic1MonitorObjectInstance.class,
                        (spawn, registry) -> new Sonic1MonitorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.ANIMALS,
                nativeFactory(() -> Sonic1AnimalsObjectInstance.class,
                        (spawn, registry) -> new Sonic1AnimalsObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.ROCK,
                nativeFactory(() -> Sonic1RockObjectInstance.class,
                        (spawn, registry) -> new Sonic1RockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.BRIDGE,
                nativeFactory(() -> Sonic1BridgeObjectInstance.class,
                        (spawn, registry) -> new Sonic1BridgeObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SCENERY,
                nativeFactory(() -> Sonic1SceneryObjectInstance.class,
                        (spawn, registry) -> new Sonic1SceneryObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SPIKES,
                nativeFactory(() -> Sonic1SpikeObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpikeObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SPRING,
                nativeFactory(() -> Sonic1SpringObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpringObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.GIANT_RING,
                nativeFactory(() -> Sonic1GiantRingObjectInstance.class,
                        (spawn, registry) -> new Sonic1GiantRingObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.PLATFORM,
                nativeFactory(() -> Sonic1PlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1PlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.COLLAPSING_LEDGE,
                nativeFactory(() -> Sonic1CollapsingLedgeObjectInstance.class,
                        (spawn, registry) -> new Sonic1CollapsingLedgeObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.BREAKABLE_WALL,
                nativeFactory(() -> Sonic1BreakableWallObjectInstance.class,
                        (spawn, registry) -> new Sonic1BreakableWallObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.EDGE_WALLS,
                nativeFactory(() -> Sonic1EdgeWallObjectInstance.class,
                        (spawn, registry) -> new Sonic1EdgeWallObjectInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.CHOPPER,
                nativeFactory(() -> Sonic1ChopperBadnikInstance.class,
                        (spawn, registry) -> new Sonic1ChopperBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.JAWS,
                nativeFactory(() -> Sonic1JawsBadnikInstance.class,
                        (spawn, registry) -> new Sonic1JawsBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.BURROBOT,
                nativeFactory(() -> Sonic1BurrobotBadnikInstance.class,
                        (spawn, registry) -> new Sonic1BurrobotBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.BUZZ_BOMBER,
                nativeFactory(() -> Sonic1BuzzBomberBadnikInstance.class,
                        (spawn, registry) -> new Sonic1BuzzBomberBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.CRABMEAT,
                nativeFactory(() -> Sonic1CrabmeatBadnikInstance.class,
                        (spawn, registry) -> new Sonic1CrabmeatBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.MOTOBUG,
                nativeFactory(() -> Sonic1MotobugBadnikInstance.class,
                        (spawn, registry) -> new Sonic1MotobugBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.NEWTRON,
                nativeFactory(() -> Sonic1NewtronBadnikInstance.class,
                        (spawn, registry) -> new Sonic1NewtronBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.CATERKILLER,
                nativeFactory(() -> Sonic1CaterkillerBadnikInstance.class,
                        (spawn, registry) -> new Sonic1CaterkillerBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.BATBRAIN,
                nativeFactory(() -> Sonic1BatbrainBadnikInstance.class,
                        (spawn, registry) -> new Sonic1BatbrainBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.YADRIN,
                nativeFactory(() -> Sonic1YadrinBadnikInstance.class,
                        (spawn, registry) -> new Sonic1YadrinBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.ROLLER,
                nativeFactory(() -> Sonic1RollerBadnikInstance.class,
                        (spawn, registry) -> new Sonic1RollerBadnikInstance(spawn)));
        factories.put(Sonic1ObjectIds.BUMPER,
                nativeFactory(() -> Sonic1BumperObjectInstance.class,
                        (spawn, registry) -> new Sonic1BumperObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.FLOATING_BLOCK,
                nativeFactory(() -> Sonic1FloatingBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1FloatingBlockObjectInstance(spawn,
                        currentRomZoneId())));
        factories.put(Sonic1ObjectIds.HARPOON,
                nativeFactory(() -> Sonic1HarpoonObjectInstance.class,
                        (spawn, registry) -> new Sonic1HarpoonObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SPIKED_POLE_HELIX,
                nativeFactory(() -> Sonic1SpikedPoleHelixObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpikedPoleHelixObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SWINGING_PLATFORM,
                nativeFactory(() -> Sonic1SwingingPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1SwingingPlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.MZ_BRICK,
                nativeFactory(() -> Sonic1MzBrickObjectInstance.class,
                        (spawn, registry) -> new Sonic1MzBrickObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SMASH_BLOCK,
                nativeFactory(() -> Sonic1SmashBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1SmashBlockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.CHAINED_STOMPER,
                nativeFactory(() -> Sonic1ChainedStomperObjectInstance.class,
                        (spawn, registry) -> new Sonic1ChainedStomperObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.PUSH_BLOCK,
                nativeFactory(() -> Sonic1PushBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1PushBlockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.BUTTON,
                nativeFactory(() -> Sonic1ButtonObjectInstance.class,
                        (spawn, registry) -> new Sonic1ButtonObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.MZ_GLASS_BLOCK,
                nativeFactory(() -> Sonic1GlassBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1GlassBlockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAVA_BALL_MAKER,
                nativeFactory(() -> Sonic1LavaBallMakerObjectInstance.class,
                        (spawn, registry) -> new Sonic1LavaBallMakerObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAVA_GEYSER_MAKER,
                nativeFactory(() -> Sonic1LavaGeyserMakerObjectInstance.class,
                        (spawn, registry) -> new Sonic1LavaGeyserMakerObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAVA_GEYSER,
                nativeFactory(() -> Sonic1LavaGeyserObjectInstance.class,
                        (spawn, registry) -> new Sonic1LavaGeyserObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAVA_TAG,
                nativeFactory(() -> Sonic1LavaTagObjectInstance.class,
                        (spawn, registry) -> new Sonic1LavaTagObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LAVA_WALL,
                nativeFactory(() -> Sonic1LavaWallObjectInstance.class,
                        (spawn, registry) -> new Sonic1LavaWallObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.MZ_LARGE_GRASSY_PLATFORM,
                nativeFactory(() -> Sonic1LargeGrassyPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1LargeGrassyPlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.BURNING_GRASS,
                nativeFactory(() -> Sonic1GrassFireObjectInstance.class,
                        (spawn, registry) -> new Sonic1GrassFireObjectInstance(
                        spawn.x(), spawn.y(), 0, null, null, spawn.subtype() == 0)));
        factories.put(Sonic1ObjectIds.WATERFALL_SOUND,
                nativeFactory(() -> Sonic1WaterfallSoundObjectInstance.class,
                        (spawn, registry) -> new Sonic1WaterfallSoundObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.GIANT_RING,
                nativeFactory(() -> Sonic1GiantRingObjectInstance.class,
                        (spawn, registry) -> new Sonic1GiantRingObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.HIDDEN_BONUS,
                nativeFactory(() -> Sonic1HiddenBonusObjectInstance.class,
                        (spawn, registry) -> new Sonic1HiddenBonusObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.COLLAPSING_FLOOR,
                nativeFactory(() -> Sonic1CollapsingFloorObjectInstance.class,
                        (spawn, registry) -> new Sonic1CollapsingFloorObjectInstance(
                        spawn, currentRomZoneId())));
        factories.put(Sonic1ObjectIds.MOVING_BLOCK,
                nativeFactory(() -> Sonic1MovingBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1MovingBlockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SPIKED_BALL_CHAIN,
                nativeFactory(() -> Sonic1SpikedBallChainObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpikedBallChainObjectInstance(spawn,
                        currentRomZoneId())));
        factories.put(Sonic1ObjectIds.BIG_SPIKED_BALL,
                nativeFactory(() -> Sonic1BigSpikedBallObjectInstance.class,
                        (spawn, registry) -> new Sonic1BigSpikedBallObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SLZ_ELEVATOR,
                nativeFactory(() -> Sonic1ElevatorObjectInstance.class,
                        (spawn, registry) -> new Sonic1ElevatorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SLZ_CIRCLING_PLATFORM,
                nativeFactory(() -> Sonic1CirclingPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1CirclingPlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SLZ_STAIRCASE,
                nativeFactory(() -> Sonic1StaircaseObjectInstance.class,
                        (spawn, registry) -> new Sonic1StaircaseObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LABYRINTH_BLOCK,
                nativeFactory(() -> Sonic1LabyrinthBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1LabyrinthBlockObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.GARGOYLE,
                nativeFactory(() -> Sonic1GargoyleObjectInstance.class,
                        (spawn, registry) -> new Sonic1GargoyleObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.LZ_CONVEYOR,
                nativeFactory(() -> Sonic1LZConveyorObjectInstance.class,
                        (spawn, registry) -> new Sonic1LZConveyorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.BUBBLES,
                nativeFactory(() -> Sonic1BubblesObjectInstance.class,
                        (spawn, registry) -> new Sonic1BubblesObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.WATERFALL,
                nativeFactory(() -> Sonic1WaterfallObjectInstance.class,
                        (spawn, registry) -> new Sonic1WaterfallObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_SMALL_DOOR,
                nativeFactory(() -> Sonic1SmallDoorObjectInstance.class,
                        (spawn, registry) -> new Sonic1SmallDoorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_CONVEYOR_BELT,
                nativeFactory(() -> Sonic1ConveyorBeltObjectInstance.class,
                        (spawn, registry) -> new Sonic1ConveyorBeltObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_SPINNING_PLATFORM,
                nativeFactory(() -> Sonic1SpinPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpinPlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_VANISHING_PLATFORM,
                nativeFactory(() -> Sonic1VanishingPlatformObjectInstance.class,
                        (spawn, registry) -> new Sonic1VanishingPlatformObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.PYLON,
                nativeFactory(() -> Sonic1PylonObjectInstance.class,
                        (spawn, registry) -> new Sonic1PylonObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.FAN,
                nativeFactory(() -> Sonic1FanObjectInstance.class,
                        (spawn, registry) -> new Sonic1FanObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SEESAW,
                nativeFactory(() -> Sonic1SeesawObjectInstance.class,
                        (spawn, registry) -> new Sonic1SeesawObjectInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.BOMB,
                nativeFactory(() -> Sonic1BombBadnikInstance.class,
                        (spawn, registry) -> new Sonic1BombBadnikInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.ORBINAUT,
                nativeFactory(() -> Sonic1OrbinautBadnikInstance.class,
                        (spawn, registry) -> new Sonic1OrbinautBadnikInstance(spawn)));
        factories.put(Sonic1ObjectIds.FLAMETHROWER,
                nativeFactory(() -> Sonic1FlamethrowerObjectInstance.class,
                        (spawn, registry) -> new Sonic1FlamethrowerObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.ELECTROCUTER,
                nativeFactory(() -> Sonic1ElectrocuterObjectInstance.class,
                        (spawn, registry) -> new Sonic1ElectrocuterObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_SPIN_CONVEYOR,
                nativeFactory(() -> Sonic1SpinConveyorObjectInstance.class,
                        (spawn, registry) -> new Sonic1SpinConveyorObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_SAW,
                nativeFactory(() -> Sonic1SawObjectInstance.class,
                        (spawn, registry) -> new Sonic1SawObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.GIRDER,
                nativeFactory(() -> Sonic1GirderBlockObjectInstance.class,
                        (spawn, registry) -> new Sonic1GirderBlockObjectInstance(spawn)));
        registerBadnikFactory(Sonic1ObjectIds.BALL_HOG,
                nativeFactory(() -> Sonic1BallHogBadnikInstance.class,
                        (spawn, registry) -> new Sonic1BallHogBadnikInstance(spawn)));
        factories.put(Sonic1ObjectIds.SBZ_STOMPER_DOOR,
                nativeFactory(() -> Sonic1StomperDoorObjectInstance.class,
                        (spawn, registry) -> new Sonic1StomperDoorObjectInstance(spawn,
                        currentRomZoneId())));
        factories.put(Sonic1ObjectIds.JUNCTION,
                nativeFactory(() -> Sonic1JunctionObjectInstance.class,
                        (spawn, registry) -> new Sonic1JunctionObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.RUNNING_DISC,
                nativeFactory(() -> Sonic1RunningDiscObjectInstance.class,
                        (spawn, registry) -> new Sonic1RunningDiscObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.INVISIBLE_BARRIER,
                nativeFactory(() -> Sonic1InvisibleBarrierObjectInstance.class,
                        (spawn, registry) -> new Sonic1InvisibleBarrierObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.TELEPORTER,
                nativeFactory(() -> Sonic1TeleporterObjectInstance.class,
                        (spawn, registry) -> new Sonic1TeleporterObjectInstance(spawn)));
        factories.put(Sonic1ObjectIds.GHZ_BOSS,
                nativeFactory(() -> Sonic1GHZBossInstance.class,
                        (spawn, registry) -> new Sonic1GHZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.MZ_BOSS,
                nativeFactory(() -> Sonic1MZBossInstance.class,
                        (spawn, registry) -> new Sonic1MZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.SYZ_BOSS,
                nativeFactory(() -> Sonic1SYZBossInstance.class,
                        (spawn, registry) -> new Sonic1SYZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.LZ_BOSS,
                nativeFactory(() -> Sonic1LZBossInstance.class,
                        (spawn, registry) -> new Sonic1LZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.SLZ_BOSS,
                nativeFactory(() -> Sonic1SLZBossInstance.class,
                        (spawn, registry) -> new Sonic1SLZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.SYZ_BOSS_BLOCK,
                nativeFactory(() -> Sonic1BossBlockInstance.class,
                        (spawn, registry) -> new Sonic1BossBlockInstance(spawn.subtype())));
        factories.put(Sonic1ObjectIds.BOSS_FIRE,
                nativeFactory(() -> Sonic1BossFireInstance.class,
                        (spawn, registry) -> new Sonic1BossFireInstance(spawn)));
        factories.put(Sonic1ObjectIds.FZ_BOSS,
                nativeFactory(() -> Sonic1FZBossInstance.class,
                        (spawn, registry) -> new Sonic1FZBossInstance(spawn)));
        factories.put(Sonic1ObjectIds.END_SONIC,
                nativeFactory(() -> Sonic1EndingSonicObjectInstance.class,
                        (spawn, registry) -> new Sonic1EndingSonicObjectInstance(spawn.x(), spawn.y())));
        factories.put(Sonic1ObjectIds.END_CHAOS,
                nativeFactory(() -> Sonic1EndingEmeraldsObjectInstance.class,
                        (spawn, registry) -> new Sonic1EndingEmeraldsObjectInstance(spawn.x(), spawn.y(), 0, 1)));
        factories.put(Sonic1ObjectIds.END_STH,
                nativeFactory(() -> Sonic1EndingSTHObjectInstance.class,
                        (spawn, registry) -> new Sonic1EndingSTHObjectInstance()));
        factories.put(Sonic1ObjectIds.EGG_PRISON, nativeFactoryVariants(() -> List.of(Sonic1EggPrisonButtonObjectInstance.class, Sonic1EggPrisonObjectInstance.class), (spawn, registry) -> {
            // ROM placement has two entries: subtype 0 (body) and subtype 1 (button).
            // Pri_Main creates sub-objects from Pri_Var; our engine loads each entry separately.
            if (spawn.subtype() == 1) {
                return new Sonic1EggPrisonButtonObjectInstance(spawn);
            }
            return new Sonic1EggPrisonObjectInstance(spawn);
        }));
        factories.put(Sonic1ObjectIds.SCRAP_EGGMAN,
                nativeFactory(() -> Sonic1ScrapEggmanInstance.class,
                        (spawn, registry) -> new Sonic1ScrapEggmanInstance(spawn)));
        factories.put(Sonic1ObjectIds.FALSE_FLOOR,
                nativeFactory(() -> Sonic1FalseFloorInstance.class,
                        (spawn, registry) -> new Sonic1FalseFloorInstance(spawn)));
    }

    @Override
    public String getPrimaryName(int objectId) {
        return switch (objectId) {
            case Sonic1ObjectIds.SONIC -> "Sonic";
            case Sonic1ObjectIds.BREAKABLE_POLE -> "PoleThatBreaks";
            case Sonic1ObjectIds.FLAPPING_DOOR -> "FlappingDoor";
            case Sonic1ObjectIds.SPINNING_LIGHT -> "SpinningLight";
            case Sonic1ObjectIds.SIGNPOST -> "Signpost";
            case Sonic1ObjectIds.BRIDGE -> "Bridge";
            case Sonic1ObjectIds.HARPOON -> "Harpoon";
            case Sonic1ObjectIds.SPIKED_POLE_HELIX -> "SpikedPoleHelix";
            case Sonic1ObjectIds.SWINGING_PLATFORM -> "SwingingPlatform";
            case Sonic1ObjectIds.PLATFORM -> "Platform";
            case Sonic1ObjectIds.COLLAPSING_LEDGE -> "CollapsingLedge";
            case Sonic1ObjectIds.SCENERY -> "Scenery";
            case Sonic1ObjectIds.BALL_HOG -> "BallHog";
            case Sonic1ObjectIds.CRABMEAT -> "Crabmeat";
            case Sonic1ObjectIds.CANNONBALL -> "Cannonball";
            case Sonic1ObjectIds.BUZZ_BOMBER -> "BuzzBomber";
            case Sonic1ObjectIds.BUZZ_BOMBER_MISSILE -> "BuzzBomberMissile";
            case Sonic1ObjectIds.MISSILE_DISSOLVE -> "MissileDissolve";
            case Sonic1ObjectIds.RING -> "Ring";
            case Sonic1ObjectIds.MONITOR -> "Monitor";
            case Sonic1ObjectIds.POWER_UP -> "PowerUp";
            case Sonic1ObjectIds.EXPLOSION_ITEM -> "ExplosionItem";
            case Sonic1ObjectIds.ANIMALS -> "Animals";
            case Sonic1ObjectIds.CHOPPER -> "Chopper";
            case Sonic1ObjectIds.JAWS -> "Jaws";
            case Sonic1ObjectIds.BURROBOT -> "Burrobot";
            case Sonic1ObjectIds.SPIKES -> "Spikes";
            case Sonic1ObjectIds.ROCK -> "Rock";
            case Sonic1ObjectIds.BREAKABLE_WALL -> "BreakableWall";
            case Sonic1ObjectIds.GHZ_BOSS -> "GHZBoss";
            case Sonic1ObjectIds.MZ_BOSS -> "MZBoss";
            case Sonic1ObjectIds.BOSS_FIRE -> "BossFire";
            case Sonic1ObjectIds.SYZ_BOSS -> "SYZBoss";
            case Sonic1ObjectIds.LZ_BOSS -> "LZBoss";
            case Sonic1ObjectIds.SLZ_BOSS -> "SLZBoss";
            case Sonic1ObjectIds.FZ_BOSS -> "FZBoss";
            case Sonic1ObjectIds.EGGMAN_CYLINDER -> "EggmanCylinder";
            case Sonic1ObjectIds.BOSS_PLASMA -> "BossPlasma";
            case Sonic1ObjectIds.SLZ_BOSS_SPIKEBALL -> "BossSpikeball";
            case Sonic1ObjectIds.SYZ_BOSS_BLOCK -> "BossBlock";
            case Sonic1ObjectIds.EGG_PRISON -> "EggPrison";
            case Sonic1ObjectIds.MOTOBUG -> "Motobug";
            case Sonic1ObjectIds.SPRING -> "Spring";
            case Sonic1ObjectIds.EDGE_WALLS -> "EdgeWalls";
            case Sonic1ObjectIds.MZ_BRICK -> "MzBrick";
            case Sonic1ObjectIds.NEWTRON -> "Newtron";
            case Sonic1ObjectIds.ROLLER -> "Roller";
            case Sonic1ObjectIds.BUMPER -> "Bumper";
            case Sonic1ObjectIds.BOSS_BALL -> "BossBall";
            case Sonic1ObjectIds.WATERFALL_SOUND -> "WaterfallSound";
            case Sonic1ObjectIds.GIANT_RING -> "GiantRing";
            case Sonic1ObjectIds.YADRIN -> "Yadrin";
            case Sonic1ObjectIds.MZ_GLASS_BLOCK -> "MzGlassBlock";
            case Sonic1ObjectIds.SMASH_BLOCK -> "SmashBlock";
            case Sonic1ObjectIds.COLLAPSING_FLOOR -> "CollapsingFloor";
            case Sonic1ObjectIds.MOVING_BLOCK -> "MovingBlock";
            case Sonic1ObjectIds.CHAINED_STOMPER -> "ChainedStomper";
            case Sonic1ObjectIds.PUSH_BLOCK -> "PushBlock";
            case Sonic1ObjectIds.BUTTON -> "Button";
            case Sonic1ObjectIds.LAVA_BALL_MAKER -> "LavaBallMaker";
            case Sonic1ObjectIds.LAVA_BALL -> "LavaBall";
            case Sonic1ObjectIds.LAVA_GEYSER_MAKER -> "LavaGeyserMaker";
            case Sonic1ObjectIds.LAVA_GEYSER -> "LavaGeyser";
            case Sonic1ObjectIds.LAVA_TAG -> "LavaTag";
            case Sonic1ObjectIds.LAVA_WALL -> "LavaWall";
            case Sonic1ObjectIds.MZ_LARGE_GRASSY_PLATFORM -> "MzLargeGrassyPlatform";
            case Sonic1ObjectIds.BURNING_GRASS -> "BurningGrass";
            case Sonic1ObjectIds.BATBRAIN -> "Batbrain";
            case Sonic1ObjectIds.FLOATING_BLOCK -> "FloatingBlock";
            case Sonic1ObjectIds.SPIKED_BALL_CHAIN -> "SpikedBallChain";
            case Sonic1ObjectIds.BIG_SPIKED_BALL -> "BigSpikedBall";
            case Sonic1ObjectIds.SLZ_ELEVATOR -> "Elevator";
            case Sonic1ObjectIds.SLZ_CIRCLING_PLATFORM -> "CirclingPlatform";
            case Sonic1ObjectIds.SLZ_STAIRCASE -> "Staircase";
            case Sonic1ObjectIds.PYLON -> "Pylon";
            case Sonic1ObjectIds.FAN -> "Fan";
            case Sonic1ObjectIds.SEESAW -> "Seesaw";
            case Sonic1ObjectIds.BOMB -> "Bomb";
            case Sonic1ObjectIds.ORBINAUT -> "Orbinaut";
            case Sonic1ObjectIds.LABYRINTH_BLOCK -> "LabyrinthBlock";
            case Sonic1ObjectIds.GARGOYLE -> "Gargoyle";
            case Sonic1ObjectIds.LZ_CONVEYOR -> "LZConveyor";
            case Sonic1ObjectIds.BUBBLES -> "Bubbles";
            case Sonic1ObjectIds.WATERFALL -> "Waterfall";
            case Sonic1ObjectIds.JUNCTION -> "Junction";
            case Sonic1ObjectIds.RUNNING_DISC -> "RunningDisc";
            case Sonic1ObjectIds.SBZ_SMALL_DOOR -> "SmallDoor";
            case Sonic1ObjectIds.SBZ_CONVEYOR_BELT -> "ConveyorBelt";
            case Sonic1ObjectIds.SBZ_SPINNING_PLATFORM -> "SpinPlatform";
            case Sonic1ObjectIds.SBZ_SAW -> "Saw";
            case Sonic1ObjectIds.SBZ_STOMPER_DOOR -> "StomperDoor";
            case Sonic1ObjectIds.SBZ_VANISHING_PLATFORM -> "VanishingPlatform";
            case Sonic1ObjectIds.FLAMETHROWER -> "Flamethrower";
            case Sonic1ObjectIds.ELECTROCUTER -> "Electrocuter";
            case Sonic1ObjectIds.SBZ_SPIN_CONVEYOR -> "SpinConveyor";
            case Sonic1ObjectIds.GIRDER -> "Girder";
            case Sonic1ObjectIds.INVISIBLE_BARRIER -> "InvisibleBarrier";
            case Sonic1ObjectIds.TELEPORTER -> "Teleporter";
            case Sonic1ObjectIds.CATERKILLER -> "Caterkiller";
            case Sonic1ObjectIds.LAMPPOST -> "Lamppost";
            case Sonic1ObjectIds.HIDDEN_BONUS -> "HiddenBonus";
            case Sonic1ObjectIds.END_SONIC -> "EndSonic";
            case Sonic1ObjectIds.END_CHAOS -> "EndChaos";
            case Sonic1ObjectIds.END_STH -> "EndSTH";
            case Sonic1ObjectIds.SCRAP_EGGMAN -> "ScrapEggman";
            case Sonic1ObjectIds.FALSE_FLOOR -> "FalseFloor";
            default -> String.format("S1_Obj_%02X", objectId & 0xFF);
        };
    }

    @Override
    public com.openggf.game.mutators.MonitorContent monitorContent(ObjectSpawn spawn) {
        if (spawn.objectId() != Sonic1ObjectIds.MONITOR) return null;
        return switch (spawn.subtype() & 0xF) {
            case 0 -> com.openggf.game.mutators.MonitorContent.STATIC;
            case 1 -> com.openggf.game.mutators.MonitorContent.EGGMAN;
            case 2 -> com.openggf.game.mutators.MonitorContent.LIFE;
            case 3 -> com.openggf.game.mutators.MonitorContent.SPEED_SHOES;
            case 4 -> com.openggf.game.mutators.MonitorContent.BASIC_SHIELD;
            case 5 -> com.openggf.game.mutators.MonitorContent.INVINCIBILITY;
            case 6 -> com.openggf.game.mutators.MonitorContent.RINGS;
            case 7 -> com.openggf.game.mutators.MonitorContent.S_MONITOR;
            case 8 -> com.openggf.game.mutators.MonitorContent.GOGGLES;
            case 9 -> com.openggf.game.mutators.MonitorContent.BROKEN_SHELL;
            default -> com.openggf.game.mutators.MonitorContent.STATIC;
        };
    }

    @Override
    public boolean isRingInstance(ObjectInstance object) {
        return object instanceof Sonic1RingInstance;
    }

    @Override
    public boolean isRingPlacement(ObjectSpawn spawn) {
        return spawn.objectId() == Sonic1ObjectIds.RING;
    }
}
