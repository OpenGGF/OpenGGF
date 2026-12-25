package com.openggf;

import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.EndingProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.internal.FreshLevelTitleBoundaryPublication;
import com.openggf.game.internal.LevelEntryPresentation;
import com.openggf.game.internal.LevelPaletteFadeOwner;
import com.openggf.game.internal.NativeSpecialStageStartup;
import com.openggf.game.internal.NativeTitleOnlyVBlankWait;
import com.openggf.game.internal.WorldTitleCardUpdate;
import com.openggf.game.nativemenu.NativeTitleModeProvider;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.graphics.FadeManager;
import com.openggf.level.LevelManager;
import com.openggf.timer.TimerManager;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Bridges GameLoop-owned modes and fades to the session PLC lifecycle. */
final class GameLoopPlcLifecycle {
    record TitleLoadScan(boolean parked, boolean preparedByFrameStep,
                         boolean clockOwned, boolean titleOnlyWaitServiced, LevelFrameContext frameContext) { }

    /** Services the title scan around native load work; title release remains with its lifecycle owner. */
    static TitleLoadScan scanTitleLoad(TitleCardProvider titleCard, PlcLifecycleFrame frame,
                                      GameplayModeContext gameplayMode, LevelManager levelManager) {
        var load = com.openggf.level.NativeLevelLoadAccess.beginTitleScan(levelManager);
        if (load.parked()) return new TitleLoadScan(true, false, false, false, null);
        // NATIVE widescreen: bake dormant pose slices while the title card holds gameplay (D18).
        com.openggf.level.objects.DormantObjectPresentationAccess.prepareDuringTitleCard(levelManager, titleCard,
                gameplayMode == null ? null : gameplayMode.getRewindRegistry());
        boolean nativeLoadCompletedBeforeScan = load.completedBeforeScan();
        boolean nativeTitleClockOwned = load.clockOwned()
                && titleCard != null && titleCard.shouldAdvanceVblankClockDuringLockedPhase();
        if (!nativeLoadCompletedBeforeScan) frame.claim(PlcLifecyclePhase.LEVEL_TITLE_CARD);
        LevelFrameContext frameContext = LevelFrameContext.from(gameplayMode);
        // The title-card loop owns a real VBlank even when it does not run the
        // ordinary player/object body, and several of its branches never reach
        // a LevelFrameStep edge. Dispatch the game-owned hook here so every
        // branch services it exactly once; the token's guard makes the later
        // LevelFrameStep dispatches on the physics branch no-ops. This adds no
        // hardware service boundary -- VINT_SERVICE stays owned by
        // LevelFrameStep alone.
        if (!nativeLoadCompletedBeforeScan) LevelFrameStep.dispatchGameVBlank(frameContext, frame);
        boolean titleOnlyWaitServiced = !nativeLoadCompletedBeforeScan
                && titleCard instanceof NativeTitleOnlyVBlankWait wait
                && wait.ownsTitleOnlyVBlankWait()
                && (frame.isOwnedBy(PlcLifecyclePhase.LEVEL_TITLE_CARD)
                    || (wait.countsTitleWaitDuringFade() && frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)
                        && !frame.hasServicedHeldFadeVBlank()));
        if (titleOnlyWaitServiced) {
            frame.serviceAlternateNativeVBlankClock(levelManager::advanceTitleCardVblankOnly);
        }
        // This caller claimed the title token before querying its provider;
        // the external scan only prepares a token it claimed itself.
        // The world-bound operation is resolved inside the object scan, after its
        // VBlank service, so callbacks can replace the world before dispatch.
        // A failed scan or a phase owned by a fade cannot prepare a title tail.
        // Ordinary providers still update without a hardware service boundary;
        // only successful hardware scans suppress the caller's later preparation.
        boolean preparedByFrameStep = !nativeLoadCompletedBeforeScan
                && GameLoopPlcLifecycle.updateTitleCardProvider(
                        frameContext, frame, titleCard, gameplayMode,
                        () -> { if (nativeTitleClockOwned) levelManager.advanceTitleCardVblankOnly(); });
        if (com.openggf.level.NativeLevelLoadAccess.finishTitleScan(levelManager)) {
            return new TitleLoadScan(true, preparedByFrameStep, nativeTitleClockOwned, titleOnlyWaitServiced, frameContext);
        }

        return new TitleLoadScan(false, preparedByFrameStep, nativeTitleClockOwned, titleOnlyWaitServiced, frameContext);
    }

    private GameLoopPlcLifecycle() {
    }

    /** Updates world timers when the native frame owns an ordinary timer tick. */
    static void updateLevelTimers(TimerManager timers, LevelManager level, GameMode mode,
            PlaybackDebugManager playback, GameLoopSpecialStageLifecycle specialStage, PerformanceProfiler profiler) {
        // A menu opened from the master title can run before world timers exist.
        if (timers == null || playback.isCurrentGameplayTickSuppressed()) return;
        if (mode == GameMode.SPECIAL_STAGE
                && specialStage.provider() instanceof NativeSpecialStageStartup startup
                && startup.startupPhase() == NativeSpecialStageStartup.Phase.MASKED_SETUP) return;
        profiler.beginSection("timers");
        LevelFrameStep.updateTimers(timers, level);
        profiler.endSection("timers");
    }

    /** Palette-fade rows publish VBlank work before the fade and iteration body. */
    static <T> T runLogicalIteration(PlcFrameLifecycleCoordinator lifecycle,
                                    GameplayModeContext context, Runnable updateFade,
                                    Function<PlcLifecycleFrame, T> body) {
        return runLogicalIteration(lifecycle, context, false, updateFade, body);
    }

    /** Captures the outgoing held loop before a fade callback can replace it. */
    static <T> T runLogicalIteration(PlcFrameLifecycleCoordinator lifecycle,
                                    GameplayModeContext context, boolean sourceGameplayHeld,
                                    Runnable updateFade, Function<PlcLifecycleFrame, T> body) {
        return runLogicalIteration(lifecycle, context, sourceGameplayHeld, updateFade, body, frame -> { });
    }

    static <T> T runLogicalIteration(PlcFrameLifecycleCoordinator lifecycle,
                                    GameplayModeContext context, boolean sourceGameplayHeld,
                                    Runnable updateFade, Function<PlcLifecycleFrame, T> body,
                                    java.util.function.Consumer<PlcLifecycleFrame> beforeFade) {
        return lifecycle.runLogicalIteration(
                frame -> {
                    if (frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)) {
                        var source = LevelFrameContext.from(context);
                        var objects = source.levelManager() != null
                                ? source.levelManager().getObjectManager() : null;
                        if (sourceGameplayHeld && objects != null) {
                            // Pal_FadeToBlack (sonic3k.asm:5074-5085) spends its
                            // final synchronization wait before its caller resumes.
                            // Its callback can replace the held loop before body.
                            LevelFrameStep.serviceHeldVBlank(source, frame, objects::advanceVblaCounter);
                        } else {
                            LevelFrameStep.dispatchGameVBlank(source, frame);
                        }
                        beforeFade.accept(frame);
                    }
                }, updateFade, body);
    }

    /** Live/headless token wiring and native-lag selection share one owner. */
    static void runProductionIteration(GameplayModeContext context, LevelManager level, GameMode sourceMode,
            boolean sourceGameplayHeld, Runnable updateFade,
            java.util.function.Consumer<PlcLifecycleFrame> bindFrame, Runnable body,
            java.util.function.Consumer<PlcLifecycleFrame> beforeFade,
            Runnable completeMenu, Runnable completeLagInput) {
        var driver = context.traceRunFrameDriver().orElse(null);
        if (driver != null && driver.currentRowIsObservedLag()
                && !com.openggf.level.NativeLevelLoadAccess.isPending(level)) {
            // The setup at loc_2E16C (sonic3k.asm:63224-63226) masks
            // interrupts during j_LevelSetup. A poll can pass without
            // VInt_Done, so no queue, clock or object work runs.
            if (driver.currentGapInterruptIsMasked()) completeLagInput.run();
            else runObservedLagIteration(context, completeLagInput);
            return;
        }
        // Account for the menu's wait before a final fade callback can replace
        // its world. The unbound clock is already serviced by the outer loop.
        if (sourceMode == GameMode.TITLE_SCREEN || sourceMode == GameMode.LEVEL_SELECT || sourceMode == GameMode.OPTIONS) {
            var objects = context.getObjectManager();
            if (objects != null) {
                var menus = context.getWorldSession().getGameModule().getGameService(NativeTitleModeProvider.class);
                if (menus != null && menus.countsRetainedMenuWaits()) objects.advanceVblaCounter();
            }
        }
        runLogicalIteration(context.plcFrameLifecycle(), context, sourceGameplayHeld, updateFade, frame -> {
            // A death fade normally leaves the outgoing LevelLoop running.
            // Its last wait returns into Level instead (Pal_FadeToBlack,
            // sonic3k.asm:5074-5085,7555-7568). A parked restart has no
            // outgoing object pass to publish that last V-int. The load's
            // own routine-zero interrupts remain separate.
            if (!sourceGameplayHeld && frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)
                    && level != null && com.openggf.level.NativeLevelLoadAccess.isRestartTitlePending(level)
                    && level.getObjectManager() != null) {
                frame.serviceAlternateNativeVBlankClock(level.getObjectManager()::advanceVblaCounter);
            }
            bindFrame.accept(frame);
            try { body.run(); return null; }
            finally { bindFrame.accept(null); }
        }, beforeFade);
        completeMenu.run();
    }

    static boolean isPreTitleDisplayPending(LevelManager level) {
        return level != null && com.openggf.level.NativeLevelLoadAccess.isPreTitleDisplayPending(level);
    }

    /** The resumed display wait finished in Level mode and consumed the pending title request. */
    static boolean releasedPreTitleDisplay(LevelManager level, boolean displayWasPending, GameMode mode) {
        return displayWasPending && !isPreTitleDisplayPending(level)
                && mode == GameMode.LEVEL && level.consumeTitleCardRequest();
    }

    static boolean resumeNativeInitialization(LevelManager level, boolean beforeTitleMode,
            Supplier<GameplayModeContext> context, PlcLifecycleFrame frame) {
        return level != null && (com.openggf.level.NativeLevelLoadAccess.resumeScreenInitialization(level)
                || (beforeTitleMode && com.openggf.level.NativeLevelLoadAccess.resumeFreshTitleDisplayClear(level))
                || com.openggf.level.NativeLevelLoadAccess.resumeBeforeGameplay(level)
                || com.openggf.level.NativeLevelLoadAccess.resumeTitleless(level, context.get(), frame));
    }

    /** The completed native continuation or existing title owner chooses its reveal. */
    static void revealLoadedLevel(LevelManager level, Supplier<GameModule> module,
            Supplier<GameplayModeContext> context, FadeManager fade, Supplier<TitleCardProvider> title,
            int zone, int act, boolean nativeRevealCompleted) {
        if (nativeRevealCompleted) return;
        boolean white = usesWhiteLevelEntry(module.get(), zone, act);
        if (level.hasPendingFreshLevelTransitionBoundary()
                && title.get() instanceof FreshLevelTitleBoundaryPublication boundary
                && boundary.installsImmediateFreshLevelPalette()) {
            // The outgoing fade owns this row. Keep its field until the
            // incoming title installs the palette on its first scan.
            if (white) fade.holdWhite();
            else fade.holdBlack();
        } else if (white) {
            startFromWhite(context.get(), fade, null);
        } else {
            startFromBlack(context.get(), fade, null);
        }
    }

    /** Existing Contract-1 lag handler for a recorded physical row outside comparison segments. */
    static void runObservedLagIteration(GameplayModeContext context, Runnable finishInput) {
        context.plcFrameLifecycle().runSuppressedLagIteration(frame -> {
            var source = LevelFrameContext.from(context);
            LevelFrameStep.serviceVBlankOnly(source, frame, PlcLifecyclePhase.LAG);
            var objects = source.levelManager().getObjectManager();
            if (objects == null) com.openggf.game.session.EngineTiming.vIntRunCounter().serviceRepresentedVBlank();
            else objects.advanceVblaCounter();
            finishInput.run();
            return null;
        });
    }

    static void runPhase(PlcLifecycleFrame frame, PlcLifecyclePhase phase, Runnable body) {
        frame.claim(phase);
        body.run();
        prepare(frame, phase);
    }

    static PlcLifecyclePhase endingPhase(EndingProvider provider) {
        if (provider == null) {
            return PlcLifecyclePhase.ENDING;
        }
        return provider.plcLifecyclePhaseOverride().orElseGet(() ->
                switch (provider.getCurrentPhase()) {
                    case CREDITS_TEXT -> PlcLifecyclePhase.CREDITS_TEXT;
                    case CREDITS_DEMO -> PlcLifecyclePhase.CREDITS_DEMO;
                    case POST_CREDITS, FINISHED -> PlcLifecyclePhase.POST_CREDITS;
                    case CUTSCENE -> PlcLifecyclePhase.ENDING;
                });
    }

    static void runNativeScreen(PlcLifecycleFrame frame, com.openggf.game.GameMode mode, Runnable body) {
        if (mode == com.openggf.game.GameMode.COMPETITION) {
            com.openggf.game.competition.NativeCompetitionIterationAccess.runAdmitted(frame, body);
        } else {
            runPhase(frame, com.openggf.game.nativemenu.NativeMenuController.phase(mode), body);
        }
    }

    static void prepare(PlcLifecycleFrame frame, PlcLifecyclePhase phase) {
        if (frame.isOwnedBy(phase)) {
            frame.prepareAfterLoop(phase);
        }
    }

    /**
     * Level submitted Nemesis before the first loc_62CC wait. Initialization
     * dispatches Obj_TitleCardInit once; finish its hardware scan/tail without
     * dispatching the next card routine (loc_62CC, sonic3k.asm:7769-7780).
     * Synchronous callbacks preserve virtual entry/provider seams and live
     * level rebinding; this bridge retains neither loop nor presentation state.
     */
    static void enterPendingTitleCard(Supplier<LevelManager> level, GameplayModeContext context,
                                      PlcLifecycleFrame frame, BiConsumer<Integer, Integer> enter,
                                      Supplier<TitleCardProvider> provider) {
        enter.accept(level.get().getTitleCardZone(), level.get().getTitleCardAct());
        TitleCardProvider titleCard = provider.get();
        if (level.get().hasPendingFreshLevelTransitionBoundary()
                && titleCard instanceof FreshLevelTitleBoundaryPublication boundary
                && boundary.installsImmediateFreshLevelPalette()) {
            // The new title owns the field and can show line 0.
            context.getFadeManager().clearOverlayForImmediatePaletteLoad();
        }
        if (titleCard != null && titleCard.shouldAdvanceVblankClockDuringLockedPhase()) {
            LevelFrameStep.executeHardwareTimedObjectScan(LevelFrameContext.from(context),
                    frame, PlcLifecyclePhase.LEVEL_TITLE_CARD, () -> { });
            level.get().advanceTitleCardVblankOnly();
        }
    }

    /** Returns whether the provider's hardware scan owns this iteration's preparation. */
    static boolean updateTitleCardProvider(LevelFrameContext frameContext, PlcLifecycleFrame frame,
                                           TitleCardProvider titleCard, GameplayModeContext context,
                                           Runnable afterVIntBeforeObjects) {
        boolean hardwareTimedProviderScan = titleCard != null
                && titleCard.shouldAdvanceVblankClockDuringLockedPhase();
        if (hardwareTimedProviderScan) {
            LevelFrameStep.executeHardwareTimedObjectScan(frameContext, frame,
                    PlcLifecyclePhase.LEVEL_TITLE_CARD,
                    () -> {
                        afterVIntBeforeObjects.run();
                        WorldTitleCardUpdate.dispatch(titleCard, context.getWorldSession());
                    });
            // The caller already attempted to claim this token. Prepare only its
            // surviving title phase, after the scan and all hardware boundaries.
            prepare(frame, PlcLifecyclePhase.LEVEL_TITLE_CARD);
        } else if (titleCard != null) {
            WorldTitleCardUpdate.dispatch(titleCard, context.getWorldSession());
        }
        return hardwareTimedProviderScan;
    }

    /** Samples the current module at the caller's pre-load or post-load boundary. */
    static boolean usesWhiteLevelEntry(GameModule module, int zone, int act) {
        var presentation = module.getGameService(LevelEntryPresentation.class);
        return presentation != null && presentation.usesWhiteTransition(zone, act);
    }

    /** Keeps the entry decision sampled before the caller's log and music fade. */
    static void startToLevelEntry(GameplayModeContext context, FadeManager fade,
                                  boolean white, Runnable completion) {
        if (white) {
            // GameLoop has already ticked the fade before Level dispatches
            // this request. Pal_FadeToWhite (sonic3k.asm:5264-5274) waits 22
            // times. loc_6000 (sonic3k.asm:7561-7568) then clears the display.
            startToWhiteAfterFrameFadeTick(context, fade, completion);
        } else {
            startToBlack(context, fade, completion);
        }
    }

    static void startToBlack(GameplayModeContext context, FadeManager fade, Runnable completion) {
        fade.startFadeToBlack(wrap(context, completion));
    }

    static void startFromBlack(GameplayModeContext context, FadeManager fade, Runnable completion) {
        fade.startFadeFromBlack(wrap(context, completion));
    }

    /**
     * Reveals the screen after a data-select launch. When the launched level fades
     * its own palette in, the host adds no whole-screen fade over it: S3K's save
     * screen has already faded to black, {@code Level} loads line 0 with
     * {@code LoadPalette_Immediate} (docs/skdisasm/sonic3k.asm:7698) and
     * {@code loc_64DC}'s {@code Pal_FromBlack} reveals lines 1-3 inside LevelLoop
     * (7874-7878, 5018-5028).
     *
     * @param launched the launched level, or {@code null} when the launch failed
     *        and the data select itself is returning
     */
    static void revealDataSelectLaunch(FadeManager fade, LevelManager launched, int terminalNoOpFrames) {
        if (launched != null && launched.getAnimatedPatternManager() instanceof LevelPaletteFadeOwner owner
                && owner.presentsLevelFadeFromBlack()) {
            fade.clearOverlayForImmediatePaletteLoad();
            return;
        }
        fade.startFadeFromBlack(null, terminalNoOpFrames);
    }

    /**
     * Reveals a reload that re-enters the game's own level routine (a death
     * restart, a bonus-stage return). S3K's {@code Level} has already faded to
     * black, loads line 0 with {@code LoadPalette_Immediate} (sonic3k.asm:7698)
     * before its title loop and fades lines 1-3 in at loc_64DC; no whole-screen
     * reveal runs over the card's slide-in.
     */
    static void revealLevelRoutineEntry(
            GameplayModeContext context, FadeManager fade, TitleCardProvider titleCard) {
        if (titleCard instanceof FreshLevelTitleBoundaryPublication boundary
                && boundary.installsImmediateFreshLevelPalette()) {
            fade.clearOverlayForImmediatePaletteLoad();
            return;
        }
        startFromBlack(context, fade, null);
    }

    static void startToWhite(GameplayModeContext context, FadeManager fade, Runnable completion) {
        fade.startFadeToWhite(wrap(context, completion));
        // Pal_FadeToWhite's first act is a V-int wait, before any colour update
        // (docs/s2disasm/s2.asm:3571-3582). The frame that decided to fade has
        // already spent its V-int on the loop iteration that raised the
        // decision -- for the special stage exit that is the RunObjects pass
        // which set SS_Check_Rings_flag (s2.asm:6714-6725) -- so the first fade
        // step belongs to the next V-int, not to this one.
        fade.deferFirstStepToNextVint();
    }

    /**
     * Starts the same {@code Pal_FadeToWhite} window for a caller whose
     * iteration has already run its {@link FadeManager#update()} tick.
     *
     * <p>The deferral in {@link #startToWhite} models the fact that the
     * deciding iteration's V-int belongs to the loop the fade is leaving, not
     * to {@code Pal_FadeToWhite}'s first {@code WaitForVint}
     * (docs/s2disasm/s2.asm:3571-3582). It does that by swallowing the fade
     * tick of the iteration the fade is started in -- which is only the
     * deciding iteration's tick when the caller runs <em>before</em> that tick.
     * A caller that runs after it has already forgone the deciding iteration's
     * colour step by construction, so deferring again would swallow the first
     * real one too and stretch a 22-V-int routine
     * ({@code move.w #$15,d4} + {@code dbf}, s2.asm:3573-3581) over 23 rows.
     */
    static void startToWhiteAfterFrameFadeTick(
            GameplayModeContext context, FadeManager fade, Runnable completion) {
        fade.startFadeToWhite(wrap(context, completion));
    }

    static void startCountedWhiteout(GameplayModeContext context, FadeManager fade, Runnable completion,
                                     int passesPerChannel, boolean afterFadeTick) {
        com.openggf.graphics.FadeManagerInternalAccess.startFadeToWhite(
                fade, wrap(context, completion), passesPerChannel);
        if (!afterFadeTick) fade.deferFirstStepToNextVint();
    }

    static void startFromWhite(GameplayModeContext context, FadeManager fade, Runnable completion) {
        fade.startFadeFromWhite(wrap(context, completion));
    }

    private static Runnable wrap(GameplayModeContext context, Runnable completion) {
        Runnable callback = completion != null ? completion : () -> { };
        if (context == null || !context.isGameplayRuntimeReady()) {
            return callback;
        }
        return context.plcFrameLifecycle().beginNativeBlockingFade().wrapCompletion(callback);
    }
}
