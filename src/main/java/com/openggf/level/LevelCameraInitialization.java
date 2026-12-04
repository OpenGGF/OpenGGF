package com.openggf.level;

import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.PersistentRespawnState;

/** Internal camera setup access for an explicitly positioned gameplay entry. */
public final class LevelCameraInitialization {
    private LevelCameraInitialization() { }

    /** Resnaps bounds and camera around a declared position, without cold-load focus overrides. */
    public static void recenterPositionedEntry(LevelManager level) {
        level.initCameraForLevel(false);
    }

    static void resetRelocatedPlacement(ObjectManager objects, int cameraX, PersistentRespawnState respawnState,
                                        boolean positionedNativeStart, boolean deferPlacement) {
        if (positionedNativeStart) {
            ObjectManagerInternalAccess.resetPositionedEntry(objects, cameraX, respawnState, deferPlacement);
        } else if (deferPlacement) {
            // ScreenInit claims slots before the first Load_Sprites pass.
            objects.resetForSynchronousActTransition(cameraX);
        } else {
            objects.reset(cameraX, respawnState);
        }
    }
}
