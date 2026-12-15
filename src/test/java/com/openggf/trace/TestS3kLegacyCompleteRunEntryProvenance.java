package com.openggf.trace;

import com.openggf.tests.trace.TraceFixtureRoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestS3kLegacyCompleteRunEntryProvenance {
    @ParameterizedTest
    @CsvSource({
            "hpz22_completerun, 144, 267044, saved2_status_secondary, 33",
            "dez_completerun, 1, 405557, camera_x_pos, 908098304",
            "ssz_completerun,,,,"
    })
    void metadataSuppliesOnlyTheObservedEntryBank(String fixture, Integer rings, Integer timer,
                                                  String extraField, Integer extraValue)
            throws Exception {
        Path directory = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/s3k", fixture));
        TraceMetadata metadata = TraceMetadata.load(directory.resolve("metadata.json"));

        assertEquals(LevelEntryPlacementSource.START_TABLE, metadata.levelEntryPlacementSource());
        Map<String, Integer> expected = rings == null ? null : Map.of(
                "act3_flag", 0xFF, "act3_ring_count", rings, "act3_timer", timer, extraField, extraValue);
        assertEquals(expected, metadata.levelEntryRam());
    }
}
