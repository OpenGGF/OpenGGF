package com.openggf.game.sonic2.scroll;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS2ScanlineShake {
    @Test
    void horizontalShakeMovesTheCameraCopyOnly() {
        var tables = mock(ParallaxTables.class);
        byte[] ripple = new byte[66];
        ripple[1] = 3;
        when(tables.getRippleData()).thenReturn(ripple);
        when(tables.getRippleSigned(1)).thenReturn(3);
        when(tables.getRippleDataLength()).thenReturn(ripple.length);
        byte[] heights = new byte[24];
        Arrays.fill(heights, (byte) 24);
        when(tables.getMczRowHeights()).thenReturn(heights);
        var lines = new int[224];
        var ruin = new SwScrlArz(tables, () -> true);
        ruin.update(lines, 7, 0x180, 0, 0);
        assertEquals(3, ruin.getShakeOffsetX());
        assertEquals(-7, lines[0] >> 16);
        assertEquals(-7, (short) lines[0]);
        var cave = new SwScrlMcz(tables, () -> true);
        cave.update(lines, 7, 0x180, 0, 0);
        assertEquals(3, cave.getShakeOffsetX());
        assertEquals(-7, lines[0] >> 16);
    }

    @Test
    void ruinPreservesCatchUpAcrossRewindAndRepeatedPictures() {
        var ruin = new SwScrlArz(null, () -> false);
        var lines = new int[224];
        // InitCam_ARZ clears the target fraction. The next pixel of
        // travel adds 281/256 to 10, not to 10 + 250/256.
        ruin.init(0, 10, 0x180);
        ruin.update(lines, 11, 0x180, 0, 0);
        assertEquals(11, ruin.getBgXActual());
        for (int i = 1; i <= 12; i++) ruin.update(lines, 11 + 16 * i, 0x180, i, 0);
        assertEquals(203, ruin.getBgXActual());
        assertTrue(ruin.getBgXTarget() > ruin.getBgXActual());
        assertEquals(203, ruin.getBgCameraX());
        var stored = ruin.captureRewindState();
        int[] before = lines.clone();
        ruin.update(lines, 203, 0x180, 13, 0);
        assertEquals(219, ruin.getBgXActual());
        var next = lines.clone();
        ruin.update(lines, 187, 0x190, 14, 0);

        ruin.restoreRewindState(stored);
        for (int i = 0; i < 2; i++) {
            ruin.rebuildOutput(lines, 203, 0x180, 12, 0);
            assertArrayEquals(before, lines);
        }
        ruin.update(lines, 203, 0x180, 13, 0);
        assertArrayEquals(next, lines);
    }

    @Test
    void ruinTruncatesTheQuotientBeforeMultiplyingTheBandSpeed() {
        var lines = new int[224];
        var ruin = new SwScrlArz(null, () -> false);
        // Row eight begins after 485 lines. At X=3 its 7x rate uses floor(48 / 10).
        ruin.update(lines, 3, 0x180 + 485, 0, 0);
        assertEquals(-1, (short) lines[0]);
    }
}
