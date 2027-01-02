package com.openggf.sprites.managers;

import com.openggf.audio.GameSound;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GroundMode;
import com.openggf.game.launch.DonationPlan.SpecialMove;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.level.AuthoredRules;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayerAbilityAudio;

/**
 * Optional Game Setup move. Only a successful player jump opens a charge window.
 * One counter per player keeps the held action separate from the shared A/B/C jump bit
 * and the grounded spin dash's rev counter.
 */
final class DropDash {
    private static final int INACTIVE = 0;
    private static final int WAITING = -1;
    // An intentional fifth of a second of held A after takeoff, independent of rendering.
    static final int CHARGE_TICKS = 12;

    private int progress;

    void jumped(AbstractPlayableSprite player) {
        progress = free(player) && CrossGameFeatureInternalAccess.specialMoveFor(player) == SpecialMove.DROP_DASH
                && !AuthoredRules.disabled(player, ModLevelSettings.Rule.SPIN_DASH) ? WAITING : INACTIVE;
    }

    void sample(AbstractPlayableSprite player, boolean heldA) {
        if (progress == INACTIVE) return;
        if (!player.getAir() || !player.isJumping() || !player.getRolling()
                || player.getDoubleJumpFlag() != 0 || !free(player)) {
            cancel();
        } else if (!heldA) {
            progress = WAITING;
        } else if (progress != CHARGE_TICKS) {
            progress = progress == WAITING ? 1 : progress + 1;
            if (progress == CHARGE_TICKS) PlayerAbilityAudio.play(player, GameSound.ROLLING);
        }
    }

    boolean holding() {
        return progress > 0;
    }

    boolean consumeLanding(AbstractPlayableSprite player, int previousAbility) {
        if (progress == INACTIVE) return false;
        // The same contact callback also handles angled ceilings, which own their own inertia.
        boolean release = progress == CHARGE_TICKS && previousAbility == 0 && !player.getAir()
                && player.getGroundMode() == GroundMode.GROUND && free(player);
        cancel();
        return release;
    }

    void cancel() { progress = INACTIVE; }
    int snapshot() { return progress; }
    void restore(int saved) { progress = saved; }

    private static boolean free(AbstractPlayableSprite player) {
        return !player.isCpuControlled() && !player.getDead() && !player.isHurt()
                && !player.getSpringing() && !player.getPinballMode() && !player.isDebugMode()
                && !player.isObjectControlled() && !player.isObjectControlSuppressesMovement()
                && !player.isControlLocked() && player.getForcedInputMask() == 0;
    }
}
