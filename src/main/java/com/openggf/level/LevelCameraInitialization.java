package com.openggf.level;

import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.PersistentRespawnState;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Internal camera setup access for an explicitly positioned gameplay entry. */
public final class LevelCameraInitialization {
    private LevelCameraInitialization() { }

    /** Resnaps bounds and camera around a declared position, without cold-load focus overrides. */
    public static void recenterPositionedEntry(LevelManager level) {
        level.initCameraForLevel(false);
    }

    /** A level opens with a wide picture in place, even when a boss gate starts on the first object pass. */
    static void openPicture(com.openggf.camera.Camera camera) {
        com.openggf.camera.CameraBoundaryPresentation.beginStep(
                camera, LevelFrameRuntimeAccess.easesPictureLimits(camera), true);
    }

    static void resetRelocatedPlacement(ObjectManager objects, int cameraX, PersistentRespawnState respawnState,
                                        boolean positionedNativeStart, boolean deferPlacement,
                                        AbstractPlayableSprite main, List<AbstractPlayableSprite> sidekicks) {
        // loc_60DE (sonic3k.asm:7649-7653) clears the object table.
        // loc_6468 (sonic3k.asm:7880-7885) installs the player's shield before placement.
        // Rebuilding the camera window must keep that same live object.
        Set<ObjectInstance> shields = Collections.newSetFromMap(new IdentityHashMap<>());
        collectShield(main, shields);
        for (var sidekick : sidekicks) collectShield(sidekick, shields);
        ObjectManagerInternalAccess.resetRelocatedPlacement(objects, cameraX, respawnState,
                positionedNativeStart, deferPlacement, shields);
    }

    private static void collectShield(AbstractPlayableSprite player, Set<ObjectInstance> shields) {
        if (player != null && player.hasShield() && player.getShieldObject() instanceof ObjectInstance shield) {
            shields.add(shield);
        }
    }
}
