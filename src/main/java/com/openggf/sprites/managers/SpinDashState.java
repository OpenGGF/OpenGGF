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

    /** Includes the standing peel-out charge, which has no rolling pose. */
    public static boolean chargeUnderWay(AbstractPlayableSprite player) {
        return player.getSpindash() || player.getMovementManager() instanceof PlayableSpriteMovement movement
                && movement.timedChargeTimer() != 0;
    }

    /** Clears the rev charge or either timed charge when an object takes control. */
    public static void cancelCharge(AbstractPlayableSprite player) {
        player.setSpindash(false);
        if (player.getMovementManager() instanceof PlayableSpriteMovement movement) {
            movement.cancelTimedCharge();
            movement.dropDash.cancel();
        }
    }

    public static int timedChargeFrames(AbstractPlayableSprite player) {
        return player.getRolling() && player.getMovementManager() instanceof PlayableSpriteMovement movement
                ? movement.timedChargeTimer() : 0;
    }

    public static int dropDashProgress(AbstractPlayableSprite player) {
        return player.getMovementManager() instanceof PlayableSpriteMovement movement
                ? movement.dropDash.snapshot() : 0;
    }

    public static void restoreDropDash(AbstractPlayableSprite player, int progress) {
        if (player.getMovementManager() instanceof PlayableSpriteMovement movement) {
            movement.dropDash.restore(progress);
        }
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
