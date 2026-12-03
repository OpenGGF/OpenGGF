package com.openggf.level;

/** Internal access to the four packed words used by engine sprite presentation. */
public final class PatternPackedInternalAccess {
    private PatternPackedInternalAccess() { }

    public static long word(Pattern pattern, int word) {
        return pattern.packedWord(word);
    }

    public static long pack(byte[] pixels, int first) {
        long value = 0;
        for (int i = 0; i < 16; i++) {
            value |= (long) (pixels[first + i] & 15) << (4 * i);
        }
        return value;
    }
}
