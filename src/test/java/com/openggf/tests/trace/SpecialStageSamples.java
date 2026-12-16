package com.openggf.tests.trace;

import com.openggf.trace.FrameComparison;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Check the stage's own comparison window before counting rows shared
 * with dynamic art. A matching upload or exit flag cannot stand in for
 * the required stage sample, even at the right row.
 */
public final class SpecialStageSamples {
    private final String[] missing;
    private final int expected;
    private int seen;

    public SpecialStageSamples(int length, IntFunction<String> fieldAt) {
        missing = new String[length];
        Arrays.setAll(missing, fieldAt);
        int count = 0;
        for (String field : missing) if (field != null) count++;
        expected = count;
    }

    public void observe(FrameComparison comparison) {
        int row = comparison.frame();
        if (missing[row] != null && comparison.fields().containsKey(missing[row])) {
            missing[row] = null;
            seen++;
        }
    }

    public boolean complete() {
        return seen > 0 && seen == expected;
    }

    public void verify(List<FrameComparison> comparisons) {
        comparisons.forEach(this::observe);
        verify();
    }

    public void verify() {
        if (complete()) return;
        for (int row = 0; row < missing.length; row++) {
            if (missing[row] != null) {
                fail("Missing special-stage comparison of " + missing[row] + " at row " + row
                        + " (" + seen + " of " + expected + " state samples)");
            }
        }
        fail("Empty special-stage comparison window");
    }
}
