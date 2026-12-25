package com.openggf.graphics;

/**
 * Engine-internal bridge allowing {@code LevelOverlayCanvas} to append filled screen rectangles
 * directly into the active {@link GLCommand} batch without reflection or public Mod API exposure.
 */
public final class OverlayRectBatchAccess {
    private OverlayRectBatchAccess() {
    }

    public static void queueScreenRect(GraphicsManager graphics, int logicalHeight,
            int left, int top, int right, int bottom, int argb) {
        GLCommand.queueScreenRect(graphics, logicalHeight, left, top, right, bottom, argb);
    }
}
