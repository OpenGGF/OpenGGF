package com.openggf.util;

/** Packs sixteen indexed pixels into one word, with the first pixel in the low nibble. */
public final class PackedPatternWords {
    private PackedPatternWords() { }

    public static long pack(byte[] pixels, int first) {
        long value = 0;
        for (int i = 0; i < 16; i++) {
            value |= (long) (pixels[first + i] & 15) << (4 * i);
        }
        return value;
    }
}
