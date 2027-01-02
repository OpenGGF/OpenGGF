package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/** The colour numbers in a field of light are steps of a slope that the palette runs down. This makes the slope again. */
final class CdFlow {
    /** The field goes round after as many dots, and is as many lines high. */
    static final int SIZE = 128;
    private static final int GL_R16F = 0x822D;

    private CdFlow() { }

    /** Stage 1: numbers 47 down to 40 and then 33 up to 39, from the top of a wave to its bottom. */
    static int slope(int texture, byte[] dots) {
        float[] field = new float[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int n = dots[(SIZE + y) * 512 + x];
            field[y * SIZE + x] = n >= 40 ? n - 40 : 32 - n;
        }
        // Three means of means are nearly a bell curve, and it's wider than most steps.
        for (int i = 0; i < 3; i++) field = mean(mean(field, 1, SIZE), SIZE, 1);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R16F, SIZE, SIZE, 0, GL_RED, GL_FLOAT, LookKit.floats(field.length).put(field).flip());
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        return texture;
    }

    /** Of five neighbours along a line, where the lines lie so far apart. Sideways the field goes round. */
    private static float[] mean(float[] a, int step, int line) {
        float[] out = new float[a.length];
        for (int l = 0; l < SIZE; l++) for (int i = 0; i < SIZE; i++) {
            float sum = 0;
            for (int k = i - 2; k < i + 3; k++) sum += a[l * line + (step == 1 ? k & SIZE - 1 : k < 0 ? 0 : k < SIZE ? k : SIZE - 1) * step];
            out[l * line + i * step] = sum / 5;
        }
        return out;
    }
}
