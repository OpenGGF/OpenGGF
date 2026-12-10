package com.openggf.trace;

import com.openggf.tests.trace.TraceV5TestFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestPartialObjectPassComparison {
    private static final String FIRST_OBSERVATION =
            """
            {"frame":2,"event":"partial_object_pass","partial_frame":1,"vint_return_pc":149344}
            """;
    private static final String SECOND_OBSERVATION =
            """
            {"frame":4,"event":"partial_object_pass","partial_frame":3,"vint_return_pc":149892}
            """;

    @TempDir
    Path fixture;

    @Test
    void usesCompletedGameplayAndKeepsRawTimingAndInput() throws IOException {
        TraceData trace = load(FIRST_OBSERVATION + SECOND_OBSERVATION);
        TraceFrame raw = trace.getFrame(1);
        TraceFrame completed = trace.getFrame(2);
        TraceFrame compared = comparison(trace);

        assertFalse(compare(compared, completed).hasError());
        assertEquals(completed.y(), compared.y());
        assertEquals(completed.cameraY(), compared.cameraY());
        assertEquals(completed.rings(), compared.rings());
        assertEquals(completed.sidekick(), compared.sidekick());
        assertEquals(raw.frame(), compared.frame());
        assertEquals(raw.input(), compared.input());
        assertEquals(raw.gameplayFrameCounter(), compared.gameplayFrameCounter());
        assertEquals(raw.vblankCounter(), compared.vblankCounter());
        assertEquals(raw.lagCounter(), compared.lagCounter());
        assertSame(raw, trace.getFrame(1));
        assertSame(completed, trace.getFrame(2));
        assertEquals(TraceExecutionPhase.FULL_LEVEL_FRAME,
                TraceReplayBootstrap.phaseForReplay(trace, trace.getFrame(0), raw));
        assertEquals(TraceExecutionPhase.VBLANK_ONLY,
                TraceReplayBootstrap.phaseForReplay(trace, raw, completed));
    }

    @Test
    void removingThePartialFlagLeavesAStrictGameplayMismatch() throws IOException {
        TraceData trace = load(SECOND_OBSERVATION);

        assertSame(trace.getFrame(1), comparison(trace));
        assertTrue(compare(comparison(trace), trace.getFrame(2)).hasErrorInField("y"));
    }

    @Test
    void rejectsAFlagOnTheCompletedRow() {
        String invalid = """
                {"frame":3,"event":"partial_object_pass","partial_frame":2,"vint_return_pc":149344}
                """;

        IOException failure = assertThrows(IOException.class, () -> load(invalid + SECOND_OBSERVATION));
        assertTrue(failure.getMessage().contains("invalid partial_object_pass at frame 3"));
    }

    @Test
    void rejectsAZeroRoutineReturnOutsideTheAuditedPass() {
        String invalid = FIRST_OBSERVATION.replace("149344", "25356");

        IOException failure = assertThrows(IOException.class, () -> load(invalid + SECOND_OBSERVATION));
        assertTrue(failure.getMessage().contains("invalid partial_object_pass at frame 2"));
    }

    @Test
    void rejectsAnEventWithoutItsV5Capability() {
        IOException failure = assertThrows(IOException.class, () -> load(FIRST_OBSERVATION, "[]"));
        assertTrue(failure.getMessage().contains("requires its metadata capability"));
    }

    @Test
    void rejectsASkippedPhysicalRowEvenWithTheExpectedLagAndLevelClock() {
        IOException failure = assertThrows(IOException.class,
                () -> load(FIRST_OBSERVATION, "[\"partial_object_pass\"]", 0x103));
        assertTrue(failure.getMessage().contains("invalid partial_object_pass at frame 2"));
    }

    private TraceData load(String observations) throws IOException {
        return load(observations, "[\"partial_object_pass\"]");
    }

    private TraceData load(String observations, String capabilities) throws IOException {
        return load(observations, capabilities, 0x102);
    }

    private TraceData load(String observations, String capabilities, int completedVint) throws IOException {
        Files.writeString(fixture.resolve("metadata.json"), """
                {"game":"s3k","zone":"test","zone_id":0,"act":1,"bk2_frame_offset":0,
                 "trace_frame_count":5,"trace_schema":5,"trace_profile":"complete_run",
                 "aux_schema_extras":%s}
                """.formatted(capabilities));
        Files.writeString(fixture.resolve("aux_state.jsonl"), observations);
        Files.writeString(fixture.resolve("physics.csv"), TraceV5TestFixture.LEVEL_HEADER + "\n"
                + row(0, 0, 0, 0x100)
                + row(1, 1, 0, 0x110)
                + row(2, 1, 1, 0x120, completedVint)
                + row(3, 2, 1, 0x130)
                + row(4, 2, 2, 0x140));
        return TraceData.load(fixture);
    }

    private static String row(int frame, int clock, int lag, int y) {
        return row(frame, clock, lag, y, 0x100 + frame);
    }

    private static String row(int frame, int clock, int lag, int y, int vint) {
        String[] fields = TraceV5TestFixture.levelRow(frame, 0x100, y).split(",");
        fields[1] = Integer.toHexString(frame);
        fields[3] = Integer.toHexString(y - 0x80);
        fields[4] = Integer.toHexString(frame);
        fields[5] = Integer.toHexString(clock);
        fields[6] = Integer.toHexString(vint);
        fields[7] = Integer.toHexString(lag);
        fields[25] = "1";
        fields[27] = Integer.toHexString(y + 0x20);
        return String.join(",", fields) + "\n";
    }

    private static TraceFrame comparison(TraceData trace) {
        return TraceReplayBootstrap.s3kFrameForGameplayComparison(trace, 1,
                trace.getFrame(0), trace.getFrame(1), TraceExecutionPhase.FULL_LEVEL_FRAME);
    }

    private static FrameComparison compare(TraceFrame expected, TraceFrame actual) {
        EngineDiagnostics diagnostics = EngineDiagnostics.formattedWithCameraAnimationAndRings(
                actual.cameraX(), actual.cameraY(), actual.animationId(), actual.mappingFrame(),
                actual.rings(), "");
        return new TraceBinder(ToleranceConfig.DEFAULT).compareFrame(expected,
                actual.x(), actual.y(), actual.xSpeed(), actual.ySpeed(), actual.gSpeed(),
                actual.angle(), actual.air(), actual.rolling(), actual.groundMode(),
                null, diagnostics, actual.sidekick());
    }
}
