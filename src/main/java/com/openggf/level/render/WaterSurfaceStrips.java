package com.openggf.level.render;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SimulationViewport;

/** Draw-only repeats of the two 192-pixel surface mappings. No extra object slots. */
public final class WaterSurfaceStrips {
    private static final int HALF_STRIP = 0x60;
    private static final int STRIP = 2 * HALF_STRIP;
    private static final int PERIOD = 2 * STRIP;

    private WaterSurfaceStrips() { }

    /** Both mappings move by one piece on odd frames to fill the previous frame's gaps. */
    public static void drawPair(Camera camera, PatternSpriteRenderer renderer, int frame, int y, int frameCounter) {
        int first = (camera.getX() & 0xFFE0) + HALF_STRIP + ((frameCounter & 1) << 5);
        drawStrip(camera, renderer, frame, first, y, false, false, -1);
        drawStrip(camera, renderer, frame, first + STRIP, y, false, false, -1);
    }

    /** Repeat only the supplied half of the pair. Some surfaces alternate whole halves. */
    public static void drawStrip(Camera camera, PatternSpriteRenderer renderer, int frame, int x, int y,
                                 boolean hFlip, boolean vFlip, int palette) {
        int width = camera == null ? 0 : CameraPresentationAccess.width(camera);
        if (width <= SimulationViewport.NATIVE_WIDTH) {
            renderer.drawFrameIndex(frame, x, y, hFlip, vFlip, palette);
            return;
        }

        // Keep the native phase even when a camera bound shifts all the margin to one side.
        int left = CameraPresentationAccess.leftWithShake(camera);
        int origin = left + (short) (x - left); // unwrap the object's 16-bit X near the picture
        while (origin - PERIOD + HALF_STRIP > left) origin -= PERIOD;
        for (; origin - HALF_STRIP < left + width; origin += PERIOD) {
            renderer.drawFrameIndex(frame, origin, y, hFlip, vFlip, palette);
        }
    }
}
