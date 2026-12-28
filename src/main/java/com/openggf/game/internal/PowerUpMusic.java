package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Host-level music policy for native power-ups and borrowed transformations. */
public interface PowerUpMusic {
    /** A host without native Super forms may leave its boss song playing throughout. */
    default boolean keepBossMusic(AbstractPlayableSprite player) { return false; }

    /** Return a negative value to leave the current playback alone. */
    default int afterInvincibility(AbstractPlayableSprite player, int levelMusic, boolean bossActive) {
        return bossActive || keepBossMusic(player) ? -1 : levelMusic;
    }
}
