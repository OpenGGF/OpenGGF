package com.openggf.game.internal;

/** Reports a native time trial owned by the game's program flow. */
@FunctionalInterface
public interface NativeTimedRun {
    boolean active();
}
