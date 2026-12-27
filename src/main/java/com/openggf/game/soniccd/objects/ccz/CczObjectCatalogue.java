package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * Collision Chaos objects' catalogue ({@code object-catalogue-ccz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_ccz.py}). Owned by the Collision Chaos object lane.
 */
public final class CczObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("ccz");

    private CczObjectCatalogue() { }

    /** The stage's offset for {@code column}, or -1 where the stage has no such table. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }
}
