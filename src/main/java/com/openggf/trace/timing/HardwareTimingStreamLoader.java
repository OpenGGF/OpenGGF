package com.openggf.trace.timing;

import com.openggf.serialization.EngineMappers;

import static com.openggf.trace.timing.StrictTimingFields.*;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Strict loader for the versioned, dedicated hardware-timing input stream. */
public final class HardwareTimingStreamLoader {

    private static final String FILE_NAME = "hardware_timing.jsonl";
    private static final String MEASUREMENT_FILE_NAME =
            "load_time_measurements.jsonl";
    private static final String EVENT_NAME = "hardware_work_completed";
    private static final Set<String> EVENT_FIELDS = Set.of(
            "event", "raw_frame", "boundary", "kind", "ordinal", "submission_fingerprint");
    private static final String COUNT_EVENT = "stage_load_interrupt_count";
    private static final String MODULE_HOLD_EVENT = "s3k_level_loop_module_hold";
    private static final Set<String> MODULE_HOLD_FIELDS = Set.of("event", "raw_frame", "vint_return_pc");
    // Obj_DashDust, slot advance and return from the sprite scan
    // (sonic3k.asm:33994-33998,36024-36035), block lookup and palette search
    // (sonic3k.asm:102784-102796,112726-112748) all precede the ordinary
    // LevelLoop module step (sonic3k.asm:7926-7940).
    private static final Set<Integer> MODULE_HOLD_RETURNS =
            Set.of(0x18B3E, 0x1AB04, 0x1AB0C, 0x4EA5E, 0x5502C);
    private static final Set<String> COUNT_FIELDS = Set.of(
            "event", "raw_frame", "ordinal", "load_fingerprint", "routine_zero_count");
    private static final Pattern FINGERPRINT = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final ObjectMapper MAPPER = EngineMappers.json(new JsonFactory()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION));

    private HardwareTimingStreamLoader() {
    }

    public static HardwareTimingSchedule load(Path traceDirectory, TraceMetadata metadata)
            throws IOException {
        Path measurementPath = traceDirectory.resolve(MEASUREMENT_FILE_NAME);
        if (Files.exists(measurementPath)) {
            throw rejected(
                    measurementPath,
                    "load-time measurements are tooling-only and cannot be loaded as trace data");
        }
        Path timingPath = TraceFiles.resolve(traceDirectory, FILE_NAME);
        if (timingPath == null) {
            return HardwareTimingSchedule.empty();
        }
        if (timingPath.getFileName().toString().equals(FILE_NAME)
                && Files.size(timingPath) == 0) {
            return HardwareTimingSchedule.recordedEmpty();
        }
        boolean s3kOrdinaryLevel = "s3k".equals(metadata.game())
                && Integer.valueOf(5).equals(metadata.traceSchema())
                && "complete_run".equals(metadata.traceProfile()) && metadata.bonusStageType() == null;
        return loadVersion(timingPath, metadata.traceFrameCount(), false, s3kOrdinaryLevel).readiness();
    }

    public record StageLoadInterruptCount(int rawFrame, int ordinal, String loadFingerprint, int routineZeroCount) { }

    public record CdRunTiming(HardwareTimingSchedule readiness, List<StageLoadInterruptCount> stageLoadCounts) {
        public CdRunTiming {
            stageLoadCounts = List.copyOf(stageLoadCounts);
        }
    }

    public static CdRunTiming loadDiscWork(Path runDirectory, TraceRunManifest manifest) throws IOException {
        return loadDiscWork(runDirectory, manifest, false);
    }

    /** CD run roots use absolute physical movie rows for both independent timing ledgers. */
    public static CdRunTiming loadDiscWork(Path runDirectory, TraceRunManifest manifest, boolean startsFromContinue)
            throws IOException {
        Path path = TraceFiles.resolve(runDirectory, FILE_NAME);
        if (path == null) return new CdRunTiming(HardwareTimingSchedule.empty(), List.of());
        if (!"scd".equals(manifest.game())) {
            throw rejected(path, "disc work requires a Sonic CD run manifest");
        }
        var last = manifest.segments().getLast();
        var timing = loadVersion(path, Math.addExact(last.bk2FrameOffset(), last.traceFrameCount()), true, false);
        var schedule = timing.readiness();
        int first = manifest.segments().getFirst().bk2FrameOffset();
        for (int i = 0; i < schedule.edges().size(); i++) {
            var edge = schedule.edges().get(i);
            if (edge.ordinal() != i || edge.rawFrame() < first) {
                throw rejected(path, "disc work outside its run window or nonconsecutive ordinal " + edge.ordinal());
            }
        }
        if (manifest.isCdOpeningReturn() || manifest.isCdAttractDemo()) {
            boolean attract = manifest.isCdAttractDemo();
            var edges = schedule.edges();
            int start = manifest.transitions().getFirst().modeChangeBk2Frame();
            int returning = manifest.segments().get(1).bk2FrameOffset();
            if (edges.size() != (attract ? 5 : 3) || edges.get(0).boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                    || edges.get(1).boundary() != HardwareServiceBoundary.DISC_DATA_READY
                    || edges.get(2).boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                    || edges.get(0).rawFrame() < start || edges.get(0).rawFrame() >= edges.get(1).rawFrame()
                    || edges.get(1).rawFrame() >= returning || edges.get(2).rawFrame() != returning) {
                throw rejected(path, "opening run requires OPEN_M, first OPN.STM bank and returning TITLEM services in order");
            }
            if (attract) {
                for (int edge = 3; edge < 5; edge++) {
                    var completion = edges.get(edge);
                    if (completion.boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                            || completion.rawFrame() != manifest.segments().get(edge - 1).bk2FrameOffset()) {
                        throw rejected(path, "attract run requires demo and returning TITLEM at their first services");
                    }
                }
            }
            validateStageLoadCounts(path, timing, attract
                    ? List.of(new StageLoadWindow(manifest.transitions().get(1).modeChangeBk2Frame(),
                            manifest.segments().get(2).bk2FrameOffset()))
                    : List.of());
            return timing;
        }
        var loadWindows = new ArrayList<StageLoadWindow>();
        if (startsFromContinue) {
            requireDiscProgramEntry(path, schedule, 0, first);
            loadWindows.add(new StageLoadWindow(0, first));
        }
        for (var transition : manifest.transitions()) {
            if ("special_results".equals(transition.entryKind())) continue;
            int start = transition.modeChangeBk2Frame();
            var destination = manifest.segments().get(transition.toSegment());
            int end = destination.bk2FrameOffset();
            if ("ending_return".equals(transition.entryKind())) {
                requireEndingReturn(path, schedule, start, end);
                continue;
            }
            requireDiscProgramEntry(path, schedule, start, end);
            if ("level".equals(destination.kind())) {
                loadWindows.add(new StageLoadWindow(start, end));
            }
        }
        validateStageLoadCounts(path, timing, loadWindows);
        return timing;
    }

    /**
     * ENDING.MMD at its observed Start, the selected stream at its first whole bank, then the returning TITLEM at
     * its first armed service: exactly these three ordered edges close the run.
     */
    private static void requireEndingReturn(Path path, HardwareTimingSchedule schedule, int start, int title)
            throws IOException {
        var edges = schedule.edges();
        var window = edges.stream().filter(edge -> edge.rawFrame() >= start).toList();
        if (window.size() != 3 || edges.size() < 3 || !window.equals(edges.subList(edges.size() - 3, edges.size()))
                || window.get(0).boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                || window.get(1).boundary() != HardwareServiceBoundary.DISC_DATA_READY
                || window.get(2).boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                || window.get(0).rawFrame() >= window.get(1).rawFrame()
                || window.get(1).rawFrame() >= window.get(2).rawFrame() || window.get(2).rawFrame() != title) {
            throw rejected(path, "ending run requires ENDING.MMD, its first stream bank and returning TITLEM services in order");
        }
    }

    private static void requireDiscProgramEntry(Path path, HardwareTimingSchedule schedule, int start, int end)
            throws IOException {
        if (schedule.edges().stream().noneMatch(edge -> edge.boundary() == HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                && start <= edge.rawFrame() && edge.rawFrame() <= end)) {
            throw rejected(path, "missing disc program entry in [" + start + ", " + end + "]");
        }
    }

    private static void validateStageLoadCounts(Path path, CdRunTiming timing, List<StageLoadWindow> windows)
            throws IOException {
        var counts = timing.stageLoadCounts();
        if (counts.size() != windows.size()) {
            throw rejected(path, "expected " + windows.size() + " stage-load counts, found " + counts.size());
        }
        for (int ordinal = 0; ordinal < windows.size(); ordinal++) {
            var window = windows.get(ordinal);
            var count = counts.get(ordinal);
            if (count.ordinal() != ordinal || count.rawFrame() != window.firstService()
                    || count.routineZeroCount() > window.firstService() - window.start()) {
                throw rejected(path, "stage-load count has invalid ordinal, row or load window at ordinal " + ordinal);
            }
            var sharedProgramEdges = timing.readiness().edges().stream()
                    .filter(edge -> edge.rawFrame() == count.rawFrame()
                            && edge.boundary() == HardwareServiceBoundary.DISC_PROGRAM_ENTRY).toList();
            if (!sharedProgramEdges.isEmpty() && sharedProgramEdges.stream()
                    .noneMatch(edge -> edge.submissionFingerprint().equals(count.loadFingerprint()))) {
                throw rejected(path, "stage-load count disagrees with disc program identity at ordinal " + ordinal);
            }
        }
    }

    private record StageLoadWindow(int start, int firstService) { }

    private static CdRunTiming loadVersion(
            Path timingPath, int traceFrameCount, boolean discRun, boolean s3kOrdinaryLevel)
            throws IOException {
        if (traceFrameCount < 0) {
            throw rejected(timingPath, "trace_frame_count must not be negative");
        }
        String content = decodeUtf8(timingPath, FILE_NAME);
        if (!content.isEmpty() && (!content.endsWith("\n") || content.indexOf('\r') >= 0)) {
            throw rejected(timingPath, "hardware_timing.jsonl must use LF-terminated UTF-8 lines");
        }

        List<HardwareCompletionEdge> edges = new ArrayList<>();
        List<StageLoadInterruptCount> counts = new ArrayList<>();
        Set<Integer> moduleHoldRows = new HashSet<>();
        int lastPhysicalRow = -1;
        boolean countAtLastRow = false;
        Map<HardwareWorkKind, Long> lastOrdinalByKind = new HashMap<>();
        Set<EdgeIdentity> identities = new HashSet<>();
        String[] lines = content.split("\n", -1);
        for (int index = 0; index < lines.length - 1; index++) {
            String line = lines[index];
            if (line.isEmpty() || !line.equals(line.trim())) {
                throw rejected(timingPath, "line " + (index + 1) + " must be one compact JSON event");
            }
            int lineNumber = index + 1;
            JsonNode node = parseObject(timingPath, lineNumber, line);
            boolean countEvent = COUNT_EVENT.equals(node.path("event").textValue());
            if (MODULE_HOLD_EVENT.equals(node.path("event").textValue())) {
                requireFields(timingPath, lineNumber, node, MODULE_HOLD_FIELDS);
                int row = requireInt(timingPath, lineNumber, node, "raw_frame");
                int pc = requireInt(timingPath, lineNumber, node, "vint_return_pc");
                if (!s3kOrdinaryLevel || row < 2 || row >= traceFrameCount
                        || row <= lastPhysicalRow || !MODULE_HOLD_RETURNS.contains(pc)) {
                    throw rejected(timingPath, "line " + lineNumber + " has invalid LevelLoop module-hold evidence");
                }
                moduleHoldRows.add(row);
                lastPhysicalRow = row;
                continue;
            }
            if (countEvent && !discRun) {
                throw rejected(timingPath, "line " + lineNumber + " stage-load count requires a Sonic CD run root");
            }
            if (discRun) {
                int rawFrame = requireInt(timingPath, lineNumber, node, "raw_frame");
                if (rawFrame < lastPhysicalRow || rawFrame == lastPhysicalRow && countAtLastRow) {
                    throw rejected(timingPath, "events must use canonical ordering");
                }
                lastPhysicalRow = rawFrame;
                countAtLastRow = countEvent;
                if (countEvent) {
                    counts.add(parseCount(timingPath, lineNumber, node));
                    continue;
                }
            }
            HardwareCompletionEdge edge = parseEdge(timingPath, lineNumber, node, discRun);
            if (!discRun) {
                if (edge.rawFrame() < lastPhysicalRow) {
                    throw rejected(timingPath, "events must use canonical ordering");
                }
                lastPhysicalRow = edge.rawFrame();
            }
            boolean discKind = edge.kind() == HardwareWorkKind.DISC_WORK;
            boolean discBoundary = edge.boundary().isDiscWork();
            if (discRun != discKind || discKind != discBoundary) {
                throw rejected(timingPath, "line " + (index + 1)
                        + " requires a matching CD run-root disc_work kind and boundary");
            }
            if ((edge.kind() == HardwareWorkKind.KOS_DECOMPRESSION_QUEUE
                    || edge.kind() == HardwareWorkKind.NEMESIS_PLC_QUEUE)
                    && edge.boundary() != HardwareServiceBoundary.PRE_MAIN_LOOP) {
                throw rejected(timingPath, "line " + (index + 1)
                        + " direct completion kind requires pre_main_loop boundary");
            }
            if (edge.rawFrame() < 0 || edge.rawFrame() >= traceFrameCount) {
                throw rejected(timingPath, "raw_frame " + edge.rawFrame()
                        + " is outside [0, " + traceFrameCount + ")");
            }
            EdgeIdentity identity = new EdgeIdentity(edge.kind(), edge.ordinal());
            if (!identities.add(identity)) {
                throw rejected(timingPath, "duplicate identity " + edge.kind() + "#" + edge.ordinal());
            }
            Long previousOrdinal = lastOrdinalByKind.put(edge.kind(), edge.ordinal());
            if (previousOrdinal != null && edge.ordinal() <= previousOrdinal) {
                throw rejected(timingPath, "ordinal must increase per kind " + edge.kind());
            }
            edges.add(edge);
        }
        for (int i = 1; i < edges.size(); i++) {
            if (HardwareTimingSchedule.CANONICAL_ORDER.compare(
                    edges.get(i - 1), edges.get(i)) >= 0) {
                throw rejected(timingPath, "events must use canonical ordering");
            }
        }
        if (!discRun) return new CdRunTiming(new HardwareTimingSchedule(edges, moduleHoldRows), List.of());
        var readiness = HardwareTimingSchedule.withAdmissionPolicies(edges, Map.of(
                HardwareWorkKind.DISC_WORK, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.RECORDED,
                HardwareWorkKind.KOS_MODULE_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE,
                HardwareWorkKind.KOS_DECOMPRESSION_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE,
                HardwareWorkKind.NEMESIS_PLC_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE));
        return new CdRunTiming(readiness, counts);
    }

    private static JsonNode parseObject(Path timingPath, int lineNumber, String line) throws IOException {
        JsonNode node;
        try (JsonParser parser = MAPPER.getFactory().createParser(line)) {
            node = MAPPER.readTree(parser);
            if (parser.nextToken() != null) {
                throw rejected(timingPath, "line " + lineNumber + " has trailing JSON values");
            }
        } catch (JsonProcessingException e) {
            String detail = e.getOriginalMessage() != null && e.getOriginalMessage().contains("Duplicate")
                    ? "has duplicate JSON field"
                    : "is malformed JSON";
            throw rejected(timingPath, "line " + lineNumber + " " + detail);
        }
        if (node == null || !node.isObject()) {
            throw rejected(timingPath, "line " + lineNumber + " must be a JSON object");
        }
        return node;
    }

    private static void requireFields(Path timingPath, int lineNumber, JsonNode node, Set<String> allowed)
            throws IOException {
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        if (!fields.equals(allowed)) {
            Set<String> unexpected = new HashSet<>(fields);
            unexpected.removeAll(allowed);
            Set<String> missing = new HashSet<>(allowed);
            missing.removeAll(fields);
            throw rejected(timingPath, "line " + lineNumber + " has unknown or missing field "
                    + (!unexpected.isEmpty() ? unexpected.iterator().next() : missing.iterator().next()));
        }
    }

    private static StageLoadInterruptCount parseCount(Path path, int line, JsonNode node) throws IOException {
        requireFields(path, line, node, COUNT_FIELDS);
        int frame = requireInt(path, line, node, "raw_frame");
        int ordinal = requireInt(path, line, node, "ordinal");
        var fingerprint = requireText(path, line, node, "load_fingerprint", null);
        int count = requireInt(path, line, node, "routine_zero_count");
        if (!FINGERPRINT.matcher(fingerprint).matches()) {
            throw rejected(path, "line " + line + " has invalid load_fingerprint");
        }
        if (frame < 0 || ordinal < 0 || count < 0) {
            throw rejected(path, "line " + line + " has negative stage-load count fields");
        }
        return new StageLoadInterruptCount(frame, ordinal, fingerprint, count);
    }

    private static HardwareCompletionEdge parseEdge(Path timingPath, int lineNumber, JsonNode node, boolean discRun)
            throws IOException {
        requireFields(timingPath, lineNumber, node, EVENT_FIELDS);
        requireText(timingPath, lineNumber, node, "event", EVENT_NAME);
        int rawFrame = requireInt(timingPath, lineNumber, node, "raw_frame");
        HardwareServiceBoundary boundary = parseBoundary(timingPath, lineNumber, requireText(timingPath, lineNumber, node, "boundary", null), discRun);
        HardwareWorkKind kind = parseKind(timingPath, lineNumber, requireText(timingPath, lineNumber, node, "kind", null), discRun);
        long ordinal = requireOrdinal(timingPath, lineNumber, node);
        String fingerprint = requireText(timingPath, lineNumber, node, "submission_fingerprint", null);
        if (!FINGERPRINT.matcher(fingerprint).matches()) {
            throw rejected(timingPath, "line " + lineNumber + " has invalid submission_fingerprint");
        }
        return new HardwareCompletionEdge(rawFrame, boundary, kind, ordinal, fingerprint);
    }

    private record EdgeIdentity(HardwareWorkKind kind, long ordinal) {
    }
}
