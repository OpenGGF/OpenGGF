package com.openggf.tests.trace.runs;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.live.LiveTraceComparator;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Attribution control for the tail of {@code s1-sonic-complete-withemeralds}.
 *
 * <p>When a change lets the chain reach segments it never reached before, the
 * ordinary chain gives no control arm for those segments: the unchanged code
 * stops earlier and never executes them, so their divergences cannot be
 * attributed either way. Segments 22, 23 and 24 became visible exactly that
 * way, and were undetermined as a result.
 *
 * <p>Segments 23 and 24 previously led with
 * {@code queue.s1_nemesis_plc.remaining_work rom=17 engine=20} at frame 1 --
 * the title-card release step consuming the destination's first recorded row.
 * The release now reports {@code SETUP_ONLY} when it ran a
 * pre-{@code Level_MainLoop} object pass, and both pins moved on to the next
 * divergence in their segment.
 *
 * <p>This boots the run at segment 22 via
 * {@link AbstractRunChainTest#assertChainReplayFromSegment}, carrying none of
 * the state segments 0-21 would have left. The three segments now compare
 * without divergences from this cold start. Keep these pins strict: a new
 * divergence must be investigated rather than accepted as a revised baseline.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestS1ColdStartAttribution extends AbstractRunChainTest {

    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s1", "runs",
            "s1-sonic-complete-withemeralds");

    /** Segment 22 (`syz3_2`); segments 23 and 24 are `lz1` and `lz1_2`. */
    private static final int START_SEGMENT = 22;

    /**
     * The {@code lz1_2 -> lz2} handoff, which the full chain fails with
     * "Destination playback cursor advanced -216 frames", is <em>clean</em> from
     * a cold start at segment 24: the same {@code prepareAcrossLevelBoundary}
     * branch runs and lands the cursor exactly on the destination offset.
     *
     * <p>That makes the -216 the first item on this frontier shown to depend on
     * <em>arrival</em> state rather than on its own entry conditions -- the
     * opposite result to segments 22-24 above, from the same instrument. This
     * guards that asymmetry: if a cold start ever starts failing this handoff
     * too, the -216 stops being carry-in and the diagnosis changes.
     */
    @Test
    void coldStartCrossesTheLz1ToLz2HandoffCleanly() throws Exception {
        AssertionError failure = null;
        try {
            assertChainReplayFromSegment(RUN_DIR, 24);
        } catch (AssertionError e) {
            failure = e;
        }
        requireCompletedComparison(1, failure);
        String report = failure == null ? "" : String.valueOf(failure.getMessage());
        assertTrue(!report.contains("during level-load handoff (lz1_2 -> lz2"),
                "lz1_2 -> lz2 must still hand off cleanly from a cold start. Report:\n" + report);
    }

    @Test
    void anEarlyFailureCannotEstablishAHandoff() {
        org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class,
                () -> requireCompletedComparison(1, new AssertionError("setup failed")));
    }

    // A partial report is also written on abort. Only the source completion callback
    // with real comparison progress can establish that the walk reached the destination.
    private record Comparison(int errors, int warnings) {}
    private final Map<Integer, Comparison> completed = new HashMap<>();

    @Override
    protected void assertCompletedSegmentComparison(int index, LiveTraceComparator comparator) {
        if (comparator.isComplete() && comparator.comparedFrameCount() > 0) {
            completed.put(index, new Comparison(comparator.errorCount(), comparator.warningCount()));
        }
    }

    private void requireCompletedComparison(int index, AssertionError failure) {
        if (!completed.containsKey(index)) {
            throw new AssertionError("Cold-start comparison did not finish segment " + index, failure);
        }
    }

    @Test
    void segments22To24StayCleanFromAColdStart() throws Exception {
        AssertionError failure = null;
        try {
            assertChainReplayFromSegment(RUN_DIR, START_SEGMENT);
        } catch (AssertionError e) {
            failure = e;
        }
        // Re-based: segment 22 boots as 0, so 23 and 24 are 1 and 2.
        for (int index = 0; index <= 2; index++) {
            requireCompletedComparison(index, failure);
            Comparison result = completed.get(index);
            assertTrue(result.errors() == 0 && result.warnings() == 0,
                    "Cold-start segment " + (START_SEGMENT + index) + " diverged: " + writtenSegmentReport(index));
        }
        // Earlier failures here included a mapping frame at 3123 (segment 23)
        // and the water height feeding bubble timing at 14745 (segment 24).
        // Neither was a physics-only failure. Keep every comparison group clean.
    }
}
