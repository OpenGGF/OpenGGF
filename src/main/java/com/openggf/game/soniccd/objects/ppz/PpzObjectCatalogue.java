package com.openggf.game.soniccd.objects.ppz;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

import java.util.EnumMap;
import java.util.Map;

/**
 * Palmtree Panic objects' catalogue ({@code object-catalogue-ppz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_ppz.py}); -1 where the stage has no such table.
 */
public final class PpzObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("ppz");
    private static final CdStageTables<Map<CdStagePayload, Entry>> ENTRIES =
            TABLES.map(PpzObjectCatalogue::load);

    public record Entry(CdStagePayload payload,
                        int plantMappings, int rampMappings, int rampAnimations, int sceneryMappings,
                        int logShadowMappings, int waterfallMappings, int waterfallAnimations,
                        int mosquiMappings1, int mosquiMappings2, int mosquiAnimations1, int mosquiAnimations2,
                        int antonMappings, int antonAnimations, int pataBataMappings1, int pataBataMappings2,
                        int pataBataAnimations, int tamabbohMappings1, int tamabbohMappings2,
                        int tamabbohAnimations1, int tamabbohAnimations2, int tamabbohMissileMappings,
                        int tamabbohMissileAnimations, int tagaTagaMappings1, int tagaTagaMappings2,
                        int tagaTagaAnimations1, int tagaTagaAnimations2, int sectionRanges,
                        int collapseMappings1, int collapseSizes1, int collapseMappings2, int collapseSizes2,
                        int collapseMappings3, int collapseMappings4, int spinningDiscMappings,
                        int spinningDiscAnimations, int springBoardMappings, int springBoardAnimations,
                        int sonicHoleMappings, int breakableWallMappings, int breakableWallFrames,
                        int breakableWallDeltas, int breakableWallSpeeds,
                        int platformMappings, int platformWidths, int platformRanges, int tunnelPathPaths,
                        int tunnelPathSpeeds, int swingMappings, int swingMotion,
                        int amyMappings, int amyAnimations, int amyPalette, int amyRestorePalette) { }

    private PpzObjectCatalogue() { }

    public static Entry entry(CdStageImage image) {
        return ENTRIES.forRelease(image.variant()).get(image.payload());
    }

    /** The regional generator checks table presence before sharing registrations. */
    static boolean has(CdStagePayload payload, String column) {
        return TABLES.usa().offset(payload, column) >= 0;
    }

    private static Map<CdStagePayload, Entry> load(CdObjectTables tables) {
        Map<CdStagePayload, Entry> out = new EnumMap<>(CdStagePayload.class);
        for (CdStagePayload p : CdStagePayload.values()) {
            out.put(p, new Entry(p, tables.offset(p, "plantMappings"), tables.offset(p, "rampMappings"), tables.offset(p, "rampAnimations"),
                    tables.offset(p, "sceneryMappings"), tables.offset(p, "logShadowMappings"), tables.offset(p, "waterfallMappings"),
                    tables.offset(p, "waterfallAnimations"), tables.offset(p, "mosquiMappings1"), tables.offset(p, "mosquiMappings2"),
                    tables.offset(p, "mosquiAnimations1"), tables.offset(p, "mosquiAnimations2"), tables.offset(p, "antonMappings"),
                    tables.offset(p, "antonAnimations"), tables.offset(p, "pataBataMappings1"), tables.offset(p, "pataBataMappings2"),
                    tables.offset(p, "pataBataAnimations"), tables.offset(p, "tamabbohMappings1"), tables.offset(p, "tamabbohMappings2"),
                    tables.offset(p, "tamabbohAnimations1"), tables.offset(p, "tamabbohAnimations2"), tables.offset(p, "tamabbohMissileMappings"),
                    tables.offset(p, "tamabbohMissileAnimations"), tables.offset(p, "tagaTagaMappings1"), tables.offset(p, "tagaTagaMappings2"),
                    tables.offset(p, "tagaTagaAnimations1"), tables.offset(p, "tagaTagaAnimations2"), tables.offset(p, "sectionRanges"),
                    tables.offset(p, "collapseMappings1"), tables.offset(p, "collapseSizes1"), tables.offset(p, "collapseMappings2"),
                    tables.offset(p, "collapseSizes2"), tables.offset(p, "collapseMappings3"), tables.offset(p, "collapseMappings4"),
                    tables.offset(p, "spinningDiscMappings"), tables.offset(p, "spinningDiscAnimations"), tables.offset(p, "springBoardMappings"),
                    tables.offset(p, "springBoardAnimations"), tables.offset(p, "sonicHoleMappings"), tables.offset(p, "breakableWallMappings"), tables.offset(p, "breakableWallFrames"),
                    tables.offset(p, "breakableWallDeltas"), tables.offset(p, "breakableWallSpeeds"),
                    tables.offset(p, "platformMappings"), tables.offset(p, "platformWidths"), tables.offset(p, "platformRanges"), tables.offset(p, "tunnelPathPaths"),
                    tables.offset(p, "tunnelPathSpeeds"), tables.offset(p, "swingMappings"), tables.offset(p, "swingMotion"),
                    tables.offset(p, "amyMappings"), tables.offset(p, "amyAnimations"), tables.offset(p, "amyPalette"), tables.offset(p, "amyRestorePalette")));
        }
        return Map.copyOf(out);
    }

    static int offset(CdStageImage image, String column) {
        return TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }
}
