package com.openggf.trace;

import com.openggf.tests.trace.TraceFixtureRoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestS3kLegacyCompleteRunEntryProvenance {
    @ParameterizedTest
    @CsvSource({
            "hpz22_completerun, 255, 144, 267044, 33, 914751488",
            "dez_completerun, 255, 1, 405557, 0, 908098304",
            "ssz_completerun, 0, 0, 0, 0, 429947648"
    })
    void fullPreLevelObservationKeepsTheContinuationFlagAndBothCameraWords(
            String fixture, int flag, int rings, int timer, int savedStatus, int cameraX)
            throws Exception {
        Path directory = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/s3k", fixture));
        TraceMetadata metadata = TraceMetadata.load(directory.resolve("metadata.json"));

        assertEquals(LevelEntryPlacementSource.START_TABLE, metadata.levelEntryPlacementSource());
        var ram = metadata.levelEntryRam();
        assertEquals(59, ram.size());
        assertEquals(0, metadata.lastStarPostHit());
        assertEquals(flag, ram.get("act3_flag"));
        assertEquals(rings, ram.get("act3_ring_count"));
        assertEquals(timer, ram.get("act3_timer"));
        assertEquals(savedStatus, ram.get("saved2_status_secondary"));
        assertEquals(cameraX, ram.get("camera_x_pos"));
    }
}
