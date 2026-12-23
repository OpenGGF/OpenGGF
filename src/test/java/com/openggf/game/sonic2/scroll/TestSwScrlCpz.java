package com.openggf.game.sonic2.scroll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestSwScrlCpz {
    @Test
    void clippedRippleStartsAtThePhaseByteAndOnlyAdvancesOnServicedDeformations() {
        var tables = mock(ParallaxTables.class);
        when(tables.getRippleSigned(0)).thenReturn(-1);
        when(tables.getRippleSigned(31)).thenReturn(3);
        var scroll = new SwScrlCpz(tables);
        var lines = new int[224];
        int x = 640, y = (18 * 16 + 5) * 4;
        // Enter five lines into the seam. The remaining eleven lines still
        // read from the start of the ripple, then BG2 runs at half speed.
        scroll.update(lines, x, y, 7, 0);
        assertEquals(-81, (short) lines[0]);
        assertEquals(-80, (short) lines[10]);
        assertEquals(-320, (short) lines[11]);
        scroll.update(lines, x, y, 9, 0);
        assertEquals(-81, (short) lines[0], "A paused eighth wait did not run deformation");
        scroll.update(lines, x, y, 16, 0);
        assertEquals(-77, (short) lines[0]);
        var saved = scroll.captureRewindState();
        var expected = lines.clone();
        scroll.update(lines, x + 17, y - 9, 24, 0);
        assertNotEquals(expected[0], lines[0]);
        scroll.restoreRewindState(saved);
        scroll.rebuildOutput(lines, x, y, 16, 0);
        assertArrayEquals(expected, lines);
        scroll.update(lines, x, y, 16, 0);
        assertArrayEquals(expected, lines, "Refreshing the same service must not spend another phase");
    }
}
