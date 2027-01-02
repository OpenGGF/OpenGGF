package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;

import java.util.List;

import static com.openggf.game.sonic2.specialstage.look.modern.Scene.AHEAD;
import static com.openggf.game.sonic2.specialstage.look.modern.Scene.BEHIND;
import static com.openggf.game.sonic2.specialstage.look.modern.Scene.LAST;
import static com.openggf.game.sonic2.specialstage.look.modern.Scene.PER_PICTURE;
import static com.openggf.platform.gl.GL.*;

/** The pipe with its hoops and rails, and the arches of lamps over it. */
final class Track implements AutoCloseable {
    /** Engraved diamonds to a picture of track, as in pipe.frag. */
    private static final double CUT = 0.5;
    /** How far off, in pictures, hoops still stand out from the pipe, and how far off a bracket can be made out. */
    private static final double RELIEF = 14, FITTINGS = 11;
    /** From an end of a rail to its first bracket, in pictures, and how long it may be without a third one. */
    private static final double BRACKET = 0.30, LONG = 2.1;
    /** Lamps to an arch. */
    static final int LAMPS = 7;

    private final Scene scene;
    private final Brush pipe, rail, metal, lamp;
    private LookKit.Mesh pipeMesh;
    private int row;
    private Copies hoops, rails, brackets, arches, lamps;
    private final Floats list = new Floats(), fittings = new Floats();

    Track(Scene scene) {
        this.scene = scene;
        pipe = scene.brush("pipe", "pipe");
        rail = scene.brush("rail", "rail");
        metal = scene.brush("metal", "metal");
        lamp = scene.brush("lamp", "lamp");
        scene.making.add(() -> {
            float[] shape = Shapes.pipe(BEHIND, AHEAD, PER_PICTURE);
            row = shape.length / 4 / ((BEHIND + AHEAD) * PER_PICTURE);
            pipeMesh = new LookKit.Mesh(4).vertices(shape);
        });
        // Each has room for about twice as many as the seven stages ever show at once.
        scene.making.add(() -> {
            hoops = new Copies(new int[] {3}, Shapes.hoop(), new int[] {2}, 16);
            rails = new Copies(new int[] {3, 2}, Shapes.rail(12, 16), new int[] {3}, 40);
        });
        scene.making.add(() -> {
            brackets = new Copies(new int[] {3, 3}, Shapes.bracket(), new int[] {2}, 48);
            arches = new Copies(new int[] {3, 3}, Shapes.arch(36, 6), new int[] {2}, 24);
            lamps = new Copies(new int[] {2}, Shapes.disc(32), new int[] {4}, 160);
        });
        scene.rehearse(true, pipe, () -> {
            pipe.program.set("uHoops", 0);
            pipeMesh.draw(GL_TRIANGLE_STRIP, 0, 4);
            pipe.program.set("uHoops", 1);
            hoops.rehearse(GL_TRIANGLE_STRIP);
        });
        scene.rehearse(true, rail, () -> rails.rehearse(GL_TRIANGLE_STRIP));
        scene.rehearse(true, metal, () -> brackets.rehearse(GL_TRIANGLE_STRIP));
        scene.rehearse(false, lamp, () -> lamps.rehearse(GL_TRIANGLE_STRIP));
    }

    /** The pipe and all that lies on it, either the solid part or, for {@link Scene#last}, the stretch that comes out of the night. */
    void draw() {
        Path path = scene.path;
        double base = scene.base;
        list.clear();
        if (!scene.last) {
            for (int i = path.hoopFrom(base - BEHIND - 1); i < path.hoops.length && path.hoops[i] - base < RELIEF; i++) list.add(path.hoops[i] - base, path.units[i]);
        }
        double cut = base * CUT;
        scene.use(pipe).set("uHoops", 1).set("uCut", (float) (cut - Math.floor(cut)))
                .set("uPixel", 1f / scene.target.width, 1f / scene.target.height);
        hoops.of(list).draw(GL_TRIANGLE_STRIP);
        list.clear();
        fittings.clear();
        for (int i = 0; i < path.rails.length; i += 2) {
            double from = path.rails[i] - base, to = path.rails[i + 1] - base;
            if (to < -BEHIND || from > AHEAD || to >= LAST != scene.last) continue;
            for (int side = -1; side <= 1; side += 2) {
                list.add(side, from, to);
                if (from > FITTINGS) continue;
                fittings.add(side, from + BRACKET).add(side, to - BRACKET);
                if (to - from > LONG) fittings.add(side, (from + to) / 2);
            }
        }
        scene.use(rail);
        rails.of(list).draw(GL_TRIANGLE_STRIP);
        scene.use(metal);
        brackets.of(fittings).draw(GL_TRIANGLE_STRIP);
        // The pipe comes after what stands on it, for it is the most work and none of it is wasted then.
        scene.use(pipe).set("uHoops", 0);
        int near = (BEHIND + LAST) * PER_PICTURE * row, all = (BEHIND + AHEAD) * PER_PICTURE * row;
        pipeMesh.draw(GL_TRIANGLE_STRIP, scene.last ? near : 0, scene.last ? all - near : near);
    }

    /** The arches, the far ones first: rods, then the glow around the lamps, then the lamps. */
    void drawArches() {
        for (int part = 0; part < 2; part++) {
            scene.last = part == 0;
            arches();
        }
    }

    /** Where lamp {@code i} of an arch hangs, to the right of the pipe's centre line and above it. */
    static double lampX(int i) {
        return Math.clamp(Math.cos(Math.PI * i / (LAMPS - 1)) * HalfpipeTrack.ARCH_HALF_WIDTH, -0.865, 0.865);
    }

    static double lampY(int i) {
        return Math.sin(Math.PI * i / (LAMPS - 1)) * HalfpipeTrack.ARCH_HEIGHT;
    }

    private void arches() {
        Path path = scene.path;
        list.clear();
        fittings.clear();
        for (int h = path.hoopFrom(scene.base + AHEAD) - 1; h >= 0 && path.hoops[h] - scene.frame.s >= 0.25; h--) {
            double at = path.hoops[h] - scene.base;
            if (at >= LAST != scene.last) continue;
            fittings.add(1, at);
            for (int i = 0; i < LAMPS; i++) {
                // The rod runs through the lamps' caps, so those lean outwards a little, the more the lower they hang.
                list.add(lampX(i), lampY(i), at, Math.PI / 2 + (Math.PI * i / (LAMPS - 1) - Math.PI / 2) * 0.45);
            }
        }
        if (scene.last) scene.clear();
        else scene.solid();
        scene.use(metal);
        arches.of(fittings).draw(GL_TRIANGLE_STRIP);
        lamps.of(list);
        scene.clear();
        LookKit.Program program = scene.use(lamp).set("uHalo", 1f).set("uGrow", 2.8f);
        lamps.draw(GL_TRIANGLE_STRIP);
        if (!scene.last) scene.solid();
        program.set("uHalo", 0f).set("uGrow", 1f);
        lamps.draw(GL_TRIANGLE_STRIP);
    }

    @Override public void close() {
        pipeMesh.close();
        for (Copies each : List.of(hoops, rails, brackets, arches, lamps)) each.close();
    }
}
