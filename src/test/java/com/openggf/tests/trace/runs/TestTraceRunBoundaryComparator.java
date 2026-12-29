package com.openggf.tests.trace.runs;

import com.openggf.tests.trace.TraceV5RunFixture;
import com.openggf.trace.FrameComparison;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.runs.TraceRunBoundaryComparator;
import com.openggf.trace.replay.runs.TraceRunBoundaryComparator.ActualBoundary;
import com.openggf.trace.replay.runs.TraceRunBoundaryComparator.ExpectedBoundary;
import com.openggf.trace.replay.runs.TraceRunReplayWalker;
import com.openggf.trace.replay.runs.TraceRunSegmentDescriptor;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.replay.runs.TraceRunBoundaryComparator.RecordedSuperEmeraldReward;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestTraceRunBoundaryComparator {

    /**
     * The destination segment metadata's recorded arm-frame position — the
     * frame the transition's {@code mode_change_bk2_frame} names, which no
     * recorder writes a row for. Distinct from every {@code frame(...)} row 0
     * below so the two expectation sources can never be confused.
     */
    private static final int ARM_X = 4736;
    private static final int ARM_Y = 876;

    /**
     * One destination row consumed: the engine sampled on row 0's frame, so
     * row 0 is the co-temporal recorded sample.
     */
    private static final int ROW_ZERO_RUN = 1;

    /** No destination row consumed: the engine is still on the arm frame. */
    private static final int ARM_FRAME = 0;

    @Test
    void positionalReturnComparesFrameZeroCentreRingsAndRecordedEmeraldProgression() {
        ExpectedBoundary expected = expected(
                transition("starpost_special", 320, 170, null, 42, 0, null),
                stageExit(0, 1),
                level(0, 1), level(0, 1), frame(320, 173), 0);
        ActualBoundary actual = new ActualBoundary(
                320, 173, 0, 0, 0, 0, 99, false, ROW_ZERO_RUN);

        FrameComparison comparison = TraceRunBoundaryComparator.compare(
                9701, expected, actual);

        assertFalse(comparison.hasError(), comparison.divergentFields()::toString);
        assertTrue(comparison.fields().containsKey("run_boundary.position.x"));
        assertTrue(comparison.fields().containsKey("run_boundary.position.y"));
        assertTrue(comparison.fields().containsKey("run_boundary.rings"));
        assertTrue(comparison.fields().containsKey("run_boundary.emeralds.recorded_progression"));
        assertFalse(comparison.fields().containsKey("run_boundary.emeralds.live"));
    }

    @Test
    void checkpointReturnRequiresCheckpointAndFrameZeroPosition() {
        var entry = transition("starpost_bonus", 400, 220, 0, 12, null, 4);
        var expected = new ExpectedBoundary(entry, stageExit(12, 4), level(5, 1), level(5, 1),
                frame(404, 224), 5, ARM_X, ARM_Y, 0x83, null);
        var restored = new ActualBoundary(404, 224, 3, 5, 0, 12, 4, true, ROW_ZERO_RUN);
        assertFalse(TraceRunBoundaryComparator.compare(200, expected, restored).hasError());
        ActualBoundary actual = new ActualBoundary(
                404, 224, 0, 5, 0, 99, 4, true, ROW_ZERO_RUN);

        FrameComparison comparison = TraceRunBoundaryComparator.compare(
                200, expected, actual);

        assertTrue(comparison.hasErrorInField("run_boundary.checkpoint"));
        assertFalse(comparison.hasErrorInField("run_boundary.position.x"));
        assertFalse(comparison.hasErrorInField("run_boundary.position.y"));
        assertTrue(comparison.hasErrorInField("run_boundary.rings"));
    }

    @Test
    void absentReturnPostOmitsOnlyTheCheckpointComparison() {
        var expected = expected(transition("starpost_bonus", 400, 220, 0, 12, null, 4),
                stageExit(12, 4), level(5, 1), level(5, 1), frame(404, 224), 5);
        var actual = new ActualBoundary(405, 224, 3, 5, 0, 11, 4, true, ROW_ZERO_RUN);
        var comparison = TraceRunBoundaryComparator.compare(200, expected, actual);
        assertFalse(comparison.fields().containsKey("run_boundary.checkpoint"));
        assertTrue(comparison.hasErrorInField("run_boundary.position.x"));
        assertTrue(comparison.hasErrorInField("run_boundary.rings"));
    }

    @Test
    void nextActReturnComparesAdvanceIdentityAndLiveEmeralds() {
        ExpectedBoundary expected = expected(
                transition("giant_ring", null, null, null, 50, 2, null),
                stageExit(55, 3),
                level(1, 1), level(1, 2), frame(999, 999), 7);
        ActualBoundary actual = new ActualBoundary(
                1, 2, 0, 7, 1, 0, 3, true, ROW_ZERO_RUN);

        FrameComparison comparison = TraceRunBoundaryComparator.compare(
                350, expected, actual);

        assertFalse(comparison.hasError(), comparison.divergentFields()::toString);
        assertTrue(comparison.fields().containsKey("run_boundary.next_act.manifest_advance"));
        assertTrue(comparison.fields().containsKey("run_boundary.next_act.zone"));
        assertTrue(comparison.fields().containsKey("run_boundary.next_act.act"));
        assertTrue(comparison.fields().containsKey("run_boundary.emeralds.live"));
        assertFalse(comparison.fields().containsKey("run_boundary.position.x"));
        assertFalse(comparison.fields().containsKey("run_boundary.rings"));
    }

    @Test
    void giantRingWithSavedPositionUsesS3kPositionPolicyNotNextActPolicy() {
        ExpectedBoundary expected = expected(
                transition("giant_ring", 800, 300, null, 20, 6, null),
                stageExit(33, 7),
                level(2, 1), level(2, 1), frame(801, 302), 2);
        ActualBoundary actual = new ActualBoundary(
                801, 302, 0, 99, 99, 0, 7, true, ROW_ZERO_RUN);

        FrameComparison comparison = TraceRunBoundaryComparator.compare(
                500, expected, actual);

        assertTrue(comparison.hasErrorInField("run_boundary.rings"));
        assertFalse(comparison.hasErrorInField("run_boundary.position.x"));
        assertFalse(comparison.hasErrorInField("run_boundary.position.y"));
        assertTrue(comparison.fields().containsKey("run_boundary.position.x"));
        assertFalse(comparison.fields().containsKey("run_boundary.next_act.zone"));
    }

    @Test
    void uncomparedInteriorReportsImpossibleRecordedEmeraldDelta() {
        ExpectedBoundary expected = expected(
                transition("starpost_special", 320, 170, null, 42, 2, null),
                stageExit(0, 5),
                level(0, 1), level(0, 1), frame(320, 173), 0);
        ActualBoundary actual = new ActualBoundary(
                320, 173, 0, 0, 0, 0, 5, false, ROW_ZERO_RUN);

        FrameComparison comparison = TraceRunBoundaryComparator.compare(
                9701, expected, actual);

        assertTrue(comparison.hasErrorInField(
                "run_boundary.emeralds.recorded_progression"));
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0",  // missing event
            "ff, 1", // observed one row late
            "0, 2"   // duplicate event
    })
    void s2ReturnRequiresOneFinishEventAtTheFlagRise(
            String previousFlag, int events, @TempDir Path root) throws IOException {
        var run = writeS2Finish(root, previousFlag, "0", events);
        var comparison = compareS2Return(run, 3, 3);
        assertTrue(comparison.hasErrorInField("run_boundary.emeralds.recorded_outcome_available"));
    }

    @ParameterizedTest
    @CsvSource({"18, 2", "0, 3"})
    void s2ReturnChecksBothTheObservedRingShortfallAndTheLiveBank(
            String ringsToGo, int after, @TempDir Path root) throws IOException {
        var run = writeS2Finish(root, "0", ringsToGo, 1);
        var correct = compareS2Return(run, after, after);
        assertFalse(correct.hasError(), correct.divergentFields()::toString);
        int wrong = after == 2 ? 3 : 2;
        assertTrue(compareS2Return(run, wrong, wrong)
                .hasErrorInField("run_boundary.emeralds.recorded_progression"));
        assertTrue(compareS2Return(run, after, wrong)
                .hasErrorInField("run_boundary.emeralds.live"));
    }

    private static Path writeS2Finish(Path root, String previousFlag, String ringsToGo, int events)
            throws IOException {
        var run = TraceV5RunFixture.writeS2SpecialStageRun(root);
        // The observed row is a lag frame after the logical finish.
        Path physics = run.resolve("ss/physics.csv");
        var rows = Files.readAllLines(physics);
        var columns = List.of(rows.getFirst().split(","));
        var previous = rows.get(1).split(",");
        previous[columns.indexOf("check_rings_flag")] = previousFlag;
        rows.set(1, String.join(",", previous));
        var observed = rows.getLast().split(",");
        observed[columns.indexOf("lag")] = "1";
        observed[columns.indexOf("check_rings_flag")] = "ff";
        observed[columns.indexOf("rings_togo_bcd")] = ringsToGo;
        rows.set(2, String.join(",", observed));
        Files.write(physics, rows);
        Files.writeString(run.resolve("ss/aux_state.jsonl"), """
                {"frame":0,"observed_frame":1,"type":"stage_finished","check_rings_flag":"0xff"}
                """.repeat(events), StandardOpenOption.APPEND);
        return run;
    }

    private static FrameComparison compareS2Return(Path run, int after, int live) throws IOException {
        var manifest = TraceRunManifest.load(run.resolve("run_manifest.json"));
        var interior = TraceRunReplayWalker.planDescriptors(manifest, run).get(1);
        var expected = expected(transition("starpost_special", 320, 170, null, 50, 2, null),
                stageExit(0, after), level(0, 1), level(0, 1), frame(320, 173), 0);
        var actual = new ActualBoundary(320, 173, 0, 0, 0, 0, live, true, ROW_ZERO_RUN);
        return TraceRunBoundaryComparator.compare(200, expected, actual, interior);
    }

    @Test
    void recordedS3kLossExpectsTheChaosBankToStayUnchanged() throws IOException {
        assertRecordedS3kReturn("ss_5", 4, 4, false);
        assertRecordedS3kReturn("ss_5", 4, 5, true);
    }

    @Test
    void recordedS3kClearRequiresAChaosAwardBeforeTheBankIsFull() throws IOException {
        assertRecordedS3kReturn("ss_6", 4, 5, false);
        assertRecordedS3kReturn("ss_6", 4, 4, true);
    }

    @Test
    void recordedS3kSuperClearKeepsTheFullChaosBank() throws IOException {
        assertRecordedS3kReturn("ss_11", 7, 7, false);
    }

    private static void assertRecordedS3kReturn(
            String directory, int before, int after, boolean hasError) throws IOException {
        Path segmentDir = Path.of("src/test/resources/traces/s3k/runs",
                "s3k-tails-full-chain-all-emeralds", directory);
        TraceMetadata metadata = TraceMetadata.load(segmentDir.resolve("metadata.json"));
        var stage = new TraceRunManifest.Segment(
                directory, "special_stage", metadata.traceProfile(), 0, 0,
                0, 0, metadata.specialStageIndex(), null);
        ExpectedBoundary expected = expected(
                transition("giant_ring", 800, 300, null, 20, before, null),
                stageExit(0, after), level(1, 1), level(1, 1), frame(800, 300), 1);
        var interior = new TraceRunSegmentDescriptor(
                stage, segmentDir, metadata, 0, null, List.of(), new BitSet(),
                HardwareTimingSchedule.empty(), List.of(), expected.entry(), expected.exit(),
                0, TraceRunReplayWalker.SegmentExecutionPolicy.SPECIAL_LOCAL);
        var actual = new ActualBoundary(800, 300, 0, 1, 0, 0, after, false, ROW_ZERO_RUN);
        FrameComparison comparison = TraceRunBoundaryComparator.compare(200, expected, actual, interior);
        assertTrue(comparison.fields().containsKey("run_boundary.emeralds.recorded_progression"));
        assertFalse(comparison.fields().containsKey("run_boundary.emeralds.live"));
        var wrongLiveCount = new ActualBoundary(800, 300, 0, 1, 0, 0, after - 1, true, ROW_ZERO_RUN);
        var live = TraceRunBoundaryComparator.compare(200, expected, wrongLiveCount, interior);
        assertTrue(live.hasErrorInField("run_boundary.emeralds.live"));
        assertEquals(hasError, live.hasErrorInField("run_boundary.emeralds.recorded_progression"));
        if (hasError) {
            assertTrue(comparison.hasErrorInField("run_boundary.emeralds.recorded_progression"));
        } else {
            assertFalse(comparison.hasError(), comparison.divergentFields()::toString);
        }
    }

    @Test
    void sanctuaryReturnVerifiesSuperAwardAndPreservesRecordedChaosBank() {
        var entry = transition("giant_ring", 320, 170, null, 42, 7, null);
        var actual = new ActualBoundary(320, 173, 0, 0, 0, 0, 0, false, ROW_ZERO_RUN);
        var correct = new ExpectedBoundary(entry, stageExit(0, 7), level(23, 2), level(7, 1),
                frame(320, 173), 7, ARM_X, ARM_Y, null, new RecordedSuperEmeraldReward(0, 1));
        var wrongBank = new ExpectedBoundary(entry, stageExit(0, 8), level(23, 2), level(7, 1),
                frame(320, 173), 7, ARM_X, ARM_Y, null, new RecordedSuperEmeraldReward(0, 0));

        assertFalse(TraceRunBoundaryComparator.compare(200, correct, actual).hasError());
        var mismatch = TraceRunBoundaryComparator.compare(200, wrongBank, actual);
        assertTrue(mismatch.hasErrorInField("run_boundary.emeralds.recorded_progression"));
        assertTrue(mismatch.hasErrorInField("run_boundary.emeralds.recorded_chaos_carry"));
    }

    @Test
    void boundarySampledOnTheArmFrameComparesTheRecordedArmFramePosition() {
        // Same expectation record; only the number of destination rows the
        // engine has run differs. On the arm frame the recorded row 0 has not
        // happened yet, so comparing against it is a phase error, not a
        // physics one.
        ExpectedBoundary expected = expected(
                transition("giant_ring", 800, 300, null, 20, 6, null),
                stageExit(33, 7),
                level(2, 1), level(2, 1), frame(801, 302), 2);
        ActualBoundary onArmFrame = new ActualBoundary(
                ARM_X, ARM_Y, 0, 99, 99, 33, 7, true, ARM_FRAME);
        ActualBoundary onRowZero = new ActualBoundary(
                801, 302, 0, 99, 99, 33, 7, true, ROW_ZERO_RUN);

        assertFalse(TraceRunBoundaryComparator.compare(500, expected, onArmFrame)
                .hasErrorInField("run_boundary.position.x"));
        assertFalse(TraceRunBoundaryComparator.compare(500, expected, onArmFrame)
                .hasErrorInField("run_boundary.position.y"));
        assertFalse(TraceRunBoundaryComparator.compare(500, expected, onRowZero)
                .hasErrorInField("run_boundary.position.x"));
        // The two samples are genuinely different values, so each still fails
        // against the other's frame.
        assertTrue(TraceRunBoundaryComparator.compare(500, expected,
                new ActualBoundary(ARM_X, ARM_Y, 0, 99, 99, 33, 7, true,
                        ROW_ZERO_RUN))
                .hasErrorInField("run_boundary.position.x"));
        assertTrue(TraceRunBoundaryComparator.compare(500, expected,
                new ActualBoundary(801, 302, 0, 99, 99, 33, 7, true, ARM_FRAME))
                .hasErrorInField("run_boundary.position.x"));
    }

    private static ExpectedBoundary expected(
            TraceRunManifest.Transition entry,
            TraceRunManifest.Transition exit,
            TraceRunManifest.Segment preEntry,
            TraceRunManifest.Segment returned,
            TraceFrame returnFrameZero,
            int resolvedReturnZone) {
        return new ExpectedBoundary(entry, exit, preEntry, returned,
                returnFrameZero, resolvedReturnZone, ARM_X, ARM_Y, null, null);
    }

    private static TraceRunManifest.Transition transition(
            String kind, Integer savedX, Integer savedY,
            Integer checkpoint, Integer ringsBefore,
            Integer emeraldsBefore, Integer emeraldsAfter) {
        return new TraceRunManifest.Transition(
                0, 1, kind, 100, 1, savedX, savedY, checkpoint,
                ringsBefore, null, emeraldsBefore, emeraldsAfter);
    }

    private static TraceRunManifest.Transition stageExit(
            Integer ringsAfter, Integer emeraldsAfter) {
        return new TraceRunManifest.Transition(
                1, 2, "stage_exit", 200, null, null, null, null,
                null, ringsAfter, null, emeraldsAfter);
    }

    private static TraceRunManifest.Segment level(int zone, int act) {
        return new TraceRunManifest.Segment(
                "level-" + zone + "-" + act, "level", "gameplay_unlock",
                0, 1, zone, act, null, null);
    }

    private static TraceFrame frame(int x, int y) {
        return TraceFrame.of(0, 0, (short) x, (short) y,
                (short) 0, (short) 0, (short) 0,
                (byte) 0, false, false, 0);
    }
}
