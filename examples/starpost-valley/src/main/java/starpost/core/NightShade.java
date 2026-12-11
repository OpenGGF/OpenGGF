package starpost.core;

/**
 * When evening comes and how dark the night is, by season and clock. Sunset brings the dusk
 * palette; the night palette arrives with the first rise of the shade, which then climbs through
 * four strengths (alpha 0, 64, 104 and 144 of 255) as the night deepens. Winter evenings come
 * earliest, then autumn; spring and summer come later, and a short summer night never reaches the
 * darkest strength. Each rise is a half-hour ramp, not a step. The day starts lit at 06:00 and
 * ends at 02:00, so there is no dawn.
 */
public final class NightShade {
    /** Game minutes each rise takes to reach its strength. */
    public static final int RAMP = 30;
    /** Rises past the first strength (0): to 64, 104 and 144. */
    public static final int RISES = 3;
    private static final int NEVER = Integer.MAX_VALUE;

    private NightShade() {
    }

    /** The shade strength after a number of rises: 0, 64, 104 or 144 of 255. */
    public static int level(int rises) {
        return switch (rises) {
            case 0 -> 0;
            case 1 -> 64;
            case 2 -> 104;
            default -> 144;
        };
    }

    /**
     * The schedule: the clock minute a season's step begins. Step 0 is sunset (the dusk palette);
     * steps 1 to 3 are the shade's rises to 64 (with the night palette), 104 and 144.
     * Mod code may hold no static arrays, so the table is a switch.
     */
    public static int start(int season, int step) {
        return switch (season) {
            //                               sunset     night, to 64  to 104         to 144
            case Calendar.SPRING -> pick(step, 18 * 60, 19 * 60,      20 * 60 + 30,  23 * 60);
            case Calendar.SUMMER -> pick(step, 19 * 60, 20 * 60,      22 * 60,       NEVER);
            case Calendar.FALL -> pick(step,   17 * 60, 18 * 60,      19 * 60 + 30,  21 * 60 + 30);
            default -> pick(step,              16 * 60, 17 * 60,      18 * 60 + 30,  20 * 60);  // winter
        };
    }

    /** The palette light for a season at a clock minute: 0 day, 1 dusk (from sunset), 2 night. */
    public static int light(int season, int minutes) {
        return minutes >= start(season, 1) ? 2 : minutes >= start(season, 0) ? 1 : 0;
    }

    /** The shade's alpha for a season at a clock minute (minutes run past 24:00 after midnight). */
    public static int alpha(int season, int minutes) {
        int shade = level(0);
        for (int rise = 1; rise <= RISES; rise++) {
            int begins = start(season, rise);
            if (begins == NEVER || minutes <= begins) {
                break;
            }
            int from = level(rise - 1), to = level(rise);
            shade = minutes >= begins + RAMP ? to : from + (to - from) * (minutes - begins) / RAMP;
        }
        return shade;
    }

    /** The current shade for a game's calendar. */
    public static int alpha(Calendar calendar) {
        return alpha(calendar.season(), calendar.minutes());
    }

    private static int pick(int step, int sunset, int first, int second, int third) {
        return switch (step) {
            case 0 -> sunset;
            case 1 -> first;
            case 2 -> second;
            default -> third;
        };
    }
}
