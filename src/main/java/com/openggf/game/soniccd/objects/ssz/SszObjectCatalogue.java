package com.openggf.game.soniccd.objects.ssz;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;
import com.openggf.game.soniccd.objects.art.CdObjectTables;

import java.util.EnumMap;
import java.util.Map;

/**
 * Stardust Speedway objects' catalogue ({@code object-catalogue-ssz.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_ssz.py}); -1 where the stage has no such table. Owned by the
 * Stardust Speedway object lane.
 */
public final class SszObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("ssz");
    private static final CdStageTables<Map<CdStagePayload, Entry>> ENTRIES =
            TABLES.map(SszObjectCatalogue::load);

    public record Entry(CdStagePayload payload,
                        int meshMappings, int sparksMappings, int sparksAnimations, int boosterMappings,
                        int launchAnimations, int pathSwapMappings, int pathSwapAnimations, int lampMappings,
                        int searchlightMappings, int lightEdgeMappings, int lightEdgeAnimations,
                        int spikeLaunchMappings, int jumpSpikeBallMappings, int kanabunMappings1,
                        int kanabunAnimations1, int kanabunMappings2, int kanabunAnimations2,
                        int kabasiraMappings, int kabasiraAnimations, int hotaruMappings1, int hotaruAnimations1,
                        int hotaruMappings2, int hotaruAnimations2, int sectionRanges) { }

    private SszObjectCatalogue() { }

    /** The stage's offset for {@code column}, or -1 where the stage has no such table. */
    public static int offset(CdStageImage image, String column) {
        return image == null ? -1 : TABLES.forRelease(image.variant()).offset(image.payload(), column);
    }

    public static Entry entry(CdStageImage image) {
        return ENTRIES.forRelease(image.variant()).get(image.payload());
    }

    private static Map<CdStagePayload, Entry> load(CdObjectTables tables) {
        Map<CdStagePayload, Entry> out = new EnumMap<>(CdStagePayload.class);
        for (CdStagePayload p : CdStagePayload.values()) {
            out.put(p, new Entry(p, tables.offset(p, "meshMappings"), tables.offset(p, "sparksMappings"), tables.offset(p, "sparksAnimations"),
                    tables.offset(p, "boosterMappings"), tables.offset(p, "launchAnimations"), tables.offset(p, "pathSwapMappings"),
                    tables.offset(p, "pathSwapAnimations"), tables.offset(p, "lampMappings"), tables.offset(p, "searchlightMappings"),
                    tables.offset(p, "lightEdgeMappings"), tables.offset(p, "lightEdgeAnimations"), tables.offset(p, "spikeLaunchMappings"),
                    tables.offset(p, "jumpSpikeBallMappings"), tables.offset(p, "kanabunMappings1"), tables.offset(p, "kanabunAnimations1"),
                    tables.offset(p, "kanabunMappings2"), tables.offset(p, "kanabunAnimations2"), tables.offset(p, "kabasiraMappings"),
                    tables.offset(p, "kabasiraAnimations"), tables.offset(p, "hotaruMappings1"), tables.offset(p, "hotaruAnimations1"),
                    tables.offset(p, "hotaruMappings2"), tables.offset(p, "hotaruAnimations2"), tables.offset(p, "sectionRanges")));
        }
        return Map.copyOf(out);
    }
}
