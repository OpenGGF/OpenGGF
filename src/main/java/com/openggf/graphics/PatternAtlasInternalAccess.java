package com.openggf.graphics;

/** Engine access to atlas residency, solid mapping pieces and diagnostics. */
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

    /** A solid mapping piece can use one atlas tile at the size of the whole piece. */
    public static boolean trySolidPiece(GraphicsManager graphics, int first, int palette, int x, int y,
                                        int columns, int rows) {
        return graphics.trySolidPiece(first, palette, x, y, columns, rows);
    }

    public static String describeOccupancy(PatternAtlas atlas) {
        return atlas.describeOccupancy();
    }
}
