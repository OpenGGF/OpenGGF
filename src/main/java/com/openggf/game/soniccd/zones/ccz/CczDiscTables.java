package com.openggf.game.soniccd.zones.ccz;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageTables;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Stage-file offsets of the Collision Chaos tables, generated from the user's disc by
 * {@code tools/soniccd/ccz_cycle_catalogue.py}. The resource holds offsets, lengths and VRAM words only.
 */
final class CczDiscTables {
    private static final String RESOURCE = "/soniccd/ccz-disc-tables.tsv";
    private static final CdStageTables<Map<CdStagePayload, List<Row>>> ROWS =
            CdStageTables.load(RESOURCE, CczDiscTables::load);

    /**
     * {@code kind} is {@code script} (a CycleColor script and its colours), {@code wobble} (a = WobbleTable,
     * b = the water section bounds), {@code frame} (a = primary window, b = secondary window of frame
     * {@code slot}) or {@code dma} (a = DMA length in words, b = VDP command word of window {@code slot}).
     */
    record Row(String kind, int slot, int a, int b) { }

    private CczDiscTables() { }

    static List<Row> rows(CdStageImage image) {
        return ROWS.forRelease(image.variant()).getOrDefault(image.payload(), List.of());
    }

    static List<Row> rows(CdStageImage image, String kind) {
        return rows(image).stream().filter(row -> row.kind().equals(kind)).toList();
    }

    private static Map<CdStagePayload, List<Row>> load(String resource) {
        Map<CdStagePayload, List<Row>> rows = new EnumMap<>(CdStagePayload.class);
        try (InputStream stream = CczDiscTables.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing " + resource);
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII));
            boolean header = false;
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] cells = line.split("\t");
                if (!header) {
                    if (!List.of(cells).equals(List.of("stage", "kind", "slot", "a", "b"))) {
                        throw new IllegalStateException(resource + " has unexpected columns");
                    }
                    header = true;
                    continue;
                }
                rows.computeIfAbsent(CdStagePayload.valueOf(cells[0]), k -> new ArrayList<>()).add(
                        new Row(cells[1], Integer.parseInt(cells[2]), Integer.parseInt(cells[3], 16),
                                Integer.parseInt(cells[4], 16)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        rows.replaceAll((k, v) -> List.copyOf(v));
        return Map.copyOf(rows);
    }
}
