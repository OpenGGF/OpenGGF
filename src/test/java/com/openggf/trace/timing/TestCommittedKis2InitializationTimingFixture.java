package com.openggf.trace.timing;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the KiS2 complete run's native initialization-timing stream, recorded by
 * TraceChaser's Kis2InitializationTimingObserver (--initialization-timing) over
 * the committed BK2. Every Level entry after the cold load is represented. The
 * HTZ loads' level_data_decode covers LoadZoneTiles' chunk-patch KosDec as well
 * as the primary one (KiS2 s2.asm:6470-6499), so both HTZ acts carry the same
 * two-source fingerprint the engine selects.
 */
class TestCommittedKis2InitializationTimingFixture {
    private static final Path RUN = Path.of("src/test/resources/traces/kis2/runs/kis2-full-run-all-emeralds");
    private static final int MOVIE_FRAMES = 268301;
    private static final String HTZ_DECODE =
            "sha256:33e25ac9d350aff83955b88236e61f4126e2d46cc9b043a3bb12268e6a447096";

    @Test
    void initializationRetainsItsNativeInventory() throws Exception {
        Path path = RUN.resolve("initialization_timing.jsonl.gz");
        assertEquals(26160, Files.size(path));
        assertEquals("ddb836a9d220024d7b66c033993fae3b917987f0ce4271ef0dabb90f01a01e23",
                sha256(Files.readAllBytes(path)));
        byte[] logical;
        try (var input = new GZIPInputStream(Files.newInputStream(path))) {
            logical = input.readAllBytes();
        }
        assertEquals(903565, logical.length);
        assertEquals("4b093a08d1f2277b894383895b8086892594ed1fa23fdf7b1a6a88cd1c61ba9c", sha256(logical));
        var manifest = com.openggf.trace.TraceRunManifest.load(RUN.resolve("run_manifest.json"));
        var events = InitializationTimingStreamLoader.loadRun(RUN, manifest, MOVIE_FRAMES).events();
        assertEquals(3739, events.size());
        assertEquals(28, events.stream().map(InitializationTimingEvent::loadOrdinal).distinct().count());
        assertEquals(1782, count(events, InitializationTimingEvent.Operation.HOLD));
        assertEquals(1502, count(events, InitializationTimingEvent.Operation.VINT_0));
        assertEquals(455, count(events, InitializationTimingEvent.Operation.RESUME));
        assertEquals(9214, events.getFirst().rawFrame());
        assertEquals(244379, events.getLast().rawFrame());
    }

    @Test
    void htzDecodesIncludeTheChunkPatch() throws Exception {
        var manifest = com.openggf.trace.TraceRunManifest.load(RUN.resolve("run_manifest.json"));
        var htz = InitializationTimingStreamLoader.loadRun(RUN, manifest, MOVIE_FRAMES).events().stream()
                .filter(e -> e.submissionFingerprint().equals(HTZ_DECODE))
                .map(InitializationTimingEvent::loadOrdinal).distinct().toList();
        assertEquals(java.util.List.of(16L, 17L), htz);
    }

    private static long count(java.util.List<InitializationTimingEvent> events, InitializationTimingEvent.Operation op) {
        return events.stream().filter(e -> e.operation() == op).count();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
