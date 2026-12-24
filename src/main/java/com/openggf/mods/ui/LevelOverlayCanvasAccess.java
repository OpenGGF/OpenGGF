package com.openggf.mods.ui;

import com.openggf.graphics.ArenaMaskState;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteUploadPresentation;

/** Engine-only overlays at the HUD and at the join between two levels. */
public final class LevelOverlayCanvasAccess {
    private LevelOverlayCanvasAccess() { }

    /** Last visible HUD in logical pixels, before palette adjustment. No canvas or mod callback escapes. */
    public static final class HudFrame {
        private int[] rectangles = new int[80];
        private int used;

        public void record(LevelOverlayCanvas canvas, Runnable draw) {
            used = 0;
            canvas.recording = this;
            try {
                draw.run();
            } finally {
                canvas.recording = null;
            }
        }

        void append(int x, int y, int w, int h, int argb) {
            if (used == rectangles.length) rectangles = java.util.Arrays.copyOf(rectangles, used * 2);
            rectangles[used++] = x;
            rectangles[used++] = y;
            rectangles[used++] = w;
            rectangles[used++] = h;
            rectangles[used++] = argb;
        }

        public void replay(LevelOverlayCanvas canvas) {
            for (int i = 0; i < used; i += 5) {
                canvas.fill(rectangles[i], rectangles[i + 1], rectangles[i + 2], rectangles[i + 3], rectangles[i + 4]);
            }
        }
    }

    /** Hosted UI follows the player's displayed palette line, including a latched fade. */
    public static LevelOverlayCanvas forHud(GraphicsManager graphics) {
        int width = graphics.getProjectionWidth();
        return new LevelOverlayCanvas(graphics, width, graphics.getConfiguredScreenHeightPx(),
                0, 0, 0, width, PaletteUploadPresentation.displayedFade(graphics));
    }

    public static LevelOverlayCanvas forJoin(GraphicsManager graphics, int width, int height, ArenaMaskState drawnMask) {
        int left = 0, right = width;
        // Each opaque wing is contiguous from its edge. Leave partially
        // faded columns visible until the displayed terrain is gone.
        if (drawnMask != null) {
            while (left < right && drawnMask.opacityAt(left) >= 1f) left++;
            while (right > left && drawnMask.opacityAt(right - 1) >= 1f) right--;
        }
        return new LevelOverlayCanvas(graphics, width, height, 0, 0, left, right, null);
    }
}
