package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.GL_TRIANGLES;

/** A cut stone in the colours that the ROM gives it. */
public final class Emerald {
    private final ModernScene<?> scene;
    private final Brush brush;
    private final LookKit.Mesh[] cuts;
    /** Dark to light, as light. */
    private final double[][] tones = new double[4][3];

    /**
     * @param fragment includes {@code modern/stone.glsl}
     * @param cuts     of {@link Jewels}
     */
    public Emerald(ModernScene<?> scene, String fragment, LookKit.Mesh... cuts) throws IOException {
        this.scene = scene;
        this.cuts = cuts;
        brush = scene.brush("modern/gem.vert", fragment);
        for (LookKit.Mesh cut : cuts) scene.keep(cut);
        scene.rehearse(true, brush, () -> cuts[0].draw(GL_TRIANGLES));
    }

    /** Give it the four tones of these palette entries, or plain greys for null. Returns the one that stands for the stone. */
    public double[] colour(LookFrame frame, int[] entries) {
        for (int i = 0; i < 4; i++) Arrays.fill(tones[i], 0.05 + i * 0.3);
        if (entries == null) return tones[1];
        double[][] found = new double[entries.length][];
        for (int n = 0; n < entries.length; n++) {
            int entry = entries[n], to = n;
            float[] from = entry < 64 ? frame.plainPalette : frame.palette;
            double r = from[entry * 3], g = from[entry * 3 + 1], b = from[entry * 3 + 2];
            double[] tone = {r * r, g * g, b * b};
            for (; to > 0 && bright(found[to - 1]) > bright(tone); to--) found[to] = found[to - 1];
            found[to] = tone;
        }
        for (int i = 0; i < 4 && found.length > 0; i++) System.arraycopy(found[i * (found.length - 1) / 3], 0, tones[i], 0, 3);
        return tones[1];
    }

    private static double bright(double[] c) {
        return c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11;
    }

    /** For what else its shader has to know before it is drawn. */
    public LookKit.Program use() {
        return scene.use(brush);
    }

    /** It floats in front of us and sways. */
    public void draw(double[] point, double size) {
        double time = scene.frame.time, yaw = 0.42 * Math.sin(time * 1.7), tip = 0.16 + 0.10 * Math.sin(time * 1.1);
        double[] right = scene.right, up = scene.up, forward = scene.forward, r = new double[3], u = new double[3], f = new double[3];
        for (int i = 0; i < 3; i++) {
            double front = -forward[i] * Math.cos(yaw) + right[i] * Math.sin(yaw);
            r[i] = right[i] * Math.cos(yaw) + forward[i] * Math.sin(yaw);
            f[i] = front * Math.cos(tip) + up[i] * Math.sin(tip);
            u[i] = up[i] * Math.cos(tip) - front * Math.sin(tip);
        }
        draw(0, point, size, r, u, f);
    }

    /** One of its cuts, held by these axes. The third one is the normal of the flat table. */
    public void draw(int cut, double[] point, double size, double[] r, double[] u, double[] f) {
        LookKit.Program program = use();
        for (int i = 0; i < 4; i++) program.vector("uTone" + i, tones[i]);
        program.set("uGemPlace", (float) point[0], (float) point[1], (float) point[2], (float) size)
                .vector("uGemRight", r).vector("uGemUp", u).vector("uGemFront", f);
        cuts[cut].draw(GL_TRIANGLES);
    }
}
