package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Pins the column-major layout that replaced JOML's {@code Matrix4f.ortho2D(...).get(float[])}. */
class TestOrthoMatrix {

    @Test
    void ortho2DMapsTheRectangleToClipSpace() {
        float[] matrix = OrthoMatrix.ortho2D(-40, 360, 0, 224);

        assertArrayEquals(new float[] {
                2f / 400, 0, 0, 0,
                0, 2f / 224, 0, 0,
                0, 0, -1, 0,
                -0.8f, -1, 0, 1}, matrix, 1e-7f);
        assertArrayEquals(new float[] {-1, -1}, clip(matrix, -40, 0), 1e-6f);
        assertArrayEquals(new float[] {1, 1}, clip(matrix, 360, 224), 1e-6f);
    }

    @Test
    void ortho2DWritesIntoAndReturnsTheDestination() {
        float[] dest = new float[16];
        java.util.Arrays.fill(dest, 7f);

        assertSame(dest, OrthoMatrix.ortho2D(dest, 0, 320, 0, 224));
        assertArrayEquals(OrthoMatrix.ortho2D(0, 320, 0, 224), dest);
    }

    @Test
    void translatedXShiftsInputCoordinates() {
        float[] base = OrthoMatrix.ortho2D(0, 320, 0, 224);
        float[] shifted = OrthoMatrix.translatedX(base, 40);

        assertArrayEquals(clip(base, 140, 50), clip(shifted, 100, 50), 1e-6f);
        assertArrayEquals(OrthoMatrix.ortho2D(0, 320, 0, 224), base);
    }

    @Test
    void identityHasUnitDiagonal() {
        assertArrayEquals(new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1},
                OrthoMatrix.identity());
    }

    private static float[] clip(float[] m, float x, float y) {
        return new float[] {m[0] * x + m[4] * y + m[12], m[1] * x + m[5] * y + m[13]};
    }
}
