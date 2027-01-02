package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import static com.openggf.platform.gl.GL.*;

/**
 * The colour numbers in a field of light are steps of a slope that the palette runs down. This makes the slope again:
 * as smooth as it can be while it stays within half a step of the disc's.
 */
final class CdFlow {
    /** The field goes round after as many dots, and is as many lines high. */
    static final int SIZE = 128;
    private static final int COARSEST = 16, GL_R16F = 0x822D;

    private CdFlow() { }

    /** Stage 1: numbers 47 down to 40 and then 33 up to 39, from the top of a wave to its bottom. */
    static int slope(int texture, byte[] dots) {
        float[] steps = new float[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int n = dots[(SIZE + y) * 512 + x];
            steps[y * SIZE + x] = n >= 40 ? n - 40 : 32 - n;
        }
        upload(texture, twice(smooth(steps, SIZE), SIZE));
        return texture;
    }

    /** What is half as fine comes first. That gets the long slopes right, so a few rounds are enough here. */
    private static float[] smooth(float[] steps, int size) {
        float[] at = steps.clone();
        if (size > COARSEST) {
            int half = size / 2;
            float[] coarse = new float[half * half];
            for (int i = 0; i < coarse.length; i++) {
                int from = i / half * 2 * size + i % half * 2;
                coarse[i] = (steps[from] + steps[from + 1] + steps[from + size] + steps[from + size + 1]) / 4;
            }
            at = twice(smooth(coarse, half), half);
        }
        for (int round = 0; round < 6; round++) relax(at, steps, size);
        return at;
    }

    /** Every dot goes to the middle of its four neighbours, and a little past it, as far as its step lets it. */
    private static void relax(float[] at, float[] steps, int size) {
        for (int y = 0; y < size; y++) {
            int line = y * size, above = y == 0 ? line : line - size, below = y == size - 1 ? line : line + size;
            for (int x = 0; x < size; x++) {
                float here = at[line + x], step = steps[line + x];
                float middle = (at[above + x] + at[below + x] + at[line + (x - 1 & size - 1)] + at[line + (x + 1 & size - 1)]) / 4;
                // The tops and bottoms may round over. Math.max would be slow here, in the first run of a loop.
                float next = here + 1.4f * (middle - here), least = step < -6.9f ? -8.5f : step - 0.5f, most = step > 6.9f ? 10 : step + 0.5f;
                at[line + x] = next < least ? least : next > most ? most : next;
            }
        }
    }

    private static float[] twice(float[] a, int size) { return finer(finer(a, size, size, true), 2 * size, size, false); }

    /** Two points for every one, on a cubic curve. Sideways it goes round. */
    private static float[] finer(float[] a, int wide, int high, boolean sideways) {
        int w = sideways ? wide * 2 : wide, h = sideways ? high : high * 2;
        float[] out = new float[w * h];
        // The weights of the four points around a place a quarter of the way from the second to the third.
        float w0 = 27 / 384f, w1 = 235 / 384f, w2 = 121 / 384f, w3 = 1 / 384f;
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
            int line = y * wide, i = line + x, step = sideways ? 1 : wide;
            int b = sideways ? line + (x - 1 & wide - 1) : y == 0 ? i : i - wide, c = sideways ? line + (x + 1 & wide - 1) : y == high - 1 ? i : i + wide;
            int a2 = sideways ? line + (x - 2 & wide - 1) : y < 2 ? x : i - 2 * step, d = sideways ? line + (x + 2 & wide - 1) : y > high - 3 ? (high - 1) * wide + x : i + 2 * step;
            out[sideways ? y * w + x * 2 : y * 2 * w + x] = w0 * a[c] + w1 * a[i] + w2 * a[b] + w3 * a[a2];
            out[sideways ? y * w + x * 2 + 1 : (y * 2 + 1) * w + x] = w0 * a[b] + w1 * a[i] + w2 * a[c] + w3 * a[d];
        }
        return out;
    }

    private static void upload(int texture, float[] field) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R16F, SIZE * 2, SIZE * 2, 0, GL_RED, GL_FLOAT, LookKit.floats(field.length).put(field).flip());
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
    }
}
