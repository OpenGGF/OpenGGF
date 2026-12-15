package com.openggf.game.sonic3k.runtime;

import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;

/** Native camera words for SSZ2 gameplay during the crane and Mecha arena pans. */
public final class SszArenaCamera {
    private SszArenaCamera() { }

    public static int nativeX(Camera camera, SszZoneRuntimeState state) {
        return (state != null && state.centerNativeArenaCamera()
                ? NativeViewportFraming.nativeX(camera)
                : camera.getX()) & 0xFFFF;
    }
}
