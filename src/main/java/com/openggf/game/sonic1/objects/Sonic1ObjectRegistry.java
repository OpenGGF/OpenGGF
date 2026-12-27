package com.openggf.game.sonic1.objects;

import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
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

    private int homeZone() {
        return currentLevel() == null ? currentRomZoneId() : com.openggf.level.AuthoredRules.homeZone(currentLevel());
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
                });
        factories.put(Sonic1ObjectIds.BREAKABLE_POLE,
                (spawn, registry) -> new Sonic1PoleThatBreaksObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.FLAPPING_DOOR,
                (spawn, registry) -> new Sonic1FlappingDoorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SPINNING_LIGHT,
                (spawn, registry) -> new Sonic1SpinningLightObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAMPPOST,
                (spawn, registry) -> new Sonic1LamppostObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SIGNPOST,
                (spawn, registry) -> new Sonic1SignpostObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.MONITOR,
                (spawn, registry) -> new Sonic1MonitorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.ANIMALS,
                (spawn, registry) -> new Sonic1AnimalsObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.ROCK,
                (spawn, registry) -> new Sonic1RockObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.BRIDGE,
                (spawn, registry) -> new Sonic1BridgeObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SCENERY,
                (spawn, registry) -> new Sonic1SceneryObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SPIKES,
                (spawn, registry) -> new Sonic1SpikeObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SPRING,
                (spawn, registry) -> new Sonic1SpringObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.GIANT_RING,
                (spawn, registry) -> new Sonic1GiantRingObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.PLATFORM,
                (spawn, registry) -> new Sonic1PlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.COLLAPSING_LEDGE,
                (spawn, registry) -> new Sonic1CollapsingLedgeObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.BREAKABLE_WALL,
                (spawn, registry) -> new Sonic1BreakableWallObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.EDGE_WALLS,
                (spawn, registry) -> new Sonic1EdgeWallObjectInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.CHOPPER,
                (spawn, registry) -> new Sonic1ChopperBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.JAWS,
                (spawn, registry) -> new Sonic1JawsBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.BURROBOT,
                (spawn, registry) -> new Sonic1BurrobotBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.BUZZ_BOMBER,
                (spawn, registry) -> new Sonic1BuzzBomberBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.CRABMEAT,
                (spawn, registry) -> new Sonic1CrabmeatBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.MOTOBUG,
                (spawn, registry) -> new Sonic1MotobugBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.NEWTRON,
                (spawn, registry) -> new Sonic1NewtronBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.CATERKILLER,
                (spawn, registry) -> new Sonic1CaterkillerBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.BATBRAIN,
                (spawn, registry) -> new Sonic1BatbrainBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.YADRIN,
                (spawn, registry) -> new Sonic1YadrinBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.ROLLER,
                (spawn, registry) -> new Sonic1RollerBadnikInstance(spawn));
        factories.put(Sonic1ObjectIds.BUMPER,
                (spawn, registry) -> new Sonic1BumperObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.FLOATING_BLOCK,
                (spawn, registry) -> new Sonic1FloatingBlockObjectInstance(spawn,
                        homeZone()));
        factories.put(Sonic1ObjectIds.HARPOON,
                (spawn, registry) -> new Sonic1HarpoonObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SPIKED_POLE_HELIX,
                (spawn, registry) -> new Sonic1SpikedPoleHelixObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SWINGING_PLATFORM,
                (spawn, registry) -> new Sonic1SwingingPlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.MZ_BRICK,
                (spawn, registry) -> new Sonic1MzBrickObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SMASH_BLOCK,
                (spawn, registry) -> new Sonic1SmashBlockObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.CHAINED_STOMPER,
                (spawn, registry) -> new Sonic1ChainedStomperObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.PUSH_BLOCK,
                (spawn, registry) -> new Sonic1PushBlockObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.BUTTON,
                (spawn, registry) -> new Sonic1ButtonObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.MZ_GLASS_BLOCK,
                (spawn, registry) -> new Sonic1GlassBlockObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAVA_BALL_MAKER,
                (spawn, registry) -> new Sonic1LavaBallMakerObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAVA_GEYSER_MAKER,
                (spawn, registry) -> new Sonic1LavaGeyserMakerObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAVA_GEYSER,
                (spawn, registry) -> new Sonic1LavaGeyserObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAVA_TAG,
                (spawn, registry) -> new Sonic1LavaTagObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LAVA_WALL,
                (spawn, registry) -> new Sonic1LavaWallObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.MZ_LARGE_GRASSY_PLATFORM,
                (spawn, registry) -> new Sonic1LargeGrassyPlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.BURNING_GRASS,
                (spawn, registry) -> new Sonic1GrassFireObjectInstance(
                        spawn.x(), spawn.y(), 0, null, null, spawn.subtype() == 0));
        factories.put(Sonic1ObjectIds.WATERFALL_SOUND,
                (spawn, registry) -> new Sonic1WaterfallSoundObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.GIANT_RING,
                (spawn, registry) -> new Sonic1GiantRingObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.HIDDEN_BONUS,
                (spawn, registry) -> new Sonic1HiddenBonusObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.COLLAPSING_FLOOR,
                (spawn, registry) -> new Sonic1CollapsingFloorObjectInstance(
                        spawn, homeZone()));
        factories.put(Sonic1ObjectIds.MOVING_BLOCK,
                (spawn, registry) -> new Sonic1MovingBlockObjectInstance(spawn, homeZone()));
        factories.put(Sonic1ObjectIds.SPIKED_BALL_CHAIN,
                (spawn, registry) -> new Sonic1SpikedBallChainObjectInstance(spawn,
                        homeZone()));
        factories.put(Sonic1ObjectIds.BIG_SPIKED_BALL,
                (spawn, registry) -> new Sonic1BigSpikedBallObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SLZ_ELEVATOR,
                (spawn, registry) -> new Sonic1ElevatorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SLZ_CIRCLING_PLATFORM,
                (spawn, registry) -> new Sonic1CirclingPlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SLZ_STAIRCASE,
                (spawn, registry) -> new Sonic1StaircaseObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LABYRINTH_BLOCK,
                (spawn, registry) -> new Sonic1LabyrinthBlockObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.GARGOYLE,
                (spawn, registry) -> new Sonic1GargoyleObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.LZ_CONVEYOR,
                (spawn, registry) -> new Sonic1LZConveyorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.BUBBLES,
                (spawn, registry) -> new Sonic1BubblesObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.WATERFALL,
                (spawn, registry) -> new Sonic1WaterfallObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_SMALL_DOOR,
                (spawn, registry) -> new Sonic1SmallDoorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_CONVEYOR_BELT,
                (spawn, registry) -> new Sonic1ConveyorBeltObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_SPINNING_PLATFORM,
                (spawn, registry) -> new Sonic1SpinPlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_VANISHING_PLATFORM,
                (spawn, registry) -> new Sonic1VanishingPlatformObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.PYLON,
                (spawn, registry) -> new Sonic1PylonObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.FAN,
                (spawn, registry) -> new Sonic1FanObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SEESAW,
                (spawn, registry) -> new Sonic1SeesawObjectInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.BOMB,
                (spawn, registry) -> new Sonic1BombBadnikInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.ORBINAUT,
                (spawn, registry) -> new Sonic1OrbinautBadnikInstance(spawn));
        factories.put(Sonic1ObjectIds.FLAMETHROWER,
                (spawn, registry) -> new Sonic1FlamethrowerObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.ELECTROCUTER,
                (spawn, registry) -> new Sonic1ElectrocuterObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_SPIN_CONVEYOR,
                (spawn, registry) -> new Sonic1SpinConveyorObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_SAW,
                (spawn, registry) -> new Sonic1SawObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.GIRDER,
                (spawn, registry) -> new Sonic1GirderBlockObjectInstance(spawn));
        registerBadnikFactory(Sonic1ObjectIds.BALL_HOG,
                (spawn, registry) -> new Sonic1BallHogBadnikInstance(spawn));
        factories.put(Sonic1ObjectIds.SBZ_STOMPER_DOOR,
                (spawn, registry) -> new Sonic1StomperDoorObjectInstance(spawn,
                        homeZone()));
        factories.put(Sonic1ObjectIds.JUNCTION,
                (spawn, registry) -> new Sonic1JunctionObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.RUNNING_DISC,
                (spawn, registry) -> new Sonic1RunningDiscObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.INVISIBLE_BARRIER,
                (spawn, registry) -> new Sonic1InvisibleBarrierObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.TELEPORTER,
                (spawn, registry) -> new Sonic1TeleporterObjectInstance(spawn));
        factories.put(Sonic1ObjectIds.GHZ_BOSS,
                (spawn, registry) -> new Sonic1GHZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.MZ_BOSS,
                (spawn, registry) -> new Sonic1MZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.SYZ_BOSS,
                (spawn, registry) -> new Sonic1SYZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.LZ_BOSS,
                (spawn, registry) -> new Sonic1LZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.SLZ_BOSS,
                (spawn, registry) -> new Sonic1SLZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.SYZ_BOSS_BLOCK,
                (spawn, registry) -> new Sonic1BossBlockInstance(spawn.subtype()));
        factories.put(Sonic1ObjectIds.BOSS_FIRE,
                (spawn, registry) -> new Sonic1BossFireInstance(spawn));
        factories.put(Sonic1ObjectIds.FZ_BOSS,
                (spawn, registry) -> new Sonic1FZBossInstance(spawn));
        factories.put(Sonic1ObjectIds.END_SONIC,
                (spawn, registry) -> new Sonic1EndingSonicObjectInstance(spawn.x(), spawn.y()));
        factories.put(Sonic1ObjectIds.END_CHAOS,
                (spawn, registry) -> new Sonic1EndingEmeraldsObjectInstance(spawn.x(), spawn.y(), 0, 1));
        factories.put(Sonic1ObjectIds.END_STH,
                (spawn, registry) -> new Sonic1EndingSTHObjectInstance());
        factories.put(Sonic1ObjectIds.EGG_PRISON, (spawn, registry) -> {
            // ROM placement has two entries: subtype 0 (body) and subtype 1 (button).
            // Pri_Main creates sub-objects from Pri_Var; our engine loads each entry separately.
            if (spawn.subtype() == 1) {
                return new Sonic1EggPrisonButtonObjectInstance(spawn);
            }
            return new Sonic1EggPrisonObjectInstance(spawn);
        });
        factories.put(Sonic1ObjectIds.SCRAP_EGGMAN,
                (spawn, registry) -> new Sonic1ScrapEggmanInstance(spawn));
        factories.put(Sonic1ObjectIds.FALSE_FLOOR,
                (spawn, registry) -> new Sonic1FalseFloorInstance(spawn));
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

    // Ani_Sign (_anim/Signpost.asm:5-12) holds the Eggman face. Its pole
    // ends 32 pixels below the origin in Map_Sign_internal (_maps/Signpost.asm:4-15).
    private static final List<SignPiece> SUPPLY_SIGN = List.of(
            new SignPiece(com.openggf.level.objects.ObjectArtKeys.SIGNPOST, 0, 32));

    @Override
    public List<SignPiece> supplySign() { return SUPPLY_SIGN; }

    @Override
    public SupplyPlatform supplyPlatform(int zone, int act) {
        return switch (zone) {
            // Plat_Main (_incObj/18 Platforms.asm:25-43) selects the zone mapping.
            // Plat_Stationary (_incObj/18 Platforms.asm:154-155) still permits rider sag.
            case Sonic1ZoneConstants.ZONE_GHZ -> new SupplyPlatform(Sonic1ObjectIds.PLATFORM, 0, 12, false);
            case Sonic1ZoneConstants.ZONE_SYZ -> new SupplyPlatform(Sonic1ObjectIds.PLATFORM, 0, 10, false);
            // MBlock_Var and MBlock_Main (_incObj/52 Moving Blocks.asm:26-68).
            // The double block is stationary. Only $28 selects the short striped sheet,
            // so hold it before MBlock_UpDown (_incObj/52 Moving Blocks.asm:231-243).
            case Sonic1ZoneConstants.ZONE_MZ -> new SupplyPlatform(Sonic1ObjectIds.MOVING_BLOCK, 0x10, 8, false);
            case Sonic1ZoneConstants.ZONE_SBZ, Sonic1ZoneConstants.ZONE_FZ ->
                    new SupplyPlatform(Sonic1ObjectIds.MOVING_BLOCK, 0x28, 8, true);
            // LBlk_Var (_incObj/61 LZ Blocks.asm:23-54) frame 1 with LBlk_Stationary (_incObj/61 LZ Blocks.asm:96-97).
            case Sonic1ZoneConstants.ZONE_LZ -> new SupplyPlatform(Sonic1ObjectIds.LABYRINTH_BLOCK, 0x10, 12, false);
            // Elev_Var2 (_incObj/59 SLZ Elevators.asm:30-48) arms travel on contact.
            // Hold its initial pose. Plat_Main would force a falling platform in SLZ.
            case Sonic1ZoneConstants.ZONE_SLZ -> new SupplyPlatform(Sonic1ObjectIds.SLZ_ELEVATOR, 0, 8, true);
            default -> null;
        };
    }

    // Mon_Main (_incObj/26, 2E Monitors and Power-Ups.asm:19-62) copies the subtype into obAnim.
    // The FixBugs subtype guard only affects invalid boxes. All offered scripts are native.
    @Override
    public ObjectSpawn supplyMonitor(int x, int y, com.openggf.game.mutators.MonitorContent content) {
        return findSupplyMonitor(Sonic1ObjectIds.MONITOR, x, y, content);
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
    public boolean isGoalCapsule(ObjectSpawn spawn) {
        return spawn.objectId() == Sonic1ObjectIds.EGG_PRISON;
    }

    @Override
    public boolean isRingPlacement(ObjectSpawn spawn) {
        return spawn.objectId() == Sonic1ObjectIds.RING;
    }
}
