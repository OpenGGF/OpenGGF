package com.openggf.trace.timing;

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
    private static final Pattern FINGERPRINT = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final ObjectMapper MAPPER = new ObjectMapper(new JsonFactory()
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
        return loadVersion(timingPath, metadata.traceFrameCount(), false);
    }

    /** CD run roots use the same V5 grammar in absolute physical movie rows. */
    public static HardwareTimingSchedule loadStageEntries(Path runDirectory, TraceRunManifest manifest)
            throws IOException {
        Path path = TraceFiles.resolve(runDirectory, FILE_NAME);
        if (path == null) return HardwareTimingSchedule.empty();
        if (!"scd".equals(manifest.game())) {
            throw rejected(path, "stage readiness requires a Sonic CD run manifest");
        }
        var last = manifest.segments().getLast();
        var schedule = loadVersion(path, Math.addExact(last.bk2FrameOffset(), last.traceFrameCount()), true);
        var loads = manifest.transitions().stream()
                .filter(transition -> !"special_results".equals(transition.entryKind()))
                .toList();
        if (schedule.edges().size() != loads.size()) {
            throw rejected(path, "expected one stage readiness edge for each disc program load");
        }
        for (int i = 0; i < schedule.edges().size(); i++) {
            var edge = schedule.edges().get(i);
            var transition = loads.get(i);
            int destination = manifest.segments().get(transition.toSegment()).bk2FrameOffset();
            if (edge.ordinal() != i || edge.rawFrame() < transition.modeChangeBk2Frame()
                    || edge.rawFrame() > destination) {
                throw rejected(path, "stage readiness outside its load phase at ordinal " + i);
            }
        }
        return schedule;
    }

    private static HardwareTimingSchedule loadVersion(
            Path timingPath, int traceFrameCount, boolean stageEntries)
            throws IOException {
        if (traceFrameCount < 0) {
            throw rejected(timingPath, "trace_frame_count must not be negative");
        }
        String content = decodeUtf8(timingPath, FILE_NAME);
        if (!content.isEmpty() && (!content.endsWith("\n") || content.indexOf('\r') >= 0)) {
            throw rejected(timingPath, "hardware_timing.jsonl must use LF-terminated UTF-8 lines");
        }

        List<HardwareCompletionEdge> edges = new ArrayList<>();
        Map<HardwareWorkKind, Long> lastOrdinalByKind = new HashMap<>();
        Set<EdgeIdentity> identities = new HashSet<>();
        String[] lines = content.split("\n", -1);
        for (int index = 0; index < lines.length - 1; index++) {
            String line = lines[index];
            if (line.isEmpty() || !line.equals(line.trim())) {
                throw rejected(timingPath, "line " + (index + 1) + " must be one compact JSON event");
            }
            HardwareCompletionEdge edge = parseEdge(timingPath, index + 1, line, stageEntries);
            boolean stageKind = edge.kind() == HardwareWorkKind.SCD_STAGE_LOAD;
            boolean stageBoundary = edge.boundary() == HardwareServiceBoundary.STAGE_LOAD_ENTRY;
            if (stageEntries != stageKind || stageKind != stageBoundary) {
                throw rejected(timingPath, "line " + (index + 1)
                        + " requires a matching CD run-root stage_load_entry kind and boundary");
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
        if (!stageEntries) return new HardwareTimingSchedule(edges);
        return HardwareTimingSchedule.withAdmissionPolicies(edges, Map.of(
                HardwareWorkKind.SCD_STAGE_LOAD, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.RECORDED,
                HardwareWorkKind.KOS_MODULE_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE,
                HardwareWorkKind.KOS_DECOMPRESSION_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE,
                HardwareWorkKind.NEMESIS_PLC_QUEUE, com.openggf.game.timing.HardwareReadinessAdmissionPolicy.LIVE));
    }

    private static HardwareCompletionEdge parseEdge(Path timingPath, int lineNumber, String line, boolean stageEntries)
            throws IOException {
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
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        if (!fields.equals(EVENT_FIELDS)) {
            Set<String> unexpected = new HashSet<>(fields);
            unexpected.removeAll(EVENT_FIELDS);
            Set<String> missing = new HashSet<>(EVENT_FIELDS);
            missing.removeAll(fields);
            throw rejected(timingPath, "line " + lineNumber + " has unknown or missing field "
                    + (!unexpected.isEmpty() ? unexpected.iterator().next() : missing.iterator().next()));
        }
        requireText(timingPath, lineNumber, node, "event", EVENT_NAME);
        int rawFrame = requireInt(timingPath, lineNumber, node, "raw_frame");
        HardwareServiceBoundary boundary = parseBoundary(timingPath, lineNumber, requireText(timingPath, lineNumber, node, "boundary", null), stageEntries);
        HardwareWorkKind kind = parseKind(timingPath, lineNumber, requireText(timingPath, lineNumber, node, "kind", null), stageEntries);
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
