package com.openggf.game.soniccd.objects.art;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;

import java.util.EnumMap;
import java.util.Map;

/**
 * The common objects' catalogue ({@code object-catalogue-common.tsv}, anchors in
 * {@code tools/soniccd/object_catalogue_common.py}). The level-start set has named accessors;
 * the later common columns are read by name with {@link Entry#offset(String)}.
 */
public final class CdObjectCatalogue {
    private static final CdStageTables<CdObjectTables> TABLES = CdObjectTables.regional("common");
    private static final CdStageTables<Map<CdStagePayload, Entry>> ENTRIES =
            TABLES.map(CdObjectCatalogue::load);

    /** Offsets into one stage file; {@code explosionTile} is the explosion's base tile word. */
    public record Entry(CdStagePayload payload, int ringMappings, int ringAnimations, int monitorMappings,
                        int monitorAnimations, int springMappings1, int springMappings2, int springMappings3,
                        int springAnimations, int spikesMappings, int explosionMappings, int explosionAnimations,
                        int pointsMappings, int hudMappings, int hudNumbersArt, int lifeIconArt,
                        int titleCardMappings, int titleCardData, int objectTileIds, int ringDeltas,
                        int explosionTile, CdObjectTables tables) {
        /** Any common column by name ({@code -1} when the stage has no such routine). */
        public int offset(String column) {
            return tables.offset(payload, column);
        }
        public boolean hasSpikes() { return spikesMappings >= 0; }
        public boolean hasObjectTileIds() { return objectTileIds >= 0; }
    }

    private CdObjectCatalogue() { }

    public static Entry entry(CdStageImage image) {
        return ENTRIES.forRelease(image.variant()).get(image.payload());
    }

    /** Registration can precede the stage read. Both layouts must agree on each object ID. */
    public static int registrationId(CdStagePayload payload, String column) {
        int id = TABLES.usa().offset(payload, column);
        if (!column.endsWith("Id") || id != TABLES.japanEurope().offset(payload, column)) {
            throw new IllegalArgumentException("Not a shared object ID: " + column);
        }
        return id;
    }

    private static Map<CdStagePayload, Entry> load(CdObjectTables tables) {
        Map<CdStagePayload, Entry> entries = new EnumMap<>(CdStagePayload.class);
        for (CdStagePayload p : CdStagePayload.values()) {
            entries.put(p, new Entry(p, tables.offset(p, "ringMappings"), tables.offset(p, "ringAnimations"), tables.offset(p, "monitorMappings"),
                    tables.offset(p, "monitorAnimations"), tables.offset(p, "springMappings1"), tables.offset(p, "springMappings2"),
                    tables.offset(p, "springMappings3"), tables.offset(p, "springAnimations"), tables.offset(p, "spikesMappings"),
                    tables.offset(p, "explosionMappings"), tables.offset(p, "explosionAnimations"), tables.offset(p, "pointsMappings"),
                    tables.offset(p, "hudMappings"), tables.offset(p, "hudNumbersArt"), tables.offset(p, "lifeIconArt"), tables.offset(p, "titleCardMappings"),
                    tables.offset(p, "titleCardData"), tables.offset(p, "objectTileIds"), tables.offset(p, "ringDeltas"), tables.offset(p, "explosionTile"), tables));
        }
        return Map.copyOf(entries);
    }

}
