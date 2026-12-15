package com.openggf.game.sonic3k.objects;

import com.openggf.game.DamageCause;
import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Damage after an object has already resolved a solid contact. */
final class S3kSolidContactDamage {
    private S3kSolidContactDamage() {}

    /** sub_24280 (sonic3k.asm:49245-49262) checks immunity before backing out Y. */
    static void hurt(ObjectServices services, PlayableEntity player, int sourceX, int vIntRunCount) {
        if (player.getInvulnerable() || player.getDead()
                || player instanceof AbstractPlayableSprite sprite && sprite.isHurt()) {
            return;
        }
        // Subtract the full 8.8 velocity from the 16.16 position before HurtCharacter.
        if (player instanceof AbstractPlayableSprite sprite) {
            sprite.move((short) 0, (short) -sprite.getYSpeed());
        }
        if (player.isCpuControlled()) {
            player.applyHurt(sourceX, DamageCause.NORMAL);
            return;
        }
        boolean hadRings = player.getRingCount() > 0;
        if (hadRings && !player.hasShield()) services.spawnLostRings(player, vIntRunCount);
        player.applyHurtOrDeath(sourceX, DamageCause.NORMAL, hadRings);
    }
}
