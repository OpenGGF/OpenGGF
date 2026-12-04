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
            "hpz22_completerun, 255",
            "dez_completerun, 255",
            "ssz_completerun,"
    })
    void metadataSuppliesOnlyTheObservedEntryBranch(String fixture, Integer act3Flag) throws Exception {
        Path directory = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/s3k", fixture));
        TraceMetadata metadata = TraceMetadata.load(directory.resolve("metadata.json"));

        assertEquals(LevelEntryPlacementSource.START_TABLE, metadata.levelEntryPlacementSource());
        assertEquals(act3Flag == null ? null : Map.of("act3_flag", act3Flag), metadata.levelEntryRam());
    }
}
