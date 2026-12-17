package com.openggf.game.soniccd.objects.ccz;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code MetalSonicBob} (objects/r3/intro.asm:121-131) bobs four pixels around {@code var_32}, whose low word is Amy's
 * slot address. Expected Y values are native R31A hover rows 791-850 (Metal Sonic in slot 52, Amy in slot 34, base $3E8).
 */
class TestCczMetalSonicBob {
    @Test
    void hoverMatchesNativeRowsIncludingAmysAddressCarry() {
        int amy = CczMetalSonic.slotAddress(34);
        assertEquals(0xD880, amy);
        int[][] phaseAndY = {{0x00, 0x3E8}, {0x04, 0x3E9}, {0x0C, 0x3EA}, {0x98, 0x3E6}, {0xC4, 0x3E4}, {0xEC, 0x3E6}};
        for (int[] row : phaseAndY) {
            assertEquals(row[1], CczMetalSonic.bobY(row[0], 0x3E8, amy) >>> 16, "phase " + Integer.toHexString(row[0]));
        }
        // Without Amy's sub-pixel word, phase $0C stays a pixel higher than native.
        assertEquals(0x3E9, CczMetalSonic.bobY(0x0C, 0x3E8, 0) >>> 16);
    }
}
