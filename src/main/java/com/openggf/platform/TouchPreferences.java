package com.openggf.platform;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Host preferences for the virtual controller. */
public record TouchPreferences(int size, int opacity, Set<Control> rightControls, boolean vibration,
                               TouchProfile profile) {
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

    public TouchPreferences(int size, int opacity, Set<Control> rightControls, boolean vibration) {
        this(size, opacity, rightControls, vibration, TouchProfile.AUTO);
    }

    public static TouchPreferences restore(int size, int opacity, boolean vibration, boolean leftHanded,
                                           Set<String> savedRight, Set<String> layout) {
        var preferences = new TouchPreferences(size, opacity, leftHanded, vibration);
        if (savedRight != null) {
            // The empty set deliberately puts all four controls on the left.
            var right = EnumSet.noneOf(Control.class);
            for (Control control : Control.values()) if (savedRight.contains(control.name())) right.add(control);
            preferences = new TouchPreferences(size, opacity, right, vibration);
        }
        return preferences.withProfile(TouchProfile.decode(layout));
    }

    public TouchPreferences withProfile(TouchProfile value) {
        return new TouchPreferences(size, opacity, rightControls, vibration, value);
    }

    public TouchPreferences preset(TouchProfile.Preset preset) {
        boolean mirror = preset == TouchProfile.Preset.MIRROR;
        boolean keepStyle = mirror || preset == TouchProfile.Preset.LARGE;
        var layout = TouchProfile.preset(preset);
        if (keepStyle) layout = new TouchProfile(profile.fixed(), profile.look(), layout.positions());
        return new TouchPreferences(100, keepStyle ? opacity : 100, mirror, vibration).withProfile(layout);
    }

    /** Earlier installs stored a single switch that mirrored all four controls. */
    public TouchPreferences(int size, int opacity, boolean leftHanded, boolean vibration) {
        this(size, opacity, leftHanded ? Set.of(Control.MOVEMENT, Control.REWIND)
                : Set.of(Control.JUMP, Control.PAUSE), vibration);
    }

    /** Keep automatic menu clearances. Follow edited sides and at most one size step. */
    public TouchPreferences menuLayout() {
        var right = EnumSet.noneOf(Control.class);
        int largest = 0;
        for (Control control : Control.values()) {
            var placement = profile.positions().get(TouchProfile.Button.valueOf(control.name()));
            if (placement == null ? onRight(control) : placement.x() > 5000) right.add(control);
            if (placement != null) largest = Math.max(largest, placement.size());
        }
        int scale = largest == 0 ? size : largest < 90 ? 75 : largest > 110 ? 125 : 100;
        return new TouchPreferences(scale, opacity, right, vibration, profile);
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
        return new TouchPreferences(size, opacity, next, vibration, profile);
    }

    public TouchPreferences swapSides() {
        var next = EnumSet.allOf(Control.class);
        next.removeAll(rightControls);
        return new TouchPreferences(size, opacity, next, vibration, profile);
    }

    public TouchPreferences nextSize() {
        return stepSize(1);
    }

    public TouchPreferences stepSize(int step) {
        return new TouchPreferences(SIZES.get(Math.floorMod(SIZES.indexOf(size) + step, SIZES.size())),
                opacity, rightControls, vibration, profile);
    }

    public TouchPreferences nextOpacity() {
        return stepOpacity(1);
    }

    public TouchPreferences stepOpacity(int step) {
        return new TouchPreferences(size, OPACITIES.get(Math.floorMod(OPACITIES.indexOf(opacity) + step, OPACITIES.size())),
                rightControls, vibration, profile);
    }

    public TouchPreferences toggleVibration() {
        return new TouchPreferences(size, opacity, rightControls, !vibration, profile);
    }
}
