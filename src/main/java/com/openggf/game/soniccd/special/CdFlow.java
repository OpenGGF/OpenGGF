package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/** The colour numbers in a field of light are steps of a slope that the palette runs down. This makes the slope again. */
final class CdFlow {
    /** A field is as many lines high. Stage 1's goes round after as many dots, and stage 6's after twice as many. */
    static final int SIZE = 128;
    private static final int GL_R16F = 0x822D, GL_RGBA16F = 0x881A;

    private CdFlow() { }

    /** Stage 1: numbers 47 down to 40 and then 33 up to 39, from the top of a wave to its bottom. */
    static int slope(int texture, byte[] dots) {
        float[] field = new float[SIZE * SIZE];
        for (int i = 0; i < field.length; i++) {
            int n = number(dots, i % SIZE, i / SIZE);
            field[i] = n >= 40 ? n - 40 : 32 - n;
        }
        // Three means of means are nearly a bell curve, and it's wider than most steps.
        for (int i = 0; i < 3; i++) field = mean(field, SIZE, 2);
        return texture(texture, GL_R16F, SIZE, GL_RED, LookKit.floats(field.length).put(field).flip());
    }

    /**
     * Stage 6: numbers 33 to 45 close to a ring. Two neighbours are never more than two steps apart, so a walk from dot to
     * dot tells how high each lies. The texture has that, and how steep it is to the right and down.
     */
    static int ring(int texture, byte[] dots) {
        int wide = 2 * SIZE;
        float[] steps = new float[wide * SIZE], field;
        steps[0] = number(dots, 0, 0) - 33;
        for (int i = 1; i < steps.length; i++) {
            int x = i % wide, y = i / wide, from = i < wide ? i - 1 : i - wide;
            steps[i] = steps[from] + Math.floorMod(number(dots, x, y) - number(dots, from % wide, from / wide) + 6, 13) - 6;
        }
        // Between the edges of a step it rises evenly. Each mean fills in what is smaller than the last, and no dot leaves its step.
        field = steps.clone();
        for (int reach : new int[] {9, 7, 5, 4, 3, 3, 2, 2, 1, 1}) {
            field = mean(mean(field, wide, reach), wide, reach);
            for (int i = 0; i < field.length; i++) field[i] = Math.clamp(field[i], steps[i] - 0.5f, steps[i] + 0.5f);
        }
        for (int i = 0; i < 3; i++) field = mean(field, wide, 1);
        FloatBuffer out = LookKit.floats(field.length * 4);
        for (int i = 0; i < field.length; i++) {
            int x = i % wide, line = i - x;
            out.put(field[i]).put((field[line + (x + 1) % wide] - field[line + (x + wide - 1) % wide]) / 2)
                    .put((field[Math.min(i + wide, field.length - wide + x)] - field[Math.max(i - wide, x)]) / 2).put(0);
        }
        return texture(texture, GL_RGBA16F, wide, GL_RGBA, out.flip());
    }

    /**
     * Stage 6's lines sway, and the disc moves them by whole dots. This evens that out, and keeps every second line.
     *
     * @param scroll a frame's, where the farther plane has the odd numbers
     */
    static void sway(float[] scroll, float[] out, int from) {
        float[] line = new float[SIZE], next = new float[SIZE];
        for (int i = 0; i < SIZE; i++) line[i] = scroll[i * 2 + 1];
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < SIZE; i++) next[i] = (line[i + SIZE - 1 & SIZE - 1] + line[i] + line[i + 1 & SIZE - 1]) / 3;
            float[] was = line;
            line = next;
            next = was;
        }
        for (int i = 0; i < SIZE / 2; i++) out[from + i] = line[i * 2];
    }

    private static int number(byte[] dots, int x, int y) { return dots[(SIZE + y) * CdSkyPlace.DOTS + x]; }

    private static int texture(int texture, int kept, int wide, int format, FloatBuffer data) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, kept, wide, SIZE, 0, format, GL_FLOAT, data);
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        return texture;
    }

    /** Of all the dots that are no further away than "reach", along the lines and then across them. Sideways the field goes round. */
    private static float[] mean(float[] a, int wide, int reach) {
        float[] along = new float[a.length], out = new float[a.length];
        float part = 1f / (2 * reach + 1);
        for (int line = 0; line < a.length; line += wide) {
            float sum = 0;
            for (int k = -reach; k <= reach; k++) sum += a[line + Math.floorMod(k, wide)];
            for (int x = 0; x < wide; x++) {
                along[line + x] = sum * part;
                sum += a[line + (x + reach + 1) % wide] - a[line + (x + wide - reach) % wide];
            }
        }
        for (int y = 0; y < SIZE; y++) for (int k = -reach; k <= reach; k++) {
            int line = Math.clamp(y + k, 0, SIZE - 1) * wide, to = y * wide;
            for (int x = 0; x < wide; x++) out[to + x] += along[line + x] * part;
        }
        return out;
    }
}
