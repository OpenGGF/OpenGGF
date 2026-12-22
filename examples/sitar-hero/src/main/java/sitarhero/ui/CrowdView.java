package sitarhero.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.SceneCanvasTransform;

/**
 * The crowd's stars on the performance HUD. At each rating the five stars pop in large
 * in a corner lane, hold long enough to read, then shrink in place to a small row that stays
 * until the next rating. A silent crowd (rank 0) shows nothing. Update sets the rating; draw only
 * reads it. The stars are right-aligned to {@code right} and grow from the top row {@code top},
 * so the lane never reaches the highway, callouts or meters.
 */
public final class CrowdView {
    /** Ticks between stars appearing, the hold at full size, and the shrink to the resting row. */
    static final int STAR_STEP = 4, HOLD_TICKS = 150, SHRINK_TICKS = 8, FADE_TICKS = 8;
    /** Outlined star cells (art plus a one-pixel rim each side) and the pitch of each row. */
    static final int STAR = 11, PITCH = 12, POP_STAR = 17, POP_PITCH = 20;
    /**
     * The crowd's own star art, rows separated by '/': the popped star is drawn at its size, never
     * a scaled small one. Shading and the rim are worked out from the silhouette.
     */
    static final String POP_ART = ".......#......./.......#......./......###....../......###....../.....#####...../"
            + "###############/.#############./..###########../...#########.../...#########.../"
            + "...####.####.../..####...####../..###.....###../.###.......###./.##.........##.";
    static final String SMALL_ART = "....#..../....#..../...###.../#########/.#######./..#####../..##.##../.##...##./.#.....#.";
    /** Rim like the HUD lettering's; earned stars in the mod's yellow; empty ones muted but lighter than any sky. */
    static final int RIM = 0xFF08132D, LIGHT = 0xFFFFF7C8, SHADE = 0xFFD9930B,
            EMPTY = 0xFF55658F, EMPTY_LIGHT = 0xFF7D8DB5, EMPTY_SHADE = 0xFF45537A;

    private int rank = -1;
    private long shownAt = Long.MIN_VALUE / 2;

    public void reset() { rank = -1; shownAt = Long.MIN_VALUE / 2; }

    /** A new rating at {@code ticks}; rank 0 clears the stars. */
    public void show(int rank, long ticks) { this.rank = rank; shownAt = ticks; }

    public int rank() { return rank; }

    /** Pixels the popped stars take, rim included, so callers can keep their lane clear. */
    public static int popWidth() { return 4 * POP_PITCH + POP_STAR; }
    public static int popHeight() { return POP_STAR; }

    public void draw(SceneCanvas c, int right, int top, long ticks, boolean reducedFlashes) {
        if (rank < 1) return;
        long age = ticks - shownAt;
        if (age < 0) return;
        boolean popped = age < HOLD_TICKS + SHRINK_TICKS / 2;
        int cell = popped ? POP_STAR : STAR;
        int pitch = popped ? POP_PITCH : PITCH;
        int x = right - (4 * pitch + cell);
        // The small row sits level with the middle of the popped stars it came from.
        int y = popped ? top : top + (POP_STAR - STAR) / 2;
        int fill = SitarUi.nativeType(c) ? SitarUi.CARD_YELLOW : SitarUi.GOLD;
        float alpha = (float) Math.min(1, (age + 1) / (double) FADE_TICKS);
        try (var faded = new SceneCanvasTransform(c, 0, 0, alpha)) {
            for (int i = 0; i < 5; i++) {
                // Each earned star arrives in turn, as on the results screen; reduced flashes shows them together.
                boolean arrived = reducedFlashes || !popped || age >= (long) i * STAR_STEP;
                if (!arrived) continue;
                star(faded, x + i * pitch, y, i < rank, popped, fill);
            }
        }
    }

    /** One outlined star with its cell's top-left at {@code x, y}, drawn as horizontal runs. */
    static void star(SceneCanvas c, int x, int y, boolean earned, boolean popped, int fill) {
        String art = popped ? POP_ART : SMALL_ART;
        int w = art.indexOf('/'), h = (art.length() + 1) / (w + 1);
        for (int row = -1; row <= h; row++) {
            int runStart = -1, runColour = 0;
            for (int col = -1; col <= w + 1; col++) {
                int colour = col > w ? 0 : colour(art, w, h, col, row, earned, popped, fill);
                if (colour == runColour) continue;
                if (runColour != 0) c.fill(x + 1 + runStart, y + 1 + row, col - runStart, 1, runColour);
                runStart = col; runColour = colour;
            }
        }
    }

    private static int colour(String art, int w, int h, int col, int row, boolean earned, boolean popped, int fill) {
        if (!solid(art, w, h, col, row)) {
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) if (solid(art, w, h, col + dx, row + dy)) return RIM;
            return 0;
        }
        boolean up = !solid(art, w, h, col, row - 1), left = !solid(art, w, h, col - 1, row);
        boolean rightEdge = !solid(art, w, h, col + 1, row), down = !solid(art, w, h, col, row + 1);
        int light = earned ? LIGHT : EMPTY_LIGHT, shade = earned ? SHADE : EMPTY_SHADE, body = earned ? fill : EMPTY;
        if (!popped) return up && col <= w / 2 ? light : body;
        // Light falls from the top left; the right and lower edges turn away from it.
        if (left || up && col <= w / 2) return light;
        if (rightEdge || down) return shade;
        return body;
    }

    private static boolean solid(String art, int w, int h, int col, int row) {
        return col >= 0 && col < w && row >= 0 && row < h && art.charAt(row * (w + 1) + col) == '#';
    }
}
