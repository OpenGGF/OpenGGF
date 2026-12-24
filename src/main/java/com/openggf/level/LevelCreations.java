package com.openggf.level;

import com.openggf.level.objects.creation.CreationArt;
import com.openggf.level.objects.creation.CreationLibrary;

/** Engine access to a level's immutable library and its derived presentation cache. */
public final class LevelCreations {
    private LevelCreations() { }
    public static CreationLibrary library(Level level) {
        return level instanceof AbstractLevel base ? base.creations() : CreationLibrary.EMPTY;
    }
    public static void install(AbstractLevel level, CreationLibrary library) { level.setCreations(library); }
    /** A project may have an independent sprite history and older level commands. */
    public static void onPlacementEdit(MutableLevel level, Runnable reconcile) {
        level.reconcileCreations = reconcile;
    }
    public static CreationArt art(AbstractLevel level) { return level.creationArt(); }
}
