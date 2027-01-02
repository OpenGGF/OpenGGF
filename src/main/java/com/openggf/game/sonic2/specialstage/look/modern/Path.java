package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeCamera;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTarget;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.LookKit;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;

/**
 * The track near the camera and what stands on it, for shaders that include {@code modern/track.glsl}. Every place is
 * worked out once, when it first comes within reach. A picture mostly copies what is there already, which is quick even
 * on a phone that has been busy with something else.
 */
final class Path implements AutoCloseable {
    private static final int GL_RGBA32F = 0x8814;
    /** Samples to a picture of track, and how many pictures before its start the path begins. */
    static final int FINE = 8;
    private static final int LEAD = 8;
    /** The rows of the texture, four numbers to a sample: position, right, up, forward, hoops, arrows and rails. */
    private static final int ROWS = 7, HOOPS = 4, ARROWS = 5, RAILS = 6;

    final float[] viewProjection = new float[16];
    final int samples;
    /** The first sample's place, past the picture's base. */
    float first;
    /** Every hoop from the start of the path to the end of the second lap, and how many pipe radii there are to a picture at each. */
    double[] hoops, units;
    /** Every rail: where it starts, then where it ends. */
    double[] rails;

    private final int behind, texture = glGenTextures();
    private final float[] stretch;
    private final FloatBuffer upload;
    private final float[] rotation = new float[16], projection = new float[16];
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private HalfpipeTrack track;
    private boolean[] known;
    /** Right, up and forward at each sample, four numbers each, and the positions. */
    private final float[][] ways = new float[3][];
    private double[] places;
    /** Where the arrows at each hoop start and end, in pipe radii past it. */
    private double[][] arrows;

    /** How many pictures behind and ahead of the camera to cover. */
    Path(int behind, int ahead) {
        this.behind = behind;
        samples = (behind + ahead) * FINE + 2;
        stretch = new float[samples * 4 * ROWS];
        upload = LookKit.floats(stretch.length);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
    }

    /** {@code base} is where the shaders count from. */
    void update(HalfpipeFrame frame, HalfpipeTarget target, double base) {
        if (frame.track != track) begin(frame.track);
        int at = (int) Math.floor((frame.s - behind) * FINE);
        first = (float) ((double) at / FINE - base);
        int from = Math.max(0, Math.min(at + LEAD * FINE, known.length - samples));
        learn(from, from + samples);
        double x = frame.camera.eye[0], y = frame.camera.eye[1], z = frame.camera.eye[2];
        for (int i = 0, p = from * 3, q = 0; i < samples; i++, p += 3, q += 4) {
            stretch[q] = (float) (places[p] - x);
            stretch[q + 1] = (float) (places[p + 1] - y);
            stretch[q + 2] = (float) (places[p + 2] - z);
        }
        for (int i = 0; i < 3; i++) System.arraycopy(ways[i], from * 4, stretch, (i + 1) * samples * 4, samples * 4);
        beside(base);
        upload.clear();
        upload.put(stretch).flip();
        bind();
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, samples, ROWS, 0, GL_RGBA, GL_FLOAT, upload);
        frame.camera.viewRotation(rotation);
        HalfpipeCamera.projection(target.logicalWidth, LookKit.NEAR, LookKit.FAR, projection);
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += projection[k * 4 + r] * rotation[c * 4 + k];
                viewProjection[c * 4 + r] = sum;
            }
        }
    }

    private void begin(HalfpipeTrack newTrack) {
        track = newTrack;
        // A stage that has not ended by then runs its layout once more.
        int all = (LEAD + 2 * track.length()) * FINE + samples;
        known = new boolean[all];
        for (int i = 0; i < 3; i++) ways[i] = new float[all * 4];
        places = new double[all * 3];
        double end = (double) all / FINE;
        hoops = track.hoops(-2 * LEAD, end);
        rails = track.rails(-2 * LEAD, end);
        units = new double[hoops.length];
        arrows = new double[hoops.length][];
        for (int i = 0; i < hoops.length; i++) {
            units[i] = 1 / (track.along(hoops[i], 0.5) - track.along(hoops[i], -0.5));
            arrows[i] = track.arrow(hoops[i]);
        }
    }

    private void learn(int from, int to) {
        for (int i = from; i < to; i++) {
            if (known[i]) continue;
            known[i] = true;
            track.pose((double) i / FINE - LEAD, pose);
            for (int c = 0; c < 3; c++) {
                places[i * 3 + c] = pose.position[c];
                ways[0][i * 4 + c] = (float) pose.right[c];
                ways[1][i * 4 + c] = (float) pose.up[c];
                ways[2][i * 4 + c] = (float) pose.forward[c];
            }
        }
    }

    /** The number of the first hoop at {@code s} or after it. */
    int hoopFrom(double s) {
        int found = Arrays.binarySearch(hoops, s);
        return found < 0 ? -found - 1 : found;
    }

    /** The hoop nearest to {@code s}. */
    double hoopNear(double s) {
        int next = Math.min(hoopFrom(s), hoops.length - 1), before = Math.max(0, next - 1);
        return s - hoops[before] < hoops[next] - s ? hoops[before] : hoops[next];
    }

    /** For every sample, the hoops and arrows on either side of it and the rail that is nearest. */
    private void beside(double base) {
        int next = hoopFrom(base + first), rail = 0;
        for (int i = 0; i < samples; i++) {
            double s = base + first + (i + 0.5) / FINE;
            while (next < hoops.length - 1 && hoops[next] <= s) next++;
            int before = Math.max(0, next - 1);
            put(HOOPS, i, hoops[before] - base, hoops[next] - base, units[before], units[next]);
            put(ARROWS, i, arrows[before][0], arrows[before][1], arrows[next][0], arrows[next][1]);
            while (rail + 3 < rails.length && rails[rail + 2] - s < s - rails[rail + 1]) rail += 2;
            put(RAILS, i, rails[rail] - base, rails[rail + 1] - base, 0, 0);
        }
    }

    private void put(int row, int sample, double a, double b, double c, double d) {
        int at = (row * samples + sample) * 4;
        stretch[at] = (float) a;
        stretch[at + 1] = (float) b;
        stretch[at + 2] = (float) c;
        stretch[at + 3] = (float) d;
    }

    void bind() {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    @Override public void close() {
        glDeleteTextures(texture);
    }
}
