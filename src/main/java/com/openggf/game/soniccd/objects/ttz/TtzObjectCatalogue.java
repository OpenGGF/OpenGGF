package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * Tidal Tempest objects' catalogue ({@code object-catalogue-ttz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_ttz.py}). Owned by the Tidal Tempest object lane.
 */
public final class TtzObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("ttz");

    private TtzObjectCatalogue() { }

    /** The stage's offset for {@code column}, or -1 where the stage has no such table. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }

    /** The regional generator checks table presence before sharing registrations. */
    static boolean has(CdStagePayload payload, String column) {
        return TABLES.usa().offset(payload, column) >= 0;
    }
}
