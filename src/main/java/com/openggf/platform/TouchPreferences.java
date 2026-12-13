package com.openggf.platform;

import java.util.List;

/** Host preferences for the virtual controller. */
public record TouchPreferences(int size, int opacity, boolean leftHanded, boolean vibration) {
    public static final List<Integer> SIZES = List.of(75, 100, 125);
    public static final List<Integer> OPACITIES = List.of(40, 60, 80, 100);
    public static final TouchPreferences DEFAULT = new TouchPreferences(100, 100, false, true);

    public TouchPreferences {
        if (!SIZES.contains(size)) size = 100;
        if (!OPACITIES.contains(opacity)) opacity = 100;
    }

    public TouchPreferences nextSize() {
        return stepSize(1);
    }

    public TouchPreferences stepSize(int step) {
        return new TouchPreferences(SIZES.get(Math.floorMod(SIZES.indexOf(size) + step, SIZES.size())), opacity, leftHanded, vibration);
    }

    public TouchPreferences nextOpacity() {
        return stepOpacity(1);
    }

    public TouchPreferences stepOpacity(int step) {
        return new TouchPreferences(size, OPACITIES.get(Math.floorMod(OPACITIES.indexOf(opacity) + step, OPACITIES.size())),
                leftHanded, vibration);
    }

    public TouchPreferences toggleLayout() {
        return new TouchPreferences(size, opacity, !leftHanded, vibration);
    }

    public TouchPreferences toggleVibration() {
        return new TouchPreferences(size, opacity, leftHanded, !vibration);
    }
}
