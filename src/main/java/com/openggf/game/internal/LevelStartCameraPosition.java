package com.openggf.game.internal;

import com.openggf.camera.Camera;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Internal game policy for camera registers initialized during a level load.
 * Retained player starts include native saved positions and an admitted module entry;
 * they bypass intro focus overrides without changing checkpoint or event state.
 */
public interface LevelStartCameraPosition {
    /** Reconstructs load registers from an explicitly positioned, already spawned player. */
    default void initializePositionedLevelStartCamera(Camera camera, AbstractPlayableSprite player,
                                                     int zone, int act,
                                                     com.openggf.game.session.LevelEntryProvenance provenance) {
        if (provenance.hasPostSpawnCameraOrigin()) {
            initializeLevelStartCamera(camera, player, zone, act, provenance.isReturn());
        }
    }

    void initializeLevelStartCamera(Camera camera, AbstractPlayableSprite player,
                                    int zone, int act, boolean retainedPlayerStart);
}
