package com.openggf.game.timing;

/** Session-owned notification emitted after a production hardware service boundary. */
@FunctionalInterface
public interface HardwareTimingBoundaryObserver {
    HardwareTimingBoundaryObserver NO_OP = boundary -> {
    };

    void onBoundary(HardwareServiceBoundary boundary);

    /** Offer only the final child an existing parent is waiting to claim this iteration. */
    default boolean resumeInterruptedChild(HardwareWorkHandle parent, HardwareWorkHandle child) {
        return false;
    }

    /** Whether the next represented interrupt precedes this level loop's module step. */
    default boolean holdsOrdinaryLevelModuleStep() {
        return false;
    }
}
