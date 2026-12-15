package com.openggf.trace.timing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the immutable publication evidence for the approved S3K hardware-timing
 * fleet. The TSV expectations are reviewed literals from native candidates,
 * never values derived by invoking the recorder during this test.
 */
class TestCommittedHardwareTimingFixtures {

    private static final Path FIXTURE_ROOT = resolveProjectRoot()
            .resolve("src/test/resources/traces/s3k");
    private static final Path PUBLICATION_MANIFEST =
            FIXTURE_ROOT.resolve("hardware-timing-publication.tsv");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CANDIDATE_B_COMPLETE_RUN_OWNER =
            "v642-complete-sonic-tails-candidate-b";
    private static final Map<String, RunOwnership> EXPECTED_RUN_OWNERSHIP =
            Map.of(
                    "runs/s3-knux-multibonus-ss/",
                    new RunOwnership("v637-knuckles-b",
                            "s3-knux-multibonus-ss"),
                    "runs/s3k-knuckles-complete-superemeralds/",
                    new RunOwnership("v638-knuckles-superemeralds",
                            "s3k-knuckles-complete-superemeralds"));
    private static final Map<String, Ownership> EXPECTED_STANDALONE_OWNERSHIP =
            Map.ofEntries(
                    Map.entry("aiz1_to_hcz_fullrun",
                            new Ownership("v638-aiz-hcz-transition",
                                    "aiz1_to_hcz_fullrun")),
                    Map.entry("cnz", new Ownership("v637-standard-cnz", ".")),
                    Map.entry("mgz", new Ownership("v637-standard-mgz", ".")),
                    Map.entry("aiz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "aiz")),
                    Map.entry("hcz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "hcz")),
                    Map.entry("mgz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "mgz")),
                    Map.entry("cnz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "cnz")),
                    Map.entry("icz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "icz")),
                    Map.entry("lbz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "lbz")),
                    Map.entry("mhz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "mhz")),
                    Map.entry("fbz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "fbz")),
                    Map.entry("soz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "soz")),
                    Map.entry("lrz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "lrz")),
                    Map.entry("hpz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "hpz22")),
                    Map.entry("ssz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "hpz")),
                    Map.entry("dez_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "ssz")),
                    Map.entry("ddz_completerun",
                            new Ownership(CANDIDATE_B_COMPLETE_RUN_OWNER, "dez23")),
                    // SSZ1 cold route spliced onto the complete-run prefix
                    // (tools/traces/compose_route_on_movie_prefix.py); comparison only.
                    Map.entry("ssz1_cold_route_native",
                            new Ownership("ssz1-cold-route-composite-20261102", "hpz")));
    private static final Set<String> EXPECTED_DESTINATIONS = Set.of(
            "aiz1_to_hcz_fullrun",
            "aiz_completerun",
            "cnz",
            "cnz_completerun",
            "ddz_completerun",
            "dez_completerun",
            "fbz_completerun",
            "hcz_completerun",
            "hpz_completerun",
            "icz_completerun",
            "lbz_completerun",
            "lrz_completerun",
            "mgz",
            "mgz_completerun",
            "mhz_completerun",
            "runs/s3-knux-multibonus-ss/aiz",
            "runs/s3-knux-multibonus-ss/aiz_2",
            "runs/s3-knux-multibonus-ss/aiz_3",
            "runs/s3-knux-multibonus-ss/aiz_4",
            "runs/s3-knux-multibonus-ss/aiz_5",
            "runs/s3-knux-multibonus-ss/gumball",
            "runs/s3-knux-multibonus-ss/gumball_2",
            "runs/s3-knux-multibonus-ss/hcz",
            "runs/s3-knux-multibonus-ss/hcz_2",
            "runs/s3-knux-multibonus-ss/hcz_3",
            "runs/s3-knux-multibonus-ss/hcz_4",
            "runs/s3-knux-multibonus-ss/hcz_5",
            "runs/s3-knux-multibonus-ss/hcz_6",
            "runs/s3-knux-multibonus-ss/mgz",
            "runs/s3-knux-multibonus-ss/mgz_2",
            "runs/s3-knux-multibonus-ss/mgz_3",
            "runs/s3-knux-multibonus-ss/pachinko",
            "runs/s3-knux-multibonus-ss/slots",
            "runs/s3-knux-multibonus-ss/slots_2",
            "runs/s3-knux-multibonus-ss/slots_3",
            "runs/s3-knux-multibonus-ss/slots_4",
            "runs/s3-knux-multibonus-ss/slots_5",
            "runs/s3-knux-multibonus-ss/ss",
            "runs/s3-knux-multibonus-ss/ss_2",
            "runs/s3-knux-multibonus-ss/ss_3",
            "runs/s3k-knuckles-complete-superemeralds/aiz",
            "runs/s3k-knuckles-complete-superemeralds/ss",
            "runs/s3k-knuckles-complete-superemeralds/aiz_2",
            "runs/s3k-knuckles-complete-superemeralds/ss_2",
            "runs/s3k-knuckles-complete-superemeralds/aiz_3",
            "runs/s3k-knuckles-complete-superemeralds/pachinko",
            "runs/s3k-knuckles-complete-superemeralds/aiz_4",
            "runs/s3k-knuckles-complete-superemeralds/pachinko_2",
            "runs/s3k-knuckles-complete-superemeralds/aiz_5",
            "runs/s3k-knuckles-complete-superemeralds/hcz",
            "runs/s3k-knuckles-complete-superemeralds/pachinko_3",
            "runs/s3k-knuckles-complete-superemeralds/hcz_2",
            "runs/s3k-knuckles-complete-superemeralds/ss_3",
            "runs/s3k-knuckles-complete-superemeralds/hcz_3",
            "runs/s3k-knuckles-complete-superemeralds/gumball",
            "runs/s3k-knuckles-complete-superemeralds/hcz_4",
            "runs/s3k-knuckles-complete-superemeralds/ss_4",
            "runs/s3k-knuckles-complete-superemeralds/hcz_5",
            "runs/s3k-knuckles-complete-superemeralds/slots",
            "runs/s3k-knuckles-complete-superemeralds/hcz_6",
            "runs/s3k-knuckles-complete-superemeralds/ss_5",
            "runs/s3k-knuckles-complete-superemeralds/hcz_7",
            "runs/s3k-knuckles-complete-superemeralds/mgz",
            "runs/s3k-knuckles-complete-superemeralds/ss_6",
            "runs/s3k-knuckles-complete-superemeralds/mgz_2",
            "runs/s3k-knuckles-complete-superemeralds/cnz",
            "runs/s3k-knuckles-complete-superemeralds/ss_7",
            "runs/s3k-knuckles-complete-superemeralds/cnz_2",
            "runs/s3k-knuckles-complete-superemeralds/icz",
            "runs/s3k-knuckles-complete-superemeralds/lbz",
            "runs/s3k-knuckles-complete-superemeralds/gumball_2",
            "runs/s3k-knuckles-complete-superemeralds/lbz_2",
            "runs/s3k-knuckles-complete-superemeralds/mhz",
            "runs/s3k-knuckles-complete-superemeralds/dez23",
            "runs/s3k-knuckles-complete-superemeralds/ss_8",
            "runs/s3k-knuckles-complete-superemeralds/mhz_2",
            "runs/s3k-knuckles-complete-superemeralds/dez23_2",
            "runs/s3k-knuckles-complete-superemeralds/ss_9",
            "runs/s3k-knuckles-complete-superemeralds/mhz_3",
            "runs/s3k-knuckles-complete-superemeralds/dez23_3",
            "runs/s3k-knuckles-complete-superemeralds/ss_10",
            "runs/s3k-knuckles-complete-superemeralds/mhz_4",
            "runs/s3k-knuckles-complete-superemeralds/dez23_4",
            "runs/s3k-knuckles-complete-superemeralds/ss_11",
            "runs/s3k-knuckles-complete-superemeralds/mhz_5",
            "runs/s3k-knuckles-complete-superemeralds/dez23_5",
            "runs/s3k-knuckles-complete-superemeralds/ss_12",
            "runs/s3k-knuckles-complete-superemeralds/mhz_6",
            "runs/s3k-knuckles-complete-superemeralds/fbz",
            "runs/s3k-knuckles-complete-superemeralds/dez23_6",
            "runs/s3k-knuckles-complete-superemeralds/ss_13",
            "runs/s3k-knuckles-complete-superemeralds/fbz_2",
            "runs/s3k-knuckles-complete-superemeralds/gumball_3",
            "runs/s3k-knuckles-complete-superemeralds/fbz_3",
            "runs/s3k-knuckles-complete-superemeralds/dez23_7",
            "runs/s3k-knuckles-complete-superemeralds/ss_14",
            "runs/s3k-knuckles-complete-superemeralds/fbz_4",
            "runs/s3k-knuckles-complete-superemeralds/soz",
            "runs/s3k-knuckles-complete-superemeralds/pachinko_4",
            "runs/s3k-knuckles-complete-superemeralds/soz_2",
            "runs/s3k-knuckles-complete-superemeralds/lrz",
            "runs/s3k-knuckles-complete-superemeralds/pachinko_5",
            "runs/s3k-knuckles-complete-superemeralds/lrz_2",
            "runs/s3k-knuckles-complete-superemeralds/slots_2",
            "runs/s3k-knuckles-complete-superemeralds/lrz_3",
            "runs/s3k-knuckles-complete-superemeralds/hpz22",
            "runs/s3k-knuckles-complete-superemeralds/hpz",
            "soz_completerun",
            "ssz1_cold_route_native",
            "ssz_completerun");
    /**
     * Approved schema-2 fixtures whose represented route reaches a gameplay
     * consumer of {@code Kos_decomp_queue_count}. Each must carry both direct
     * and module ledgers at its ROM-owned boundaries.
     *
     * <p>The multi-bonus run's first AIZ segment begins at camera X 0x1300,
     * after the intro consumer, so it is intentionally absent.</p>
     */
    private static final Map<String, String> SCHEMA_TWO_DIRECT_CONSUMER_FIXTURES =
            Map.ofEntries(
                    Map.entry("aiz1_to_hcz_fullrun", "AIZ intro"),
                    Map.entry("aiz_completerun", "AIZ intro"),
                    Map.entry("hcz_completerun",
                            "HCZ decompression consumer"),
                    Map.entry("mgz_completerun",
                            "MGZ decompression consumer"),
                    Map.entry("cnz_completerun",
                            "CNZ decompression consumer"),
                    Map.entry("icz_completerun",
                            "ICZ1-to-ICZ2 act transition"),
                    Map.entry(
                            "runs/s3k-knuckles-complete-superemeralds/aiz",
                            "AIZ intro"),
                    Map.entry(
                            "runs/s3k-knuckles-complete-superemeralds/icz",
                            "ICZ act/zone transition"));

    @Test
    void standaloneLoadWindowsKeepOnlyTheirObservedRows() throws Exception {
        Path boulder = FIXTURE_ROOT.resolve("lrz_completerun");
        Path lavaReef = FIXTURE_ROOT.resolve("hpz22_completerun");
        Path deathEgg = FIXTURE_ROOT.resolve("ssz_completerun");
        assertFile(boulder.resolve("initialization_timing.jsonl.gz"),
                "bdfc67f37399d79b35dd55c3f83fb58a98716c31e825bba0ee7b2ab3b3263046", 531);
        assertFile(lavaReef.resolve("initialization_timing.jsonl.gz"),
                "b34276855bb739b4ccf04425846b943c2e00a0145d99d75f0e18ec9d56b4111e", 956);
        assertFile(deathEgg.resolve("initialization_timing.jsonl.gz"),
                "40d16de1718d07216e4cb8b5644c904f27fdbfe807a0064aadc80a357b565845", 391);
        var reef = TraceMetadata.load(lavaReef.resolve("metadata.json"));
        var egg = TraceMetadata.load(deathEgg.resolve("metadata.json"));
        assertLoadWindow(boulder, TraceMetadata.load(boulder.resolve("metadata.json")), 21, 38709, 38754);
        assertLoadWindow(lavaReef, reef, 79, 9354, 16259);
        assertLoadWindow(deathEgg, egg, 16, 44103, 44146);
        assertEquals(Set.of(38437), HardwareTimingStreamLoader.load(deathEgg, egg).levelLoopModuleHoldRows());
    }

    private static void assertLoadWindow(Path dir, TraceMetadata metadata, int size,
                                         int firstRow, int lastRow) throws Exception {
        var events = InitializationTimingStreamLoader.load(dir, metadata).events();
        assertEquals(size, events.size());
        assertEquals(firstRow, events.getFirst().rawFrame());
        assertEquals(lastRow, events.getLast().rawFrame());
    }

    @Test
    void approvedInitializationCompanionsMatchLiteralNativePublication() throws Exception {
        // Native producer 80218a0; exact files approved on 2026-11-04.
        // initialization_timing re-recorded at TraceChaser b3b7ccc (2026-12-05):
        // one initial_objects boundary per Gumball load, at its clock reader.
        // These literals pin captured bytes, independently of recorder execution.
        Path run = FIXTURE_ROOT.resolve("runs/s3-knux-multibonus-ss");
        assertFile(run.resolve("initialization_timing.jsonl.gz"),
                "333684b1924e1daee134da105dbb0d8e2fade6539d9af6b95d3c583faf2afecd", 6921);
        assertFile(run.resolve("initialization_hardware_timing.jsonl.gz"),
                "f331b54a3025395aeb4b0890b5b71885db0194d084b01f890d24c5e583c54b82", 1791);
    }

    @Test
    void sonicAndTailsInitializationCompanionsMatchNativeRecapture() throws Exception {
        Path run = FIXTURE_ROOT.resolve("runs/s3k-sonic-tails-complete-emeralds");
        assertFile(run.resolve("initialization_timing.jsonl.gz"),
                "0562399020e4c20e12aa1030d089338153c4c97d73cc6bca072f3d70c097ac11", 17510);
        assertFile(run.resolve("initialization_hardware_timing.jsonl.gz"),
                "c34f12970d279f16dccf126bf000e3b5659a647f6ed7bde18731c4437b6fff51", 4765);
    }

    @Test
    void tailsInitializationCompanionsMatchNativeRecapture() throws Exception {
        Path run = FIXTURE_ROOT.resolve("runs/s3k-tails-full-chain-all-emeralds");
        assertFile(run.resolve("initialization_timing.jsonl.gz"),
                "ecc66c3f31e0c96cc67a928bb935be8378f8fa2f0127c4b10e23112482fc135b", 19641);
        assertFile(run.resolve("initialization_hardware_timing.jsonl.gz"),
                "0d9446744f5913f85dd4bb128210e2f4947b11a0b4d5cedc17edec7b4e65cbf8", 5989);
    }

    @Test
    void knucklesInitializationCompanionsMatchNativeRecapture() throws Exception {
        // The phase timeline and manifest come from TraceChaser 2cad573.
        // The two hardware streams use the queue history from 0ef6250,
        // including the separate retirements of two identical archives.
        Path run = FIXTURE_ROOT.resolve("runs/s3k-knuckles-complete-superemeralds");
        assertFile(run.resolve("hardware_timing_interstitial.jsonl.gz"),
                "d603e3135a0bc1ea2022ce40db6b2e441a7c8f090a146bbec3795b3f7e69eaa2", 9870);
        assertFile(run.resolve("initialization_timing.jsonl.gz"),
                "947a25a24b2ea7d411b7cd9a07efb0f472794d7e6d2b2afd0244cec50e5f3288", 18819);
        assertFile(run.resolve("initialization_hardware_timing.jsonl.gz"),
                "81329e660d9980fe7be9f7ef7eabcf7b0c21a569dd72243c8a52e1e92213d73c", 6059);
    }

    @Test
    void approvedFleetMatchesFrozenPublicationEvidence() throws Exception {
        Set<String> observedDestinations = new HashSet<>();
        List<RunManifestExpectation> runManifests = new ArrayList<>();

        for (String line : Files.readAllLines(PUBLICATION_MANIFEST)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            switch (fields[0]) {
                case "FIXTURE" -> {
                    ExpectedFixture expected = ExpectedFixture.parse(fields);
                    assertTrue(observedDestinations.add(expected.directory()),
                            "duplicate publication destination " + expected.directory());
                    assertOwnership(expected);
                    assertFixture(expected);
                }
                case "RUN_MANIFEST" ->
                        runManifests.add(RunManifestExpectation.parse(fields));
                default -> throw new IllegalArgumentException(
                        "Unknown publication record " + fields[0]);
            }
        }

        assertEquals(EXPECTED_DESTINATIONS, observedDestinations);
        assertEquals(2, runManifests.size(),
                "publication must contain each approved run manifest once");
        assertEquals(Set.of(
                        new RunManifestExpectation(
                                "runs/s3-knux-multibonus-ss/run_manifest.json",
                                "v637-knuckles-b", "3.0", 9504,
                                "ff26c28c6a65eee3d096e2b079175ab938c502cabba4dfabe4a3b6123dd0306c",
                                25, 22),
                        new RunManifestExpectation(
                                "runs/s3k-knuckles-complete-superemeralds/"
                                        + "run_manifest.json",
                                "v638-knuckles-superemeralds",
                                "3.0", 24112,
                                "3bb9ea1adcebb32d2bc3b188ff320a227270956a27c31ef0344e373dae60cf6f",
                                67, 48)),
                new HashSet<>(runManifests));
        for (RunManifestExpectation runManifest : runManifests) {
            assertRunManifest(runManifest);
        }
    }

    @Test
    void eachNativeQueueHasOneContinuousOrdinalSequenceAcrossTheMovie() throws IOException {
        assertRunQueues("s3-knux-multibonus-ss", 392, 256);
        // Two identical Launch Base requests retire at rows 228509 and
        // 228512. The preceding child completion leaves both requests live.
        assertRunQueues("s3k-knuckles-complete-superemeralds", 1214, 803);
        assertRunQueues("s3k-sonic-tails-complete-emeralds", 1285, 848);
        assertRunQueues("s3k-tails-full-chain-all-emeralds", 1317, 863);
    }

    private static void assertRunQueues(String name, long direct, long modules) throws IOException {
        Path run = FIXTURE_ROOT.resolve("runs").resolve(name);
        var segments = TraceRunManifest.load(run.resolve("run_manifest.json")).segments();
        var gaps = HardwareTimingInterstitialStreamLoader.load(run);
        var next = new EnumMap<HardwareWorkKind, Long>(HardwareWorkKind.class);
        // The ordinal belongs to the whole queue, even across the prefix,
        // unrepresented reloads and special stages. Each file in isolation
        // can be strictly increasing while reusing a neighbour's ordinal.
        // Replay deliberately drops pre-run work after validating its shape.
        try (var input = TraceFiles.openReader(TraceFiles.resolve(run, "hardware_timing_interstitial.jsonl"))) {
            for (String line; (line = input.readLine()) != null;) {
                var receipt = MAPPER.readTree(line);
                if (receipt.required("after_segment_index").intValue() != -1) break;
                var kind = HardwareWorkKind.fromWireName(receipt.required("kind").textValue());
                long ordinal = receipt.required("ordinal").longValue();
                assertEquals(next.getOrDefault(kind, 0L).longValue(), ordinal, name + " prefix " + kind);
                next.put(kind, ordinal + 1);
            }
        }
        for (int i = 0; i < segments.size(); ++i) {
            Path dir = run.resolve(segments.get(i).dir());
            var timing = HardwareTimingStreamLoader.load(dir, TraceMetadata.load(dir.resolve("metadata.json")));
            for (var edge : timing.edges()) {
                assertEquals(next.getOrDefault(edge.kind(), 0L).longValue(), edge.ordinal(),
                        () -> dir + " " + edge.kind() + " at row " + edge.rawFrame());
                next.put(edge.kind(), edge.ordinal() + 1);
            }
            for (var entry : gaps.spansAfterSegment(i).entrySet()) {
                var span = entry.getValue();
                assertEquals(next.getOrDefault(entry.getKey(), 0L).longValue(), span.firstOrdinal(),
                        name + " " + entry.getKey() + " after segment " + i);
                next.put(entry.getKey(), span.nextOrdinal());
            }
        }
        assertEquals(Map.of(HardwareWorkKind.KOS_DECOMPRESSION_QUEUE, direct,
                HardwareWorkKind.KOS_MODULE_QUEUE, modules), next, name);
    }

    @Test
    void approvedDirectConsumerInventoryUsesSchemaTwoAndBothLedgers()
            throws Exception {
        assertEquals(Set.of(
                        "aiz1_to_hcz_fullrun",
                        "aiz_completerun",
                        "hcz_completerun",
                        "mgz_completerun",
                        "cnz_completerun",
                        "icz_completerun",
                        "runs/s3k-knuckles-complete-superemeralds/aiz",
                        "runs/s3k-knuckles-complete-superemeralds/icz"),
                SCHEMA_TWO_DIRECT_CONSUMER_FIXTURES.keySet());

        for (Map.Entry<String, String> inventory :
                SCHEMA_TWO_DIRECT_CONSUMER_FIXTURES.entrySet()) {
            String directory = inventory.getKey();
            assertTrue(EXPECTED_DESTINATIONS.contains(directory),
                    inventory.getValue());

            Path fixture = FIXTURE_ROOT.resolve(directory);
            TraceMetadata metadata =
                    TraceMetadata.load(fixture.resolve("metadata.json"));
            assertEquals(5, metadata.traceSchema(), inventory.getValue());

            List<HardwareCompletionEdge> edges =
                    HardwareTimingStreamLoader.load(fixture, metadata).edges();
            assertFalse(edges.isEmpty(), inventory.getValue());
            assertTrue(edges.stream().anyMatch(edge ->
                            edge.kind() == HardwareWorkKind.KOS_DECOMPRESSION_QUEUE
                                    && edge.boundary()
                                    == HardwareServiceBoundary.PRE_MAIN_LOOP),
                    inventory.getValue());
            assertTrue(edges.stream().anyMatch(edge ->
                            edge.kind() == HardwareWorkKind.KOS_MODULE_QUEUE
                                    && (edge.boundary()
                                    == HardwareServiceBoundary.VINT_SERVICE
                                    || edge.boundary()
                                    == HardwareServiceBoundary.POST_OBJECTS)),
                    inventory.getValue());
        }
    }

    private static void assertOwnership(ExpectedFixture expected) {
        Ownership ownership = EXPECTED_STANDALONE_OWNERSHIP.get(
                expected.directory());
        if (ownership == null) {
            RunOwnership run = expectedRunOwnership(expected.directory());
            if (run != null) {
                ownership = new Ownership(
                        run.owner(),
                        Path.of(expected.directory()).getFileName().toString());
            }
        }
        assertEquals(ownership,
                new Ownership(expected.owner(), expected.sourceSegment()),
                expected.directory());
    }

    private static void assertFixture(ExpectedFixture expected) throws Exception {
        Path fixture = FIXTURE_ROOT.resolve(expected.directory());
        Path metadataPath = fixture.resolve("metadata.json");
        JsonNode metadataJson = MAPPER.readTree(metadataPath.toFile());

        assertEquals(expected.traceSchema(), metadataJson.path("trace_schema").intValue(),
                expected.directory());
        // `recorder` / `recorder_version` are deliberately not asserted: hard rule 4
        // makes them opaque provenance that selects no replay behaviour, so pinning
        // their values gates nothing and only goes red the next time a fixture is
        // re-recorded. `trace_schema` above is the field that does select behaviour.
        assertEquals(expected.frameCount(),
                metadataJson.path("trace_frame_count").intValue(),
                expected.directory());
        RunOwnership run = expectedRunOwnership(expected.directory());
        if (run != null) {
            assertEquals(run.runId(), metadataJson.path("run_id").textValue(),
                    expected.directory());
        } else {
            assertFalse(metadataJson.has("run_id"), expected.directory());
        }
        assertFalse(Files.exists(fixture.resolve("run_manifest.json")),
                expected.directory());

        assertFile(fixture, expected.metadata());
        assertFile(fixture, expected.physics());
        assertFile(fixture, expected.aux());
        assertFile(fixture, expected.timing());

        TraceMetadata metadata = TraceMetadata.load(metadataPath);
        List<HardwareCompletionEdge> edges =
                HardwareTimingStreamLoader.load(fixture, metadata).edges();
        assertEquals(expected.eventCount(), edges.size(), expected.directory());
        assertFalse(edges.isEmpty(), expected.directory());
        assertEdge(edges.getFirst(), expected.firstEdge(), expected.directory());
        assertEdge(edges.getLast(), expected.lastEdge(), expected.directory());
        assertTrue(edges.stream().allMatch(edge -> {
            if (edge.rawFrame() < 0
                    || edge.rawFrame() >= metadata.traceFrameCount()) {
                return false;
            }
            if (edge.kind() == HardwareWorkKind.KOS_DECOMPRESSION_QUEUE) {
                return expected.hardwareSchema() == 2
                        && edge.boundary()
                        == HardwareServiceBoundary.PRE_MAIN_LOOP;
            }
            return edge.kind() == HardwareWorkKind.KOS_MODULE_QUEUE
                    && (edge.boundary() == HardwareServiceBoundary.VINT_SERVICE
                    || edge.boundary() == HardwareServiceBoundary.POST_OBJECTS);
        }), expected.directory());
        assertEquals(expected.preMainLoopEventCount(),
                edges.stream().filter(edge ->
                        edge.boundary() == HardwareServiceBoundary.PRE_MAIN_LOOP).count(),
                expected.directory());
        assertEquals(expected.vintServiceEventCount(),
                edges.stream().filter(edge ->
                        edge.boundary() == HardwareServiceBoundary.VINT_SERVICE).count(),
                expected.directory());
        assertEquals(expected.postObjectsEventCount(),
                edges.stream().filter(edge ->
                        edge.boundary() == HardwareServiceBoundary.POST_OBJECTS).count(),
                expected.directory());
    }

    private static void assertRunManifest(RunManifestExpectation expected)
            throws Exception {
        Path path = FIXTURE_ROOT.resolve(expected.path());
        assertFile(path, expected.hash(), expected.bytes());
        TraceRunManifest manifest = TraceRunManifest.load(path);
        String prefix = expected.path().substring(
                0, expected.path().length() - "run_manifest.json".length());
        RunOwnership ownership = EXPECTED_RUN_OWNERSHIP.get(prefix);
        assertEquals(expected.owner(), ownership.owner(), expected.path());
        assertEquals(ownership.runId(), manifest.runId(), expected.path());
        assertEquals(expected.segmentCount(), manifest.segments().size());
        assertEquals(expected.transitionCount(), manifest.transitions().size());
    }

    private static RunOwnership expectedRunOwnership(String directory) {
        return EXPECTED_RUN_OWNERSHIP.entrySet().stream()
                .filter(entry -> directory.startsWith(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private static void assertEdge(HardwareCompletionEdge actual,
            EdgeExpectation expected, String fixture) {
        assertEquals(expected.rawFrame(), actual.rawFrame(), fixture);
        assertEquals(expected.ordinal(), actual.ordinal(), fixture);
        assertEquals(expected.boundary(), actual.boundary(), fixture);
        assertEquals(expected.kind(), actual.kind(), fixture);
        assertEquals(expected.fingerprint(), actual.submissionFingerprint(), fixture);
    }

    private static void assertFile(Path directory, FileExpectation expected)
            throws IOException, NoSuchAlgorithmException {
        assertFile(directory.resolve(expected.name()), expected.hash(), expected.bytes());
    }

    private static void assertFile(Path path, String expectedHash, long expectedBytes)
            throws IOException, NoSuchAlgorithmException {
        byte[] content = Files.readAllBytes(path);
        assertEquals(expectedBytes, content.length, path.toString());
        assertEquals(expectedHash,
                HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(content)),
                path.toString());
    }

    private static Path resolveProjectRoot() {
        String basedir = System.getProperty("project.basedir");
        return basedir == null || basedir.isEmpty()
                ? Paths.get(System.getProperty("user.dir", "."))
                : Paths.get(basedir);
    }

    private record ExpectedFixture(
            String directory,
            String owner,
            String sourceSegment,
            int traceSchema,
            int hardwareSchema,
            String recorderVersion,
            int frameCount,
            FileExpectation metadata,
            FileExpectation physics,
            FileExpectation aux,
            FileExpectation timing,
            int eventCount,
            int postObjectsEventCount,
            int vintServiceEventCount,
            EdgeExpectation firstEdge,
            EdgeExpectation lastEdge,
            int preMainLoopEventCount) {

        private static ExpectedFixture parse(String[] fields) {
            if (fields.length != 17 && fields.length != 18) {
                throw new IllegalArgumentException(
                        "Expected 17 or 18 fields, got " + fields.length);
            }
            return new ExpectedFixture(
                    fields[1], fields[2], fields[3],
                    Integer.parseInt(fields[4]), Integer.parseInt(fields[5]),
                    fields[6], Integer.parseInt(fields[7]),
                    FileExpectation.parse(fields[8]),
                    FileExpectation.parse(fields[9]),
                    FileExpectation.parse(fields[10]),
                    FileExpectation.parse(fields[11]),
                    Integer.parseInt(fields[12]), Integer.parseInt(fields[13]),
                    Integer.parseInt(fields[14]),
                    EdgeExpectation.parse(fields[15]),
                    EdgeExpectation.parse(fields[16]),
                    fields.length == 18 ? Integer.parseInt(fields[17]) : 0);
        }
    }

    private record FileExpectation(String name, long bytes, String hash) {
        private static FileExpectation parse(String field) {
            String[] parts = field.split(":", 3);
            assertFieldCount(parts, 3);
            return new FileExpectation(
                    parts[0], Long.parseLong(parts[1]), parts[2]);
        }
    }

    private record Ownership(String owner, String sourceSegment) {
    }

    private record RunOwnership(String owner, String runId) {
    }

    private record EdgeExpectation(
            int rawFrame,
            long ordinal,
            HardwareServiceBoundary boundary,
            HardwareWorkKind kind,
            String fingerprint) {

        private static EdgeExpectation parse(String field) {
            String[] parts = field.split(":", 5);
            assertFieldCount(parts, 5);
            return new EdgeExpectation(
                    Integer.parseInt(parts[0]), Long.parseLong(parts[1]),
                    HardwareServiceBoundary.fromWireName(parts[2]),
                    HardwareWorkKind.fromWireName(parts[3]), parts[4]);
        }
    }

    private record RunManifestExpectation(
            String path,
            String owner,
            String legacyRecorderVersion,
            long bytes,
            String hash,
            int segmentCount,
            int transitionCount) {

        private static RunManifestExpectation parse(String[] fields) {
            assertFieldCount(fields, 8);
            return new RunManifestExpectation(
                    fields[1], fields[2], fields[3], Long.parseLong(fields[4]),
                    fields[5], Integer.parseInt(fields[6]),
                    Integer.parseInt(fields[7]));
        }
    }

    private static void assertFieldCount(String[] fields, int expected) {
        if (fields.length != expected) {
            throw new IllegalArgumentException(
                    "Expected " + expected + " fields, got " + fields.length);
        }
    }
}
