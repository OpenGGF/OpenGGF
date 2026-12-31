package com.openggf.graphics;

import com.openggf.level.Pattern;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

/**
 * Isolate atlas installation and reclamation from GL and level decoding.
 * Fixed synthetic workload, no game media or arguments. Reports CSV to stdout.
 * Origin: December 2026 level transition investigation. See the atlas measurements.
 */
final class AtlasCycle {
    public static void main(String[] args) {
        int n = 4096;
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isCurrentThreadCpuTimeSupported() || !bean.isThreadCpuTimeEnabled()
                || !bean.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Enable thread CPU time and allocation counters");
        }
        int base = PatternAtlasRange.OBJECTS.base();
        var atlas = new PatternAtlas(2048, 2048);
        var tile = new Pattern();
        tile.setPixel(0, 0, (byte) 7);
        for (int i = 0; i < 2048; i++) atlas.cachePatternHeadless(tile, i);
        int available = atlas.availableSlots();
        long hash = 0;
        System.out.println("iteration,reclaim_ns,reclaim_bytes,install_ns,install_bytes,hash");
        for (int trial = -100; trial < 120; trial++) {
            long before = bean.getCurrentThreadAllocatedBytes();
            long start = bean.getCurrentThreadCpuTime();
            for (int i = 0; i < n; i++) {
                var entry = atlas.cachePatternHeadless(tile, base + i);
                hash = hash * 31 + entry.slot();
            }
            for (int i = 0; i < n; i += 16) {
                if (!atlas.aliasEntry(base + n + i, base + i)) throw new AssertionError("missing alias");
            }
            long placed = bean.getCurrentThreadCpuTime() - start;
            long cost = bean.getCurrentThreadAllocatedBytes() - before;
            if (atlas.availableSlots() != available - n || atlas.scenePatternSample(base + n / 2) == null) {
                throw new AssertionError("unbalanced installation");
            }
            before = bean.getCurrentThreadAllocatedBytes();
            start = bean.getCurrentThreadCpuTime();
            atlas.reclaimLevelPatterns();
            long dropped = bean.getCurrentThreadCpuTime() - start;
            long freed = bean.getCurrentThreadAllocatedBytes() - before;
            if (atlas.availableSlots() != available || atlas.scenePatternSample(base + n / 2) != null) {
                throw new AssertionError("unbalanced reclamation");
            }
            if (trial >= 0) {
                System.out.println(trial + "," + dropped + "," + freed + "," + placed + "," + cost + "," + hash);
            }
        }
    }
}
