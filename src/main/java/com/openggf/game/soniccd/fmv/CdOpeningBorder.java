package com.openggf.game.soniccd.fmv;

import com.openggf.game.soniccd.program.CdProgramScreenRenderer;

import java.util.Objects;

/**
 * The opening video's border ({@code Map_Border}, drawn by {@code DrawBorder}, FMV/Main (Opening).asm:657-667),
 * carried on past its native 40 columns for wide windows. The border's background is one pattern of 20 x 12 cells.
 * The map shows most of it around the picture, and each cell here is copied from a place where the map shows it.
 *
 * <p>The picture and its shadow hide the middle columns of pattern rows 5-9 everywhere. The pattern nearly repeats
 * every 10 columns and 6 rows, so those cells come from the near copy the map does show: the left end of the same row
 * or the row six away.
 */
final class CdOpeningBorder implements CdProgramScreenRenderer.SideCells {
    static final int COLUMNS = 40, ROWS = 28;
    private static final int PATTERN_COLUMNS = 20, PATTERN_ROWS = 12, HALF_COLUMNS = 10, HALF_ROWS = 6;
    /** In pattern rows 5-9 only columns 0-2 and 18-19 stay visible, and column 17 on row 5. */
    private static final int FIRST_HIDDEN_ROW = 5, FIRST_WHOLE_ROW = 10, FIRST_HIDDEN_COLUMN = 3, FIRST_RIGHT_COLUMN = 17;

    private final byte[] map;

    /** {@code map} is the border map: 28 rows of 40 big-endian cell words. */
    CdOpeningBorder(byte[] map) {
        this.map = Objects.requireNonNull(map, "map");
        if (map.length < 2 * COLUMNS * ROWS) throw new IllegalArgumentException("Border map of " + map.length + " bytes");
    }

    /** The cell the border's map holds, column 0-39. */
    int nativeWord(int column, int row) { return CdOpeningProgram.word(map, 2 * (row * COLUMNS + column)); }

    /** The background cell at any column; 0 is the native picture's left edge. */
    @Override
    public int word(int column, int row) {
        int c = Math.floorMod(column, PATTERN_COLUMNS), r = Math.floorMod(row, PATTERN_ROWS);
        if (r < FIRST_HIDDEN_ROW) return nativeWord(c, r);
        // Rows 22 and 23 show pattern rows 10 and 11 on both sides of the logo.
        if (r >= FIRST_WHOLE_ROW) return nativeWord(c < HALF_COLUMNS ? c : c + PATTERN_COLUMNS, r + PATTERN_ROWS);
        if (c < FIRST_HIDDEN_COLUMN) return nativeWord(c, r);
        // Column 17 is under the shadow except on the row level with the frame's top edge.
        if (c > FIRST_RIGHT_COLUMN || c == FIRST_RIGHT_COLUMN && r == FIRST_HIDDEN_ROW) {
            return nativeWord(c + PATTERN_COLUMNS, r);
        }
        int half = c % HALF_COLUMNS;
        return half < FIRST_HIDDEN_COLUMN ? nativeWord(half, r) : word(half, r + HALF_ROWS);
    }
}
