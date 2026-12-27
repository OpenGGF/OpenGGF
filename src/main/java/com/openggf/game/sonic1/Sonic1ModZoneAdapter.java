package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.modzone.*;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.level.Level;
import com.openggf.level.ModLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import java.io.IOException;
import java.util.*;

/** Bounded flat Sonic 1 authoring host. Stock zone scripts and loop flags are not inherited. */
public final class Sonic1ModZoneAdapter implements ModZoneAdapter, ModZoneDataSelectDecorator, ModZoneStockObjects {
    @Override public com.openggf.game.dataselect.DataSelectHostProfile decorateHostProfile(
            com.openggf.game.dataselect.DataSelectHostProfile inherited,
            java.util.function.Supplier<com.openggf.game.ZoneRegistry> zones,
            java.util.function.BiConsumer<String, com.openggf.game.dataselect.ModZoneSaveFinding> findings) {
        return new com.openggf.game.sonic1.dataselect.S1DataSelectProfile(zones);
    }

    @Override public com.openggf.game.dataselect.DataSelectPresentationProvider decoratePresentationProvider(
            com.openggf.game.dataselect.DataSelectPresentationProvider inherited,
            com.openggf.game.dataselect.DataSelectHostProfile profile) {
        return com.openggf.game.dataselect.CrossGameDataSelectPresentations.donated(
                com.openggf.game.dataselect.CrossGameDataSelectPresentations.DONOR_S3K, profile);
    }

    private final Sonic1GameModule module;
    public Sonic1ModZoneAdapter(Sonic1GameModule module) {
        this.module = Objects.requireNonNull(module);
    }

    /** These factories use independent ROM art and do not require a stock zone identity. */
    public static boolean supportsStockObject(int id) {
        return switch (id) {
            case Sonic1ObjectIds.SIGNPOST, Sonic1ObjectIds.MONITOR, Sonic1ObjectIds.SPRING, Sonic1ObjectIds.SPIKES,
                    Sonic1ObjectIds.CRABMEAT, Sonic1ObjectIds.BUZZ_BOMBER,
                    Sonic1ObjectIds.CHOPPER, Sonic1ObjectIds.MOTOBUG, Sonic1ObjectIds.NEWTRON,
                    Sonic1ObjectIds.CATERKILLER, Sonic1ObjectIds.BATBRAIN,
                    Sonic1ObjectIds.YADRIN, Sonic1ObjectIds.ROLLER,
                    Sonic1ObjectIds.INVISIBLE_BARRIER, Sonic1ObjectIds.HIDDEN_BONUS -> true;
            default -> false;
        };
    }

    /**
     * What else works in a level made from a stage: one bit for each ROM zone whose object art the thing
     * needs. Bosses are left out, as they need the arena of their own act.
     */
    private static int zonesOf(int id) {
        final int ghz = 1 << Sonic1Constants.ZONE_GHZ, lz = 1 << Sonic1Constants.ZONE_LZ, mz = 1 << Sonic1Constants.ZONE_MZ,
                slz = 1 << Sonic1Constants.ZONE_SLZ, syz = 1 << Sonic1Constants.ZONE_SYZ, sbz = 1 << Sonic1Constants.ZONE_SBZ,
                ending = 1 << Sonic1Constants.ZONE_ENDZ, stages = ghz | lz | mz | slz | syz | sbz;
        return switch (id) {
            case Sonic1ObjectIds.LAMPPOST, Sonic1ObjectIds.EGG_PRISON -> stages;
            case Sonic1ObjectIds.GIANT_RING -> stages & ~sbz;
            case Sonic1ObjectIds.BRIDGE, Sonic1ObjectIds.SPIKED_POLE_HELIX, Sonic1ObjectIds.COLLAPSING_LEDGE, Sonic1ObjectIds.ROCK,
                    Sonic1ObjectIds.EDGE_WALLS, Sonic1ObjectIds.WATERFALL_SOUND -> ghz;
            case Sonic1ObjectIds.SCENERY, Sonic1ObjectIds.BREAKABLE_WALL -> ghz | slz;
            case Sonic1ObjectIds.PLATFORM -> ghz | syz | slz;
            case Sonic1ObjectIds.SWINGING_PLATFORM -> ghz | mz | slz | sbz;
            case Sonic1ObjectIds.BREAKABLE_POLE, Sonic1ObjectIds.FLAPPING_DOOR, Sonic1ObjectIds.HARPOON, Sonic1ObjectIds.JAWS,
                    Sonic1ObjectIds.BURROBOT, Sonic1ObjectIds.LABYRINTH_BLOCK, Sonic1ObjectIds.GARGOYLE, Sonic1ObjectIds.LZ_CONVEYOR,
                    Sonic1ObjectIds.BUBBLES, Sonic1ObjectIds.WATERFALL -> lz;
            case Sonic1ObjectIds.MZ_LARGE_GRASSY_PLATFORM, Sonic1ObjectIds.MZ_GLASS_BLOCK, Sonic1ObjectIds.CHAINED_STOMPER,
                    Sonic1ObjectIds.PUSH_BLOCK, Sonic1ObjectIds.MZ_BRICK, Sonic1ObjectIds.LAVA_GEYSER_MAKER, Sonic1ObjectIds.LAVA_WALL,
                    Sonic1ObjectIds.SMASH_BLOCK, Sonic1ObjectIds.LAVA_TAG -> mz;
            case Sonic1ObjectIds.LAVA_BALL_MAKER -> mz | slz;
            case Sonic1ObjectIds.BUTTON -> mz | syz | lz | sbz;
            case Sonic1ObjectIds.MOVING_BLOCK -> mz | lz | sbz;
            case Sonic1ObjectIds.COLLAPSING_FLOOR -> mz | slz | sbz;
            case Sonic1ObjectIds.SPINNING_LIGHT, Sonic1ObjectIds.BUMPER, Sonic1ObjectIds.BIG_SPIKED_BALL -> syz;
            case Sonic1ObjectIds.SPIKED_BALL_CHAIN -> syz | lz;
            case Sonic1ObjectIds.FLOATING_BLOCK -> syz | lz | slz;
            case Sonic1ObjectIds.SLZ_ELEVATOR, Sonic1ObjectIds.SLZ_CIRCLING_PLATFORM, Sonic1ObjectIds.SLZ_STAIRCASE,
                    Sonic1ObjectIds.PYLON, Sonic1ObjectIds.FAN, Sonic1ObjectIds.SEESAW -> slz;
            case Sonic1ObjectIds.BOMB -> slz | sbz;
            case Sonic1ObjectIds.ORBINAUT -> lz | slz | sbz;
            case Sonic1ObjectIds.BALL_HOG, Sonic1ObjectIds.SBZ_SMALL_DOOR, Sonic1ObjectIds.JUNCTION, Sonic1ObjectIds.RUNNING_DISC,
                    Sonic1ObjectIds.SBZ_CONVEYOR_BELT, Sonic1ObjectIds.SBZ_SPINNING_PLATFORM, Sonic1ObjectIds.SBZ_SAW,
                    Sonic1ObjectIds.SBZ_STOMPER_DOOR, Sonic1ObjectIds.SBZ_VANISHING_PLATFORM, Sonic1ObjectIds.FLAMETHROWER,
                    Sonic1ObjectIds.ELECTROCUTER, Sonic1ObjectIds.SBZ_SPIN_CONVEYOR, Sonic1ObjectIds.GIRDER,
                    Sonic1ObjectIds.TELEPORTER -> sbz;
            case Sonic1ObjectIds.ANIMALS -> ending;
            default -> 0;
        };
    }

    @Override public boolean runsOutsideItsStage(ModObjectZoneSet family, ModLevelSettings.SourceStage source, int objectId) {
        return supportsStockObject(objectId) || source != null && (zonesOf(objectId) >> source.zone() & 1) != 0;
    }

    /** The platforms on belts and the teleporters, whose ways the ROM lists by their coordinates in Labyrinth and Scrap Brain. */
    @Override public BitSet boundToTheirPlace(ModObjectZoneSet family) {
        var bound = new BitSet();
        bound.set(Sonic1ObjectIds.LZ_CONVEYOR);
        bound.set(Sonic1ObjectIds.SBZ_SPIN_CONVEYOR);
        bound.set(Sonic1ObjectIds.TELEPORTER);
        return bound;
    }

    @Override public List<ObjectSpawn> placements(ModLevelSettings.SourceStage source, Rom rom) throws IOException {
        return new Sonic1ObjectPlacement(RomByteReader.fromRom(rom)).load(source.zone(), source.act());
    }

    @Override public BitSet movingTiles(ModLevelSettings.SourceStage source, Rom rom) throws IOException {
        return Sonic1PatternAnimator.movingTiles(RomByteReader.fromRom(rom), source.zone());
    }

    @Override public int[] cycledColors(ModLevelSettings.SourceStage source) {
        return Sonic1PaletteCycler.cycledColors(source.zone(), source.act());
    }

    @Override public void validate(String owner, ModZoneLevelData data) {
        Objects.requireNonNull(owner); Objects.requireNonNull(data);
        if (data.formatVersion()!=1 || data.blockGridSide()!=16)
            throw new ModZoneRegistrationException(owner,"Sonic 1 authored levels require v1 and 16x16 blocks");
        if (!Arrays.equals(data.primaryCollisionIndices(),data.secondaryCollisionIndices()))
            throw new ModZoneRegistrationException(owner,"Sonic 1 has one collision path; primary and secondary profile assignments must agree");
        var source = data.settings().source();
        if (source != null && source.zone() > Sonic1Constants.ZONE_ENDZ)
            throw new ModZoneRegistrationException(owner,"Sonic 1 has no stage with zone number " + source.zone());
        var codec = new Sonic1ObjectPlacementEncoding();
        for (ObjectSpawn spawn:data.objects()) {
            if (spawn.objectKey()==null && !runsOutsideItsStage(null, source, spawn.objectId()))
                throw new ModZoneRegistrationException(owner,"Stock Sonic 1 object 0x%02X requires unsupported native zone behavior; remove it or use an owned object key".formatted(spawn.objectId()));
            codec.move(spawn,spawn.x(),spawn.y());
        }
        for (RingSpawn ring:data.rings()) if(ring.x()<0 || ring.x()>=0xFFFF || ring.y()<0 || ring.y()>0xFFF)
            throw new ModZoneRegistrationException(owner,"Sonic 1 rings require native coordinates x=0..65534, y=0..4095");
    }

    @Override public Level load(String owner, ModZoneLevelData data) throws IOException {
        validate(owner,data);
        var codec = new Sonic1ObjectPlacementEncoding();
        List<ObjectSpawn> objects = new ArrayList<>();
        for(ObjectSpawn spawn:data.objects()) objects.add(codec.move(spawn,spawn.x(),spawn.y()));
        long next = objects.stream().mapToLong(ObjectSpawn::layoutIndex).max().orElse(-1)+1;
        Map<ObjectSpawn,List<RingSpawn>> mapping = new LinkedHashMap<>();
        for(RingSpawn ring:data.rings()) {
            if(next>Integer.MAX_VALUE) throw new IOException("Sonic 1 ring backing placement identity capacity exhausted");
            ObjectSpawn backing=codec.createRingBackingObject(ring.x(),ring.y(),(int)next++);
            objects.add(backing); mapping.put(backing,List.of(ring));
        }
        // Native ObjPosLoad preserves within-column ordering, not full-X sorting.
        objects.sort(Comparator.comparingInt(spawn -> spawn.x() & 0xFF80));
        ModLevel decoded=ModLevel.builder(data.zoneIndex(),16,data.patternBytes(),data.chunkBytes(),data.blockBytes())
                .layout(data.width(),data.height(),data.foregroundMap(),data.backgroundMap().orElse(null))
                .paletteLines(data.paletteLines())
                .solidProfiles(data.solidHeights(),data.solidWidths(),data.solidAngles())
                .collisionIndices(data.primaryCollisionIndices(),data.secondaryCollisionIndices())
                .boundaries(data.minX(),data.maxX(),data.minY(),data.maxY())
                .spawns(objects,data.rings(),module.getAdditiveLevelRingSpriteSheet()).build();
        decoded.setPalette(0,module.getAdditiveLevelCharacterPalette());
        var loaded = Sonic1Level.fromAuthoredLevel(decoded,mapping);
        com.openggf.level.LevelCreations.install(loaded, com.openggf.game.modzone.ModZoneCreations.library(data));
        com.openggf.level.AuthoredRules.install(loaded,data.settings());
        com.openggf.level.LevelCreations.installLooks(loaded, com.openggf.game.modzone.ModZoneCreations.looks(data));
        return loaded;
    }

    @Override public ModZoneRuntimeProfile runtimeProfile(String owner, ModZoneLevelData data) {
        validate(owner,data); return ModZoneRuntimeProfile.flat(data.settings());
    }
}
