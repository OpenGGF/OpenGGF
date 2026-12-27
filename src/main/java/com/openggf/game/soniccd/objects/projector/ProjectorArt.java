package com.openggf.game.soniccd.objects.projector;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.art.CdStageVram;

import java.io.IOException;

/**
 * The projector's sheets ({@code MapSpr_Projector}: one mapping set for the body and both holograms), registered for the
 * stages that link it. The projector's art ({@code Art_Projector}) is not what its init requests ({@code LoadPLC 5} loads the
 * hologram animals' art, {@code PLC_Projector}, at $9EE0, Palmtree Panic/Graphics Lists (Act 2 Past).asm:239-242); the body and
 * the holograms read tiles that the camera's section art holds at the zone's tile ({@code PLC_Cam5_Full} and its siblings
 * put {@code Art_Projector} at $8060, Palmtree Panic/Data (Act 1 Past).asm:128-130, 192-194). So it is a section
 * sheet: the zone cuts it from each section's VRAM ({@link CdObjectArtProvider#useSections}), and the object draws the
 * one of the section the level chose ({@code UpdateSectionArt}, :19-39: the decode queue is not modelled).
 */
public final class ProjectorArt {
    public static final String PROJECTOR = "cd.projector";
    public static final String FLYING_ANIMAL = "cd.projector.animal.flying";
    public static final String GROUND_ANIMAL = "cd.projector.animal.ground";

    private ProjectorArt() { }

    /** The tile word and script tables of the animals loaded by the projector's cue. */
    public record Animals(int tile, int flyingAnimations, int groundAnimations) {
        public int animations(boolean flying) { return flying ? flyingAnimations : groundAnimations; }
    }

    /** Registers the sheets where the stage's object index starts the projector. */
    public static void register(CdObjectArtProvider art) throws IOException {
        CdStagePayload payload = art.payload();
        if (!ProjectorObjectCatalogue.indexedIn(payload)) return;
        ProjectorVariant variant = ProjectorVariant.of(payload.stage().zone());
        if (variant == null) return;
        art.registerSectionSheet(PROJECTOR, ProjectorObjectCatalogue.mappings(payload),
                variant.tile(payload.stage().actNumber() - 1));
        registerAnimals(art, variant, CdStageCatalogue.entry(payload).plcLists());
    }

    private static void registerAnimals(CdObjectArtProvider art, ProjectorVariant variant, int plcLists) throws IOException {
        CdStagePayload payload = art.payload();
        int baseTiles = ProjectorObjectCatalogue.animalBaseTiles(payload);
        if (baseTiles < 0) return;
        CdStageImage stage = art.image();
        CdStageVram vram = art.vram().copy();
        vram.loadPlc(stage, plcLists, variant.plc());
        // ObjAnimal_SetBaseTile (Palmtree Panic/Objects/Animal/Main.asm:209-217).
        int index = (payload.stage().actNumber() - 1) * 4 + CdLevel.nativeTimeZone(payload.stage().period());
        int tile = stage.u16(baseTiles + index * 2);
        art.register(FLYING_ANIMAL, art.sheet(stage.reader(), ProjectorObjectCatalogue.animalMappings(payload, true), tile, vram));
        art.register(GROUND_ANIMAL, art.sheet(stage.reader(), ProjectorObjectCatalogue.animalMappings(payload, false), tile, vram));
        art.zoneArt(Animals.class, () -> new Animals(tile, ProjectorObjectCatalogue.animalAnimations(payload, true),
                ProjectorObjectCatalogue.animalAnimations(payload, false)));
    }
}
