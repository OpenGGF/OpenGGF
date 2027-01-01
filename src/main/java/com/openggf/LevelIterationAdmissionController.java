package com.openggf;

import com.openggf.audio.AudioNativePauseAccess;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.rewind.LiveRewindManager;
import com.openggf.game.GameMode;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.recording.UserRecordingRuntimeControls;
import com.openggf.game.recording.UserRecordingStopReason;
import com.openggf.game.recording.menu.UserRecordingMenu;
import com.openggf.game.rewind.RewindBoundary;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.SeamlessLevelTransitionRequest;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Owns level/title admission and deferred seamless-boundary completion. */
final class LevelIterationAdmissionController {
    private final Consumer<GameplayModeContext> initialAssemblyCompleted;
    private final AudioNativePauseAccess.Port campaignPauseAudio;
    private boolean seamlessBoundaryCompletionPending;
    private boolean freshLoadThisIteration;
    private boolean campaignPauseWait;
    // LevelManager owns whether a fresh boundary is pending. While it is,
    // admission progresses from title completion to one unpaused ordinary
    // boundary, then assembly. The load-iteration hold is independent: even a
    // completed title cannot admit LEVEL again in the iteration that loaded it.
    private FreshAdmissionPhase freshAdmissionPhase = FreshAdmissionPhase.AWAITING_TITLE;

    private enum FreshAdmissionPhase {
        AWAITING_TITLE,
        AWAITING_ORDINARY_BOUNDARY,
        AWAITING_ASSEMBLY
    }

    LevelIterationAdmissionController() {
        this(context -> { });
    }

    LevelIterationAdmissionController(Consumer<GameplayModeContext> initialAssemblyCompleted) {
        this(initialAssemblyCompleted, null);
    }

    LevelIterationAdmissionController(Consumer<GameplayModeContext> initialAssemblyCompleted,
                                      AudioNativePauseAccess.Port campaignPauseAudio) {
        this.initialAssemblyCompleted = Objects.requireNonNull(initialAssemblyCompleted);
        this.campaignPauseAudio = campaignPauseAudio;
    }

    void beginIteration() {
        freshLoadThisIteration = false;
        campaignPauseWait = false;
        // A first-iteration mark left by a load outside this iteration (a harness or headless boot) is not ours.
        var loadRunsFirst = loadRunsFirstIteration();
        if (loadRunsFirst != null) loadRunsFirst.forgetIterationRunByLoad();
    }

    /** The outgoing fade calls its destination on the hold row. Keep native
     * admission through that callback, resumable loads and post-title assembly. */
    boolean ownsTransition(LevelManager level, com.openggf.graphics.FadeManager fade) {
        if (seamlessBoundaryCompletionPending || freshAdmissionPhase != FreshAdmissionPhase.AWAITING_TITLE
                || com.openggf.level.NativeLevelLoadAccess.isPending(level)) return true;
        return fade.hasPendingCompletion() && switch (fade.getState()) {
            case FADING_TO_BLACK, HOLD_BLACK, FADING_TO_WHITE, HOLD_WHITE -> true;
            default -> false;
        };
    }

    void loadedFreshBoundary(boolean pending) {
        freshLoadThisIteration = pending;
        freshAdmissionPhase = FreshAdmissionPhase.AWAITING_TITLE;
    }

    private static com.openggf.game.internal.LevelLoadRunsFirstIteration loadRunsFirstIteration() {
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        return world == null ? null
                : com.openggf.game.internal.LevelLoadRunsFirstIteration.forHost(world.getGameModule());
    }

    private int lastAppliedPlaybackFrame = -1;

    LevelFrameResult admit(
            GameMode mode,
            BooleanSupplier updateTitleCard,
            Supplier<LevelFrameResult> titleReleaseResult,
            LevelManager levelManager,
            GameplayModeContext gameplayMode,
            boolean startEdge,
            UserRecordingRuntimeControls recordingControls,
            Runnable startPendingTitleCard,
            Runnable activateRepresentedHardwareTiming,
            Runnable deactivateHardwareTimingGap) {
        return admit(mode, updateTitleCard, titleReleaseResult, levelManager,
                gameplayMode, startEdge, recordingControls, request -> false,
                startPendingTitleCard, activateRepresentedHardwareTiming,
                deactivateHardwareTimingGap);
    }

    LevelFrameResult admit(
            GameMode mode,
            BooleanSupplier updateTitleCard,
            Supplier<LevelFrameResult> titleReleaseResult,
            LevelManager levelManager,
            GameplayModeContext gameplayMode,
            boolean startEdge,
            UserRecordingRuntimeControls recordingControls,
            Predicate<SeamlessLevelTransitionRequest> routeSeamlessBeforeApply,
            Runnable startPendingTitleCard,
            Runnable activateRepresentedHardwareTiming,
            Runnable deactivateHardwareTimingGap) {
        return admit(mode, updateTitleCard, titleReleaseResult, levelManager, gameplayMode, startEdge,
                recordingControls, routeSeamlessBeforeApply, startPendingTitleCard,
                activateRepresentedHardwareTiming, deactivateHardwareTimingGap, null);
    }

    LevelFrameResult admit(
            GameMode mode,
            BooleanSupplier updateTitleCard,
            Supplier<LevelFrameResult> titleReleaseResult,
            LevelManager levelManager,
            GameplayModeContext gameplayMode,
            boolean startEdge,
            UserRecordingRuntimeControls recordingControls,
            Predicate<SeamlessLevelTransitionRequest> routeSeamlessBeforeApply,
            Runnable startPendingTitleCard,
            Runnable activateRepresentedHardwareTiming,
            Runnable deactivateHardwareTimingGap,
            LogicalInputSnapshot campaignInput) {
        if (mode == GameMode.TITLE_CARD) {
            // Level's locked title loop already belongs to the destination
            // load (S2 Level_TtlCard / Level_StartGame). It cannot leave a
            // source-main-loop pass for the next LEVEL row. Consume the gap
            // latch here because setup-only title iterations return before
            // GameLoop reaches its ordinary gap-body admission check.
            TraceSessionLauncher.runGapRowContinuesSourceLevelMainLoop(mode, true);
            deactivateHardwareTimingGap.run();
            if (!updateTitleCard.getAsBoolean()) {
                return LevelFrameResult.SETUP_ONLY;
            }
            if (levelManager.hasPendingFreshLevelTransitionBoundary()) {
                freshAdmissionPhase = FreshAdmissionPhase.AWAITING_ORDINARY_BOUNDARY;
            }
            LevelFrameResult releaseResult = titleReleaseResult.get();
            if (TraceSessionLauncher.claimTitleCardControlReleaseBarrierIfActive()) {
                return LevelFrameResult.SETUP_ONLY;
            }
            if (releaseResult == LevelFrameResult.GAMEPLAY_FRAME) {
                activateRepresentedHardwareTiming.run();
            }
            return releaseResult;
        }
        if (mode != GameMode.LEVEL) {
            activateRepresentedHardwareTiming.run();
            return LevelFrameResult.GAMEPLAY_FRAME;
        }
        var loadRunsFirst = loadRunsFirstIteration();
        if (loadRunsFirst != null && loadRunsFirst.consumeIterationRunByLoad()) {
            // The load in this iteration's fade callback already ran the level's first iteration
            // (LoadedLevelFrameCounter): this row is that iteration's, as the destination row is the fade's below.
            return LevelFrameResult.SETUP_ONLY;
        }
        boolean pauseAlreadyChecked = false;
        if (levelManager.hasPendingFreshLevelTransitionBoundary()) {
            if (freshLoadThisIteration) {
                // The fade callback installed the destination but this row
                // remains owned by PaletteFade. Title init belongs to the next.
                return LevelFrameResult.SETUP_ONLY;
            }
            if (freshAdmissionPhase == FreshAdmissionPhase.AWAITING_TITLE) {
                // Let the level dispatcher consume its pending title request;
                // never consume initial Process_Sprites against held players.
                return LevelFrameResult.GAMEPLAY_FRAME;
            }
            // Native Pause_Game belongs to LevelLoop, after the fresh
            // palette/title loops have completed (loc_64DC -> LevelLoop).
            if (holdsPause(LevelFrameContext.from(gameplayMode), startEdge, campaignInput, recordingControls)) {
                return LevelFrameResult.PAUSED;
            }
            pauseAlreadyChecked = true;
            if (freshAdmissionPhase == FreshAdmissionPhase.AWAITING_ORDINARY_BOUNDARY) {
                // Observation precedes publication, including if publication throws.
                freshAdmissionPhase = FreshAdmissionPhase.AWAITING_ASSEMBLY;
                levelManager.publishFreshLevelTransitionInitialBoundary();
                return LevelFrameResult.SETUP_ONLY;
            }
            levelManager.completeFreshLevelTransitionBoundary();
            // Fresh title loads retain player assembly past the release row;
            // capture frame zero after that assembly and before its first tick.
            initialAssemblyCompleted.accept(gameplayMode);
            // Retire this progression only after assembly and its observer return.
            freshAdmissionPhase = FreshAdmissionPhase.AWAITING_TITLE;
            // The host assembled the players. Leave the first playable tick to
            // the controller so its input and afterTick cover the whole level.
            if (com.openggf.game.mode.ControlledFrameRuntime.controller(gameplayMode) != null)
                return LevelFrameResult.SETUP_ONLY;
        } else if (levelManager.hasPendingInitialProcessSpritesPass() && levelManager.isTitleCardRequested()) {
            // A cold load can have both requests ready. Obj_TitleCardInit uses all
            // four KosM slots (sonic3k.asm:62148-62204). loc_62CC drains them
            // before LevelSetup and loc_6468's first Process_Sprites can queue
            // stage art (sonic3k.asm:7762-7796,7880-7885). Dispatch the title
            // now and let PostTitleCardDestination run that pass at release.
            return LevelFrameResult.GAMEPLAY_FRAME;
        }
        SeamlessLevelTransitionRequest request =
                levelManager.consumeSeamlessTransitionRequest();
        if (request != null) {
            deactivateHardwareTimingGap.run();
            recordingControls.stopActiveRecording(UserRecordingStopReason.LEVEL_ENDED);
            if (routeSeamlessBeforeApply.test(request)) {
                return LevelFrameResult.SETUP_ONLY;
            }
            TraceSessionLauncher.markNextRunLevelLoadCause(
                    com.openggf.trace.replay.runs.RunLevelLoadCause.LEVEL_ADVANCE);
            levelManager.applySeamlessTransition(request);
            startPendingTitleCard.run();
            seamlessBoundaryCompletionPending = true;
        } else {
            activateRepresentedHardwareTiming.run();
        }
        var frameContext = LevelFrameContext.from(gameplayMode);
        boolean checkPause = !pauseAlreadyChecked;
        return LevelFrameStep.admit(levelManager,
                () -> checkPause ? holdsPause(frameContext, startEdge, campaignInput, recordingControls)
                        : campaignInput == null && holdsPause(frameContext, false, null, recordingControls), frameContext).result();
    }

    private boolean holdsPause(LevelFrameContext context, boolean startEdge, LogicalInputSnapshot campaignInput,
                               UserRecordingRuntimeControls recordingControls) {
        boolean held = GameLoopCampaignPause.holds(context, startEdge, campaignInput, campaignPauseAudio);
        var state = context.gameStateManager();
        boolean campaignPause = campaignInput != null && state != null && NativeGameStateOps.hasCampaignPauseContinuation(state);
        if (campaignPause) {
            // A user recording starts from a clean launch and stores gameplay
            // rows. Keep the Start edge and unrepresented native waits out of it.
            recordingControls.stopActiveRecording(UserRecordingStopReason.NATIVE_PAUSE);
        }
        campaignPauseWait = held && campaignPause;
        return held;
    }

    boolean campaignPauseWait() { return campaignPauseWait; }

    void servicePauseWait(GameplayModeContext context, PlcLifecycleFrame frame, InputHandler input,
                          HostedRunController hostedRuns, LiveRewindManager rewind, Runnable pollCompleted) {
        hostedRuns.suspendInput();
        LevelFrameStep.serviceLevelPauseWait(LevelFrameContext.from(context), frame, pollCompleted);
        if (campaignPauseWait) rewind.recordExternalPauseWait(context, input);
        input.update();
    }

    boolean completePendingBoundary(
            boolean doFrameStep,
            java.util.function.Consumer<Boolean> updateAudio,
            Runnable finishPlayback,
            Supplier<GameplayModeContext> gameplayContext) {
        if (!seamlessBoundaryCompletionPending) {
            return false;
        }
        seamlessBoundaryCompletionPending = false;
        updateAudio.accept(doFrameStep);
        finishPlayback.run();
        TraceSessionLauncher traceSession = TraceSessionLauncher.active();
        if (traceSession != null) {
            traceSession.recordExternalRewindFrameAtBoundary();
        } else {
            GameplayModeContext context = gameplayContext.get();
            if (context != null) {
                context.markRewindBoundary(RewindBoundary.SEAMLESS_LEVEL_TRANSITION);
            }
        }
        return true;
    }

    void reset() {
        seamlessBoundaryCompletionPending = false;
        freshLoadThisIteration = false;
        freshAdmissionPhase = FreshAdmissionPhase.AWAITING_TITLE;
    }

    void finishPlaybackBoundary(
            boolean advance,
            PlaybackDebugManager playback,
            UserRecordingRuntimeControls recordingControls) {
        if (TraceSessionLauncher.isRunFrameDriverActive()) {
            lastAppliedPlaybackFrame = playback.getCursorFrame();
            return;
        }
        int appliedFrame;
        if (advance) {
            appliedFrame = playback.getCursorFrame();
            lastAppliedPlaybackFrame = appliedFrame;
            playback.onLevelFrameAdvanced();
        } else {
            appliedFrame = lastAppliedPlaybackFrame;
            if (appliedFrame < 0) {
                return;
            }
        }
        recordingControls.afterPlaybackFrame(
                appliedFrame,
                true,
                isPlaybackMovieEnd(
                        appliedFrame,
                        playback.getMovieFrameCount(),
                        playback.isSessionPlaying()));
    }

    /**
     * Services the physical V-blank for a held transition-fade step, and
     * consumes a recorded row only when the observer owns it. Every game's
     * fade-out is {@code move.w #$15,d4} over a
     * {@code dbf} around a V-blank wait -- S3K {@code Pal_FadeToBlack}
     * (docs/skdisasm/sonic3k.asm:5074-5084), S2 {@code Pal_FadeToBlack}
     * (docs/s2disasm/s2.asm:3370-3382), S1 {@code PaletteFadeOut}
     * (docs/s1disasm/_inc/Palette Fading.asm:134-145, which spells the count
     * {@code 22-1}) -- so V_int, the recorder's row source, keeps ticking for
     * all 22 while gameplay is frozen, exactly as the bonus-exit hold in
     * {@code GameLoop.updateBonusStageMode} already models.
     *
     * <p>Physical service does not depend on whether comparison is still open.
     * Pal_FadeToBlack (sonic3k.asm:5074-5085) still waits for VSync after the
     * source comparator closes; no gameplay pass or extra fade step is added.
     * The rows are only ours to consume while the span being compared still
     * holds rows the cursor has not reached. Where a recorder cut the segment
     * on its last live gameplay row, the fade rows fall in the driver-owned gap
     * between segments and consuming them would double-count. That question is
     * answered from each run's own recorded data by the row observer, never
     * from a game name, zone, route, or frame index -- and no fade length is
     * written down anywhere here.
     */
    void consumeTransitionFreezeRow(
            PlaybackDebugManager playback,
            ObjectManager objects,
            LevelFrameContext context,
            com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame frame) {
        // A run's physical driver advances even an observed source fade.
        // Its comparator may still have rows, but this VBlank is the same
        // one the driver will commit on return.
        boolean ownsRecordedRow = !TraceSessionLauncher.isRunFrameDriverActive()
                && playback.observerHasUnconsumedRecordedRows();
        if (objects != null) {
            LevelFrameStep.serviceHeldVBlank(context, frame, objects::advanceVblaCounter);
        }
        if (ownsRecordedRow) {
            playback.onLevelFrameAdvanced();
        }
    }

    void advanceTraceRunPhysicalRow(
            PlaybackDebugManager playback,
            UserRecordingRuntimeControls recordingControls,
            TraceSessionLauncher session) {
        int appliedFrame = playback.getCursorFrame();
        lastAppliedPlaybackFrame = appliedFrame;
        playback.onLevelFrameAdvanced();
        recordingControls.afterPlaybackFrame(
                appliedFrame, false,
                isPlaybackMovieEnd(
                        appliedFrame, playback.getMovieFrameCount(),
                        playback.isSessionPlaying()));
        if (session != null) {
            session.recordExternalRewindFrame();
        }
    }

    void setLastAppliedPlaybackFrame(int frame) {
        lastAppliedPlaybackFrame = frame;
    }

    void resetLastAppliedPlaybackFrame() {
        lastAppliedPlaybackFrame = -1;
    }

    UserRecordingMenu.PlaybackStarter withAppliedPlaybackFrameReset(
            UserRecordingMenu.PlaybackStarter starter) {
        Objects.requireNonNull(starter, "starter");
        return (entry, options) -> {
            resetLastAppliedPlaybackFrame();
            starter.start(entry, options);
        };
    }

    static void driveTraceRunSession(GameMode mode, int cursorFrame) {
        TraceSessionLauncher session = TraceSessionLauncher.active();
        if (session != null) {
            session.runAdvanceTickIfActive(mode, cursorFrame);
        }
    }

    /** Runs one host step and guarantees all-mode run observation afterward. */
    static void runTraceObservedStep(
            Runnable step, Supplier<GameMode> mode, IntSupplier cursorFrame) {
        try {
            step.run();
        } finally {
            driveTraceRunSession(mode.get(), cursorFrame.getAsInt());
        }
    }

    static boolean shouldVisualTraceOwnEscape(
            GameMode mode, TraceSessionLauncher session, boolean escapePressed) {
        return session != null && escapePressed
                && (mode == GameMode.LEVEL || session.isRunSession()
                        || session.isPresentingTitleCard());
    }

    static void prepareTraceHardwareTimingForAdmission(GameMode mode) {
        TraceSessionLauncher session = TraceSessionLauncher.active();
        if (session != null) {
            session.prepareHardwareTimingForAdmission(mode);
        }
    }

    static void refreshTraceInputSnapshot(com.openggf.control.InputHandler input) {
        input.refreshLogicalSnapshot();
    }

    private static void admitTraceRunDestination(GameMode mode) {
        TraceSessionLauncher.admitRunDestinationBeforeProductionIfActive(mode);
    }

    static void prepareTraceRunAdmissionAndHardwareTiming(
            GameMode mode, Runnable syncPlaybackInput) {
        admitTraceRunDestination(mode);
        syncPlaybackInput.run();
        prepareTraceHardwareTimingForAdmission(mode);
    }

    static void deactivateTraceHardwareTimingForAdmission() {
        TraceSessionLauncher session = TraceSessionLauncher.active();
        if (session != null) {
            session.deactivateHardwareTimingForAdmission();
        }
    }

    static boolean isPlaybackMovieEnd(
            int appliedFrame, int movieFrameCount, boolean sessionPlaying) {
        return movieFrameCount > 0
                && !sessionPlaying
                && appliedFrame >= movieFrameCount - 1;
    }

    static SpecialStageStartupPolicy specialStageStartupPolicy(boolean playbackActive) {
        return playbackActive
                ? SpecialStageStartupPolicy.TRACE_ACCURATE
                : SpecialStageStartupPolicy.FAST;
    }
}
