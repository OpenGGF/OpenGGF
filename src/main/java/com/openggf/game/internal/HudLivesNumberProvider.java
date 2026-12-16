package com.openggf.game.internal;

/** Game-owned palette and tile selection for the stock two-cell lives counter. */
public interface HudLivesNumberProvider {
    int paletteLine();

    /** Returns the left cell's cached pattern ID, or -1 for a blank cell. */
    int tensPattern(int lives, int digitBase, int debugBase);

    int unitsPattern(int lives, int digitBase);
}
