package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** The roll and charge conditions used by S3K objects that read the player's animation byte. */
public final class Sonic3kSpinContact {
    private Sonic3kSpinContact() {}

    public static boolean isRoll(PlayableEntity player) {
        return matches(player, false);
    }

    public static boolean isRollOrCharge(PlayableEntity player) {
        return matches(player, true);
    }

    static boolean usesAlternateDashAnimation(AbstractPlayableSprite player) {
        return player.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile
                && profile.getSpindashAnimId() != Sonic3kAnimationIds.SPINDASH.id();
    }

    private static boolean matches(PlayableEntity player, boolean acceptsCharge) {
        if (player instanceof AbstractPlayableSprite sprite && usesAlternateDashAnimation(sprite)) {
            // A timed dash can already show the roll pose while charging.
            return SpinDashState.isCharging(sprite) ? acceptsCharge : sprite.getRolling();
        }
        int animation = player.getAnimationId();
        return animation == Sonic3kAnimationIds.ROLL.id()
                || (acceptsCharge && animation == Sonic3kAnimationIds.SPINDASH.id());
    }
}
