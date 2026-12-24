package com.openggf.android;

import java.util.Arrays;
import java.util.Set;

/**
 * Gives each connected controller a small engine slot (0..15) in place of its raw Android
 * device ID, which is arbitrary and often above 15. A controller takes the lowest free slot
 * when it connects and keeps it until it disconnects; a seventeenth controller gets none.
 * Plain Java (no Android types) so it can be tested on a desktop JVM.
 */
final class ControllerSlots {
    static final int COUNT = 16;
    private static final int FREE = Integer.MIN_VALUE;
    private final int[] rawIds = new int[COUNT];

    ControllerSlots() { clear(); }

    /** Returns the controller's slot, giving it the lowest free one if it has none, or -1 when all are taken. */
    int assign(int rawId) {
        int existing = slotOf(rawId);
        if (existing >= 0) return existing;
        for (int slot = 0; slot < COUNT; slot++) {
            if (rawIds[slot] == FREE) {
                rawIds[slot] = rawId;
                return slot;
            }
        }
        return -1;
    }

    int slotOf(int rawId) {
        for (int slot = 0; slot < COUNT; slot++) if (rawIds[slot] == rawId) return slot;
        return -1;
    }

    /** Raw Android ID in this slot, or {@link Integer#MIN_VALUE} when it is free. */
    int rawIdAt(int slot) { return rawIds[slot]; }

    boolean used(int slot) { return rawIds[slot] != FREE; }

    void release(int rawId) {
        int slot = slotOf(rawId);
        if (slot >= 0) rawIds[slot] = FREE;
    }

    void retainAll(Set<Integer> connected) {
        for (int slot = 0; slot < COUNT; slot++) {
            if (rawIds[slot] != FREE && !connected.contains(rawIds[slot])) rawIds[slot] = FREE;
        }
    }

    void clear() { Arrays.fill(rawIds, FREE); }
}
