package com.openggf.platform;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Host preferences for the virtual controller. */
public record TouchPreferences(int size, int opacity, Set<Control> rightControls, boolean vibration) {
    /** Names are persisted by the Android host. Jump and Pause double as menu actions. */
    public enum Control { MOVEMENT, JUMP, PAUSE, REWIND }

    public static final List<Integer> SIZES = List.of(75, 100, 125);
    public static final List<Integer> OPACITIES = List.of(40, 60, 80, 100);
    public static final TouchPreferences DEFAULT = new TouchPreferences(100, 100, false, true);

    public TouchPreferences {
        if (!SIZES.contains(size)) size = 100;
        if (!OPACITIES.contains(opacity)) opacity = 100;
        rightControls = Set.copyOf(rightControls);
    }

    /** Earlier installs stored a single switch that mirrored all four controls. */
    public TouchPreferences(int size, int opacity, boolean leftHanded, boolean vibration) {
        this(size, opacity, leftHanded ? Set.of(Control.MOVEMENT, Control.REWIND)
                : Set.of(Control.JUMP, Control.PAUSE), vibration);
    }

    public boolean onRight(Control control) {
        return rightControls.contains(control);
    }

    public TouchPreferences withSide(Control control, boolean right) {
        if (onRight(control) == right) return this;
        var next = EnumSet.noneOf(Control.class);
        next.addAll(rightControls);
        if (right) next.add(control);
        else next.remove(control);
        return new TouchPreferences(size, opacity, next, vibration);
    }

    public TouchPreferences swapSides() {
        var next = EnumSet.allOf(Control.class);
        next.removeAll(rightControls);
        return new TouchPreferences(size, opacity, next, vibration);
    }

    public TouchPreferences nextSize() {
        return stepSize(1);
    }

    public TouchPreferences stepSize(int step) {
        return new TouchPreferences(SIZES.get(Math.floorMod(SIZES.indexOf(size) + step, SIZES.size())),
                opacity, rightControls, vibration);
    }

    public TouchPreferences nextOpacity() {
        return stepOpacity(1);
    }

    public TouchPreferences stepOpacity(int step) {
        return new TouchPreferences(size, OPACITIES.get(Math.floorMod(OPACITIES.indexOf(opacity) + step, OPACITIES.size())),
                rightControls, vibration);
    }

    public TouchPreferences toggleVibration() {
        return new TouchPreferences(size, opacity, rightControls, !vibration);
    }
}
