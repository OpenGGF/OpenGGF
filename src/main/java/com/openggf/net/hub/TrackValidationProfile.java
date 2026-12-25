package com.openggf.net.hub;

/** ROM-free numeric metadata for hub-side stream sanity checks. */
@com.openggf.game.ModApi
public record TrackValidationProfile(int levelWidthPx, int levelHeightPx,
                                     int maxSpeedPxPerFrame, int maxFramesPerSecond,
                                     int wrapWidthPx, int wrapHeightPx, int lapCount, int maxSwapSources) {
    public TrackValidationProfile(int levelWidthPx, int levelHeightPx, int maxSpeedPxPerFrame, int maxFramesPerSecond) {
        this(levelWidthPx, levelHeightPx, maxSpeedPxPerFrame, maxFramesPerSecond, 0, 0, 0, 0);
    }
    /** Hosted arena lap totals reach nine (ArenaOptions.MAX_LAPS); the net stack stays engine-free. */
    public static final int MAX_LAP_COUNT = 9;
    public static final int GLOBAL_SPEED_CEILING_PX_PER_FRAME = 32;
    public static final int FRAME_RATE_CAP = 60;
    public static final int BOUNDS_MARGIN_PX = 64;

    /**
     * The swap-request cap for a race of {@code laps} laps. A lapped profile's cap counts its
     * sources once per lap plus the start ({@code sources * (lapCount + 1)}), so a room's own lap
     * total rescales it; an act's cap is its own.
     */
    public int maxSwapSourcesFor(int laps) {
        if (lapCount == 0) return maxSwapSources;
        return maxSwapSources / (lapCount + 1) * (Math.clamp(laps, 0, MAX_LAP_COUNT) + 1);
    }

    public TrackValidationProfile {
        if (levelWidthPx < 0 || levelHeightPx < 0 || maxSpeedPxPerFrame < 1
                || maxFramesPerSecond < 1 || wrapWidthPx < 0 || wrapHeightPx < 0
                || lapCount < 0 || lapCount > MAX_LAP_COUNT || maxSwapSources < 0) {
            throw new IllegalArgumentException("invalid track validation profile");
        }
    }
}
