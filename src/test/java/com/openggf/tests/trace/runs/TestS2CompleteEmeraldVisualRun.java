package com.openggf.tests.trace.runs;

import com.openggf.TraceSessionLauncher;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@RequiresRom(SonicGame.SONIC_2)
class TestS2CompleteEmeraldVisualRun {
    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s2", "runs",
            "s2-sonic-tails-complete-emeralds");

    @AfterEach
    void tearDown() {
        VisualRunReplayHarness.tearDown();
    }

    @Test
    void titleKeepsControlThroughTheFirstTimedActChange() throws Exception {
        // The movie holds Right during the locked exit. A reset at the end
        // of the load used to admit it early and submit extra running art.
        var run = TraceFixtureRoot.resolve(RUN_DIR);
        var manifest = TraceRunManifest.load(run.resolve("run_manifest.json"));
        var target = manifest.transitions().stream()
                .filter(t -> "level_advance".equals(t.entryKind())).findFirst().orElseThrow();
        int index = target.toSegment();
        var result = VisualRunReplayHarness.replay(run, VisualRunReplayHarness.stopAfterSegment(index));
        assertEquals(VisualRunReplayHarness.Outcome.REACHED_SEGMENT, result.outcome(), result::toString);
        assertEquals(index, result.currentSegmentIndex());
        assertEquals(manifest.segments().get(index).bk2FrameOffset(), result.sharedCursor(), result::toString);
    }

    @Test
    void replaysEveryComparedRowOfTheFirstEhz1Segment() throws Exception {
        VisualRunReplayHarness.Result result = VisualRunReplayHarness.replay(
                RUN_DIR, VisualRunReplayHarness.stopAfterSegmentBody(0));

        assertEquals(VisualRunReplayHarness.Outcome.REACHED_SEGMENT, result.outcome());
        assertEquals(4_479, result.sharedCursor(),
                "769 + 3710 is the first row after the complete EHZ1 body: " + result);
        assertEquals(0, result.currentSegmentIndex());
        assertNull(TraceSessionLauncher.active(),
                "the harness must tear down its transferred run lease");
    }
}
