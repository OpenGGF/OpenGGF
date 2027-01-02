package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookTarget;

import java.nio.FloatBuffer;

import static com.openggf.game.specialstage.look.LookKit.*;
import static com.openggf.platform.gl.GL.*;

/**
 * The track near the camera, on the GPU. Shaders that include {@code common/track.glsl} can then
 * place anything by (x, y, pictures along the track), and one fixed mesh can be the whole pipe.
 */
final class TrackSpace implements AutoCloseable {
    private static final int PER_PICTURE = 8, GL_RGBA32F = 0x8814;
    private final double behind;
    private final int samples;
    private final int texture = glGenTextures();
    private final FloatBuffer poses;
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final float[] rotation = new float[16], projection = new float[16], viewProjection = new float[16];
    private double first;

    /** How many pictures behind and ahead of the camera to cover. */
    TrackSpace(double behind, double ahead) {
        this.behind = behind;
        samples = (int) Math.ceil((behind + ahead) * PER_PICTURE) + 2;
        poses = floats(samples * 4 * 4);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
    }

    /** Call once per frame, before the programs that use it. */
    public void update(HalfpipeFrame frame, LookTarget target) {
        first = Math.floor((frame.s - behind) * PER_PICTURE) / PER_PICTURE;
        double[] eye = frame.camera.eye;
        for (int i = 0; i < samples; i++) {
            frame.track.pose(first + (double) i / PER_PICTURE, pose);
            double[] p = pose.position;
            put(i, 0, p[0] - eye[0], p[1] - eye[1], p[2] - eye[2]);
            put(i, 1, pose.right[0], pose.right[1], pose.right[2]);
            put(i, 2, pose.up[0], pose.up[1], pose.up[2]);
            put(i, 3, pose.forward[0], pose.forward[1], pose.forward[2]);
        }
        poses.clear();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, samples, 4, 0, GL_RGBA, GL_FLOAT, poses);
        frame.camera.viewRotation(rotation);
        HalfpipeCamera.projection(target.logicalWidth, NEAR, FAR, projection);
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += projection[k * 4 + r] * rotation[c * 4 + k];
                viewProjection[c * 4 + r] = sum;
            }
        }
    }

    private void put(int sample, int row, double x, double y, double z) {
        int at = (row * samples + sample) * 4;
        poses.put(at, (float) x).put(at + 1, (float) y).put(at + 2, (float) z).put(at + 3, 0);
    }

    /** Projection times rotation, for positions relative to the eye. */
    public float[] viewProjection() {
        return viewProjection;
    }

    /** Give a current program the track. It uses one texture unit. */
    public void apply(Program program, int unit) {
        program.texture("uTrackPoses", unit, texture)
                .set("uTrackRange", (float) first, PER_PICTURE, samples - 1)
                .matrix("uViewProjection", viewProjection);
    }

    @Override public void close() {
        glDeleteTextures(texture);
    }
}
