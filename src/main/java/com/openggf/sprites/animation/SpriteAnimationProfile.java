package com.openggf.sprites.animation;

import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;
import java.util.Optional;

/**
 * Resolves the mapping frame index for a sprite on a given tick.
 */
@com.openggf.game.ModApi
public interface SpriteAnimationProfile {
    default Integer resolveAnimationId(AbstractPlayableSprite sprite, int frameCounter, int scriptCount) {
        return null;
    }

    int resolveFrame(AbstractPlayableSprite sprite, int frameCounter, int frameCount);

    /**
     * Returns an updated profile applying {@code edit}, or empty when this profile does not
     * support velocity-threshold animation edits.
     */
    default Optional<SpriteAnimationProfile> withVelocityAnimation(VelocityAnimationEdit edit) {
        Objects.requireNonNull(edit, "edit");
        return Optional.empty();
    }
}
