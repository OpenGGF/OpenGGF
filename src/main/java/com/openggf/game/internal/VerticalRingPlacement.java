package com.openggf.game.internal;

/** Selects levels whose native ring window is ordered by camera Y. */
@FunctionalInterface
public interface VerticalRingPlacement {
    boolean appliesTo(int zone);
}
