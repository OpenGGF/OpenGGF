package com.openggf.level;

import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.internal.CampaignPauseControls.Continuation;
import com.openggf.game.OscillationManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.internal.StageRingTouchOrder;
import com.openggf.level.animation.StageRingAnimationFrameProvider;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.rings.RingManagerInternalAccess;

/**
 * Advances level-owned runtime state that must tick during logic frames, even
 * when no renderer is active.
 */
final class LevelFrameRuntimeUpdater {
    private final LevelManager levelManager;
    int frozenWaterSurfaceFrames;
    boolean waterSurfaceFrozen;

    LevelFrameRuntimeUpdater(LevelManager levelManager) {
        this.levelManager = levelManager;
    }

    void resetWaterSurfaceClock() {
        frozenWaterSurfaceFrames = 0;
        waterSurfaceFrozen = false;
    }

    void advanceWaterSurfaceClock() {
        var state = levelManager.boundaryGameState();
        var phase = state == null ? Continuation.NONE
                : NativeGameStateOps.campaignPauseContinuation(state);
        // Surf_Action (1B LZ Water Surface.asm:41-60) and loc_1F296
        // (sonic3k.asm:43249-43256) hold the continuous mapping until the next
        // ordinary body sees pause clear. The initial Start row selects it.
        waterSurfaceFrozen = phase == Continuation.ENTER
                || phase != Continuation.NONE && state.isGamePaused();
        if (waterSurfaceFrozen) frozenWaterSurfaceFrames++;
    }

    void applyTouchResponses(PlayableEntity player) {
        var nativeOrder = com.openggf.game.session.WorldSessionPolicyAccess.getService(
                levelManager.getWorldSession(), com.openggf.game.competition.NativeTouchResponseOrder.class);
        boolean nativePlayer = nativeOrder != null && nativeOrder.owns(player);
        var module = levelManager.activeGameModule();
        boolean ringsFirst = nativePlayer || (module != null
                && module.getGameService(StageRingTouchOrder.class) == StageRingTouchOrder.BEFORE_OBJECTS);
        if (ringsFirst) {
            collectRingsForTouchResponse(player);
        }
        if (nativePlayer) {
            nativeOrder.afterRings(player);
        }
        if (levelManager.objectManager != null) {
            // Player slots run before ExecuteObjects: read the frame-start snapshot.
            levelManager.objectManager.runTouchResponsesForPlayer(
                    player,
                    levelManager.frameCounter,
                    true);
        }
        if (!ringsFirst) collectRingsForTouchResponse(player);
    }

    private void collectRingsForTouchResponse(PlayableEntity player) {
        if (levelManager.ringManager != null && player instanceof com.openggf.sprites.playable.AbstractPlayableSprite playable && !playable.getDead()) {
            // S3K scans attracted rings with the retained dynamic objects.
            // Placed rings still have their independent player-side test.
            if (!ObjectManagerInternalAccess.usesRetainedTouchResponseList(levelManager.objectManager)) {
                levelManager.ringManager.collectAttractedRing(playable, levelManager.frameCounter);
            }
            levelManager.ringManager.attractStageRings(playable);
            if (!levelManager.ringManager.usesObjectTouchCollection()) {
                levelManager.ringManager.collectStageRings(playable, levelManager.frameCounter);
            }
            // Lost (spilled) ring collection now runs through the unified slot-ordered touch
            // loop in ObjectManager.runTouchResponsesForPlayer via the type-keyed
            // LostRingObjectInstance branch — see ObjectManager Touch_ChkValue lost-ring gate.
            // The legacy RingManager.checkLostRingCollection scan has been removed.
        }
    }

    void advanceGlobalOscillation() {
        if (OscillationManager.consumeSuppressedUpdate(levelManager.frameCounter)) {
            return;
        }
        int featureZone = levelManager.getFeatureZoneId();
        int featureAct = levelManager.getFeatureActId();
        if (levelManager.zoneFeatureProvider != null
                && !levelManager.zoneFeatureProvider.shouldAdvanceGlobalOscillation(
                        featureZone, featureAct)) {
            return;
        }
        OscillationManager.update(levelManager.frameCounter);
    }

    void updateLevelState(com.openggf.sprites.playable.AbstractPlayableSprite playable,
            com.openggf.game.session.WorldSession worldSession) {
        // A hosted runway is outside competition time, including the
        // destination approach up to and including its native trigger.
        if (LevelFrameRuntimeAccess.runwayHoldsClock(levelManager)) return;
        if (levelManager.levelGamestate != null) {
            var roster = com.openggf.game.competition.NativeCompetitionRoster.from(worldSession);
            if (roster == null) {
                var game = levelManager.boundaryGameState();
                // The ordinary body can run with pause set. HUD_Update .chktime
                // (_inc/HUD Update.asm:33-37), Hud_ChkTime (s2.asm:87894-87898),
                // and loc_DD64 (sonic3k.asm:17742-17745) hold the timer and Time Over.
                if (game != null && game.isGamePaused() || LevelDebugPlacement.freezesLevelTimer(levelManager, game)) return;
                var state = levelManager.levelGamestate;
                if (!levelManager.isHudSuppressed()) state.update();
                if (state.isTimeOver() && playable != null) {
                    if (LevelDebugPlacement.preventsTimeOver(playable)) {
                        state.setTimerFrames(state.getTimerFrames() - 60L * 60L);
                    } else if (!playable.getDead()) {
                        playable.applyHurtOrDeath(0, com.openggf.game.DamageCause.TIME_OVER, false);
                    }
                }
                if (levelManager.level instanceof AbstractLevel base
                        && (!base.creations().isEmpty() || !base.authoredSettings.rules().isEmpty()))
                    AuthoredRules.tick(levelManager,playable);
            } else {
                // One canonical world tick owns both native timer banks. Split
                // rendering never advances either timer or global animation.
                for (int slot = 0; slot < 2; slot++) {
                    var actor = roster.player(slot);
                    var state = roster.levelState(slot);
                    if (actor == null || state == null) continue;
                    if (!levelManager.isHudSuppressed()) state.update();
                    if (state.isTimeOver() && !actor.getDead()) {
                        actor.applyHurtOrDeath(0, com.openggf.game.DamageCause.TIME_OVER, false);
                    }
                }
            }
        }
    }

    void updateParallaxAndAnimatedContent() {
        updateParallax(false);
        int[] heldColors = AuthoredRules.holdColors(levelManager.level);
        if (levelManager.animatedPatternManager != null) {
            levelManager.animatedPatternManager.update();
        }
        levelManager.updateContributedAnimatedTiles();
        // Native powered-form palettes are world logic, after RunObjects and
        // before the zone palette owner. Rewind's derived-output refresh below
        // never enters this method and must not advance these captured timers.
        if (levelManager.spriteManager != null) {
            for (var sprite : levelManager.spriteManager.getAllSprites()) {
                if (sprite instanceof com.openggf.sprites.playable.AbstractPlayableSprite playable
                        && playable.getSuperStateController() instanceof
                        com.openggf.game.internal.NativeSuperStateBeforeAnimation nativeOwner) {
                    nativeOwner.updateNativeGlobalPaletteAfterObjects();
                }
            }
        }
        if (levelManager.animatedPaletteManager != null
                && levelManager.animatedPaletteManager != levelManager.animatedPatternManager) {
            levelManager.animatedPaletteManager.update();
        }
        AuthoredRules.releaseColors(levelManager.level, heldColors, levelManager.graphicsManager);
        if (levelManager.camera != null && levelManager.parallaxManager != null) {
            levelManager.camera.setShakeOffsets(
                    levelManager.parallaxManager.getShakeOffsetX(),
                    levelManager.parallaxManager.getShakeOffsetY());
        }
    }

    void updateSharedSpillAnimation() {
        if (levelManager.animatedPatternManager instanceof StageRingAnimationFrameProvider provider
                && !provider.advancesSharedSpillAnimation()) {
            RingManagerInternalAccess.updateLostRingHousekeeping(levelManager.ringManager);
        } else {
            levelManager.ringManager.updateLostRingPhysics(levelManager.frameCounter + 1);
        }
    }

    int computeBackgroundScrollY() {
        int bgScrollY = levelManager.camera != null ? (int) (levelManager.camera.getY() * 0.1f) : 0;
        if (levelManager.camera == null
                || levelManager.game == null
                || levelManager.currentZone < 0
                || levelManager.currentZone >= levelManager.levels.size()
                || levelManager.currentAct < 0
                || levelManager.currentAct >= levelManager.levels.get(levelManager.currentZone).size()) {
            return bgScrollY;
        }
        int levelIdx = levelManager.levels
                .get(levelManager.currentZone)
                .get(levelManager.currentAct)
                .levelIndex();
        int[] scroll = levelManager.gameModule.getBackgroundScrollOverride(
                levelIdx, levelManager.camera.getX(), levelManager.camera.getY());
        if (scroll == null) {
            scroll = levelManager.game.getBackgroundScroll(
                    levelIdx, levelManager.camera.getX(), levelManager.camera.getY());
        }
        return scroll[1];
    }

    void recomputeParallaxAfterRewindRestore() {
        refreshParallaxState(true);
    }

    void recomputeParallaxOnlyForCurrentFrame() {
        refreshParallaxState();
    }

    void refreshParallaxState() {
        refreshParallaxState(false);
    }

    private void refreshParallaxState(boolean rebuild) {
        if (levelManager.parallaxManager == null || levelManager.camera == null) {
            return;
        }
        updateParallax(rebuild);
        levelManager.camera.setShakeOffsets(
                levelManager.parallaxManager.getShakeOffsetX(),
                levelManager.parallaxManager.getShakeOffsetY());
    }

    private void updateParallax(boolean rebuild) {
        if (levelManager.parallaxManager == null) return;
        levelManager.parallaxManager.updateLevelOutput(levelManager.currentZone, levelManager.currentAct,
                levelManager.camera, levelManager.frameCounter, levelManager.level, rebuild,
                levelManager.runway.distance());
    }
}
