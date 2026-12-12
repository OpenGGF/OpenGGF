package starpost.core;

/**
 * The day's light as two weights over the daylight palette: dusk (the sunset palette, also the
 * dawn glow) and night (the night palette). Weights move linearly between keyframes, read from
 * NightShade's per-season table, so the light changes a little every frame and never cuts:
 *
 * <pre>
 *   sunrise - 90   night 1             the last of the night (before 06:00 except in winter)
 *   sunrise        dusk 0.6            dawn glow at its peak
 *   sunrise + 90   neutral             midday light
 *   sunset - 120   neutral             the afternoon starts to warm
 *   sunset         dusk 0.5
 *   sunset + 35    dusk 1              the sunset at its peak, held ten minutes
 *   sunset + 45    dusk 1
 *   night + 30     night 1             night, deepened further by NightShade's shade
 * </pre>
 */
public final class Daylight {
    private static final float DAWN_GLOW = 0.6f;
    private static final float AFTERNOON = 0.5f;

    private Daylight() {
    }

    /** The sunset palette's weight (0 to 1) for a season at an exact clock minute. */
    public static float dusk(int season, float minutes) {
        return weight(season, minutes, false);
    }

    /** The night palette's weight (0 to 1) for a season at an exact clock minute. */
    public static float night(int season, float minutes) {
        return weight(season, minutes, true);
    }

    public static float dusk(Calendar calendar) {
        return dusk(calendar.season(), calendar.exactMinutes());
    }

    public static float night(Calendar calendar) {
        return night(calendar.season(), calendar.exactMinutes());
    }

    /**
     * A minute where a season's light is exactly one palette: 0 midday, 1 the sunset's peak,
     * 2 full night (before the shade's deepest level matters).
     */
    public static int plateau(int season, int light) {
        return switch (light) {
            case 0 -> 12 * 60;
            case 1 -> NightShade.start(season, 0) + 40;
            default -> NightShade.start(season, 1) + 30;
        };
    }

    private static float weight(int season, float minutes, boolean night) {
        float rise = NightShade.sunrise(season), set = NightShade.start(season, 0), dark = NightShade.start(season, 1);
        float[] at = {rise - 90, rise, rise + 90, set - 120, set, set + 35, set + 45, dark + 30};
        float[] dusk = {0, DAWN_GLOW, 0, 0, AFTERNOON, 1, 1, 0};
        float[] nights = {1, 0, 0, 0, 0, 0, 0, 1};
        float[] values = night ? nights : dusk;
        if (minutes <= at[0]) {
            return values[0];
        }
        for (int i = 1; i < at.length; i++) {
            if (minutes <= at[i]) {
                float t = (minutes - at[i - 1]) / (at[i] - at[i - 1]);
                return values[i - 1] + (values[i] - values[i - 1]) * t;
            }
        }
        return values[values.length - 1];
    }
}
