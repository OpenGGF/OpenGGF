package com.openggf.game.soniccd.zones;

import com.openggf.level.Level;
import com.openggf.level.animation.AnimatedPaletteManager;

import java.util.Arrays;

/** The stage signal adapter saves the cycle phase separately from the displayed colours. */
public abstract class CdPaletteCycle implements AnimatedPaletteManager {
    protected final Level level;
    protected final byte[] timers;
    protected final byte[] steps;

    protected CdPaletteCycle(Level level, int slots) {
        this.level = level;
        timers = new byte[slots];
        steps = new byte[slots];
    }

    /** Immutable copy of {@code palCycleTimers} and {@code palCycleSteps} ({@code Level/_Definitions.inc:319-320}). */
    public record RewindState(byte[] timers, byte[] steps) {
        public RewindState {
            timers = timers.clone();
            steps = steps.clone();
        }

        @Override
        public byte[] timers() {
            return timers.clone();
        }

        @Override
        public byte[] steps() {
            return steps.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof RewindState state
                    && Arrays.equals(timers, state.timers) && Arrays.equals(steps, state.steps);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(timers) + Arrays.hashCode(steps);
        }
    }

    /** Captures {@code palCycleTimers} and {@code palCycleSteps}. The palette adapter saves colors. */
    public final RewindState captureState() {
        return new RewindState(timers, steps);
    }

    /** Restores {@code palCycleTimers} and {@code palCycleSteps} without overwriting live palette colors or owners. */
    public final void restoreState(RewindState state) {
        System.arraycopy(state.timers, 0, timers, 0, timers.length);
        System.arraycopy(state.steps, 0, steps, 0, steps.length);
    }

    public final boolean ownsLevel(Level candidate) {
        return level == candidate;
    }
}
