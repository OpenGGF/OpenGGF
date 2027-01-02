package com.openggf.game.session;

/** Authority for entry placement; never inferred from coordinates or compared gameplay state. */
public enum LevelEntryProvenance {
    /** Compatibility path: missing placement authority retains existing setup side effects. */
    UNCLASSIFIED_ENTRY,
    /** Production load owns placement, camera and native history initialization. */
    NATIVE_LEVEL_START,
    /** Start-table entry through the native Act 3 branch that omits the title owner. */
    NATIVE_TITLELESS_CONTINUATION,
    /** Production restore owns placement; reserved for explicit return provenance. */
    RETURN_LEVEL_START,
    /** Intentional positioning with no claim about fresh/return or spawn ordering. */
    POSITIONED_ENTRY,
    /** Fresh body immediately after SpawnPlayers, before any object or terrain dispatch. */
    POSITIONED_FRESH_SPAWN,
    /** Restored body immediately after SpawnPlayers, before any object or terrain dispatch. */
    POSITIONED_RETURN_SPAWN,
    /** First act of a new campaign. A fresh runtime can also be a load, retry or level selection. */
    NEW_GAME,
    /** The same act after a retry or a ring return. Its opening has already played. */
    OPENING_ACT_RELOAD;

    public boolean isPositioned() {
        return this == UNCLASSIFIED_ENTRY || this == POSITIONED_ENTRY || hasPostSpawnCameraOrigin();
    }

    public boolean hasPostSpawnCameraOrigin() {
        return this == POSITIONED_FRESH_SPAWN || this == POSITIONED_RETURN_SPAWN;
    }

    public boolean isReturn() {
        return this == RETURN_LEVEL_START || this == POSITIONED_RETURN_SPAWN;
    }
}
