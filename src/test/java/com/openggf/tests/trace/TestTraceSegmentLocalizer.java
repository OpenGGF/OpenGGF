package com.openggf.tests.trace;

import com.openggf.tests.SessionInvocationExtension;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
        CartridgeTraceReplay.assertMatches(directory);
    }

    static List<Path> segments() throws IOException {
        String raw = System.getProperty("trace.segment", "").trim();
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
