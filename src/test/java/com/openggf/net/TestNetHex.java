package com.openggf.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestNetHex {
    @Test
    void formatsLowercaseBytesAndEndExclusiveRanges() {
        byte[] bytes = {0, 0x0f, (byte) 0xa5, (byte) 0xff};
        assertEquals("000fa5ff", NetHex.format(bytes));
        assertEquals("0fa5", NetHex.format(bytes, 1, 3));
        assertEquals("", NetHex.format(bytes, 4, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> NetHex.format(bytes, 2, 5));
    }

    @Test
    void acceptsBothCasesAndRejectsMalformedOrNonAsciiPins() {
        assertArrayEquals(new byte[] {0x0f, (byte) 0xa5, (byte) 0xff}, NetHex.parse("0Fa5FF"));
        assertArrayEquals(new byte[0], NetHex.parse(""));
        assertThrows(IllegalArgumentException.class, () -> NetHex.parse("abc"));
        assertThrows(NumberFormatException.class, () -> NetHex.parse("0g"));
        assertThrows(NumberFormatException.class, () -> NetHex.parse("０f"));
    }
}
