package eggsky.space;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The pulse drive engages once per held boost; an empty drive does not stutter back on. */
class PulseDriveTest {
    @Test void anEmptyDriveWaitsForBoostToBeReleased() {
        SpaceMode mode = new SpaceMode(SpaceMode.ARRIVE_LAUNCH, 0);
        float pulse = 10;
        boolean pulsing = false;
        int ignitions = 0;
        // Boost held for twenty seconds, draining 0.1 a tick while pulsing and recharging 0.06 otherwise,
        // as SpaceMode does. The capture showed ignition replayed every 32 ticks once the gauge emptied.
        for (int held = 1; held <= 1200; held++) {
            boolean want = mode.pulseWanted(held, pulse);
            if (want && !pulsing) {
                ignitions++;
            }
            pulsing = want;
            pulse = pulsing ? Math.max(0, pulse - 0.1f) : Math.min(100, pulse + 0.06f);
        }
        assertEquals(1, ignitions);
        assertFalse(mode.pulseWanted(0, pulse), "released");
        for (int held = 1; held <= 40; held++) {
            pulsing = mode.pulseWanted(held, pulse);
        }
        assertTrue(pulsing, "a fresh hold engages the recharged drive again");
    }
}
