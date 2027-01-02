package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.PIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.STRIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.YELLOW;
import static com.openggf.platform.gl.GL.*;

/** The pipe, its markings, rails and arches as the ROM painted them: flat shades, no light. */
final class PlainPipe implements AutoCloseable {
    private static final int ACROSS = 48, PER_PICTURE = 4;
    /** Pictures of track to draw, enough to reach {@link HalfpipeTrack#END}. */
    private static final int BEHIND = 1, AHEAD = 23;
    private static final int HOOPS = 8;
    /** Marks the pipe's end wall, for {@code plain/pipe.vert}. */
    private static final float LID = 1000;

    private final LookKit.Program pipe = new LookKit.Program("plain/pipe.vert", "plain/pipe.frag");
    private final LookKit.Program shapes = new LookKit.Program("plain/shape.vert", "plain/shape.frag");
    private final TrackSpace track = new TrackSpace(BEHIND + 1, AHEAD + 4);
    private final LookKit.Mesh pipeMesh = new LookKit.Mesh(2).vertices(grid());
    private final LookKit.Mesh shapeMesh = new LookKit.Mesh(new int[0], new int[] {4});
    private final float[] hoops = new float[HOOPS * 4], leans = new float[HOOPS];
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
        draw(frame, target, soft, 0);
    }

    /** @param nearRing how much further on the nearest ring and its arrows are painted, in pipe radii */
    void draw(HalfpipeFrame frame, LookTarget target, boolean soft, double nearRing) {
        track.update(frame, target);
        HalfpipeTrack road = frame.track;
        double base = Math.floor(frame.s * PER_PICTURE) / PER_PICTURE;
        double end = road.along(frame.s, HalfpipeTrack.END);
        java.util.Arrays.fill(hoops, -100);
        int n = 0;
        for (double hoop : road.hoops(base - BEHIND - 2, end)) {
            if (n == hoops.length) break;
            double[] arrow = road.arrow(hoop);
            double off = Math.abs(hoop - frame.s) < 2 ? nearRing : 0;
            leans[n / 4] = (float) (road.lean(hoop) / (2 * HalfpipeTrack.HOOP_HALF_WIDTH));
            hoops[n++] = (float) (road.along(hoop, off - HalfpipeTrack.HOOP_HALF_WIDTH) - base);
            hoops[n++] = (float) (road.along(hoop, off + HalfpipeTrack.HOOP_HALF_WIDTH) - base);
            hoops[n++] = (float) (road.along(hoop, off + arrow[0]) - base);
            hoops[n++] = (float) (road.along(hoop, off + arrow[1]) - base);
        }
        glEnable(GL_DEPTH_TEST);
        track.apply(paint(pipe.use(), frame), 0);
        pipe.set("uSoft", soft ? 1f : 0f).set("uBase", (float) base).set("uEnd", (float) (end - base))
                .set("uHoopsShown", (float) ((soft ? end : road.along(frame.s, HalfpipeTrack.HOOPS_SHOWN)) - base)).array("uHoops", hoops).array("uLeans", leans)
                .set("uAhead", (float) frame.camera.forward[0], (float) frame.camera.forward[1], (float) frame.camera.forward[2]);
        pipeMesh.draw(GL_TRIANGLES);

        track.apply(paint(shapes.use(), frame), 0);
        shapes.set("uLens", (float) (HalfpipeCamera.FOCAL / (target.logicalWidth / 2)), (float) (HalfpipeCamera.FOCAL / 112))
                .set("uRight", (float) frame.camera.right[0], (float) frame.camera.right[1], (float) frame.camera.right[2])
                .set("uAhead", (float) frame.camera.forward[0], (float) frame.camera.forward[1], (float) frame.camera.forward[2]);
        n = 0;
        double[] rails = road.rails(frame.s - 3, end);
        for (int i = 0; i < rails.length; i += 2) {
            double from = Math.max(rails[i], frame.s - BEHIND), to = Math.min(rails[i + 1], end);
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
                    n = shape(n, x, HalfpipeTrack.RAIL_UP, rails[i + 1], -HalfpipeTrack.RAIL_RADIUS);
                }
                if (rails[i] > frame.s) n = shape(n, x, HalfpipeTrack.RAIL_UP, rails[i], HalfpipeTrack.RAIL_BALL);
            }
        }
        // Balls grow out of the far end. In hard dots they start where none of them can fall between the dots.
        double reach = soft ? HalfpipeTrack.END : Math.min(HalfpipeTrack.END, HalfpipeTrack.ARCHES_SHOWN * target.height / 100);
        double[] arches = road.hoops(frame.s - 1, road.along(frame.s, reach));
        for (int h = arches.length - 1; h >= 0; h--) {
            double left = HalfpipeTrack.END - road.units(frame.s, arches[h]);
            double grown = soft ? Math.min(1, left / (HalfpipeTrack.END - HalfpipeTrack.ARCHES_SHOWN)) : 1;
            for (int i = 0; i < HalfpipeTrack.BALLS; i++) {
                road.ball(arches[h], i, ball);
                n = shape(n, ball[0], ball[1], ball[2], HalfpipeTrack.BALL_RADIUS * grown);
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
        if (n + 4 > shapeData.length) shapeData = java.util.Arrays.copyOf(shapeData, n * 2);
        shapeData[n++] = (float) x;
        shapeData[n++] = (float) y;
        shapeData[n++] = (float) s;
        shapeData[n++] = (float) radius;
        return n;
    }

    private static LookKit.Program paint(LookKit.Program program, HalfpipeFrame frame) {
        for (int i = 0; i < 3; i++) program.colour("uPipe" + i, frame, PIPE[i]).colour("uStripe" + i, frame, STRIPE[i]);
        return program.colour("uYellow", frame, YELLOW);
    }

    @Override public void close() {
        pipe.close();
        shapes.close();
        track.close();
        pipeMesh.close();
        shapeMesh.close();
    }
}
