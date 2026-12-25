package com.openggf.platform;

import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestAndroidPortableMetadata {
    @Test
    void hexMatchesJdkForEveryByteAndBothCases() {
        byte[] bytes = new byte[256];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;

        HexFormat jdk = HexFormat.of();
        assertEquals(jdk.formatHex(bytes), HexBytes.format(bytes));
        assertEquals(jdk.formatHex(bytes, 4, 17), HexBytes.format(bytes, 4, 17));
        assertEquals(jdk.formatHex(bytes, 4, 4), HexBytes.format(bytes, 4, 4));
        assertEquals(jdk.withUpperCase().formatHex(bytes), HexBytes.formatUpper(bytes));
        assertArrayEquals(jdk.parseHex("09aAcCfF"), HexBytes.parse("09aAcCfF"));
        assertArrayEquals(jdk.parseHex(""), HexBytes.parse(""));
        assertThrows(IndexOutOfBoundsException.class, () -> HexBytes.format(bytes, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> HexBytes.parse("a"));
        assertThrows(NumberFormatException.class, () -> HexBytes.parse("１1"));
        assertThrows(NumberFormatException.class, () -> HexBytes.parse(" a"));
    }

    @Test
    void classMetadataIsComputedOncePerClass() {
        var calls = new AtomicInteger();
        var values = new ClassKeyCache<>(type -> calls.incrementAndGet());
        assertEquals(1, values.get(String.class));
        assertEquals(2, values.get(Integer.class));
        assertEquals(1, values.get(String.class));
    }
}
