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
    void ruinTruncatesTheQuotientBeforeMultiplyingTheBandSpeed() {
        var lines = new int[224];
        var ruin = new SwScrlArz(null, () -> false);
        // Row eight begins after 485 lines. At X=3 its 7x rate uses floor(48 / 10).
        ruin.update(lines, 3, 0x180 + 485, 0, 0);
        assertEquals(-1, (short) lines[0]);
    }
}
