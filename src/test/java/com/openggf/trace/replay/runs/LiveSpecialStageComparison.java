package com.openggf.trace.replay.runs;

import com.openggf.game.SpecialStageProvider;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageProvider;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageTraceData;
import com.openggf.game.sonic2.Sonic2SpecialStageProvider;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageTraceData;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.tests.trace.SpecialStageSamples;
import com.openggf.tests.trace.TraceFleetCoverage;
import com.openggf.tests.trace.s1.AbstractS1SpecialStageTraceReplayTest;
import com.openggf.tests.trace.s2.AbstractS2SpecialStageTraceReplayTest.GameplayWindow;
import com.openggf.tests.trace.s3k.AbstractS3kSpecialStageTraceReplayTest;
import com.openggf.trace.FieldComparison;
import com.openggf.trace.FrameComparison;
import com.openggf.trace.Severity;
import com.openggf.trace.SpecialStageRunObjectsPassBinder;
import com.openggf.trace.SpecialStageTraceData;

import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares the active chain's live special stage using the standalone field
 * rules. The row driver still owns input, timing and the single engine step.
 * Bind the provider before that step because the terminal pass can leave
 * gameplay. Keep only coverage bits and the first difference across rows.
 */
public final class LiveSpecialStageComparison {
    @FunctionalInterface
    private interface Observer {
        Runnable afterStep(int row, SpecialStageProvider provider, int completedPasses);
    }

    private static final Runnable NO_SAMPLE = () -> {};
    private final Observer observer;
    private final BitSet sampled = new BitSet();
    private SpecialStageSamples required;
    private int errors;
    private String firstError;
    private int steps;
    private boolean terminalChecked;

    public LiveSpecialStageComparison(TraceRunSpecialStageRows rows, SpecialStageRunObjectsPassBinder binder) {
        observer = switch (rows) {
            case TraceRunSpecialStageRows.S1Rows maze -> maze(maze.comparisonTrace());
            case TraceRunSpecialStageRows.S2Rows pipe -> pipe(pipe.comparisonTrace(), binder, rows.passPacedFromRow());
            case TraceRunSpecialStageRows.BlueSphereRows spheres -> spheres(spheres.comparisonTrace());
        };
    }

    public Runnable prepareComparison(int row, SpecialStageProvider provider, int completedPasses) {
        return observer.afterStep(row, provider, completedPasses);
    }

    private Observer maze(Sonic1SpecialStageTraceData trace) {
        required = AbstractS1SpecialStageTraceReplayTest.requiredSamples(trace);
        return (row, provider, passes) -> {
            if (trace.getFrame(row).lag()) return NO_SAMPLE;
            var manager = ((Sonic1SpecialStageProvider) provider).getManager();
            return () -> {
                var state = manager.captureComparisonState();
                terminalChecked = state.finished() || state.exitTriggered();
                compare(AbstractS1SpecialStageTraceReplayTest.compareGameplay(trace, row, state));
            };
        };
    }

    private Observer pipe(SpecialStageTraceData trace, SpecialStageRunObjectsPassBinder binder, int pacingStart) {
        var window = new GameplayWindow(trace, pacingStart);
        required = window.requiredSamples();
        int terminal = trace.stageFinishedObservedFrame().orElseThrow();
        int logical = trace.stageFinishedFrame().orElseThrow();
        assertTrue(terminal > logical && terminal < trace.frameCount(), "Missing terminal pass observation");
        return (row, provider, passes) -> {
            if (row > terminal || row < window.visibleFrom()) return NO_SAMPLE;
            var manager = ((Sonic2SpecialStageProvider) provider).getManager();
            return () -> {
                var state = manager.captureComparisonState();
                if (row == terminal) {
                    assertEquals(1, passes, "Expected one terminal pass");
                    assertFalse(binder.hasRemaining(), "Outstanding passes after stage exit");
                    compare(window.compareTerminal(row, binder, state));
                } else if (row < logical && !trace.getFrame(row).lag()) {
                    compare(window.compare(row, binder, state));
                }
                if (state.finished() != (row == terminal)) {
                    mismatch(row, "finished", row == terminal, state.finished());
                }
                terminalChecked = state.finished();
            };
        };
    }

    private Observer spheres(S3kSpecialStageTraceData trace) {
        required = AbstractS3kSpecialStageTraceReplayTest.requiredSamples(trace);
        int first = trace.firstInteractiveFrame();
        // Run captures can close on the last contact, before the exit spin.
        // In that case any finished sample here is early. The return boundary
        // checks the actual outcome after the interstitial movie rows.
        var finish = AbstractS3kSpecialStageTraceReplayTest.exitSpinCompletionFrame(trace);
        return (row, provider, passes) -> {
            if (row < first || trace.getFrame(row).lag()) return NO_SAMPLE;
            var manager = ((Sonic3kSpecialStageProvider) provider).getManager();
            boolean split = trace.splitsFlyawaySample(row);
            int timerBefore = split ? manager.captureComparisonState().clearTimer() : 0;
            return () -> {
                var state = manager.captureComparisonState();
                boolean expectedFinished = finish.isPresent() && row >= finish.getAsInt();
                if (state.finished() != expectedFinished) {
                    mismatch(row, "finished", expectedFinished, state.finished());
                }
                terminalChecked = row + 1 == trace.frameCount() || split && row + 2 == trace.frameCount();
                compare(AbstractS3kSpecialStageTraceReplayTest.compareSample(row, trace.getFrame(row),
                        state, ++steps, split ? timerBefore : state.clearTimer()));
                if (split) {
                    compare(AbstractS3kSpecialStageTraceReplayTest.compareSample(row + 1, trace.getFrame(row + 1),
                            state, steps, state.clearTimer()));
                }
            };
        };
    }

    private void compare(FrameComparison comparison) {
        required.observe(comparison);
        if (!comparison.fields().isEmpty()) sampled.set(comparison.frame());
        for (FieldComparison field : comparison.fields().values()) {
            if (field.severity() == Severity.ERROR) {
                mismatch(comparison.frame(), field.fieldName(), field.expected(), field.actual());
            }
        }
    }

    private void mismatch(int row, String name, Object expected, Object actual) {
        if (errors++ == 0) firstError = "row " + row + " " + name + " expected " + expected + " got " + actual;
    }

    public void verify(Path directory, List<FrameComparison> art, boolean fullRun) throws IOException {
        boolean complete = terminalChecked && required.complete();
        // Dynamic art also compares lag, setup and results rows. Overlap
        // with gameplay counts once. The art report owns its own errors.
        for (var comparison : art) {
            if (!comparison.fields().isEmpty()) sampled.set(comparison.frame());
        }
        if (fullRun) TraceFleetCoverage.record(directory, "special", sampled.cardinality(), complete, errors);
        assertEquals(0, errors, () -> directory + " " + firstError);
        required.verify();
        assertTrue(terminalChecked, () -> "Missing terminal sample in " + directory);
    }
}
