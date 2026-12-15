package com.openggf.tests.trace;

import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.timing.HardwareCompletionEdge;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.timing.HardwareTimingStreamLoader;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kHpzEntryArtHandoff {
    @Test
    void verifiesBothSubmissionsAgainstTheImmediateSuccessorInOrder() throws Exception {
        var run = Path.of("src/test/resources/traces/s3k/runs/s3k-knuckles-complete-superemeralds");
        var source = run.resolve("mhz_2");
        var expected = S3kHpzEntryArtHandoff.expected(source, TraceMetadata.load(source.resolve("metadata.json")));
        assertEquals(List.of(456L, 457L), expected.stream().map(e -> e.ordinal()).toList());

        var successor = run.resolve("dez23_2");
        var timing = HardwareTimingStreamLoader.load(successor, TraceMetadata.load(successor.resolve("metadata.json")));
        var modules = timing.edges().stream().filter(e -> e.kind() == HardwareWorkKind.KOS_MODULE_QUEUE).toList();
        assertEquals(expected, S3kHpzEntryArtHandoff.expected(timing));
        HardwareCompletionEdge first = modules.getFirst(), second = modules.getLast();
        assertTrue(S3kHpzEntryArtHandoff.expected(new HardwareTimingSchedule(List.of(first))).isEmpty());
        for (var wrong : List.of(
                new HardwareCompletionEdge(second.rawFrame(), second.boundary(), second.kind(),
                        second.ordinal() + 1, second.submissionFingerprint()),
                new HardwareCompletionEdge(second.rawFrame(), second.boundary(), second.kind(),
                        second.ordinal(), first.submissionFingerprint()))) {
            assertTrue(S3kHpzEntryArtHandoff.expected(new HardwareTimingSchedule(List.of(first, wrong))).isEmpty());
        }
    }
}
