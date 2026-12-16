package com.openggf.trace;

import java.util.BitSet;

/**
 * Count ordinary movement comparisons for one actor in one replay attempt.
 * Input is the stream of actual FrameComparison calls, before report grouping.
 * Origin: December 2026 release audit. Diagnostic only, outside the build.
 *
 * In a disposable checkout place this file beside FrameComparison.java.
 * Use one instance per fixture, invocation and exact actor prefix ("", "tails_",
 * "sidekick_", etc.). Pass each result to observe and print result() at the
 * end. See the release audit for the standalone, chain and CD call sites.
 * No states are filled in from adjacent rows or combined across calls.
 */
public final class MovementSampleAudit {
    private static final String[] FIELDS = {
            "x", "y", "x_speed", "y_speed", "g_speed", "angle", "air", "rolling",
            "x_sub", "y_sub"
    };
    private static final int ALL = (1 << FIELDS.length) - 1;
    private static final int WITHOUT_FRACTIONS = (1 << (FIELDS.length - 2)) - 1;

    public record Difference(int frame, String field, String expected, String actual) {}

    /**
     * The first four counts partition observed row IDs. A duplicate complete
     * comparison contributes one extra call. A differing complete row counts
     * once even when several fields or calls differ. Partial rows are never
     * evidence of equality. Absent movie inputs are outside these counts.
     */
    public record Result(int complete, int missingBothFractions, int otherPartial,
                         int noMovement, long extraCompleteCalls, int differingComplete,
                         Difference firstCompleteDifference) {}

    private final String[] names = new String[FIELDS.length];
    private final BitSet observed = new BitSet();
    private final BitSet partial = new BitSet();
    private final BitSet eight = new BitSet();
    private final BitSet complete = new BitSet();
    private final BitSet different = new BitSet();
    private long extra;
    private Difference first;

    public MovementSampleAudit(String prefix) {
        if (!prefix.isEmpty() && !prefix.endsWith("_")) {
            throw new IllegalArgumentException("Use the exact field prefix including its underscore");
        }
        for (int i = 0; i < names.length; i++) names[i] = prefix + FIELDS[i];
    }

    public void observe(FrameComparison row) {
        int frame = row.frame();
        if (frame < 0) return; // Bootstrap diagnostics have no movement row.
        observed.set(frame);
        int mask = 0;
        int mismatch = -1;
        for (int i = 0; i < names.length; i++) {
            FieldComparison field = row.fields().get(names[i]);
            if (field == null || field.expected() == null || field.actual() == null) continue;
            mask |= 1 << i;
            if (mismatch < 0 && (!field.expected().equals(field.actual())
                    || field.observedMismatch() || field.delta() != 0)) {
                mismatch = i;
            }
        }
        if (mask == ALL) {
            if (complete.get(frame)) extra++;
            complete.set(frame);
            if (mismatch >= 0) {
                different.set(frame);
                if (first == null || frame < first.frame()) {
                    String name = names[mismatch];
                    FieldComparison field = row.fields().get(name);
                    first = new Difference(frame, name, field.expected(), field.actual());
                }
            }
        } else if (mask == WITHOUT_FRACTIONS) {
            eight.set(frame);
        } else if (mask != 0) {
            partial.set(frame);
        }
    }

    public Result result() {
        BitSet classified = (BitSet) complete.clone();
        int full = classified.cardinality();
        classified.or(eight);
        int noFractions = classified.cardinality() - full;
        classified.or(partial);
        int some = classified.cardinality() - full - noFractions;
        return new Result(full, noFractions, some, observed.cardinality() - classified.cardinality(),
                extra, different.cardinality(), first);
    }
}
