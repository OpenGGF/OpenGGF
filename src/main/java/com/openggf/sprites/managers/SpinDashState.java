package com.openggf.sprites.managers;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** The charge and release states shared with level interactions. */
public final class SpinDashState {
    private SpinDashState() {}

    public static boolean canCharge(AbstractPlayableSprite player) {
        var rules = player.getGameRules();
        var capability = rules == null ? null : rules.playerCapability();
        return capability == null || capability.spindashEnabled() || capability.timedChargeMoves();
    }

    public static boolean isCharging(AbstractPlayableSprite player) {
        return player.getSpindash() || timedChargeFrames(player) != 0;
    }

    public static int timedChargeFrames(AbstractPlayableSprite player) {
        return player.getRolling() && player.getMovementManager() instanceof PlayableSpriteMovement movement
                ? movement.timedChargeTimer() : 0;
    }

    public static boolean releasedTimedDash(AbstractPlayableSprite player) {
        return player.getMovementManager() instanceof PlayableSpriteMovement movement && movement.releasedTimedDash;
    }

    public static void restoreTimedRelease(AbstractPlayableSprite player, boolean released) {
        if (player.getMovementManager() instanceof PlayableSpriteMovement movement) {
            movement.releasedTimedDash = released;
        }
    }
}
