package com.openggf.game.sonic2;

import com.openggf.control.TouchStageControls;

import com.openggf.audio.GameMusic;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameStateManager;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.session.EngineServices;
import com.openggf.game.GameServices;
import com.openggf.game.ResultsScreen;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.internal.NativeSpecialStageResultsClock;
import com.openggf.game.internal.SpecialStageDisplays;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.SpecialStageAccessType;
import com.openggf.game.SpecialStageDebugCapabilities;
import com.openggf.game.SpecialStageDebugProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import com.openggf.game.sonic2.resources.Sonic2RuntimePlcPublisher;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageResultsScreen;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageIntro;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageConstants;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStagePlayer;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageRewindAdapter;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.DefaultObjectServices;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Sonic 2 special stage provider implementation.
 * Wraps the existing Sonic2SpecialStageManager with the SpecialStageProvider
 * interface.
 *
 * <p>
 * Sonic 2's special stages are accessed via star posts (checkpoints)
 * when the player has 50 or more rings. Each stage awards one of seven
 * Chaos Emeralds upon successful completion.
 */
public class Sonic2SpecialStageProvider implements SpecialStageProvider, TouchStageControls,
        com.openggf.game.internal.NativeSpecialStagePacing, NativeSpecialStageResultsClock, SpecialStageDisplays {
    @Override public Directions touchDirections() { return Directions.HORIZONTAL; }

    @Override public SonicConfiguration displaySetting() { return SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY; }
    @Override public boolean smooth() { return manager.smoothDisplay(); }
    @Override public Shown shown() { return manager.shownDisplay(); }
    @Override public void displayClock(java.util.function.LongSupplier nanoseconds) { manager.setDisplayClock(nanoseconds); }
    @Override public void displayPaused(boolean paused) { manager.displayPaused(paused); }

    private final Sonic2SpecialStageManager manager;
    private SpecialStageViewport viewport = SpecialStageViewport.nativeViewport();
    private boolean resultsPlcSubmitted;
    // Created after the live-stage rewind boundary, immediately before Obj6F.
    private ResultsRings resultsRings;

    private record ResultsRings(int p1, int p2, boolean perfect) {}

    @Override
    public SpecialStageDebugCapabilities debugCapabilities() {
        return new SpecialStageDebugCapabilities(false, false, false, true, true, true, false);
    }

    public Sonic2SpecialStageProvider() {
        this(new Sonic2SpecialStageManager());
    }

    public Sonic2SpecialStageProvider(Sonic2SpecialStageManager manager) {
        this.manager = manager;
        this.manager.setSpecialStageViewport(viewport);
    }

    @Override
    public void setSpecialStageViewport(SpecialStageViewport viewport) {
        this.viewport = Objects.requireNonNull(viewport, "viewport");
        manager.setSpecialStageViewport(viewport);
    }

    @Override
    public SpecialStageViewport getSpecialStageViewport() {
        return viewport;
    }

    /**
     * Sonic 2's special-stage entry opens with {@code Pal_FadeToWhite}, which
     * sets {@code VintID_Fade} and waits for a V-int on each of its 22 {@code dbf}
     * iterations (docs/s2disasm/s2.asm:3571-3581, called from {@code SpecialStage}
     * at s2.asm:6547). Those rows run {@code Vint_Fade}
     * (docs/s2disasm/s2.asm:1068-1070 -- {@code Do_ControllerPal}, the H-int
     * counter reload and {@code ProcessDPLC}), which never reaches
     * {@code ProcessDMAQueue}; the stage's own {@code VintID_S2SS} is not
     * installed until after the entry load, at s2.asm:6642. So the fade rows are
     * palette-fade rows, not special-stage rows, and a transfer still queued on
     * entry survives them.
     *
     * <p>{@code Pal_FadeFromWhite} (s2.asm:3477, called at s2.asm:6672) uses the
     * same handler, but the engine already routes that window through the shared
     * fade lifecycle, which claims the phase itself.</p>
     */
    @Override
    public PlcLifecyclePhase specialStagePlcLifecyclePhase() {
        Sonic2SpecialStageIntro intro = manager != null ? manager.getIntro() : null;
        if (intro != null && intro.getCurrentPhase() == Sonic2SpecialStageIntro.Phase.PRE_ROLL) {
            return PlcLifecyclePhase.PALETTE_FADE;
        }
        // SpecialStage restores SR=$2300 before its synchronous loaders
        // (s2.asm:6613), but Vint_routine remains zero until :6644. Those
        // interrupts take Vint_Lag, which services no DPLC/DMA queue.
        if (intro != null && intro.getCurrentPhase() == Sonic2SpecialStageIntro.Phase.ROM_STARTUP
                && manager.getLiveEntryLoadHoldFrames() > 0) {
            return PlcLifecyclePhase.LAG;
        }
        return PlcLifecyclePhase.SPECIAL_STAGE;
    }

    @Override
    public int getTransitionSfxId() {
        return Sonic2Sfx.SPECIAL_STAGE_ENTRY.id;
    }

    @Override
    public GameMusic getStageMusic() {
        return GameMusic.SPECIAL_STAGE;
    }

    @Override
    public GameMusic getResultsMusic() {
        return GameMusic.ACT_CLEAR;
    }

    @Override
    public boolean hasSpecialStages() {
        return true;
    }

    @Override
    public int consumeStageIndexForEntry(GameStateManager gameState) {
        // SpecialStage (s2.asm:6537-6541) reuses the same stage after a loss.
        return gameState.getCurrentSpecialStageIndex();
    }

    @Override
    public void publishEmeraldReward(GameStateManager gameState, int stageIndex, EmeraldRewardKind rewardKind) {
        // Only Obj59's successful exit advances Current_Special_Stage
        // alongside the award (loc_36172, s2.asm:72583-72594).
        SpecialStageProvider.super.publishEmeraldReward(gameState, stageIndex, rewardKind);
        if (stageIndex == gameState.getCurrentSpecialStageIndex()) {
            gameState.consumeCurrentSpecialStageIndexAndAdvance();
        }
    }

    @Override public com.openggf.game.internal.NativeSpecialStagePacing.State pacingState() { return manager.pacingState(); }
    @Override public com.openggf.game.internal.NativeSpecialStagePacingOwner pacingOwner() { return manager.pacingOwner(); }

    @Override
    public boolean supportsRewind() {
        return true;
    }

    @Override
    public Optional<RewindSnapshottable<?>> rewindAdapter() {
        return Optional.of(com.openggf.game.internal.NativeSpecialStagePacingRewind.wrap(
                new Sonic2SpecialStageRewindAdapter(manager,
                        () -> resultsPlcSubmitted, submitted -> resultsPlcSubmitted = submitted), manager.pacingOwner()));
    }

    @Override
    public SpecialStageAccessType getAccessType() {
        return SpecialStageAccessType.STARPOST;
    }

    @Override
    public void initializeStage(int stageIndex) throws IOException {
        initializeStage(stageIndex, SpecialStageStartupPolicy.FAST);
    }

    /**
     * Steps the native fade and startup waits under both policies. Ordinary
     * play also spends the synchronous load span before the first
     * {@code VintID_S2SS} wait ({@code SpecialStage}, s2.asm:6557-6645).
     * Recorded playback owns those load rows through its timing port and must
     * not receive a second hold from the provider.
     */
    @Override
    public void initializeStage(int stageIndex, SpecialStageStartupPolicy policy) throws IOException {
        Objects.requireNonNull(policy, "policy");
        resultsRings = null;
        manager.reset();
        manager.initialize(stageIndex);
        if (policy == SpecialStageStartupPolicy.FAST) {
            manager.armLiveEntryLoadHold();
        }
    }

    @Override
    public boolean isEntryFadeToWhiteActive() {
        return manager.isEntryFadeToWhiteActive();
    }

    @Override
    public void onEnterResults() {
        if (resultsPlcSubmitted) return;
        // The final Pal_FadeToWhite wait still owns its V-int. The results
        // load clears the DMA queue on the following iteration (s2.asm:6759-6761).
        var art = GameServices.dynamicArtLifecycleOrNull();
        if (art != null) {
            art.schedulePlayerDmaDiscardForNextIteration();
        }
        try {
            Sonic2PlcService plcService = GameServices.module().getGameService(Sonic2PlcService.class);
            if (plcService != null) {
                if (ObjectArtOverlayProvider.owner(GameServices.module().getObjectArtProvider())
                        instanceof Sonic2ObjectArtProvider artProvider
                        && GameServices.levelOrNull() != null) {
                    Sonic2RuntimePlcPublisher.transact(artProvider, plcService,
                            GameServices.levelOrNull()::refreshObjectArtPatterns,
                            Sonic2PlcService.replaceOperation(0));
                } else {
                    plcService.transact(Sonic2PlcService.replaceOperation(0));
                }
            }
            resultsPlcSubmitted = true;
        } catch (Exception ignored) {
            // Results rendering also has standalone construction paths.
        }
    }

    @Override
    public void resetForResults() {
        // Read the ring words and Perfect_rings_flag before reset discards the stage.
        // The stage rewind snapshot already owns both inputs to the flag.
        var rings = new ResultsRings(
                manager.getRingsCollected(Sonic2SpecialStagePlayer.PlayerType.SONIC),
                manager.getRingsCollected(Sonic2SpecialStagePlayer.PlayerType.TAILS),
                manager.hasPerfectRingCount());
        reset();
        resultsRings = rings;
        resultsPlcSubmitted = false;
        onEnterResults();
    }

    @Override
    public boolean awaitsResultsEntryVblank() {
        // Opt in to the existing results clock for the VintID_Level loop
        // (SpecialStage, s2.asm:6797-6805). The S1 finish-loop wait is separate.
        return false;
    }

    @Override
    public boolean isEntryPresentationReady() {
        return manager.isEntryPresentationReady();
    }

    @Override
    public int getCurrentStage() {
        return manager.getCurrentStage();
    }

    @Override
    public boolean isEmeraldCollected() {
        return manager.hasEmeraldCollected();
    }

    @Override
    public int getEmeraldIndex() {
        return isEmeraldCollected() ? getCurrentStage() : -1;
    }

    @Override
    public int getRingsCollected() {
        return manager.getRingsCollected();
    }

    @Override
    public void setEmeraldCollected(boolean collected) {
        manager.setEmeraldCollected(collected);
    }

    @Override
    public int getDebugCompletionRingCount(int stageIndex) {
        var loader = manager.getDataLoader();
        if (loader == null || stageIndex < 0 || stageIndex >= Sonic2SpecialStageConstants.SPECIAL_STAGE_COUNT) {
            return 100;
        }
        // SSStartNewAct (s2.asm:10132-10149) selects by roster. The emerald gate
        // is quarter 2. The fourth entry in each row is unused (s2.asm:10187-10211).
        boolean team = manager.getSonicPlayer() != null && manager.getTailsPlayer() != null;
        try {
            return loader.getRingRequirement(stageIndex, 2, team);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Cannot read the emerald ring requirement", e);
        }
    }

    // ==================== Debug Methods ====================

    @Override
    public boolean isSpriteDebugMode() {
        return manager.isSpriteDebugMode();
    }

    @Override
    public void toggleSpriteDebugMode() {
        manager.toggleSpriteDebugMode();
    }

    @Override
    public void cyclePlaneDebugMode() {
        manager.cyclePlaneDebugMode();
    }

    @Override
    public SpecialStageDebugProvider getDebugProvider() {
        return manager.getDebugProvider();
    }

    // ==================== Alignment Test Methods ====================

    @Override
    public boolean isAlignmentTestMode() {
        return manager.isAlignmentTestMode();
    }

    @Override
    public void toggleAlignmentTestMode() {
        manager.toggleAlignmentTestMode();
    }

    @Override
    public void adjustAlignmentOffset(int delta) {
        manager.adjustAlignmentOffset(delta);
    }

    @Override
    public void adjustAlignmentSpeed(double delta) {
        manager.adjustAlignmentSpeed(delta);
    }

    @Override
    public void toggleAlignmentStepMode() {
        manager.toggleAlignmentStepMode();
    }

    @Override
    public void renderAlignmentOverlay(int viewportWidth, int viewportHeight) {
        manager.renderAlignmentOverlay(viewportWidth, viewportHeight);
    }

    // ==================== Lag Compensation Methods ====================

    @Override
    public void renderLagCompensationOverlay(int viewportWidth, int viewportHeight) {
        // Compatibility no-op: S2 exposes no live pacing diagnostic.
    }

    @Override
    public boolean isLagCompensationDisplayEnabled() {
        return false;
    }

    @Override
    public void toggleLagCompensationDisplay() {
        // Compatibility no-op: the capability is not advertised.
    }

    @Override
    public void setLagCompensation(double factor) {
        manager.setLagCompensation(factor);
    }

    // ==================== Results Screen ====================

    @Override
    public ResultsScreen createResultsScreen(int ringsCollected, boolean gotEmerald,
                                             int stageIndex, int totalEmeraldCount) {
        var gameplayMode = SessionManager.getCurrentGameplayMode();
        if (gameplayMode == null) {
            throw new IllegalStateException("Special-stage results screen requires an active GameplayModeContext");
        }
        DefaultObjectServices services = new DefaultObjectServices(
                gameplayMode, EngineServices.current());
        // Standalone callers may create a card without a live-stage handoff.
        ResultsRings rings = resultsRings != null ? resultsRings : new ResultsRings(ringsCollected, 0, false);
        return ResultsScreen.withBeforeUpdate(ObjectConstructionContext.construct(services,
                () -> new Sonic2SpecialStageResultsScreen(
                        rings.p1(), rings.p2(), gotEmerald, rings.perfect(), stageIndex, totalEmeraldCount, services)),
                this::onEnterResults);
    }

    // ==================== MiniGameProvider Methods ====================

    @Override
    public void initialize() throws IOException {
        // No-op: Use initializeStage(int) instead
    }

    @Override
    public void update() {
        manager.update();
    }

    @Override
    public void draw() {
        manager.draw();
    }

    @Override
    public void handleInput(int heldButtons, int pressedButtons) {
        manager.handleInput(heldButtons, pressedButtons);
    }

    @Override
    public void handlePlayer2Input(int heldButtons, int logicalButtons) {
        manager.handlePlayer2Input(heldButtons, logicalButtons);
    }

    /** Binds physical input to the recurring pass that the next update executes. */
    @Override
    public void bindPendingRecurringPassInput(
            int p1Held, int p1Pressed, int p2Held, int p2Logical) {
        manager.bindPendingRecurringPassInput(p1Held, p1Pressed, p2Held, p2Logical);
    }

    @Override
    public boolean isFinished() {
        return manager.isFinished();
    }

    @Override
    public void reset() {
        resultsRings = null;
        manager.reset();
    }

    @Override
    public boolean isInitialized() {
        return manager.isInitialized();
    }

    /**
     * Gets the underlying manager for advanced functionality.
     * Used by Engine/GameLoop for debug overlays and other features.
     *
     * @return the Sonic2SpecialStageManager instance
     */
    public Sonic2SpecialStageManager getManager() {
        return manager;
    }
}
