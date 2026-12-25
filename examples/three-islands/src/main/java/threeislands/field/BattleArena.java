package threeislands.field;

import com.openggf.mods.scene.SceneBackground;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;

/**
 * Where an outdoor battle is fought: a flat stretch of the zone's own act, seen side-on the way
 * the stock game shows it. The act's background runs through the engine's native scanline
 * scroll handler at the stretch's real level coordinates, and the act's foreground blocks are
 * drawn over it from the level kit, so a fight in Angel Island stands on Angel Island's ground
 * in front of its sea. The stretch is chosen from the act's walking route (the flattest window
 * nearest the encounter's progress through the area); everyone stands on that route's floor.
 */
public final class BattleArena {
    /** Screen row the stretch's mean floor sits on, above the battle's command panel. */
    public static final int FLOOR_ROW = 150;
    private static final int MAX_RISE = 24;

    private final Stage stage;
    private final SceneLevelKit kit;
    private final SceneBackground background;
    private final int width;
    private final int levelX;
    private final int levelY;

    private BattleArena(Stage stage, SceneBackground background, int width, int levelX, int levelY) {
        this.stage = stage;
        this.kit = stage.kit;
        this.background = background;
        this.width = width;
        this.levelX = levelX;
        this.levelY = levelY;
    }

    /**
     * The arena for an encounter {@code progress} (0 to 1) of the way through its area, or null
     * when the act's route has no stretch flat enough for a stage of {@code width} pixels.
     */
    public static BattleArena create(Stage stage, SceneRomArt rom, double progress, int width) {
        FieldPath path = stage.path;
        int span = width + 32;
        int first = path.startX() + 64;
        int last = path.endX() - span - 64;
        if (last <= first) return null;
        int want = (int) Math.round(first + (last - first) * Math.max(0, Math.min(1, progress)));
        int best = Integer.MIN_VALUE;
        int bestScore = Integer.MAX_VALUE;
        for (int x = first; x <= last; x += 16) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            boolean ok = true;
            for (int dx = 0; dx <= span && ok; dx += 4) {
                if (path.airborneAt(x + dx)) ok = false;
                int y = path.floorAt(x + dx);
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                if (hi - lo > MAX_RISE) ok = false;
            }
            if (!ok) continue;
            // Prefer stretches where the act's background shows above the floor: open scenery
            // reads better behind dialogue and fighters than a wall of foreground.
            double open = openness(stage.kit, x, lo, span);
            int score = Math.abs(x - want) / 64 + (hi - lo) * 3 + (int) Math.round((1 - open) * 200);
            if (score < bestScore) {
                bestScore = score;
                best = x;
            }
        }
        if (best == Integer.MIN_VALUE) return null;
        long sum = 0;
        int n = 0;
        for (int dx = 16; dx < span; dx += 8) { sum += path.floorAt(best + dx); n++; }
        int floor = (int) (sum / Math.max(1, n));
        SceneBackground background = rom == null ? null : rom.levelBackground(stage.zone.zone, stage.zone.act);
        return new BattleArena(stage, background, width, best + 16, floor - FLOOR_ROW);
    }

    /** Share of sampled foreground pixels above the floor that are transparent (background shows). */
    private static double openness(SceneLevelKit kit, int x, int floor, int span) {
        int size = kit.blockSize();
        int clear = 0, total = 0;
        for (int dy = 24; dy <= 120; dy += 12) {
            int y = floor - dy;
            if (y < 0) continue;
            for (int dx = 0; dx < span; dx += 16) {
                int px = x + dx;
                int block = kit.block(Math.floorDiv(px, size), Math.floorDiv(y, size));
                total++;
                if (block == 0 || (kit.blockImage(block).pixel(Math.floorMod(px, size), Math.floorMod(y, size)) >>> 24) == 0) clear++;
            }
        }
        return total == 0 ? 0 : clear / (double) total;
    }

    /** Screen row of the floor under screen column {@code x}. */
    public int floorAt(double x) {
        int column = (int) Math.round(Math.max(0, Math.min(width - 1, x)));
        return stage.path.floorAt(levelX + column) - levelY;
    }

    public void draw(SceneCanvas c, long ticks, int shake) {
        int levelX = this.levelX - shake;
        int w = c.width();
        int h = c.height();
        c.clear(kit.palette()[0] & 0xFFFFFF);
        if (background != null) background.draw(c, levelX, levelY, ticks);
        else if (kit.backdrop() != null) c.drawBackdrop(kit.backdrop(), 0, levelX, ticks);
        int size = kit.blockSize();
        for (int row = Math.max(0, Math.floorDiv(levelY, size)); row <= Math.floorDiv(levelY + h, size); row++) {
            for (int col = Math.max(0, Math.floorDiv(levelX, size)); col <= Math.floorDiv(levelX + w, size); col++) {
                int block = kit.block(col, row);
                if (block == 0) continue;
                c.draw(kit.blockImage(block), (float) (col * size - levelX), (float) (row * size - levelY));
            }
        }
    }
}
