package com.openggf.tests.trace;

import com.openggf.trace.FrameComparison;
import com.openggf.trace.Severity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.openggf.tests.trace.TraceFieldComparisons.cmp;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSpecialStageSamples {
    @Test
    void matchingArtAndRepeatedSamplesCannotCoverAnOmittedStateComparison() {
        var samples = new SpecialStageSamples(3, row -> row == 0 ? null : "current_segment");
        var field = cmp("current_segment", "1", "1", Severity.ERROR);
        var first = new FrameComparison(1, Map.of(field.fieldName(), field));
        var art = cmp("dynamic_art.frame", "2", "2", Severity.ERROR);
        var second = new FrameComparison(2, Map.of(art.fieldName(), art));

        var failure = assertThrows(AssertionError.class, () -> samples.verify(List.of(first, first, second)));
        assertTrue(failure.getMessage().contains("current_segment at row 2"));
        samples.observe(new FrameComparison(2, Map.of(field.fieldName(), field)));
        assertDoesNotThrow(() -> samples.verify());
    }
}
