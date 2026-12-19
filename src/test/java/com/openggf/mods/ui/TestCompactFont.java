package com.openggf.mods.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCompactFont {
    @Test
    void decodedRowsKeepCaseFoldingSpaceAdvancePunctuationAndFallback() {
        int[][] rows = new int[4][7];
        CompactFont.glyphs("a #Δ", 10, 20, 2, (x, y, w, h) -> {
            assertEquals(2, h);
            int column = (x - 10) / 2;
            int mask = ((1 << (w / 2)) - 1) << (5 - column % 6 - w / 2);
            int row = (y - 20) / 2;
            assertEquals(0, rows[column / 6][row] & mask, "each translucent pixel is emitted once");
            rows[column / 6][row] |= mask;
        });
        assertArrayEquals(new int[] {14, 17, 17, 31, 17, 17, 17}, rows[0]);
        assertArrayEquals(new int[7], rows[1]);
        assertArrayEquals(new int[] {10, 10, 31, 10, 31, 10, 10}, rows[2]);
        assertArrayEquals(new int[] {14, 17, 1, 2, 4, 0, 4}, rows[3]);
    }
}
