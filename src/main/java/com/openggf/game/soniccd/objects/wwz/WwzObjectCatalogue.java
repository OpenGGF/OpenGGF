package com.openggf.game.soniccd.objects.wwz;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * Wacky Workbench objects' catalogue ({@code object-catalogue-wwz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_wwz.py}). Owned by the Wacky Workbench object lane.
 */
public final class WwzObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("wwz");

    private WwzObjectCatalogue() { }

    /** The stage's offset for {@code column}, or -1 where the stage has no such table. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }
}
