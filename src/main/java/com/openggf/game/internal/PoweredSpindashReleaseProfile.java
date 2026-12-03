package com.openggf.game.internal;

/** Character-specific release speeds supplied by the active native powered form. */
public interface PoweredSpindashReleaseProfile {
    /** A defensive copy of the native charge table, or null to use the host default. */
    short[] poweredSpindashReleaseSpeeds();
}
