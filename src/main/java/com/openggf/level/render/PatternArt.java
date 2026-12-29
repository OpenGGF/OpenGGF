package com.openggf.level.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;

import com.openggf.level.Pattern;

/** Draw-free art transfers keep their tile IDs and share one atlas batch on GLES. */
public final class PatternArt {
    private PatternArt() { }

    /** Sparse art leaves absent entries untouched, including holes between two live tiles. */
    public static int cacheSparsePatterns(GraphicsManager graphics, Pattern[] patterns, int base) {
        return cacheSparsePatterns(graphics, patterns, base, 0, patterns.length);
    }

    /** Publish a subrange at its original offsets, stopping at the end of the art. */
    public static int cacheSparsePatterns(GraphicsManager graphics, Pattern[] patterns, int base,
                                          int first, int count) {
        return cachePatterns(graphics, patterns, base, first, Math.min(first + count, patterns.length), true);
    }

    /** A contiguous transfer reserves every slot, even when a pattern is null. */
    public static void cachePatternRange(GraphicsManager graphics, Pattern[] patterns, int base, int count) {
        cachePatterns(graphics, patterns, base, 0, count, false);
    }

    private static int cachePatterns(GraphicsManager graphics, Pattern[] patterns, int base, int first,
                                     int end, boolean skipHoles) {
        boolean batch = PatternAtlasInternalAccess.beginEmbeddedBatch(graphics);
        int cached = 0;
        try {
            for (int i = first; i < end; i++) {
                if (skipHoles && patterns[i] == null) continue;
                graphics.cachePatternTexture(patterns[i], base + i);
                cached++;
            }
        } finally {
            if (batch) graphics.endPatternAtlasBatch();
        }
        return cached;
    }
}
