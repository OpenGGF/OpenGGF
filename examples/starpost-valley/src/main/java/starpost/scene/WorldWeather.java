package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import starpost.core.Game;

/** Shared weather presentation; repeated/skipped draws never advance rules or play sounds. */
public final class WorldWeather {
    private WorldWeather() {}
    /** A scene view scrolled to world x {@code cameraX}; its snow drifts past at the view's scroll. */
    public static void draw(Game game, long ticks, SceneCanvas canvas, float cameraX) {
        drawWeather(game, ticks, canvas, cameraX, 0);
        drawSky(game, ticks, canvas);
    }

    /**
     * Rain, storm and snow, over the whole picture. {@code cameraX/Y} is the world position at the
     * picture's top left: snow hangs in the world and scrolls by parallax, so it never rides along
     * with a moving camera.
     */
    public static void drawWeather(Game game, long ticks, SceneCanvas canvas, float cameraX, float cameraY) {
        if (game.raining) drawRain(ticks, canvas, game.weather == Game.STORM);
        else if (game.weather == Game.SNOW) snowfall(ticks, canvas, cameraX, cameraY);
    }

    /** The night sky's aurora; acts draw it behind their terrain. */
    public static void drawSky(Game game, long ticks, SceneCanvas canvas) {
        // The aurora fades in with the night palette's weight rather than switching on.
        float night = starpost.core.Daylight.night(game.calendar);
        if (game.aurora && night > 0) drawAurora(ticks, canvas, night);
    }

    private static void drawRain(long ticks, SceneCanvas canvas, boolean storm) {
        long seed = ticks * 7;
        int drops = storm ? 140 : 70;
        for (int i = 0; i < drops; i++) {
            int x = (int) ((i * 97 + seed * (storm ? 5 : 3)) % (canvas.width() + 40)) - 20;
            int y = (int) ((i * 53 + seed * 9) % (canvas.height() + 20)) - 10;
            canvas.fill(x, y, 1, storm ? 8 : 6, 0x806DB6FF);
        }
        canvas.fill(0, 0, canvas.width(), canvas.height(), storm ? 0x38000820 : 0x20001848);
        // Lightning: a flash every few seconds, and the shield's crackle with it.
        if (storm) {
            long phase = ticks % 400;
            if (phase < 4 || phase >= 10 && phase < 12) {
                canvas.fill(0, 0, canvas.width(), canvas.height(), 0x90FFFFFF);
            }
        }
    }

    /** A snowflake for each 32x32 pixels of picture, so 4:3 and widescreen views snow alike. */
    static final int SNOW_AREA_PER_FLAKE = 32 * 32;
    /** Depth layers 0-2, far to near: scroll factor, fall speed (pixels a frame) and alpha. */
    private static float snowParallax(int layer) { return layer == 0 ? 0.5f : layer == 1 ? 0.75f : 1f; }
    private static float snowFall(int layer) { return layer == 0 ? 0.45f : layer == 1 ? 0.7f : 1f; }
    private static int snowAlpha(int layer) { return layer == 0 ? 0xB0 : layer == 1 ? 0xD8 : 0xF8; }
    /** A light breeze to the right, scaled by depth like the scroll. */
    private static final float SNOW_WIND = 0.2f;

    /**
     * Snowfall: each flake has its own hashed place, depth layer, fall speed and sway, and keeps
     * its own steady motion through the world. The picture shows the field through the camera,
     * scrolled by the flake's layer depth (parallax), and the field repeats every picture width and
     * height, so it covers the view evenly at any camera speed with no flake reset or regrouped.
     * Mod presentation with no ROM counterpart: Ice Cap has snow piles and the board's spray
     * (Obj_ICZSnowPile, Obj_ICZSnowdust) but no falling weather, so this draws plain one- and
     * two-pixel flakes.
     */
    public static void snowfall(long ticks, SceneCanvas canvas, float cameraX, float cameraY) {
        int spanX = canvas.width() + 16, spanY = canvas.height() + 16;
        int flakes = Math.max(1, canvas.width() * canvas.height() / SNOW_AREA_PER_FLAKE);
        for (int i = 0; i < flakes; i++) {
            int layer = (int) (unit(i, 3) * 3);
            float depth = snowParallax(layer);
            double fall = snowFall(layer) * (0.8 + 0.4 * unit(i, 4));
            double swayPeriod = 90 + 120 * unit(i, 5);
            double sway = (1.5 + 2.5 * unit(i, 6)) * depth
                    * Math.sin(ticks * (2 * Math.PI / swayPeriod) + unit(i, 7) * 2 * Math.PI);
            double x = unit(i, 1) * spanX + SNOW_WIND * depth * ticks + sway - cameraX * depth;
            double y = unit(i, 2) * spanY + fall * ticks - cameraY * depth;
            int sx = (int) wrap(x, spanX) - 8, sy = (int) wrap(y, spanY) - 8;
            int size = layer == 2 && unit(i, 8) < 0.5 ? 2 : 1;
            canvas.fill(sx, sy, size, size, snowAlpha(layer) << 24 | 0xFFFFFF);
        }
    }

    /** {@code v} wrapped into [0, span). */
    static double wrap(double v, int span) { return v - Math.floor(v / span) * span; }

    /** A stable pseudo-random value in [0, 1) for flake {@code i}'s property {@code salt}. */
    static double unit(int i, int salt) {
        long z = (i * 0x9E3779B97F4A7C15L) ^ (salt * 0xBF58476D1CE4E5B9L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    /** The Emerald Aurora: green and cyan curtains rippling over the night sky. */
    private static void drawAurora(long ticks, SceneCanvas canvas, float strength) {
        int w = canvas.width();
        for (int x = 0; x < w; x += 4) {
            double wave = Math.sin((x + ticks * 0.8) / 37.0) + Math.sin((x - ticks * 0.5) / 23.0);
            int top = 18 + (int) (wave * 8);
            int height = 40 + (int) (Math.sin((x + ticks) / 51.0) * 14);
            int colour = (x / 4 % 3 == 0 ? Math.round(0x50 * strength) << 24 | 0x49FF92
                    : Math.round(0x40 * strength) << 24 | 0x24DBDB);
            canvas.fill(x, top, 4, height, colour);
        }
    }

}
