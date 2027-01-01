package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** A zone whose water current can hold one actor without holding the others. */
public interface PlayerWaterCurrent {
    boolean holdsPose(AbstractPlayableSprite player);
}
