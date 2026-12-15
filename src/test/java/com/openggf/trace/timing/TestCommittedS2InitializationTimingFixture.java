package com.openggf.trace.timing;

import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Native stock Sonic and Tails load timing, including the seven special-stage returns. */
class TestCommittedS2InitializationTimingFixture {
    private static final Path RUN = Path.of("src/test/resources/traces/s2/runs/s2-sonic-tails-complete-emeralds");

    @Test
    void fullEmeraldHillMovieRetainsTheLoadAfterTheSecondHalfpipe() throws Exception {
        Path run = RUN.resolveSibling("s2-ehz-halfpipe-roundtrip");
        var manifest = TraceRunManifest.load(run.resolve("run_manifest.json"));
        var movie = new Bk2MovieLoader().load(run.resolve(manifest.sourceBk2()));
        assertEquals(22819, movie.getFrameCount());
        assertEquals(6, manifest.segments().size());
        var file = run.resolve("initialization_timing.jsonl.gz");
        var digest = MessageDigest.getInstance("SHA-256");
        assertEquals(4234, Files.size(file));
        assertEquals("ea8f2bcfc7dc0c937eb8896733783b0a6e0f6831f6fe903702cfa478e8b61cc0",
                HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file))));
        try (var input = new GZIPInputStream(Files.newInputStream(file))) {
            byte[] logical = input.readAllBytes();
            assertEquals(102910, logical.length);
            assertEquals("d1d69681d8ab07978d5d2d179390cbd6392cab486ac0116ab65d4d85a3d4d1e1",
                    HexFormat.of().formatHex(digest.digest(logical)));
        }
        var events = InitializationTimingStreamLoader.loadRun(run, manifest, movie.getFrameCount()).events();
        assertEquals(428, events.size());
        assertEquals(9550, events.getFirst().rawFrame());
        assertEquals(22756, events.getLast().rawFrame());
        assertEquals(190, events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.HOLD).count());
        assertEquals(160, events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.VINT_0).count());
        assertEquals(78, events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.RESUME).count());
        assertEquals(java.util.Map.of(1L, 147L, 2L, 150L, 3L, 131L), events.stream().collect(
                java.util.stream.Collectors.groupingBy(InitializationTimingEvent::loadOrdinal,
                        java.util.stream.Collectors.counting())));
    }

    @Test
    void recordedOperationsCoverEveryFreshLevelAfterColdEntry() throws Exception {
        var manifest = TraceRunManifest.load(RUN.resolve("run_manifest.json"));
        var movie = new Bk2MovieLoader().load(RUN.resolve(manifest.sourceBk2()));
        assertEquals(259590, movie.getFrameCount());
        var file = RUN.resolve("initialization_timing.jsonl.gz");
        assertEquals(29656, Files.size(file));
        var digest = MessageDigest.getInstance("SHA-256");
        assertEquals("26e7698d72a35303c31edcb78c8b799ef8e96b40eddc77c131047117be196c06",
                HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file))));
        try (var input = new GZIPInputStream(Files.newInputStream(file))) {
            assertEquals("b0ada23f5bebe54c3f5ad6cd990de49520851b22485b90697f280445c1f60a3b",
                    HexFormat.of().formatHex(digest.digest(input.readAllBytes())));
        }
        var events = InitializationTimingStreamLoader.loadRun(RUN, manifest, movie.getFrameCount()).events();
        assertEquals(3792, events.size());
        assertEquals(10183, events.getFirst().rawFrame());
        assertEquals(239417, events.getLast().rawFrame());
        assertEquals(1716, events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.HOLD).count());
        assertEquals(1447, events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.VINT_0).count());
        var resumes = events.stream().filter(e -> e.operation() == InitializationTimingEvent.Operation.RESUME)
                .collect(java.util.stream.Collectors.groupingBy(InitializationTimingEvent::loadOrdinal));
        assertEquals(27, resumes.size());
        for (var operations : resumes.values()) {
            // loadZoneBlockMaps / LoadAnimatedBlocks and BuildSprites / AniArt_Load
            // each have a separate boundary, including loads with no interrupt between them.
            assertEquals(2, operations.stream().filter(e -> e.phase() == InitializationTimingEvent.Phase.LEVEL_SETUP).count());
            assertEquals(2, operations.stream().filter(e -> e.phase() == InitializationTimingEvent.Phase.INITIAL_PRESENTATION).count());
        }
    }
}
