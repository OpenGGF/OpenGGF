package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.GameServices;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameStateManager;
import com.openggf.game.InLevelTitleCardCoordinator;
import com.openggf.game.RespawnState;
import com.openggf.game.SpecialStageReturnSpawn;
import com.openggf.game.SpecialStageEntryRequest;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.internal.NativeSpecialStageResultsSetup;
import com.openggf.graphics.FadeManager;
import com.openggf.level.BigRingReturnState;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.function.Supplier;

final class SpecialStageTransitionSupport {
    private SpecialStageTransitionSupport() {}

    static void startWhiteout(GameLoopSpecialStageLifecycle.Host host, SpecialStageProvider provider,
                              FadeManager fade, Runnable completion, boolean afterFadeTick) {
        var context = host.resolvedGameplayContext();
        if (provider instanceof NativeSpecialStageResultsSetup setup) {
            GameLoopPlcLifecycle.startCountedWhiteout(context, fade, completion,
                    setup.whiteoutPassesPerChannel(), afterFadeTick);
        } else if (afterFadeTick) {
            GameLoopPlcLifecycle.startToWhiteAfterFrameFadeTick(context, fade, completion);
        } else {
            GameLoopPlcLifecycle.startToWhite(context, fade, completion);
        }
    }

    static void playSpecialStageTransitionSfx(AudioManager audioManager, SpecialStageProvider ssProvider) {
        int sfxId = ssProvider.getTransitionSfxId();
        if (sfxId >= 0) {
            audioManager.playSfx(sfxId);
        }
    }

    static void revealSpecialStage(Camera camera, AudioManager audioManager, SpecialStageProvider ssProvider) {
        camera.setX((short) 0);
        camera.setY((short) 0);
        // Special-stage entry clears gameplay power-ups. Clear both audio
        // speed mechanisms at the same boundary, immediately before the new
        // song is constructed, so it cannot inherit the outgoing level's
        // speed-shoes tempo. S3K's stage-local acceleration starts from here.
        audioManager.setSpeedShoes(false);
        audioManager.setSpeedMultiplier(1);
        int musicId = ssProvider.getStageMusicId();
        if (!audioManager.playMusic(ssProvider.getStageMusic()) && musicId >= 0) {
            audioManager.playMusic(musicId);
        }
    }

    static void playSpecialStageResultsMusic(AudioManager audioManager, SpecialStageProvider ssProvider) {
        int musicId = ssProvider.getResultsMusicId();
        if (!audioManager.playMusic(ssProvider.getResultsMusic()) && musicId >= 0) {
            audioManager.playMusic(musicId);
        }
    }

    static int resolveStageIndex(
            SpecialStageEntryRequest request,
            SpecialStageProvider provider,
            GameStateManager gameState) {
        return request.forcedStageIndex() != null
                ? request.forcedStageIndex()
                : provider.consumeStageIndexForEntry(gameState);
    }

    record StageSelection(int entryCursor, int playedStage) {}

    static StageSelection selectStage(SpecialStageEntryRequest request, SpecialStageProvider provider,
                                      GameStateManager gameState) {
        // Recorders sample the entry cursor before the provider searches.
        // A retry can select a different layout (sub_85B0 / loc_8606,
        // sonic3k.asm:10874-10895). Keep rewards and results on the played stage.
        int cursor = request.forcedStageIndex() != null
                ? request.forcedStageIndex() : gameState.getCurrentSpecialStageIndex();
        return new StageSelection(cursor, resolveStageIndex(request, provider, gameState));
    }

    /**
     * The special-stage identity a recorded run segment is cut on: the value
     * {@code Current_Special_Stage} held when the ROM entered
     * {@code GameModeID_SpecialStage}, held constant for the whole recorded
     * segment.
     *
     * <p>The ROM's byte is not constant across that segment. A won stage
     * increments it inside the stage itself, in the same block that raises
     * {@code SS_Check_Rings_flag} ({@code addi_.b #1,(Current_Special_Stage).w},
     * docs/s2disasm/s2.asm:72467-72477), and it is zeroed only on a later entry
     * once it reaches 7 (s2.asm:6538-6540). The run recorder samples it once, at
     * the first {@code GameModeID_SpecialStage} frame
     * ({@code S2RunCaptureRunner.StartSsSegment}), so a segment's recorded
     * {@code special_stage_index} is that pre-increment number for the whole
     * segment, results tail included.
     *
     * <p>The engine splits that one ROM mode into {@code SPECIAL_STAGE} plus
     * {@code SPECIAL_STAGE_RESULTS}, and entering results deinitialises the
     * stage manager ({@code SpecialStageProvider#resetForResults}), dropping its
     * scratch stage index back to 0. Reading the live provider during the
     * results tail therefore reports 0 for every stage -- which only happened to
     * match the recorded identity for stage 0. The results phase belongs to the
     * stage captured at the exit boundary, so use that exit value on direct entry. A level entry
     * retains its original cursor even if the provider played a different layout.
     */
    static Integer recordedStageIdentity(GameMode mode, Integer entryCursor, int resultsStage,
                                         Supplier<SpecialStageProvider> activeProvider) {
        if (mode == GameMode.SPECIAL_STAGE_RESULTS) {
            return entryCursor != null ? entryCursor : resultsStage;
        }
        if (mode != GameMode.SPECIAL_STAGE) return null;
        if (entryCursor != null) return entryCursor;
        var provider = activeProvider.get();
        return provider != null ? provider.getCurrentStage() : null;
    }

    static void publishRewardIfLoopOwned(
            SpecialStageProvider provider,
            GameStateManager gameState,
            int stageIndex,
            EmeraldRewardKind rewardKind) {
        if (!provider.ownsEmeraldReward()) {
            provider.publishEmeraldReward(gameState, stageIndex, rewardKind);
        }
    }

    /**
     * For loaded-level returns, the HPZ pedestal ({@code loc_90926}) identifies
     * its stage by the Super Emerald reward. Level-select visits have no loaded
     * level and use the fresh starting-level return.
     */
    static boolean enteredFromSanctuary(EmeraldRewardKind rewardKind) {
        return rewardKind == EmeraldRewardKind.SUPER_EMERALD;
    }

    /**
     * Loads the level a finished Special Stage returns to, and reports whether the
     * destination is the HPZ sanctuary hub rather than an ordinary level.
     *
     * <p>ROM {@code Load_Starpost_Settings} branches to {@code loc_2D2C2} whenever
     * {@code Special_bonus_entry_flag} is set, and the pedestal sets it to 1 — so a
     * sanctuary-launched stage restores {@code Saved2_*} and resumes in the zone the
     * Big Ring was collected in. A sanctuary visit with no saved origin falls
     * back to rebuilding the hub in place, which needs its re-entry
     * context recorded before the load spawns the controller. That context never
     * replays the success reveal: {@code Obj_SpecialStage_Results} routines $E-$12 already
     * ran it behind the results screen, and {@code LevelSetup} clears
     * {@code HPZ_special_stage_completed} and {@code _unkFAC0} on any later level load
     * (sonic3k.asm:102243-102244).
     */
    static boolean loadSpecialStageReturnLevel(
            LevelManager levelManager,
            EmeraldRewardKind rewardKind,
            int stageIndex) {
        // Publish the cause before the synchronous load completes. The receipt
        // observes production's new level identity; it supplies no trace state.
        TraceSessionLauncher.markNextRunInteriorReturnLoad();
        if (enteredFromSanctuary(rewardKind)) {
            if (loadSanctuaryOriginLevel(levelManager)) {
                return false;
            }
            levelManager.markSanctuaryReentry(stageIndex, false);
        }
        levelManager.consumeSpecialStageReturnLevelReloadRequest();
        // A game whose program flow named the next stage while the special stage ran (Sonic CD's
        // RunLevel .SpecialStage returns into the next act, IPX.asm:586-602) returns there, once.
        if (levelManager.consumeZoneActRequest()) {
            try {
                levelManager.loadZoneAndAct(levelManager.getRequestedZone(), levelManager.getRequestedAct());
            } catch (IOException e) {
                throw new RuntimeException("Failed to load the special stage's requested return", e);
            }
            return false;
        }
        levelManager.loadCurrentLevel(com.openggf.game.LevelLoadMode.FULL, true);
        return enteredFromSanctuary(rewardKind);
    }

    static void restoreResultsReturnPlayers(GameLoopSpecialStageLifecycle.Host host, int zoneIndex, int actIndex) {
        // Restore after native player assembly and before its initial object pass.
        // The locked title prefix can precede player creation.
        String mainCode = host.mainCharacterCode();
        var sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(host.sprites(), mainCode);
        if (sprite instanceof AbstractPlayableSprite playable) {
            RespawnState checkpointState = host.level().getCheckpointState();

            boolean restoredCheckpoint = false;
            if (host.level().hasBigRingReturn()
                    && (host.level().isSanctuaryOriginRestorePending(zoneIndex, actIndex)
                        || host.level().sanctuaryReentryStage().isEmpty())) {
                // S3K big ring path: restore all Saved2_* state
                host.restoreBigRingReturn(playable);
            } else if (checkpointState != null && checkpointState.isActive()) {
                // S2 checkpoint star path: restore to checkpoint (ROM: Saved_* variables)
                checkpointState.restoreToPlayer(playable, host.camera());
                restoredCheckpoint = true;
            } else {
                // No checkpoint - camera will follow player at level start position
                host.camera().updatePosition(true);
            }

            // Freeze all movement during title card
            playable.setXSpeed((short) 0);
            playable.setYSpeed((short) 0);
            playable.setGSpeed((short) 0);
            playable.setAir(false);
            // Clear death/hurt state to prevent dying during title card
            playable.setDead(false);
            playable.setHurt(false);
            playable.setDeathCountdown(0);
            playable.setInvulnerableFrames(0);
            playable.setRolling(false);
            // Restore visibility and controls (cleared by S3K big ring entry sequence)
            playable.setHidden(false);
            playable.setObjectControlled(false);
            // Unfreeze camera (frozen by S3K big ring entry sequence)
            host.camera().setFrozen(false);

            // S3K assembly already ran loc_6B42. Repeat the write here only
            // after restoring raw Saved Y. The Saved2 restore handles its own write.
            if (restoredCheckpoint || host.module().getGameId() != GameId.S3K) {
                SpecialStageReturnSpawn.applyMainCharacterSpawnOffset(playable, host.config());
            }
            SpecialStageReturnSpawn.respawnSidekicks(
                    playable, host.sprites().getSidekicks(), host.level());
        }
        InLevelTitleCardCoordinator.prepareResultsTransition(
                sprite, host::lockTitleControls, host::module, host.sprites(), host.level());
    }

    private static boolean loadSanctuaryOriginLevel(LevelManager levelManager) {
        if (!levelManager.requestSanctuaryExit()) {
            return false;
        }
        // The origin is loaded synchronously here, so the queued request must not also
        // fire the LEVEL tick's zone/act fade.
        levelManager.consumeZoneActRequest();
        int zone = levelManager.getRequestedZone();
        int act = levelManager.getRequestedAct();
        levelManager.consumeSpecialStageReturnLevelReloadRequest();
        try {
            levelManager.loadZoneAndAct(zone, act);
        } catch (IOException e) {
            throw new RuntimeException(
                    "Failed to load Big Ring origin zone " + zone + " act " + act, e);
        }
        return true;
    }

    static void restoreBigRingReturn(
            BigRingReturnState returnState,
            AbstractPlayableSprite playable,
            Camera camera,
            LevelManager levelManager,
            WaterSystem waterSystem,
            SonicConfigurationService configuration) {
        if (returnState == null) {
            return;
        }
        returnState.restoreToPlayer(
                playable, camera, levelManager.getLevelGamestate(), waterSystem,
                levelManager.getFeatureZoneId(), levelManager.getFeatureActId());
        // Both the results return and the sanctuary pad (loc_90C58,
        // sonic3k.asm:198141-198156) reload Level from raw Saved2 coordinates.
        // Reapply loc_6B42 after this late Saved2 write replaces the assembled Y.
        SpecialStageReturnSpawn.applyMainCharacterSpawnOffset(playable, configuration);
        returnState.restoreCheckpointState(levelManager.getCheckpointState());
        if (returnState.apparentZoneAndAct() >= 0) {
            levelManager.setApparentAct(returnState.apparentZoneAndAct() & 0xFF);
        }
        var eventProvider = GameServices.module().getLevelEventProvider();
        if (eventProvider instanceof AbstractLevelEventManager eventManager) {
            eventManager.restoreEventRoutineState(returnState.dynamicResizeRoutine(), 0);
        }
        // A super-emerald origin return retires the sanctuary context now that the
        // destination has consumed every saved field.
        if (levelManager.isSanctuaryOriginRestorePending(
                levelManager.getCurrentZone(), levelManager.getCurrentAct())) {
            levelManager.completeSanctuaryOriginRestore();
        } else {
            levelManager.clearBigRingReturn();
        }
    }
}
