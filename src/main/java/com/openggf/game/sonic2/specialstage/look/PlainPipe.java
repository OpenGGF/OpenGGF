package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;
import java.util.Arrays;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.PIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.STRIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.YELLOW;
import static com.openggf.platform.gl.GL.*;

/** The pipe, its markings, rails and arches as the ROM painted them: flat shades, no light. */
final class PlainPipe extends LookKit.Keeper {
    private static final int ACROSS = 48, PER_PICTURE = 4;
    /** Pictures of track to draw, enough to reach {@link HalfpipeTrack#END}. */
    private static final int BEHIND = 1, AHEAD = 23;
    private static final int HOOPS = 8;
    /** Marks the pipe's end wall, for {@code halfpipe/plain-pipe.vert}. */
    private static final float LID = 1000;

    private final LookKit.Program pipe = keep(new LookKit.Program("halfpipe/plain-pipe.vert", "halfpipe/plain-pipe.frag"));
    private final LookKit.Program shapes = keep(new LookKit.Program("halfpipe/plain-shape.vert", "halfpipe/plain-shape.frag"));
    private final HalfpipePath path = keep(new HalfpipePath(BEHIND + 1, AHEAD + 4));
    private final LookKit.Mesh pipeMesh = keep(new LookKit.Mesh(2)).vertices(grid());
    private final LookKit.Mesh shapeMesh = keep(new LookKit.Mesh(new int[0], new int[] {4}));
    private final float[] hoops = new float[HOOPS * 4], leans = new float[HOOPS], viewProjection = new float[16];
    private final double[] ball = new double[3];
    private float[] shapeData = new float[4 * 256];

    PlainPipe() throws IOException { }

    /** Two triangles per cell, and a wall across the far end, because the ROM never shows sky down the pipe. */
    private static float[] grid() {
        int rows = (BEHIND + AHEAD) * PER_PICTURE, at = 0;
        float[] v = new float[(rows * 12 + 6) * ACROSS];
        for (int i = 0; i < ACROSS; i++) {
            for (float value : new float[] {LID, degrees(0), LID, degrees(i), LID, degrees(i + 1)}) v[at++] = value;
        }
        for (int row = rows - 1; row >= 0; row--) {
            float near = (float) row / PER_PICTURE - BEHIND, far = near + 1f / PER_PICTURE;
            for (int i = 0; i < ACROSS; i++) {
                float a = degrees(i), b = degrees(i + 1);
                for (float value : new float[] {near, a, near, b, far, a, far, a, near, b, far, b}) v[at++] = value;
            }
        }
        return v;
    }

    private static float degrees(int column) {
        return (float) (HalfpipeTrack.RIM * (2.0 * column / ACROSS - 1));
    }

    /**
     * Draws with a depth buffer into the current framebuffer.
     *
     * @param soft smooths the painted edges by one pixel; otherwise every pixel is exactly one of the colours
     */
    void draw(HalfpipeFrame frame, LookTarget target, boolean soft) {
        // Hoops grow out of the far end bit by bit. In hard dots they can't.
        draw(frame, target, soft, 0, soft ? HalfpipeTrack.END : HalfpipeTrack.HOOPS_SHOWN, HalfpipeTrack.END, HalfpipeTrack.END);
    }

    /** As far as the ROM painted it. {@code nearRing} is how much further on the nearest ring and its arrows are, in pipe radii. */
    void original(HalfpipeFrame frame, LookTarget target, double nearRing) {
        draw(frame, target, false, nearRing, HalfpipeTrack.HOOPS_SHOWN, HalfpipeTrack.ARROWS_SHOWN, HalfpipeTrack.ARCHES_SHOWN);
    }

    private void draw(HalfpipeFrame frame, LookTarget target, boolean soft, double nearRing, double hoopsFrom, double arrowsFrom, double archesFrom) {
        HalfpipeTrack road = frame.track;
        // Shaders measure along the track from a row of the mesh just behind the camera.
        double base = Math.floor(frame.s * PER_PICTURE) / PER_PICTURE;
        path.update(frame, base);
        frame.camera.viewProjection(target.logicalWidth, viewProjection);
        double end = road.along(frame.s, HalfpipeTrack.END);
        Arrays.fill(hoops, -100);
        int n = 0;
        for (int i = path.hoopFrom(base - BEHIND - 2), last = path.hoopFrom(road.along(frame.s, arrowsFrom)); i < last && n < hoops.length; i++) {
            double hoop = path.hoops[i];
            double[] arrow = road.arrow(hoop);
            double off = Math.abs(hoop - frame.s) < 2 ? nearRing : 0;
            leans[n / 4] = (float) (road.lean(hoop) / (2 * HalfpipeTrack.HOOP_HALF_WIDTH));
            hoops[n++] = (float) (road.along(hoop, off - HalfpipeTrack.HOOP_HALF_WIDTH) - base);
            hoops[n++] = (float) (road.along(hoop, off + HalfpipeTrack.HOOP_HALF_WIDTH) - base);
            hoops[n++] = (float) (road.along(hoop, off + arrow[0]) - base);
            hoops[n++] = (float) (road.along(hoop, off + arrow[1]) - base);
        }
        glEnable(GL_DEPTH_TEST);
        begin(pipe, frame).set("uSoft", soft ? 1f : 0f).set("uEnd", (float) (end - base))
                .set("uHoopsShown", (float) (road.along(frame.s, hoopsFrom) - base)).array("uHoops", hoops).array("uLeans", leans)
                .set("uAhead", (float) frame.camera.forward[0], (float) frame.camera.forward[1], (float) frame.camera.forward[2]);
        pipeMesh.draw(GL_TRIANGLES);

        begin(shapes, frame).set("uLens", (float) (HalfpipeCamera.FOCAL / (target.logicalWidth / 2)), (float) (HalfpipeCamera.FOCAL / 112))
                .set("uRight", (float) frame.camera.right[0], (float) frame.camera.right[1], (float) frame.camera.right[2])
                .set("uAhead", (float) frame.camera.forward[0], (float) frame.camera.forward[1], (float) frame.camera.forward[2]);
        n = 0;
        double[] rails = path.rails;
        for (int i = 0; i < rails.length; i += 2) {
            double from = Math.max(rails[i], frame.s - BEHIND) - base, to = Math.min(rails[i + 1], end) - base;
            for (int side = -1; side <= 1 && from < to; side += 2) {
                n = shape(n, side, from, to, 0);
                n = shape(n, side * HalfpipeTrack.RAIL_SIDE, from, to, 0);
            }
        }
        shapeMesh.instances(shapeData, n).drawInstances(GL_TRIANGLE_STRIP, 18);
        n = 0;
        for (int i = rails.length - 2; i >= 0; i -= 2) {
            for (int side = -1; side <= 1; side += 2) {
                double x = side * HalfpipeTrack.RAIL_SIDE;
                // The far end is round too. A negative radius paints it yellow.
                if (rails[i + 1] > frame.s && rails[i + 1] < end) {
                    n = shape(n, x, HalfpipeTrack.RAIL_UP, rails[i + 1] - base, -HalfpipeTrack.RAIL_RADIUS);
                }
                if (rails[i] > frame.s && rails[i] < end) n = shape(n, x, HalfpipeTrack.RAIL_UP, rails[i] - base, HalfpipeTrack.RAIL_BALL);
            }
        }
        // Balls grow out of the far end too. A hard dot is no larger than the smallest of them.
        for (int h = path.hoopFrom(road.along(frame.s, archesFrom)) - 1; h >= 0 && path.hoops[h] >= frame.s - 1; h--) {
            double left = HalfpipeTrack.END - road.units(frame.s, path.hoops[h]);
            double grown = soft ? Math.min(1, left / (HalfpipeTrack.END - HalfpipeTrack.ARCHES_SHOWN)) : 1;
            for (int i = 0; i < HalfpipeTrack.BALLS; i++) {
                road.ball(path.hoops[h], i, ball);
                n = shape(n, ball[0], ball[1], ball[2] - base, HalfpipeTrack.BALL_RADIUS * grown);
            }
        }
        shapeMesh.instances(shapeData, n).drawInstances(GL_TRIANGLE_STRIP, 4);
    }

    /** See {@link StageLook#rehearse}. */
    void rehearse() {
        glEnable(GL_DEPTH_TEST);
        pipe.use();
        pipeMesh.draw(GL_TRIANGLES, 0, 3);
        shapes.use();
        shapeMesh.instances(new float[4], 4).drawInstances(GL_TRIANGLE_STRIP, 4);
    }

    private int shape(int n, double x, double y, double s, double radius) {
        if (n + 4 > shapeData.length) shapeData = Arrays.copyOf(shapeData, n * 2);
        shapeData[n++] = (float) x;
        shapeData[n++] = (float) y;
        shapeData[n++] = (float) s;
        shapeData[n++] = (float) radius;
        return n;
    }

    private LookKit.Program begin(LookKit.Program program, HalfpipeFrame frame) {
        program.use().texture("uPath", 0, path.texture).matrix("uViewProjection", viewProjection).colour("uYellow", frame, YELLOW);
        path.range(program, "uTrackRange");
        for (int i = 0; i < 3; i++) program.colour("uPipe" + i, frame, PIPE[i]).colour("uStripe" + i, frame, STRIPE[i]);
        return program;
    }
}
