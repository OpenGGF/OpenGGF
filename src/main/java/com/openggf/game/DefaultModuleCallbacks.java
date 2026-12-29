package com.openggf.game;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Default callbacks shared by modules that inherit the corresponding getters. */
final class DefaultModuleCallbacks {
    private DefaultModuleCallbacks() { }

    static final com.openggf.game.save.SaveSnapshotProvider EMPTY_SAVE = (reason, ctx) -> java.util.Map.of();
    static final java.util.function.Function<PlayableEntity, com.openggf.level.objects.AbstractObjectInstance>
            INVINCIBILITY_STARS = com.openggf.level.objects.InvincibilityStarsObjectInstance::new;
    static final java.util.function.BiFunction<AbstractPlayableSprite, ShieldType,
            com.openggf.level.objects.ShieldObjectInstance> SHIELD =
            (player, type) -> new com.openggf.level.objects.ShieldObjectInstance(player);
}
