package com.openggf.game.sonic3k;

import com.openggf.camera.Camera;
import com.openggf.camera.DeadzoneGeometry;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;

/** Get_LevelSizeStart's camera focus registers, before ScreenInit runs. */
final class Sonic3kLevelStartCamera {
    private Sonic3kLevelStartCamera() { }

    /** Get_LevelSizeStart loc_1BEC6 (sonic3k.asm:38228-38251). */
    static void initializeIcz1Tails(Camera camera) {
        camera.resetYBias();
        camera.setMinX((short) 0x35A0);
        camera.setMinY((short) 0x200);
        camera.setX((short) com.openggf.camera.NativeViewportFraming.visibleLeft(0x36F0, camera.getWidth()));
        camera.setY((short) 0x200);
        camera.copyLivePositionToScreenEventWords();
    }

    static void initialize(Camera camera, int playerX, int playerY, boolean knuckles,
                           int zone, int act, boolean retainedPlayerStart) {
        initialize(camera, playerX, playerY, knuckles, zone, act, retainedPlayerStart, false);
    }

    static void initialize(Camera camera, int playerX, int playerY, boolean knuckles,
                           int zone, int act, boolean retainedPlayerStart, boolean standaloneSk) {
        // Get_LevelSizeStart (sonic3k.asm:38108-38134) resets this word
        // before loc_6310 first tracks the freshly loaded player position.
        camera.resetYBias();
        int focusX = playerX;
        // loc_1BE46: restored starpost/Saved2 positions bypass every intro override.
        if (!retainedPlayerStart) {
            // loc_1BF1E: locked-on MHZ1 changes d1, not the player's x_pos.
            if (zone == Sonic3kZoneIds.ZONE_MHZ && act == 0 && !knuckles && !standaloneSk) {
                focusX = 0x160;
            }
            // Get_LevelSizeStart loc_1BF48 / loc_1BF70 (sonic3k.asm:38267-38286):
            // the shipped ROM adds to the focus WORD for these intro entries.
            // This does not move the player or change Camera_min_X_pos.
            if ((zone == Sonic3kZoneIds.ZONE_HPZ && act == 1)
                    || (zone == Sonic3kZoneIds.ZONE_DEZ && act == 0)
                    || (knuckles && act == 0
                    && (zone == Sonic3kZoneIds.ZONE_CNZ || zone == Sonic3kZoneIds.ZONE_LRZ))) {
                focusX = (focusX + 0xB0) & 0xFFFF;
            }
        }
        // loc_1BF74: zero/max saturation, with no Camera_min_X/Y_pos clamp.
        // Widescreen projection retains the existing native-arena ownership.
        var framing = com.openggf.game.internal.NativeArenaCameraFraming.current();
        int width = camera.getWidth();
        int inset = framing != null && framing.centerNativeArenaCamera()
                ? com.openggf.camera.NativeViewportFraming.inset(width) : 0;
        int initialX = Math.max(-inset, (focusX & 0xFFFF) - DeadzoneGeometry.rightEdge(width));
        int x = Math.min(initialX, (camera.getMaxX() & 0xFFFF) - inset);
        if (width > 320 && framing != null) {
            var lock = framing.lockedNativeHorizontalCamera();
            if (lock.isPresent()) {
                x = com.openggf.camera.NativeViewportFraming.visibleLeft(lock.getAsInt(), width);
            }
        }
        int initialY = Math.max(0, (playerY & 0xFFFF) - 96);
        camera.setX((short) x);
        camera.setY((short) Math.min((short) initialY, camera.getMaxY()));
    }
}
