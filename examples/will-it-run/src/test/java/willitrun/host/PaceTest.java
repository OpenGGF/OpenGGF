// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import willitrun.core.Fixed;

class PaceTest {
    private final Pace pace = new Pace();
    private long now;

    private void watch(int updates, long nanos) {
        for (int i = 0; i < updates; i++) pace.watch(now += nanos);
    }

    private int tics(int updates) {
        int tics = 0;
        for (int i = 0; i < updates; i++) if (pace.tic()) tics++;
        return tics;
    }

    @Test
    void thirtyFiveTicsInSixtyUpdatesEvenlySpread() {
        double worst = 0;
        int tics = 0;
        for (int i = 1; i <= 600; i++) {
            if (pace.tic()) tics++;
            // What is drawn moves on by the same amount in every update.
            worst = Math.max(worst, Math.abs(tics + pace.frac() / (double) Fixed.FRACUNIT - i * 35 / 60.0));
            assertTrue(pace.frac() >= 0 && pace.frac() < Fixed.FRACUNIT);
        }
        assertEquals(350, tics);
        assertEquals(0, worst, 1e-4);
        assertEquals(800, pace.samples());
    }

    @Test
    void aPalRegionIsNoticedWithinAboutASecond() {
        watch(51, 20_000_000);
        assertEquals(960, pace.samples());
        assertEquals(35, tics(50), 1);
        assertEquals(350, tics(500));
    }

    @Test
    void aSlowMomentDoesNotChangeTheRate() {
        watch(200, 16_666_667);
        watch(101, 20_000_000);
        assertEquals(800, pace.samples());
        watch(100, 16_666_667);
        // Changing the region while the mod is open does.
        watch(201, 20_000_000);
        assertEquals(960, pace.samples());
    }

    @Test
    void aFastTestRunKeepsTheUsualRate() {
        watch(1000, 40_000);
        assertEquals(800, pace.samples());
    }
}
