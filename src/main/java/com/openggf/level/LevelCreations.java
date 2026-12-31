package com.openggf.level;

import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.creation.CreationArt;
import com.openggf.level.objects.creation.CreationLibrary;

/** Engine access to a level's immutable library and its derived presentation cache. */
public final class LevelCreations {
    private LevelCreations() { }

    static void releaseIfReplaced(Level current, Level next) {
        if (current != next && current instanceof AbstractLevel previous) {
            previous.releaseCreationArt();
            previous.releaseLooks();
        }
    }

    /** Reserve private rows before any pass computes palette texture coordinates. */
    static void prepareForDraw(Level level, GraphicsManager graphics) {
        if (level instanceof AbstractLevel base && !base.creations().isEmpty() && graphics.isGlInitialized()) {
            base.creationArt().prepare(graphics);
        }
    }

    public static com.openggf.level.objects.creation.LookSet looks(Level level) {
        return level instanceof AbstractLevel base ? base.looks : com.openggf.level.objects.creation.LookSet.EMPTY;
    }
    public static void installLooks(AbstractLevel level, com.openggf.level.objects.creation.LookSet looks) {
        if (level.looks != looks) level.releaseLooks();
        level.looks = java.util.Objects.requireNonNull(looks);
    }
    public static CreationLibrary library(Level level) {
        return level instanceof AbstractLevel base ? base.creations() : CreationLibrary.EMPTY;
    }
    /** The sprite with this id, or null. Play asks several times per sprite and frame. */
    public static com.openggf.level.objects.creation.CreationDefinition find(Level level, String id) {
        return level instanceof AbstractLevel base ? base.creation(id) : null;
    }
    public static void install(AbstractLevel level, CreationLibrary library) { level.setCreations(library); }
    /**
     * A project may have an independent sprite history and older level commands. {@code admit} may refuse placements
     * before they are made; {@code reconcile} runs after every edit.
     */
    public static void onPlacementEdit(MutableLevel level, java.util.function.Consumer<java.util.List<com.openggf.level.objects.ObjectSpawn>> admit,
                                       Runnable reconcile) {
        level.admitCreations = admit;
        level.reconcileCreations = reconcile;
    }
    public static CreationArt art(AbstractLevel level) { return level.creationArt(); }
}
