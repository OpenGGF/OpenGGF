package com.openggf.game.soniccd.special;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.internal.SpecialStageDisplays;
import com.openggf.game.internal.SpecialStageOwnFade;
import com.openggf.game.soniccd.CdDiscWork;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.ResultsScreen;
import com.openggf.game.SpecialStageAccessType;
import com.openggf.game.SpecialStageDebugProvider;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.internal.NativeSpecialStageResultsSetup;
import com.openggf.game.internal.SpecialStageStartInput;
import com.openggf.game.nativemenu.NativeMenuSpecialStage;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdLoadTiming;
import com.openggf.game.soniccd.CdNativeFile;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Sonic CD's special stage on the engine's {@code SPECIAL_STAGE} mode. A stage starts from a
 * {@link CdSpecialStageEntry} (the program-flow owner calls {@link #begin}); a plain
 * {@link #initializeStage(int)} enters stage {@code n} in normal mode with the stones last
 * reported, for development. When it ends, {@link #result()} is the exit contract.
 */
public final class CdSpecialStageProvider implements SpecialStageProvider, NativeMenuSpecialStage, SpecialStageStartInput,
        NativeSpecialStageResultsSetup, SpecialStageDisplays, SpecialStageOwnFade {
    private final Supplier<CdDiscDataSource> disc;
    private CdSpecialStageAssets assets;
    private CdSpecialStageSession session;
    final CdLookHost looks = new CdLookHost(() -> session);
    private HardwareWorkHandle entryLoad;
    /** Draws the program's picture ({@link CdSpecialStageScreen}): planes, HUD, sprites and fades. */
    private final CdProgramScreenRenderer renderer = new CdProgramScreenRenderer();
    private final CdSpecialStageFloorSidesRenderer floorSidesRenderer = new CdSpecialStageFloorSidesRenderer();
    private CdSpecialStageEntry pending;
    private MenuVisit pendingVisit;
    private MenuVisit activeVisit;
    private int timeStones;
    private int held;
    private CdSpecialStageResultsSetup resultsSetup;
    private CdSpecialStageResultsSetup.Admission resultsSetupAdmission;
    private int resultsSetupOrdinal;
    private SpecialStageViewport viewport = SpecialStageViewport.nativeViewport();

    public CdSpecialStageProvider(Supplier<CdDiscDataSource> disc) {
        this.disc = Objects.requireNonNull(disc, "disc");
    }

    @Override public SonicConfiguration displaySetting() { return SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY; }
    @Override public boolean smooth() { return looks.smooth(); }
    @Override public Shown shown() { return looks.shown(); }
    @Override public void displayClock(LongSupplier nanoseconds) { looks.setClock(nanoseconds); }
    @Override public void displayPaused(boolean paused) { looks.paused(paused); }

    private Consumer<CdSpecialStageResult> onEnded = result -> { };
    private boolean reported;
    /** The program flow opened this stage and waits for its result. It knows nothing of one opened with the debug key. */
    private boolean openedByFlow;
    /** The exit contract of the stage that ended last; the engine resets the session before its results. */
    private CdSpecialStageResult ended;

    /** Receives the exit contract once, when a stage that the program flow opened ends (the flow's return). */
    public void onEnded(Consumer<CdSpecialStageResult> listener) {
        this.onEnded = Objects.requireNonNull(listener, "listener");
    }

    /** Primes the next {@link #initializeStage(int)} with the flow's entry, without starting it. */
    public void prepare(CdSpecialStageEntry entry) {
        pending = Objects.requireNonNull(entry, "entry");
    }

    private record MenuVisit(CdSpecialStageEntry entry, GameMode returnMode,
                             Consumer<CdSpecialStageResult> onReturn) { }

    public void prepareMenuStage(CdSpecialStageEntry entry, GameMode returnMode,
                                 Consumer<CdSpecialStageResult> onReturn) {
        pendingVisit = new MenuVisit(Objects.requireNonNull(entry, "entry"),
                Objects.requireNonNull(returnMode, "returnMode"), Objects.requireNonNull(onReturn, "onReturn"));
    }

    @Override public boolean returnsToNativeMenu() { return pendingVisit != null || activeVisit != null; }

    @Override public int nativeMenuStageIndex() { return pendingVisit.entry().stageId(); }

    @Override
    public GameMode finishNativeMenuStage(boolean cleared) {
        MenuVisit visit = activeVisit;
        activeVisit = null;
        visit.onReturn().accept(CdSpecialStageResult.of(session.stage()));
        return visit.returnMode();
    }

    /** The program-flow entry: stage, mode and stones (see {@link CdSpecialStageEntry}). */
    public void begin(CdSpecialStageEntry entry) throws IOException {
        pending = Objects.requireNonNull(entry, "entry");
        initializeStage(entry.stageId());
    }

    @Override
    public void initializeStage(int stageIndex) throws IOException {
        MenuVisit visit = pendingVisit;
        pendingVisit = null;
        if (assets == null) assets = CdSpecialStageAssets.load(Objects.requireNonNull(disc.get(), "Sonic CD disc"));
        openedByFlow = visit == null && pending != null && pending.stageId() == stageIndex;
        CdSpecialStageEntry entry = visit != null ? visit.entry()
                : openedByFlow ? pending
                : CdSpecialStageEntry.normal(stageIndex, timeStones);
        pending = null;
        if (session != null) looks.close(GameServices.graphics());
        session = new CdSpecialStageSession(assets, entry, GameServices.graphics().getProjectionWidth(), looks.poses());
        var runtime = SessionManager.getCurrentGameplayMode();
        if (openedByFlow && runtime != null
                && runtime.hardwareTiming().admissionPolicyFor(HardwareWorkKind.DISC_WORK)
                == HardwareReadinessAdmissionPolicy.RECORDED) {
            // SPCmd_LoadSpecStage (SPX.asm:1468-1494) loads both programs before
            // the first startup fade wait (scddisasm/src/Special Stage/Main.asm:162-166).
            var program = disc.get().assets().entry(CdNativeFile.SPECMAIN);
            entryLoad = runtime.hardwareTiming().submit(
                    CdDiscWork.resolve(program, DiscWorkRole.RUN_MMD).preparedDiscWorkSubmission());
        }
        activeVisit = visit;
        renderer.reset();
        floorSidesRenderer.reset();
        held = 0;
        reported = false;
    }

    @Override public void initialize() throws IOException { initializeStage(session == null ? 0 : session.stage().stageId()); }

    @Override
    public void update() {
        if (session == null) return;
        if (entryLoad != null) {
            var runtime = SessionManager.getCurrentGameplayMode();
            runtime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_PROGRAM_ENTRY);
            if (!runtime.hardwareTiming().isReady(entryLoad)) return;
            runtime.hardwareTiming().claim(entryLoad);
            entryLoad = null;
        }
        looks.before(session);
        try {
            session.frame(held, GameServices.graphics().getProjectionWidth());
        } finally {
            looks.after(session);
        }
        // PlaySubFMSounds: the update's FM requests reach the driver when its output is collected
        // (Main.asm:3233, 2686-2696). They are requested by native FM ID.
        for (CdSpecialSound sound : session.takeSounds()) GameServices.audio().playSfx(sound.fmId());
        if (session.ended() && !reported && activeVisit == null) {
            reported = true;
            ended = result();
            if (openedByFlow) onEnded.accept(ended);
        }
    }

    /**
     * {@code SPCmd_LoadSpecStage} starts the special-stage CD track before the program runs
     * (SPX.asm:1491-1494): the audio lane's {@code SCMD_SPECMUS} command.
     */
    @Override public int getStageMusicId() { return com.openggf.game.soniccd.audio.CdSubCpuAudio.commandId("SCMD_SPECMUS"); }

    /** After it returns, the results track plays once outside Time Attack (SPX.asm:1497-1503): {@code SCMD_RESULTMUS}. */
    @Override public int getResultsMusicId() { return com.openggf.game.soniccd.audio.CdSubCpuAudio.commandId("SCMD_RESULTMUS"); }

    @Override
    public void draw() {
        if (session == null) return;
        if (looks.draw(GameServices.graphics(), session, viewport.logicalWidth())) return;
        if (viewport.logicalWidth() > SpecialStageViewport.NATIVE_WIDTH) {
            var picture = session.wideSprites(viewport.logicalWidth());
            var frame = picture.isEmpty() ? session.screen().frame() : session.screen().frame(picture);
            renderer.drawWideSpecialStage(frame, session.screen().fixedScenery(), () -> floorSidesRenderer.draw(
                    GameServices.graphics(), viewport.innerH32OriginX(), session.displayedFloorSides()));
        } else {
            renderer.drawWideSpecialStage(session.screen().frame(), false, null);
        }
    }

    /** The backdrop is CRAM entry $20 ({@code StageVDPRegs} register 7, scddisasm/src/Special Stage/Main.asm:3503). */
    @Override
    public void setClearColor() {
        if (session != null) renderer.setClearColor(session.screen().frame(), 0x20);
    }

    @Override public void handleInput(int heldButtons, int pressedButtons) { held = heldButtons & 0xFF; }
    @Override public boolean isFinished() { return session != null && session.ended(); }
    @Override
    public void reset() {
        if (session != null) looks.close(GameServices.graphics());
        session = null;
        entryLoad = null;
        activeVisit = null;
        resultsSetup = null;
    }

    @Override
    public boolean ownsStartInput() {
        return session != null && !session.ended() && session.stage().flags().temporary();
    }
    @Override public boolean isEntryPresentationReady() { return entryLoad == null; }
    @Override public boolean isInitialized() { return session != null; }
    @Override public boolean hasSpecialStages() { return true; }
    @Override public SpecialStageAccessType getAccessType() { return SpecialStageAccessType.GIANT_RING; }
    @Override public int getCurrentStage() { return session == null ? 0 : session.stage().stageId(); }

    /** The exit contract once {@link #isFinished()}. */
    public CdSpecialStageResult result() {
        CdSpecialStageResult result = session.result();
        timeStones = result.timeStones();
        return result;
    }

    public CdSpecialStageSession session() { return session; }
    @Override public boolean isEmeraldCollected() { return session != null && session.ended() && session.result().timeStoneWon(); }
    @Override public int getEmeraldIndex() { return isEmeraldCollected() ? getCurrentStage() : -1; }
    @Override public int getRingsCollected() { return session == null ? 0 : session.stage().rings(); }
    @Override public void setEmeraldCollected(boolean collected) { }
    @Override public void setSpecialStageViewport(SpecialStageViewport viewport) { this.viewport = Objects.requireNonNull(viewport); }
    @Override public SpecialStageViewport getSpecialStageViewport() { return viewport; }
    @Override public boolean isSpriteDebugMode() { return false; }
    @Override public void toggleSpriteDebugMode() { }
    @Override public void cyclePlaneDebugMode() { }
    @Override public SpecialStageDebugProvider getDebugProvider() { return null; }
    @Override public boolean isAlignmentTestMode() { return false; }
    @Override public void toggleAlignmentTestMode() { }
    @Override public void adjustAlignmentOffset(int delta) { }
    @Override public void adjustAlignmentSpeed(double delta) { }
    @Override public void toggleAlignmentStepMode() { }
    @Override public void renderAlignmentOverlay(int viewportWidth, int viewportHeight) { }
    @Override public void renderLagCompensationOverlay(int viewportWidth, int viewportHeight) { }
    @Override public void setLagCompensation(double factor) { }

    /**
     * Results for the stage that ended, after the engine reset the session. Score (units of ten), the next
     * extra-life score and lives are the campaign's ({@code score}, {@code nextLifeScore}, {@code lives}).
     */
    @Override
    public ResultsScreen createResultsScreen(int ringsCollected, boolean gotEmerald, int stageIndex, int totalEmeraldCount) {
        CdSpecialStageResult result = session != null && session.ended() ? session.result() : ended;
        // Temporary and Time Attack runs branch past the results screen (Special Stage/Main.asm:239-241).
        if (result != null && !result.showsResults()) return com.openggf.game.NoOpResultsScreen.INSTANCE;
        return prepareResults(result).get();
    }

    @Override
    public int whiteoutPassesPerChannel() {
        // FadeToWhite (Special Stage/Main.asm:2409-2468) services eight passes per channel.
        return returnsToNativeMenu() ? 7 : 8;
    }

    public void installResultsSetupAdmission(CdSpecialStageResultsSetup.Admission admission) {
        if (resultsSetup != null) throw new IllegalStateException("SPMM results setup is already pending");
        resultsSetupAdmission = admission;
        resultsSetupOrdinal = 0;
    }

    @Override
    public boolean prepareResultsSetup() {
        var result = session != null && session.ended() ? session.result() : ended;
        if (result == null || !result.showsResults()) return false;
        if (resultsSetup != null) throw new IllegalStateException("SPMM results setup is already pending");
        try {
            var program = disc.get().residentResultsProgramFingerprint();
            resultsSetup = new CdSpecialStageResultsSetup(resultsSetupOrdinal++,
                    CdSpecialStageResultsSetup.fingerprint(program), prepareResults(result));
            return true;
        } catch (IOException e) {
            throw new UncheckedIOException("Identify resident SPMM results setup", e);
        }
    }

    @Override
    public boolean hasPendingResultsSetup() { return resultsSetup != null; }

    @Override
    public ResultsScreen resumeResultsSetup() {
        var ready = resultsSetup.resume(resultsSetupAdmission);
        if (ready != null) resultsSetup = null;
        return ready;
    }

    private Supplier<ResultsScreen> prepareResults(CdSpecialStageResult result) {
        var game = GameServices.gameStateOrNull();
        var policy = GameServices.module().getGameService(com.openggf.game.internal.ScoreAdditionPolicy.class);
        var cd = policy instanceof com.openggf.game.soniccd.program.CdScorePolicy p ? p : null;
        int nextLife = cd != null ? cd.nextLifeScore() / 10 : 5000;
        int score = game == null ? 0 : game.getScore() / 10;
        int lives = game == null ? 3 : game.getLives();
        var resultsAssets = assets;
        return () -> new CdSpecialStageResults(result, score, nextLife, lives, resultsAssets, tally -> {
                    if (game != null && cd != null) {
                        cd.commitSpecialStageResults(game, tally.score() * 10, tally.nextLifeScore() * 10, tally.lives());
                    }
                });
    }

    @Override public boolean ownsEmeraldReward() { return activeVisit != null; }

    @Override public boolean supportsRewind() { return true; }
    @Override public Optional<RewindSnapshottable<?>> rewindAdapter() {
        return Optional.of(new CdSpecialStageRewindAdapter(this));
    }

    State capture() {
        return new State(session, session == null ? null : session.capture(), pending, timeStones,
                held, reported, ended, entryLoad, looks.contacts());
    }

    void restore(State s) {
        if (session != s.owner()) throw new IllegalStateException("Sonic CD special-stage session changed during rewind");
        if (session != null) session.restore(s.session());
        pending = s.pending();
        timeStones = s.timeStones();
        held = s.held();
        reported = s.reported();
        ended = s.ended();
        entryLoad = s.entryLoad();
        looks.rewind(s.contacts());
        renderer.reset(); // the restored screen re-uploads every tile
        floorSidesRenderer.reset();
    }

    record State(CdSpecialStageSession owner, CdSpecialStageSession.State session,
                 CdSpecialStageEntry pending, int timeStones, int held,
                 boolean reported, CdSpecialStageResult ended, HardwareWorkHandle entryLoad,
                 CdLookPose.History contacts) { }
}
