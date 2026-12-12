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
 * two-source fingerprint the engine selects. RunObject dispatches each live
 * slot separately (s2.asm:29833-29846), so every Obj34 title-card slot is its
 * own initial_objects phase.
 */
class TestCommittedKis2InitializationTimingFixture {
    private static final Path RUN = Path.of("src/test/resources/traces/kis2/runs/kis2-full-run-all-emeralds");
    private static final int MOVIE_FRAMES = 268301;
    private static final String HTZ_DECODE =
            "sha256:33e25ac9d350aff83955b88236e61f4126e2d46cc9b043a3bb12268e6a447096";

    private static final String OBJ34_DISPATCH =
            "sha256:c964be40d8ecd2ce97c3f38f3c32d401100935473e5bad41f0d10d5d8288655a";

    @Test
    void initializationRetainsItsNativeInventory() throws Exception {
        Path path = RUN.resolve("initialization_timing.jsonl.gz");
        assertEquals(27690, Files.size(path));
        assertEquals("38ab78390998eebc8715edcb54e43f12f9effcbf68647557cbc2be1b97288693",
                sha256(Files.readAllBytes(path)));
        byte[] logical;
        try (var input = new GZIPInputStream(Files.newInputStream(path))) {
            logical = input.readAllBytes();
        }
        assertEquals(936868, logical.length);
        assertEquals("ebb2303a469dd07f908b3e229e833b6d0505a7f5df7010a4113599fb38e4591b", sha256(logical));
        var manifest = com.openggf.trace.TraceRunManifest.load(RUN.resolve("run_manifest.json"));
        var events = InitializationTimingStreamLoader.loadRun(RUN, manifest, MOVIE_FRAMES).events();
        assertEquals(3875, events.size());
        assertEquals(28, events.stream().map(InitializationTimingEvent::loadOrdinal).distinct().count());
        assertEquals(1782, count(events, InitializationTimingEvent.Operation.HOLD));
        assertEquals(1502, count(events, InitializationTimingEvent.Operation.VINT_0));
        assertEquals(591, count(events, InitializationTimingEvent.Operation.RESUME));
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

    @Test
    void eachTitleCardSlotIsItsOwnPhase() throws Exception {
        var manifest = com.openggf.trace.TraceRunManifest.load(RUN.resolve("run_manifest.json"));
        var firstLoadTitleSlots = InitializationTimingStreamLoader.loadRun(RUN, manifest, MOVIE_FRAMES).events().stream()
                .filter(e -> e.loadOrdinal() == 1 && e.submissionFingerprint().equals(OBJ34_DISPATCH))
                .map(InitializationTimingEvent::phaseOrdinal).distinct().count();
        assertEquals(6, firstLoadTitleSlots);
    }

    private static long count(java.util.List<InitializationTimingEvent> events, InitializationTimingEvent.Operation op) {
        return events.stream().filter(e -> e.operation() == op).count();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
