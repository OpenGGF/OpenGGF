package com.openggf.platform.gl;

import java.util.Arrays;

/**
 * A uniform has one type and retains its value until the next link. Use bounded
 * storage even for sparse driver locations. Collisions only cost another write.
 */
final class UniformValues {
    private static final int LOCATIONS_PER_PROGRAM = 64;
    private static final int SLOTS = 16 * LOCATIONS_PER_PROGRAM;
    private final int[] programs = new int[SLOTS];
    private final int[] locations = new int[SLOTS];
    private final int[] values = new int[SLOTS * 4];
    private int current;
    private final int[] matrixPrograms = new int[16];
    private final int[] matrixLocations = new int[16];
    private final float[][] matrices = new float[16][16];

    void use(int program) {
        current = program;
    }

    /** Relink, name reuse or an array write covering multiple locations. */
    void invalidate() {
        Arrays.fill(programs, 0);
        Arrays.fill(matrixPrograms, 0);
    }

    boolean changed(int location, int bits) {
        return changed(location, bits, 0, 0, 0);
    }

    boolean changed(int location, int a, int b, int c, int d) {
        if (location == -1) return false;
        if (current == 0) return true;
        // Keep dense uniform ranges disjoint. Overlapping them can make two
        // alternating plane programs evict every input on every pass.
        int slot = (current * LOCATIONS_PER_PROGRAM + location) & (SLOTS - 1);
        int i = slot * 4;
        if (programs[slot] == current && locations[slot] == location
                && values[i] == a && values[i + 1] == b && values[i + 2] == c && values[i + 3] == d) {
            return false;
        }
        programs[slot] = current;
        locations[slot] = location;
        values[i] = a;
        values[i + 1] = b;
        values[i + 2] = c;
        values[i + 3] = d;
        return true;
    }

    boolean matrixChanged(int location, boolean transpose, float[] value) {
        if (location == -1) return false;
        int slot = current & (matrices.length - 1);
        float[] matrix = matrices[slot];
        if (current == 0 || transpose || value.length != matrix.length) {
            Arrays.fill(matrixPrograms, 0);
            return true;
        }
        if (current == matrixPrograms[slot] && location == matrixLocations[slot] && Arrays.equals(matrix, value)) return false;
        matrixPrograms[slot] = current;
        matrixLocations[slot] = location;
        System.arraycopy(value, 0, matrix, 0, matrix.length);
        return true;
    }
}
