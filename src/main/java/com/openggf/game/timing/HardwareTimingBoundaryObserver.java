package com.openggf.game.timing;

/** Session-owned notification emitted after a production hardware service boundary. */
@FunctionalInterface
public interface HardwareTimingBoundaryObserver {
    HardwareTimingBoundaryObserver NO_OP = boundary -> {
    };

    void onBoundary(HardwareServiceBoundary boundary);

    /** Whether the next represented interrupt precedes this level loop's module step. */
    default boolean holdsOrdinaryLevelModuleStep() {
        return false;
    }
}
