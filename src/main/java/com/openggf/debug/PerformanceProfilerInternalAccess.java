package com.openggf.debug;

/** Internal bridge for host session lifecycles; keeps {@link PerformanceProfiler}'s Mod API surface unchanged. */
public final class PerformanceProfilerInternalAccess {
    private PerformanceProfilerInternalAccess() {
    }

    public static void releaseOwnerThread(PerformanceProfiler profiler) {
        profiler.releaseOwnerThread();
    }
}
