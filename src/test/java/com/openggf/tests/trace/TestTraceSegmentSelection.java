package com.openggf.tests.trace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestTraceSegmentSelection {
    @Test
    void directListAndRunRequestsKeepTheBridgeAsAnExplicitFailure(@TempDir Path temp) throws Exception {
        Path run = Path.of("src/test/resources/traces/s1/runs/s1-ghz-maze-roundtrip");
        Path bridge = run.resolve("ghz2");
        Path special = run.resolve("ss");
        Path list = Files.write(temp.resolve("members.list"), List.of(special.toString(), bridge.toString()));
        assertEquals(List.of(bridge), TestTraceSegmentLocalizer.select(bridge.toString()));
        assertEquals(List.of(special, bridge), TestTraceSegmentLocalizer.select("@" + list));
        assertEquals(List.of(run.resolve("ghz1"), special, bridge),
                TestTraceSegmentLocalizer.select(run.toString()));

        TestTraceSegmentLocalizer.requireIndependentStart(special);
        var failure = assertThrows(AssertionError.class,
                () -> new TestTraceSegmentLocalizer().replayMatchesTrace(bridge));
        assertTrue(failure.getMessage().contains(bridge + " requires a continuous run"));
        assertTrue(failure.getMessage().contains("--suite trace"));
    }

    @Test
    void stageExitWithGameplayIsStillAnIndependentStart(@TempDir Path temp) throws Exception {
        Path run = TraceV5RunFixture.writeS2SpecialStageRun(temp);
        Path destination = run.resolve("seg2_ehz1");
        assertEquals(destination, TestTraceSegmentLocalizer.select(run.toString()).getLast());
        assertDoesNotThrow(() -> TestTraceSegmentLocalizer.requireIndependentStart(destination));
    }
}
