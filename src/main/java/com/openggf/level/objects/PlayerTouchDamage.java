package com.openggf.level.objects;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Object-owned damage after the hazard's immunity checks. Like ordinary enemy touches,
 * CPU partners take the knockback even at zero rings. P2 can steer a sidekick without
 * clearing its CPU flag, and keeps the original shared-ring rules during that window.
 */
public final class PlayerTouchDamage {
    private PlayerTouchDamage() { }

    /** Returns whether the hit took the ring-scatter branch (also used by the QQZ bomb). */
    public static boolean hurt(AbstractPlayableSprite player, int sourceX, boolean legacy, Runnable scatter) {
        return apply(player, sourceX, legacy, false, scatter);
    }

    public static void hurtIgnoringIFrames(AbstractPlayableSprite player, int sourceX, boolean legacy, Runnable scatter) {
        apply(player, sourceX, legacy, true, scatter);
    }

    private static boolean apply(AbstractPlayableSprite player, int sourceX, boolean legacy,
                                 boolean ignoreIFrames, Runnable scatter) {
        var cpu = player.getCpuController();
        if (!legacy && player.isCpuControlled() && (cpu == null || !cpu.isUnderManualControl())) {
            if (ignoreIFrames) player.applyHurtIgnoringIFrames(sourceX, false);
            else player.applyHurt(sourceX);
            return false;
        }

        boolean hadRings = player.getRingCount() > 0;
        boolean loseRings = hadRings && !player.hasShield();
        if (loseRings) scatter.run();
        if (ignoreIFrames) player.applyHurtOrDeathIgnoringIFrames(sourceX, false, hadRings);
        else player.applyHurtOrDeath(sourceX, false, hadRings);
        return loseRings;
    }
}
