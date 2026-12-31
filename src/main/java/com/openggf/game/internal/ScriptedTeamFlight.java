package com.openggf.game.internal;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** A single flight controller owns a team's motion, hits and camera. */
public interface ScriptedTeamFlight {
    boolean teamInFlight();

    /** Only the flight script can decide when its control lock may move to a new body. */
    boolean canTransferControl(AbstractPlayableSprite leader, AbstractPlayableSprite next);

    void transferControl(AbstractPlayableSprite leader, AbstractPlayableSprite next);
}
