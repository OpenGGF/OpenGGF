package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.stream.IntStream;

import static com.openggf.platform.gl.GL.*;

/**
 * The colours behind the diamonds and stars of the ROM's sky, from top to bottom, blurred so that no step is left.
 * How much of each palette entry shows on a line is worked out once; the ramp is mixed again when their colours change.
 */
final class SkyRamp implements LookKit.Resource {
    private static final int LINES = 256, REACH = 18;

    final int texture = glGenTextures();
    private final int[] entries;
    /** For each line in turn, the share of every entry. */
    private final double[] shares;
    private final float[] mixed;
    private final ByteBuffer out = ByteBuffer.allocateDirect(LINES * 4);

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

    @Override public void close() {
        glDeleteTextures(texture);
    }
}
