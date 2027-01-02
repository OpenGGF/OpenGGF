package com.openggf.game.internal;

/** Optional first-visit presentation work. Loading never waits for it. */
@FunctionalInterface
public interface EntryPreparation {
    void start();
}
