package com.openggf.graphics;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import java.util.Objects;

/**
 * Engine-internal: the drawn level picture's size and world origin for the camera bound to a
 * {@link GraphicsManager}. In NATIVE widescreen draw mode the picture is wider than the camera's
 * gameplay window; the origin includes camera shake.
 */
public final class LevelPictureAccess {
    private LevelPictureAccess() {
    }

    /** Size of the drawn level picture and the world pixel at its top-left. */
    public record Frame(int width, int height, int worldX, int worldY) {
    }

    public static Frame frame(GraphicsManager graphics) {
        Camera camera = Objects.requireNonNull(graphics, "graphics").levelPictureCamera();
        return new Frame(CameraPresentationAccess.width(camera), camera.getHeight(),
                CameraPresentationAccess.leftWithShake(camera), camera.getYWithShake());
    }
}
