package com.openggf.android;

import java.util.Arrays;

/**
 * ES keeps each uniform's value in the linked program until the next link.
 * This driver owns every write in one Android context. Keep a bounded table
 * even for sparse vendor locations. Collisions just send an extra call.
 */
final class ScalarUniforms {
    private static final int SLOTS = 512;
    private final int[] programs = new int[SLOTS];
    private final int[] locations = new int[SLOTS];
    private final int[] values = new int[SLOTS];
    private int current;

    void use(int program) {
        current = program;
    }

    /** Relink, name reuse or an array write that may cover multiple scalar locations. */
    void invalidate() {
        Arrays.fill(programs, 0);
    }

    boolean changed(int location, int bits) {
        // Each linked location has a single type. Compare float bits to preserve signed zero.
        if (current == 0 || location < 0) return true;
        int slot = (current * 73 + location) & (SLOTS - 1);
        if (programs[slot] == current && locations[slot] == location && values[slot] == bits) return false;
        programs[slot] = current;
        locations[slot] = location;
        values[slot] = bits;
        return true;
    }
}
