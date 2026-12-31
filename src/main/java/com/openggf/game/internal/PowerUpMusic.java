package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.OptionalInt;

/** Host-level music policy for native power-ups and borrowed transformations. */
public interface PowerUpMusic {
    /** Track selected for this act, or a negative value to use the level playlist. */
    default int selectedLevelMusic(int zone, int act) { return -1; }

    /** A host without native Super forms may leave its boss song playing throughout. */
    default boolean keepBossMusic(AbstractPlayableSprite player) { return false; }

    /**
     * Empty leaves the current song playing. A present value requests a restore, including
     * a level's own unnumbered track when its supplied music ID is negative.
     */
    default OptionalInt afterInvincibility(AbstractPlayableSprite player, int levelMusic, boolean bossActive) {
        return bossActive || keepBossMusic(player) ? OptionalInt.empty() : OptionalInt.of(levelMusic);
    }
}
