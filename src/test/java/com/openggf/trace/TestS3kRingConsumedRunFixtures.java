package com.openggf.trace;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The S3K complete runs that carry {@code ring_consumed} aux events load
 * strictly in every level segment. Each event names a {@code Ring_status_table}
 * word ($400 bytes, one word per layout ring) that Test_Ring_Collisions set to
 * {@code $0604} on touch (loc_EAC6, sonic3k.asm:18549) or {@code -1} on a
 * Lightning attract (18588). An index can repeat inside one segment after a
 * layout reload (an in-segment act change, or a reload that clears the table
 * through sub_EB1A, 18599-18608). Special stages use their own reader and are
 * neither advertised nor populated.
 */
class TestS3kRingConsumedRunFixtures {
    private static final Path RUNS = Path.of("src", "test", "resources", "traces", "s3k", "runs");
    private static final int RING_STATUS_WORDS = 0x400 / 2;

    @ParameterizedTest
    @CsvSource({
            "s3-knux-multibonus-ss, 673",
            "s3k-sonic-tails-complete-emeralds, 3164",
            "s3k-tails-full-chain-all-emeralds, 2880",
            "s3k-knuckles-complete-superemeralds, 2327",
    })
    void everyLevelSegmentLoadsStrictlyWithItsRings(String run, int expectedRings) throws IOException {
        List<Path> segments;
        try (Stream<Path> children = Files.list(RUNS.resolve(run))) {
            segments = children.filter(p -> Files.exists(p.resolve("aux_state.jsonl.gz"))).sorted().toList();
        }
        assertFalse(segments.isEmpty(), run);
        int total = 0;
        for (Path segment : segments) {
            if (segment.getFileName().toString().matches("ss(_\\d+)?")) {
                assertFalse(Files.readString(segment.resolve("metadata.json")).contains("ring_consumed_per_frame"),
                        segment.toString());
                assertFalse(auxText(segment).contains("\"event\":\"ring_consumed\""), segment.toString());
                continue;
            }
            TraceData trace = TraceData.load(segment);
            assertTrue(trace.metadata().hasPerFrameRingConsumed(), segment.toString());
            for (int frame = 0; frame < trace.frameCount(); frame++) {
                for (TraceEvent.RingConsumed ring : trace.ringsConsumedForFrame(frame)) {
                    assertEquals(frame, ring.frame(), segment.toString());
                    assertTrue(ring.index() >= 0 && ring.index() < RING_STATUS_WORDS,
                            segment + " index " + ring.index());
                    total++;
                }
            }
        }
        assertEquals(expectedRings, total, run);
    }

    private static String auxText(Path segment) throws IOException {
        try (InputStream in = new GZIPInputStream(Files.newInputStream(segment.resolve("aux_state.jsonl.gz")))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
