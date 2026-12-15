package com.openggf.level;

/** Internal access to the four packed words used by engine sprite presentation. */
public final class PatternPackedInternalAccess {
    private PatternPackedInternalAccess() { }

    public static long word(Pattern pattern, int word) {
        return pattern.packedWord(word);
    }

}
