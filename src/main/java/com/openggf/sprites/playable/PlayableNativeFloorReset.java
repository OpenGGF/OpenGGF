package com.openggf.sprites.playable;

import com.openggf.game.internal.BadnikChainPolicy;

/** Semantic ResetOnFloor tail, separate from direct native airborne-bit writes. */
public final class PlayableNativeFloorReset {
    private PlayableNativeFloorReset() { }

    /** A game can rewrite a raw animation byte in its native floor-reset tail. */
    @FunctionalInterface
    public interface AnimationPolicy {
        void apply(AbstractPlayableSprite sprite);
    }

    public static BadnikChainPolicy chain(AbstractPlayableSprite sprite) {
        // Chain RAM belongs to the world host; a bound actor may use a donor's movement module.
        var level = sprite.currentLevelManagerIfAvailable();
        var world = level != null ? level.getWorldSession() : null;
        var host = world != null ? world.getGameModule() : sprite.currentGameModule();
        return host != null ? host.getGameService(BadnikChainPolicy.class) : null;
    }

    public static void resetChain(AbstractPlayableSprite sprite) {
        var policy = chain(sprite);
        if (policy != null) policy.reset();
    }

    public static void clearTumbleOnLanding(AbstractPlayableSprite sprite) {
        sprite.setFlipAngle(0);
        sprite.setFlipType(0);
        sprite.setFlipTurned(false);
        sprite.setFlipsRemaining(0);
        sprite.setLookDelayCounter((short) 0);
    }

    public static void applyLandingAnimation(AbstractPlayableSprite sprite) {
        var module = sprite.currentGameModule();
        var policy = module != null ? module.getGameService(AnimationPolicy.class) : null;
        if (policy != null) policy.apply(sprite);
    }
}
