package starpost.ui;

import com.openggf.mods.scene.SceneCanvas;

/**
 * Where the HUD lives on a wide picture, following the player's HUD anchor setting: inside the
 * centred native 320-pixel frame by default, or pinned to the screen edges. Left-hand rows count
 * from {@link #left()}, right-hand readouts end at {@link #right()}.
 */
public record HudFrame(int left, int right) {
    public static final int NATIVE_WIDTH = 320;

    public static HudFrame of(SceneCanvas canvas, boolean edgeAnchored) {
        int width = canvas.width();
        if (edgeAnchored || width <= NATIVE_WIDTH) return new HudFrame(0, width);
        int left = (width - NATIVE_WIDTH) / 2;
        return new HudFrame(left, left + NATIVE_WIDTH);
    }

    public static HudFrame of(SceneCanvas canvas, starpost.scene.Shell shell) {
        return of(canvas, shell != null && shell.ctx.hudEdgeAnchored());
    }
}
