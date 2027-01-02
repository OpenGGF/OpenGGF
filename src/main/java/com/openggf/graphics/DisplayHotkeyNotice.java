package com.openggf.graphics;

import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;

import java.util.Objects;

/**
 * What a display hotkey just changed, with the exact values involved. Graphics owns the change and
 * publishes this fact; the host formats the complete translated toast, since graphics cannot read the
 * UI catalogs ({@code i18n} depends on {@code graphics}).
 */
public sealed interface DisplayHotkeyNotice {
    /** Frame interpolation was switched on or off. */
    record Interpolation(boolean enabled) implements DisplayHotkeyNotice { }

    /** The special stage on the screen is now drawn another way; {@code display} is its setting's value. */
    record SpecialStage(String display) implements DisplayHotkeyNotice {
        public SpecialStage { Objects.requireNonNull(display, "display"); }
    }

    /** The display colour profile advanced to {@code profile}. */
    record ColorProfile(DisplayColorProfile profile) implements DisplayHotkeyNotice {
        public ColorProfile { Objects.requireNonNull(profile, "profile"); }
    }

    /** A shader preset was selected, or failed to activate; {@code ref} names it exactly. */
    record Shader(DisplayShaderPresetRef ref, boolean failed) implements DisplayHotkeyNotice {
        public Shader { Objects.requireNonNull(ref, "ref"); }
    }
}
