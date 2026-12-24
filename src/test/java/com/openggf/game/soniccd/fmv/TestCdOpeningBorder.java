package com.openggf.game.soniccd.fmv;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The opening video's border carried past its map, on a synthetic map laid out like the disc's. */
class TestCdOpeningBorder {
    private static final int FRAME = 0xFFF;
    private final CdOpeningBorder border = new CdOpeningBorder(map());

    @Test
    void theBackgroundContinuesPastBothEdgesWithoutTheFrameShadowOrLogo() {
        for (int row = 0; row < CdOpeningBorder.ROWS; row++) {
            for (int column = -80; column < 120; column++) {
                int word = border.word(column, row);
                assertNotEquals(FRAME, word, "column " + column + ", row " + row);
                assertEquals(border.word(column + 20, row), word, "repeats every 20 columns");
                int r = row % 12, c = Math.floorMod(column, 20);
                if (shown(r, c)) assertEquals(pattern(r, c), word, "column " + column + ", row " + row);
                else assertEquals(pattern(c % 10 < 3 ? r : (r + 6) % 12, c % 10), word, "hidden column " + column + ", row " + row);
            }
        }
    }

    @Test
    void itMeetsTheMapsOwnEdgeCells() {
        for (int row = 0; row < CdOpeningBorder.ROWS; row++) {
            for (int column : new int[]{0, 1, 2, 38, 39}) {
                assertEquals(border.nativeWord(column, row), border.word(column, row), "column " + column + ", row " + row);
            }
        }
    }

    @Test
    void aShortMapIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new CdOpeningBorder(new byte[2 * 40 * 28 - 1]));
    }

    private static int pattern(int row, int column) { return 0x100 + row * 20 + column; }

    /** Whether the map shows this pattern cell anywhere outside {@link #covered}. */
    private static boolean shown(int patternRow, int patternColumn) {
        for (int row = patternRow; row < 28; row += 12) {
            for (int column = patternColumn; column < 40; column += 20) if (!covered(row, column)) return true;
        }
        return false;
    }

    /** The picture's frame with its shadow, and the logo below it. */
    private static boolean covered(int row, int column) {
        return row >= 5 && row <= 21 && column >= 3 && column <= 37 && !(row == 5 && column == 37)
                || row >= 21 && column >= 11 && column <= 28;
    }

    private static byte[] map() {
        byte[] map = new byte[2 * 40 * 28];
        for (int row = 0; row < 28; row++) {
            for (int column = 0; column < 40; column++) {
                int word = covered(row, column) ? FRAME : pattern(row % 12, column % 20);
                map[2 * (row * 40 + column)] = (byte) (word >> 8);
                map[2 * (row * 40 + column) + 1] = (byte) word;
            }
        }
        return map;
    }
}
