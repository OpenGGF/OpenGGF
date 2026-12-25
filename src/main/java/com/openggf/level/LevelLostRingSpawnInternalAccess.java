package com.openggf.level;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Internal admission for native damage that creates a pending spill owner. */
public final class LevelLostRingSpawnInternalAccess {
    private LevelLostRingSpawnInternalAccess() {}

    public static void admitPlayerTouchSpill(LevelManager level, AbstractPlayableSprite player, int frameCounter) {
        level.spawnLostRingsFromNativePlayerTouch(player, frameCounter);
    }

    /** Apply an object's horizontal current to the newly allocated owner only. */
    public static void admitDisplacedSpill(LevelManager level, AbstractPlayableSprite player,
                                           int frameCounter, int deltaX16_16) {
        level.spawnLostRings(player, frameCounter, deltaX16_16);
    }
}
