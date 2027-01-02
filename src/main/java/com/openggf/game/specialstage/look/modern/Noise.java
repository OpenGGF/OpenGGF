package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/** Repeating cloud noise in red. Green is finer. */
public final class Noise implements LookKit.Resource {
    private static final int SIZE = 128;

    public final int texture = glGenTextures();

    public Noise() {
        ByteBuffer out = ByteBuffer.allocateDirect(SIZE * SIZE * 4);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double cloud = 0, fine = 0;
                for (int o = 0; o < 4; o++) cloud += value(x / (32.0 / (1 << o)), y / (32.0 / (1 << o)), 4 << o, o) / (2 << o);
                for (int o = 0; o < 3; o++) fine += value(x / (8.0 / (1 << o)), y / (8.0 / (1 << o)), 16 << o, o + 9) / (2 << o);
                out.put((byte) Math.round(cloud / 0.9375 * 255)).put((byte) Math.round(fine / 0.875 * 255)).put((byte) 0).put((byte) 255);
            }
        }
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, out.flip());
        LookKit.filter(GL_LINEAR, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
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

    @Override public void close() {
        glDeleteTextures(texture);
    }
}
