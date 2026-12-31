package com.openggf.game.sonic1.scroll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** Deform_MZ (REV01) divides eight times the cloud range by five, not the range itself. */
class TestSwScrlMz {
    @Test
    void cloudStripsSlowFromHalfToAFifthOfTheCamera() {
        var scroll = new SwScrlMz();
        int[] lines = new int[224];
        scroll.init(0);
        // Camera y 432 is above the $1C8 threshold, so the first strip starts on line 0.
        scroll.update(lines, 1000, 432, 0, 0);
        int[] strips = new int[7];
        for (int i = 0; i < strips.length; i++) strips[i] = (short) lines[i * 16 + 8];
        // Five cloud strips, then the mountains at a quarter speed.
        assertArrayEquals(new int[] {-500, -425, -350, -275, -200, -250, -250}, strips);
    }
}
