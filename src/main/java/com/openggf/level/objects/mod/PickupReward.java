package com.openggf.level.objects.mod;

import java.util.Objects;

/** Validated pickup reward applied through the native ring/shield owner. */
@com.openggf.game.ModApi
public record PickupReward(int addRings, ShieldChange shield) {
    public PickupReward {
        Objects.requireNonNull(shield, "shield");
        if (addRings < 0 || addRings > 999) {
            throw new IllegalArgumentException("addRings out of bounds (0..999): " + addRings);
        }
    }

    public static PickupReward rings(int count) {
        return new PickupReward(count, ShieldChange.KEEP);
    }

    public static PickupReward standardShield() {
        return new PickupReward(0, ShieldChange.GRANT_STANDARD);
    }
}
