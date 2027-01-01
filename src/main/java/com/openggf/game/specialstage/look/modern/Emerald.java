package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;

import java.util.Arrays;

/** The emerald's four shades and its tilt towards the camera. */
public final class Emerald {
    private final double[][] stone = new double[4][3];

    /** The emerald is whatever colour the ROM paints it in this stage. Returns the one that stands for it. */
    public double[] colour(LookFrame frame, int[] entries) {
        for (int i = 0; i < 4; i++) Arrays.fill(stone[i], 0.05 + i * 0.3);
        if (entries == null) return stone[1];
        double[][] tones = new double[entries.length][];
        for (int n = 0; n < entries.length; n++) {
            int entry = entries[n], to = n;
            float[] from = entry < 64 ? frame.plainPalette : frame.palette;
            double r = from[entry * 3], g = from[entry * 3 + 1], b = from[entry * 3 + 2];
            double[] tone = {r * r, g * g, b * b};
            for (; to > 0 && bright(tones[to - 1]) > bright(tone); to--) tones[to] = tones[to - 1];
            tones[to] = tone;
        }
        for (int i = 0; i < 4 && tones.length > 0; i++) System.arraycopy(tones[i * (tones.length - 1) / 3], 0, stone[i], 0, 3);
        return stone[1];
    }

    private static double bright(double[] c) {
        return c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11;
    }

    public void place(LookKit.Program program, double time, double[] point, double size,
                      double[] right, double[] up, double[] forward) {
        double yaw = 0.42 * Math.sin(time * 1.7), tip = 0.16 + 0.10 * Math.sin(time * 1.1);
        double[] r = new double[3], u = new double[3], f = new double[3];
        for (int i = 0; i < 3; i++) {
            double front = -forward[i] * Math.cos(yaw) + right[i] * Math.sin(yaw);
            r[i] = right[i] * Math.cos(yaw) + forward[i] * Math.sin(yaw);
            f[i] = front * Math.cos(tip) + up[i] * Math.sin(tip);
            u[i] = up[i] * Math.cos(tip) - front * Math.sin(tip);
        }
        orient(program, point, size, r, u, f);
    }

    /** The third axis is the normal to the flat table. */
    public void orient(LookKit.Program program, double[] point, double size, double[] r, double[] u, double[] f) {
        for (int i = 0; i < 4; i++) program.set("uTone" + i, (float) stone[i][0], (float) stone[i][1], (float) stone[i][2]);
        program.set("uGemPlace", (float) point[0], (float) point[1], (float) point[2], (float) size)
                .set("uGemRight", (float) r[0], (float) r[1], (float) r[2]).set("uGemUp", (float) u[0], (float) u[1], (float) u[2])
                .set("uGemFront", (float) f[0], (float) f[1], (float) f[2]);
    }
}
