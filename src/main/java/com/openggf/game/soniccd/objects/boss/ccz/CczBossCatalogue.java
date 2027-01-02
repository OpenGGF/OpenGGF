package com.openggf.game.soniccd.objects.boss.ccz;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

/**
 * The Collision Chaos boss's catalogue ({@code object-catalogue-bossccz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_bossccz.py}): stage-file offsets of the part mappings and animations, the
 * launcher's frame list, the barrier thresholds and heights and the four explosion patterns, -1 outside R33C/R33D.
 * The tables are read from the stage file here; no value is transcribed.
 */
public final class CczBossCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("bossccz");

    private CczBossCatalogue() { }

    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }

    /** One word of the table in {@code column}: entry {@code index} ({@code move.w table(pc,d0.w),d0}). */
    static int word(CdStageImage image, String column, int index) {
        return (short) image.u16(offset(image, column) + index * 2);
    }

    /** {@code BombLauncher_FiringFrames} (objects/r3/boss.asm:965-967): the frame for firing step {@code index}. */
    static int launcherFrame(CdStageImage image, int index) {
        return image.u8(offset(image, "launcherFrames") + index);
    }
}
