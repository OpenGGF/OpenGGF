package com.openggf.game.internal;

/** Levels whose own objects lock the controls during entry, outside the shared title-card mode. */
public interface LevelControlLock {
    boolean controlsLocked();
}
