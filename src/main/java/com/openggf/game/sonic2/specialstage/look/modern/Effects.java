package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;

/**
 * Bursts, ripples, shadows and the air rushing past. All of it follows from the frame: what
 * happened, where, and how long ago. An event's id seeds its own pattern.
 */
final class Effects {
    static final int STAR = 0, GLOW = 1, FIRE = 2, RAYS = 3, HALO = 4;
    static final int SHADOW = 0, RIPPLE = 1, POOL = 2;
    /** Pictures per second at full speed. A burst drifts along with the player who caused it. */
    private static final double PACE = 7.8;
    private static final double[] GOLD = {1, 0.72, 0.12}, CREAM = {1, 0.93, 0.70}, HOT = {1, 0.45, 0.06}, WHITE = {1, 1, 1};

    final Floats glints = new Floats(), behind = new Floats(), marks = new Floats(), streaks = new Floats();
    /** The checkpoint's light on its way down the pipe: pictures past the base, and its strength. */
    double wave, waveLight;

    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] middle = new double[3];
    private HalfpipeFrame frame;
    private double base;

    /** The same number for the same seed, 0..1. */
    static double random(long seed, int i) {
        long h = (seed * 0x9E3779B97F4A7C15L + i) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 32) & 0xFFFFFF) / (double) 0x1000000;
    }

    static double ease(double x) {
        double t = Math.max(0, Math.min(1, x));
        return t * t * (3 - 2 * t);
    }

    void gather(HalfpipeFrame newFrame, double newBase) {
        frame = newFrame;
        base = newBase;
        glints.clear();
        behind.clear();
        marks.clear();
        streaks.clear();
        waveLight = 0;
        for (HalfpipeFrame.Event e : frame.events) {
            switch (e.kind) {
                case RING -> taken(e);
                case BOMB -> blast(e);
                case LAND -> ripple(e, 0.50, 6, 34, 0.55);
                case JUMP -> ripple(e, 0.34, 4, 20, 0.35);
                case CHECKPOINT -> {
                    if (e.age < 1.4) {
                        wave = frame.s - base + 1.5 + 24 * e.age;
                        waveLight = ease(e.age * 6) * (1 - ease((e.age - 0.7) / 0.7));
                    }
                }
                default -> { }
            }
        }
        air();
    }

    private void middle(double s, double degrees, double radius) {
        frame.track.pose(s, pose).around(degrees, radius, middle);
        for (int i = 0; i < 3; i++) middle[i] -= frame.camera.eye[i];
    }

    /** {@code x} and {@code y} are off the middle, to the right and up on the screen. */
    void glint(int kind, double[] at, double x, double y, double wide, double high, double turn, double age, double[] colour, double light, double seed) {
        // Only sparks pass in front of the players. Fire and light stay behind them and leave them their own colours.
        add(kind == STAR ? glints : behind, kind, at, x, y, wide, high, turn, age, colour, light, seed);
    }

    private void add(Floats to, int kind, double[] at, double x, double y, double wide, double high, double turn, double age, double[] colour, double light, double seed) {
        double[] r = frame.camera.right, u = frame.camera.up;
        to.add(at[0] + r[0] * x + u[0] * y, at[1] + r[1] * x + u[1] * y, at[2] + r[2] * x + u[2] * y, kind,
                wide, high, turn, age, colour[0] * light, colour[1] * light, colour[2] * light, 0, seed);
    }

    void mark(int kind, double degrees, double wide, double s, double length, double[] colour, double strength, double age) {
        marks.add(degrees, wide, s - base, length, colour[0], colour[1], colour[2], strength, kind, age);
    }

    private void taken(HalfpipeFrame.Event e) {
        double t = e.age / 0.30;
        if (t >= 1) return;
        middle(e.s + PACE * e.age * 0.88, e.degrees, HalfpipeTrack.ITEM_RADIUS - 0.2 * e.age);
        double out = 1 - (1 - t) * (1 - t) * (1 - t);
        glint(GLOW, middle, 0, 0, 0.20, 0.20, 0, t, GOLD, 0.35 * Math.max(0, 1 - 2 * t), 0);
        glint(HALO, middle, 0, 0, 0.11 + 0.13 * out, 0.11 + 0.13 * out, 0, t, CREAM, 0.17 * (1 - t) * (1 - t), 0);
        for (int i = 0; i < 5; i++) {
            double a = 2 * Math.PI * (i + random(e.id, i)) / 5, far = 0.09 + (0.07 + 0.13 * random(e.id, i + 20)) * out;
            double size = (0.026 + 0.036 * random(e.id, i + 40)) * Math.pow(1 - t, 0.6);
            // Most of them pass behind the players, who keep their own colours.
            add(i < 2 ? glints : behind, STAR, middle, Math.cos(a) * far, Math.sin(a) * far - 0.05 * t * t, size, size * 1.25,
                    (random(e.id, i + 60) - 0.5) * 1.2 * t, t, GOLD, 1, 0);
        }
    }

    /** Little larger than the ROM's and over as soon, in 0.18 seconds, but for a last few sparks: the next bomb may be right behind. */
    private void blast(HalfpipeFrame.Event e) {
        if (e.age >= 0.42) return;
        double s = e.s + PACE * e.age * 0.80;
        middle(s, e.degrees, HalfpipeTrack.ITEM_RADIUS);
        double hot = ease(1 - e.age / 0.20);
        glint(GLOW, middle, 0, 0, 0.46, 0.46, 0, 0, HOT, 0.70 * hot, 0);
        for (int i = 0; i < 6; i++) {
            double own = (e.age - 0.005 * i) / 0.158;
            if (own < 0 || own >= 1) continue;
            double a = i * 2.4 + 6 * random(e.id, 1), fast = 1 - (1 - own) * (1 - own), out = i == 5 ? 0 : 0.035 + 0.06 * fast;
            double size = (i == 5 ? 0.130 : 0.092) * (0.65 + 0.40 * Math.sqrt(own));
            glint(FIRE, middle, Math.cos(a) * out * 1.3, Math.sin(a) * out * 0.8, size, size, 0, own, WHITE, 1, random(e.id, i + 90) * 9);
        }
        for (int i = 0; i < 12; i++) {
            double own = e.age / (0.20 + 0.22 * random(e.id, i + 30));
            if (own >= 1) continue;
            double a = 2 * Math.PI * (i + random(e.id, i + 10)) / 12, far = 0.08 + (0.22 + 0.26 * random(e.id, i + 50)) * (1 - (1 - own) * (1 - own));
            glint(STAR, middle, Math.cos(a) * far, Math.sin(a) * far - 0.18 * own * own, 0.05 * (1 - own), 0.018 * (1 - own), a, own, HOT, 1, 0);
        }
        mark(POOL, e.degrees, 32, s, 0.55, HOT, 0.45 * hot, 0);
        double w = e.age / 0.20, wide = 8 + 20 * Math.sqrt(w);
        if (w < 1) mark(RIPPLE, e.degrees, wide, s, wide * 0.0126, HOT, 0.40 * (1 - w) * (1 - w), w);
    }

    private void ripple(HalfpipeFrame.Event e, double seconds, double from, double to, double light) {
        double t = e.age / seconds;
        if (t >= 1 || Math.abs(e.degrees) > 92) return;
        double wide = from + (to - from) * Math.sqrt(t);
        mark(RIPPLE, e.degrees, wide, e.s - 0.25 + PACE * e.age * 0.75, wide * 0.0126, WHITE, light * (1 - t) * (1 - t), t);
    }

    /** Threads of light fixed in the air, one or two to a picture. Flying past them is what speed looks like. */
    private void air() {
        double now = frame.s, room = 0.62;
        for (long k = (long) Math.ceil((now + 0.35) / room - 1); k * room < now + 11; k++) {
            double s = (k + random(k, 1)) * room, ahead = s - now;
            if (ahead < 0.35) continue;
            double light = 0.26 * ease((ahead - 0.35) / 1.2) * (1 - ease((ahead - 6) / 5));
            // Along both walls and over the open top, never through the middle of the view.
            double degrees = random(k, 2) * 300 + 30, radius = 0.62 + 0.24 * random(k, 3);
            if (degrees > 90 && degrees < 270) radius += 0.35;
            streaks.add(degrees, radius, s - base, 0.35 + 0.35 * random(k, 4), light);
        }
    }
}
