package com.openggf.level.objects.mod;

/** Side-entry behavior policy for {@link NativeSpringRecipe}. */
@com.openggf.game.ModApi
public enum SpringSideEntry {
    /** Standard native spring behavior (top-landing only for upward springs). */
    NATIVE_ONLY,
    /** Rolling players approaching the housing from either side launch upward while preserving momentum. */
    ROLLING_APPROACH_PRESERVE_MOMENTUM
}
