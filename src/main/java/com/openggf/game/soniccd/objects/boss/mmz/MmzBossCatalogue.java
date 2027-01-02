package com.openggf.game.soniccd.objects.boss.mmz;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * The Metallic Madness boss's catalogue ({@code object-catalogue-bossmmz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_bossmmz.py}): stage-file offsets of the boss, Amy, boss door, Hotaru and
 * door mappings, animations and data tables, -1 outside R83C/R83D. The tables are read from the stage file by the
 * objects; no value is transcribed.
 */
public final class MmzBossCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("bossmmz");

    private MmzBossCatalogue() { }

    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }
}
