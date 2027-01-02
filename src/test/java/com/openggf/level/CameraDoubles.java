package com.openggf.level;

import com.openggf.camera.Camera;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

final class CameraDoubles {
    private CameraDoubles() { }

    /** A mocked camera that owns its boundary state, as every real camera does from construction. */
    static Camera camera() {
        return mock(Camera.class, withSettings().useConstructor(
                com.openggf.configuration.SonicConfigurationService.getInstance()));
    }
}
