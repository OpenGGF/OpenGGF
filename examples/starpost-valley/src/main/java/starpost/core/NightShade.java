package starpost.core;

/**
 * How dark the night is, by season and clock. The shade rises through four strengths (alpha 0, 64,
 * 104 and 144 of 255) as the night deepens. Winter nights fall earliest, then autumn; spring and
 * summer fall later, and a short summer night never reaches the darkest strength. Each rise is a
 * half-hour ramp, not a step. The day starts lit at 06:00 and ends at 02:00, so there is no dawn.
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
     * The schedule: the clock minute a season's rise begins (rise 1 to 64, 2 to 104, 3 to 144).
     * Mod code may hold no static arrays, so the table is a switch.
     */
    public static int start(int season, int rise) {
        return switch (season) {
            //                               to 64        to 104            to 144
            case Calendar.SPRING -> pick(rise, 19 * 60,   20 * 60 + 30,     23 * 60);
            case Calendar.SUMMER -> pick(rise, 20 * 60,   22 * 60,          NEVER);
            case Calendar.FALL -> pick(rise,   18 * 60,   19 * 60 + 30,     21 * 60 + 30);
            default -> pick(rise,              17 * 60,   18 * 60 + 30,     20 * 60);  // winter
        };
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

    private static int pick(int rise, int first, int second, int third) {
        return rise == 1 ? first : rise == 2 ? second : third;
    }
}
