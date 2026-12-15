package com.openggf.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.sonic1.credits.Sonic1CreditsDemoData;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageTraceData;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reconcile a summarize_trace_torture.py --json sweep against the installed
 * V5 recordings. Originated in the December 2026 five-game validation.
 * The replay publishes measured counts. This check derives the expected
 * windows separately, without launching a game or reading engine snapshots.
 */
public final class TraceWindowAuditTool {
    private TraceWindowAuditTool() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("Expected sweep.json [trace-directory]");
        }
        Path root = Path.of(args.length == 2 ? args[1] : "src/test/resources/traces");
        JsonNode summary = new ObjectMapper().readTree(Path.of(args[0]).toFile());
        audit(root, summary);
    }

    static void audit(Path root, JsonNode summary) throws IOException {
        var observations = new HashMap<String, JsonNode>();
        if (summary.path("sweep").asText("").isBlank() || !summary.path("observations").isArray()) {
            throw new IOException("Expected a queued fleet summary");
        }
        for (JsonNode row : summary.path("observations")) {
            String key = row.path("fixture").asText();
            if (observations.put(key, row) != null) throw new IOException("Duplicate fixture " + key);
        }
        var excluded = new TreeMap<String, Long>();
        long compared = 0;
        long raw = 0;
        int fixtures = 0;
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.endsWith("metadata.json")).sorted().toList()) {
                Path dir = file.getParent();
                String key = root.relativize(dir).toString().replace('\\', '/');
                JsonNode row = observations.remove(key);
                if (row == null || !"passed".equals(row.path("status").asText())) {
                    throw new IOException("Missing or unsuccessful replay for " + key);
                }
                TraceMetadata meta = TraceMetadata.load(file);
                Window window = window(dir, meta, excluded);
                boolean member = Files.isRegularFile(dir.getParent().resolve("run_manifest.json"));
                boolean special = member && switch (String.valueOf(meta.traceProfile())) {
                    case "s1_special_stage", "s2_special_stage", "s3k_special_stage" -> true;
                    default -> false;
                };
                window.verify(key, row, member, special);
                compared += window.full();
                raw += meta.traceFrameCount();
                fixtures++;
            }
        }
        if (fixtures == 0 || !observations.isEmpty() || raw != summary.path("fleet_inventory").path("total_frames").asLong(-1)
                || compared != summary.path("compared_frames").asLong(-1)) {
            throw new IOException("Sweep totals or inventory disagree with recordings. Unmatched " + observations.keySet());
        }
        System.out.printf("%d fixtures, %d rows, %d compared, %d outside comparison windows%n",
                fixtures, raw, compared, raw - compared);
        excluded.forEach((reason, count) -> System.out.printf("  %d %s%n", count, reason));
    }

    record Window(int full, int standalone) {
        Window(int full) { this(full, full); }

        void verify(String key, JsonNode row, boolean member, boolean special) throws IOException {
            boolean measured = false;
            boolean live = false;
            boolean dedicated = false;
            for (var attempt : row.path("attempts")) {
                String lane = attempt.path("lane").asText();
                if (!attempt.path("complete").asBoolean() || attempt.path("errors").asInt(-1) != 0) {
                    throw new IOException(key + " failed or incomplete " + lane);
                }
                int expected = switch (lane) {
                    case "dynamic_art" -> special ? full : -1;
                    case "chain", "presentation", "special" -> {
                        if (special != "special".equals(lane)) throw new IOException(key + " unexpected " + lane);
                        live = true;
                        yield full;
                    }
                    case "replay" -> {
                        dedicated = true;
                        yield standalone;
                    }
                    default -> throw new IOException(key + " unknown lane " + lane);
                };
                int actual = attempt.path("compared").asInt(-1);
                if (actual != expected || expected <= 0) {
                    throw new IOException(key + " " + lane + " expected " + expected + " rows, got " + actual);
                }
                measured |= !"dynamic_art".equals(lane) && actual == full;
            }
            if (member && !live) throw new IOException(key + " missing live run comparison");
            if (special && !dedicated) throw new IOException(key + " missing dedicated special-stage replay");
            if (!measured || row.path("frames").asInt(-1) != full) {
                throw new IOException(key + " missing coverage of all " + full + " eligible rows");
            }
        }
    }

    private static Window window(Path dir, TraceMetadata meta, Map<String, Long> excluded) throws IOException {
        int raw = meta.traceFrameCount();
        String profile = meta.traceProfile();
        if ("s3k_special_stage".equals(profile)) {
            var stage = S3kSpecialStageTraceData.load(dir);
            checkLength(dir, raw, stage.frameCount());
            int start = stage.firstInteractiveFrame();
            int count = 0;
            for (int i = start; i < raw; i++) {
                if (!stage.getFrame(i).lag()) count += stage.splitsFlyawaySample(i) ? 2 : 1;
            }
            excluded.merge("S3K special stage setup", (long) start, Long::sum);
            excluded.merge("S3K special stage lag", (long) raw - start - count, Long::sum);
            return new Window(count);
        }
        if ("s3k".equals(meta.game()) || "scd_stage".equals(profile)) {
            var trace = TraceData.load(dir);
            checkLength(dir, raw, trace.frameCount());
            boolean bonus = "s3k_bonus_stage".equals(profile);
            int count = 0;
            Integer departure = null;
            for (int i = 0; i < raw; i++) {
                var frame = trace.getFrame(i);
                if (bonus) {
                    for (var event : trace.getEventsForFrame(frame.frame())) {
                        if (event instanceof TraceEvent.ZoneActState state && !Integer.valueOf(12).equals(state.gameMode())) {
                            if (departure != null) throw new IOException("Ambiguous bonus departure in " + dir);
                            departure = count;
                        }
                    }
                }
                var phase = TraceReplayBootstrap.phaseForReplay(trace, i == 0 ? null : trace.getFrame(i - 1), frame);
                if (TraceReplayBootstrap.shouldCompareGameplayStateForReplay(phase)) count++;
            }
            if (bonus && departure == null) throw new IOException("Missing bonus departure in " + dir);
            excluded.merge(meta.game() + (bonus ? " bonus" : " level") + " rows without gameplay",
                    (long) raw - count, Long::sum);
            return new Window(count, departure == null ? count : departure);
        }
        // The other profiles cover every physical row, including presentation
        // input and art, except when a credits demo's timer expires first.
        Path physics = TraceFiles.resolve(dir, "physics.csv");
        if (physics == null) throw new IOException("Missing physics file in " + dir);
        try (var input = TraceFiles.openReader(physics)) {
            checkLength(dir, raw, input.lines().skip(1).count());
        }
        if ("credits_demo".equals(meta.traceType())) {
            int count = Math.min(raw, Sonic1CreditsDemoData.DEMO_TIMER[meta.creditsDemoIndex()]);
            excluded.merge("S1 rows after demo expiry", (long) raw - count, Long::sum);
            return new Window(count);
        }
        return new Window(raw);
    }

    private static void checkLength(Path dir, int expected, long actual) throws IOException {
        if (actual != expected) throw new IOException(dir + " expected " + expected + " rows, got " + actual);
    }
}
