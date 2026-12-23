package com.openggf.game.internal;

/** A stock registry whose level slots do not correspond one-to-one to the acts creators see. */
public interface DevelopmentActSelector {
    /** Resolve a one-based act number to the default playable slot for a fresh launch. */
    int developmentActIndex(int zoneIndex, int actNumber);
}
