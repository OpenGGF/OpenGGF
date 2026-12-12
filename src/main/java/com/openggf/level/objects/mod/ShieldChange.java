package com.openggf.level.objects.mod;

/** Shield transition requested by a {@link PlayerHitEdit} or {@link PickupReward}. */
@com.openggf.game.ModApi
public enum ShieldChange {
    KEEP,
    REMOVE,
    GRANT_STANDARD
}
