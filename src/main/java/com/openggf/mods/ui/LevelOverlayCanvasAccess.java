package com.openggf.mods.ui;

import com.openggf.graphics.ArenaMaskState;
import com.openggf.graphics.GraphicsManager;

/** Engine-only clip for a join painted between the terrain and HUD. */
public final class LevelOverlayCanvasAccess {
    private LevelOverlayCanvasAccess() { }

    public static LevelOverlayCanvas forJoin(GraphicsManager graphics, int width, int height, ArenaMaskState drawnMask) {
        int left = 0, right = width;
        // Each opaque wing is contiguous from its edge. Leave partially
        // faded columns visible until the displayed terrain is gone.
        if (drawnMask != null) {
            while (left < right && drawnMask.opacityAt(left) >= 1f) left++;
            while (right > left && drawnMask.opacityAt(right - 1) >= 1f) right--;
        }
        return new LevelOverlayCanvas(graphics, width, height, 0, 0, left, right);
    }
}
