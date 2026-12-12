package com.openggf.level.objects.mod;

/**
 * Snapshot of the touching player at the native pre-dispatch boundary.
 * Eligibility booleans come from the native touch owner rather than a mod guessing from animation IDs.
 */
@com.openggf.game.ModApi
public record TouchPlayerFacts(
        int playerIndex,
        int centreX,
        int centreY,
        int rings,
        int recoveryFrames,
        boolean shield,
        boolean airborne,
        boolean attacking,
        boolean cpu,
        boolean debug,
        boolean dead,
        boolean superForm,
        boolean harmfulHitEligible,
        boolean specialPickupEligible) {
}
