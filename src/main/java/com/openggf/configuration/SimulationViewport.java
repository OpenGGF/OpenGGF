package com.openggf.configuration;

/**
 * Resolves the viewport width the game simulation sees, as opposed to the display
 * width ({@link SonicConfiguration#SCREEN_WIDTH_PIXELS}) the renderer draws.
 *
 * <p>With a fixed aspect and {@link WidescreenDrawMode#EDGE} the two are equal.
 * {@link WidescreenDrawMode#NATIVE} and {@link WidescreenAspect#FILL_SCREEN}
 * keep the 320-pixel simulation window and draw an equal margin on each side.
 */
public final class SimulationViewport {
    public static final int NATIVE_WIDTH = 320;

    private SimulationViewport() { }

    /** The width camera, placement windows and on-screen tests must use. */
    public static int width(SonicConfigurationService config) {
        int display = config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        return width(display, config);
    }

    /** A device's shape must not change which objects run or how a recording plays. */
    public static int width(int display, SonicConfigurationService config) {
        if (WidescreenAspect.FILL_SCREEN.name().equalsIgnoreCase(config.getString(SonicConfiguration.DISPLAY_ASPECT))) {
            return width(display, WidescreenDrawMode.NATIVE);
        }
        return width(display, WidescreenDrawMode.parse(config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE)));
    }

    public static int width(int displayWidth, WidescreenDrawMode mode) {
        if (displayWidth <= 0) return NATIVE_WIDTH;
        // The simulation is never wider than the display: NATIVE caps it at 320.
        return mode == WidescreenDrawMode.NATIVE ? Math.min(displayWidth, NATIVE_WIDTH) : displayWidth;
    }

    /** Pixels of presentation-only margin drawn on each side of the simulation window. */
    public static int presentationInset(int displayWidth, int simulationWidth) {
        return Math.max(0, displayWidth - simulationWidth) / 2;
    }
}
