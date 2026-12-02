package com.openggf.level;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Internal admission for spills created by the player-slot touch pass. */
public final class LevelLostRingSpawnInternalAccess {
    private LevelLostRingSpawnInternalAccess() {}

    public static void admitPlayerTouchSpill(LevelManager level, AbstractPlayableSprite player, int frameCounter) {
        level.spawnLostRingsFromNativePlayerTouch(player, frameCounter);
    }
}
