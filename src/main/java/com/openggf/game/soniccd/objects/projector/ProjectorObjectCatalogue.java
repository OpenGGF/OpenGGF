package com.openggf.game.soniccd.objects.projector;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * The Metal Sonic projector's catalogue ({@code object-catalogue-projector.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_projector.py}): per stage, the file offsets of its mappings, its explosion
 * schedule and its hologram animations, located through the instructions that load them; -1 where the stage links no
 * projector.
 */
public final class ProjectorObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("projector");

    private ProjectorObjectCatalogue() { }

    public static int mappings(CdStageImage image) { return TABLES.forRelease(image.variant()).offset(image.payload(), "projectorMappings"); }

    public static int schedule(CdStageImage image) { return TABLES.forRelease(image.variant()).offset(image.payload(), "projectorSchedule"); }

    public static int animations(CdStageImage image) { return TABLES.forRelease(image.variant()).offset(image.payload(), "projectorAnimations"); }

    static int animalBaseTiles(CdStageImage image) { return TABLES.forRelease(image.variant()).offset(image.payload(), "animalBaseTiles"); }

    static int animalMappings(CdStageImage image, boolean flying) {
        return TABLES.forRelease(image.variant()).offset(image.payload(), flying ? "animalFlyingMappings" : "animalGroundMappings");
    }

    static int animalAnimations(CdStageImage image, boolean flying) {
        return TABLES.forRelease(image.variant()).offset(image.payload(), flying ? "animalFlyingAnimations" : "animalGroundAnimations");
    }

    /**
     * Whether the stage's object index starts the projector: its code is linked and the stage is not an act 3 boss
     * arena, where the zone's boss reuses the projector's ID.
     */
    public static boolean indexedIn(CdStagePayload payload) {
        return TABLES.usa().offset(payload, "projectorMappings") >= 0 && payload.stage().actNumber() != 3;
    }
}
