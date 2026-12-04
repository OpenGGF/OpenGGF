package com.openggf.platform.desktop;

import com.openggf.platform.RuntimeMemory;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.MemoryMXBean;
import java.util.List;

public final class DesktopRuntimeMemory implements RuntimeMemory {
    private final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private final long threadId = Thread.currentThread().getId();
    private final com.sun.management.ThreadMXBean thread =
            ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean hotspot
                    ? hotspot : null;

    @Override public long heapUsed() { return memory.getHeapMemoryUsage().getUsed(); }

    @Override public long heapMax() {
        MemoryUsage heap = memory.getHeapMemoryUsage();
        return heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
    }

    @Override public long gcCount() {
        long total = 0;
        for (var collector : collectors) total += Math.max(0, collector.getCollectionCount());
        return total;
    }

    @Override public long gcTimeMs() {
        long total = 0;
        for (var collector : collectors) total += Math.max(0, collector.getCollectionTime());
        return total;
    }

    @Override public long threadAllocatedBytes() {
        if (thread == null) return 0;
        try {
            return thread.getThreadAllocatedBytes(threadId);
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }
}
