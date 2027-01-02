package com.openggf.game.internal;

import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ObjectServices;

/** An overriding effect can temporarily replace the shield and invincibility trail. */
@FunctionalInterface
public interface PowerUpDisplayOverride {
    boolean active();

    static boolean active(ObjectServices services) {
        return hides(services, null);
    }

    /** A shield also waits for the player's invincibility trail to finish. */
    static boolean hides(ObjectServices services, PlayableEntity shieldOwner) {
        var module = services != null ? services.gameModule() : null;
        var effect = module != null ? module.getGameService(PowerUpDisplayOverride.class) : null;
        return effect != null && (effect.active() || shieldOwner != null && shieldOwner.getInvincibleFrames() > 0);
    }
}
