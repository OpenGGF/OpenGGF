package com.openggf.game.sonic3k.specialstage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.TouchStageControls;
import com.openggf.game.internal.SpecialStageDisplays;

import com.openggf.audio.GameMusic;
import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.ResultsScreen;
import com.openggf.game.internal.SpecialStageResultsEntry;
import com.openggf.game.SpecialStageAccessType;
import com.openggf.game.SpecialStageDebugCapabilities;
import com.openggf.game.SpecialStageDebugProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;

import java.io.IOException;
import java.util.Optional;

/**
 * Sonic 3&K special stage provider implementation.
 * Wraps {@link Sonic3kSpecialStageManager} with the {@link SpecialStageProvider}
 * interface, following the same pattern as {@code Sonic2SpecialStageProvider}.
 * <p>
 * S3K special stages are accessed via giant rings hidden in levels.
 * Each stage awards one of seven Chaos Emeralds upon successful completion.
 */
public class Sonic3kSpecialStageProvider implements SpecialStageProvider, SpecialStageDisplays, TouchStageControls, com.openggf.game.internal.NativeSpecialStagePacing, SpecialStageResultsEntry, S3kSpecialStageWorldAccess.ContextualResults,
        com.openggf.game.internal.NativeSpecialStageStartup,
        com.openggf.game.internal.NativeSpecialStageResultsClock,
        com.openggf.game.nativemenu.NativeMenuSpecialStage, com.openggf.game.internal.SpecialStageEntryWhiteOut {
    @Override public SonicConfiguration displaySetting() { return SonicConfiguration.S3K_SPECIAL_STAGE_DISPLAY; }
    @Override public boolean smooth() { return manager.looks().smooth(); }
    @Override public Shown shown() { return manager.looks().shown(); }
    @Override public void displayClock(java.util.function.LongSupplier nanoseconds) { manager.looks().setClock(nanoseconds); }
    @Override public void displayPaused(boolean paused) { manager.looks().paused(paused); }

    @Override public Directions touchDirections() { return Directions.FORWARD_AND_HORIZONTAL; }

    private final Sonic3kSpecialStageManager manager;

    /** Receives a Blue Spheres stage's outcome: cleared, and {@code Special_stage_rings_left}. */
    public interface BlueSpheresReturn {
        com.openggf.game.GameMode finished(boolean cleared, int ringsLeft);
    }

    private record BlueSpheresEntry(com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresStage stage,
                                    com.openggf.game.PlayerCharacter character, BlueSpheresReturn onReturn) { }

    // Armed by the Blue Spheres screen; consumed by the next stage start and
    // retained until that stage hands control back.
    private BlueSpheresEntry blueSpheres;
    private SpecialStageViewport viewport = SpecialStageViewport.nativeViewport();

    // Results entry clears the stage manager before constructing its screen. The
    // ROM retains Special_stage_rings_left across that boundary. This latch lives
    // only through the non-rewindable results entry and is cleared on ordinary reset.
    private int resultsRingsRemaining = -1;

    public Sonic3kSpecialStageProvider() {
        this(new Sonic3kSpecialStageManager());
    }

    public Sonic3kSpecialStageProvider(Sonic3kSpecialStageManager manager) {
        this.manager = manager;
        this.manager.setSpecialStageViewport(viewport);
    }

    @Override
    public void setSpecialStageViewport(SpecialStageViewport viewport) {
        this.viewport = java.util.Objects.requireNonNull(viewport, "viewport");
        manager.setSpecialStageViewport(viewport);
    }

    @Override
    public SpecialStageViewport getSpecialStageViewport() {
        return viewport;
    }

    @Override
    public boolean awaitsResultsEntryVblank() {
        // loc_84C2 (sonic3k.asm:10773-10780) and loc_853E (sonic3k.asm:10809-10813)
        // both wait before Process_Sprites. The results loop continues this
        // clock at loc_2E24C (sonic3k.asm:63243-63256).
        // NativeSpecialStageStartup owns the masked setup and first wait
        // separately. Neither goes through the ordinary stage scan.
        return true;
    }

    @Override
    public boolean hasCompletedResultsEntryFade() {
        // loc_853E already calls Pal_ToWhite throughout its sixty-frame exit.
        return manager.isFinished();
    }

    /**
     * The results object only writes {@code Game_mode = $C} (sonic3k.asm loc_2E5B8/loc_2E5EC);
     * {@code Level} then fades to black ({@code loc_5FF6}) with no exit SFX.
     */
    @Override
    public boolean resultsExitFadesToWhite() {
        return false;
    }

    @Override
    public SpecialStageDebugCapabilities debugCapabilities() {
        // X/Z stage and layout navigation are live manager operations. The
        // manager's sprite flag has no viewer and the remaining diagnostics
        // are not implemented, so those keys are intentionally unavailable.
        return new SpecialStageDebugCapabilities(false, true, true, false, false, false, false);
    }

    @Override
    public int consumeStageIndexForEntry(GameStateManager gameState) {
        return gameState.consumeCurrentSpecialStageIndexAndAdvanceSkippingCollected(false);
    }

    @Override
    public int getTransitionSfxId() {
        // Obj_SSEntryFlash plays sfx_EnterSS at SSEntryFlash_GoSS for both
        // ordinary and sanctuary routes. Returning it here would double-play it.
        return -1;
    }

    @Override
    public GameMusic getStageMusic() {
        return GameMusic.SPECIAL_STAGE;
    }

    @Override
    public int getResultsMusicId() {
        // Return -1: S3K results screen plays music internally at the ROM-accurate
        // frame (71 frames into the 360-frame pre-tally wait, when countdown == 289).
        // Returning a music ID here would cause GameLoop to double-play it immediately.
        return -1;
    }

    @Override
    public boolean hasSpecialStages() {
        return true;
    }

    @Override public com.openggf.game.internal.NativeSpecialStagePacing.State pacingState() { return manager.pacingState(); }
    @Override public com.openggf.game.internal.NativeSpecialStagePacingOwner pacingOwner() { return manager.pacingOwner(); }

    @Override
    public boolean supportsRewind() {
        return !manager.hasRepresentedStartup();
    }

    @Override
    public Optional<RewindSnapshottable<?>> rewindAdapter() {
        return Optional.of(com.openggf.game.internal.NativeSpecialStagePacingRewind.wrap(
                new Sonic3kSpecialStageRewindAdapter(manager), manager.pacingOwner()));
    }

    @Override
    public SpecialStageAccessType getAccessType() {
        return SpecialStageAccessType.GIANT_RING;
    }

    @Override
    public void initializeStage(int stageIndex) throws IOException {
        initializeStage(stageIndex, SpecialStageStartupPolicy.FAST);
    }

    /**
     * The ROM opens {@code SpecialStage} with a blocking 22-frame
     * {@code Pal_FadeToWhite} (sonic3k.asm:10627, routine at 5232-5242) before
     * any special-stage state exists. That fade is visible (it runs over the
     * level's last frame), so both policies leave the hold armed and step it
     * frame by frame; the presentation controller reveals the stage once
     * {@link #isEntryPresentationReady()} reports the fade has elapsed. The
     * masked-interrupt load that follows has no live approximation yet.
     */
    @Override
    public void initializeStage(int stageIndex, SpecialStageStartupPolicy policy)
            throws IOException {
        java.util.Objects.requireNonNull(policy, "policy");
        resultsRingsRemaining = -1;
        manager.reset();
        if (blueSpheres != null) {
            manager.initializeBlueSpheres(blueSpheres.stage(), blueSpheres.character());
            return;
        }
        manager.initialize(stageIndex);
    }

    /**
     * Arms the next stage start as a Blue Spheres stage. The screen that arms it
     * stays open and is resumed through {@code onReturn}.
     */
    public void armBlueSpheres(com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresStage stage,
                               com.openggf.game.PlayerCharacter character, BlueSpheresReturn onReturn) {
        blueSpheres = new BlueSpheresEntry(java.util.Objects.requireNonNull(stage, "stage"),
                java.util.Objects.requireNonNull(character, "character"),
                java.util.Objects.requireNonNull(onReturn, "onReturn"));
    }

    /** Drops an armed or running Blue Spheres route (the visit closed). */
    public void disarmBlueSpheres() {
        blueSpheres = null;
    }

    @Override
    public boolean returnsToNativeMenu() {
        return blueSpheres != null;
    }

    @Override
    public com.openggf.game.GameMode finishNativeMenuStage(boolean cleared) {
        BlueSpheresEntry entry = java.util.Objects.requireNonNull(blueSpheres, "no native stage is running");
        int ringsLeft = manager.getRingsLeft();
        disarmBlueSpheres();
        return entry.onReturn().finished(cleared, ringsLeft);
    }

    @Override
    public void completeEntryWhiteOut() {
        manager.completeEntryWhiteOut();
    }

    @Override
    public boolean isEntryPresentationReady() {
        return manager.isEntryPresentationReady();
    }

    @Override
    public void installSpecialStageStartupAdmission(
            com.openggf.game.internal.NativeLevelLoadPhaseAdmission admission) {
        manager.installSpecialStageStartupAdmission(admission);
    }

    @Override
    public Phase startupPhase() {
        return manager.startupPhase();
    }

    @Override
    public void continueMaskedSetup() {
        manager.continueMaskedSetup();
    }

    @Override
    public boolean completeFirstWait() {
        return manager.completeFirstWait();
    }

    @Override
    public boolean isEntryFadeToWhiteActive() {
        return manager.isEntryFadeToWhiteActive();
    }

    private PlayerCharacter titleDemoCharacter;

    public void armTitleDemo(PlayerCharacter character) { titleDemoCharacter = character; }

    public boolean titleDemoMainLoopReady() { return manager.titleDemoMainLoopReady(); }

    @Override
    public void initializeStage(int stageIndex,
                                com.openggf.game.SpecialStageStartupPolicy policy,
                                EmeraldRewardKind rewardKind) throws IOException {
        java.util.Objects.requireNonNull(policy, "policy");
        java.util.Objects.requireNonNull(rewardKind, "rewardKind");
        resultsRingsRemaining = -1;
        manager.reset();
        if (blueSpheres != null) {
            manager.initializeBlueSpheres(blueSpheres.stage(), blueSpheres.character());
            return;
        }
        PlayerCharacter demo = titleDemoCharacter;
        titleDemoCharacter = null;
        manager.initialize(stageIndex, rewardKind, demo);
    }

    @Override
    public boolean ownsEmeraldReward() {
        return true;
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
        // S3K special stages don't have checkpoint ring requirements
        // like S2. Return a nominal value for debug purposes.
        return 50;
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
        manager.renderLagCompensationOverlay(viewportWidth, viewportHeight);
    }

    @Override
    public void setLagCompensation(double factor) {
        manager.setLagCompensation(factor);
    }

    // ==================== Results Screen ====================

    @Override
    public ResultsScreen createResultsScreen(int ringsCollected, boolean gotEmerald,
                                             int stageIndex, int totalEmeraldCount) {
        throw new IllegalStateException("S3K special-stage results require an explicit gameplay context");
    }

    @Override
    public ResultsScreen createResultsScreenInWorld(int ringsCollected, boolean gotEmerald,
            int stageIndex, int totalEmeraldCount, com.openggf.game.session.GameplayModeContext context) {
        var world = java.util.Objects.requireNonNull(context, "gameplay context").getWorldSession();
        // ROM SpecialStage_Results copies Current_zone_and_act into
        // Special_stage_zone_and_act, so the reveal branch at loc_2E540 tests the zone the
        // Big Ring was collected in — still the loaded level at this point.
        boolean skSideOrigin = Sonic3kZoneIds.isSkSideZone(world.getCurrentZone());
        var character = manager.getPlayerCharacter();
        boolean superEmeraldMode = manager.isSuperEmeraldMode();
        int ringsRemaining = resultsRingsRemaining;
        try {
            var rom = world.getDataSource().rom().orElseThrow(
                    () -> new IOException("Special-stage results world ROM is unavailable"));
            return new S3kSpecialStageResultsPreparation(rom, character,
                    S3kRuntimeArtCoordinator.from(context.runtimeArtCoordinator()).moduleQueue(),
                    com.openggf.game.session.WorldPlcLifecycleAccess.require(world,
                            Sonic3kLevelTitlePlcService.class),
                    () -> new S3kSpecialStageResultsScreen(
                            ringsCollected, gotEmerald, ringsRemaining, stageIndex, totalEmeraldCount,
                            character, superEmeraldMode, skSideOrigin));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to prepare special-stage results resources", exception);
        }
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

    @Override
    public boolean isFinished() {
        return manager.isFinished();
    }

    @Override
    public void reset() {
        resultsRingsRemaining = -1;
        manager.reset();
    }

    @Override
    public void resetForResults() {
        resultsRingsRemaining = manager.getRingsLeft();
        manager.reset();
        onEnterResults();
    }

    @Override
    public boolean isInitialized() {
        return manager.isInitialized();
    }

    /**
     * Gets the underlying manager for advanced functionality.
     *
     * @return the Sonic3kSpecialStageManager instance
     */
    public Sonic3kSpecialStageManager getManager() {
        return manager;
    }

    @Override
    public void debugNextStage() {
        manager.debugNextStage();
    }

    @Override
    public void debugToggleLayoutSet() {
        manager.debugToggleLayoutSet();
    }
}
