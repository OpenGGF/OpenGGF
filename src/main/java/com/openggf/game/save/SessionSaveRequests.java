package com.openggf.game.save;

import com.openggf.game.session.SessionManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * Shared helper for exact runtime save requests. Callers use original gameplay
 * write points and this helper handles the active-slot no-op behavior.
 */
public final class SessionSaveRequests {
    private static final Logger LOGGER = Logger.getLogger(SessionSaveRequests.class.getName());
    private static Path saveRoot;
    private static SaveManager saveManager;

    record LevelExit(int zone, int act) { }
    private static final ScopedValue<LevelExit> LEVEL_EXIT = ScopedValue.newInstance();

    private SessionSaveRequests() {
    }

    /**
     * Saves while the finished act is still loaded, so that the slot resumes at the level its exit
     * leads to. {@code zone} and {@code act} are registry indices from the owner of that exit.
     */
    public static void requestLevelExitSave(int zone, int act) {
        atLevelExit(zone, act, () -> requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE));
    }

    /** Runs a save request whose captured location is the exit's destination. */
    public static void atLevelExit(int zone, int act, Runnable request) {
        ScopedValue.where(LEVEL_EXIT, new LevelExit(zone, act)).run(request);
    }

    /** The destination of the exit being saved, or null while the slot resumes at the loaded act. */
    static LevelExit levelExit() {
        return LEVEL_EXIT.isBound() ? LEVEL_EXIT.get() : null;
    }

    public static void requestCurrentSessionSave(SaveReason reason) {
        var worldSession = SessionManager.getCurrentWorldSession();
        if (worldSession == null || worldSession.getSaveSessionContext() == null
                || com.openggf.game.coop.CoopRoster.from(worldSession) != null) {
            return;
        }
        try {
            var context = worldSession.getSaveSessionContext();
            var runtime = RuntimeSaveContext.forGameplayMode(
                    SessionManager.getCurrentGameplayMode(), context);
            var snapshots = worldSession.getGameModule().getSaveSnapshotProvider();
            SaveManager manager = currentSaveManager();
            switch (reason) {
                case NEW_SLOT_START, EXISTING_SLOT_LOAD, CLEAR_RESTART_COMMIT -> {
                    // A menu launch commits its slot before returning. Older
                    // gameplay writes must finish before this synchronous write
                    // so they cannot later overwrite the committed launch state.
                    manager.flushPendingWrites();
                    context.requestSave(reason, runtime, snapshots, manager);
                }
                case SPECIAL_STAGE_SAVE, PROGRESSION_SAVE, LIVES_CONTINUES_SAVE ->
                        context.requestSaveAsync(reason, runtime, snapshots, manager);
            }
        } catch (IOException e) {
            LOGGER.warning("Failed to write save: " + e.getMessage());
        }
    }

    /** Waits for in-game saves still queued on the save-writer thread; for shutdown. */
    public static synchronized void flushPendingSaves() {
        // Competition and CD can queue writes before any campaign creates our cached manager.
        SaveManager.drainWriter();
    }

    private static synchronized SaveManager currentSaveManager() {
        Path root = SavePaths.root().toAbsolutePath().normalize();
        if (!root.equals(saveRoot)) {
            // Keep async writes attached to their owner, including when a test
            // or embedded host changes the process save-root policy.
            flushPendingSaves();
            saveRoot = root;
            saveManager = new SaveManager(root);
        }
        return saveManager;
    }
}
