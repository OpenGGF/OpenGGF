package com.openggf.level.objects.mod;

/** Committed outcome kind passed to {@link ModTouchPolicy#resolved(TouchOutcome)}. */
@com.openggf.game.ModApi
public enum TouchEffect {
    NATIVE,
    REPLACED_HIT,
    PICKUP,
    SUPPRESSED
}
