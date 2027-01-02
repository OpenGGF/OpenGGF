package com.openggf.game.internal;

/** Levels where rings power mandatory flight and must remain available in a no-supplies fight. */
@FunctionalInterface
public interface FlightRingFuel {
    boolean required(int zone, int act);
}
