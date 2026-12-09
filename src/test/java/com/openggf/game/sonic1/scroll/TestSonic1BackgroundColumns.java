package com.openggf.game.sonic1.scroll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonic1BackgroundColumns {
    @Test
    void initialDrawAndEnteringColumnsRetainTheirSourceAcrossWrapAndReversal() {
        Sonic1BackgroundColumns columns = new Sonic1BackgroundColumns();
        columns.initialize(0);
        assertEquals(320, columns.sourceX(320));
        assertEquals(Sonic1BackgroundColumns.UNDRAWN, columns.sourceX(336));
        assertEquals(-1, columns.sourceX(511));

        assertFalse(columns.advance(0, 15));
        assertTrue(columns.advance(15, 16));
        assertEquals(336, columns.sourceX(336));
        assertEquals(Sonic1BackgroundColumns.UNDRAWN, columns.sourceX(352));

        for (int x = 32; x <= 208; x += 16) {
            columns.advance(x - 16, x);
        }
        assertEquals(528, columns.sourceX(16));
        assertEquals(32, columns.sourceX(32));
        var turningPoint = columns.capture();

        assertFalse(columns.advance(208, 207)); // The entering left block already holds this source.
        for (int x = 191; x >= 47; x -= 16) {
            columns.advance(x + 16, x);
        }
        assertEquals(16, columns.sourceX(16));
        assertEquals(512, columns.sourceX(0));

        columns.restore(turningPoint);
        assertEquals(528, columns.sourceX(16));
        assertEquals(32, columns.sourceX(32));
        assertFalse(columns.advance(208, 207));
    }
}
