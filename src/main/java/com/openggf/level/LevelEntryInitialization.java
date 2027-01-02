package com.openggf.level;

import com.openggf.game.LevelLoadMode;
import com.openggf.game.RespawnState;
import com.openggf.game.session.LevelEntryProvenance;

import java.io.IOException;
import java.util.Objects;

/** Internal entry assembly access; not part of the creator-facing LevelManager surface. */
public final class LevelEntryInitialization {
    private LevelEntryInitialization() { }

    public static void initializeCamera(LevelManager level, LevelEntryProvenance provenance) {
        initializeCamera(level, provenance, null);
    }

    /** The current restore's bound can differ from the saved death checkpoint. */
    public static void initializeCamera(LevelManager level, LevelEntryProvenance provenance,
                                        Integer restoredCameraMaxY) {
        Objects.requireNonNull(provenance, "provenance");
        if (provenance.isPositioned()) {
            level.initCameraForLevel(true, provenance, restoredCameraMaxY);
        }
    }

    /**
     * Declares the entry kind of the next level load before it begins, so the
     * load's own entry branches (e.g. S3K SpawnLevelMainSprites' return gate)
     * see the same kind the ROM saw. Non-return kinds declare a fresh entry.
     */
    public static void declareNextLoad(LevelManager level, LevelEntryProvenance provenance) {
        level.getTransitions().declareNextLoadEntry(Objects.requireNonNull(provenance, "provenance"));
    }

    /** Only the first load of a new campaign, including a no-save game. */
    public static boolean isNewGame(LevelManager level) {
        return level.getTransitions().isNewGameEntry();
    }

    /** A campaign's opening act keeps its entrance on a retry before the first checkpoint. */
    public static boolean usesCampaignEntrance(LevelManager level) {
        return level.getTransitions().usesCampaignEntrance();
    }

    /** Whether this load was explicitly admitted at the native level start. */
    public static boolean isDeclaredNativeStart(LevelManager level) {
        return level.getTransitions().isDeclaredNativeStart();
    }

    /** Whether entry provenance selects the native titleless continuation branch. */
    public static boolean isDeclaredTitlelessContinuation(LevelManager level) {
        return level.getTransitions().isDeclaredTitlelessContinuation();
    }

    /** Whether the loaded level was declared a saved-placement return. */
    public static boolean isDeclaredReturnEntry(LevelManager level) {
        return level.getTransitions().isDeclaredReturnEntry();
    }

    /** An attract program can enter a fresh world with a native, pre-filled checkpoint. */
    public static void loadDemoCheckpoint(LevelManager level, int zone, int act,
                                          RespawnState checkpoint) throws IOException {
        if (!checkpoint.isActive()) throw new IllegalArgumentException("Inactive demo checkpoint");
        declareNextLoad(level, LevelEntryProvenance.RETURN_LEVEL_START);
        level.zoneLoadExecutor.execute(zone, act, LevelLoadMode.FULL, false, false, checkpoint);
    }

    /** Runs the native checkpoint load using an authored post from the current act. */
    public static void loadAuthoredCheckpoint(LevelManager level, int post) {
        declareNextLoad(level, LevelEntryProvenance.RETURN_LEVEL_START);
        level.loadCurrentLevel(true, com.openggf.game.LevelLoadMode.FULL, true, true, true,
                com.openggf.game.LevelLoadCause.CHECKPOINT_RESTORE, post);
    }

    public static void repositionSidekicks(LevelManager level, int xOffset, int yOffset,
                                          LevelEntryProvenance provenance) {
        // Native entries already applied the side effects of spawning the party.
        if (Objects.requireNonNull(provenance, "provenance").isPositioned()) {
            level.placeSidekicks(xOffset, yOffset, provenance == LevelEntryProvenance.UNCLASSIFIED_ENTRY);
        }
    }
}
