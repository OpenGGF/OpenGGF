package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.stream.IntStream;

import static com.openggf.platform.gl.GL.*;

/**
 * The light of the ROM's sky from the horizon upwards, without its diamonds and stars, and blurred so that no step is
 * left. The colours gather along the horizon and thin out into night. How much of each palette entry shows on a line is
 * worked out once; the ramp is mixed again when their colours change, so a pixel only has to look it up.
 */
final class SkyRamp implements LookKit.Resource {
    /** The ROM's sky wraps every 256 lines and its brightest line sits on the horizon, as in {@code halfpipe/scene.glsl}. */
    private static final int LINES = 256, HORIZON = 118, UP = LINES / 2, REACH = 18;
    private static final int GL_RGBA16F = 0x881A;

    final int texture = glGenTextures();
    private final int[] entries;
    /** For each line in turn, the share of every entry. */
    private final double[] shares;
    private final float[] mixed;
    private final double[] light = new double[3];
    private final FloatBuffer out = ByteBuffer.allocateDirect(UP * 16).order(ByteOrder.nativeOrder()).asFloatBuffer();

    SkyRamp(LookImage sky) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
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

    void mix(float[] palette) {
        boolean same = true;
        for (int i = 0; i < mixed.length; i++) {
            float now = palette[entries[i / 3] * 3 + i % 3];
            same &= now == mixed[i];
            mixed[i] = now;
        }
        if (same) return;
        out.clear();
        for (int high = 0; high < UP; high++) {
            int line = Math.max(HORIZON - high, 0) * entries.length;
            for (int c = 0; c < 3; c++) {
                light[c] = 0;
                for (int e = 0; e < entries.length; e++) light[c] += mixed[e * 3 + c] * mixed[e * 3 + c] * shares[line + e];
            }
            double grey = 0.3 * light[0] + 0.5 * light[1] + 0.2 * light[2];
            double t = Math.min(Math.max((high - 12) / 112.0, 0), 1), day = 1 - 0.8 * t * t * (3 - 2 * t);
            for (int c = 0; c < 3; c++) out.put((float) (Math.max(grey + (light[c] - grey) * 1.35, 0) * day));
            out.put(1);
        }
        out.flip();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, UP, 1, 0, GL_RGBA, GL_FLOAT, out);
    }

    @Override public void close() {
        glDeleteTextures(texture);
    }
}
