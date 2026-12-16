package com.openggf.tests.trace;

import com.openggf.tests.SessionInvocationExtension;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.runs.TraceRunReplayWalker;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Independent cartridge replays. Select a recording directory, a named run
 * directory, or an @file listing recording directories, one per line.
 * Each invocation starts fresh. Only a run-chain test verifies continuous play.
 */
@Tag("trace-segment")
@ExtendWith(SessionInvocationExtension.class)
public class TestTraceSegmentLocalizer {
    private static final Path DEFAULT_TRACES_ROOT = Path.of("src/test/resources/traces");

    @ParameterizedTest(name = "{0}")
    @MethodSource("segments")
    public void replayMatchesTrace(Path directory) throws Exception {
        requireIndependentStart(directory);
        CartridgeTraceReplay.assertMatches(directory);
    }

    // Check each invocation separately so a bridge in a list cannot hide other results.
    static void requireIndependentStart(Path directory) throws IOException {
        Path member = TraceFixtureRoot.resolve(directory).toAbsolutePath().normalize();
        Path parent = member.getParent();
        if (parent == null || !Files.isRegularFile(parent.resolve("run_manifest.json"))) return;

        // Some V5 level recordings omit segment_index. The manifest owns membership.
        var run = TraceRunManifest.load(parent.resolve("run_manifest.json"));
        run.validate(parent);
        var entries = TraceRunReplayWalker.pairBoundaries(run).entryBoundaries();
        for (int i = 0; i < run.segments().size(); i++) {
            var segment = run.segments().get(i);
            if (!parent.resolve(segment.dir()).normalize().equals(member)) continue;
            var entry = entries[i];
            if (entry == null || !"stage_exit".equals(entry.entryKind())
                    || !"level".equals(segment.kind())) return;
            var trace = TraceData.load(member, segment.dynamicArtInitialLedgerDescriptors());
            if (TraceRunReplayWalker.segmentExecutionPolicy(segment, entry, trace)
                    == TraceRunReplayWalker.SegmentExecutionPolicy.LEVEL_PRESENTATION_BRIDGE) {
                fail("Presentation bridge " + directory + " requires a continuous run. "
                        + "Verify input, queues and art in the run-chain test for " + run.runId()
                        + " via the release suite (python3 tools/testing/maven_queue.py --suite trace).");
            }
            return;
        }
    }

    static List<Path> segments() throws IOException {
        return select(System.getProperty("trace.segment", "").trim());
    }

    static List<Path> select(String raw) throws IOException {
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("Pass -Dtrace.segment=<dir> or @<list>");
        }
        if (raw.startsWith("@")) {
            return Files.readAllLines(Path.of(raw.substring(1))).stream()
                    .map(String::trim).filter(line -> !line.isEmpty())
                    .map(TestTraceSegmentLocalizer::directory).distinct().toList();
        }
        Path requested = directory(raw);
        Path manifest = TraceFixtureRoot.resolve(requested).resolve("run_manifest.json");
        if (Files.isRegularFile(manifest)) {
            return TraceRunManifest.load(manifest).segments().stream()
                    .map(segment -> requested.resolve(segment.dir())).toList();
        }
        return List.of(requested);
    }

    private static Path directory(String raw) {
        Path candidate = Path.of(raw);
        if (!candidate.isAbsolute() && !candidate.startsWith(DEFAULT_TRACES_ROOT)
                && !Files.isDirectory(candidate)) {
            candidate = DEFAULT_TRACES_ROOT.resolve(candidate);
        }
        Path resolved = TraceFixtureRoot.resolve(candidate);
        if (!Files.isDirectory(resolved)) {
            throw new IllegalArgumentException(
                    "Trace segment directory not found: " + raw + " (resolved: " + resolved + ")");
        }
        return candidate;
    }
}
