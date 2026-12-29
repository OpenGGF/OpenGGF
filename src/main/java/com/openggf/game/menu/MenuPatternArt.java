package com.openggf.game.menu;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.level.Pattern;

/** Draw-free menu art transfers keep their tile IDs and share one atlas batch on GLES. */
public final class MenuPatternArt {
    private MenuPatternArt() { }

    /** Sparse art leaves absent entries untouched, including holes between two live tiles. */
    public static int cacheSparsePatterns(GraphicsManager graphics, Pattern[] patterns, int base) {
        return cachePatterns(graphics, patterns, base, patterns.length, true);
    }

    /** A contiguous transfer reserves every slot, even when a pattern is null. */
    public static void cachePatternRange(GraphicsManager graphics, Pattern[] patterns, int base, int count) {
        cachePatterns(graphics, patterns, base, count, false);
    }

    private static int cachePatterns(GraphicsManager graphics, Pattern[] patterns, int base, int count,
                                     boolean skipHoles) {
        boolean batch = PatternAtlasInternalAccess.beginEmbeddedBatch(graphics);
        int cached = 0;
        try {
            for (int i = 0; i < count; i++) {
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
