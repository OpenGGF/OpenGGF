package com.openggf.trace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.SourceScanExecutor;
import com.openggf.trace.catalog.TraceCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import java.util.Arrays;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Guard: every committed trace fixture agrees with its source BK2 movie about
 * <em>which movie frame each recorded row belongs to</em>.
 *
 * <p>Five harness defects found in short order were all the same shape — two
 * parts of the system disagreeing by one about the frame a thing belonged to —
 * and every one of them surfaced only as a mysterious red trace weeks later.
 * The cheapest place to catch that class of bug is where it is objectively
 * checkable without a ROM, an engine, or a replay: the fixture itself carries a
 * recorded per-frame controller byte, and the movie it was recorded from
 * carries the same presses. If a producer publishes {@code bk2_frame_offset}
 * that disagrees with the offset it actually sampled input at, the two streams
 * stop lining up and this guard fails immediately at record time rather than
 * months later inside a physics comparison.
 *
 * <p>This is precisely how the {@code S2RunCaptureRunner} {@code frameNow + 1}
 * observer skew was proven: the run's {@code ss_2} and {@code ss_5} segments
 * reproduce their movie exactly (6361/6361 and 6690/6690 rows) at the published
 * offset and lose several hundred rows at either neighbouring offset.
 *
 * <h2>What is compared</h2>
 * Each observation must equal the byte the recorder emits for that profile.
 * S1InputMask folds A/B/C into jump. S2SpecialStageCsvWriter also keeps Start.
 * ScdSpecialRunCapture keeps all three face buttons in B/C/A order and Start.
 * These are distinct encodings of a single movie row.
 *
 * <p>Consequently the guard demands an exact 100% at the published offset, and
 * separately demands that the published offset strictly beat both neighbours
 * wherever the movie window is not constant. A window with no input changes
 * across the available rows of the three candidate offsets cannot discriminate.
 * A neighbour that falls partially outside the movie has fewer available rows,
 * but its missing row is not evidence of an input change. The complete
 * published window is still required to match.
 *
 * <p>Check local movies, shared recordings and every run member. S1 credits
 * use the ROM's demo program. CD title rows contain interrupt observations
 * only and have a separate window check below.
 *
 * <p>Comparison-only (hard rule 4): this reads fixture bytes and movie bytes and
 * compares them to each other. No engine is constructed and no engine state is
 * hydrated from either.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestTraceFixtureMovieAlignmentGuard {
    private final Map<Path, int[]> inputCache = new HashMap<>();

    @AfterAll
    void releaseInputs() {
        inputCache.clear();
        movieCache.clear();
    }

    private static final Path PROJECT_ROOT = resolveProjectRoot();
    private static final Path FIXTURE_ROOT =
            PROJECT_ROOT.resolve("src/test/resources/traces");

    /**
     * The 442 installed fixtures include eight ROM demos and seven CD title
     * services. Keep a floor in case a complete directory disappears.
     */
    private static final int MINIMUM_COVERED_SEGMENTS = 427;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    // Immutable, preconfigured reader shared by aux tasks; they never configure MAPPER.
    private static final ObjectReader AUX_READER = MAPPER.reader();

    private final Map<Path, MovieInputs> movieCache = new HashMap<>();

    // ---------------------------------------------------------------- (a)

    @Test
    void everyFixtureRowReproducesItsMovieRowAtThePublishedOffset() throws IOException {
        List<Segment> segments = discoverSegments();
        List<String> failures = new ArrayList<>();
        int covered = 0;

        for (Segment segment : segments) {
            MovieInputs movie = movie(segment.bk2());
            int[] rowInputs = readInputColumn(segment.dir());
            if (rowInputs.length == 0 || rowInputs.length != segment.count()) {
                failures.add(segment.label() + ": physics payload has " + rowInputs.length
                        + " rows, metadata declares " + segment.count());
                continue;
            }
            covered++;

            PadEncoding encoding = segment.encoding();
            int atOffset = matches(encoding, rowInputs, movie, segment.offset());
            if (atOffset != rowInputs.length) {
                failures.add(segment.label() + ": input column matches the movie on only "
                        + atOffset + "/" + rowInputs.length
                        + " rows at the published bk2_frame_offset=" + segment.offset()
                        + " (first mismatch at trace frame "
                        + firstMismatch(encoding, rowInputs, movie, segment.offset())
                        + "); minus one=" + matches(encoding, rowInputs, movie, segment.offset() - 1)
                        + ", plus one=" + matches(encoding, rowInputs, movie, segment.offset() + 1));
                continue;
            }

            int before = matches(encoding, rowInputs, movie, segment.offset() - 1);
            int after = matches(encoding, rowInputs, movie, segment.offset() + 1);
            if ((before == atOffset || after == atOffset)
                    && !constantMovieWindow(encoding, movie, segment.offset(), rowInputs.length)) {
                failures.add(segment.label() + ": a neighbouring offset explains the input"
                        + " column at least as well as the published one"
                        + " (minus one=" + before + ", offset=" + atOffset
                        + ", plus one=" + after + " of " + rowInputs.length + " rows)");
            }
        }

        if (!failures.isEmpty()) {
            fail("Trace fixture(s) disagree with their source BK2 about which movie frame"
                    + " each row belongs to. This is a harness offset bug, not a fixture to"
                    + " relax:\n  " + String.join("\n  ", failures));
        }
        assertTrue(covered >= MINIMUM_COVERED_SEGMENTS,
                "Alignment guard covered only " + covered + " segments, below the "
                        + MINIMUM_COVERED_SEGMENTS + " expected movie-backed fixtures.");
    }

    @Test
    void constantInputWindowUsesOnlyAvailableMovieRows() {
        var neutral = new Bk2FrameInput(0, 0, 0, false, "");
        var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");
        var constantMovie = new MovieInputs(List.of(neutral, neutral, neutral));
        assertTrue(constantMovieWindow(PadEncoding.FOLDED, constantMovie, 0, 2));
        assertTrue(constantMovieWindow(PadEncoding.FOLDED, constantMovie, 1, 2));
        assertFalse(constantMovieWindow(PadEncoding.FOLDED, new MovieInputs(List.of(neutral, neutral, right)), 0, 2));
        assertFalse(constantMovieWindow(PadEncoding.FOLDED, new MovieInputs(List.of(right, neutral, neutral)), 1, 2));
    }

    @Test
    void inputEncodingRetainsOnlyTheButtonsRecordedByEachProfile() {
        var a = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_DOWN, 1, true, "");
        var b = new Bk2FrameInput(0, 0, 2, false, "");
        var c = new Bk2FrameInput(0, 0, 4, false, "");
        assertEquals(0x12, PadEncoding.forProfile("scd_stage").encode(a));
        assertEquals(0x92, PadEncoding.forProfile("s2_special_stage").encode(a));
        assertEquals(0xC2, PadEncoding.forProfile("scd_special_stage").encode(a));
        assertEquals(0x10, PadEncoding.forProfile("scd_special_results").encode(b));
        assertEquals(0x20, PadEncoding.forProfile("scd_special_results").encode(c));
        var movie = new MovieInputs(List.of(a, b, c));
        assertEquals(3, matches(PadEncoding.CD_SPECIAL, new int[] {0xC2, 0x10, 0x20}, movie, 0));
        assertEquals(1, matches(PadEncoding.FOLDED_WITH_START, new int[] {0x92}, movie, 0));
        assertEquals(1, matches(PadEncoding.FOLDED, new int[] {0x12}, movie, 0));
        assertEquals(0, matches(PadEncoding.CD_SPECIAL, new int[] {0x20}, movie, 1));
        assertEquals(1, firstMismatch(PadEncoding.CD_SPECIAL, new int[] {0xC2, 0x110}, movie, 0));
    }

    // ---------------------------------------------------------------- (b)

    /**
     * Every {@code run_objects_end} pass states both a segment-local input
     * sample frame and the absolute BK2 row it sampled. Those are two names for
     * one row, so they must resolve through the segment's published offset.
     * {@link SpecialStageRunObjectsPassBinder#validateInputAgainstMovie} makes
     * the same check at replay time; doing it here needs no ROM and no engine,
     * so a bad recording is rejected before it is ever replayed.
     */
    @Test
    void specialStagePassInputSamplesResolveToOneMovieRow() throws Exception {
        AuxScanResult result = scanPassSamples(discoverSegments(), 2, TestTraceFixtureMovieAlignmentGuard::openText);
        List<String> failures = result.failures();
        int passes = result.passes();

        if (!failures.isEmpty()) {
            fail("run_objects_end pass(es) disagree with their segment's bk2_frame_offset"
                    + " about which movie row the pass sampled input from:\n  "
                    + String.join("\n  ", failures));
        }
        assertTrue(passes > 0,
                "No run_objects_end passes found in the fixture tree — the pass"
                        + " self-consistency guard has stopped guarding.");
    }

    private record AuxScanResult(int passes, List<String> failures) {
        private AuxScanResult {
            failures = List.copyOf(failures);
        }
    }

    @FunctionalInterface
    private interface AuxReaderOpener {
        BufferedReader open(Path path) throws IOException;
    }

    private static AuxScanResult scanPassSamples(List<Segment> segments, int workers,
            AuxReaderOpener opener) throws Exception {
        List<Callable<AuxScanResult>> tasks = new ArrayList<>(segments.size());
        for (Segment segment : segments) {
            tasks.add(() -> scanPassSamples(segment, opener));
        }
        List<String> failures = new ArrayList<>();
        int passes = 0;
        // The helper returns in discovery order, regardless of task completion order.
        for (AuxScanResult result : SourceScanExecutor.invokeOrdered(tasks, workers)) {
            passes += result.passes();
            failures.addAll(result.failures());
        }
        return new AuxScanResult(passes, failures);
    }

    private static AuxScanResult scanPassSamples(Segment segment, AuxReaderOpener opener) throws IOException {
        Path aux = segment.dir().resolve("aux_state.jsonl.gz");
        if (!Files.isRegularFile(aux)) {
            aux = segment.dir().resolve("aux_state.jsonl");
            if (!Files.isRegularFile(aux)) {
                return new AuxScanResult(0, List.of());
            }
        }
        List<String> failures = new ArrayList<>();
        int passes = 0;
        try (BufferedReader reader = opener.open(aux)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.contains("\"run_objects_end\"")) {
                    continue;
                }
                JsonNode node = AUX_READER.readTree(line);
                if (!"run_objects_end".equals(node.path("type").asText())) {
                    continue;
                }
                passes++;
                int sequence = node.path("pass_sequence").asInt(-1);
                checkSample(failures, segment, sequence, node,
                        "input_sample_frame", "input_sample_bk2_frame");
                checkSample(failures, segment, sequence, node,
                        "previous_input_sample_frame", "previous_input_sample_bk2_frame");
            }
        }
        return new AuxScanResult(passes, failures);
    }

    @Test
    void auxSegmentScansPreserveEveryRowFallbackAndOrderedDiagnostics(@TempDir Path root) throws Exception {
        List<Segment> segments = ownedAuxSegments(root);
        AuxScanResult expected = new AuxScanResult(5, List.of(
                "first pass 2: input_sample_bk2_frame=14 but bk2_frame_offset(10) + input_sample_frame(3) = 13",
                "first pass 2: missing previous_input_sample_frame/previous_input_sample_bk2_frame",
                "first pass -1: missing input_sample_frame/input_sample_bk2_frame",
                "second pass 7: input_sample_bk2_frame=21 but bk2_frame_offset(20) + input_sample_frame(0) = 20"));
        assertEquals(expected, historicalPassSampleScan(segments));
        assertEquals(expected, scanPassSamples(segments, 1, TestTraceFixtureMovieAlignmentGuard::openText));
        assertEquals(expected, scanPassSamples(segments, 2, TestTraceFixtureMovieAlignmentGuard::openText));
    }

    @Test
    void auxSegmentScansReallyOverlapAndCloseBeforeReturning(@TempDir Path root) throws Exception {
        List<Segment> segments = ownedAuxSegments(root);
        CountDownLatch firstReading = new CountDownLatch(1);
        CountDownLatch secondClosed = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        AtomicInteger opened = new AtomicInteger();
        AtomicInteger closed = new AtomicInteger();
        AuxReaderOpener opener = path -> {
            boolean first = path.getParent().equals(segments.getFirst().dir());
            if (!first) {
                await(firstReading, "first stream must start before another stream opens");
            }
            BufferedReader reader = openText(path);
            opened.incrementAndGet();
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            return new BufferedReader(reader) {
                private boolean firstRead = true;

                @Override
                public String readLine() throws IOException {
                    if (first && firstRead) {
                        firstRead = false;
                        firstReading.countDown();
                        // Forces completion order to differ from segment discovery order.
                        await(secondClosed, "second stream must finish while the first remains open");
                    }
                    return super.readLine();
                }

                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        active.decrementAndGet();
                        closed.incrementAndGet();
                        if (path.getParent().equals(segments.get(1).dir())) {
                            secondClosed.countDown();
                        }
                    }
                }
            };
        };
        assertEquals(historicalPassSampleScan(segments), scanPassSamples(segments, 2, opener));
        assertEquals(2, peak.get(), "at most two owned streams, with real overlap");
        assertEquals(3, opened.get(), "each present segment once; gzip takes precedence over raw");
        assertEquals(opened.get(), closed.get());
        assertEquals(0, active.get(), "no reader may outlive the invocation");
    }

    @Test
    void auxSegmentParseFailuresStillCloseTheirOwnedReader(@TempDir Path root) throws Exception {
        Path dir = Files.createDirectory(root.resolve("invalid"));
        Files.writeString(dir.resolve("aux_state.jsonl"), "{\"type\":\"run_objects_end\",\n");
        AtomicBoolean closed = new AtomicBoolean();
        AuxReaderOpener opener = path -> new BufferedReader(openText(path)) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    closed.set(true);
                }
            }
        };
        assertThrows(IOException.class, () -> scanPassSamples(
                List.of(new Segment(dir, root.resolve("unused.bk2"), 0, "invalid")), 2, opener));
        assertTrue(closed.get());
    }

    private static void await(CountDownLatch latch, String failure) throws IOException {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS), failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while coordinating owned fixture readers", interrupted);
        }
    }

    private static List<Segment> ownedAuxSegments(Path root) throws IOException {
        Path first = Files.createDirectory(root.resolve("first"));
        Files.writeString(first.resolve("aux_state.jsonl"), """
                ignored non-JSON row without a pass marker
                {"type":"other","note":"run_objects_end"}
                {"type":"run_objects_end","pass_sequence":1,"input_sample_frame":2,"input_sample_bk2_frame":12,"previous_input_sample_frame":1,"previous_input_sample_bk2_frame":11}
                {"type":"run_objects_end","pass_sequence":2,"input_sample_frame":3,"input_sample_bk2_frame":14}
                {"type":"run_objects_end","previous_input_sample_frame":0,"previous_input_sample_bk2_frame":10}
                """);
        Path second = Files.createDirectory(root.resolve("second"));
        try (var output = new GZIPOutputStream(Files.newOutputStream(second.resolve("aux_state.jsonl.gz")))) {
            output.write(("{\"type\":\"run_objects_end\",\"pass_sequence\":7,\"input_sample_frame\":0,"
                    + "\"input_sample_bk2_frame\":21,\"previous_input_sample_frame\":-1,"
                    + "\"previous_input_sample_bk2_frame\":19}\n").getBytes(StandardCharsets.UTF_8));
        }
        // A present raw payload must never override or supplement its gzip sibling.
        Files.writeString(second.resolve("aux_state.jsonl"), "{\"type\":\"run_objects_end\"}\n");
        Path negative = Files.createDirectory(root.resolve("negative"));
        Files.writeString(negative.resolve("aux_state.jsonl"), """
                {"type":"run_objects_end","pass_sequence":9,"input_sample_frame":1,"input_sample_bk2_frame":-3,"previous_input_sample_frame":0,"previous_input_sample_bk2_frame":-4}
                """);
        Path absent = Files.createDirectory(root.resolve("absent"));
        Path unusedMovie = root.resolve("not-read.bk2");
        return List.of(new Segment(first, unusedMovie, 10, "first"),
                new Segment(second, unusedMovie, 20, "second"),
                new Segment(negative, unusedMovie, -4, "negative"),
                new Segment(absent, unusedMovie, 0, "absent"));
    }

    /** Independent pre-concurrency loop; pins filtering, field coercion and row order. */
    private static AuxScanResult historicalPassSampleScan(List<Segment> segments) throws IOException {
        List<String> failures = new ArrayList<>();
        int passes = 0;

        for (Segment segment : segments) {
            Path aux = segment.dir().resolve("aux_state.jsonl.gz");
            if (!Files.isRegularFile(aux)) {
                aux = segment.dir().resolve("aux_state.jsonl");
                if (!Files.isRegularFile(aux)) {
                    continue;
                }
            }
            try (BufferedReader reader = openText(aux)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.contains("\"run_objects_end\"")) {
                        continue;
                    }
                    JsonNode node = MAPPER.readTree(line);
                    if (!"run_objects_end".equals(node.path("type").asText())) {
                        continue;
                    }
                    passes++;
                    int sequence = node.path("pass_sequence").asInt(-1);
                    checkSample(failures, segment, sequence, node,
                            "input_sample_frame", "input_sample_bk2_frame");
                    checkSample(failures, segment, sequence, node,
                            "previous_input_sample_frame", "previous_input_sample_bk2_frame");
                }
            }
        }

        return new AuxScanResult(passes, failures);
    }

    private static void checkSample(List<String> failures, Segment segment, int sequence,
            JsonNode node, String localField, String bk2Field) {
        JsonNode local = node.get(localField);
        JsonNode bk2 = node.get(bk2Field);
        if (local == null || bk2 == null) {
            failures.add(segment.label() + " pass " + sequence + ": missing "
                    + localField + "/" + bk2Field);
            return;
        }
        int expected = segment.offset() + local.asInt();
        if (bk2.asInt() != expected) {
            failures.add(segment.label() + " pass " + sequence + ": " + bk2Field + "="
                    + bk2.asInt() + " but bk2_frame_offset(" + segment.offset() + ") + "
                    + localField + "(" + local.asInt() + ") = " + expected);
        }
    }

    // ---------------------------------------------------------------- (c)

    /**
     * Run manifests state each segment's window in movie space. Windows must be
     * ordered and non-overlapping: two segments claiming the same movie row is
     * the manifest-level form of the same "which frame does this belong to"
     * confusion, and it is what a mis-stamped gap row would look like once it
     * reached publication.
     */
    @Test
    void runManifestSegmentWindowsTileTheMovieWithoutOverlap() throws IOException {
        List<String> failures = new ArrayList<>();
        int runs = 0;

        for (Path manifest : listManifests()) {
            runs++;
            JsonNode root = MAPPER.readTree(manifest.toFile());
            int cursor = 0;
            String previous = "(start of movie)";
            for (JsonNode segment : root.path("segments")) {
                String dir = segment.path("dir").asText();
                int offset = segment.path("bk2_frame_offset").asInt(-1);
                int count = segment.path("trace_frame_count").asInt(-1);
                if (offset < 0 || count <= 0) {
                    failures.add(manifest + " [" + dir + "]: missing or invalid"
                            + " bk2_frame_offset/trace_frame_count");
                    continue;
                }
                if (offset < cursor) {
                    failures.add(manifest + " [" + dir + "]: window starts at movie frame "
                            + offset + ", inside the window already claimed by " + previous
                            + " (which ends at " + cursor + ")");
                }
                Path payload = manifest.resolveSibling(dir);
                if (isCdTitle(root, segment)) {
                    Path bk2 = runMovie(manifest);
                    checkTitlePhysicalWindow(payload, bk2, offset, count);
                } else {
                    int rows = readInputColumn(payload).length;
                    if (rows > 0 && rows != count) {
                        failures.add(manifest + " [" + dir + "]: manifest states"
                                + " trace_frame_count=" + count + " but the payload has "
                                + rows + " rows");
                    }
                }
                cursor = offset + count;
                previous = dir;
            }
        }

        if (!failures.isEmpty()) {
            fail("Run manifest segment windows are inconsistent:\n  "
                    + String.join("\n  ", failures));
        }
        assertTrue(runs > 0, "No run manifests found under " + FIXTURE_ROOT);
    }

    // ---------------------------------------------------------------- helpers

    private record Segment(Path dir, Path bk2, int offset, String label, int count, PadEncoding encoding) {
        Segment(Path dir, Path bk2, int offset, String label) {
            this(dir, bk2, offset, label, 0, PadEncoding.FOLDED);
        }
    }

    private static Path runMovie(Path manifest) throws IOException {
        Path movie = TraceCatalog.resolveRunBk2(manifest.getParent(), TraceRunManifest.load(manifest));
        if (movie == null) throw new IOException("Missing source recording for " + manifest);
        return movie;
    }

    private static Path standaloneMovie(Path dir, String source) throws IOException {
        if (!source.isBlank()) {
            if (Path.of(source).getNameCount() != 1 || Path.of(source).isAbsolute()) {
                throw new IOException("Expected a movie name in " + dir);
            }
            Path shared = dir.getParent().resolve("_movies").resolve(source);
            if (Files.isRegularFile(shared)) return shared;
            if (Files.isRegularFile(dir.resolve(source))) return dir.resolve(source);
            throw new IOException("Missing declared recording " + source + " in " + dir);
        }
        try (var files = Files.list(dir)) {
            List<Path> movies = files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".bk2")).toList();
            if (movies.size() != 1) throw new IOException("Expected one recording in " + dir);
            return movies.getFirst();
        }
    }

    @Test
    void missingSharedMovieCannotFallBackToAnUnrelatedLocalFile(@TempDir Path game) throws IOException {
        Path dir = Files.createDirectory(game.resolve("slice"));
        Path local = Files.createFile(dir.resolve("local.bk2"));
        assertEquals(local, standaloneMovie(dir, ""));
        assertThrows(IOException.class, () -> standaloneMovie(dir, "run.bk2"));
        Path shared = Files.createDirectory(game.resolve("_movies")).resolve("run.bk2");
        Files.createFile(shared);
        assertEquals(shared, standaloneMovie(dir, "run.bk2"));
    }

    private List<Segment> discoverSegments() throws IOException {
        List<Segment> segments = new ArrayList<>();
        Map<Path, Path> members = new HashMap<>();
        for (Path manifest : listManifests()) {
            JsonNode run = MAPPER.readTree(manifest.toFile());
            Path bk2 = runMovie(manifest);
            for (JsonNode member : run.path("segments")) {
                Path dir = manifest.resolveSibling(member.path("dir").asText());
                assertTrue(members.putIfAbsent(dir, bk2) == null, () -> "Duplicate member " + dir);
                JsonNode meta = MAPPER.readTree(dir.resolve("metadata.json").toFile());
                assertEquals(run.path("source_bk2"), meta.path("source_bk2"), dir.toString());
                assertEquals(member.path("bk2_frame_offset"), meta.path("bk2_frame_offset"), dir.toString());
                assertEquals(member.path("trace_frame_count"), meta.path("trace_frame_count"), dir.toString());
                assertEquals(isCdTitle(run, member), "scd_title".equals(meta.path("trace_profile").asText()),
                        dir.toString());
            }
        }

        try (var tree = Files.walk(FIXTURE_ROOT)) {
            for (Path file : tree.filter(p -> "metadata.json".equals(p.getFileName().toString()))
                    .sorted().toList()) {
                JsonNode meta = MAPPER.readTree(file.toFile());
                Path dir = file.getParent();
                Path bk2 = members.get(dir);
                if (bk2 == null) {
                    assertFalse(Files.exists(dir.getParent().resolve("run_manifest.json")),
                            () -> "Unlisted member " + dir);
                    if ("s1".equals(meta.path("game").asText())
                            && "credits_demo".equals(meta.path("trace_type").asText())
                            && "rom_ending_demo".equals(meta.path("input_source").asText())
                            && !meta.has("source_bk2")) continue;
                    bk2 = standaloneMovie(dir, meta.path("source_bk2").asText());
                } else if ("scd_title".equals(meta.path("trace_profile").asText())) {
                    continue;
                }
                int offset = meta.path("bk2_frame_offset").asInt(-1);
                assertTrue(offset >= 0, () -> "Missing movie offset for " + dir);
                segments.add(new Segment(dir, bk2, offset, relativize(dir), meta.path("trace_frame_count").asInt(-1),
                        PadEncoding.forProfile(meta.path("trace_profile").asText())));
            }
        }
        return segments;
    }

    private static boolean isCdTitle(JsonNode manifest, JsonNode segment) {
        return "scd".equals(manifest.path("game").asText())
                && "title_screen".equals(segment.path("kind").asText())
                && "scd_title".equals(segment.path("trace_profile").asText());
    }

    private void checkTitlePhysicalWindow(Path dir, Path bk2, int offset, int count) throws IOException {
        assertTrue((long) offset + count <= movie(bk2).size(),
                () -> "TITLEM member is outside its movie window: " + dir);
        JsonNode metadata = MAPPER.readTree(dir.resolve("metadata.json").toFile());
        assertEquals(offset, metadata.path("bk2_frame_offset").asInt(-1), "TITLEM metadata movie offset");
        assertEquals(count, metadata.path("trace_frame_count").asInt(-1), "TITLEM metadata row count");
        Path physics = TraceFiles.resolve(dir, "physics.csv");
        assertTrue(physics != null, () -> "Missing TITLEM observations: " + dir);
        try (BufferedReader reader = openText(physics)) {
            assertEquals("frame,vint_counter,vint_routine", reader.readLine(), "TITLEM observation fields");
            int row = 0;
            for (String line; (line = reader.readLine()) != null; row++) {
                assertTrue(line.startsWith(row + ","), "TITLEM physical row " + row);
            }
            assertEquals(count, row, "TITLEM physical row count");
        }
    }

    private List<Path> listManifests() throws IOException {
        try (var tree = Files.walk(FIXTURE_ROOT)) {
            return tree.filter(Files::isRegularFile)
                    .filter(p -> "run_manifest.json".equals(p.getFileName().toString()))
                    .sorted()
                    .toList();
        }
    }

    private MovieInputs movie(Path bk2) throws IOException {
        MovieInputs cached = movieCache.get(bk2);
        if (cached != null) {
            return cached;
        }
        Bk2Movie loaded = new Bk2MovieLoader().load(bk2);
        MovieInputs inputs = new MovieInputs(loaded.getFrames());
        movieCache.put(bk2, inputs);
        return inputs;
    }

    /**
     * A single recording can span several trace profiles. Keep one unsigned
     * input byte per profile encoding and frame so the cache can release the
     * full playback frames, including their raw log strings, after each load.
     */
    private static final class MovieInputs {
        private final byte[][] columns;

        MovieInputs(List<Bk2FrameInput> frames) {
            PadEncoding[] encodings = PadEncoding.values();
            columns = new byte[encodings.length][frames.size()];
            for (PadEncoding encoding : encodings) {
                byte[] column = columns[encoding.ordinal()];
                for (int i = 0; i < column.length; i++) {
                    column[i] = (byte) encoding.encode(frames.get(i));
                }
            }
        }

        int size() {
            return columns[0].length;
        }

        int encoded(PadEncoding encoding, int index) {
            return Byte.toUnsignedInt(columns[encoding.ordinal()][index]);
        }
    }

    /**
     * Reads the {@code input} column, which every physics payload carries as a
     * hex ROM controller byte in a named CSV header. Returns an empty array when
     * the directory holds no physics payload at all.
     */
    private int[] readInputColumn(Path dir) throws IOException {
        int[] cached = inputCache.get(dir);
        if (cached != null) return cached;
        int[] inputs = loadInputColumn(dir);
        inputCache.put(dir, inputs);
        return inputs;
    }

    static int[] loadInputColumn(Path dir) throws IOException {
        Path payload = dir.resolve("physics.csv.gz");
        if (!Files.isRegularFile(payload)) {
            payload = dir.resolve("physics.csv");
            if (!Files.isRegularFile(payload)) {
                return new int[0];
            }
        }
        try (BufferedReader reader = openText(payload)) {
            String header = reader.readLine();
            if (header == null) {
                return new int[0];
            }
            int column = List.of(header.split(",", -1)).indexOf("input");
            if (column < 0) {
                throw new IOException("physics payload has no 'input' column: " + payload);
            }
            int[] values = new int[1024];
            int size = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (size == values.length) values = Arrays.copyOf(values, size * 2);
                values[size++] = inputValue(line, column);
            }
            return Arrays.copyOf(values, size);
        }
    }

    static int inputValue(String line, int column) {
        int start = 0;
        for (int index = 0; index < column; index++) {
            int comma = line.indexOf(',', start);
            // The former split(..., -1)[column] rejected short rows, including
            // those with no input field. Preserve its exception category.
            if (comma < 0) throw new ArrayIndexOutOfBoundsException(column);
            start = comma + 1;
        }
        int end = line.indexOf(',', start);
        return Integer.parseInt(line.substring(start, end < 0 ? line.length() : end).trim(), 16);
    }

    private static BufferedReader openText(Path path) throws IOException {
        InputStream in = Files.newInputStream(path);
        if (path.getFileName().toString().endsWith(".gz")) {
            in = new GZIPInputStream(in, 1 << 16);
        }
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
    }

    private static int matches(PadEncoding encoding, int[] rowInputs, MovieInputs movie, int offset) {
        int matched = 0;
        for (int i = 0; i < rowInputs.length; i++) {
            int index = offset + i;
            if (index < 0 || index >= movie.size()) {
                continue;
            }
            if (rowInputs[i] == movie.encoded(encoding, index)) {
                matched++;
            }
        }
        return matched;
    }

    private static int firstMismatch(PadEncoding encoding, int[] rowInputs, MovieInputs movie, int offset) {
        for (int i = 0; i < rowInputs.length; i++) {
            int index = offset + i;
            if (index < 0 || index >= movie.size()
                    || rowInputs[i] != movie.encoded(encoding, index)) {
                return i;
            }
        }
        return -1;
    }

    /** The union of the published window and its immediate neighbours, clipped to the movie. */
    private static boolean constantMovieWindow(PadEncoding encoding, MovieInputs movie,
                                               int offset, int rows) {
        int first = Math.max(0, offset - 1);
        int end = Math.min(movie.size(), offset + rows + 1);
        int input = movie.encoded(encoding, first);
        for (int index = first + 1; index < end; index++) {
            if (movie.encoded(encoding, index) != input) {
                return false;
            }
        }
        return true;
    }

    private enum PadEncoding {
        FOLDED, FOLDED_WITH_START, CD_SPECIAL;

        static PadEncoding forProfile(String profile) {
            return switch (profile) {
                case "s2_special_stage" -> FOLDED_WITH_START;
                case "scd_special_stage", "scd_special_results" -> CD_SPECIAL;
                default -> FOLDED;
            };
        }

        int encode(Bk2FrameInput frame) {
            int mask = frame.p1InputMask();
            int directions = 0;
            if ((mask & AbstractPlayableSprite.INPUT_UP) != 0) {
                directions |= 0x01;
            }
            if ((mask & AbstractPlayableSprite.INPUT_DOWN) != 0) {
                directions |= 0x02;
            }
            if ((mask & AbstractPlayableSprite.INPUT_LEFT) != 0) {
                directions |= 0x04;
            }
            if ((mask & AbstractPlayableSprite.INPUT_RIGHT) != 0) {
                directions |= 0x08;
            }
            int buttons = frame.p1ActionMask(); // BK2 loader uses A=1, B=2, C=4.
            int start = frame.p1StartPressed() ? 0x80 : 0;
            int jump = buttons == 0 ? 0 : 0x10;
            return directions | switch (this) {
                case FOLDED -> jump;
                case FOLDED_WITH_START -> jump | start;
                case CD_SPECIAL -> ((buttons & 1) << 6) | ((buttons & 6) << 3) | start;
            };
        }
    }

    private static String relativize(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        Path root = PROJECT_ROOT.toAbsolutePath().normalize();
        return (absolute.startsWith(root) ? root.relativize(absolute) : absolute)
                .toString().replace('\\', '/');
    }

    private static Path resolveProjectRoot() {
        String basedir = System.getProperty("project.basedir");
        if (basedir != null && !basedir.isEmpty()) {
            return Paths.get(basedir);
        }
        return Paths.get(System.getProperty("user.dir", "."));
    }
}
