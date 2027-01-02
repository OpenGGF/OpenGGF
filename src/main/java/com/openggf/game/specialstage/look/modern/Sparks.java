package com.openggf.game.specialstage.look.modern;

/** Small lights in the plane facing the camera, some behind the players and some in front. */
public class Sparks {
    public static final int STAR = 0, GLOW = 1, FIRE = 2, RAYS = 3, HALO = 4;
    protected static final double[] GOLD = {1, 0.72, 0.12}, CREAM = {1, 0.93, 0.70}, WHITE = {1, 1, 1};

    public final Floats glints = new Floats(), behind = new Floats();
    private double[] right, up;
    private double scale;

    public void begin(double[] right, double[] up, double scale) {
        this.right = right;
        this.up = up;
        this.scale = scale;
        glints.clear();
        behind.clear();
    }

    /** The same number for the same seed, 0..1. */
    public static double random(long seed, int i) {
        long h = (seed * 0x9E3779B97F4A7C15L + i) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 32) & 0xFFFFFF) / (double) 0x1000000;
    }

    public static double ease(double x) {
        double t = Math.max(0, Math.min(1, x));
        return t * t * (3 - 2 * t);
    }

    /** {@code x} and {@code y} are off the middle, to the right and up on the screen. */
    public void glint(int kind, double[] at, double x, double y, double wide, double high, double turn, double age, double[] colour, double light, double seed) {
        // Only sparks pass in front of the players. Fire and light stay behind them and leave them their own colours.
        add(kind == STAR ? glints : behind, kind, at, x, y, wide, high, turn, age, colour, light, seed);
    }

    private void add(Floats to, int kind, double[] at, double x, double y, double wide, double high, double turn, double age, double[] colour, double light, double seed) {
        double[] r = right, u = up;
        x *= scale;
        y *= scale;
        to.add(at[0] + r[0] * x + u[0] * y, at[1] + r[1] * x + u[1] * y, at[2] + r[2] * x + u[2] * y, kind,
                wide * scale, high * scale, turn, age, colour[0] * light, colour[1] * light, colour[2] * light, 0, seed);
    }

    /** A ring taken, from the first glint to the last in a fraction of a second. */
    public void taken(long id, double[] middle, double t) {
        double out = 1 - (1 - t) * (1 - t) * (1 - t);
        glint(GLOW, middle, 0, 0, 0.20, 0.20, 0, t, GOLD, 0.35 * Math.max(0, 1 - 2 * t), 0);
        glint(HALO, middle, 0, 0, 0.11 + 0.13 * out, 0.11 + 0.13 * out, 0, t, CREAM, 0.17 * (1 - t) * (1 - t), 0);
        for (int i = 0; i < 5; i++) {
            double a = 2 * Math.PI * (i + random(id, i)) / 5, far = 0.09 + (0.07 + 0.13 * random(id, i + 20)) * out;
            double size = (0.026 + 0.036 * random(id, i + 40)) * Math.pow(1 - t, 0.6);
            // Most of them pass behind the players, who keep their own colours.
            add(i < 2 ? glints : behind, STAR, middle, Math.cos(a) * far, Math.sin(a) * far - 0.05 * t * t, size, size * 1.25,
                    (random(id, i + 60) - 0.5) * 1.2 * t, t, GOLD, 1, 0);
        }
    }

    public void facets(double time, double[] point, double size, double won) {
        for (int i = 0; i < 4; i++) {
            // Each facet flares in its own slow time.
            double beat = time * (0.55 + 0.1 * i) + i * 0.37, life = beat - Math.floor(beat), a = random((long) Math.floor(beat), i) * 2 * Math.PI;
            double shine = Math.sin(life * Math.PI), out = size * (0.45 + 0.5 * random((long) Math.floor(beat), i + 9)) * (1 + 1.6 * won * life);
            glint(STAR, point, Math.cos(a) * out, Math.sin(a) * out, size * 0.42 * shine * shine, size * 0.52 * shine * shine, 0, 0, WHITE, 1, 0);
        }
    }
}
