package starpost.ui;

import com.openggf.mods.scene.SceneCanvas;

/**
 * The "you can use this" marker over a neighbour, sign or doorway in reach: the speech box's own
 * yellow down arrow (its more-text cue), outlined in black so it reads over any background, and
 * bobbing one pixel on the same 16-tick beat. Drawing only; callers decide reach.
 */
public final class Prompt {
    private Prompt() {
    }

    /** Draws the marker centred on {@code x} with its point just above {@code bottom}. */
    public static void draw(SceneCanvas canvas, float x, float bottom, long ticks) {
        int ax = Math.round(x) - 3, ay = Math.round(bottom) - 7 + (int) (ticks / 16 % 2);
        arrow(canvas, ax - 1, ay, 0xFF000000);
        arrow(canvas, ax + 1, ay, 0xFF000000);
        arrow(canvas, ax, ay - 1, 0xFF000000);
        arrow(canvas, ax, ay + 1, 0xFF000000);
        arrow(canvas, ax, ay, Text.YELLOW);
    }

    private static void arrow(SceneCanvas canvas, int ax, int ay, int argb) {
        canvas.fill(ax, ay, 7, 2, argb);
        canvas.fill(ax + 1, ay + 2, 5, 1, argb);
        canvas.fill(ax + 2, ay + 3, 3, 1, argb);
        canvas.fill(ax + 3, ay + 4, 1, 1, argb);
    }
}
