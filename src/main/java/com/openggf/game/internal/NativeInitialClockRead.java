package com.openggf.game.internal;

import com.openggf.level.objects.ObjectInstance;

/**
 * An object whose first initial-pass callback reads V_int_run_count or the RNG.
 * A native load prepares that read as its own initial-object operation, after
 * an operation that ends at the reader's dispatch. A zero-routine interrupt the
 * ROM takes before the read is therefore serviced before it, never moved past
 * it. The trace recorder places the same boundary at the reader's dispatch.
 */
public interface NativeInitialClockRead extends ObjectInstance {
    /** Performs only the first callback's clock or RNG read. Idempotent. */
    void prepareInitialClockRead();
}
