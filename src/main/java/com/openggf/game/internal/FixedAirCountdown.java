package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Extra number-bubble state held by the level's fixed air controller. */
public interface FixedAirCountdown {
    /** Both update numbers count from one, starting on the first moving pass. */
    record NumberWindow(int lockUpdate, int lastAirCheck) {}

    NumberWindow numberWindow();

    void onAirReplenished(AbstractPlayableSprite owner);
}
