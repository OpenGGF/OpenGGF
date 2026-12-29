package com.openggf.level;

/** Internal access to packed sprite pixels and resident pattern snapshot invalidation. */
public final class PatternPackedInternalAccess {
    private PatternPackedInternalAccess() { }

    /** Subclasses can supply different pixels on each copy, so never certify them. */
    public static Object pixelVersion(Pattern pattern) {
        return pattern != null && pattern.getClass() == Pattern.class ? pattern.pixelVersion() : null;
    }

    public static long word(Pattern pattern, int word) {
        return pattern.packedWord(word);
    }

    /**
     * One-shot flag shared by all patterns in a captured image. Holds no references
     * to the snapshot, level or queue. Like the pixels, it belongs to the game thread.
     */
    public static final class Watch {
        private boolean current = true;

        public void observe(Pattern pattern) {
            // Mod subclasses can implement getPixel using storage outside Pattern.
            if (pattern.getClass() != Pattern.class) current = false;
            if (current) pattern.watch(this);
        }

        public boolean isCurrent() { return current; }
        public void invalidate() { current = false; }
    }
}
