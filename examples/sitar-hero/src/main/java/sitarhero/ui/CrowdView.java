package sitarhero.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.SceneCanvasTransform;

/**
 * The crowd's stars on the performance HUD. At each rating the five stars pop in at double size
 * in a corner lane, hold long enough to read, then shrink in place to a small row that stays
 * until the next rating. A silent crowd (rank 0) shows nothing. Update sets the rating; draw only
 * reads it. The stars are right-aligned to {@code right} and grow from the top row {@code top},
 * so the lane never reaches the highway, callouts or meters.
 */
public final class CrowdView {
    /** Ticks between stars appearing, the hold at double size, and the shrink to the resting row. */
    static final int STAR_STEP = 4, HOLD_TICKS = 150, SHRINK_TICKS = 8, FADE_TICKS = 8;
    /** Star width, and the pitch of the small and popped rows; the art is 9 pixels square. */
    static final int STAR = 9, PITCH = 12, POP_PITCH = 20;

    private int rank = -1;
    private long shownAt = Long.MIN_VALUE / 2;

    public void reset() { rank = -1; shownAt = Long.MIN_VALUE / 2; }

    /** A new rating at {@code ticks}; rank 0 clears the stars. */
    public void show(int rank, long ticks) { this.rank = rank; shownAt = ticks; }

    public int rank() { return rank; }

    /** Pixels the popped stars take, so callers can keep their lane clear. */
    public static int popWidth() { return 4 * POP_PITCH + STAR * 2; }
    public static int popHeight() { return STAR * 2; }

    public void draw(SceneCanvas c, int right, int top, long ticks, boolean reducedFlashes) {
        if (rank < 1) return;
        long age = ticks - shownAt;
        if (age < 0) return;
        boolean popped = age < HOLD_TICKS + SHRINK_TICKS / 2;
        int scale = popped ? 2 : 1;
        int pitch = popped ? POP_PITCH : PITCH;
        int width = 4 * pitch + STAR * scale;
        int x = right - width;
        // The small row sits level with the middle of the popped stars it came from.
        int y = popped ? top : top + STAR / 2;
        float alpha = (float) Math.min(1, (age + 1) / (double) FADE_TICKS);
        try (var faded = new SceneCanvasTransform(c, 0, 0, alpha)) {
            for (int i = 0; i < 5; i++) {
                // Each earned star arrives in turn, as on the results screen; reduced flashes shows them together.
                boolean arrived = reducedFlashes || !popped || age >= (long) i * STAR_STEP;
                if (!arrived) continue;
                SitarUi.star(faded, x + i * pitch, y, i < rank, scale);
            }
        }
    }
}
