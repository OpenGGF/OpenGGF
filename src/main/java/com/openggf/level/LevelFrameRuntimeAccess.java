package com.openggf.level;

/** Internal level-frame access, outside the creator-facing LevelManager surface. */
public final class LevelFrameRuntimeAccess {
    private LevelFrameRuntimeAccess() {
    }

    public static void updateWithoutHudTimer(LevelManager level) {
        level.updateAfterObjects(false);
    }
}
