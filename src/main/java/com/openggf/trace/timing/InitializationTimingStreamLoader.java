package com.openggf.trace.timing;

import static com.openggf.trace.timing.StrictTimingFields.*;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.catalog.TraceCatalog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Strict V5 companion stream for ordered initialization phase timing only. */
public final class InitializationTimingStreamLoader {
    private static final String FILE_NAME = "initialization_timing.jsonl";
    private static final String SPECIAL_STAGE_FILE_NAME = "special_stage_initialization_timing.jsonl";
    private static final Set<String> FIELDS = Set.of("event", "raw_frame", "sequence", "load_ordinal",
            "phase_ordinal", "phase", "submission_fingerprint", "operation");
    private static final ObjectMapper MAPPER = new ObjectMapper(new JsonFactory()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION));

    private InitializationTimingStreamLoader() { }

    public static InitializationTimingSchedule load(Path traceDirectory, TraceMetadata metadata) throws IOException {
        Path path = TraceFiles.resolve(traceDirectory, FILE_NAME);
        if (path == null) return InitializationTimingSchedule.empty();
        if (!Integer.valueOf(5).equals(metadata.traceSchema())) {
            throw rejected(path, "trace_schema must be integer 5");
        }
        if (metadata.traceFrameCount() < 0) throw rejected(path, "trace_frame_count must not be negative");
        return loadBounded(path, metadata.traceFrameCount(), false);
    }

    /**
     * A level recording can end inside the following load. A dedicated local
     * companion already uses the leaf's frame and load namespaces. Otherwise
     * take the same observations from its validated containing movie. Never
     * apply this at a continuous handoff, which retains the run's own ordinals.
     */
    public static InitializationTimingSchedule loadStandaloneLevel(
            Path directory, TraceMetadata metadata, Path movie, int movieFrames) throws IOException {
        var local = load(directory, metadata);
        Path parent = directory.toAbsolutePath().normalize().getParent();
        if (local.hasRecordedInput() || parent == null || metadata.segmentIndex() == null
                || !Files.isRegularFile(parent.resolve("run_manifest.json"))
                || TraceFiles.resolve(parent, FILE_NAME) == null) {
            return local;
        }
        Path path = parent.resolve("run_manifest.json");
        var run = TraceRunManifest.load(path);
        run.validate(parent);
        int index = metadata.segmentIndex();
        if (index < 0 || index >= run.segments().size()) {
            throw rejected(path, "standalone segment index is outside the run");
        }
        var segment = run.segments().get(index);
        if (!"level".equals(segment.kind())) return local;
        // The clock bootstrap and the timing window must refer to the same
        // movie, including when a shared recording shadows a run-local copy.
        Path declared = TraceCatalog.resolveRunBk2(parent, run);
        if (!run.matchesLevelMember(index, directory, metadata)
                || !run.sourceBk2().equals(movie.getFileName().toString())
                || declared == null || !Files.isSameFile(movie, declared)) {
            throw rejected(path, "standalone recording does not match its manifest and movie");
        }
        int first = segment.bk2FrameOffset();
        int end = Math.addExact(first, segment.traceFrameCount());
        if (end > movieFrames) throw rejected(path, "standalone recording extends past its movie");
        var schedule = loadRun(parent, run, movieFrames);
        return schedule.standaloneWindow(first, end);
    }

    /** Run-root namespace: absolute zero-based BK2 rows, including segment gaps. */
    public static InitializationTimingSchedule loadRun(Path runDirectory, TraceRunManifest manifest,
                                                       int movieFrameCount) throws IOException {
        java.util.Objects.requireNonNull(manifest, "validated V5 manifest");
        Path path = TraceFiles.resolve(runDirectory, FILE_NAME);
        if (path == null) return InitializationTimingSchedule.empty();
        if (movieFrameCount < 0) throw rejected(path, "movie frame count must not be negative");
        // TraceRunManifest's strict reader owns the V5 manifest contract. No
        // metadata row offset or interstitial provenance remaps this stream.
        return loadBounded(path, movieFrameCount, false);
    }

    /** Separate SpecialStage ordinal namespace, mapped by the same run coordinator. */
    public static InitializationTimingSchedule loadSpecialStageRun(Path runDirectory,
            TraceRunManifest manifest, int movieFrameCount) throws IOException {
        java.util.Objects.requireNonNull(manifest, "validated V5 manifest");
        Path path = TraceFiles.resolve(runDirectory, SPECIAL_STAGE_FILE_NAME);
        if (path == null) return InitializationTimingSchedule.empty();
        return loadBounded(path, movieFrameCount, true);
    }

    private static InitializationTimingSchedule loadBounded(Path path, int frameCount,
            boolean specialStage) throws IOException {
        if (frameCount < 0) throw rejected(path, "represented frame count must not be negative");
        String fileName = specialStage ? SPECIAL_STAGE_FILE_NAME : FILE_NAME;
        String content = decodeUtf8(path, fileName);
        if (!content.isEmpty() && (!content.endsWith("\n") || content.indexOf('\r') >= 0)) {
            throw rejected(path, fileName + " must use LF-terminated UTF-8 lines");
        }
        List<InitializationTimingEvent> events = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        for (int index = 0; index < lines.length - 1; index++) {
            String line = lines[index];
            if (line.isEmpty() || !line.equals(line.trim())) {
                throw rejected(path, "line " + (index + 1) + " must be one compact JSON event");
            }
            InitializationTimingEvent event = parse(path, index + 1, line);
            if (event.phase().isSpecialStage() != specialStage) {
                throw rejected(path, "phase belongs to a different initialization timing stream");
            }
            if (event.rawFrame() >= frameCount) {
                throw rejected(path, "raw_frame is outside represented frame count");
            }
            events.add(event);
        }
        try {
            var schedule = new InitializationTimingSchedule(events);
            if (specialStage) validateSpecialStageSchedule(events);
            return schedule;
        } catch (IllegalArgumentException invalid) {
            throw rejected(path, invalid.getMessage());
        }
    }

    private static void validateSpecialStageSchedule(List<InitializationTimingEvent> events) {
        int cursor = 0;
        for (long visit = 1; cursor < events.size(); visit++) {
            var setup = events.get(cursor++);
            requireSpecialStagePhase(setup, visit, 1, InitializationTimingEvent.Phase.SPECIAL_STAGE_SETUP);
            while (setup.operation() == InitializationTimingEvent.Operation.HOLD) {
                var next = specialStageSuccessor(events, cursor++);
                requireSpecialStagePhase(next, visit, 1, InitializationTimingEvent.Phase.SPECIAL_STAGE_SETUP);
                if ((long) next.rawFrame() != (long) setup.rawFrame() + 1) {
                    throw new IllegalArgumentException("SpecialStage setup must retain each physical row");
                }
                setup = next;
            }
            if (setup.operation() != InitializationTimingEvent.Operation.RESUME) {
                throw new IllegalArgumentException("masked SpecialStage setup cannot service an interrupt");
            }
            var tail = specialStageSuccessor(events, cursor++);
            requireSpecialStagePhase(tail, visit, 2, InitializationTimingEvent.Phase.SPECIAL_STAGE_ENTRY_TAIL);
            if ((long) tail.rawFrame() != (long) setup.rawFrame() + 1) {
                throw new IllegalArgumentException("SpecialStage entry tail must follow setup on the next physical row");
            }
            if (tail.operation() == InitializationTimingEvent.Operation.VINT_0) {
                int serviceRow = tail.rawFrame();
                tail = specialStageSuccessor(events, cursor++);
                requireSpecialStagePhase(tail, visit, 2, InitializationTimingEvent.Phase.SPECIAL_STAGE_ENTRY_TAIL);
                if (tail.rawFrame() != serviceRow) {
                    throw new IllegalArgumentException("SpecialStage entry tail must complete on its first wait row");
                }
            }
            if (tail.operation() != InitializationTimingEvent.Operation.RESUME) {
                throw new IllegalArgumentException("SpecialStage entry tail may service at most one routine-zero interrupt");
            }
        }
    }

    private static InitializationTimingEvent specialStageSuccessor(
            List<InitializationTimingEvent> events, int cursor) {
        if (cursor >= events.size()) throw new IllegalArgumentException("incomplete SpecialStage initialization");
        return events.get(cursor);
    }

    private static void requireSpecialStagePhase(InitializationTimingEvent event, long visit,
            int phaseOrdinal, InitializationTimingEvent.Phase phase) {
        if (event.loadOrdinal() != visit || event.phaseOrdinal() != phaseOrdinal || event.phase() != phase) {
            throw new IllegalArgumentException("SpecialStage startup ordinal or phase is out of order");
        }
    }

    private static InitializationTimingEvent parse(Path path, int lineNumber, String line) throws IOException {
        JsonNode node;
        try (JsonParser parser = MAPPER.getFactory().createParser(line)) {
            node = MAPPER.readTree(parser);
            if (parser.nextToken() != null) throw rejected(path, "line " + lineNumber + " has trailing JSON values");
        } catch (JsonProcessingException invalid) {
            throw rejected(path, "line " + lineNumber + " malformed JSON or duplicate field");
        }
        if (node == null || !node.isObject()) throw rejected(path, "line " + lineNumber + " must be a JSON object");
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        if (!FIELDS.equals(fields)) throw rejected(path, "line " + lineNumber + " has unknown or missing field");
        requireText(path, lineNumber, node, "event", "load_phase_timing");
        JsonNode load = node.get("load_ordinal");
        if (!load.isIntegralNumber() || !load.canConvertToLong() || load.longValue() <= 0) {
            throw rejected(path, "line " + lineNumber + " has invalid load_ordinal");
        }
        try {
            return new InitializationTimingEvent(
                    requireInt(path, lineNumber, node, "raw_frame"),
                    requireInt(path, lineNumber, node, "sequence"), load.longValue(),
                    requireInt(path, lineNumber, node, "phase_ordinal"),
                    InitializationTimingEvent.Phase.fromWireName(requireText(path, lineNumber, node, "phase", null)),
                    requireText(path, lineNumber, node, "submission_fingerprint", null),
                    InitializationTimingEvent.Operation.fromWireName(requireText(path, lineNumber, node, "operation", null)));
        } catch (IllegalArgumentException invalid) {
            throw rejected(path, "line " + lineNumber + " " + invalid.getMessage());
        }
    }
}
