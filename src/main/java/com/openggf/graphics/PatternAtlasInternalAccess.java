package com.openggf.graphics;

/** Engine access to level-load residency and diagnostics. */
public final class PatternAtlasInternalAccess {
    private PatternAtlasInternalAccess() { }

    public static void reclaimLevelPatterns(PatternAtlas atlas) {
        if (atlas != null) {
            atlas.reclaimLevelPatterns();
        }
    }

    public static Object levelResidency(PatternAtlas atlas, int patternId) {
        return atlas == null ? null : atlas.levelResidency(patternId);
    }

    public static boolean usesMultiplePages(PatternAtlas atlas) {
        return atlas != null && atlas.usesMultiplePages();
    }

    public static String describeOccupancy(PatternAtlas atlas) {
        return atlas.describeOccupancy();
    }
}
