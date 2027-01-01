package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * Metallic Madness objects' catalogue ({@code object-catalogue-mmz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_mmz.py}). Owned by the Metallic Madness object lane.
 */
public final class MmzObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("mmz");

    private MmzObjectCatalogue() { }

    /** The stage's offset for {@code column}, or -1 where the stage has no such table. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }

    /** The regional generator checks table presence before sharing registrations. */
    static boolean has(CdStagePayload payload, String column) {
        return TABLES.usa().offset(payload, column) >= 0;
    }
}
