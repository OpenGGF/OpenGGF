package com.openggf.sprites.managers;

import com.openggf.physics.CollisionSystem;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Engine-only access to movement-owned operations. */
public final class PlayableMovementInternalAccess {
    private PlayableMovementInternalAccess() { }

    public static void resolveLevelCollision(AbstractPlayableSprite player, CollisionSystem collision) {
        if (player.getMovementManager() instanceof PlayableSpriteMovement movement) {
            movement.resolveObjectControlledLevelCollision(collision, false);
        }
    }

    public static void publishKnucklesGlidePose(AbstractPlayableSprite player, int turnAngle) {
        PlayableSpriteMovement.publishKnucklesGlidePose(player, turnAngle);
    }

    public static void advanceAirborneFlipAngle(AbstractPlayableSprite player, boolean forwardWhileMovingLeft) {
        PlayableSpriteMovement.advanceAirborneFlipAngle(player, forwardWhileMovingLeft);
    }
}
