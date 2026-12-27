package com.openggf.tools;

import com.openggf.LevelFrameContext;
import com.openggf.LevelFrameResult;
import com.openggf.LevelFrameStep;
import com.openggf.FrameAdmission;
import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.GameServices;
import com.openggf.game.GameMode;
import com.openggf.game.InLevelTitleCardCoordinator;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.session.SessionManager;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.level.LevelControllerPoll;
import com.openggf.level.LevelManager;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.trace.replay.TraceSuppressedRowClosure;
import com.openggf.trace.replay.runs.TraceRunReplayWalker.DynamicArtSegmentWindow;
import com.openggf.trace.timing.TraceHardwareTimingBoundaryObserver;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Deterministic per-frame gameplay drive shared by headless trace tests and the
 * headless trace-capture tool. Delegates frame-level ordering to
 * {@link LevelFrameStep} and team updates to {@code SpriteManager.update(...)},
 * driving input through logical snapshots on an {@link InputHandler} so both
 * consumers use the exact same production update path.
 *
 * <p>This is the engine-side extraction of the BK2-recording playback +
 * {@code stepFrame} logic that lived in the test-only {@code HeadlessTestRunner};
 * the runner now delegates to this driver so capture and tests cannot drift.
 *
 * <p>All replay state (logical snapshots, BK2 cursor, frame counter) lives here
 * so the capture tool reproduces the trace-faithful trajectory the
 * trace-replay tests validate, rather than the live-playback {@code GameLoop}
 * path which omits P2/sidekick input plumbing and the explicit phase loop.
 */
public final class RecordingFrameDriver implements DynamicArtSegmentWindow {

    private AbstractPlayableSprite sprite;
    private final LevelManager levelManager;
    private final Supplier<GameLoop> gameLoopOwner;
    private final InputHandler inputHandler = new InputHandler(InputBindingFactory.supplier(GameServices.configuration()));

    private int frameCounter = 0;
    private LogicalInputSnapshot previousDriverSnapshot = LogicalInputSnapshot.neutral();
    /** Last BK2 row the engine polled; the ROM press-edge baseline. See {@link #lastPolledBk2Input()}. */
    private Bk2FrameInput lastPolledBk2Input;
    private LevelFrameResult lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
    private boolean lastFrameRanGameplay = true;
    private boolean pendingSeamlessBoundaryCompletion;
    private boolean normalTitleCardActive;
    private boolean freshLevelInitialBoundaryPublished;
    private boolean freshLevelLoadedThisIteration;
    private boolean freshLevelTransitionLoopObserved;
    private TraceHardwareTimingBoundaryObserver hardwareTimingReplayObserver;
    private GameLoop bonusLoop;
    private boolean recordedBonusVisit;
    private boolean representedInitializationRow;
    private boolean productionDestinationRequested;

    /**
     * Wraps each canonical level-frame step. Defaults to the direct (unwrapped)
     * runner so tests and capture pay nothing; the offline benchmark harness
     * swaps in a profiling wrapper so a headless replay reports the same
     * per-step section names ({@code physics}, {@code objects}, {@code level},
     * {@code camera-scroll}, …) that {@code GameLoop} reports in a live run.
     */
    private LevelFrameStep.StepWrapper stepWrapper = LevelFrameStep.DIRECT_WRAPPER;

    // BK2 recording playback fields
    private Bk2Movie bk2Movie;
    private int bk2StartIndex;
    private int currentBk2Index;

    public RecordingFrameDriver(AbstractPlayableSprite sprite) {
        this(sprite, null);
    }

    /** Supplies the caller's gameplay loop only if a recorded bonus visit needs it. */
    public RecordingFrameDriver(AbstractPlayableSprite sprite, Supplier<GameLoop> gameLoopOwner) {
        this.sprite = sprite;
        this.levelManager = GameServices.level();
        this.gameLoopOwner = gameLoopOwner;
    }

    public AbstractPlayableSprite getSprite() {
        return sprite;
    }

    /**
     * Installs the per-step wrapper used by {@link LevelFrameStep}. Passing
     * {@code null} restores the direct runner. The wrapper must not alter step
     * ordering or skip steps — it exists for cross-cutting observation only.
     */
    public void setStepWrapper(LevelFrameStep.StepWrapper wrapper) {
        this.stepWrapper = wrapper != null ? wrapper : LevelFrameStep.DIRECT_WRAPPER;
    }

    /** A checkpoint changes the actor, but the input stream and its previous holds continue. */
    public void rebindPlayer(AbstractPlayableSprite player) {
        sprite = Objects.requireNonNull(player);
    }

    public int getFrameCounter() {
        return frameCounter;
    }

    public void installHardwareTimingReplayObserver(
            TraceHardwareTimingBoundaryObserver observer) {
        hardwareTimingReplayObserver = observer;
    }

    public void clearHardwareTimingReplayObserver() {
        hardwareTimingReplayObserver = null;
    }

    /** Selects structural run-replay segment ownership without accepting trace facts. */
    public void useExternalDynamicArtComparisonSegments() {
        SessionManager.getCurrentGameplayMode().plcFrameLifecycle()
                .setComparisonSegmentsExternallyManaged(true);
    }

    public void openDynamicArtComparisonSegment() {
        SessionManager.getCurrentGameplayMode().dynamicArtLifecycle()
                .openComparisonSegment();
    }

    public void closeDynamicArtComparisonSegment() {
        SessionManager.getCurrentGameplayMode().dynamicArtLifecycle()
                .closeComparisonSegment();
    }

    @Override
    public void open() {
        useExternalDynamicArtComparisonSegments();
        SessionManager.getCurrentGameplayMode().dynamicArtLifecycle()
                .serviceProductionVBlank();
        openDynamicArtComparisonSegment();
    }

    @Override
    public void close() {
        closeDynamicArtComparisonSegment();
    }

    public void beginTraceRow(int traceIndex, int rawFrame) {
        if (traceIndex < 0) {
            throw new IllegalArgumentException(
                    "traceIndex must be non-negative: " + traceIndex);
        }
        if (hardwareTimingReplayObserver != null) {
            hardwareTimingReplayObserver.beginRawFrame(rawFrame);
        }
    }

    public void enterHardwareTimingGap() {
        if (hardwareTimingReplayObserver != null) {
            hardwareTimingReplayObserver.enterUnrepresentedGap();
        }
    }

    // ---- core frame step ----

    public LevelFrameResult stepFrame(
            boolean up, boolean down, boolean left, boolean right, boolean jump) {
        return stepFrame(up, down, left, right, jump,
                /* p2Mask */ 0, /* p2Start */ false, /* p1Start */ false);
    }

    public LevelFrameResult stepFrame(
            boolean up, boolean down, boolean left, boolean right, boolean jump,
            boolean p1Start) {
        return stepFrame(up, down, left, right, jump,
                /* p2Mask */ 0, /* p2Start */ false, p1Start);
    }

    public LevelFrameResult stepFrame(
            boolean up, boolean down, boolean left, boolean right, boolean jump,
            int p2Mask, boolean p2Start) {
        return stepFrame(up, down, left, right, jump,
                p2Mask, p2Start, /* p1Start */ false);
    }

    public LevelFrameResult stepFrame(
            boolean up, boolean down, boolean left, boolean right, boolean jump,
            int p2Mask, boolean p2Start, boolean p1Start) {
        return stepFrame(driverSnapshot(
                up, down, left, right, jump, p2Mask, p2Start, p1Start));
    }

    /** Step with an already sampled pad, preserving press edges independent of held buttons. */
    public LevelFrameResult stepFrame(LogicalInputSnapshot snapshot) {
        return stepFrame(snapshot, () -> { });
    }

    private LevelFrameResult stepFrame(
            LogicalInputSnapshot snapshot, Runnable beforeGameplay) {
        return stepFrame(snapshot, beforeGameplay, false);
    }

    private LevelFrameResult stepFrame(
            LogicalInputSnapshot snapshot, Runnable beforeGameplay,
            boolean deferRecordedPauseEntry) {
        representedInitializationRow = false;
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        if (com.openggf.game.mode.ControlledFrameRuntime.controller(gameplayMode) != null) {
            lastFrameResult = com.openggf.game.mode.ControlledFrameRuntime.step(gameplayMode, inputHandler, snapshot, false, beforeGameplay);
            lastFrameRanGameplay = lastFrameResult == LevelFrameResult.GAMEPLAY_FRAME;
            if (lastFrameResult != LevelFrameResult.SETUP_ONLY) {
                frameCounter++;
                inputHandler.update();
                previousDriverSnapshot = snapshot;
            }
            return lastFrameResult;
        }
        if (stepRecordedBonusFrame(snapshot, true, beforeGameplay)) {
            return lastFrameResult;
        }
        return gameplayMode.plcFrameLifecycle().runLogicalIteration(
                frame -> {
                    if (frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)) {
                        LevelFrameStep.dispatchGameVBlank(
                                LevelFrameContext.from(gameplayMode), frame);
                    }
                },
                gameplayMode.getFadeManager()::update,
                frame -> stepFrame(snapshot, beforeGameplay, frame, deferRecordedPauseEntry));
    }

    private LevelFrameResult stepFrame(
            LogicalInputSnapshot snapshot, Runnable beforeGameplay,
            PlcLifecycleFrame lifecycleFrame, boolean deferRecordedPauseEntry) {
        updateActiveTitleCardOverlay();
        if (applyPendingSeamlessTransition()) {
            pendingSeamlessBoundaryCompletion = true;
        }
        boolean loadedZoneActTransition = applyPendingZoneActTransition();
        if (!normalTitleCardActive && com.openggf.level.NativeLevelLoadAccess.resumeFreshTitleDisplayClear(levelManager)) {
            return finishInitializationRow(snapshot);
        }
        if (loadedZoneActTransition && !com.openggf.level.NativeLevelLoadAccess.isTitlelessPending(levelManager)) {
            // A pending titleless load has no title owner to start here:
            // loc_62B6 (sonic3k.asm:7762-7767) branches to loc_62FE, so the
            // held display clear continues on this row, as GameLoop's
            // resumeNativeInitialization does.
            // The native Level routine's cleared/playerless boundary is a
            // represented row of its own. Its title-card owner starts on the
            // following row, so do not admit normal gameplay or a VBlank
            // service for this boundary.
            lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
            lastFrameRanGameplay = false;
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        if (com.openggf.level.NativeLevelLoadAccess.resumeTitleless(levelManager,
                SessionManager.getCurrentGameplayMode(), lifecycleFrame)) {
            lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
            lastFrameRanGameplay = false;
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        if (levelManager.isLevelInactiveForTransition()) {
            // Match GameLoop's pending-zone/act freeze. Native StartNewLevel
            // leaves LevelLoop: Pal_FadeToBlack services VBlank/palette work,
            // but does not run the source player, objects, camera or timers.
            // The outer lifecycle has already serviced the fade for this row.
            // Consult the semantic request flag, not fade visibility: other
            // palette effects intentionally permit the level to keep running.
            frameCounter++;
            lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
            lastFrameRanGameplay = false;
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        // A normal game-loop transition loads the destination from the fade
        // callback, then consumes its title-card request at the next level
        // iteration. Keep those boundaries separate in the recording driver:
        // the destination row is still the load boundary, while the title
        // owner first runs on the following iteration.
        if (!loadedZoneActTransition) {
            startPendingNormalTitleCardIfRequested();
        }
        if (normalTitleCardActive) {
            return stepNormalTitleCard(snapshot, lifecycleFrame);
        }
        // The native title owner publishes the fresh-level art at the first
        // ordinary LevelLoop boundary, but its loaded player slots remain
        // transition-held for that iteration. Release them on the following
        // ordinary iteration, after the native loop has crossed the boundary.
        if (levelManager.hasPendingFreshLevelTransitionBoundary()) {
            if (freshLevelTransitionLoopObserved) {
                levelManager.completeFreshLevelTransitionBoundary();
            } else {
                freshLevelTransitionLoopObserved = true;
                TitleCardProvider provider = GameServices.module().getTitleCardProvider();
                if (provider != null) {
                    provider.completeFreshLevelRuntimeArtHandoff();
                }
                levelManager.publishFreshLevelTransitionInitialBoundary();
                lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
                lastFrameRanGameplay = false;
                inputHandler.update();
                previousDriverSnapshot = snapshot;
                return lastFrameResult;
            }
        } else {
            freshLevelTransitionLoopObserved = false;
        }
        startPendingInLevelTitleCardIfRequested();
        LevelFrameContext context =
                LevelFrameContext.from(SessionManager.getCurrentGameplayMode());
        boolean deferPauseEntry = deferRecordedPauseEntry
                && snapshot.player1().startPressed()
                && context.gameStateManager() != null
                && !context.gameStateManager().isGamePaused();
        if (LevelFrameStep.holdForStagePaletteWait(context, lifecycleFrame, levelManager)) {
            frameCounter++;
            lastFrameResult = LevelFrameResult.HELD;
            lastFrameRanGameplay = false;
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        FrameAdmission admission = LevelFrameStep.admit(
                context, levelManager,
                snapshot.player1().startPressed() && !deferPauseEntry);
        lastFrameResult = admission.result();
        lastFrameRanGameplay = false;
        if (lastFrameResult == LevelFrameResult.SETUP_ONLY) {
            return lastFrameResult;
        }
        frameCounter++;
        if (lastFrameResult == LevelFrameResult.PAUSED) {
            LevelFrameStep.serviceVBlankOnly(
                    context, lifecycleFrame, PlcLifecyclePhase.NORMAL_PAUSE);
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        if (pendingSeamlessBoundaryCompletion) {
            pendingSeamlessBoundaryCompletion = false;
            LevelFrameStep.serviceVBlankOnly(
                    context, lifecycleFrame, PlcLifecyclePhase.LAG);
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return lastFrameResult;
        }
        try {
            if (lastFrameResult == LevelFrameResult.GAMEPLAY_FRAME) {
                beforeGameplay.run();
                LevelFrameStep.updateTimers(context);
                inputHandler.setLogicalOverride(snapshot);
                GameServices.sprites().publishHeldInputForLevelEvents(inputHandler);
                lastFrameResult = LevelFrameStep.execute(
                        context, lifecycleFrame, PlcLifecyclePhase.ORDINARY_LEVEL,
                        levelManager, GameServices.camera(),
                        () -> GameServices.sprites().update(inputHandler),
                        stepWrapper);
                com.openggf.level.NativeLevelLoadAccess.dispatchLoopTailModeSwitch(
                        levelManager, this::applyPendingZoneActTransition);
                lastFrameRanGameplay =
                        lastFrameResult == LevelFrameResult.GAMEPLAY_FRAME;
                dispatchPendingBonusEntry();
                // ROM: a retained Obj_LevelResults that mutates into
                // Obj_TitleCard runs Obj_TitleCardInit and queues its KosM art
                // within the same object pass that observed the cleared
                // End_of_level state (docs/skdisasm/sonic3k.asm:62743-62774,
                // 62120-62166). Poll again after the frame body so a results
                // exit during this pass starts the in-level title card in the
                // same frame rather than the next frame's top.
                startPendingInLevelTitleCardIfRequested();
                if (deferPauseEntry && lastFrameRanGameplay) {
                    // ROM LevelLoop calls Pause_Game before Demo_PlayRecord. A
                    // recorded Start edge therefore supplies the current row's
                    // input and enters Pause_Loop on the following iteration;
                    // keep the edge out of admission but publish the resulting
                    // Game_paused state after this row's body has completed.
                    context.gameStateManager().applyPauseToggle(true);
                }
            }
        } finally {
            inputHandler.clearLogicalOverride();
            inputHandler.update();
            previousDriverSnapshot = snapshot;
        }
        return lastFrameResult;
    }

    public LevelFrameResult getLastFrameResult() {
        return lastFrameResult;
    }

    private void dispatchPendingBonusEntry() {
        if (gameLoopOwner == null || bk2Movie == null
                || levelManager.getTransitions().peekBonusStageRequest() == null) {
            return;
        }
        // loc_2D4CA (sonic3k.asm:61959-61970) requests Level through the
        // starpost child. The production session owns the ensuing fade and title.
        if (bonusLoop == null) {
            bonusLoop = Objects.requireNonNull(gameLoopOwner.get(), "Recorded bonus entry requires its owning GameLoop");
        }
        recordedBonusVisit = bonusLoop.dispatchPendingRecordedBonusEntry();
    }

    private boolean stepRecordedBonusFrame(
            LogicalInputSnapshot input, boolean gameplayRow, Runnable beforeGameplay) {
        if (!recordedBonusVisit) {
            return false;
        }
        LevelFrameResult result = bonusLoop.stepRecordedBonusFrame(input, gameplayRow, beforeGameplay, stepWrapper);
        if (result == null) {
            // An interior lag row is still part of this visit.
            recordedBonusVisit = bonusLoop.getCurrentGameMode() == GameMode.BONUS_STAGE;
            return false;
        }
        if (result != LevelFrameResult.SETUP_ONLY) {
            frameCounter++;
        }
        lastFrameResult = result;
        lastFrameRanGameplay = result == LevelFrameResult.GAMEPLAY_FRAME;
        previousDriverSnapshot = input;
        return true;
    }

    public boolean drivesRecordedBonusEntry() {
        return recordedBonusVisit && bonusLoop.isEnteringRecordedBonusStage();
    }

    /**
     * True once production has consumed a destination request: a recorded
     * bonus entry, checkpoint restart or zone/act request whose fade owns the load.
     */
    public boolean drivesProductionDestination() {
        return productionDestinationRequested || drivesRecordedBonusEntry();
    }

    public boolean didLastFrameRunGameplay() {
        return lastFrameRanGameplay;
    }

    public void primeInputState(Bk2FrameInput frameInput) {
        if (frameInput == null) {
            return;
        }
        previousDriverSnapshot = RecordedInputSnapshots.fromBk2(frameInput, null);
        inputHandler.setLogicalOverride(previousDriverSnapshot);
        inputHandler.update();
        inputHandler.clearLogicalOverride();
    }

    private void updateActiveTitleCardOverlay() {
        if (normalTitleCardActive) {
            // stepNormalTitleCard owns this row's single title-object dispatch.
            return;
        }
        TitleCardProvider titleCardProvider = GameServices.module().getTitleCardProvider();
        if (titleCardProvider != null && titleCardProvider.isOverlayActive()) {
            com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.update(
                    titleCardProvider, levelManager.getWorldSession());
            if (titleCardProvider.ownsInLevelPlayerControlLock()) {
                applyInLevelTitleCardControlLock(
                        titleCardProvider.shouldLockPlayerControlForInLevelOverlay());
            }
        }
    }

    private boolean applyPendingSeamlessTransition() {
        SeamlessLevelTransitionRequest seamlessRequest = levelManager.consumeSeamlessTransitionRequest();
        if (seamlessRequest == null) {
            return false;
        }
        levelManager.applySeamlessTransition(seamlessRequest);
        startPendingInLevelTitleCardIfRequested();
        return true;
    }

    /**
     * Completes a fade-coordinated destination request in the headless
     * production driver. The live loop performs this in its fade callback;
     * the recording driver owns the same level-load boundary directly.
     */
    private boolean applyPendingZoneActTransition() {
        if (freshLevelLoadedThisIteration) {
            freshLevelLoadedThisIteration = false;
            return true;
        }
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode.getFadeManager().isActive()) {
            return false;
        }
        if (!levelManager.consumeZoneActRequest()) {
            return false;
        }
        productionDestinationRequested = true;
        int zone = levelManager.getRequestedZone();
        int act = levelManager.getRequestedAct();
        // Only a title owner that models the native fresh title/terrain loop
        // (S3K Level/loc_6310-loc_64DC) holds players behind the title card.
        // Other games load, place players and reset counters immediately.
        boolean freshBoundary = GameServices.module().getTitleCardProvider()
                instanceof com.openggf.game.internal.FreshLevelTitleBoundaryPublication;
        var blockingFade = gameplayMode.plcFrameLifecycle().beginNativeBlockingFade();
        gameplayMode.getFadeManager().startFadeToBlack(
                blockingFade.wrapCompletion(() -> {
                    try (var caller = com.openggf.level.NativeLevelLoadAccess.beginModeSwitchLoad(levelManager, zone, act)) {
                        if (freshBoundary) {
                            levelManager.loadZoneAndActAtFreshTitleCardBoundary(zone, act);
                        } else {
                            levelManager.loadZoneAndActWithTitleCard(zone, act);
                        }
                        freshLevelLoadedThisIteration = true;
                    } catch (IOException exception) {
                        throw new IllegalStateException(
                                "Failed to load requested zone " + zone + " act " + act,
                                exception);
                    }
                }));
        return true;
    }

    private void startPendingNormalTitleCardIfRequested() {
        if (normalTitleCardActive
                || !levelManager.consumeTitleCardRequest()) {
            return;
        }
        TitleCardProvider provider = GameServices.module().getTitleCardProvider();
        if (provider == null) {
            return;
        }
        int titleCardZone = levelManager.getTitleCardZone();
        int titleCardAct = levelManager.getTitleCardAct();
        if (levelManager.hasPendingFreshLevelTransitionBoundary()) {
            provider.initializeFreshLevelTransition(titleCardZone, titleCardAct);
            if (com.openggf.level.NativeLevelLoadAccess.isPending(levelManager)
                    && provider instanceof com.openggf.game.internal.FreshLevelTitleBoundaryPublication boundary
                    && boundary.installsImmediateFreshLevelPalette()) {
                // loc_61DA (sonic3k.asm:7697-7698) installs the palette
                // before the title loop at loc_62CC (sonic3k.asm:7769-7775).
                SessionManager.getCurrentGameplayMode().getFadeManager()
                        .clearOverlayForImmediatePaletteLoad();
            }
        } else {
            provider.initialize(titleCardZone, titleCardAct);
        }
        normalTitleCardActive = true;
        freshLevelInitialBoundaryPublished = false;
        applyInLevelTitleCardControlLock(true);
    }

    private LevelFrameResult stepNormalTitleCard(
            LogicalInputSnapshot snapshot, PlcLifecycleFrame lifecycleFrame) {
        lastFrameResult = LevelFrameResult.GAMEPLAY_FRAME;
        lastFrameRanGameplay = false;
        frameCounter++;
        LevelFrameContext context =
                LevelFrameContext.from(SessionManager.getCurrentGameplayMode());
        TitleCardProvider provider = GameServices.module().getTitleCardProvider();
        if (provider == null) {
            normalTitleCardActive = false;
            applyInLevelTitleCardControlLock(false);
            lastFrameRanGameplay = true;
            inputHandler.update();
            previousDriverSnapshot = snapshot;
            return LevelFrameResult.GAMEPLAY_FRAME;
        }

        var load = com.openggf.level.NativeLevelLoadAccess.beginTitleScan(levelManager);
        if (load.parked()) return finishInitializationRow(snapshot);
        if (!load.completedBeforeScan() && provider.shouldAdvanceVblankClockDuringLockedPhase()) {
            LevelFrameStep.executeHardwareTimedObjectScan(
                    context,
                    lifecycleFrame,
                    PlcLifecyclePhase.LEVEL_TITLE_CARD,
                    () -> {
                        if (load.clockOwned()) levelManager.advanceTitleCardVblankOnly();
                        com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.update(
                                provider, levelManager.getWorldSession());
                    });
            if (!load.clockOwned()) levelManager.advanceTitleCardVblankOnly();
        } else if (!load.completedBeforeScan()) {
            com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.update(
                    provider, levelManager.getWorldSession());
            LevelFrameStep.serviceVBlankOnly(
                    context, lifecycleFrame, PlcLifecyclePhase.LAG);
        }
        if (com.openggf.level.NativeLevelLoadAccess.finishTitleScan(levelManager))
            return finishInitializationRow(snapshot);

        if (!freshLevelInitialBoundaryPublished
                && (provider instanceof com.openggf.game.internal.FreshLevelTitleBoundaryPublication boundary
                        ? boundary.shouldPublishFreshLevelTransitionInitialBoundary()
                        : provider.shouldCompleteFreshLevelTransitionBoundary())) {
            levelManager.publishFreshLevelTransitionInitialBoundary();
            freshLevelInitialBoundaryPublished = true;
        }
        if (provider.shouldCompleteFreshLevelTransitionBoundary()) {
            provider.completeFreshLevelRuntimeArtHandoff();
            normalTitleCardActive = false;
            applyInLevelTitleCardControlLock(false);
        }
        return finishNormalTitleFrame(snapshot, LevelFrameResult.GAMEPLAY_FRAME);
    }

    /** A prepared phase consumed a physical row without an ordinary controller poll. */
    private LevelFrameResult finishInitializationRow(LogicalInputSnapshot snapshot) {
        representedInitializationRow = true;
        lastFrameRanGameplay = false;
        return finishNormalTitleFrame(snapshot, LevelFrameResult.HELD);
    }

    private LevelFrameResult finishNormalTitleFrame(LogicalInputSnapshot snapshot, LevelFrameResult result) {
        inputHandler.update();
        previousDriverSnapshot = snapshot;
        lastFrameResult = result;
        return result;
    }

    private void startPendingInLevelTitleCardIfRequested() {
        InLevelTitleCardCoordinator.startIfRequested(
                levelManager, GameServices.module().getTitleCardProvider(),
                GameServices.gameState().isEndOfLevelActive(),
                this::applyInLevelTitleCardControlLock);
    }

    private void applyInLevelTitleCardControlLock(boolean locked) {
        for (var sprite : GameServices.sprites().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playable.setControlLocked(locked);
            }
        }
    }

    public void stepIdleFrames(int frames) {
        for (int i = 0; i < frames; i++) {
            stepFrame(false, false, false, false, false);
        }
    }

    // ---- BK2 recording playback ----

    public void setBk2Movie(Bk2Movie movie, int bk2FrameOffset) {
        this.bk2Movie = movie;
        this.bk2StartIndex = bk2FrameOffset;
        this.currentBk2Index = bk2StartIndex;
        // The ROM has been polling this movie since its own frame 0 -- the replay
        // simply joins it at bk2FrameOffset -- so Ctrl_1_Held is NOT neutral here.
        // Seed the press-edge baseline from the row before the join point, which is
        // the last row the ROM polled before the engine takes over.
        this.lastPolledBk2Input =
                bk2StartIndex > 0 ? movie.getFrame(bk2StartIndex - 1) : null;
    }

    public Bk2Movie recordedMovie() {
        return bk2Movie;
    }

    public boolean hasBk2Movie() {
        return bk2Movie != null;
    }

    public int stepFrameFromRecording() {
        return stepFrameFromRecording(() -> { });
    }

    public int stepFrameFromRecording(Runnable beforeGameplay) {
        requireMovie();
        if (currentBk2Index >= bk2Movie.getFrameCount()) {
            throw new IllegalStateException(
                    "BK2 movie exhausted at index " + currentBk2Index
                    + " (movie has " + bk2Movie.getFrameCount() + " frames)");
        }

        Bk2FrameInput frameInput = bk2Movie.getFrame(currentBk2Index);
        Bk2FrameInput previousInput = lastPolledBk2Input();
        int mask = inputMask(frameInput);

        LevelFrameResult result =
                stepFrame(RecordedInputSnapshots.fromBk2(frameInput, previousInput), () -> {
                    applyLevelPollP1ActionPressEdge(currentBk2Index);
                    beforeGameplay.run();
                }, true);
        if (result != LevelFrameResult.SETUP_ONLY) {
            // SETUP_ONLY re-drives this same row next call, so the poll baseline
            // advances only once the row is actually consumed.
            if (!representedInitializationRow) {
                markBk2RowPolled(currentBk2Index);
            }
            currentBk2Index++;
        }

        return mask;
    }

    public int stepFrameFromRecordingUsingPreviousInput() {
        return stepFrameFromRecordingUsingPreviousInput(() -> { });
    }

    public int stepFrameFromRecordingUsingPreviousInput(Runnable beforeGameplay) {
        requireMovie();
        if (currentBk2Index >= bk2Movie.getFrameCount()) {
            throw new IllegalStateException(
                    "BK2 movie exhausted at index " + currentBk2Index
                    + " (movie has " + bk2Movie.getFrameCount() + " frames)");
        }
        if (currentBk2Index <= 0) {
            return stepFrameFromRecording(beforeGameplay);
        }

        Bk2FrameInput validationInput = bk2Movie.getFrame(currentBk2Index);
        Bk2FrameInput driveInput = bk2Movie.getFrame(currentBk2Index - 1);
        int validationMask = inputMask(validationInput);
        Bk2FrameInput pollBaseline = lastPolledBk2Input();

        LevelFrameResult result = stepFrame(
                RecordedInputSnapshots.fromBk2(
                        driveInput, pollBaseline), () -> {
                    applyLevelPollP1ActionPressEdge(currentBk2Index - 1);
                    beforeGameplay.run();
                }, true);
        if (result != LevelFrameResult.SETUP_ONLY) {
            if (!representedInitializationRow) {
                markBk2RowPolled(currentBk2Index - 1);
            }
            currentBk2Index++;
        }

        return validationMask;
    }

    private void applyLevelPollP1ActionPressEdge(int bk2Index) {
        // Fresh level assembly primes the pad before the first native poll.
        if (!LevelControllerPoll.isPrimed(levelManager)) applyP1ActionPressEdge(bk2Index);
    }

    private void applyP1ActionPressEdge(int bk2Index) {
        // A session controller receives the original logical row and owns native
        // input suppression. Do not bypass its neutral course input with a forced jump.
        if (com.openggf.game.mode.ControlledFrameRuntime.controller(SessionManager.getCurrentGameplayMode()) != null) {
            return;
        }
        // The press edge is taken against the last polled row, as the snapshot's is
        // (lastPolledBk2Input): a lag row between two held rows did not read the pad, so a
        // release on that row alone is never seen and the next row is no fresh press.
        if (!sprite.isControlLocked() && bk2Index >= 0 && bk2Index < bk2Movie.getFrameCount()) {
            Bk2FrameInput baseline = lastPolledBk2Input();
            int previousAction = baseline != null ? baseline.p1ActionMask() : 0;
            if ((bk2Movie.getFrame(bk2Index).p1ActionMask() & ~previousAction) != 0) {
                sprite.setForcedJumpPress(true);
            }
        }
    }

    public static boolean hasNewP1ActionPressForLogicalInput(Bk2Movie movie, int bk2Index, boolean controlLocked) {
        return !controlLocked && hasNewP1ActionPress(movie, bk2Index);
    }

    public static boolean hasNewP1ActionPress(Bk2Movie movie, int bk2Index) {
        if (movie == null || bk2Index < 0 || bk2Index >= movie.getFrameCount()) {
            return false;
        }
        int currentAction = movie.getFrame(bk2Index).p1ActionMask();
        int previousAction = bk2Index > 0
                ? movie.getFrame(bk2Index - 1).p1ActionMask()
                : 0;
        return (currentAction & ~previousAction) != 0;
    }

    public int skipFrameFromRecording() {
        requireMovie();
        // The last ordinary object pass can request a checkpoint restart.
        // The production loop owns its fade and reload even when the next
        // recorded VBlank has no gameplay body.
        if (gameLoopOwner != null && currentBk2Index < bk2Movie.getFrameCount()
                && levelManager.getTransitions().isRespawnRequested()
                && gameLoopOwner.get().startPendingRespawnDuringSuppressedRunRow()) {
            productionDestinationRequested = true;
        }
        if (recordedBonusVisit && currentBk2Index < bk2Movie.getFrameCount()) {
            Bk2FrameInput input = bk2Movie.getFrame(currentBk2Index);
            if (stepRecordedBonusFrame(
                    RecordedInputSnapshots.fromBk2(input, lastPolledBk2Input()), false, () -> { })) {
                currentBk2Index++;
                return inputMask(input);
            }
        }
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        boolean holdsSourceFade = com.openggf.level.NativeLevelLoadAccess.hasPhaseAdmission(levelManager)
                && levelManager.isLevelInactiveForTransition();
        return gameplayMode.plcFrameLifecycle().runLogicalIteration(
                frame -> {
                    if (holdsSourceFade && frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)) {
                        // Pal_FadeToBlack spends its last wait before the fade callback
                        // can replace the source (sonic3k.asm:5074-5085).
                        var source = LevelFrameContext.from(gameplayMode);
                        LevelFrameStep.serviceHeldVBlank(source, frame, levelManager.getObjectManager()::advanceVblaCounter);
                    }
                },
                gameplayMode.getFadeManager()::update,
                frame -> skipFrameFromRecording(frame, holdsSourceFade && frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)));
    }

    private int skipFrameFromRecording(PlcLifecycleFrame lifecycleFrame, boolean sourceFadeServiced) {
        requireMovie();
        if (currentBk2Index >= bk2Movie.getFrameCount()) {
            throw new IllegalStateException(
                    "BK2 movie exhausted at index " + currentBk2Index
                    + " (movie has " + bk2Movie.getFrameCount() + " frames)");
        }

        Bk2FrameInput frameInput = bk2Movie.getFrame(currentBk2Index);
        int mask = frameInput.p1InputMask();
        if (frameInput.p1ActionMask() != 0) {
            mask |= AbstractPlayableSprite.INPUT_JUMP;
        }

        if (sourceFadeServiced) {
            currentBk2Index++;
            finishInitializationRow(RecordedInputSnapshots.fromBk2(frameInput, lastPolledBk2Input()));
            return mask;
        }

        LevelFrameContext context = LevelFrameContext.from(SessionManager.getCurrentGameplayMode());
        if (LevelFrameStep.holdForStagePaletteWait(context, lifecycleFrame, levelManager)) {
            previousDriverSnapshot = RecordedInputSnapshots.fromBk2(frameInput, lastPolledBk2Input());
            markBk2RowPolled(currentBk2Index++);
            lastFrameResult = LevelFrameResult.HELD;
            lastFrameRanGameplay = false;
            inputHandler.update();
            return mask;
        }

        // An ordinary lag row did not reach Joypad_Read, so its press-edge
        // baseline stays at the last polled movie row. Pause_Loop is different:
        // VInt_10 polls controllers on every Wait_VSync before checking Start
        // again (sonic3k.asm:1594-1629,741-747). While already paused, compare
        // against the immediately preceding movie row and retain this row as
        // the next poll baseline so a held Start is not repeatedly re-read as
        // an edge and the later unpause press remains visible.
        var gameState = GameServices.gameStateOrNull();
        boolean pauseLoopPolled = gameState != null && gameState.isGamePaused();
        Bk2FrameInput previousInput = pauseLoopPolled && currentBk2Index > 0
                ? bk2Movie.getFrame(currentBk2Index - 1)
                : lastPolledBk2Input();
        LogicalInputSnapshot snapshot =
                RecordedInputSnapshots.fromBk2(frameInput, previousInput);
        previousDriverSnapshot = snapshot;
        if (pauseLoopPolled) {
            markBk2RowPolled(currentBk2Index);
        }
        currentBk2Index++;
        if (com.openggf.level.NativeLevelLoadAccess.resumeTitleless(levelManager,
                SessionManager.getCurrentGameplayMode(), lifecycleFrame)) {
            lastFrameRanGameplay = false;
            inputHandler.update();
            return mask;
        }
        applyPauseToggleForSuppressedRow(snapshot);
        TraceSuppressedRowClosure.executeUnownedTitleCardWork(
                true,
                // The normal title owner still standing from a previous row is
                // dispatched by stepNormalTitleCard below, inside this row's
                // represented object scan. The overlay is owned here, so the
                // unowned path must not dispatch it a second time.
                normalTitleCardActive,
                GameServices.module().getTitleCardProvider(),
                this::startPendingInLevelTitleCardIfRequested,
                this::applyInLevelTitleCardControlLock, levelManager.getWorldSession());
        applyPendingSeamlessTransition();
        boolean loadedZoneActTransition = applyPendingZoneActTransition();
        if (!normalTitleCardActive && com.openggf.level.NativeLevelLoadAccess.resumeFreshTitleDisplayClear(levelManager)) {
            finishInitializationRow(snapshot);
            return mask;
        }
        // A normal title card is still a ROM-owned object during a suppressed
        // trace row. Start its art queue before the row's hardware closure so
        // the next VBlank can admit the same production work as the visible
        // path.
        if (!loadedZoneActTransition) {
            boolean titleCardWasActive = normalTitleCardActive;
            startPendingNormalTitleCardIfRequested();
            if (normalTitleCardActive && titleCardWasActive) {
                // Suppressed trace rows still represent a VBlank while the
                // fresh-level title owner is locked. Run its hardware-timed
                // object dispatch here; the row that installed the owner is
                // handled below as initialization-only, so its next routine
                // starts on the following VBlank, matching Obj_TitleCardInit.
                stepNormalTitleCard(previousDriverSnapshot, lifecycleFrame);
                return mask;
            }
            if (normalTitleCardActive) {
                // initializeFreshLevelTransition represented Obj_TitleCardInit.
                // That first loc_62CC iteration still reaches the queue loop
                // tail, including Process_Nem_Queue_Init, without dispatching
                // the new title owner's next routine a second time.
                LevelFrameStep.executeHardwareTimedObjectScan(context, lifecycleFrame,
                        PlcLifecyclePhase.LEVEL_TITLE_CARD, () -> { });
                levelManager.advanceTitleCardVblankOnly();
                return mask;
            }
        }
        TraceSuppressedRowClosure.execute(
                context,
                lifecycleFrame,
                levelManager,
                this::startPendingInLevelTitleCardIfRequested,
                this::applyInLevelTitleCardControlLock);
        dispatchPendingBonusEntry();
        return mask;
    }

    public void advancePlayableAnimationsOnly() {
        GameServices.sprites().advancePlayableSlotPrefix();
    }

    public void advancePlayableFixedSlotsOnly() {
        GameServices.sprites().advanceTailsTailsAfterObjectExecution();
    }

    public void suppressFirstSidekickAnimationOnce() {
        var sprites = GameServices.sprites();
        if (!sprites.getSidekicks().isEmpty()) {
            sprites.getSidekicks().getFirst().getAnimationManager().suppressNextUpdate();
        }
    }

    private static int inputMask(Bk2FrameInput frameInput) {
        int mask = frameInput.p1InputMask();
        if (frameInput.p1ActionMask() != 0) {
            mask |= AbstractPlayableSprite.INPUT_JUMP;
        }
        return mask;
    }

    public int consumeRecordingFrameInputOnly() {
        requireMovie();
        if (currentBk2Index >= bk2Movie.getFrameCount()) {
            throw new IllegalStateException(
                    "BK2 movie exhausted at index " + currentBk2Index
                    + " (movie has " + bk2Movie.getFrameCount() + " frames)");
        }

        Bk2FrameInput frameInput = bk2Movie.getFrame(currentBk2Index);
        int mask = inputMask(frameInput);
        applyP1ActionPressEdge(currentBk2Index);
        LogicalInputSnapshot snapshot =
                RecordedInputSnapshots.fromBk2(frameInput, lastPolledBk2Input());
        previousDriverSnapshot = snapshot;
        markBk2RowPolled(currentBk2Index);
        currentBk2Index++;
        applyPauseToggleForSuppressedRow(snapshot);
        return mask;
    }

    public int peekRecordingInputAt(int offset) {
        if (bk2Movie == null) {
            return -1;
        }
        int targetIndex = currentBk2Index + offset;
        if (targetIndex < 0 || targetIndex >= bk2Movie.getFrameCount()) {
            return -1;
        }
        Bk2FrameInput frameInput = bk2Movie.getFrame(targetIndex);
        int mask = frameInput.p1InputMask();
        if (frameInput.p1ActionMask() != 0) {
            mask |= AbstractPlayableSprite.INPUT_JUMP;
        }
        return mask;
    }

    public int getRecordingFramesRemaining() {
        if (bk2Movie == null) {
            return 0;
        }
        return bk2Movie.getFrameCount() - currentBk2Index;
    }

    public void advanceRecordingCursor(int frameCount) {
        if (frameCount <= 0) {
            return;
        }
        requireMovie();
        int targetIndex = currentBk2Index + frameCount;
        if (targetIndex > bk2Movie.getFrameCount()) {
            throw new IllegalStateException(
                    "BK2 movie exhausted while advancing cursor to index " + targetIndex
                            + " (movie has " + bk2Movie.getFrameCount() + " frames)");
        }
        currentBk2Index = targetIndex;
    }

    private void requireMovie() {
        if (bk2Movie == null) {
            throw new IllegalStateException("No BK2 movie loaded. Call setBk2Movie() first.");
        }
    }

    /**
     * Pause_Game still consumes Start edges on rows whose main level body is
     * suppressed. In particular, the ROM's unpause press is a VBlank/advance
     * row and must clear Game_paused before the following full LevelLoop row.
     */
    private static void applyPauseToggleForSuppressedRow(LogicalInputSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        var gameState = GameServices.gameStateOrNull();
        if (gameState != null) {
            gameState.applyPauseToggle(snapshot.player1().startPressed());
        }
    }

    private LogicalInputSnapshot driverSnapshot(boolean up, boolean down, boolean left, boolean right, boolean jump,
                                                int p2Mask, boolean p2Start, boolean p1Start) {
        int p1DirectionHeld = directionMask(up, down, left, right);
        int p1ActionHeld = jump ? InputActionMasks.ACTION_A : 0;
        int p2DirectionHeld = p2Mask & directionBits();
        int p2ActionHeld = (p2Mask & AbstractPlayableSprite.INPUT_JUMP) != 0
                ? InputActionMasks.ACTION_A
                : 0;
        PlayerInputState previousP1 = previousDriverSnapshot.player1();
        PlayerInputState previousP2 = previousDriverSnapshot.player2();
        PlayerInputState p1 = PlayerInputState.of(
                p1DirectionHeld,
                p1DirectionHeld & ~previousP1.heldMask(),
                p1ActionHeld,
                p1ActionHeld & ~previousP1.actionHeldMask(),
                p1Start,
                p1Start && !previousP1.startHeld());
        PlayerInputState p2 = PlayerInputState.of(
                p2DirectionHeld,
                p2DirectionHeld & ~previousP2.heldMask(),
                p2ActionHeld,
                p2ActionHeld & ~previousP2.actionHeldMask(),
                p2Start,
                p2Start && !previousP2.startHeld());
        return LogicalInputSnapshot.ofPlayers(p1, p2);
    }

    /**
     * ROM {@code Joypad_Read} computes {@code pressed = new & ~stored_held} and only
     * then overwrites {@code stored_held} (s2.asm:1361-1387, sonic.asm:1088-1119). It
     * is reached only from polling V-INT routines such as {@code Vint_Level}
     * (s2.asm:698-701). {@code Vint_Lag}/{@code VintSub0} does not poll
     * (s2.asm:528-543), and identically {@code VBlank_Lag} in S1 (sonic.asm:711-712).
     * So on a lag frame {@code Ctrl_1_Held} is not refreshed, and the next polled frame
     * computes its press edge against the older held byte — the press survives the lag
     * frame rather than being swallowed.
     * <p>
     * The baseline is therefore the last row the engine actually <em>polled</em>, not
     * the immediately preceding BK2 row. A VBLANK_ONLY row is consumed 1:1 by
     * {@link #skipFrameFromRecording()} (the recorder's {@code input} column is the raw
     * BK2 row even on lag rows, and the binder compares it), but it must not become the
     * edge baseline. This is a cursor-independent change: only the baseline moves.
     */
    private Bk2FrameInput lastPolledBk2Input() {
        return lastPolledBk2Input;
    }

    /** Records that {@code index} was polled, so it becomes the next press-edge baseline. */
    private void markBk2RowPolled(int index) {
        if (index >= 0 && index < bk2Movie.getFrameCount()) {
            lastPolledBk2Input = bk2Movie.getFrame(index);
        }
    }

    private static int directionMask(boolean up, boolean down, boolean left, boolean right) {
        int mask = 0;
        if (up) {
            mask |= AbstractPlayableSprite.INPUT_UP;
        }
        if (down) {
            mask |= AbstractPlayableSprite.INPUT_DOWN;
        }
        if (left) {
            mask |= AbstractPlayableSprite.INPUT_LEFT;
        }
        if (right) {
            mask |= AbstractPlayableSprite.INPUT_RIGHT;
        }
        return mask;
    }

    private static int directionBits() {
        return AbstractPlayableSprite.INPUT_UP
                | AbstractPlayableSprite.INPUT_DOWN
                | AbstractPlayableSprite.INPUT_LEFT
                | AbstractPlayableSprite.INPUT_RIGHT;
    }
}
