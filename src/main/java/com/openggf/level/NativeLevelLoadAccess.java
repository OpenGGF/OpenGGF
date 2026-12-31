package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.internal.NativeFreshLevelLoadProfile;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;

/** Internal continuation access; deliberately outside the creator LevelManager API. */
public final class NativeLevelLoadAccess {
    private NativeLevelLoadAccess() { }

    public static void requestNamedLevelAdvance(LevelManager level, int zone, int act) {
        level.getTransitions().requestNamedLevelAdvance(zone, act);
    }

    /** The level {@link LevelManager#advanceToNextLevel()} would load from here, or the credits. */
    public static com.openggf.game.ZoneProgressionPlan.ProgressionResult nextLevel(LevelManager level) {
        return level.nextLevel();
    }

    public static boolean isRequestedLevelAdvance(LevelManager level) {
        return level.getTransitions().isRequestedLevelAdvance();
    }

    /** Return from a blocking palette routine after its final counted interrupt. */
    public static void finishBlockingLevelReveal(LevelManager manager) {
        var lifecycle = com.openggf.game.GameServices.plcFrameLifecycleOrNull();
        if (lifecycle == null) manager.setLevelInactiveForTransition(false);
        else lifecycle.afterConsumedIteration(() -> manager.setLevelInactiveForTransition(false));
    }
    private static NativeLevelLoadController state(LevelManager level) {
        if (level.nativeLoads == null) level.nativeLoads = new NativeLevelLoadController();
        return level.nativeLoads;
    }
    /** Establishes the explicit run-local ordinal origin before any represented load starts. */
    public static void beginRepresentedTimingRun(LevelManager level, NativeLevelLoadPhaseAdmission admission) {
        requireComplete(level);
        java.util.Objects.requireNonNull(admission, "admission");
        state(level).ordinal = 0;
        state(level).admission = admission;
    }
    /** The default synchronous lifecycle keeps its existing rewindable title boundary. */
    public static boolean hasPhaseAdmission(LevelManager level) {
        return state(level).admission != NativeLevelLoadPhaseAdmission.IMMEDIATE;
    }
    public static void setAdmission(LevelManager level, NativeLevelLoadPhaseAdmission admission) {
        state(level).admission = java.util.Objects.requireNonNull(admission);
    }
    public static NativeLevelLoadPhaseAdmission.PreparedPhase pendingPhase(LevelManager level) {
        return state(level).preparedPhase();
    }
    public static boolean isPreTitleDisplayPending(LevelManager level) {
        var phase = pendingPhase(level);
        return phase != null && phase.phase() == NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR
                && profile(level) instanceof com.openggf.game.internal.NativeFreshLevelLoadProfile owner
                && owner.resumesPendingLoadBeforeGameplay();
    }
    public static boolean isPending(LevelManager level) { return state(level).pending != null || state(level).initialization != null; }
    public static boolean isRestartTitlePending(LevelManager level) {
        var load = state(level).pending;
        return load != null && load.context.getLoadCause() == com.openggf.game.LevelLoadCause.FULL_DEATH_RELOAD
                && load.context.isShowTitleCard() && level.hasPendingFreshLevelTransitionBoundary();
    }
    public static boolean isAdvanceTitlePending(LevelManager level, int zone, int act) {
        var load = state(level).pending;
        return load != null && load.context.getLoadCause() == com.openggf.game.LevelLoadCause.FULL_LEVEL_ASSEMBLY
                // The zone load executor installs the selected destination
                // before display clear. Context indices follow ROM decoding.
                && level.getCurrentZone() == zone && level.getCurrentAct() == act
                && load.context.isShowTitleCard() && level.hasPendingFreshLevelTransitionBoundary();
    }
    public static void resume(LevelManager level) { state(level).resume(level); }
    /** Starts independently selected production work; the timing port cannot call this method. */
    public static void beginScreenInitialization(LevelManager level,
            com.openggf.game.internal.NativeLevelLoadPlan plan, Runnable zeroRoutineVInt,
            Runnable completion, Runnable cleanup) {
        state(level).beginInitialization(level, plan, zeroRoutineVInt, completion, cleanup);
    }
    public static boolean resumeScreenInitialization(LevelManager level) {
        if (state(level).initialization == null) return false;
        resume(level);
        return true;
    }
    public static boolean resumeBeforeGameplay(LevelManager level) {
        if (state(level).pending == null
                || !(profile(level) instanceof com.openggf.game.internal.NativeFreshLevelLoadProfile owner)
                || !owner.resumesPendingLoadBeforeGameplay()) return false;
        resume(level);
        return true;
    }

    /** Returns from display clear before the destination's first title VBlank. */
    public static boolean resumeFreshTitleDisplayClear(LevelManager level) {
        var phase = pendingPhase(level);
        if (titlelessTerrainWait(level) != null || !level.hasPendingFreshLevelTransitionBoundary()
                || phase == null || phase.phase() != NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR) {
            return false;
        }
        // Level leaves loc_6000 (sonic3k.asm:7566-7573) before loc_62B6
        // (sonic3k.asm:7760-7767) creates the title owner.
        // loc_62CC (sonic3k.asm:7769-7775) then arms its first wait.
        resume(level);
        return true;
    }

    /** Advance the production clock for a represented routine-zero interrupt. */
    public static void serviceZeroRoutineInitializationVInt(LevelManager level) {
        var objects = level.getObjectManager();
        if (objects != null) objects.advanceVblaCounter();
        else com.openggf.game.session.EngineTiming.vIntRunCounter().serviceRepresentedVBlank();
    }

    /** Clear the level and sprite clocks without advancing or clearing the live V-int clock. */
    public static void clearGameplayEpoch(LevelManager level) {
        LevelFrameRuntimeAccess.resetLevelFrameCounter(level, 0);
        level.spriteManager.setFrameCounter(0);
    }

    /** Clear the retained CPU/published sprite tables before the title display. */
    public static void clearLevelDisplaySprites(LevelManager level) {
        level.resetNativePrefixSpriteTable();
    }
    private static com.openggf.game.LevelInitProfile profile(LevelManager level) {
        var module = level.activeGameModule();
        return module == null ? null : module.getLevelInitProfile();
    }
    private static com.openggf.game.internal.NativeTitlelessLevelLoad titlelessOwner(LevelManager level) {
        var profile = profile(level);
        return profile instanceof com.openggf.game.internal.NativeTitlelessLevelLoad owner
                && owner.titlelessLoadSelected() ? owner : null;
    }
    /** LevelLoop checks Restart_level_flag after the objects (sonic3k.asm:7925-7929).
     * The next V-int belongs to the fade at loc_5FF6 (sonic3k.asm:7555-7557).
     * Pal_FadeToBlack (sonic3k.asm:5074-5085) owns that wait. */
    public static void dispatchLoopTailRestart(LevelManager level, Runnable startFade) {
        if (!level.getTransitions().isRespawnRequested()
                || !(profile(level) instanceof NativeFreshLevelLoadProfile owner)
                || !owner.startsInactiveLevelRequestsAtLoopTail() || !hasPhaseAdmission(level)) return;
        if (!level.consumeRespawnRequest()) return;
        var lifecycle = com.openggf.game.GameServices.plcFrameLifecycleOrNull();
        if (lifecycle == null) startFade.run();
        else lifecycle.afterConsumedIteration(startFade);
    }

    /** Production loop tail, after its native PLC preparation; no timing input selects this work. */
    public static void dispatchLoopTailModeSwitch(LevelManager level, Runnable consumeRequest) {
        if (!level.getTransitions().hasZoneActRequest()) return;
        var profile = profile(level);
        boolean titlelessSwitch = profile instanceof com.openggf.game.internal.NativeTitlelessLevelLoad owner
                && owner.switchesAtLoopTail(level.getRequestedZone(), level.getRequestedAct());
        boolean representedRestart = hasPhaseAdmission(level) && level.isLevelInactiveForTransition()
                && profile instanceof NativeFreshLevelLoadProfile owner
                && owner.startsInactiveLevelRequestsAtLoopTail();
        if (!titlelessSwitch && !representedRestart) return;
        var lifecycle = com.openggf.game.GameServices.plcFrameLifecycleOrNull();
        if (lifecycle == null) consumeRequest.run();
        else lifecycle.afterConsumedIteration(consumeRequest);
    }
    /** Bind only while the real load callback executes, never across outgoing fade rows. */
    public static com.openggf.game.internal.NativeLevelLoadCallerScope beginModeSwitchLoad(
            LevelManager level, int zone, int act) {
        var profile = profile(level);
        return profile instanceof com.openggf.game.internal.NativeTitlelessLevelLoad owner
                && owner.switchesAtLoopTail(zone, act) ? owner.beginModeSwitchLoad()
                : com.openggf.game.internal.NativeLevelLoadCallerScope.NONE;
    }
    public static void dispatchLoopTailCredits(LevelManager level, Runnable consumeRequest) {
        if (!level.getTransitions().hasCreditsRequest()) return;
        var profile = profile(level);
        if (!(profile instanceof com.openggf.game.internal.NativeTitlelessLevelLoad owner)
                || !owner.creditsSwitchesAtLoopTail()) return;
        var lifecycle = com.openggf.game.GameServices.plcFrameLifecycleOrNull();
        if (lifecycle == null) consumeRequest.run(); else lifecycle.afterConsumedIteration(consumeRequest);
    }

    /** GM_Credits clears the existing screen/object owners without running another object pass. */
    public static void clearScreenObjects(LevelManager level) {
        if (level.objectManager != null)
            com.openggf.level.objects.ObjectManagerInternalAccess.clearNativeScreen(level.objectManager);
        FreshLevelTransitionBoundaryController.clearPlayableSlots(level);
        var player = level.spriteManager.getMainPlayable();
        if (player != null) { player.setNativeSlotPresent(false); player.setHidden(true); }
        level.resetNativePrefixSpriteTable();
    }

    public static boolean isTitlelessPending(LevelManager level) {
        return titlelessTerrainWait(level) != null || (isPending(level) && titlelessOwner(level) != null);
    }
    public static boolean titlelessOwnsEntryReveal(LevelManager level) {
        if (titlelessTerrainWait(level) != null) return true;
        var owner = titlelessOwner(level);
        return owner != null && owner.ownsEntryReveal();
    }

    private static Runnable titlelessTerrainWait(LevelManager level) {
        var pending = state(level).pending;
        return pending == null ? null : pending.attempt.titlelessTerrainWaitServiced();
    }

    /** Actual no-title entry loop; timing input never services or invokes this owner. */
    public static boolean resumeTitleless(LevelManager level,
            com.openggf.game.session.GameplayModeContext context,
            com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame frame) {
        if (!isPending(level)) return false;
        Runnable terrainWaitServiced = titlelessTerrainWait(level);
        if (terrainWaitServiced != null) {
            if (frame.ownerPhase() != null) return true;
            var phase = pendingPhase(level);
            if (phase == null) {
                // loc_7870 uses the same VInt_C and queue tail as the title
                // loop, without its Process_Sprites or Render_Sprites calls.
                com.openggf.LevelFrameStep.executeNativeLevelTerrainWait(
                        com.openggf.LevelFrameContext.from(context), frame,
                        () -> frame.serviceAlternateNativeVBlankClock(level::advanceTitleCardVblankOnly));
                terrainWaitServiced.run();
            }
            resume(level);
            if (phase != null && phase.phase() == NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR
                    && !phase.equals(pendingPhase(level))) {
                // loc_61DA loads the immediate palette (sonic3k.asm:7697-7699).
                // loc_64DC owns the LevelLoop reveal (7906-7921).
                context.getFadeManager().clearOverlayForImmediatePaletteLoad();
            }
            return true;
        }
        var owner = titlelessOwner(level);
        if (owner == null) return false;
        boolean phaseAtEntry = pendingPhase(level) != null;
        boolean servicedWait = !phaseAtEntry && owner.readyForEntryVBlank() && frame.ownerPhase() == null;
        if (servicedWait) {
            com.openggf.LevelFrameStep.executeHardwareTimedObjectScan(
                    com.openggf.LevelFrameContext.from(context), frame,
                    com.openggf.game.resources.PlcLifecyclePhase.ENDING, () -> {
                        var objects = level.getObjectManager();
                        if (objects != null) objects.advanceVblaCounter();
                    });
            publishInitialCpuSprites(level);
            owner.entryVBlankServiced();
        }
        resume(level);
        // A counted entry/fade interrupt already spent this row. Returning
        // from PaletteFadeIn only reaches End_MainLoop's next WaitForVBlank;
        // it cannot execute Sonic again on the fade's final interrupt.
        return phaseAtEntry || servicedWait || isPending(level) || frame.ownerPhase() != null;
    }
    /** The straight-line release prelude consumes the last title wait's clock. */
    public static void runTitleReleaseObjectsAfterVBlank(LevelManager level) {
        level.updateObjectPositionsWithoutTouches(true, false);
    }

    public record TitleScan(boolean parked, boolean completedBeforeScan, boolean clockOwned) { }
    /** Both live and recording loops share the phase fence around their real title scan. */
    public static TitleScan beginTitleScan(LevelManager level) {
        boolean wasPending = isPending(level);
        var phaseAtEntry = pendingPhase(level);
        boolean consumesCompletionRow = wasPending && consumesTitleCompletionRow(level);
        resume(level);
        if (consumesCompletionRow && !isPending(level)) return new TitleScan(true, false, false);
        // Returning from the display-clear interrupt only arms Wait_VSync;
        // it cannot spend the next title-loop interrupt on this same row.
        if (pendingPhase(level) != null || (phaseAtEntry != null && isPending(level)))
            return new TitleScan(true, false, false);
        // loc_62B6 installs the title owner before loc_62CC, but its routine-0
        // initialization/submission runs on the first actual title-object scan.
        if (isPending(level) && !state(level).titlePrefixReady) titlePrefixPrepared(level);
        boolean completed = wasPending && !isPending(level);
        return new TitleScan(false, completed, !completed && isPending(level));
    }
    public static boolean finishTitleScan(LevelManager level) {
        boolean consumesCompletionRow = isPending(level) && consumesTitleCompletionRow(level);
        resume(level);
        return (consumesCompletionRow && !isPending(level)) || pendingPhase(level) != null;
    }

    private static boolean consumesTitleCompletionRow(LevelManager level) {
        return profile(level) instanceof com.openggf.game.internal.NativeFreshLevelLoadProfile owner
                && owner.nativeCompletionConsumesTitleRow();
    }
    /** A caller-owned title binds only after this load prepared its art lease. */
    public static void afterTitlePrefix(LevelManager level, Runnable action) {
        java.util.Objects.requireNonNull(action);
        var load = state(level);
        if (load.pending == null || load.titlePrefixReady) { action.run(); return; }
        Runnable previous = load.pending.onTitlePrefix;
        load.pending.onTitlePrefix = () -> { previous.run(); action.run(); };
    }
    public static void titlePrefixPrepared(LevelManager level) {
        var load = state(level);
        load.titlePrefixReady = true;
        if (load.pending == null) return;
        Runnable action = load.pending.onTitlePrefix;
        load.pending.onTitlePrefix = () -> { };
        action.run();
    }
    public static void afterPlayerAssembly(LevelManager level, Runnable action) {
        java.util.Objects.requireNonNull(action);
        if (state(level).pending == null) { action.run(); return; }
        var prepared = state(level).pending.attempt.preparedPhase();
        if (prepared != null && (prepared.phase() == NativeLevelLoadPhaseAdmission.Phase.INITIAL_PLACEMENT
                || prepared.phase() == NativeLevelLoadPhaseAdmission.Phase.INITIAL_OBJECTS
                || prepared.phase() == NativeLevelLoadPhaseAdmission.Phase.INITIAL_PRESENTATION)) {
            // A bypassed title can already have assembled players before its
            // load caller regains control at a pending placement/object/presentation gate.
            action.run();
            return;
        }
        Runnable previous = state(level).pending.playerAssemblyReady;
        state(level).pending.playerAssemblyReady = () -> { previous.run(); action.run(); };
    }
    /** Runs caller publication only after successful completion and terminal cleanup. */
    public static void afterCompletion(LevelManager level, Runnable action) {
        java.util.Objects.requireNonNull(action);
        if (state(level).pending == null) { action.run(); return; }
        Runnable previous = state(level).pending.succeeded;
        state(level).pending.succeeded = () -> { previous.run(); action.run(); };
    }

    /** Retains the caller's finally cleanup until this exact attempt succeeds or aborts. */
    public static void afterAttempt(LevelManager level, Runnable action) {
        java.util.Objects.requireNonNull(action);
        if (state(level).pending == null) { action.run(); return; }
        Runnable previous = state(level).pending.cleanup;
        state(level).pending.cleanup = () -> {
            try { previous.run(); } finally { action.run(); }
        };
    }
    public static Runnable selectTitleRequest(LevelManager level, LevelLoadContext context) {
        return level.selectNativeTitleRequest(context);
    }
    public static boolean retainsTitlePresentation(LevelManager level, LevelLoadContext context) {
        return level.retainsNativeTitlePresentation(context);
    }
    public static boolean skipsInitialTitle(LevelManager level, LevelLoadContext context) {
        return level.skipsNativeInitialTitle(context);
    }
    public static void playerAssemblyReady(LevelManager level) {
        if (state(level).pending == null) return;
        Runnable action = state(level).pending.playerAssemblyReady;
        state(level).pending.playerAssemblyReady = () -> { };
        action.run();
    }
    public static void requireComplete(LevelManager level) {
        if (isPending(level)) throw new IllegalStateException("Active native Level initialization is not rewindable");
    }
    public static void installPrefix(LevelManager manager, Level level) {
        state(manager).installPrefix(manager, level);
    }
    public static void terrainMaterialized(LevelManager manager) { manager.rebuildLevelDerivedState(); }
    public static void applyDecodedVerticalWrap(LevelManager manager) {
        manager.applyLevelVerticalWrap(manager.getCurrentLevel(), GameServices.camera());
    }
    /** Clear inherited body geometry before Get_PlayerStart writes the main player's centre. */
    public static void preparePlayerStart(LevelManager manager) {
        manager.resetPlayerState();
        // Get_LevelSizeStart precedes SpawnLevelMainSprites, which installs
        // Player_2 even when its Java sprite was retained (sonic3k.asm:
        // 7790-7799,7880-7882,8386-8401).
        for (var sidekick : manager.spriteManager.getRegisteredSidekicks()) {
            sidekick.setNativeSlotPresent(false);
        }
    }
    public static void initializeObjectArt(LevelManager manager) { manager.initObjectArt(); }
    public static void initializePlayableArt(LevelManager manager) { manager.initPlayableArt(); }
    /** Actual CPU sprite construction of an initialization operation, without VInt publication. */
    public static void prepareInitialCpuSprites(LevelManager manager) {
        manager.spritePresentationRenderer().prepareSpritePresentation(manager.spriteManager);
    }
    /** The explicit native first screen-transfer wait publishes the retained CPU table. */
    public static void publishInitialCpuSprites(LevelManager manager) {
        manager.spritePresentationRenderer().spriteTables.publish();
    }
    public static void prepareInitialObjects(LevelManager manager) {
        state(manager).prepareInitialObjects(manager);
    }
    public static InitialPresentation completeInitialObjects(LevelManager manager, LevelLoadContext context) {
        manager.publishInitialProcessSpritesLifecycle(context.requestedInitialProcessSpritesLifecycle());
        var tail = manager.consumeNativeInitialObjectPass();
        // The real pass consumed the only authority; successful outer publication must not rearm it.
        com.openggf.game.LevelLoadRuntimeAccess.initialObjectsDispatched(context);
        return new InitialPresentation(manager, tail);
    }

    /** Actual CPU sprite-table preparation followed by the retained native animation work. */
    public static final class InitialPresentation {
        private final LevelManager manager;
        private final InitialProcessSpritesExecutor.PresentationTail tail;
        private InitialPresentation(LevelManager manager, InitialProcessSpritesExecutor.PresentationTail tail) {
            this.manager = manager;
            this.tail = tail;
        }
        public void prepare() {
            // CPU Render_Sprites only. VInt_0 must not publish the SAT or run ordinary queue service.
            tail.prepare(() -> LevelSpritePresentation.prepare(manager, manager.spriteManager));
        }
        public void complete() { tail.finish(); }
    }
}
