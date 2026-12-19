package eggsky.surface;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import eggsky.Game;
import eggsky.art.FaunaDef;
import eggsky.core.Rng;
import eggsky.core.Sound;
import eggsky.world.Terrain;

/**
 * A colossal Sandworm: Sandopolis's burrowing badnik grown to the size of a hill. On desert
 * worlds it now and then bursts out of the ground near the Egg Mobile, arcs through the air in a
 * spray of sand and dives back under. Its head hurts the pod; the body is scenery. The art is the
 * ROM's own Sandworm in Sandopolis colours.
 */
final class Colossus {
    static final float SCALE = 3.5f;
    private static final int DURATION = 150;
    private static final int SEGMENTS = 11;
    private static final int DELAY = 6;
    private static final float SPAN = 330;
    private static final float HEIGHT = 190;

    private boolean active;
    private int t;
    private float x0;
    private int dir;
    private SceneSpriteSet art;
    private boolean surfaced;
    private boolean dived;
    /** The arc's ground line: the highest floor along its path, so it always clears the dunes. */
    private float base;

    boolean active() {
        return active;
    }

    /** Starts an eruption at world x, travelling in {@code dir} (+1 right, -1 left). */
    void start(Game g, Terrain terrain, float x, int dir) {
        active = true;
        t = 0;
        x0 = x;
        this.dir = dir >= 0 ? 1 : -1;
        surfaced = false;
        dived = false;
        // The ground line is the typical floor along the path (a median, so one tall pillar or
        // pit doesn't lift or sink the whole arc).
        float[] floors = new float[17];
        int n = 0;
        for (int i = 0; i <= 16; i++) {
            int floor = terrain.topFloor(terrain.wrapX(x + this.dir * SPAN * i / 16f));
            if (floor >= 0) {
                floors[n++] = floor;
            }
        }
        java.util.Arrays.sort(floors, 0, n);
        base = n == 0 ? 200 : floors[n / 2];
        g.sound.sfx(Sound.RUMBLE_2, 30);
        g.shake = Math.max(g.shake, 3);
    }

    /** Head position at time {@code tt}; the arc starts and ends below ground. */
    private float[] at(Terrain terrain, float tt) {
        float u = tt / DURATION * 1.36f - 0.18f;
        float x = terrain.wrapX(x0 + dir * SPAN * u);
        float y = base - HEIGHT * 4 * u * (1 - u);
        return new float[] {x, y, u};
    }

    private boolean buried(Terrain terrain, float[] p) {
        int floor = terrain.topFloor(p[0]);
        return floor >= 0 && p[1] > floor + 10;
    }

    void update(SurfaceMode s, Game g, Ship ship) {
        if (!active) {
            return;
        }
        t++;
        Terrain terrain = s.terrain;
        float[] head = at(terrain, t);
        boolean under = buried(terrain, head);
        if (!under && !surfaced) {
            surfaced = true;
            g.sound.sfx(Sound.BOSS_ACTIVATE, 40);
            g.shake = Math.max(g.shake, 6);
            spray(s, head[0], terrain.topFloor(head[0]), 46, g.ticks);
        }
        if (under && surfaced && !dived && head[2] > 0.5f) {
            dived = true;
            g.sound.sfx(Sound.CRASH, 40);
            g.shake = Math.max(g.shake, 7);
            spray(s, head[0], terrain.topFloor(head[0]), 54, g.ticks + 7);
        }
        if (surfaced && !dived) {
            g.shake = Math.max(g.shake, 2.2f);
            // Sand streaming off the body.
            if (g.ticks % 2 == 0) {
                float[] p = at(terrain, t - DELAY * 3);
                s.particles.add(p[0], p[1], dir * -0.4f, 0.6f, 0.08f, 2.5f, 0xFFE0C080, 40, false);
            }
            // A staged cinematic pass never strikes the ship.
            if (!g.cinema && Math.abs(terrain.dx(ship.x, head[0])) < 16 * SCALE && Math.abs(ship.y - head[1]) < 14 * SCALE) {
                s.hurtShip(12, head[0]);
            }
        }
        if (t > DURATION * 1.2f + SEGMENTS * DELAY) {
            active = false;
        }
    }

    private void spray(SurfaceMode s, float x, int floor, int n, long seed) {
        float y = floor < 0 ? 200 : floor;
        s.particles.burst(x, y, n, 4.2f, 0xFFF0D8A0, 0xFFC09858, 0.16f, 46, seed * 31 + (long) x);
        s.particles.burst(x, y, n / 2, 2f, 0xFFFFF0D0, 0xFFD8B070, 0.06f, 70, seed * 17 + (long) x);
    }

    void draw(SurfaceMode s, Game g, SceneCanvas c, float cx, float cy, int tint) {
        if (!active) {
            return;
        }
        SceneSpriteSet set = sprites(g);
        if (set == null || set.frameCount() == 0) {
            return;
        }
        Terrain terrain = s.terrain;
        int headFrame = 0;
        int bodyFrame = Math.min(set.frameCount() - 1, 1);
        SceneSprite head = g.art.frame(set, "colossus:" + headFrame, headFrame);
        SceneSprite body = g.art.frame(set, "colossus:" + bodyFrame, bodyFrame);
        // Tail first so the head draws on top.
        for (int k = SEGMENTS - 1; k >= 0; k--) {
            float[] p = at(terrain, t - k * DELAY);
            if (p[2] < -0.2f || buried(terrain, p)) {
                continue;
            }
            SceneSprite sprite = k == 0 ? head : body;
            if (sprite == null) {
                continue;
            }
            float sx = g.width / 2f + terrain.dx(cx, p[0]);
            float sy = p[1] - cy;
            if (sx < -120 || sx > g.width + 120) {
                continue;
            }
            float scale = k == 0 ? SCALE : SCALE * (1 - k * 0.035f);
            c.draw(sprite, sx, sy, SceneDraw.plain().withScale(scale).withFlipX(dir > 0).withTint(tint));
        }
    }

    private SceneSpriteSet sprites(Game g) {
        if (art == null) {
            FaunaDef def = g.art.fauna.byKey("sandworm");
            if (def == null || g.art.rom(def.game()) == null) {
                return null;
            }
            SceneLevelKit kit = g.art.levelKit("s3k", 8, 0);
            int[] palette = kit == null ? new int[64] : kit.palette();
            art = g.art.creature(def, palette, "colossus:sandworm");
        }
        return art;
    }

    /** Whether a desert world wakes one now (a rare event near a low-flying pod). */
    static boolean wakes(Rng rng, Ship ship, Terrain terrain) {
        int floor = terrain.topFloor(ship.x);
        return floor >= 0 && floor - ship.y < 110 && rng.chance(1.0 / (60 * 75));
    }
}
