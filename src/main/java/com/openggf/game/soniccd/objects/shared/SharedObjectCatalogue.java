package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * The shared objects' catalogue ({@code object-catalogue-shared.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_shared.py}): per stage, the object ID each shared routine
 * has in that stage's ObjectIndex ({@code <routine>Id}) and its live copy's tables and
 * immediates. Owned by the shared-object lane.
 */
public final class SharedObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("shared");

    private SharedObjectCatalogue() { }

    /** The stage's value for {@code column}, or -1 where the stage does not index the routine. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }

    /** Only registration IDs, tile words and other shared constants can be read without an image. */
    public static int constant(CdStagePayload payload, String column) {
        int value = TABLES.usa().offset(payload, column);
        if (value != TABLES.japanEurope().offset(payload, column)) {
            throw new IllegalArgumentException("Regional table needs a stage image: " + column);
        }
        return value;
    }
}
