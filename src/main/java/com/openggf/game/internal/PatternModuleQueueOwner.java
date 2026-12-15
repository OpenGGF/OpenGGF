package com.openggf.game.internal;

import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.game.timing.HardwareTimingBoundaryObserver;

/** Session injection for a native module owner that publishes pattern DMA. */
public interface PatternModuleQueueOwner {
    void bindPatternModuleQueue(KosinskiModuleQueue queue);

    /** Finish an interrupted transfer before the ordinary loop returns from its wait. */
    default void finishInterruptedDecompression(HardwareTimingBoundaryObserver observer) {
    }
}
