package starpost.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import starpost.art.Tone;

/** The valley's light: seasonal schedule, shade tiers, and no cuts anywhere in the day. */
class DaylightTest {
    private static final int SPRING = Calendar.SPRING, SUMMER = Calendar.SUMMER, FALL = Calendar.FALL, WINTER = Calendar.WINTER;

    @Test
    void nightShadeRisesThroughSeasonalTiers() {
        assertEquals(0, NightShade.alpha(WINTER, 17 * 60));
        assertEquals(32, NightShade.alpha(WINTER, 17 * 60 + 15), "ramps, not steps");
        assertEquals(64, NightShade.alpha(WINTER, 17 * 60 + 30));
        assertEquals(104, NightShade.alpha(WINTER, 19 * 60));
        assertEquals(144, NightShade.alpha(WINTER, 20 * 60 + 30));
        int summerMax = 0;
        for (int m = 6 * 60; m <= 26 * 60; m++) {
            int w = NightShade.alpha(WINTER, m), f = NightShade.alpha(FALL, m);
            int sp = NightShade.alpha(SPRING, m), su = NightShade.alpha(SUMMER, m);
            assertTrue(w >= f && f >= sp && sp >= su, "nightfall order winter, fall, spring, summer at " + m);
            summerMax = Math.max(summerMax, su);
        }
        assertEquals(104, summerMax, "a short summer night never reaches the darkest strength");
    }

    /**
     * At 42 frames a game minute, 06:00 to 02:00 in every season: no palette colour moves more
     * than one Mega Drive level between frames, and the weights and shade move smoothly. The old
     * day-to-sunset switch would fail the same check.
     */
    @Test
    void lightingIsContinuousAcrossTheWholeDay() {
        int[] colours = {0xFF2449FF, 0xFF6D92FF, 0xFFB6DBFF, 0xFFFFFFFF, 0xFF24B600, 0xFF006D00,
            0xFFB66D24, 0xFF6D2400, 0xFF0049DB};
        for (int season = 0; season < 4; season++) {
            int[] previous = null;
            int previousShade = -1;
            float previousDusk = -1, previousNight = -1;
            for (int frame = 0; frame <= (26 * 60 - 6 * 60) * 42; frame++) {
                float minute = 6 * 60 + frame / 42f;
                float d = Daylight.dusk(season, minute), n = Daylight.night(season, minute);
                assertTrue(d >= 0 && n >= 0 && d + n <= 1.0001f, "weights at " + minute);
                if (previousDusk >= 0) {
                    assertTrue(Math.abs(d - previousDusk) < 0.002f && Math.abs(n - previousNight) < 0.002f,
                        "weights jump at " + season + ":" + minute);
                }
                int[] now = new int[colours.length];
                for (int c = 0; c < colours.length; c++) {
                    now[c] = Tone.lit(colours[c], d, n, false);
                }
                if (previous != null) {
                    for (int c = 0; c < colours.length; c++) {
                        for (int shift = 0; shift <= 16; shift += 8) {
                            int step = Math.abs((now[c] >>> shift & 255) - (previous[c] >>> shift & 255));
                            assertTrue(step <= 0x25, "colour " + Integer.toHexString(colours[c]) + " jumps " + step
                                + " at season " + season + " minute " + minute);
                        }
                    }
                }
                int shade = NightShade.alpha(season, minute);
                if (previousShade >= 0) {
                    assertTrue(Math.abs(shade - previousShade) <= 1, "shade jumps at " + season + ":" + minute);
                }
                previous = now;
                previousShade = shade;
                previousDusk = d;
                previousNight = n;
            }
        }
        int oldModelJump = 0;
        for (int c : colours) {
            oldModelJump = Math.max(oldModelJump, Math.abs((Tone.sky(c, 1) & 255) - (c & 255)));
        }
        assertTrue(oldModelJump > 0x25, "a day-to-sunset cut moves a colour by more than one level");
        assertEquals(0f, Daylight.dusk(SPRING, 12 * 60f));
        assertEquals(0f, Daylight.night(SPRING, 12 * 60f));
        assertEquals(1f, Daylight.night(WINTER, 25 * 60f), "winter's small hours are full night");
    }
}
