package com.openggf.game.sonic2.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestHtzEarthquakeBgOverlayEffect {
    @Test
    void onlyPresentHighTilesContributeAcrossHorizontalWrapAndClippedRows() {
        var bounds = new HtzEarthquakeBgOverlayEffect.Coverage();
        byte[] map = new byte[3 * 2 * 4];
        map[1] = (byte) 0x80; // high, absent
        map[7] = (byte) 0xff; // present, low
        map[9] = (byte) 0x80;
        map[11] = (byte) 0xff; // high at (16, 0)

        bounds.find(map, 3, 2, -3, -5, 18, 10);
        assertEquals(0, bounds.left);
        assertEquals(3, bounds.right);
        assertEquals(5, bounds.top);
        assertEquals(10, bounds.bottom);

        bounds.find(map, 3, 2, 0, 0, 16, 16);
        assertEquals(0, bounds.right, "no visible priority tile on the next picture");
        bounds.find(map, 3, 2, 16, 16, 8, 8);
        assertEquals(0, bounds.right, "earthquake Y does not wrap");
    }
}
