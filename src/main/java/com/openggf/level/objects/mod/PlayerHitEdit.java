package com.openggf.level.objects.mod;

import java.util.Objects;

/**
 * Validated replacement for a harmful touch, applied atomically before skipping native hurt dispatch.
 */
@com.openggf.game.ModApi
public record PlayerHitEdit(
        HitDisposition disposition,
        int ringsAfter,
        ShieldChange shield,
        int recoveryFrames,
        HitKnockback knockback) {

    public PlayerHitEdit {
        Objects.requireNonNull(disposition, "disposition");
        Objects.requireNonNull(shield, "shield");
        Objects.requireNonNull(knockback, "knockback");
        if (ringsAfter < 0 || ringsAfter > 999) {
            throw new IllegalArgumentException("ringsAfter out of bounds (0..999): " + ringsAfter);
        }
        if (recoveryFrames < 0 || recoveryFrames > 3600) {
            throw new IllegalArgumentException("recoveryFrames out of bounds (0..3600): " + recoveryFrames);
        }
    }

    public static PlayerHitEdit survive(int ringsAfter, ShieldChange shield, int recoveryFrames) {
        return new PlayerHitEdit(HitDisposition.SURVIVE, ringsAfter, shield, recoveryFrames, HitKnockback.NONE);
    }

    public static PlayerHitEdit lethal() {
        return new PlayerHitEdit(HitDisposition.DIE, 0, ShieldChange.REMOVE, 0, HitKnockback.NONE);
    }
}
