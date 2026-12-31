package com.openggf.game;

import com.openggf.camera.Camera;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.PersistentRespawnState;
import com.openggf.level.rings.RingManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.function.Supplier;

/**
 * Captures and restores the level-owned state that crosses a bonus-stage
 * boundary. Loading, provider lifecycle, presentation, audio, and game-mode
 * changes remain owned by the game loop.
 */
public final class BonusStageTransitionCoordinator {
    private PersistentRespawnState pendingRespawnState;

    public record EntryCapture(BonusStageState savedState,
                               int pendingStarPostActivationMark) {
    }

    public EntryCapture captureEntry(LevelManager levelManager,
                                     Camera camera,
                                     WaterSystem waterSystem,
                                     AbstractPlayableSprite playable,
                                     LevelEventProvider eventProvider,
                                     int savedShieldStatus) {
        int playerX = playable != null ? playable.getCentreX() : 0;
        int playerY = playable != null ? playable.getCentreY() : 0;
        byte topSolidBit = playable != null ? playable.getTopSolidBit() : 0;
        byte lrbSolidBit = playable != null ? playable.getLrbSolidBit() : 0;

        RespawnState checkpoint = levelManager.getCheckpointState();
        boolean checkpointActive = checkpoint != null && checkpoint.isActive();
        // Save_Level_Data stores the camera at the post. It may scroll or
        // resize again before the player enters the bonus portal. Restore the
        // same snapshot as the saved player in Load_Starpost_Settings
        // (sonic3k.asm:61753-61768,61800-61825).
        CheckpointState savedCamera = checkpointActive && checkpoint instanceof CheckpointState state
                && state.hasS3kRuntimeState() ? state : null;
        if (checkpointActive) {
            // ROM bonus return uses the star post's saved x_pos/y_pos rather
            // than the player's live centre when the collision fired.
            playerX = checkpoint.getSavedX();
            playerY = checkpoint.getSavedY();
        }

        int resizeFg = 0;
        int resizeBg = 0;
        if (eventProvider instanceof AbstractLevelEventManager eventManager) {
            resizeFg = eventManager.getEventRoutineFg();
            resizeBg = eventManager.getEventRoutineBg();
        }

        LevelState levelState = levelManager.getLevelGamestate();
        int ringCount = levelState != null ? levelState.getRings() : 0;
        long timerFrames = levelState != null ? levelState.getTimerFrames() : 0;
        int zoneAndAct = (levelManager.getCurrentZone() << 8) | levelManager.getCurrentAct();
        int apparentZoneAndAct =
                (levelManager.getCurrentZone() << 8) | levelManager.getApparentAct();

        BonusStageState savedState = new BonusStageState(
                zoneAndAct,
                apparentZoneAndAct,
                ringCount,
                // loc_2D4CA (sonic3k.asm:61959-61964) saves the live award bits with the rings.
                levelState != null ? levelState.getRingExtraLifeFlags() : 0,
                // loc_2D4CA (sonic3k.asm:61959-61965) clears the live post only.
                // All three exits restore Saved_last_star_post_hit before Level
                // (sonic3k.asm:96724-96730,99042-99048,127808-127815).
                checkpointActive ? checkpoint.getLastCheckpointIndex() : 0,
                savedShieldStatus,
                resizeFg,
                resizeBg,
                playerX,
                playerY,
                savedCamera != null ? savedCamera.getSavedCameraX() : camera.getX(),
                savedCamera != null ? savedCamera.getSavedCameraY() : camera.getY(),
                topSolidBit,
                lrbSolidBit,
                savedCamera != null ? savedCamera.getSavedCameraMaxY() : camera.getMaxY(),
                timerFrames,
                captureWaterLevel(levelManager, waterSystem));
        int activationMark = checkpointActive
                ? checkpoint.getStarPostActivationMark()
                : -1;
        ObjectManager objectManager = levelManager.getObjectManager();
        pendingRespawnState = objectManager != null
                ? objectManager.capturePersistentRespawn()
                : null;
        RingManager ringManager = levelManager.getRingManager();
        if (pendingRespawnState != null && ringManager != null) {
            // Obj_StarPost loc_2D4CA keeps the ring table too; sub_EB1A skips its wipe.
            pendingRespawnState = pendingRespawnState.withRingStatusBits(ringManager.captureRingStatusTable());
        }
        return new EntryCapture(savedState, activationMark);
    }

    public int captureInteriorExitRingCount(LevelManager levelManager,
                                            BonusStageState savedState) {
        LevelState levelState = levelManager.getLevelGamestate();
        if (levelState != null) {
            // ROM copies the interior's live Ring_count to Saved_ring_count at
            // exit; provider reward-ring bookkeeping must not be added again.
            return levelState.getRings();
        }
        return savedState != null ? savedState.savedRingCount() : 0;
    }

    /** Arms the return load, sampling its manager again after each preparation write. */
    public void prepareReturnLoad(Supplier<LevelManager> levelManager, BonusStageState savedState) {
        levelManager.get().setBonusStageReturnCheckpointIndex(savedState.savedLastStarPostHit());
        levelManager.get().setSuppressNextMusicChange(true);
        prepareReturnLoad(levelManager.get(), savedState);
    }

    /**
     * Transfers the captured respawn table to the level-load lifecycle before
     * the return level is loaded. The checkpoint coordinator consumes it during
     * the new object manager's reset, before initial placement materialization.
     */
    public void prepareReturnLoad(LevelManager levelManager, BonusStageState savedState) {
        // loc_6034 (sonic3k.asm:7580-7582) restores the apparent act before
        // CheckLevelForWater and ScreenInit, not just after the level reload.
        levelManager.setApparentAct(savedState.savedApparentZoneAndAct() & 0xFF);
        // Get_LevelSizeStart restores the saved player before ScreenInit selects
        // the return arena. Restoring only after load makes setup see the fresh
        // start position (notably LRZ3_ScreenInit's $480 branch).
        RespawnState checkpoint = levelManager.getCheckpointState();
        if (checkpoint != null) {
            checkpoint.clear();
            if (savedState.savedLastStarPostHit() >= 0) {
                checkpoint.restoreFromSaved(savedState.playerX(), savedState.playerY(),
                        savedState.cameraX(), savedState.cameraY(), savedState.savedLastStarPostHit());
                if (checkpoint instanceof CheckpointState state) {
                    // loc_4BC6A (sonic3k.asm:99035-99048) replaces both saved fields
                    // on exit. Carry them in the same checkpoint as the return position.
                    LevelState interior = levelManager.getLevelGamestate();
                    state.saveRingState(interior != null ? interior.getRings() : savedState.savedRingCount(),
                            interior != null ? interior.getRingExtraLifeFlags() : savedState.savedExtraLifeFlags());
                    state.saveSolidBits(savedState.topSolidBit(), savedState.lrbSolidBit());
                    state.saveS3kRuntimeState(savedState.cameraMaxY(), savedState.dynamicResizeRoutineFg());
                }
            }
        }
        levelManager.restorePersistentRespawnOnNextObjectReset(pendingRespawnState);
        pendingRespawnState = null;
    }

    public void restoreReturnState(LevelManager levelManager,
                                   Camera camera,
                                   WaterSystem waterSystem,
                                   AbstractPlayableSprite playable,
                                   LevelEventProvider eventProvider,
                                   BonusStageState savedState,
                                   int pendingStarPostActivationMark,
                                   int interiorExitRingCount,
                                   ShieldType shieldToRestore,
                                   BonusStageProvider.BonusStageRewards rewards,
                                   Runnable lifeAward) {
        // Load_Starpost_Settings repeats the saved apparent identity at player
        // assembly: loc_2D2C2 (sonic3k.asm:61833-61837). prepareReturnLoad has
        // already restored it for the earlier water and ScreenInit selection.
        levelManager.setApparentAct(savedState.savedApparentZoneAndAct() & 0xFF);
        int extraLifeFlags = savedState.savedExtraLifeFlags();
        if (savedState.savedLastStarPostHit() >= 0) {
            RespawnState checkpoint = levelManager.getCheckpointState();
            if (checkpoint instanceof CheckpointState state) {
                // Load_Starpost_Settings (sonic3k.asm:61800-61815) keeps the
                // saved ring bank on a bonus return, unlike a death reload.
                extraLifeFlags = state.getSavedRingExtraLifeFlags();
            }
            if (checkpoint != null) {
                checkpoint.restoreFromSaved(
                        savedState.playerX(), savedState.playerY(),
                        savedState.cameraX(), savedState.cameraY(),
                        savedState.savedLastStarPostHit());
                checkpoint.restoreStarPostActivationMark(pendingStarPostActivationMark);
            }
        }

        if (eventProvider instanceof AbstractLevelEventManager eventManager) {
            eventManager.restoreEventRoutineState(
                    savedState.dynamicResizeRoutineFg(),
                    savedState.dynamicResizeRoutineBg());
        }

        if (playable != null) {
            playable.setTopSolidBit(savedState.topSolidBit());
            playable.setLrbSolidBit(savedState.lrbSolidBit());
            playable.setXSpeed((short) 0);
            playable.setYSpeed((short) 0);
            playable.setGSpeed((short) 0);
            if (shieldToRestore != null) {
                playable.giveShield(shieldToRestore);
            }
            playable.setHighPriority(false);
            playable.setPriorityBucket(2);
        }

        // Position and camera bounds were restored by the load profile before
        // ScreenInit. Do not overwrite any arena bounds selected by that setup.
        restoreWaterLevel(levelManager, waterSystem, savedState.meanWaterLevel());

        LevelState levelState = levelManager.getLevelGamestate();
        if (levelState != null) {
            levelState.setRings(com.openggf.game.mutators.LevelMutatorPolicyAccess.mainLevelRingRestore(levelManager, interiorExitRingCount));
            levelState.setRingExtraLifeFlags(
                    com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(levelManager) ? extraLifeFlags : 0);
            levelState.setTimerFrames(savedState.savedTimerFrames());
            levelState.resumeTimer();
        }

        if (rewards != null && lifeAward != null) {
            for (int i = 0; i < rewards.lives(); i++) {
                lifeAward.run();
            }
        }
    }

    private static int captureWaterLevel(LevelManager levelManager,
                                         WaterSystem waterSystem) {
        if (waterSystem == null) {
            return 0;
        }
        int zone = levelManager.getFeatureZoneId();
        int act = levelManager.getFeatureActId();
        return waterSystem.hasWater(zone, act)
                ? waterSystem.getWaterLevelY(zone, act)
                : 0;
    }

    private static void restoreWaterLevel(LevelManager levelManager,
                                          WaterSystem waterSystem,
                                          int meanWaterLevel) {
        if (meanWaterLevel <= 0 || waterSystem == null) {
            return;
        }
        int zone = levelManager.getFeatureZoneId();
        int act = levelManager.getFeatureActId();
        if (!waterSystem.hasWater(zone, act)) {
            return;
        }
        waterSystem.setWaterLevelDirect(zone, act, meanWaterLevel);
        // loc_2D2C2 (sonic3k.asm:61833-61856) restores Mean_water_level only.
        // The target and speed remain those selected by loc_7932
        // (sonic3k.asm:9833-9846); DynamicWaterHeight owns subsequent changes.
    }
}
