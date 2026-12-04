package com.openggf.platform;

import com.openggf.platform.desktop.DesktopRuntimeMemory;

/** Optional VM counters used by the debug overlays. */
public interface RuntimeMemory {
    default long heapUsed() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    default long heapMax() { return Runtime.getRuntime().maxMemory(); }
    default long gcCount() { return 0; }
    default long gcTimeMs() { return 0; }
    default long threadAllocatedBytes() { return 0; }

    static RuntimeMemory create() {
        try {
            return new DesktopRuntimeMemory();
        } catch (LinkageError unavailable) {
            return new RuntimeMemory() { };
        }
    }
}
