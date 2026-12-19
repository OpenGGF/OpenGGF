package eggsky.surface;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import eggsky.Game;
import eggsky.core.Colour;
import eggsky.core.Rng;
import eggsky.core.Sound;
import eggsky.world.Planet;

/**
 * The ocean of an aquatic world: everything below the planet's sea level is under water. The
 * water tints what is under it, drags the Egg Mobile, fills with rising bubbles and splashes
 * when the pod crosses the surface.
 */
final class Sea {
    /** A light haze over everything beneath the surface (the pod and particles included). */
    private static final int WATER = 0x30002090;
    /** Open water behind the scenery: the deep blue of a flooded zone. */
    private static final int DEPTHS = 0xC0083C98;
    /** A lighter deep-water wash over the act's own underwater scenery. */
    private static final int DEPTHS_OVER_ART = 0x50083C98;
    /** Submerged art keeps its contrast but shifts toward blue, as a zone's underwater palette does. */
    private static final float SHIFT_R = 0.42f;
    private static final float SHIFT_G = 0.66f;
    private static final int SURFACE = 0xE0D0F4FF;
    private static final int SURFACE_SHADE = 0x8060A8F0;
    private static final int BUBBLE = 0xD0D8F4FF;

    private final Planet planet;
    private boolean shipUnder;
    private boolean known;

    Sea(Planet planet) {
        this.planet = planet;
    }

    boolean present() {
        return planet.seaLevel != Planet.NO_SEA;
    }

    boolean under(float worldY) {
        return present() && worldY > planet.seaLevel;
    }

    /** Water drag, bubbles and splashes for one tick. */
    void update(SurfaceMode s, Game g, Ship ship, Rng rng) {
        if (!present()) {
            return;
        }
        boolean under = ship.y > planet.seaLevel;
        if (known && under != shipUnder && Math.abs(ship.vy) > 0.4f) {
            splash(s, g, ship.x, ship.vy);
        }
        shipUnder = under;
        known = true;
        if (under) {
            ship.vx *= 0.97f;
            ship.vy *= 0.95f;
            if (g.ticks % 3 == 0) {
                bubble(s, ship.x - ship.facing * (ship.halfWidth + 4) + rng.range(-3f, 3f), ship.y + rng.range(-6f, 6f), rng);
            }
        }
        // Bubbles rising from the sea floor across the view.
        if (g.ticks % 4 == 0) {
            float x = s.camX + rng.range(-g.width / 2f, g.width / 2f);
            float y = s.camY + g.height + 4;
            if (y > planet.seaLevel + 8) {
                bubble(s, x, y, rng);
            }
        }
    }

    private void bubble(SurfaceMode s, float x, float y, Rng rng) {
        float rise = rng.range(0.45f, 0.9f);
        int life = (int) Math.max(8, Math.min(320, (y - planet.seaLevel) / rise));
        s.particles.add(x, y, rng.range(-0.1f, 0.1f), -rise, 0, rng.range(1f, 2.5f), BUBBLE, life, false);
    }

    private void splash(SurfaceMode s, Game g, float x, float vy) {
        g.sound.sfx(Sound.SPLASH, 8);
        float y = planet.seaLevel;
        float power = Math.min(4f, 1.5f + Math.abs(vy) * 0.6f);
        s.particles.burst(x, y, 26, power, 0xFFE8F8FF, 0xFF80C0FF, 0.14f, 34, (long) (x * 17 + g.ticks));
    }

    /** A draw tint for something under water. */
    static int submerged(int tint) {
        return Colour.argb(255, Math.round(Colour.r(tint) * SHIFT_R), Math.round(Colour.g(tint) * SHIFT_G),
                Colour.b(tint));
    }

    /** Fills the open water behind the terrain. */
    void drawDepths(SceneCanvas c, Game g, float cy, double scrollX, int tint) {
        if (!present()) {
            return;
        }
        int surface = Math.round(planet.seaLevel - cy);
        int top = Math.max(0, surface);
        if (top >= g.height) {
            return;
        }
        SceneImage bg = planet.deepBackdrop;
        if (bg != null) {
            // The act's underwater scenery, with its own parallax bands, sinking slowly as the
            // camera dives. Rows come from the art's first band down, wrapping its height.
            SceneDraw style = SceneDraw.plain().withTint(submerged(tint));
            int first = planet.deepBands.isEmpty() ? 0 : planet.deepBands.get(0).height();
            int origin = first + Math.round(Math.max(0, cy - planet.seaLevel) * 0.25f);
            int y = top;
            while (y < g.height) {
                int src = Math.floorMod(origin + (y - surface), bg.height());
                SceneBackdrop.Band band = bandAt(src);
                int end = band == null ? bg.height() : band.top() + band.height();
                int rows = Math.min(g.height - y, Math.min(end, bg.height()) - src);
                double speed = band == null ? 0.25 : band.speed();
                int col = (int) Math.floorMod((long) Math.floor(scrollX * speed), (long) bg.width());
                int done = 0;
                while (done < g.width) {
                    int run = Math.min(bg.width() - col, g.width - done);
                    c.drawRegion(bg, col, src, run, rows, done, y, run, rows, style);
                    done += run;
                    col = 0;
                }
                y += Math.max(1, rows);
            }
        }
        c.fill(0, top, g.width, g.height - top, bg != null ? DEPTHS_OVER_ART : DEPTHS);
    }

    private SceneBackdrop.Band bandAt(int row) {
        for (SceneBackdrop.Band b : planet.deepBands) {
            if (row >= b.top() && row < b.top() + b.height()) {
                return b;
            }
        }
        return null;
    }

    /** Hazes the submerged part of the view and draws the moving surface. */
    void draw(SceneCanvas c, Game g, float cy) {
        if (!present()) {
            return;
        }
        int top = Math.round(planet.seaLevel - cy);
        if (top >= g.height) {
            return;
        }
        int y0 = Math.max(0, top);
        c.fill(0, y0, g.width, g.height - y0, WATER);
        if (top < -2) {
            return;
        }
        // Caustic glints just under the surface.
        for (int i = 0; i < 26; i++) {
            long h = Rng.mix(i * 0x51ED27L);
            float drift = 0.2f + ((h >>> 20) & 31) / 60f;
            int x = (int) Math.floorMod((long) ((h & 0x3FF) + g.ticks * drift), (long) g.width);
            int y = top + 4 + (int) ((h >>> 10) % 46);
            int a = 40 + (int) (Math.abs(Math.sin(g.ticks * 0.05 + i)) * 90);
            c.fill(x, y, 4 + (int) ((h >>> 30) & 7), 1, Colour.alpha(0xFFB0E0FF, a));
        }
        for (int x = 0; x < g.width; x += 4) {
            int wy = top + (int) Math.round(Math.sin((x + g.ticks * 1.6) * 0.06) * 1.5);
            c.fill(x, wy, 4, 1, SURFACE);
            c.fill(x, wy + 1, 4, 2, SURFACE_SHADE);
        }
    }
}
