package com.openggf.graphics;

/**
 * Column-major 4x4 matrices for the engine's 2D projections, laid out as OpenGL's
 * {@code glUniformMatrix4fv(..., false, ...)} expects.
 *
 * <p>Every projection uses the near/far range -1..1, so z maps to -z and needs no
 * translation term.
 */
public final class OrthoMatrix {
    private OrthoMatrix() {
    }

    /** A new orthographic projection mapping {@code left..right} and {@code bottom..top} to clip space. */
    public static float[] ortho2D(float left, float right, float bottom, float top) {
        return ortho2D(new float[16], left, right, bottom, top);
    }

    /** Writes an orthographic projection into {@code dest} and returns it. */
    public static float[] ortho2D(float[] dest, float left, float right, float bottom, float top) {
        java.util.Arrays.fill(dest, 0, 16, 0f);
        dest[0] = 2f / (right - left);
        dest[5] = 2f / (top - bottom);
        dest[10] = -1f;
        dest[12] = (right + left) / (left - right);
        dest[13] = (top + bottom) / (bottom - top);
        dest[15] = 1f;
        return dest;
    }

    /** A new identity matrix. */
    public static float[] identity() {
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1f;
        return matrix;
    }

    /** A new matrix equal to {@code matrix} followed by a translation of {@code x} along the x axis. */
    public static float[] translatedX(float[] matrix, float x) {
        float[] result = matrix.clone();
        for (int row = 0; row < 4; row++) {
            result[12 + row] += matrix[row] * x;
        }
        return result;
    }
}
