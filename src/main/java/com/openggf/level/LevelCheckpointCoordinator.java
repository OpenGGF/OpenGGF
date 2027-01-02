package com.openggf.level;

import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameModule;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.LevelLoadRuntimeAccess;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.RespawnState;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.objects.PersistentRespawnState;

/**
 * Owns checkpoint/respawn state and its post-load restore hooks.
 */
final class LevelCheckpointCoordinator {
    private final LevelManager levelManager;
    private RespawnState checkpointState;
    private PersistentRespawnState pendingPersistentRespawn;
    private PersistentRespawnState persistentRespawnForCameraSnap;

    LevelCheckpointCoordinator(LevelManager levelManager) {
        this.levelManager = levelManager;
    }

    void admitLoadPolicies(com.openggf.game.session.WorldSession world, com.openggf.game.LevelLoadCause cause,
                           LevelLoadContext context, LevelTransitionCoordinator transitions) {
        transitions.admitDeclaredEntryForLoad(cause, levelManager.getCurrentZone(), levelManager.getCurrentAct());
        if (com.openggf.game.LevelLoadMutatorAdmission.normalize(world, cause, context)) {
            transitions.clearLastStarPostHit();
            clearPendingPersistentRespawn();
        }
    }

    // The profile snapshots this state before prepareForLevelStart clears the live post.
    void beginAtCheckpoint(RespawnState checkpoint) {
        checkpointState = checkpoint;
    }

    void prepareForLevelStart() {
        if (checkpointState == null) {
            checkpointState = levelManager.gameModule.createRespawnState();
        }
        checkpointState.clear();
    }

    void clear() {
        if (checkpointState != null) {
            checkpointState.clear();
        }
    }

    void restartFromStartAfterDeath(GameplayModeContext run) {
        clear();
        // An act can swap in the next layout without ending the attempt. Restart
        // at the host's current entrance, just like a manual retry. An encounter
        // handoff, unlike a layout swap, updates that entrance along with the map.
        if (run != null && run.getLevelManager() == levelManager && run.getRunPolicy().fastDeathRestart()
                && run.getRunZone() >= 0 && run.getRunAct() >= 0
                && (run.getRunZone() != levelManager.getCurrentZone() || run.getRunAct() != levelManager.getCurrentAct())) {
            levelManager.writeCurrentZone(run.getRunZone());
            levelManager.writeCurrentAct(run.getRunAct());
            levelManager.writeApparentAct(run.getRunAct());
        }
        levelManager.restartCurrentLevelAfterDeath();
        levelManager.skipPendingInitialTitleCardPresentation();
    }

    /** Resolves an identified native checkpoint from the current act's authored objects. */
    void snapshotForLoad(LevelLoadContext context, Integer post) {
        if (post == null || (checkpointState != null && checkpointState.isActive()
                && checkpointState.getLastCheckpointIndex() == post)) {
            context.snapshotCheckpoint(checkpointState);
            return;
        }
        GameModule module = levelManager.activeGameModule();
        Level level = levelManager.getCurrentLevel();
        var posts = level.getObjects().stream()
                .filter(spawn -> spawn.objectId() == module.getCheckpointObjectId() && spawn.subtype() == post)
                .toList();
        if (posts.size() != 1) {
            throw new IllegalArgumentException("Expected one authored checkpoint with ID " + post);
        }
        var spawn = posts.getFirst();
        // Obj79_SaveData (s2.asm:44734-44739) saves the post centre.
        // LevelSizeLoad (s2.asm:14774-14814) derives the restart camera from it.
        LevelLoadRuntimeAccess.snapshotAuthoredCheckpoint(context, spawn.x(), spawn.y(), post);
    }

    RespawnState state() {
        return checkpointState;
    }

    void resetState() {
        checkpointState = null;
        pendingPersistentRespawn = null;
        persistentRespawnForCameraSnap = null;
    }

    void queuePersistentRespawn(PersistentRespawnState state) {
        pendingPersistentRespawn = state;
    }

    PersistentRespawnState consumePersistentRespawn() {
        PersistentRespawnState state = pendingPersistentRespawn;
        pendingPersistentRespawn = null;
        persistentRespawnForCameraSnap = state;
        return state;
    }

    /**
     * InitObjectSystem retains the kept table until the later camera snap.
     * Read it for InitRings without consuming the object-placement restore.
     * ROM sub_EB1A/loc_EB30 preserves Ring_status_table with Respawn_table_keep.
     */
    long[] ringStatusTableForLoad(long[] bigRingReturnRingStatusTable) {
        return persistentRespawnForCameraSnap != null
                ? persistentRespawnForCameraSnap.ringStatusBits()
                : bigRingReturnRingStatusTable;
    }

    PersistentRespawnState consumePersistentRespawnForCameraSnap() {
        PersistentRespawnState state = persistentRespawnForCameraSnap;
        persistentRespawnForCameraSnap = null;
        return state;
    }

    void clearPendingPersistentRespawn() {
        pendingPersistentRespawn = null;
        persistentRespawnForCameraSnap = null;
    }

    CheckpointState.RewindState captureRewindState() {
        return checkpointState instanceof CheckpointState cs ? cs.captureRewindState() : null;
    }

    void restoreRewindState(CheckpointState.RewindState checkpointRewindState) {
        if (checkpointRewindState == null) {
            return;
        }
        if (checkpointState == null && levelManager.gameModule != null) {
            checkpointState = levelManager.gameModule.createRespawnState();
        }
        if (checkpointState instanceof CheckpointState cs) {
            cs.restoreRewindState(checkpointRewindState);
        }
    }

    /**
     * ROM: S1 Lamp_LoadInfo, S2 Obj79_LoadData, S3K Saved_zone_and_act restore.
     */
    void restoreCheckpointState(LevelLoadContext ctx) {
        if (!ctx.hasCheckpoint() || checkpointState == null) {
            return;
        }
        checkpointState.restoreFromSaved(
                ctx.getCheckpointX(), ctx.getCheckpointY(),
                ctx.getCheckpointCameraX(), ctx.getCheckpointCameraY(),
                ctx.getCheckpointIndex());
        // Load_Starpost_Settings restores Last_star_post_hit before native posts initialize.
        // Keep the activation representation consistent with that ordinary saved index;
        // bonus/big-ring returns separately restore their captured high-water afterward.
        checkpointState.restoreStarPostActivationMark(ctx.getCheckpointIndex());
        if (checkpointState instanceof CheckpointState cs) {
            com.openggf.game.CheckpointBackgroundScrollAccess.restore(ctx, cs);
            cs.saveRingState(ctx.getCheckpointRings(), ctx.getCheckpointRingExtraLifeFlags());
            if (ctx.hasWaterState()) {
                cs.saveWaterState(ctx.getCheckpointWaterLevel(), ctx.getCheckpointWaterRoutine());
            }
            if (ctx.hasCheckpointS3kRuntimeState()) {
                cs.saveS3kRuntimeState(
                        ctx.getCheckpointCameraMaxY(),
                        ctx.getCheckpointDynamicResizeRoutine());
            }
            if (ctx.hasCheckpointSolidBits()) {
                cs.saveSolidBits(ctx.getCheckpointTopSolidBit(), ctx.getCheckpointLrbSolidBit());
            }
            if (ctx.hasCheckpointTimer()) {
                cs.saveActTimer(ctx.getCheckpointTimerFrames());
            }
        }
        levelManager.waterCoordinator.restoreWaterFromCheckpoint(ctx);
    }

    void restoreRuntimeState(LevelLoadContext ctx) {
        if (!ctx.hasCheckpoint() || !ctx.hasCheckpointS3kRuntimeState()) {
            return;
        }

        GameModule module = levelManager.activeGameModule();
        LevelEventProvider levelEvents = module.getLevelEventProvider();
        if (levelEvents instanceof AbstractLevelEventManager eventManager) {
            eventManager.restoreEventRoutineState(
                    ctx.getCheckpointDynamicResizeRoutine(),
                    eventManager.getEventRoutineBg());
        }
    }
}
