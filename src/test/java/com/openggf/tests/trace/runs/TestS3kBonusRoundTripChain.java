package com.openggf.tests.trace.runs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Check the complete Angel Island visit on both sides of a recorded bonus stage. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kBonusRoundTripChain extends AbstractRunChainTest {
    private static final Path RUNS = Path.of("src/test/resources/traces/s3k/runs");

    @Test
    void gumballRoundTrip() throws Exception {
        checkRoundTrip("gumball", "s3-knux-multibonus-ss", 1, 59, 69);
    }

    @Test
    void pachinkoRoundTrip() throws Exception {
        checkRoundTrip("pachinko", "s3k-knuckles-complete-superemeralds", 5, 38, 108);
    }

    private void checkRoundTrip(String type, String movie, int bonus, int before, int after) throws Exception {
        Path dedicated = RUNS.resolve("s3k-aiz-" + type + "-roundtrip");
        if (Files.isDirectory(dedicated)) {
            assertChainReplay(dedicated);
            return;
        }

        // The installed movies contain these visits inside longer runs.
        // Start at movie entry so the game earns the checkpoint, its path,
        // rings, RNG and pending art without any standalone import.
        Path directory = RUNS.resolve(movie);
        var manifest = TraceRunManifest.load(directory.resolve("run_manifest.json"));
        var segments = manifest.segments();
        assertEquals("level", segments.get(bonus - 1).kind());
        assertEquals(0, segments.get(bonus - 1).zoneId());
        assertEquals("bonus_stage", segments.get(bonus).kind());
        assertEquals(type, segments.get(bonus).bonusStageType());
        assertEquals("level", segments.get(bonus + 1).kind());
        assertEquals(0, segments.get(bonus + 1).zoneId());
        var entry = manifest.transitions().get(bonus - 1);
        var exit = manifest.transitions().get(bonus);
        assertEquals("starpost_bonus", entry.entryKind());
        assertEquals(before, entry.ringsBefore());
        assertEquals("stage_exit", exit.entryKind());
        assertEquals(after, exit.ringsAfter());

        // Cross into the following stage so the return level closes and
        // publishes all its comparisons, including the final input row.
        assertChainReplayThroughSegmentRow(directory, bonus + 2, 1);
        var mapper = new ObjectMapper();
        for (int segment = bonus - 1; segment <= bonus + 1; segment++) {
            var report = mapper.readTree(writtenSegmentReport(segment));
            assertTrue(report.path("complete").asBoolean(), segments.get(segment).dir());
            assertTrue(report.path("comparedFrames").asInt() > 0, segments.get(segment).dir());
        }
    }
}
