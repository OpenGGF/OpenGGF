package com.openggf.tests.trace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.tests.SessionInvocationExtension.SessionInvocation;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.trace.DivergenceReport;
import com.openggf.trace.TraceVerificationScope;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Optional, per-invocation observations for the fleet summary. The ordinary
 * reports are keyed by game/zone/act or a potentially rebased run index. Neither
 * identifies the installed recording. A fresh sweep ID keeps older attempts
 * out of a filtered or interrupted run without deleting anyone's reports.
 */
public final class TraceFleetCoverage {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SWEEP = System.getProperty("openggf.trace.sweep");
    private static final Path ROOT = Path.of("src/test/resources/traces");

    private TraceFleetCoverage() {}

    public static void replay(Path directory, DivergenceReport report, boolean complete,
                              TraceVerificationScope scope) throws IOException {
        if (SWEEP != null && scope == TraceVerificationScope.ALL) {
            record(directory, "replay", report.comparedFrameCount(), complete, report.publishedErrorCount());
        }
    }

    public static void record(Path directory, String lane, int compared, boolean complete, int errors)
            throws IOException {
        if (SWEEP == null) return;
        Path selected = TraceFixtureRoot.resolve(ROOT).normalize();
        Path root = selected.toAbsolutePath().normalize();
        Path source = directory.toAbsolutePath().normalize();
        if (!source.startsWith(root)) return; // user-local runs and mutated negative controls
        String fixture = root.relativize(source).toString().replace('\\', '/');
        SessionInvocation invocation = SessionInvocation.current();
        var allocation = TestSessionOutputPaths.allocateReport("coverage", invocation.className(),
                invocation.methodName(), invocation.parameterIndex(), invocation.invocationId(),
                lane, fixture, ".jsonl");
        TestSessionOutputPaths.publish(allocation.physicalPath(), JSON.writeValueAsString(Map.of(
                "sweep", SWEEP, "fixture_root", selected.toString(), "fixture", fixture,
                "lane", lane, "invocation", invocation, "compared", compared,
                "complete", complete, "errors", errors)) + "\n");
    }
}
