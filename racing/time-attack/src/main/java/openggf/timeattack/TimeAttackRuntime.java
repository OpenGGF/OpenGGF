package openggf.timeattack;

import openggf.timeattack.ghost.GhostCaptureBuffer;
import com.openggf.net.ghost.GhostFrame;
import openggf.timeattack.ghost.GhostHeader;
import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostPlaybackCursor;
import openggf.timeattack.ghost.GhostRecording;
import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.game.session.GameplayRunPolicy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Solo time-attack orchestrator (main spec §3/§6.1). All timing decisions live
 * in TimeAttackAttempt; this class samples live state, feeds the attempt,
 * captures the ghost, plays back opponents, and persists new bests.
 */
public final class TimeAttackRuntime implements RunHost {
    private final Logger LOGGER = Logger.getLogger(TimeAttackRuntime.class.getName());

    /** Per-frame partner of a multiplayer round: drains the network and may hold the run. */
    public interface FrameCompanion {
        /** Called every level frame before the step; false holds the run (countdown). */
        boolean admit(RunInput input);

        /** Called after every executed step. */
        void afterStep();

        /** Adds the companion's room state to the runtime's local race snapshot. */
        default CompetitionHudState competitionHud(CompetitionHudState local) { return local; }

        /** The run's level is loaded (launch or retry). */
        default void levelReady(RunLevelStart start) {
        }

        /**
         * Draws the companion's presentation after the solo HUD.
         *
         * @param levelWidth   the act's width in pixels from the last level start (0 when unknown)
         * @param localCentreX the local player's centre X after the latest step, or -1 before one
         */
        default void drawOverlay(com.openggf.mods.ui.LevelOverlayCanvas canvas, int levelWidth,
                                 int localCentreX) {
        }

        /**
         * Asked when the act is complete and the run would return to its host: true restarts the
         * act as a fresh attempt instead (a round window that is still open).
         */
        default boolean continueAfterActCompletion() {
            return false;
        }

        /** Whether the retry key may restart the act now; false ignores it (a closed window). */
        default boolean mayRetry() {
            return true;
        }

        /** A chat shortcut handled this tick; the same edge must not restart the act. */
        default boolean consumesRetryKey() { return false; }
        default void openRaceChat() { }

        /** The companion's own countdown digit now on screen (a round's start), or 0 for none. */
        default int countdownDigit() {
            return 0;
        }
    }

    /** Multiplayer bridge for spawn-anchored attempt lifecycle and frame streaming. */
    public interface AttemptListener {
        void onAttemptBegan(int attemptOrdinal);

        void onFrameSampled(int attemptOrdinal, GhostFrame frame);

        void onAttemptFinished(int attemptOrdinal, int timeFrames,
                               int firstInputFrame, int finishFrame,
                               byte[] inputRecordingSha256,
                               AttemptInputRecording recording);

        void onAttemptVoided(int attemptOrdinal);
        default void onAttemptVoided(int attemptOrdinal, String reason) { onAttemptVoided(attemptOrdinal); }
        default void onCheckpoint(int attemptOrdinal, int frame, int progress, int x, int y) { }
        default void onTeleportRequest(int attemptOrdinal, int frame) { }
        default void onTeleportOutcome(long swapId, int frame, String outcome) { }
    }

    private int reportedCheckpointAttempt = Integer.MIN_VALUE, reportedCheckpoint = -1;
    private final GhostStore store;
    private final java.nio.file.Path identityDir;
    private final java.util.function.BooleanSupplier launchBlocked;
    private com.openggf.net.identity.PlayerIdentity identity;
    private TimeAttackLaunchRequest launch;
    private TimeAttackAttempt attempt;
    private com.openggf.game.arena.TrackGeometry geometry = com.openggf.game.arena.TrackGeometry.ACT;
    private com.openggf.game.arena.RaceClock raceClock = com.openggf.game.arena.RaceClock.ACT;
    private int localCentreY;
    private int localProgressOrdinal;
    public double progressEstimate() {
        return RaceProgressEstimate.progress(localProgressOrdinal, localCentreX, levelWidth,
                geometry.wrapWidthPx(), geometry.lapLineX());
    }
    public double progressEstimate(int ordinal, int x) {
        return RaceProgressEstimate.progress(ordinal, x, levelWidth, geometry.wrapWidthPx(), geometry.lapLineX());
    }
    private openggf.timeattack.mp.RaceLobbyScreen.RaceMenu liveRaceMenu;
    private com.openggf.mods.ModMessages messages;

    public void setMessages(com.openggf.mods.ModMessages messages) {
        this.messages = messages;
    }
    private CompetitionHudState.SwapNotice swapNotice = CompetitionHudState.SwapNotice.none();
    private final java.util.Map<Long, String> swapPartners = new java.util.HashMap<>();
    private final java.util.Set<Long> queuedSwaps = new java.util.HashSet<>();
    private final java.util.Set<Long> expiredSwaps = new java.util.HashSet<>();
    private final java.util.Set<Long> refusedSwaps = new java.util.HashSet<>();
    public void queueRefusedSwap(long id) {
        if (queueSwap(new com.openggf.game.arena.RaceEvent.SwapFallback(id), "")) refusedSwaps.add(id);
    }
    public void queueExpiredSwap(long id) {
        if (queueSwap(new com.openggf.game.arena.RaceEvent.SwapFallback(id), "")) expiredSwaps.add(id);
    }
    public boolean queueSwap(com.openggf.game.arena.RaceEvent event, String partner) {
        if (!competition() || !launch.swapEnabled() || !isAttemptActive() || handle == null) return false;
        long id = event instanceof com.openggf.game.arena.RaceEvent.SwapApply a ? a.swapId()
                : ((com.openggf.game.arena.RaceEvent.SwapFallback)event).swapId();
        if (id != 0 && !queuedSwaps.add(id)) return false;
        swapPartners.put(id, partner);
        handle.queueRaceEvent(event);
        return true;
    }
    public boolean competition() { return launch != null && launch.competition(); }
    /** The launch races an arena (a room's, or a solo arena: design D19, Time Attack v2). */
    public boolean arena() { return launch != null && launch.arena(); }
    /** A solo arena race: saves bests and restarts by relaunching (arena runs cannot retry in place). */
    private boolean soloArena() { return arena() && !competition(); }
    public int nextStepIndex() { return inputRecording == null ? 0 : inputRecording.frameCount(); }
    public int[] lapFrames() { return attempt == null ? new int[0] : attempt.lapFrames(); }
    public int[] splitFrames() { return attempt == null ? new int[0] : attempt.splitFrames(); }

    private AttemptInputRecording inputRecording;
    private int admittedPresses;
    private final GhostCaptureBuffer capture = new GhostCaptureBuffer();
    private final List<GhostPlaybackCursor> opponents = new ArrayList<>();
    private final List<GhostRecording> opponentRecordings = new ArrayList<>();
    private GhostRecording bestGhost;
    private boolean tainted;
    private boolean newBest;
    private String saveNotice="";
    private boolean retryRequested;
    /**
     * A solo arena asked to restart: the run leaves and the scene launches the same request again
     * (hosted arena runs have no in-place retry). Survives {@link #deactivate()}.
     */
    private boolean relaunchRequested;
    /** Level frames a finished solo arena still shows its result before the run leaves. */
    private int finishLingerFrames;
    /** The latest run finished its attempt before ending; survives {@link #deactivate()}. */
    private boolean lastRunFinished;
    /** Frames a finished solo arena keeps its finish strip on screen before returning to the menu. */
    public static final int ARENA_FINISH_LINGER_FRAMES = 3 * 60;
    private RunHandle handle;
    private java.util.function.IntSupplier retryKey;
    private FrameCompanion companion;
    private AttemptListener attemptListener;
    private int attemptOrdinal;
    private Supplier<List<GhostPose>> extraGhostSupplier;
    private int levelWidth;
    private int localCentreX = -1;
    /** Level frames the post-death countdown still holds the run for; 0 when none is running. */
    private int restartCountdownFrames;
    /**
     * A death restart's lead-in: its steps run with the player's input held until the reloaded
     * level is visible (its spawn step has run and it has finished fading its palette in);
     * the countdown follows.
     */
    private boolean restartLeadIn;
    private int leadInSteps;
    /** The step just admitted runs with the player's input held (the lead-in). */
    private boolean holdInputThisStep;
    private boolean pendingRespawnReset;
    /**
     * Frames sampled before the player had control, and any queued behind them, waiting for
     * the attempt listener. A room's {@code AttemptStart} goes out with the first frame, so it
     * and the host's pacing clock start when control returns; the backlog then drains inside
     * the host's stream rate limits ({@link #STREAM_RELEASE_BURST},
     * {@link #STREAM_CATCH_UP_INTERVAL}).
     */
    private final java.util.ArrayDeque<GhostFrame> pendingFrames = new java.util.ArrayDeque<>();
    private boolean holdingFrames;
    private int catchUpCounter;
    private final CountdownCues countdownCues = new CountdownCues();
    /** The local player was in their hurt state after the latest step (the progress bar flashes them). */
    private boolean localHurt;
    private java.util.function.BiFunction<String, String, com.openggf.net.identity.PlayerAppearance> lookSource =
            (gameId, character) -> com.openggf.net.identity.PlayerAppearance.STOCK;

    public TimeAttackRuntime(GhostStore store, java.nio.file.Path identityDir,
                             java.util.function.BooleanSupplier launchBlocked) {
        this.store = store;
        this.identityDir = identityDir;
        this.launchBlocked = launchBlocked;
    }

    public void armForLaunch(TimeAttackLaunchRequest request) {
        if (launchBlocked.getAsBoolean()) {
            LOGGER.warning("Time attack refused: trace/test/playback-debug mode is active");
            return;
        }
        this.launch = request;
        this.attemptOrdinal = 0;
        if (identity == null) {
            try {
                identity = com.openggf.net.identity.PlayerIdentity.loadOrCreate(identityDir);
                LOGGER.info("Time attack identity " + identity.fingerprint());
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Player identity unavailable; continuing without", e);
            }
        }
    }

    public boolean isActive() { return launch != null; }
    public boolean isAttemptRunning() {
        return attempt != null && attempt.phase() == TimeAttackAttempt.Phase.RUNNING;
    }

    public boolean isAttemptFinished() {
        return attempt != null && attempt.phase() == TimeAttackAttempt.Phase.FINISHED;
    }

    /** ARMED or RUNNING; spawn-idle attempts are already visible on the wire. */
    public boolean isAttemptActive() {
        return attempt != null && (attempt.phase() == TimeAttackAttempt.Phase.ARMED
                || attempt.phase() == TimeAttackAttempt.Phase.RUNNING);
    }

    public void setAttemptListener(AttemptListener listener) {
        this.attemptListener = listener;
        if (listener != null && isAttemptActive()) {
            listener.onAttemptBegan(attemptOrdinal);
        }
    }

    public void setExtraGhostSupplier(Supplier<List<GhostPose>> supplier) {
        this.extraGhostSupplier = supplier;
    }

    public TimeAttackLaunchRequest launch() { return launch; }

    /** Spawn hook: level for an armed run is loaded. Fingerprint captured by caller. */
    void beginAttemptForTest(String fingerprint) {
        attempt = new TimeAttackAttempt(timingRuleFor(launch.kind(), launch.mode(),
                launch.gameId(), launch.zone(), launch.act()));
        inputRecording = new AttemptInputRecording(new AttemptStartDescriptor(
                launch.gameId(), launch.zone(), launch.act(), launch.character(), fingerprint,
                launch.kind(), launch.mode(), launch.monitors(), runSpec().policy().deathRestart(), launch.swapEnabled(),
                launch.arenaOptions()));
        finishLingerFrames = 0;
        raceClock = com.openggf.game.arena.RaceClock.ACT;
        swapNotice = CompetitionHudState.SwapNotice.none();
        queuedSwaps.clear();
        swapPartners.clear();
        liveRaceMenu = null;
        localProgressOrdinal = 0;
        capture.reset();
        tainted = false;
        newBest = false;
        saveNotice="";
        opponents.clear();
        opponentRecordings.clear();
        bestGhost = null;
        try {
            bestGhost = competition() ? null : store.loadBest(launch.recordKey()).orElse(null);
            if (bestGhost != null) {
                opponents.add(new GhostPlaybackCursor(bestGhost));
                opponentRecordings.add(bestGhost);
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed loading best ghost", e);
        }
        for (Path extra : launch.extraGhosts()) {
            try {
                GhostRecording imported = GhostFileCodec.read(extra);
                GhostHeader h = imported.header();
                if (!matchesTrack(h, launch)) {
                    LOGGER.warning("Skipping import " + extra + ": recorded for "
                            + h.gameId() + " " + h.trackKind() + " " + h.zone() + "-" + h.act()
                            + ", run is " + launch.gameId() + " " + launch.kind() + " " + launch.zone() + "-" + launch.act());
                    continue;
                }
                opponents.add(new GhostPlaybackCursor(imported));
                opponentRecordings.add(imported);
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Skipping unreadable import " + extra, e);
            }
        }
        attemptOrdinal++;
        if (attemptListener != null) {
            attemptListener.onAttemptBegan(attemptOrdinal);
        }
    }

    /**
     * True when an imported ghost raced {@code launch}'s track: the same act, or the same arena
     * with the same lap total and items setting (any character may be raced against).
     */
    public static boolean matchesTrack(GhostHeader h, TimeAttackLaunchRequest launch) {
        if (!h.gameId().equals(launch.gameId()) || h.trackKind() != launch.kind()
                || h.zone() != launch.zone() || h.act() != launch.act()) return false;
        return !launch.arena() || h.lapFrames().length == launch.arenaOptions().laps()
                && h.monitors() == launch.monitors();
    }

    public void markTainted() { tainted = true; }

    public void requestRetry() {
        if (competition()) return;
        voidCurrentAttempt();
        retryRequested = true;
        if (handle != null) {
            if (soloArena()) {
                // Hosted arena runs cannot restart in place: leave, and the scene relaunches.
                relaunchRequested = true;
                handle.leave();
            } else {
                handle.retry();
            }
        }
    }

    /** True once after a solo arena asked to restart (the scene launches the same request again). */
    public boolean consumeRelaunchRequested() {
        boolean r = relaunchRequested;
        relaunchRequested = false;
        return r;
    }

    /** True once when the run that just ended had finished its attempt. */
    public boolean consumeLastRunFinished() {
        boolean r = lastRunFinished;
        lastRunFinished = false;
        return r;
    }

    /** The run handle the engine returned when it began hosting this runtime's run. */
    public void attachHandle(RunHandle handle) {
        this.handle = handle;
        if (handle != null && launch != null) {
            // The engine starts every run with the stock look; recolour the player's own character.
            handle.setPlayerAppearance(lookSource.apply(launch.gameId(), launch.character()));
        }
        if (handle != null) {
            // The game's own HUD shows the attempt's clock, to the hundredth (0:00.00).
            handle.setHudTimeHundredths(true);
            handle.setHudProfile(hudProfile());
            publishHudTime();
        }
    }

    /**
     * Time Attack's native HUD: TIME (the attempt's clock) on the top row and RINGS beneath it.
     * Score means nothing in a time attack and lives are hidden by the fast-restart policy, so the
     * row they free holds the best time ({@link TimeAttackHud}). The act timer's nine-minute flash
     * is off: TIME is not the act timer here.
     */
    public static com.openggf.level.objects.HudProfile hudProfile() {
        return new com.openggf.level.objects.HudProfile(java.util.List.of(
                new com.openggf.level.objects.HudRow(false, com.openggf.level.objects.HudLabel.SCORE,
                        com.openggf.level.objects.HudMetric.SCORE, 16, 8, 64, 8, 6,
                        com.openggf.level.objects.HudWarningPolicy.NONE),
                new com.openggf.level.objects.HudRow(true, com.openggf.level.objects.HudLabel.TIME,
                        com.openggf.level.objects.HudMetric.TIME, 16, 8, 56, 8, 4,
                        com.openggf.level.objects.HudWarningPolicy.NONE),
                new com.openggf.level.objects.HudRow(true, com.openggf.level.objects.HudLabel.RINGS,
                        com.openggf.level.objects.HudMetric.RINGS, 16, 24, 64, 24, 3,
                        com.openggf.level.objects.HudWarningPolicy.ZERO_FLASH),
                new com.openggf.level.objects.HudRow(false, com.openggf.level.objects.HudLabel.LIVES,
                        com.openggf.level.objects.HudMetric.LIVES, 16, 200, 56, 208, 2,
                        com.openggf.level.objects.HudWarningPolicy.NONE)));
    }

    /** The attempt's clock in the stock HUD's TIME (first input to finish, as the room times it). */
    private void publishHudTime() {
        if (handle != null) {
            handle.setHudTime(attempt == null ? 0 : attempt.elapsedDisplayFrames());
        }
    }

    /** Supplies the player's saved look for a game and character (the settings own it). */
    public void setLookSource(java.util.function.BiFunction<String, String,
            com.openggf.net.identity.PlayerAppearance> source) {
        lookSource = java.util.Objects.requireNonNull(source, "source");
    }

    /** Asks the engine to end the run and return to the host at the next safe boundary. */
    public void leaveRun() {
        if (competition()) voidCurrentAttempt();
        if (handle != null) {
            handle.leave();
        }
    }

    /** Key (GLFW/SceneKeys code) that retries the attempt. */
    public void setRetryKey(java.util.function.IntSupplier retryKey) {
        this.retryKey = retryKey;
    }

    /** Spectator camera for a finished attempt (the engine ignores it before the act is complete). */
    public void spectate(boolean active, int dx, int dy) {
        if (handle != null) {
            handle.spectate(active, dx, dy);
        }
    }

    public void setFrameCompanion(FrameCompanion companion) {
        this.companion = companion;
    }

    /**
     * Level frames (60 per second) the 3-2-1 countdown holds the run after a fast death restart.
     * The reloaded act's lead-in runs first with the player's input held: its spawn step (the
     * engine builds the player's and objects' sprites only in a step) and any steps in which the
     * level is still fading its palette in. Those steps are part of the attempt but carry no
     * input, so the clock (first input to finish) does not count them. The countdown frames
     * then execute no step, so they are neither recorded nor timed.
     */
    public static final int RESTART_COUNTDOWN_FRAMES = 3 * 60;

    /**
     * Held-back frames handed over at once when control returns: below the host's 12-frame
     * stream lead ({@code GhostStreamValidator.MAX_FRAME_LEAD}) by one 3-frame batch.
     */
    static final int STREAM_RELEASE_BURST = 9;

    /**
     * Steps between extra backlog frames while a backlog drains: one every 12 steps is 5 frames
     * per second above play, inside the host's 66-per-second refill
     * ({@code GhostStreamValidator.RATE_REFILL_PER_SECOND}).
     */
    static final int STREAM_CATCH_UP_INTERVAL = 12;

    /** The policy every Time Attack run uses; the verifier replays attempts under it. */
    public static GameplayRunPolicy runPolicy() {
        return GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
    }

    /**
     * The spec the engine runs for the armed launch: one isolated act with fast restarts, so a
     * death reloads the act from its start as a fresh attempt with no lives and no title card,
     * and without intro cutscenes, so the clock measures the race alone.
     */
    public static GameplayRunPolicy competitionPolicy(com.openggf.game.arena.MonitorRule monitors) {
        GameplayRunPolicy p = GameplayRunPolicy.competition();
        return new GameplayRunPolicy(p.specialStageEntry(), p.bonusStageEntry(), p.actCompletion(),
                p.liveRewind(), p.editorEntry(), p.deathRestart(), p.livesCounter(), p.zoneIntros(), monitors);
    }

    /**
     * The policy a launch runs under: a room's Competition rules, and every arena (a solo arena
     * included) with its monitor rule, which the hosted arena path requires; solo acts run
     * {@link #runPolicy()}. The verifier replays recordings under the same choice.
     */
    public static GameplayRunPolicy policyFor(com.openggf.mods.run.TrackKind kind,
            CompetitionRoomSettings.Mode mode, com.openggf.game.arena.MonitorRule monitors) {
        return kind == com.openggf.mods.run.TrackKind.ARENA || mode == CompetitionRoomSettings.Mode.COMPETITION
                ? competitionPolicy(monitors) : runPolicy();
    }

    /**
     * When an attempt's clock starts: an arena at its native GO (a solo arena too; a first input
     * during the native countdown does not start it), a Competition act at the room's release, a
     * solo act at the first input, except an act that carries the player to its finish
     * ({@link TimeAttackTrackCatalog#clockStartsAtRelease}), which is timed from its release.
     */
    public static TimeAttackAttempt.TimingRule timingRuleFor(com.openggf.mods.run.TrackKind kind,
            CompetitionRoomSettings.Mode mode) {
        if (kind == com.openggf.mods.run.TrackKind.ARENA) return TimeAttackAttempt.TimingRule.RACE_CLOCK;
        return mode == CompetitionRoomSettings.Mode.COMPETITION ? TimeAttackAttempt.TimingRule.RELEASE
                : TimeAttackAttempt.TimingRule.FIRST_INPUT;
    }

    /** {@link #timingRuleFor(com.openggf.mods.run.TrackKind, CompetitionRoomSettings.Mode)} for one act. */
    public static TimeAttackAttempt.TimingRule timingRuleFor(com.openggf.mods.run.TrackKind kind,
            CompetitionRoomSettings.Mode mode, String gameId, int zone, int act) {
        TimeAttackAttempt.TimingRule rule = timingRuleFor(kind, mode);
        return rule == TimeAttackAttempt.TimingRule.FIRST_INPUT
                && TimeAttackTrackCatalog.clockStartsAtRelease(gameId, zone, act)
                ? TimeAttackAttempt.TimingRule.RELEASE : rule;
    }

    public RunSpec runSpec() {
        return new RunSpec(launch.gameId(), launch.zone(), launch.act(), launch.character(),
                policyFor(launch.kind(), launch.mode(), launch.monitors()), null, launch.kind(), launch.swapEnabled(),
                launch.arenaOptions());
    }

    /**
     * Level frames the post-death countdown still holds the run for; 0 during the lead-in (the
     * countdown has not started) and when none is running.
     */
    public int restartCountdownFrames() {
        return restartCountdownFrames;
    }

    /**
     * The countdown digit on screen (3, 2 or 1), or 0 for none. Nothing is drawn during the
     * lead-in: the digits appear only once the reloaded level is visible and frozen.
     */
    public int countdownDigit() {
        return launch != null && launch.kind() == com.openggf.mods.run.TrackKind.ARENA ? 0 : restartCountdownFrames > 0 ? (restartCountdownFrames + 59) / 60 : 0;
    }

    /** True while a death restart's lead-in steps run with the player's input held. */
    public boolean inRestartLeadIn() {
        return restartLeadIn;
    }

    /** Hands a sampled frame to the listener, behind any backlog and inside the host's limits. */
    private void offerFrame(GhostFrame frame) {
        if (holdingFrames || !pendingFrames.isEmpty()) {
            pendingFrames.add(frame);
        } else if (attemptListener != null) {
            attemptListener.onFrameSampled(attemptOrdinal, frame);
            return;
        }
        if (holdingFrames) {
            return;
        }
        int allowance = 1;
        if (++catchUpCounter >= STREAM_CATCH_UP_INTERVAL) {
            catchUpCounter = 0;
            allowance++;
        }
        deliverPending(allowance);
    }

    /** Control has returned: the held-back frames start reaching the listener. */
    private void releaseHeldFrames() {
        holdingFrames = false;
        catchUpCounter = 0;
        deliverPending(STREAM_RELEASE_BURST);
    }

    private void deliverPending(int count) {
        for (int i = 0; i < count && !pendingFrames.isEmpty(); i++) {
            GhostFrame frame = pendingFrames.poll();
            if (attemptListener != null && isAttemptActive()) {
                attemptListener.onFrameSampled(attemptOrdinal, frame);
            }
        }
    }

    private void clearHeldFrames() {
        pendingFrames.clear();
        holdingFrames = false;
        catchUpCounter = 0;
    }

    /** Voids an ARMED or RUNNING attempt exactly once. */
    public void voidCurrentAttempt() {
        if (!isAttemptActive()) {
            return;
        }
        attempt.voidAttempt();
        if (attemptListener != null) {
            attemptListener.onAttemptVoided(attemptOrdinal, competition() ? "LEFT" : "RETRY");
        }
    }
    public boolean consumeRetryRequested() {
        boolean r = retryRequested;
        retryRequested = false;
        return r;
    }

    void tickForTest(int heldMask, boolean startHeld, boolean endOfLevel, int checkpointIndex,
                     GhostFrame sampledFrame) {
        if (!isAttemptActive()) return;
        if (capture.frameCount() >= GhostFileCodec.MAX_FRAMES) {
            voidCurrentAttempt(); // Recording bound includes countdown; RaceClock owns the ROM cap.
            return;
        }
        TimeAttackAttempt.Phase before = attempt.phase();
        attempt.onFrame(heldMask, endOfLevel, checkpointIndex, raceClock);
        if (attempt.phase() == TimeAttackAttempt.Phase.VOID) {
            if (attemptListener != null) attemptListener.onAttemptVoided(attemptOrdinal,
                    attempt.failure() == com.openggf.game.arena.RaceClock.Failure.NONE ? "LEFT" : attempt.failure().name());
            return;
        }
        inputRecording.appendFrame(heldMask, !competition() && startHeld, admittedPresses);
        GhostFrame streamed = new GhostFrame(sampledFrame.x(), sampledFrame.y(),
                sampledFrame.mappingFrame(), sampledFrame.hFlip(), sampledFrame.vFlip(),
                false,
                sampledFrame.priorityBucket(), sampledFrame.highPriority(), sampledFrame.hurt(), sampledFrame.progress(),
                sampledFrame.secondaryPath(), sampledFrame.shoeKind(), pendingRespawnReset);
        pendingRespawnReset = false;
        capture.capture(attempt.phase() == TimeAttackAttempt.Phase.FINISHED
                ? new GhostFrame(streamed.x(), streamed.y(), streamed.mappingFrame(), streamed.hFlip(),
                        streamed.vFlip(), true, streamed.priorityBucket(), streamed.highPriority(),
                        streamed.hurt(), streamed.progress(), streamed.secondaryPath(), streamed.shoeKind(), streamed.respawnReset()) : streamed);
        offerFrame(streamed);
        if (before != TimeAttackAttempt.Phase.FINISHED
                && attempt.phase() == TimeAttackAttempt.Phase.FINISHED) {
            // The finish needs its whole stream; a backlog only outlives the first seconds.
            holdingFrames = false;
            deliverPending(pendingFrames.size());
            if (!tainted && !competition()) {
                persistIfBest();
            }
            if (soloArena()) finishLingerFrames = ARENA_FINISH_LINGER_FRAMES;
            if (attemptListener != null) {
                attemptListener.onAttemptFinished(attemptOrdinal, attempt.finalTimeFrames(),
                        attempt.firstInputFrame(), attempt.finishFrame(), inputRecording.sha256(),
                        inputRecording);
            }
        }
    }

    private void persistIfBest() {
        String displayName = identity != null ? identity.fingerprint().substring(0, 8) : "";
        // An arena record carries its laps (their count is the lap total) and its items setting.
        GhostHeader header = new GhostHeader(GhostFileCodec.FORMAT_VERSION, launch.gameId(),
                launch.zone(), launch.act(), launch.character(), displayName,
                attempt.firstInputFrame(), attempt.finishFrame(), attempt.splitFrames(),
                inputRecording.sha256(), launch.kind(), launch.mode(), launch.monitors(),
                launch.arena() ? attempt.lapFrames() : new int[0]);
        GhostStore.SaveResult result=store.saveBest(new GhostRecording(header,capture.toFrameData()),inputRecording);
        newBest=result.saved();
        saveNotice=result.localizedNotice(messages);
    }

    public CompetitionHudState competitionHudState() {
        if (!competition() && !arena() || attempt == null) return CompetitionHudState.inactive();
        CompetitionHudState local = new CompetitionHudState(launch.mode(), launch.kind(), raceClock.currentLap(), geometry.lapCount(),
                launch.kind() == com.openggf.mods.run.TrackKind.ARENA ? attempt.currentLapFrames() : 0,
                java.util.Arrays.stream(attempt.lapFrames()).boxed().toList(),
                attempt.bestLapFrames(), 0, 0, false, 0, CompetitionHudState.MassStartPhase.RELEASED,
                0, swapNotice, List.of(), false);
        return companion == null ? local : companion.competitionHud(local);
    }

    public TimeAttackHudState hudState() {
        if (attempt == null) return TimeAttackHudState.inactive();
        int best = bestGhost != null ? bestGhost.header().finalTimeFrames() : -1;
        int[] ghostSplits = bestGhost != null ? bestGhost.header().splitFrames() : new int[0];
        int ghostFirstInput = bestGhost != null ? bestGhost.header().firstInputFrame() : 0;
        int[] attemptSplits = attempt.splitFrames();
        int lastDelta = attemptSplits.length == 0 ? Integer.MIN_VALUE
                : TimeAttackDeltas.deltaAtSplit(attemptSplits, attempt.firstInputFrame(),
                        ghostSplits, ghostFirstInput, attemptSplits.length - 1);
        if (attempt.phase() == TimeAttackAttempt.Phase.FINISHED && bestGhost != null) {
            lastDelta = attempt.finalTimeFrames() - best;
        }
        List<Integer> bestLaps = bestGhost == null || !arena() ? List.of()
                : java.util.Arrays.stream(bestGhost.header().lapFrames()).boxed().toList();
        return new TimeAttackHudState(true, attempt.elapsedDisplayFrames(), best, lastDelta,
                attempt.phase() == TimeAttackAttempt.Phase.FINISHED, newBest,saveNotice, competitionHudState(), bestLaps);
    }

    int attemptFrameCountForPlayback() { return attempt == null ? 0 : attempt.frameCount(); }
    List<GhostPlaybackCursor> opponents() { return opponents; }
    GhostRecording bestGhost() { return bestGhost; }

    // ── Live wrappers (thin; all decision logic above) ─────────────────────

    // ── RunHost (thin; all decision logic above) ──────────────────────────

    @Override
    public void onLevelReady(RunLevelStart start) {
        levelWidth = start.levelWidth();
        geometry = start.geometry();
        if (attempt != null && attempt.continuesAcross(start.cause())) {
            pendingRespawnReset = true;
            if (start.debugAssisted()) markTainted();
            if (companion != null) companion.levelReady(start);
            return;
        }
        pendingRespawnReset = false;
        localCentreX = -1;
        // A death restart reloads the act under a still-running attempt; it can never finish.
        voidCurrentAttempt();
        clearHeldFrames();
        restartCountdownFrames = 0;
        countdownCues.reset();
        localHurt = false;
        restartLeadIn = start.deathRestart();
        leadInSteps = 0;
        holdInputThisStep = false;
        holdingFrames = restartLeadIn;
        beginAttemptForTest(start.determinismFingerprint());
        publishHudTime();
        if (start.debugAssisted()) {
            // An overlay already visible before spawn is as much an advantage as
            // toggling one on mid-run, so taint immediately.
            markTainted();
        }
        if (companion != null) {
            companion.levelReady(start);
        }
    }

    /** True while the local player is in their hurt state, as of the latest step. */
    public boolean isLocalHurt() {
        return localHurt;
    }

    /** Plays the game's countdown sounds by driver ID; unset, the countdowns are silent. */
    public void setSfxPlayer(java.util.function.IntConsumer player) {
        countdownCues.setPlayer(player);
    }

    /** Current binding, so race communication shortcuts can avoid it. */
    public int retryKeyCode() { return retryKey == null ? com.openggf.mods.scene.SceneKeys.R : retryKey.getAsInt(); }

    @Override
    public boolean admitStep(RunInput input) {
        boolean admitted = admitStepHeld(input);
        // RunStep carries only held buttons. Sample the same logical pad before the step,
        // replacing any earlier sample that never reached afterStep (e.g. a countdown).
        // Poll_Controller (sonic3k.asm:1310-1328) detects each A/B/C edge separately.
        // Sonic_Jump (_incObj/01 Sonic.asm:1205-1208, s2.asm:37345-37348) also accepts
        // a new press after landing when the previous button is still held.
        var pad = admitted && !holdsPlayerInput() ? input.input() : null;
        // Check_LRControllerShake (sonic3k.asm:179972-179993) reads direction presses
        // even when the player's own movement controls are locked by Mega Chopper.
        admittedPresses = pad == null ? 0 : pad.player1().pressedMask();
        // The lead-in admits steps with input held; only a step with control releases the run.
        countdownCues.observe(launch == null ? null : launch.gameId(), shownCountdownDigit(),
                admitted && !holdInputThisStep);
        return admitted;
    }

    /** The countdown digit drawn over the run: a fast restart's, else the companion's round start. */
    private int shownCountdownDigit() {
        if (launch != null && launch.kind() == com.openggf.mods.run.TrackKind.ARENA) return 0;
        int digit = countdownDigit();
        return digit == 0 && companion != null ? companion.countdownDigit() : digit;
    }

    private boolean admitStepHeld(RunInput input) {
        // The companion drains the network first, so a window that closed this frame refuses
        // the retry key.
        FrameCompanion partner = companion;
        boolean admitted = partner == null || partner.admit(input);
        // Arenas give Start to the host: a room's race menu, or a solo arena's restart/leave menu.
        boolean soloMenuWasOpen = soloArena() && liveRaceMenu != null;
        if ((competition() || soloArena()) && input.input() != null) {
            if (input.input().menuStart() || input.keyPressed(com.openggf.mods.scene.SceneKeys.ESCAPE)) {
                if (liveRaceMenu == null) liveRaceMenu = new openggf.timeattack.mp.RaceLobbyScreen.RaceMenu(soloArena(), messages);
                else if (liveRaceMenu.update(false, false, false, true)
                        == openggf.timeattack.mp.RaceLobbyScreen.RaceMenu.Outcome.CLOSE) liveRaceMenu = null;
            } else if (liveRaceMenu != null) {
                switch (liveRaceMenu.update(input.input().menuUp(), input.input().menuDown(),
                        input.input().menuAccept(), false)) {
                    case FORFEIT -> { leaveRun(); liveRaceMenu = null; }
                    case CHAT -> { if (partner != null) partner.openRaceChat(); liveRaceMenu = null; }
                    case RETRY -> { liveRaceMenu = null; requestRetry(); }
                    case CLOSE -> liveRaceMenu = null;
                    case NONE -> { }
                }
            }
        }
        // A menu press can also be the physical retry binding (including on Leave).
        if (!soloMenuWasOpen && !(soloArena() && liveRaceMenu != null)
                && retryKey != null && (partner == null || !partner.consumesRetryKey())
                && input.keyPressed(retryKey.getAsInt())
                && (partner == null || partner.mayRetry())) {
            requestRetry();
        }
        holdInputThisStep = false;
        if (soloArena() && finishLingerFrames > 0 && --finishLingerFrames == 0) leaveRun();
        if (restartLeadIn) {
            // Lead-in: the spawn step, then every step in which the reloaded level is still
            // fading its own palette in (S3K Level/loc_64DC arms Palette_fade_timer,
            // sonic3k.asm:7906-7910; the fade itself is untouched), runs with input held.
            if (leadInSteps == 0 || input.levelFadingIn()) {
                holdInputThisStep = admitted;
                return admitted;
            }
            restartLeadIn = false;
            restartCountdownFrames = RESTART_COUNTDOWN_FRAMES;
        }
        if (restartCountdownFrames > 0) {
            if (--restartCountdownFrames == 0) {
                releaseHeldFrames();
            }
            return false;
        }
        return admitted;
    }

    /** Lead-in steps run with the player's input held. */
    @Override
    public boolean holdsPlayerInput() {
        return holdInputThisStep || (competition() || soloArena()) && liveRaceMenu != null;
    }

    /** Solo runs return to their host; a multiplayer companion may keep an open window going. */
    @Override
    public boolean retryOnActCompletion() {
        return !competition() && companion != null && companion.continueAfterActCompletion();
    }

    @Override
    public void afterStep(RunStep step) {
        if (step.debugAssisted()) {
            markTainted();
        }
        // Runway pictures and rest-stop controls are outside the attempt.
        // Do not append their inputs, ghosts, checkpoints or race events.
        if (step.race().suspended()) return;
        if (swapNotice.remainingFrames() > 0) swapNotice = new CompetitionHudState.SwapNotice(
                swapNotice.partnerName(), swapNotice.remainingFrames() - 1);
        if (isAttemptActive() && step.applied().outcome() != com.openggf.game.arena.RaceEventResult.Outcome.NONE) {
            var result = step.applied();
            long id = result.event() instanceof com.openggf.game.arena.RaceEvent.SwapApply a ? a.swapId()
                    : ((com.openggf.game.arena.RaceEvent.SwapFallback)result.event()).swapId();
            boolean applied = result.outcome() == com.openggf.game.arena.RaceEventResult.Outcome.APPLIED;
            // Record what the engine actually applied, including deterministic admissibility fallback.
            inputRecording.appendEvent(inputRecording.frameCount(), applied ? result.event()
                    : new com.openggf.game.arena.RaceEvent.SwapFallback(id));
            swapNotice = applied ? CompetitionHudState.SwapNotice.applied(swapPartners.getOrDefault(id, "?"))
                    : CompetitionHudState.SwapNotice.fallback();
            if (attemptListener != null) attemptListener.onTeleportOutcome(id, inputRecording.frameCount(),
                    expiredSwaps.remove(id) ? "EXPIRED" : refusedSwaps.remove(id) ? "REFUSED" : applied ? "APPLIED" : "FALLBACK");
        }
        if (isAttemptActive() && step.signal() == com.openggf.game.arena.RaceSignal.SWAP_REQUEST
                && competition() && launch.swapEnabled() && attemptListener != null) {
            attemptListener.onTeleportRequest(attemptOrdinal, inputRecording.frameCount());
        }
        if (arena() && step.signal() == com.openggf.game.arena.RaceSignal.ARENA_DEATH_RESPAWN)
            pendingRespawnReset = true;
        if (competition() && launch.kind() == com.openggf.mods.run.TrackKind.ACT && isAttemptActive()) {
            if (reportedCheckpointAttempt != attemptOrdinal) {
                reportedCheckpointAttempt = attemptOrdinal; reportedCheckpoint = -1;
            }
            if (step.checkpointIndex() >= 0 && step.checkpointIndex() != reportedCheckpoint) {
                reportedCheckpoint = step.checkpointIndex();
                if (attemptListener != null) attemptListener.onCheckpoint(attemptOrdinal, inputRecording.frameCount(),
                        Math.clamp(step.checkpointIndex()+1,1,15), step.checkpointCentreX(), step.checkpointCentreY());
            }
        }
        PlayerPose pose = step.player();
        localCentreX = pose.centreX();
        localCentreY = pose.centreY();
        raceClock = step.race();
        int progress = launch.kind() == com.openggf.mods.run.TrackKind.ARENA
                ? raceClock.currentLap() : step.checkpointIndex() + 1;
        localProgressOrdinal = Math.clamp(progress, 0, 15);
        tickForTest(step.heldMask(), step.startHeld(), step.actComplete(), step.checkpointIndex(),
                pose.toGhostFrame(false, Math.clamp(progress, 0, 15)));
        localHurt = pose.hurt();
        if (restartLeadIn) {
            leadInSteps++;
        }
        publishHudTime();
        if (companion != null) {
            companion.afterStep();
        }
    }

    @Override
    public List<GhostPose> ghosts() {
        return assembleGhosts();
    }

    @Override
    public void drawOverlay(com.openggf.mods.ui.LevelOverlayCanvas canvas) {
        // A round's count also runs over the title card, when the run takes no steps: sound each
        // digit as it is drawn. Only a released step (admitStep) says go.
        countdownCues.observe(launch == null ? null : launch.gameId(), shownCountdownDigit(), false);
        TimeAttackHud.draw(canvas, hudState(), messages);
        if (companion != null) {
            companion.drawOverlay(canvas, levelWidth, localCentreX);
        }
        if (liveRaceMenu != null) liveRaceMenu.draw(canvas);
        int digit = countdownDigit();
        if (digit > 0) {
            openggf.timeattack.mp.MultiplayerHudRenderer.drawCountdown(canvas, digit);
        }
    }

    @Override
    public void onRunEnded(RunEndReason reason) {
        lastRunFinished = isAttemptFinished();
        deactivate();
    }

    /** The live room stream has first claim on the engine's live ghost slots. */
    private List<GhostPose> assembleGhosts() {
        List<GhostPose> active = new ArrayList<>();
        int live = 0;
        RunHandle.Viewport viewport = competition() ? null : viewport();
        int referenceX = viewport == null ? localCentreX : viewport.left() + viewport.width() / 2;
        int referenceY = viewport == null ? localCentreY : viewport.top() + viewport.height() / 2;
        if (extraGhostSupplier != null) {
            List<GhostPose> extras = extraGhostSupplier.get();
            if (extras != null) {
                List<GhostPose> outside = new ArrayList<>();
                for (GhostPose extra : extras) {
                    if (extra == null) {
                        continue;
                    }
                    PlayerPose p = extra.pose();
                    PlayerPose wrapped = localCentreX < 0 ? p : new PlayerPose(
                            RaceProgressEstimate.nearestImage(p.centreX(), referenceX, geometry.wrapWidthPx()),
                            RaceProgressEstimate.nearestImage(p.centreY(), referenceY, geometry.wrapHeightPx()),
                            p.mappingFrame(), p.hFlip(), p.vFlip(), p.priorityBucket(), p.highPriority(),
                            p.hurt(), p.secondaryPath(), p.shoeKind());
                    GhostPose ghost = new GhostPose(extra.slotId(), extra.characterCode(), wrapped,
                            extra.nameplate(), extra.opacity(), extra.appearance(), extra.retiring());
                    if (ghost.retiring()) {
                        active.add(ghost);
                    } else if (!insideViewport(viewport, wrapped)) {
                        outside.add(ghost);
                    } else if (live < 8) {
                        active.add(ghost);
                        live++;
                    }
                }
                // A departed stream can still be draining its last buffered poses.
                // Those off-screen poses cannot spend slots needed by live, visible peers.
                int count = Math.min(8 - live, outside.size());
                active.addAll(outside.subList(0, count));
                live += count;
            }
        }
        int cursorFrame = attemptFrameCountForPlayback();
        for (int i = 0; i < opponents.size() && live < 8; i++, live++) {
            GhostFrame frame = opponents.get(i).frameFor(cursorFrame);
            PlayerPose pose = poseOf(frame);
            if (arena() && localCentreX >= 0) {
                // A wrapping arena draws a recorded ghost at its image nearest the player.
                pose = new PlayerPose(
                        RaceProgressEstimate.nearestImage(pose.centreX(), referenceX, geometry.wrapWidthPx()),
                        RaceProgressEstimate.nearestImage(pose.centreY(), referenceY, geometry.wrapHeightPx()),
                        pose.mappingFrame(), pose.hFlip(), pose.vFlip(), pose.priorityBucket(), pose.highPriority(),
                        pose.hurt(), pose.secondaryPath(), pose.shoeKind());
            }
            active.add(new GhostPose("ghost" + i, opponentRecordings.get(i).header().character(),
                    pose, null, 1f));
        }
        return active;
    }

    private static boolean insideViewport(RunHandle.Viewport viewport, PlayerPose pose) {
        return viewport == null || (pose.centreX() >= viewport.left()
                && pose.centreX() < viewport.left() + viewport.width()
                && pose.centreY() >= viewport.top()
                && pose.centreY() < viewport.top() + viewport.height());
    }

    public RunHandle.Viewport viewport() {
        return handle == null ? null : handle.viewport();
    }

    /** A recorded ghost frame as the engine's presentation pose. */
    public static PlayerPose poseOf(GhostFrame frame) {
        return new PlayerPose(frame.x(), frame.y(), frame.mappingFrame(), frame.hFlip(), frame.vFlip(),
                frame.priorityBucket(), frame.highPriority(), frame.hurt());
    }

    List<GhostPose> activeGhostsForTest() {
        return List.copyOf(assembleGhosts());
    }

    public void deactivate() {
        // Drop opponent cursors so a frozen ghost cannot keep rendering after
        // a level-ended deactivate.
        opponents.clear();
        opponentRecordings.clear();
        launch = null;
        attempt = null;
        attemptListener = null;
        extraGhostSupplier = null;
        restartCountdownFrames = 0;
        finishLingerFrames = 0;
        countdownCues.reset();
        restartLeadIn = false;
        holdInputThisStep = false;
        clearHeldFrames();
        handle = null;
        companion = null;
    }
}
