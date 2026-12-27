package com.openggf.game.sonic3k.objects;

import com.openggf.game.DamageCause;
import com.openggf.game.PlayableEntity;
import com.openggf.level.LevelLostRingSpawnInternalAccess;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Damage after an object has already resolved a solid contact. */
final class S3kSolidContactDamage {
    private S3kSolidContactDamage() {}

    static void hurt(ObjectServices services, PlayableEntity player, int sourceX, int vIntRunCount) {
        hurt(services, player, sourceX, DamageCause.NORMAL, vIntRunCount);
    }

    /** sub_24280 (sonic3k.asm:49245-49262) checks immunity before backing out Y. */
    static void hurt(ObjectServices services, PlayableEntity player, int sourceX, DamageCause cause, int vIntRunCount) {
        if (player.getInvulnerable() || player.getDead()
                || player instanceof AbstractPlayableSprite sprite && sprite.isHurt()) {
            return;
        }
        // Subtract the full 8.8 velocity from the 16.16 position before HurtCharacter.
        short ySpeed = player.getYSpeed();
        if (ySpeed != 0) {
            player.move((short) 0, (short) -ySpeed);
        }
        hurtDirectly(services, player, sourceX, cause, vIntRunCount, player.isCpuControlled());
    }

    // HurtCharacter_Directly (sonic3k.asm:179905-179910) skips sub_24280's
    // Y correction. The caller already resolved immunity and the native slot.
    static void hurtDirectly(ObjectServices services, PlayableEntity player, int sourceX,
                             DamageCause cause, int vIntRunCount, boolean sidekick) {
        if (sidekick) {
            player.applyHurt(sourceX, cause);
            return;
        }
        boolean hadRings = player.getRingCount() > 0;
        if (hadRings && !player.hasShield()) {
            // HurtCharacter (sonic3k.asm:21101-21124) claims one slot at the backed-out position.
            // Only that owner's turn runs loc_1A67A (sonic3k.asm:35588-35667) to allocate children
            // and clear Ring_count. A slot already passed waits until the next object walk.
            var level = services.levelManager();
            if (level != null && player instanceof AbstractPlayableSprite sprite) {
                // Only Ringfall's over-32 queue uses this argument. Its flush compares
                // level frames, which can differ from the solid's callback clock.
                LevelLostRingSpawnInternalAccess.admitPlayerTouchSpill(level, sprite, level.getFrameCounter());
            } else {
                services.spawnLostRings(player, vIntRunCount);
            }
        }
        player.applyHurtOrDeath(sourceX, cause, hadRings);
    }
}
