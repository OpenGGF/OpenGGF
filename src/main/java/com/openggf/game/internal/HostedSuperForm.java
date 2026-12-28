package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Host progression gate for a borrowed powered form. */
public interface HostedSuperForm {
    boolean canTransform(AbstractPlayableSprite player);

    default void beforeDonorMusic() {}

    default void afterRevert(AbstractPlayableSprite player) {}

    static HostedSuperForm forPlayer(AbstractPlayableSprite player) {
        var host = player.currentGameModule();
        return host == null ? null : host.getGameService(HostedSuperForm.class);
    }

    static boolean prepareMusic(AbstractPlayableSprite player) {
        var module = player.currentGameModule();
        if (module != null && module.getLevelEventProvider() instanceof PowerUpMusic owner
                && owner.keepBossMusic(player)) return false;
        var host = forPlayer(player);
        if (host != null) host.beforeDonorMusic();
        return true;
    }
}
