package com.openggf.game.internal;

/** The one-time initial-base count for an independently prepared Sonic CD stage load. */
@FunctionalInterface
public interface CdStageLoadInterruptCountAdmission {
    int admitStageLoadInterruptCount(String verifiedProgramFingerprint);
}
