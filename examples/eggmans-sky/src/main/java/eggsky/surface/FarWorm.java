package eggsky.surface;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import eggsky.Game;
import eggsky.core.Colour;

/**
 * A second colossus far off in the background dunes: the same ROM Sandworm, small and hazed,
 * burrowing along the horizon in shallow arcs. It is scenery in the background layer, drawn
 * before the terrain and scrolled with the dunes; it never touches the ship.
 */
final class FarWorm {
    private static final int SEGMENTS = 10;
    /** Segment spacing along the path, in sprite pixels. */
    private static final float SPACING = 7;
    private static final float SPEED = 0.6f;
    /** Segments in half a wave: one arch out of the sand. */
    private static final float HALF_WAVE = 6;
    private static final float DEPTH = 0.4f;

    private boolean active;
    private int t;
    private float x0;
    private int dir;
    private float scale;

    /** Starts at screen x {@code sx} (in the dune layer), travelling in {@code dir}. */
    void start(float sx, int dir, float scale) {
        active = true;
        t = 0;
        x0 = sx;
        this.dir = dir >= 0 ? 1 : -1;
        this.scale = scale;
    }

    void update() {
        if (active && ++t > 900) {
            active = false;
        }
    }

    /**
     * Draws the worm with its sand line at screen y {@code horizon}; {@code scroll} is the dune
     * layer's horizontal scroll since the start, {@code haze} the sky colour it fades toward.
     */
    void draw(Game g, SceneSpriteSet set, SceneCanvas c, float horizon, float scroll, int haze, int tint) {
        if (!active || set == null || set.frameCount() == 0) {
            return;
        }
        int bodyFrame = Math.min(set.frameCount() - 1, 1);
        SceneSprite head = g.art.frame(set, "colossus:0", 0);
        SceneSprite body = g.art.frame(set, "colossus:" + bodyFrame, bodyFrame);
        int hazed = Colour.lerp(tint, haze, DEPTH);
        SceneDraw style = SceneDraw.plain().withScale(scale).withFlipX(dir > 0).withTint(hazed);
        // Every segment follows the head's path: a sine along the ground whose crests arch the
        // body out of the sand and whose troughs bury it.
        float spacing = SPACING * scale;
        float half = HALF_WAVE * spacing;
        float amp = 11 * scale;
        c.clip(0, 0, g.width, Math.max(0, Math.round(horizon)));
        for (int k = SEGMENTS - 1; k >= 0; k--) {
            SceneSprite sprite = k == 0 ? head : body;
            if (sprite == null) {
                continue;
            }
            float along = t * SPEED - k * spacing;
            float sx = x0 + dir * along - scroll;
            float sy = horizon + 5 * scale - amp * (float) Math.sin(along * Math.PI / half);
            c.draw(sprite, sx, sy, style);
        }
        c.unclip();
        // Puffs of sand where the body breaks the surface.
        for (int k = 0; k < SEGMENTS; k++) {
            float along = t * SPEED - k * spacing;
            float wave = (float) Math.sin(along * Math.PI / half);
            if (Math.abs(wave) < 0.3f && (t + k) % 2 == 0) {
                float sx = x0 + dir * along - scroll;
                c.fill(Math.round(sx - 4 * scale), Math.round(horizon) - 1, Math.round(8 * scale), 2,
                        Colour.alpha(Colour.lerp(0xFFF0D8A0, haze, DEPTH), 170));
            }
        }
    }
}
