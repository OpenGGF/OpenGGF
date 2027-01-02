package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;

import java.util.Arrays;

import static com.openggf.game.soniccd.special.CdCourse.Part;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;
import static com.openggf.game.soniccd.special.CdSpecialStageCamera.*;
import static com.openggf.platform.gl.GL.*;
import static java.lang.Math.*;

/** All the solid things on and above the track, including their reflections. */
final class CdMachines implements LookKit.Resource {
    private static final int LEVELS = 3, KINDS = Part.GRATE.ordinal(), SAUCER = 0;
    // Distances to the eye. At the far cut the machine has blended into
    // the mipmapped floor (cd/machine.frag). Reflections stop one band sooner.
    private static final int NEAR = 208, MIDDLE = 490, FAR = 1080;
    private static final double[] OPEN = {0, 0.36, 0.72, 1};

    private final CdCourse course;
    private final double[] widths;
    private final long[] order;
    private final Batch[] batches = new Batch[LEVELS * KINDS];
    private final Copies shadows = new Copies(new int[0], null, new int[]{3, 2}, 8);
    private final Floats spots = new Floats();
    private final CdMachineHit[] contact;

    private static final class Batch {
        final Copies copies;
        final Floats places = new Floats(), reflected = new Floats();

        Batch(float[] shape, int room) {
            copies = new Copies(new int[]{3, 3, 3}, shape, new int[]{4, 4}, room);
        }
    }

    CdMachines(CdCourse course, double[] widths) {
        this.course = course;
        this.widths = widths;
        order = new long[course.machines.size()];
        contact = new CdMachineHit[order.length];
        int[] counts = new int[KINDS];
        counts[SAUCER] = 7;
        for (var m : course.machines) counts[m.part().ordinal()]++;
        for (int lod = 0; lod < LEVELS; lod++) {
            for (Part part : Part.values()) {
                int kind = part.ordinal();
                if (kind >= KINDS || counts[kind] == 0) continue;
                var mesh = new CdMachineMesh(lod);
                float[] shape = kind == SAUCER ? mesh.saucer() : mesh.shape(part);
                batches[lod * KINDS + kind] = new Batch(shape, counts[kind]);
            }
        }
    }

    void place(CdLookFrame f, float width) {
        for (Batch b : batches) if (b != null) {
            b.places.clear();
            b.reflected.clear();
        }
        spots.clear();
        contacts(course, f.tick.hits(), contact);
        var eye = f.eye.camera();
        double opening = width / (2.0 * FOCAL);
        int count = 0;
        for (int i = 0; i < order.length; i++) {
            var m = course.machines.get(i);
            double x = m.x() - eye.x(), y = m.y() - eye.y();
            double ahead = x * eye.sin() - y * eye.cos() + BEHIND, side = x * eye.cos() + y * eye.sin();
            double r2 = ahead * ahead + side * side;
            double radius = 23 * m.part().size();
            if (r2 >= FAR * FAR || ahead + radius < 8 || abs(side) > (ahead + radius) * opening + radius) continue;
            // The bottom of the closest machine can be below the picture even
            // when its cap is visible. Reject only when the cap is out too.
            if ((ahead + radius) * (224 - HORIZON) < (eye.height() - 18) * FOCAL) continue;
            order[count++] = ((long) r2 << 32) | i;
        }
        Arrays.sort(order, 0, count);
        double door = door(f);
        for (int j = 0; j < count; j++) {
            int i = (int) order[j];
            long r2 = order[j] >>> 32;
            int lod = r2 < NEAR * NEAR ? 0 : r2 < MIDDLE * MIDDLE ? 1 : 2;
            place(f, course.machines.get(i), contact[i], lod, door);
        }
        for (var a : f.cast) {
            if (a.kind() == UFO) saucer(f, a, eye, opening);
            if (a.kind() == SONIC_SHADOW) {
                double high = max(eye.height() - CdSpecialStageSonic.GROUND_Z / 8.0, 0);
                shadow(eye.x(), eye.y(), 7.5 * (1 + high / 90), 0.62 * max(1 - high / 120, 0.35));
            }
        }
    }

    /** For each machine the hit that set it off last. A plate can trigger on several successive updates. Its ram only fires once. */
    static void contacts(CdCourse course, CdMachineHit hits, CdMachineHit[] first) {
        Arrays.fill(first, null);
        int[] latest = new int[first.length];
        for (var h = hits; h != null; h = h.next()) {
            int i = course.machines.indexOf(h.which(course));
            if (i < 0) continue;
            if (first[i] == null || h.update() > latest[i] + 1) first[i] = h;
            latest[i] = h.update();
        }
    }

    // AnimateStamps (scddisasm/src/Special Stage/Sub.asm:1240-1279)
    // advances the plates every second update. Ease between the four openings.
    static double door(CdLookFrame f) {
        int i = f.tick.cells().hazard;
        double t = min(1, ((f.tick.update() & 1) + f.fraction) / 2);
        return 13.5 * (OPEN[i] + (OPEN[(i + 1) & 3] - OPEN[i]) * t * t * (3 - 2 * t));
    }

    private void place(CdLookFrame f, CdCourse.Machine m, CdMachineHit h, int lod, double door) {
        double travel = m.part() == Part.DOOR ? door : 0, flash = 0, angle = f.time * 9;
        if (h != null) {
            double t = 3 * (f.tick.update() - h.update() + f.fraction);
            switch (m.part()) {
                case RAIL, STAR -> {
                    travel = exp(-t / 9) * cos(0.62 * t);
                    flash = exp(-t / 11);
                }
                case SPRING -> {
                    travel = t < 9 ? min(7.5, 3 * t) : 7.5 * exp(-(t - 9) / 10) * cos(0.42 * (t - 9));
                    flash = exp(-t / 12);
                }
                case LAUNCHER -> {
                    double back = max(1 - (t - 16) / 34, 0);
                    travel = 7 * (t < 16 ? min(t / 5, 1) : back * back);
                    flash = exp(-t / 14);
                }
                case BOOSTER -> flash = exp(-t / 12);
                case FAN -> {
                    // Four extra blades pass while the updraft dies away.
                    double remain = max(0, 1 - t / 48);
                    angle += PI * (1 - remain * remain);
                    flash = exp(-t / 16);
                }
                default -> { }
            }
        }
        int kind = m.part().ordinal();
        Batch batch = batches[lod * KINDS + kind];
        batch.places.add(m.x(), m.y(), m.turn(), kind, travel, flash, angle, f.time * 9);
        if (lod < 2 && (m.part() == Part.RAIL || m.part() == Part.STAR)) {
            batches[(lod + 1) * KINDS + kind].reflected.add(m.x(), m.y(), m.turn(), kind, travel, flash, 0, 0);
        }
    }

    private void saucer(CdLookFrame f, CdLookFrame.Actor a, CdSpecialStageCamera eye, double opening) {
        var u = f.flights.get(a.id());
        if (u.routine() != 1 && u.timer() != 60) return;
        double x = u.x() - eye.x(), y = u.y() - eye.y();
        double ahead = x * eye.sin() - y * eye.cos() + BEHIND;
        if (ahead < 14) return;
        double d = min(hypot(x, y), widths.length - 1);
        int i = min((int) d, widths.length - 2);
        double span = widths[i] + (widths[i + 1] - widths[i]) * (d - i);
        double r = span * ahead / (2 * FOCAL * 1.045);
        if (abs(x * eye.cos() + y * eye.sin()) > (ahead + r) * opening + r) return;
        int lod = d < 300 ? 0 : d < 700 ? 1 : 2;
        double foot = (f.eye.z() - f.eye.previousZ() + 0x140) / 8;
        // RunObjects (scddisasm/src/Special Stage/Sub.asm:637-650) gives Sonic priority
        // over the 3D queue. The mesh retains that ordering as he breaks through it.
        // ObjUFO_Init (scddisasm/src/Special Stage/Objects/UFO/Main.asm:175-181)
        // selects the stripe colour by prize. Only the bulbs chase round the belt.
        double blink = ((int) ((f.tick.update() * 3 + f.fraction * 3) / 8) + u.slot()) & 1;
        double turn = f.time * (u.slot() % 2 == 0 ? -0.84 : 0.84) + u.slot();
        for (int k = 0; k < 2; k++) {
            var b = batches[min(lod + k, 2) * KINDS + SAUCER];
            (k == 0 ? b.places : b.reflected).add(u.x(), u.y(), r, SAUCER, foot, blink, turn, u.time() ? 1 : -u.item());
        }
        shadow(u.x(), u.y(), r * 0.72, 0.50);
    }

    private void shadow(double x, double y, double radius, double opacity) {
        int type = course.map.type((int) x >> 5, (int) y >> 5);
        spots.add(x, y, type == 3 ? -9 : type == 4 ? 3.2 : 0, radius, type == 3 ? opacity * 0.6 : opacity);
    }

    void draw(boolean reflected) {
        for (var b : batches) if (b != null) {
            var list = reflected ? b.reflected : b.places;
            if (!list.empty()) b.copies.of(list).draw(GL_TRIANGLES);
        }
    }

    void shadows() { shadows.of(spots).draw(GL_TRIANGLE_STRIP); }
    void rehearse() {
        // Not a saucer: where one stands decides its shape.
        var one = new Floats().add(0, 0, 0, Part.RAIL.ordinal(), 0, 0, 0, 0);
        for (var b : batches) if (b != null) b.copies.of(one).draw(GL_TRIANGLES);
    }
    void rehearseShadows() { shadows.rehearse(GL_TRIANGLE_STRIP); }

    @Override public void close() {
        for (var b : batches) if (b != null) b.copies.close();
        shadows.close();
    }
}
