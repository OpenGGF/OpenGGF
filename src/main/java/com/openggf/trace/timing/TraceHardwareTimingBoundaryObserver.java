package com.openggf.trace.timing;

import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareTimingBoundaryObserver;
import com.openggf.game.timing.HardwareWorkHandle;

import java.util.Objects;

/**
 * Stateless bridge between production service boundaries and the replay port.
 * The rewind-owned raw-frame latch remains inside the port.
 */
public final class TraceHardwareTimingBoundaryObserver
        implements HardwareTimingBoundaryObserver {
    private final HardwareTimingReplayPort replayPort;

    public TraceHardwareTimingBoundaryObserver(
            HardwareTimingReplayPort replayPort) {
        this.replayPort = Objects.requireNonNull(replayPort, "replayPort");
    }

    public void beginRawFrame(int rawFrame) {
        replayPort.beginRawFrame(rawFrame);
    }

    public void enterUnrepresentedGap() {
        replayPort.enterUnrepresentedGap();
    }

    @Override
    public boolean holdsOrdinaryLevelModuleStep() {
        return replayPort.holdsOrdinaryLevelModuleStep();
    }

    @Override
    public boolean resumeInterruptedChild(HardwareWorkHandle parent, HardwareWorkHandle child) {
        return replayPort.resumeInterruptedChild(parent, child);
    }

    /** Applies only a compiled completion on the latched suppressed row. */
    public boolean applySuppressedRowCompletion() {
        return replayPort.applySuppressedRowCompletion();
    }

    /** Adapter for the disc load continuation, whose first iteration owns its own service. */
    public HardwareTimingBoundaryObserver discWorkOnly() {
        return boundary -> {
            if (boundary.isDiscWork() && replayPort.discWorkDue()) {
                onBoundary(boundary);
            }
        };
    }

    @Override
    public void onBoundary(HardwareServiceBoundary boundary) {
        replayPort.apply(boundary);
    }
}
