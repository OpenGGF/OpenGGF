package sonicbros.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;

/**
 * Draws every picture twice across a water line: as it is above the line, and in the water
 * palette below it. Hydrocity's H-blank interrupt swaps the whole palette at the water line
 * (HInt, sonic3k.asm), so a fighter half under water shows both palettes, split on that row.
 * Fills and text pass straight through.
 */
final class WaterCanvas implements SceneCanvas {
    private SceneCanvas c;
    private final StageBuilder.Recolour water;
    private final java.util.Map<SceneImage, SceneImage> wet = new java.util.IdentityHashMap<>();
    private int line;

    WaterCanvas(StageBuilder.Recolour water) {
        this.water = water;
    }

    /** Draws into {@code target} (the host passes a new canvas each frame), splitting at screen row {@code row}. */
    void target(SceneCanvas target, int row) {
        c = target;
        line = row;
    }

    /** Drops recoloured pictures not needed any more, so the cache never outgrows a match. */
    void forget() { if (wet.size() > 4096) wet.clear(); }

    private SceneImage wet(SceneImage image) {
        SceneImage hit = wet.get(image);
        if (hit == null) {
            hit = water.apply(image);
            wet.put(image, hit);
        }
        return hit;
    }

    private boolean above() { return line > 0; }

    private boolean below() { return line < c.height(); }

    @Override public int width() { return c.width(); }

    @Override public int height() { return c.height(); }

    @Override public void clear(int rgb) { c.clear(rgb); }

    @Override public void fill(int x, int y, int w, int h, int argb) { c.fill(x, y, w, h, argb); }

    @Override public void draw(SceneImage image, float x, float y) { draw(image, x, y, SceneDraw.plain()); }

    @Override public void draw(SceneImage image, float x, float y, SceneDraw style) {
        if (image == null) return;
        if (above()) {
            c.clip(0, 0, c.width(), line);
            c.draw(image, x, y, style);
        }
        if (below()) {
            c.clip(0, line, c.width(), c.height() - line);
            c.draw(wet(image), x, y, style);
        }
        c.unclip();
    }

    @Override public void draw(SceneSprite sprite, float x, float y, SceneDraw style) {
        if (sprite == null) return;
        if (above()) {
            c.clip(0, 0, c.width(), line);
            c.draw(sprite, x, y, style);
        }
        if (below()) {
            c.clip(0, line, c.width(), c.height() - line);
            c.draw(new SceneSprite(wet(sprite.image()), sprite.originX(), sprite.originY()), x, y, style);
        }
        c.unclip();
    }

    @Override public void drawRegion(SceneImage image, int sx, int sy, int sw, int sh, float dx, float dy, float dw,
            float dh, SceneDraw style) {
        if (image == null) return;
        if (above()) {
            c.clip(0, 0, c.width(), line);
            c.drawRegion(image, sx, sy, sw, sh, dx, dy, dw, dh, style);
        }
        if (below()) {
            c.clip(0, line, c.width(), c.height() - line);
            c.drawRegion(wet(image), sx, sy, sw, sh, dx, dy, dw, dh, style);
        }
        c.unclip();
    }

    @Override public void text(String text, int x, int y, int argb) { c.text(text, x, y, argb); }

    @Override public int textWidth(String text) { return c.textWidth(text); }

    @Override public void clip(int x, int y, int w, int h) { c.clip(x, y, w, h); }

    @Override public void unclip() { c.unclip(); }
}
