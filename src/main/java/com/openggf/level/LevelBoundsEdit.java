package com.openggf.level;

/** Changes an authored level's camera limits in place, so edit history built on that level stays valid. */
public final class LevelBoundsEdit {
    private LevelBoundsEdit() { }

    public static void apply(MutableLevel level, int minX, int maxX, int minY, int maxY) {
        level.minX = minX;
        level.maxX = maxX;
        level.minY = minY;
        level.maxY = maxY;
    }
}
