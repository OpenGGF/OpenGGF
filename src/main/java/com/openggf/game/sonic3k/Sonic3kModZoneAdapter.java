package com.openggf.game.sonic3k;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectRegistryCatalog;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.game.modzone.ModPaletteUsageValidator;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.modzone.ModZoneAdapter;
import com.openggf.game.modzone.ModZoneDataSelectDecorator;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.modzone.ModZoneRuntimeProfile;
import com.openggf.game.modzone.ModZoneStockObjects;

import java.io.IOException;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;

import static com.openggf.game.sonic3k.constants.Sonic3kObjectIds.*;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;

/** Sonic 3&amp;K host capability for additive format-v2 zone construction. */
public final class Sonic3kModZoneAdapter implements ModZoneAdapter, ModZoneDataSelectDecorator, ModZoneStockObjects {
    private final Sonic3kGameModule gameModule;

    public Sonic3kModZoneAdapter(Sonic3kGameModule gameModule) {
        this.gameModule = Objects.requireNonNull(gameModule, "gameModule");
    }

    private static final int AIZ = 1 << ZONE_AIZ, HCZ = 1 << ZONE_HCZ, MGZ = 1 << ZONE_MGZ, CNZ = 1 << ZONE_CNZ, FBZ = 1 << ZONE_FBZ,
            ICZ = 1 << ZONE_ICZ, LBZ = 1 << ZONE_LBZ, MHZ = 1 << ZONE_MHZ, SOZ = 1 << ZONE_SOZ, LRZ = 1 << ZONE_LRZ, DEZ = 1 << ZONE_DEZ,
            HPZ = 1 << ZONE_HPZ;

    /**
     * The zones, one bit each, in whose levels an object of the first half's list works and has its art; -1 for all.
     * Bosses, scenes and what only runs a bonus stage work nowhere else.
     */
    private static int zonesOfS3kl(int id) {
        return switch (id) {
            case COLLAPSING_PLATFORM -> AIZ | ICZ;
            case BREAKABLE_WALL -> AIZ | HCZ | MGZ | CNZ | LBZ;
            case COLLAPSING_BRIDGE -> HCZ | MGZ | FBZ | ICZ | LBZ;
            case STILL_SPRITE -> AIZ | HCZ | MGZ | FBZ | LBZ;
            case CORK_FLOOR -> AIZ | CNZ | FBZ | ICZ | LBZ;
            case FLOATING_PLATFORM -> AIZ | HCZ | MGZ;
            case DOOR -> HCZ | CNZ;
            case TENSION_BRIDGE -> HCZ | ICZ;
            case MGZLBZ_SMASHING_PILLAR, MGZLBZ_SMASHING_PILLAR_ALT -> MGZ | LBZ;
            case SINKING_MUD -> MGZ | 1 << ZONE_ALZ | 1 << ZONE_DPZ;
            case AIZLRZ_ROCK, AIZ_DISAPPEARING_FLOOR, AIZ_FLIPPING_BRIDGE, AIZ_COLLAPSING_LOG_BRIDGE, AIZ_FALLING_LOG, AIZ_SPIKED_LOG,
                    AIZ_DRAW_BRIDGE, AIZ_FOREGROUND_PLANT, ANIMATED_STILL_SPRITE -> AIZ;
            case HCZ_BREAKABLE_BAR, HCZ_WATER_RUSH, HCZ_CGZ_FAN, HCZ_LARGE_FAN, HCZ_HAND_LAUNCHER, HCZ_WATER_WALL, HCZ_CONVEYOR_BELT,
                    HCZ_CONVEYOR_SPIKE, HCZ_BLOCK, HCZ_SNAKE_BLOCKS, HCZ_SPINNING_COLUMN, HCZ_TWISTING_LOOP, HCZ_WATER_SPLASH,
                    HCZ_WATER_DROP, BUGGERNAUT, TURBO_SPIKER, MEGA_CHOPPER, POINDEXTER -> HCZ;
            case MGZ_TWISTING_LOOP, MGZ_SWINGING_PLATFORM, MGZ_HEAD_TRIGGER, MGZ_MOVING_SPIKE_PLATFORM, MGZ_TRIGGER_PLATFORM,
                    MGZ_SWINGING_SPIKE_BALL, MGZ_DASH_TRIGGER, MGZ_PULLEY, MGZ_TOP_PLATFORM, MGZ_TOP_LAUNCHER, BUBBLES_BADNIK, SPIKER,
                    MANTIS, TUNNELBOT -> MGZ;
            case CNZ_BALLOON, CNZ_CANNON, CNZ_RISING_PLATFORM, CNZ_TRAP_DOOR, CNZ_LIGHT_BULB, CNZ_HOVER_FAN, CNZ_CYLINDER, CNZ_VACUUM_TUBE,
                    CNZ_GIANT_WHEEL, CNZ_SPIRAL_TUBE, CNZ_BARBER_POLE, CNZ_WIRE_CAGE, CNZ_WATER_LEVEL_CORK_FLOOR, CNZ_WATER_LEVEL_BUTTON,
                    CLAMER, SPARKLE, BATBOT -> CNZ;
            case FBZ_WIRE_CAGE, FBZ_WIRE_CAGE_STATIONARY, FBZ_FLOATING_PLATFORM, FBZ_CHAIN_LINK, FBZ_SNAKE_PLATFORM, FBZ_BENT_PIPE,
                    FBZ_ROTATING_PLATFORM, FBZ_DEZ_PLAYER_LAUNCHER, FBZ_DISAPPEARING_PLATFORM, FBZ_SCREW_DOOR, FBZ_SPINNING_POLE,
                    FBZ_PROPELLER, FBZ_PISTON, FBZ_PLATFORM_BLOCKS, FBZ_MISSILE_LAUNCHER, BLASTER, TECHNOSQUEEK, FBZ_SPRING_PLUNGER,
                    FBZ_WALL_MISSILE, FBZ_MINE, FBZ_ELEVATOR, FBZ_TRAP_SPRING, FBZ_FLAMETHROWER, FBZ_SPIDER_CRANE -> FBZ;
            case PENGUINATOR, STAR_POINTER, ICZ_CRUSHING_COLUMN, ICZ_PATH_FOLLOW_PLATFORM, ICZ_BREAKABLE_WALL, ICZ_FREEZER,
                    ICZ_SEGMENT_COLUMN, ICZ_SWINGING_PLATFORM, ICZ_STALAGTITE, ICZ_ICE_CUBE, ICZ_ICE_SPIKES, ICZ_HARMFUL_ICE,
                    ICZ_SNOW_PILE, ICZ_TENSION_PLATFORM, ICZ_ICE_BLOCK -> ICZ;
            case LBZ_PLAYER_LAUNCHER, LBZ_FLAME_THROWER, LBZ_RIDE_GRAPPLE, LBZ_CUP_ELEVATOR, LBZ_CUP_ELEVATOR_POLE, LBZ_ALARM,
                    LBZ_ROLLING_DRUM, SNALE_BLASTER, RIBOT, ORBINAUT, CORKEY, FLYBOT_767 -> LBZ;
            case GUMBALL_TRIANGLE_BUMPER, GUMBALL_ITEM -> 1 << ZONE_GUMBALL;
            case BUTTON -> ~(MGZ | LBZ);
            // Three stages for two players only have colours for the players.
            case BLOOMINATOR, RHINOBOT, MONKEY_DUDE, CATERKILLER_JR, BLASTOID -> ~(1 << ZONE_ALZ | 1 << ZONE_DPZ | 1 << ZONE_CGZ);
            case RING, MONITOR, PATH_SWAP, SPRING, SPIKES, TWISTED_RAMP, AUTOMATIC_TUNNEL, AUTO_SPIN, INVISIBLE_BLOCK, STAR_POST,
                    RETRACTING_SPRING, BUBBLER, INVISIBLE_HURT_BLOCK_H, INVISIBLE_HURT_BLOCK_V, HIDDEN_MONITOR, EGG_CAPSULE, SS_ENTRY_RING -> -1;
            default -> 0;
        };
    }

    /** {@link #zonesOfS3kl} for the second half, whose list gives many numbers to other objects. */
    private static int zonesOfSkl(int id) {
        return switch (id) {
            case BREAKABLE_WALL -> MHZ | SOZ | LRZ;
            case COLLAPSING_BRIDGE -> SOZ | LRZ | HPZ;
            case STILL_SPRITE -> MHZ | SOZ | LRZ | DEZ;
            case ANIMATED_STILL_SPRITE -> SOZ | LRZ;
            case HCZ_WATER_DROP -> LRZ | HPZ;
            case MADMOLE, MUSHMEANIE, DRAGONFLY, BUTTERDROID, CLUCKOID -> MHZ;
            // The sand blocks and rocks, the ghosts' lights, the doors and Skorp, Sandworm and Rockn.
            case HCZ_CGZ_FAN, HCZ_LARGE_FAN, HCZ_HAND_LAUNCHER, HCZ_WATER_WALL, HCZ_CONVEYOR_BELT, HCZ_CONVEYOR_SPIKE, HCZ_BLOCK, CNZ_BALLOON,
                    CNZ_CANNON, CNZ_RISING_PLATFORM, CNZ_TRAP_DOOR, CNZ_LIGHT_BULB, CNZ_HOVER_FAN, CNZ_CYLINDER, CNZ_VACUUM_TUBE,
                    CNZ_GIANT_WHEEL, BLASTOID, BUGGERNAUT, TURBO_SPIKER -> SOZ;
            // The conveyor drums and turbines.
            case AIZLRZ_ROCK, LBZ_ROLLING_DRUM, AIZ_DRAW_BRIDGE, TENSION_BRIDGE -> LRZ;
            // The carriers, lifts, lightning and gravity machines, Spikebonker and Chainspike.
            case DOOR, CNZ_SPIRAL_TUBE, CNZ_BARBER_POLE, CNZ_WIRE_CAGE, SINKING_MUD, MGZ_TWISTING_LOOP, MGZLBZ_SMASHING_PILLAR,
                    MGZ_SWINGING_PLATFORM, MGZ_HEAD_TRIGGER, MGZ_MOVING_SPIKE_PLATFORM, MGZ_TRIGGER_PLATFORM,
                    MGZ_SWINGING_SPIKE_BALL, MGZ_DASH_TRIGGER, MGZ_PULLEY, MGZ_TOP_PLATFORM, MGZ_TOP_LAUNCHER, DEZ_RETRACTING_SPRING,
                    DEZ_HOVER_MACHINE, DEZ_GRAVITY_ROOM, DEZ_BUMPER_WALL, DEZ_GRAVITY_PUZZLE, HCZ_WATER_SPLASH, FBZ_DEZ_PLAYER_LAUNCHER,
                    SPARKLE, BATBOT -> DEZ;
            case RING, MONITOR, PATH_SWAP, SPRING, SPIKES, TWISTED_RAMP, AUTOMATIC_TUNNEL, AUTO_SPIN, INVISIBLE_BLOCK, BUTTON, STAR_POST,
                    RETRACTING_SPRING, INVISIBLE_HURT_BLOCK_H, INVISIBLE_HURT_BLOCK_V, HIDDEN_MONITOR, EGG_CAPSULE, SS_ENTRY_RING -> -1;
            default -> 0;
        };
    }

    /**
     * Whether {@code id} only works in one of the two acts, and {@code source} is the other one: that one does not load its
     * art, or has other ground in the place of the tiles that it is drawn with.
     */
    private static boolean otherActOnly(ModLevelSettings.SourceStage source, int id) {
        return switch (source.zone() << 1 | source.act()) {
            case ZONE_AIZ << 1 -> switch (id) {
                case AIZ_DISAPPEARING_FLOOR, AIZ_FLIPPING_BRIDGE, AIZ_COLLAPSING_LOG_BRIDGE, AIZ_SPIKED_LOG, AIZ_DRAW_BRIDGE, STILL_SPRITE, BUTTON,
                        BREAKABLE_WALL -> true;
                default -> false;
            };
            case ZONE_AIZ << 1 | 1 -> id == AIZ_FOREGROUND_PLANT;
            case ZONE_HCZ << 1 -> id == HCZ_WATER_DROP || id == HCZ_SPINNING_COLUMN || id == TENSION_BRIDGE;
            case ZONE_MGZ << 1 -> id == MANTIS;
            case ZONE_MGZ << 1 | 1 -> id == TUNNELBOT;
            case ZONE_FBZ << 1 -> id == FBZ_TRAP_SPRING || id == FBZ_SPIDER_CRANE;
            case ZONE_FBZ << 1 | 1 -> id == FBZ_PROPELLER || id == FBZ_PISTON || id == FBZ_MISSILE_LAUNCHER || id == FBZ_WALL_MISSILE;
            case ZONE_ICZ << 1 -> id == ICZ_SNOW_PILE || id == ICZ_TENSION_PLATFORM || id == ICZ_ICE_BLOCK;
            case ZONE_LBZ << 1 -> id == BREAKABLE_WALL;
            case ZONE_LBZ << 1 | 1 -> id == MGZLBZ_SMASHING_PILLAR || id == MGZLBZ_SMASHING_PILLAR_ALT;
            case ZONE_MHZ << 1 -> id == CLUCKOID;
            // The light switch and the blocks of sand.
            case ZONE_SOZ << 1 -> id == CNZ_BALLOON || id == CNZ_CYLINDER;
            case ZONE_SOZ << 1 | 1 -> id == HCZ_LARGE_FAN;
            // The turbine; the rocks and the drums.
            case ZONE_LRZ << 1 -> id == AIZ_DRAW_BRIDGE || id == BREAKABLE_WALL || id == COLLAPSING_BRIDGE;
            case ZONE_LRZ << 1 | 1 -> id == LBZ_ROLLING_DRUM || id == TENSION_BRIDGE || id == STILL_SPRITE;
            // The lift pad, the hover machine, the bumper wall and the gravity puzzle.
            case ZONE_DEZ << 1 | 1 -> switch (id) {
                case FBZ_DEZ_PLAYER_LAUNCHER, CNZ_WIRE_CAGE, DEZ_HOVER_MACHINE, DEZ_BUMPER_WALL, DEZ_GRAVITY_PUZZLE -> true;
                default -> false;
            };
            default -> false;
        };
    }

    @Override
    public boolean runsOutsideItsStage(ModObjectZoneSet family, ModLevelSettings.SourceStage source, int objectId) {
        var registry = (Sonic3kObjectRegistry) gameModule.createObjectRegistry();
        var set = S3kZoneSet.valueOf(family.name());
        if (!registry.canCreateInCustomZone(set, objectId)) return false;
        if (source == null) return true;
        int zones = set == S3kZoneSet.S3KL ? zonesOfS3kl(objectId) : zonesOfSkl(objectId);
        return (zones >> source.zone() & 1) != 0 && !otherActOnly(source, objectId)
                && ObjectRegistryCatalog.worksAlone(registry, new ObjectRegistryCatalog.Context(source.zone(), source.act()), objectId);
    }

    /** The tunnels, belts, loops and platforms whose ways the ROM lists by their coordinates in their stage. */
    @Override
    public BitSet boundToTheirPlace(ModObjectZoneSet family) {
        var bound = new BitSet();
        bound.set(AUTOMATIC_TUNNEL);
        if (S3kZoneSet.valueOf(family.name()) == S3kZoneSet.S3KL)
            for (int id : new int[] {HCZ_CONVEYOR_BELT, HCZ_CONVEYOR_SPIKE, HCZ_TWISTING_LOOP, CNZ_SPIRAL_TUBE, FBZ_SNAKE_PLATFORM}) bound.set(id);
        // The tunnel launcher of Death Egg.
        else bound.set(MGZ_TRIGGER_PLATFORM);
        return bound;
    }

    @Override
    public List<ObjectSpawn> placements(ModLevelSettings.SourceStage source) throws IOException {
        return new Sonic3kObjectPlacement(RomByteReader.fromRom(GameServices.rom().getRom())).load(source.zone(), source.act());
    }

    @Override
    public BitSet movingTiles(ModLevelSettings.SourceStage source) throws IOException {
        return Sonic3kPatternAnimator.movingTiles(RomByteReader.fromRom(GameServices.rom().getRom()), source.zone(), source.act());
    }

    @Override public int[] cycledColors(ModLevelSettings.SourceStage source) {
        return Sonic3kPaletteCycler.cycledColors(source.zone(), source.act());
    }

    /** The first line belongs to the player. */
    @Override public boolean groundMayUse(int paletteLine) { return paletteLine != 0; }

    @Override
    public void validate(String ownerModId, ModZoneLevelData level) {
        Objects.requireNonNull(ownerModId, "ownerModId");
        Objects.requireNonNull(level, "level");
        if (level.formatVersion() != 2) {
            throw new ModZoneRegistrationException(ownerModId,
                    "Sonic 3&K additive zones require formatVersion 2");
        }
        if (level.blockGridSide() != 8) {
            throw new ModZoneRegistrationException(ownerModId,
                    "Sonic 3&K runtime requires blockGridSide 8");
        }
        var source = level.settings().source();
        if (source != null && source.zone() > ZONE_DEZ_BOSS_SS_ARENA) {
            throw new ModZoneRegistrationException(ownerModId, "Sonic 3&K has no stage with zone number " + source.zone());
        }
        boolean hasStockObjects = level.objects().stream().anyMatch(spawn -> spawn.ownerModId() == null);
        if (hasStockObjects && level.hostMetadata().isEmpty()) {
            throw new ModZoneRegistrationException(ownerModId,
                    "S3K stock objects require an explicit objectZoneSet");
        }
        S3kZoneSet zoneSet = level.hostMetadata()
                .map(metadata -> S3kZoneSet.valueOf(metadata.objectZoneSet().name()))
                .orElse(S3kZoneSet.S3KL);
        Sonic3kObjectRegistry registry = (Sonic3kObjectRegistry) gameModule.createObjectRegistry();
        for (ObjectSpawn object : level.objects()) {
            if (object.ownerModId() == null
                    && !registry.canCreateInCustomZone(zoneSet, object.objectId())) {
                throw new ModZoneRegistrationException(ownerModId,
                        "MOD_S3K_STOCK_OBJECT_INCOMPATIBLE",
                        "Stock S3K object 0x%02X requires a real ROM zone identity"
                                .formatted(object.objectId() & 0xFF),
                        null, null);
            }
        }
        ModPaletteUsageValidator.validate(ownerModId, level, S3kHudPaletteUseContract::isShown);
        S3kCustomZonePaletteBridge.validateCreatorClaims(ownerModId, level.paletteClaims());
    }

    @Override
    public Level load(String ownerModId, ModZoneLevelData level) throws IOException {
        validate(ownerModId, level);
        S3kZoneSet zoneSet = level.hostMetadata()
                .map(metadata -> S3kZoneSet.valueOf(metadata.objectZoneSet().name()))
                .orElse(S3kZoneSet.S3KL);
        var loaded = Sonic3kLevel.inMemoryBuilder(level.zoneIndex(), level.patternBytes(),
                        level.chunkBytes(), level.blockBytes())
                .layout(level.width(), level.height(), level.foregroundMap(),
                        level.backgroundMap().orElse(null))
                .characterPalette(gameModule.getAdditiveLevelCharacterPalette())
                .paletteClaims(level.paletteClaims())
                .solidProfiles(level.solidHeights(), level.solidWidths(), level.solidAngles())
                .collisionIndices(level.primaryCollisionIndices(), level.secondaryCollisionIndices())
                .boundaries(level.minX(), level.maxX(), level.minY(), level.maxY())
                .objectZoneSet(zoneSet)
                .spawns(level.objects(), level.rings(),
                        gameModule.getAdditiveLevelRingSpriteSheet())
                .build();
        com.openggf.level.LevelCreations.install(loaded, com.openggf.game.modzone.ModZoneCreations.library(level));
        com.openggf.level.AuthoredRules.install(loaded,level.settings());
        com.openggf.level.LevelCreations.installLooks(loaded, com.openggf.game.modzone.ModZoneCreations.looks(level));
        return loaded;
    }

    @Override
    public ModZoneRuntimeProfile runtimeProfile(String ownerModId, ModZoneLevelData level) {
        validate(ownerModId, level);
        return ModZoneRuntimeProfile.flat(level.settings());
    }

    @Override
    public com.openggf.game.dataselect.DataSelectHostProfile decorateHostProfile(
            com.openggf.game.dataselect.DataSelectHostProfile inherited,
            java.util.function.Supplier<com.openggf.game.ZoneRegistry> effectiveZones,
            java.util.function.BiConsumer<String,
                    com.openggf.game.dataselect.ModZoneSaveFinding> saveFindingSink) {
        return new com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile(effectiveZones);
    }

    @Override
    public com.openggf.game.dataselect.DataSelectPresentationProvider decoratePresentationProvider(
            com.openggf.game.dataselect.DataSelectPresentationProvider inherited,
            com.openggf.game.dataselect.DataSelectHostProfile effectiveHostProfile) {
        return new com.openggf.game.dataselect.DataSelectPresentationProvider(
                com.openggf.game.sonic3k.dataselect.S3kDataSelectManager::new,
                new com.openggf.game.dataselect.DataSelectSessionController(effectiveHostProfile));
    }
}
