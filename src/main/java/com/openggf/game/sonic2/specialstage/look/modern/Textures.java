package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeImage;
import com.openggf.game.sonic2.specialstage.look.HalfpipeLook;
import com.openggf.game.sonic2.specialstage.look.LookKit;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Queue;
import java.util.stream.IntStream;

import static com.openggf.platform.gl.GL.*;

/** Pictures made in code: soft noise, and the sky's colours from top to bottom. */
final class Textures {
    private static final int NOISE = 128, ROWS = 8;

    private Textures() { }

    /** Repeating cloud noise in red; green is finer. */
    static void noise(int texture, Queue<HalfpipeLook.Step> steps) {
        ByteBuffer out = ByteBuffer.allocateDirect(NOISE * NOISE * 4);
        for (int i = 0; i < NOISE; i += ROWS) {
            int from = i;
            steps.add(() -> noise(out, from));
        }
        steps.add(() -> {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, NOISE, NOISE, 0, GL_RGBA, GL_UNSIGNED_BYTE, out.flip());
            LookKit.filter(GL_LINEAR, GL_REPEAT);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glGenerateMipmap(GL_TEXTURE_2D);
        });
    }

    private static void noise(ByteBuffer out, int from) {
        for (int y = from; y < from + ROWS; y++) {
            for (int x = 0; x < NOISE; x++) {
                double cloud = 0, fine = 0;
                for (int o = 0; o < 4; o++) cloud += value(x / (32.0 / (1 << o)), y / (32.0 / (1 << o)), 4 << o, o) / (2 << o);
                for (int o = 0; o < 3; o++) fine += value(x / (8.0 / (1 << o)), y / (8.0 / (1 << o)), 16 << o, o + 9) / (2 << o);
                out.put((byte) Math.round(cloud / 0.9375 * 255)).put((byte) Math.round(fine / 0.875 * 255)).put((byte) 0).put((byte) 255);
            }
        }
    }

    private static double value(double x, double y, int wrap, int seed) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = lattice(x0, y0, wrap, seed), b = lattice(x0 + 1, y0, wrap, seed);
        double c = lattice(x0, y0 + 1, wrap, seed), d = lattice(x0 + 1, y0 + 1, wrap, seed);
        return a + (b - a) * fx + (c - a + (a - b - c + d) * fx) * fy;
    }

    private static double lattice(int x, int y, int wrap, int seed) {
        int h = Math.floorMod(x, wrap) * 374761393 + Math.floorMod(y, wrap) * 668265263 + seed * 974634777;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535.0;
    }

    /**
     * The colours behind the diamonds and stars of the ROM's sky, from top to bottom, blurred so that no step is left.
     * How much of each palette entry shows on a line is worked out once; the ramp is mixed again when their colours change.
     */
    static final class Ramp {
        private static final int LINES = 256, REACH = 18;
        private final int[] entries;
        /** For each line in turn, the share of every entry. */
        private final double[] shares;
        private final float[] mixed;
        private final ByteBuffer out = ByteBuffer.allocateDirect(LINES * 4);

        Ramp(HalfpipeImage sky) {
            byte[] lines = new byte[LINES];
            if (sky != null) for (int y = 0; y < LINES; y++) lines[y] = (byte) (sky.pixels[y * sky.height / LINES * sky.width] & 63);
            entries = IntStream.range(0, LINES).map(y -> lines[y]).distinct().toArray();
            shares = new double[LINES * entries.length];
            mixed = new float[entries.length * 3];
            Arrays.fill(mixed, -1);
            int[] place = new int[64];
            for (int e = 0; e < entries.length; e++) place[entries[e]] = e;
            double[] weight = new double[REACH * 2 + 1];
            double all = 0;
            for (int d = 0; d < weight.length; d++) all += weight[d] = Math.exp(-(d - REACH) * (d - REACH) / 81.0);
            for (int y = 0; y < LINES; y++) {
                for (int d = 0; d < weight.length; d++) shares[y * entries.length + place[lines[y + d - REACH & 255]]] += weight[d] / all;
            }
        }

        void mix(int texture, float[] palette) {
            boolean same = true;
            for (int i = 0; i < mixed.length; i++) {
                float now = palette[entries[i / 3] * 3 + i % 3];
                same &= now == mixed[i];
                mixed[i] = now;
            }
            if (same) return;
            out.clear();
            for (int y = 0; y < LINES; y++) {
                for (int c = 0; c < 3; c++) {
                    double sum = 0;
                    for (int e = 0; e < entries.length; e++) sum += mixed[e * 3 + c] * mixed[e * 3 + c] * shares[y * entries.length + e];
                    out.put((byte) Math.round(Math.sqrt(sum) * 255));
                }
                out.put((byte) 255);
            }
            out.flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, LINES, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, out);
        }
    }
}
