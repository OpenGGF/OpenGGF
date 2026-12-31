package com.openggf.level.scroll;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameServices;
import com.openggf.level.LevelConstants;

/** Sizes the tilemap for layouts streamed at the background camera. */
public final class MovingBackgroundWindow {
    public static final int PLANE_WIDTH = 512;

    private MovingBackgroundWindow() { }

    public static int width() {
        var camera = GameServices.cameraOrNull();
        if (camera == null) return PLANE_WIDTH;
        // The window starts on the preceding 16px boundary. Cover the full picture
        // (including NATIVE margins), keeping whole repeats for slower bands.
        int span = CameraPresentationAccess.width(camera) + LevelConstants.CHUNK_WIDTH - 1;
        return Math.ceilDiv(span, PLANE_WIDTH) * PLANE_WIDTH;
    }
}
