package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;

import java.util.function.DoubleUnaryOperator;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;
import static com.openggf.game.specialstage.look.modern.Sparks.random;
import static com.openggf.platform.gl.GL.*;
import static java.lang.Math.*;

/**
 * Camera-facing effects. All lifetimes are read from that picture's slots.
 * Draw oldest smoke first and never make it write depth.
 */
final class CdEffects implements LookKit.Resource {
    private static final int SMOKE = 0, EARTH = 1, BALL = 2, FOAM = 3, DROP = 4, SPARK = 5, BOX = 6;
    private final Copies faces = new Copies(new int[0], null, new int[]{4, 4}, 96);
    private final Floats behind = new Floats(), front = new Floats();

    void place(CdLookFrame f, double sunk, DoubleUnaryOperator depth) {
        behind.clear();
        front.clear();
        // ObjExplosion_Init (scddisasm/src/Special Stage/Objects/Explosion/Main.asm:45-69).
        // Twelve updates, 36 pictures. A freed slot can light again at a different place.
        for (int i = 11; i >= 0; i--) {
            for (var a : f.cast) if (a.kind() == EXPLOSION && a.age() == i) {
                double age = min(1, (a.age() + f.fraction + 1.0 / 6) / 12);
                double seed = a.id() * 5 + (f.tick.update() - a.age()) % 97;
                paint(behind, a.x(), a.y(), 25, 25, SMOKE, age, depth.applyAsDouble(62), seed);
                if (age < 0.42) sparks(a, age, (int) seed, depth.applyAsDouble(61));
            }
        }
        for (var a : f.cast) {
            double t = a.age() + f.fraction;
            switch (a.kind()) {
                case DUST -> paint(behind, a.x(), a.y() - 5, 11, 11, EARTH,
                        min(1, 0.34 + t / 9), depth.applyAsDouble(60), a.id() * 3 + (f.tick.update() - a.age()) % 89);
                case SONIC -> {
                    if (rolled(a)) {
                        // Centre each of the four views on its update.
                        double turn = -0.35 + PI / 2 * (a.picture() - 1 + f.fraction - 0.5);
                        paint(front, a.x(), a.y() + sunk - 20, 17.5, 17.5, BALL, turn, depth.applyAsDouble(58), 0);
                    }
                }
                default -> { }
            }
        }
        for (var a : f.cast) {
            if (a.kind() == SPLASH) {
                double strength = a.animation() == 0 ? min(1, (a.age() + f.fraction) * 0.60) : 0.65;
                spray(a.x(), a.y() + sunk, f.time * 60, strength, depth.applyAsDouble(57.5));
            }
            if (a.kind() == ITEM) {
                paint(front, a.x(), middle(a), 8.6, 9.6, BOX, 0, depth.applyAsDouble(57), a.animation());
            }
        }
    }

    static boolean rolled(Actor a) { return a.kind() == SONIC && a.animation() == 6; }
    static double middle(Actor a) { return a.y() - a.image().originY + a.image().height / 2.0; }

    private void sparks(Actor a, double age, int seed, double depth) {
        double t = max(0, 1 - age * 2.6);
        for (int i = 0; i < 9; i++) {
            double turn = (i + random(seed, i)) * 2 * PI / 9;
            double d = (25 - 18 * t * t) * (0.75 + 0.25 * random(seed + 3, i));
            paint(behind, a.x() + d * cos(turn), a.y() - d * sin(turn), 3.5, 3.5,
                    SPARK, turn, depth, min(1, (0.42 - age) * 3.5));
        }
    }

    private void spray(double x, double y, double now, double strength, double depth) {
        paint(front, x, y - 22, 30, 40, FOAM, now, depth, strength);
        // Only a drop's own few pixels pay for it. The stream on either
        // side describes a new set of parabolas with each generation.
        int count = isEmbedded() ? 16 : 26;
        for (int i = 0; i < count; i++) {
            double life = 15 + 12 * random(0, i);
            double time = now + random(1, i) * life;
            long generation = (long) (time / life);
            double t = (time - generation * life) / 27;
            double height = (1.9 + 1.55 * random(generation + 3, i)) * t - 3.7 * t * t;
            if (height < 0) continue;
            double dx = (5.3 + t * (13 + 25 * random(generation + 7, i))) * (i % 2 == 1 ? -1 : 1);
            double r = (0.92 + 1.12 * random(5, i)) * (1 - 0.5 * t);
            paint(front, x + dx, y - height * 44, r, r * 1.14, DROP, 0, depth, strength);
        }
    }

    private static void paint(Floats to, double x, double y, double w, double h,
                              int kind, double age, double depth, double seed) {
        to.add(x - 128, y - 112, w, h, kind, age, depth, seed);
    }

    void rehearse() { faces.rehearse(GL_TRIANGLE_STRIP); }
    void behind() { faces.of(behind).draw(GL_TRIANGLE_STRIP); }
    void front() { faces.of(front).draw(GL_TRIANGLE_STRIP); }

    @Override public void close() { faces.close(); }
}
