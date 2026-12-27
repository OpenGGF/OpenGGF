package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectRegistryCatalog;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.modzone.ModZoneAdapter;
import com.openggf.game.modzone.ModZoneDataSelectDecorator;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.modzone.ModZoneRuntimeProfile;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;

import java.io.IOException;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;

/** Sonic 2 host capability for additive mod-zone construction. */
public final class Sonic2ModZoneAdapter implements ModZoneAdapter, ModZoneDataSelectDecorator, ModZoneStockObjects {
    private final Sonic2GameModule gameModule;

    public Sonic2ModZoneAdapter(Sonic2GameModule gameModule) {
        this.gameModule = Objects.requireNonNull(gameModule, "gameModule");
    }

    /** The ROM zones whose object art a thing needs, one bit for each, or -1 for a thing that is drawn in every level. */
    private static int zonesOf(int id) {
        final int mtz = 1 << Sonic2ZoneConstants.ROM_ZONE_MTZ | 1 << Sonic2ZoneConstants.ROM_ZONE_MTZ_3, wfz = 1 << Sonic2ZoneConstants.ROM_ZONE_WFZ,
                htz = 1 << Sonic2ZoneConstants.ROM_ZONE_HTZ, ooz = 1 << Sonic2ZoneConstants.ROM_ZONE_OOZ, mcz = 1 << Sonic2ZoneConstants.ROM_ZONE_MCZ,
                cnz = 1 << Sonic2ZoneConstants.ROM_ZONE_CNZ, cpz = 1 << Sonic2ZoneConstants.ROM_ZONE_CPZ, arz = 1 << Sonic2ZoneConstants.ROM_ZONE_ARZ,
                scz = 1 << Sonic2ZoneConstants.ROM_ZONE_SCZ, ehz = 1 << Sonic2ZoneConstants.ROM_ZONE_EHZ;
        return switch (id) {
            case Sonic2ObjectIds.SEESAW, Sonic2ObjectIds.HTZ_LIFT, Sonic2ObjectIds.SMASHABLE_GROUND -> htz;
            case Sonic2ObjectIds.BLUE_BALLS, Sonic2ObjectIds.GRABBER -> cpz;
            case Sonic2ObjectIds.GROUNDER_IN_WALL, Sonic2ObjectIds.GROUNDER_IN_WALL2 -> arz;
            // These are drawn with the ground of their stage.
            case Sonic2ObjectIds.FALLING_PILLAR, Sonic2ObjectIds.RISING_PILLAR, Sonic2ObjectIds.SWINGING_PFORM, Sonic2ObjectIds.ARZ_ROT_PFORMS -> arz;
            case Sonic2ObjectIds.STOMPER, Sonic2ObjectIds.MCZ_BRICK -> mcz;
            case Sonic2ObjectIds.MTZ_TWIN_STOMPERS, Sonic2ObjectIds.MTZ_LONG_PLATFORM, Sonic2ObjectIds.LARGE_ROT_PFORM -> mtz;
            case Sonic2ObjectIds.MCZ_ROT_PFORMS -> mtz | mcz;
            case Sonic2ObjectIds.MTZ_PLATFORM -> mtz | cpz;
            case Sonic2ObjectIds.SIDEWAYS_PFORM -> mcz | cpz;
            case Sonic2ObjectIds.GENERIC_PLATFORM_A -> ehz | htz | arz;
            case Sonic2ObjectIds.COLLAPSING_PLATFORM, Sonic2ObjectIds.SWINGING_PLATFORM -> arz | mcz | ooz;
            case Sonic2ObjectIds.OOZ_POPPING_PLATFORM, Sonic2ObjectIds.OOZ_LAUNCHER, Sonic2ObjectIds.FAN, Sonic2ObjectIds.SLIDING_SPIKE,
                    Sonic2ObjectIds.OOZ_SPRING, Sonic2ObjectIds.LAUNCHER_BALL -> ooz;
            case Sonic2ObjectIds.STEAM_SPRING, Sonic2ObjectIds.SPIKY_BLOCK, Sonic2ObjectIds.NUT, Sonic2ObjectIds.CONVEYOR,
                    Sonic2ObjectIds.FLOOR_SPIKE, Sonic2ObjectIds.COG, Sonic2ObjectIds.MTZ_LAVA_BUBBLE -> mtz;
            case Sonic2ObjectIds.SLIDING_SPIKES, Sonic2ObjectIds.MCZ_BRIDGE, Sonic2ObjectIds.VINE_SWITCH, Sonic2ObjectIds.MCZ_DRAWBRIDGE -> mcz;
            case Sonic2ObjectIds.MOVING_VINE -> mcz | wfz;
            case Sonic2ObjectIds.LAUNCHER_SPRING, Sonic2ObjectIds.CNZ_RECT_BLOCKS, Sonic2ObjectIds.CNZ_BIG_BLOCK,
                    Sonic2ObjectIds.CNZ_ELEVATOR, Sonic2ObjectIds.POINT_POKEY -> cnz;
            case Sonic2ObjectIds.CLOUD -> scz;
            case Sonic2ObjectIds.BALKIRY, Sonic2ObjectIds.VPROPELLER, Sonic2ObjectIds.HPROPELLER -> scz | wfz;
            case Sonic2ObjectIds.WFZ_PAL_SWITCHER, Sonic2ObjectIds.TILTING_PLATFORM, Sonic2ObjectIds.WALL_TURRET, Sonic2ObjectIds.LASER,
                    Sonic2ObjectIds.WFZ_WHEEL, Sonic2ObjectIds.WFZ_SHIP_FIRE, Sonic2ObjectIds.SMALL_METAL_PFORM,
                    Sonic2ObjectIds.LATERAL_CANNON, Sonic2ObjectIds.WFZ_STICK, Sonic2ObjectIds.SPEED_LAUNCHER,
                    Sonic2ObjectIds.BREAKABLE_PLATING, Sonic2ObjectIds.RIVET -> wfz;
            // Their art comes along, or they show nothing in the game either.
            case Sonic2ObjectIds.LAYER_SWITCHER, Sonic2ObjectIds.SPIRAL, Sonic2ObjectIds.TIPPING_FLOOR, Sonic2ObjectIds.SIGNPOST,
                    Sonic2ObjectIds.BRIDGE, Sonic2ObjectIds.GENERIC_PLATFORM_B, Sonic2ObjectIds.SPEED_BOOSTER, Sonic2ObjectIds.BRIDGE_STAKE,
                    Sonic2ObjectIds.CPZ_SPIN_TUBE, Sonic2ObjectIds.ARROW_SHOOTER, Sonic2ObjectIds.BUBBLES, Sonic2ObjectIds.RING,
                    Sonic2ObjectIds.MONITOR, Sonic2ObjectIds.LEAVES_GENERATOR, Sonic2ObjectIds.BARRIER, Sonic2ObjectIds.LAVA_MARKER,
                    Sonic2ObjectIds.BREAKABLE_BLOCK, Sonic2ObjectIds.SPIKES, Sonic2ObjectIds.EGG_PRISON, Sonic2ObjectIds.SPRINGBOARD,
                    Sonic2ObjectIds.SPRING, Sonic2ObjectIds.BUMPER, Sonic2ObjectIds.BUTTON, Sonic2ObjectIds.EHZ_WATERFALL, Sonic2ObjectIds.OCTUS,
                    Sonic2ObjectIds.BUZZER, Sonic2ObjectIds.AQUIS, Sonic2ObjectIds.MASHER, Sonic2ObjectIds.MTZ_SPRING_WALL,
                    Sonic2ObjectIds.MTZ_SPIN_TUBE, Sonic2ObjectIds.CNZ_CONVEYOR_BELT, Sonic2ObjectIds.INVISIBLE_BLOCK, Sonic2ObjectIds.CPZ_STAIRCASE,
                    Sonic2ObjectIds.CHECKPOINT, Sonic2ObjectIds.PIPE_EXIT_SPRING, Sonic2ObjectIds.CPZ_PYLON, Sonic2ObjectIds.FORCED_SPIN,
                    Sonic2ObjectIds.FLIPPER, Sonic2ObjectIds.WHISP, Sonic2ObjectIds.CHOP_CHOP, Sonic2ObjectIds.SPIKER, Sonic2ObjectIds.REXON,
                    Sonic2ObjectIds.SOL, Sonic2ObjectIds.REXON2, Sonic2ObjectIds.NEBULA, Sonic2ObjectIds.TURTLOID, Sonic2ObjectIds.COCONUTS,
                    Sonic2ObjectIds.CRAWLTON, Sonic2ObjectIds.SHELLCRACKER, Sonic2ObjectIds.SLICER, Sonic2ObjectIds.FLASHER, Sonic2ObjectIds.ASTERON,
                    Sonic2ObjectIds.SPINY, Sonic2ObjectIds.SPINY_ON_WALL, Sonic2ObjectIds.CLUCKER_BASE, Sonic2ObjectIds.CLUCKER,
                    Sonic2ObjectIds.CRAWL, Sonic2ObjectIds.HEX_BUMPER, Sonic2ObjectIds.BONUS_BLOCK, Sonic2ObjectIds.GRAB -> -1;
            // The others belong to a scene or an event of their stage, or only another thing makes them.
            default -> 0;
        };
    }

    @Override
    public boolean runsOutsideItsStage(ModObjectZoneSet family, SourceStage source, int objectId) {
        return source == null || (zonesOf(objectId) >> source.zone() & 1) != 0 && ObjectRegistryCatalog.worksAlone(
                gameModule.createObjectRegistry(), new ObjectRegistryCatalog.Context(source.zone(), source.act()), objectId);
    }

    /** The tubes, whose ways the ROM lists by their coordinates in Chemical Plant and Metropolis. */
    @Override
    public BitSet boundToTheirPlace(ModObjectZoneSet family) {
        var bound = new BitSet();
        bound.set(Sonic2ObjectIds.CPZ_SPIN_TUBE);
        bound.set(Sonic2ObjectIds.MTZ_SPIN_TUBE);
        return bound;
    }

    @Override
    public List<ObjectSpawn> placements(SourceStage source, Rom rom) throws IOException {
        return new Sonic2ObjectPlacement(RomByteReader.fromRom(rom)).load(new ZoneAct(source.zone(), source.act()));
    }

    @Override
    public BitSet movingTiles(SourceStage source, Rom rom) throws IOException {
        var tiles = new BitSet();
        for (var script : Sonic2PatternAnimator.readScriptsForZone(RomByteReader.fromRom(rom), source.zone()))
            tiles.set(script.destinationTileIndex(), script.destinationTileIndex() + script.tilesPerFrame());
        if (source.zone() == Sonic2ZoneConstants.ROM_ZONE_HTZ) tiles.set(Sonic2Constants.HTZ_MOUNTAINS_TILE_INDEX, Sonic2Constants.HTZ_DYNAMIC_TILES_END);
        return tiles;
    }

    @Override
    public int[] cycledColors(SourceStage source) {
        return Sonic2PaletteCycler.cycledColors(source.zone());
    }

    @Override
    public void validate(String ownerModId, ModZoneLevelData level) {
        Objects.requireNonNull(ownerModId, "ownerModId");
        Objects.requireNonNull(level, "level");
        if (level.formatVersion() != 1) {
            throw new ModZoneRegistrationException(ownerModId,
                    "Sonic 2 additive zones require formatVersion 1");
        }
        if (level.blockGridSide() != 8) {
            throw new ModZoneRegistrationException(ownerModId,
                    "Sonic 2 runtime requires blockGridSide 8");
        }
        var source = level.settings().source();
        if (source != null && source.zone() > Sonic2ZoneConstants.ROM_ZONE_SCZ) {
            throw new ModZoneRegistrationException(ownerModId, "Sonic 2 has no stage with zone number " + source.zone());
        }
    }

    @Override
    public Level load(String ownerModId, ModZoneLevelData level) throws IOException {
        validate(ownerModId, level);
        Sonic2Level loaded = Sonic2Level.inMemoryBuilder(level.zoneIndex(), level.patternBytes(),
                        level.chunkBytes(), level.blockBytes())
                .layout(level.width(), level.height(), level.foregroundMap(),
                        level.backgroundMap().orElse(null))
                .paletteLines(level.paletteLines())
                .solidProfiles(level.solidHeights(), level.solidWidths(), level.solidAngles())
                .collisionIndices(level.primaryCollisionIndices(), level.secondaryCollisionIndices())
                .boundaries(level.minX(), level.maxX(), level.minY(), level.maxY())
                .spawns(level.objects(), level.rings(), gameModule.getAdditiveLevelRingSpriteSheet())
                .build();
        loaded.setPalette(0, gameModule.getAdditiveLevelCharacterPalette());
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
        return new com.openggf.game.sonic2.dataselect.S2DataSelectProfile(
                effectiveZones, finding -> saveFindingSink.accept(
                        finding.ownerModId() == null ? "s2-save" : finding.ownerModId(),
                        new com.openggf.game.dataselect.ModZoneSaveFinding(
                                finding.ownerModId(), finding.code(), finding.detail())));
    }

    @Override
    public com.openggf.game.dataselect.DataSelectPresentationProvider decoratePresentationProvider(
            com.openggf.game.dataselect.DataSelectPresentationProvider inherited,
            com.openggf.game.dataselect.DataSelectHostProfile effectiveHostProfile) {
        return com.openggf.game.dataselect.CrossGameDataSelectPresentations.donated(
                com.openggf.game.dataselect.CrossGameDataSelectPresentations.DONOR_S3K,
                effectiveHostProfile);
    }
}
