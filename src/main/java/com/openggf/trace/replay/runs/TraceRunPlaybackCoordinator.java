package com.openggf.trace.replay.runs;

import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.profiles.trace.TracePlaybackProfile;
import com.openggf.trace.TraceRunManifest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Engine-agnostic structural policy for visual and headless whole-run replay.
 * It decides only when comparison/input owners may move between manifest
 * segments. Adapters remain responsible for performing the represented work.
 */
public final class TraceRunPlaybackCoordinator {

    public enum Phase {
        DESTINATION_READY,
        CURRENT_SEGMENT,
        SOURCE_LOAD_TAIL,
        TRANSITION_GAP,
        TERMINAL_TAIL,
        COMPLETE,
        FAILED
    }

    public sealed interface Action permits
            AdmitDestination,
            CloseSegment,
            BeginSourceLoadTail,
            EnterTransitionGap,
            BeginTerminalTail,
            CompleteRun,
            FailRun {
    }

    public sealed interface ImmediateAdmissionAction
            permits AdmitDestination {
    }

    public sealed interface PublishedIterationAction permits
            CloseSegment,
            BeginSourceLoadTail,
            EnterTransitionGap,
            BeginTerminalTail,
            CompleteRun {
    }

    public record AdmitDestination(DestinationAdmissionReceipt receipt)
            implements Action, ImmediateAdmissionAction {
        public AdmitDestination {
            receipt = Objects.requireNonNull(receipt, "receipt");
        }
    }

    public record CloseSegment(int segmentIndex)
            implements Action, PublishedIterationAction {
    }

    /** Comparison has ended; actual source rows still own queued load work. */
    public record BeginSourceLoadTail(int sourceSegmentIndex, int destinationSegmentIndex)
            implements Action, PublishedIterationAction {
    }

    public record EnterTransitionGap(int sourceSegmentIndex, int destinationSegmentIndex)
            implements Action, PublishedIterationAction {
    }

    public record BeginTerminalTail(
            TraceRunReplayWalker.TerminalMovieTailPlan plan)
            implements Action, PublishedIterationAction {
        public BeginTerminalTail {
            plan = Objects.requireNonNull(plan, "plan");
        }
    }

    public record CompleteRun(int segmentIndex)
            implements Action, PublishedIterationAction {
    }

    public record FailRun(String diagnostic) implements Action {
        public FailRun {
            diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
        }
    }

    private final TraceRunManifest run;
    private final TracePlaybackProfile profile;
    private final int movieFrameCount;
    private final TraceRunReplayWalker.BoundaryPairing boundaries;
    private final List<TraceRunReplayWalker.SegmentExecutionPolicy>
            executionPolicies;
    /**
     * Per-segment count of rows the recording spends inside the ROM's level
     * MAIN LOOP, as opposed to rows it spends loading the next level. A
     * negative entry means the plans were not supplied and the distinction
     * cannot be drawn.
     */
    private final List<Integer> levelLoopRows;
    private final int transitionStepCap;

    private Phase phase = Phase.DESTINATION_READY;
    private int currentSegmentIndex = -1;
    private long currentLevelGeneration = -1;
    private long transitionStartStepOrdinal = -1;
    private RunBoundarySignal observedBoundary;
    private RunBoundarySignal.LevelLoaded rememberedLevelLoad;
    private record HeldTitle(RunPlaybackObservation.LevelIdentity level,
                             RunLevelLoadCause cause, boolean awaitingLoad) { }
    private HeldTitle heldTitle;
    private RunPlaybackObservation.LevelIdentity bonusReturnSource;
    private RunPlaybackObservation.LevelIdentity loadedInSegment;
    private final List<RunPlaybackObservation.LevelIdentity> inLevelAdvances =
            new ArrayList<>();

    public TraceRunPlaybackCoordinator(
            TraceRunManifest run,
            TracePlaybackProfile profile,
            int movieFrameCount) {
        this(run, profile, movieFrameCount, null, null);
    }

    /**
     * Creates a coordinator from compact planning summaries without retaining
     * eager trace payloads.
     */
    public static TraceRunPlaybackCoordinator fromDescriptors(
            TraceRunManifest run,
            TracePlaybackProfile profile,
            int movieFrameCount,
            List<TraceRunSegmentDescriptor> descriptors) {
        Objects.requireNonNull(descriptors, "descriptors");
        return new TraceRunPlaybackCoordinator(
                run, profile, movieFrameCount,
                descriptors.stream()
                        .map(TraceRunSegmentDescriptor::executionPolicy)
                        .toList(),
                descriptors.stream()
                        .map(TraceRunSegmentDescriptor::levelLoopRowCount)
                        .toList());
    }

    private TraceRunPlaybackCoordinator(
            TraceRunManifest run,
            TracePlaybackProfile profile,
            int movieFrameCount,
            List<TraceRunReplayWalker.SegmentExecutionPolicy> executionPolicies,
            List<Integer> levelLoopRows) {
        this.run = Objects.requireNonNull(run, "run");
        this.profile = Objects.requireNonNull(profile, "profile");
        if (run.segments() == null || run.segments().isEmpty()) {
            throw new IllegalArgumentException("run must contain a segment");
        }
        if (!"level".equals(run.segments().getFirst().kind())) {
            throw new IllegalArgumentException(
                    "visual whole-run playback requires an initial level segment");
        }
        if (movieFrameCount < 0) {
            throw new IllegalArgumentException("movieFrameCount must be non-negative");
        }
        this.movieFrameCount = movieFrameCount;
        this.boundaries = TraceRunReplayWalker.pairBoundaries(run);
        if (executionPolicies != null || levelLoopRows != null) {
            if (executionPolicies == null || levelLoopRows == null
                    || executionPolicies.size() != run.segments().size()
                    || levelLoopRows.size() != run.segments().size()) {
                throw new IllegalArgumentException(
                        "segment scalars must match manifest segment count");
            }
            this.executionPolicies = List.copyOf(executionPolicies);
            this.levelLoopRows = List.copyOf(levelLoopRows);
        } else {
            this.executionPolicies = run.segments().stream()
                    .map(segment -> "special_stage".equals(segment.kind())
                            ? TraceRunReplayWalker.SegmentExecutionPolicy.SPECIAL_LOCAL
                            : TraceRunReplayWalker.SegmentExecutionPolicy.GAMEPLAY)
                    .toList();
            this.levelLoopRows = run.segments().stream()
                    .map(segment -> -1)
                    .toList();
        }
        this.transitionStepCap = TraceRunReplayWalker.interSegmentStepCap(run);
    }

    public Phase phase() {
        return phase;
    }

    public int currentSegmentIndex() {
        return currentSegmentIndex;
    }

    public int transitionStepCap() {
        return transitionStepCap;
    }

    /** A typed production request matched the next manifest bonus identity. */
    public boolean hasMatchingBonusRequest() {
        return observedBoundary instanceof RunBoundarySignal.BonusRequest;
    }

    /** True only for the exact production load retained for destination admission. */
    public boolean remembersLevelLoad(RunBoundarySignal.LevelLoaded signal) {
        return rememberedLevelLoad != null
                && rememberedLevelLoad.equals(Objects.requireNonNull(signal, "signal"));
    }

    public List<Action> activateInitialLevel(RunPlaybackObservation observation) {
        Objects.requireNonNull(observation, "observation");
        if (currentSegmentIndex >= 0 || phase != Phase.DESTINATION_READY) {
            throw new IllegalStateException("initial segment is already active");
        }
        TraceRunManifest.Segment initial = run.segments().getFirst();
        if (observation.mode() != GameMode.LEVEL
                || !matchesLevel(initial, observation.level())) {
            throw new IllegalArgumentException(
                    "initial level identity does not match segment 0");
        }
        currentSegmentIndex = 0;
        currentLevelGeneration = observation.level().loadGeneration();
        phase = Phase.CURRENT_SEGMENT;
        return List.of(admissionFor(0, observation));
    }

    /** Records a semantic engine-created boundary without causing a transition. */
    public void observeBoundary(RunBoundarySignal signal) {
        Objects.requireNonNull(signal, "signal");
        if (currentSegmentIndex < 0
                || currentSegmentIndex >= run.segments().size() - 1
                || phase == Phase.COMPLETE || phase == Phase.FAILED) {
            return;
        }
        TraceRunManifest.Transition expected =
                boundaries.exitBoundaries()[currentSegmentIndex];
        if (matchesBoundary(expected, signal, nextSegment())) {
            observedBoundary = signal;
        }
    }

    /**
     * Observes a production level load. A target reached inside the source tail
     * is remembered but cannot seek or attach destination owners yet.
     */
    public List<Action> beforeLoadedLevelActivation(
            RunBoundarySignal.LevelLoaded signal,
            RunPlaybackObservation observation) {
        Objects.requireNonNull(signal, "signal");
        Objects.requireNonNull(observation, "observation");
        if (currentSegmentIndex < 0
                || currentSegmentIndex >= run.segments().size() - 1
                || !"level".equals(nextSegment().kind())) {
            return List.of();
        }
        TraceRunManifest.Transition expected =
                boundaries.exitBoundaries()[currentSegmentIndex];
        if (!matchesLevel(nextSegment(), signal.identity())
                || signal.identity().loadGeneration() == currentLevelGeneration
                || !matchesLoadCause(expected, signal.cause())) {
            return List.of();
        }
        observeBoundary(signal);
        if (expected != null && "stage_exit".equals(expected.entryKind())
                && !(observedBoundary instanceof RunBoundarySignal.StageExit)) {
            return List.of();
        }
        rememberedLevelLoad = signal;
        if (phase == Phase.TRANSITION_GAP) {
            return beforeAdmission(observation);
        }
        return List.of();
    }

    /**
     * Observes a level advance production performed while the source segment
     * still owns production -- the ROM's seamless in-level act advance.
     *
     * <p>S3K changes level identity from inside the level's own background
     * event handler: {@code AIZ1BGE_Finish} writes
     * {@code move.w #1,(Current_zone_and_act).w} and calls {@code Load_Level}
     * without leaving {@code GameModeID_Level} or re-entering the {@code Level:}
     * routine (docs/skdisasm/sonic3k.asm:104779-104792), then offsets the
     * players, the objects and the camera in place by
     * {@code d0=$2F00, d1=$80} (docs/skdisasm/sonic3k.asm:104798-104814). Every
     * seamless act advance on the S3K routes works this way, each from its own
     * zone's finish routine (for example docs/skdisasm/sonic3k.asm:105801,
     * 106315, 107617).
     *
     * <p>Because the recorder cuts segments on MODE changes, and this advance
     * changes none, a recorded level segment spans it: the segment's
     * {@code act} is the act it was ENTERED in, not the only act it covers.
     * Ownership must therefore also follow the identity production reached this
     * way. The {@code s3k-sonic-tails-complete-emeralds} segment 2 is exactly
     * that shape -- 4023 recorded AIZ rows whose camera steps
     * {@code $2F10 -> $0010} at row 3243, the ROM's own {@code -$2F00} offset.
     *
     * <p>A held restart uses its separate title and completion receipts.
     * Other loads remain ownership losses. A boundary advance cannot arrive here because the
     * source segment is exhausted and the phase is {@code TRANSITION_GAP} by
     * then. Nothing here weakens row comparison: an advance the recording did
     * not take still diverges on the segment's very next compared row.
     */
    public void observeInLevelAdvance(
            RunPlaybackObservation.LevelIdentity identity) {
        Objects.requireNonNull(identity, "identity");
        if (phase != Phase.CURRENT_SEGMENT
                || currentSegmentIndex < 0
                || !"level".equals(currentSegment().kind())) {
            return;
        }
        if (identity.loadGeneration() == currentLevelGeneration) {
            inLevelAdvances.add(identity);
        }
    }

    /**
     * StartNewLevel selects the destination and raises Restart_level_flag
     * inside the same level mode (sonic3k.asm:180733-180740). The title
     * publishes that destination before its load generation can commit.
     * Require the actual source, named request and held destination together.
     */
    public void observeNamedAdvance(RunPlaybackObservation owner, RunLevelLoadTracker.NamedAdvance request) {
        var target = owner.level();
        if (phase != Phase.CURRENT_SEGMENT || currentSegmentIndex < 0
                || !"level".equals(currentSegment().kind()) || heldTitle != null
                || target == null || owner.mode() != GameMode.LEVEL || owner.currentSegmentExhausted()
                || pastRecordedLevelLoop(currentSegment(), owner)
                || !ownsLoadedIdentity(currentSegment(), request.source())
                || target.loadGeneration() != currentLevelGeneration
                || target.progressionZone() != request.zone() || target.act() != request.act()) return;
        heldTitle = new HeldTitle(target, RunLevelLoadCause.LEVEL_ADVANCE, true);
    }

    /**
     * The ROM can re-enter Level without leaving its level mode
     * (sonic3k.asm:7536-7573). Only a prepared, still pending restart
     * inside source gameplay can open this title. A synchronous reload or
     * an unaccompanied change of generation cannot establish ownership.
     */
    public void observeRestart(RunPlaybackObservation owner, boolean pending,
                               RunLevelLoadTracker.Receipt completed) {
        if (phase != Phase.CURRENT_SEGMENT || currentSegmentIndex < 0
                || !"level".equals(currentSegment().kind())
                || owner.level() == null || owner.currentSegmentExhausted()
                || pastRecordedLevelLoop(currentSegment(), owner)) return;
        if (pending) {
            if (heldTitle == null && owner.mode() == GameMode.LEVEL && ownsCurrentSegment(owner)) {
                heldTitle = new HeldTitle(owner.level(), RunLevelLoadCause.DEATH_RESTART, true);
            }
            return;
        }
        if (heldTitle == null) return;
        if (heldTitle.awaitingLoad()) {
            var source = heldTitle.level();
            var cause = heldTitle.cause();
            var next = new RunPlaybackObservation.LevelIdentity(
                    Math.incrementExact(source.loadGeneration()), source.progressionZone(),
                    source.romZone(), source.act());
            heldTitle = null;
            if (completed == null || completed.cause() != cause
                    || !next.equals(completed.identity()) || !next.equals(owner.level())) return;
            currentLevelGeneration = next.loadGeneration();
            inLevelAdvances.clear();
            loadedInSegment = next;
            heldTitle = new HeldTitle(next, cause, false);
        }
        if (owner.mode() == GameMode.LEVEL) heldTitle = null;
    }

    /** Returns a destination action only after signal and identity both match. */
    public List<Action> beforeAdmission(RunPlaybackObservation observation) {
        Objects.requireNonNull(observation, "observation");
        requireRowsConsumed(observation.destinationRowsConsumed());
        if (phase != Phase.TRANSITION_GAP
                || currentSegmentIndex >= run.segments().size() - 1) {
            return List.of();
        }
        int destinationIndex = currentSegmentIndex + 1;
        TraceRunManifest.Segment destination = run.segments().get(destinationIndex);
        if (!destinationReady(destination, observation)) {
            return List.of();
        }
        AdmitDestination action = admissionFor(destinationIndex, observation);
        currentSegmentIndex = destinationIndex;
        if (observation.level() != null) {
            currentLevelGeneration = observation.level().loadGeneration();
        }
        observedBoundary = null;
        rememberedLevelLoad = null;
        heldTitle = null;
        bonusReturnSource = null;
        loadedInSegment = null;
        inLevelAdvances.clear();
        transitionStartStepOrdinal = -1;
        phase = Phase.CURRENT_SEGMENT;
        return List.of(action);
    }

    /** Closes a represented segment only after its final publication. */
    public List<Action> afterProduction(RunPlaybackObservation observation) {
        Objects.requireNonNull(observation, "observation");
        if (phase == Phase.SOURCE_LOAD_TAIL) {
            boolean released = destinationReady(nextSegment(), observation);
            boolean coverageEnded = observation.sharedBk2Cursor()
                    >= Math.addExact(currentSegment().bk2FrameOffset(),
                            currentSegment().traceFrameCount());
            if (!released && !coverageEnded) {
                return List.of();
            }
            if (!released && !ownsCurrentSegment(observation)) {
                return failSourceOwnership(observation);
            }
            phase = Phase.TRANSITION_GAP;
            return List.of(new CloseSegment(currentSegmentIndex),
                    new EnterTransitionGap(currentSegmentIndex, destinationIndex()));
        }
        if (phase != Phase.CURRENT_SEGMENT
                || !observation.currentSegmentExhausted()) {
            return List.of();
        }
        List<Action> retained = beginSourceLoadTail(observation);
        if (!retained.isEmpty()) {
            return retained;
        }
        if (!ownsCurrentSegment(observation)) {
            return failSourceOwnership(observation);
        }
        List<Action> actions = new ArrayList<>();
        actions.add(new CloseSegment(currentSegmentIndex));
        if (currentSegmentIndex == run.segments().size() - 1) {
            TraceRunReplayWalker.TerminalMovieTailPlan tail =
                    TraceRunReplayWalker.planRecordedTerminalTail(run, movieFrameCount);
            if (tail.shouldAssertExpectedMode() || tail.shouldReplay()) {
                phase = Phase.TERMINAL_TAIL;
                actions.add(new BeginTerminalTail(tail));
            } else {
                phase = Phase.COMPLETE;
                actions.add(new CompleteRun(currentSegmentIndex));
            }
            return List.copyOf(actions);
        }
        phase = Phase.TRANSITION_GAP;
        transitionStartStepOrdinal = observation.admittedStepOrdinal();
        actions.add(new EnterTransitionGap(
                currentSegmentIndex, currentSegmentIndex + 1));
        return List.copyOf(actions);
    }

    /**
     * Retains physical source ownership only for a matching production bonus
     * request after source gameplay comparison ended. Coverage bounds rows;
     * it never commands production to remain in the load until the last row.
     */
    public List<Action> beginSourceLoadTail(RunPlaybackObservation observation) {
        Objects.requireNonNull(observation, "observation");
        if (phase != Phase.CURRENT_SEGMENT
                || currentSegmentIndex >= run.segments().size() - 1
                || !"level".equals(currentSegment().kind())
                || !"bonus_stage".equals(nextSegment().kind())
                || !(observedBoundary instanceof RunBoundarySignal.BonusRequest)
                || !observation.currentSegmentExhausted()
                || !pastRecordedLevelLoop(currentSegment(), observation)
                || observation.sharedBk2Cursor()
                        >= Math.addExact(currentSegment().bk2FrameOffset(),
                                currentSegment().traceFrameCount())
                || !ownsCurrentSegment(observation)) {
            return List.of();
        }
        phase = Phase.SOURCE_LOAD_TAIL;
        transitionStartStepOrdinal = observation.admittedStepOrdinal();
        return List.of(new BeginSourceLoadTail(currentSegmentIndex, destinationIndex()));
    }

    /** Applies the independent admitted-step timeout while playback is frozen. */
    public List<Action> afterStep(RunPlaybackObservation observation) {
        Objects.requireNonNull(observation, "observation");
        if ((phase == Phase.CURRENT_SEGMENT || phase == Phase.SOURCE_LOAD_TAIL)
                && !(phase == Phase.SOURCE_LOAD_TAIL
                        && destinationReady(nextSegment(), observation))
                && !ownsCurrentSegment(observation)) {
            return failSourceOwnership(observation);
        }
        if ((phase != Phase.TRANSITION_GAP && phase != Phase.SOURCE_LOAD_TAIL)
                || transitionStartStepOrdinal < 0) {
            return List.of();
        }
        long elapsed = observation.admittedStepOrdinal() - transitionStartStepOrdinal;
        if (elapsed < transitionStepCap) {
            return List.of();
        }
        phase = Phase.FAILED;
        TraceRunManifest.Transition expected =
                boundaries.exitBoundaries()[currentSegmentIndex];
        String boundaryName = expected == null
                ? "adjacent_level" : expected.entryKind();
        return List.of(new FailRun(
                "transition step cap " + transitionStepCap
                        + " exceeded for " + boundaryName
                        + " from segment " + currentSegmentIndex
                        + " at BK2 cursor " + observation.sharedBk2Cursor()));
    }

    public List<Action> finishTerminalTail(GameMode actualMode) {
        Objects.requireNonNull(actualMode, "actualMode");
        if (phase != Phase.TERMINAL_TAIL) {
            return List.of();
        }
        TraceRunReplayWalker.TerminalMovieTailPlan tail =
                TraceRunReplayWalker.planRecordedTerminalTail(run, movieFrameCount);
        if (tail.shouldAssertExpectedMode() && tail.expectedMode() != actualMode) {
            phase = Phase.FAILED;
            return List.of(new FailRun("terminal movie mode expected "
                    + tail.expectedMode() + " but was " + actualMode));
        }
        phase = Phase.COMPLETE;
        return List.of(new CompleteRun(currentSegmentIndex));
    }

    public List<Action> abort(String diagnostic) {
        if (phase == Phase.COMPLETE || phase == Phase.FAILED) {
            return List.of();
        }
        phase = Phase.FAILED;
        return List.of(new FailRun(Objects.requireNonNull(diagnostic, "diagnostic")));
    }

    private boolean destinationReady(
            TraceRunManifest.Segment destination,
            RunPlaybackObservation observation) {
        TraceRunManifest.Transition expected =
                boundaries.exitBoundaries()[currentSegmentIndex];
        if ("level".equals(destination.kind())) {
            if (policy(currentSegmentIndex)
                            == TraceRunReplayWalker.SegmentExecutionPolicy
                                    .LEVEL_PRESENTATION_BRIDGE
                    && sameRecordedLevel(currentSegment(), destination)) {
                // Leaving a bridge back into its own act's gameplay. The
                // recorder split ONE continuous level at the row gameplay
                // resumes -- no load, no mode change, and no boundary signal
                // separates the two halves -- so neither a remembered level
                // load nor an all-lag continuation can ever be observed here.
                // Exact physical row plus level identity are the authority,
                // mirroring the rule that admitted the bridge itself.
                return observation.mode() == GameMode.LEVEL
                        && !observation.initialTitleCardPending()
                        && observation.sharedBk2Cursor()
                                == destination.bk2FrameOffset()
                        && matchesLevel(destination, observation.level());
            }
            if (policy(destinationIndex())
                    == TraceRunReplayWalker.SegmentExecutionPolicy
                            .LEVEL_PRESENTATION_BRIDGE) {
                // The recorded bridge can begin while the native special-stage
                // exit fade still owns SPECIAL_STAGE. Source publication has
                // already closed to enter TRANSITION_GAP; exact physical-row
                // and destination level identity are the admission authority.
                return observation.sharedBk2Cursor()
                                == destination.bk2FrameOffset()
                        && matchesLevel(destination, observation.level());
            }
            if (observation.mode() != GameMode.LEVEL
                    || observation.initialTitleCardPending()) {
                return false;
            }
            if (observation.lagOnlySameLevelContinuation()
                    && sameRecordedLevel(currentSegment(), destination)
                    && matchesLevel(destination, observation.level())
                    && observation.level().loadGeneration()
                            == currentLevelGeneration) {
                return true;
            }
            // A restart's own load, boundary, identity and released title card
            // all remain engine-derived. Its first main-loop row is not: the
            // game's Level: routine reaches that row after four counted loops
            // -- PaletteFadeOut, the locked title-card loop, Level_Delay and
            // PalFadeIn_Alt (docs/s1disasm/sonic.asm:2711, 2814-2842,
            // 2957-2966) -- plus un-timed load steps whose elapsed cost is
            // payload-dependent and has no counted form. Measured across every
            // ordinary boundary of the S1 emerald route that un-timed span is
            // 34 rows for MZ, 36-37 for LZ and SLZ, 38 for SYZ and 39-40 for
            // SBZ, and moves by a row between acts of one zone. A destination
            // therefore cannot be admitted before its own first recorded row
            // exists, exactly as a presentation bridge cannot above. Rows past
            // it stay bounded by the receipt's consumed-row contract, so this
            // can only defer an admission the semantics already allowed.
            return rememberedLevelLoad != null
                    && rememberedLevelLoad.identity().equals(observation.level())
                    && observation.sharedBk2Cursor() >= destination.bk2FrameOffset()
                    && (expected == null || observedBoundary != null);
        }
        if (expected == null || observedBoundary == null) {
            return false;
        }
        if ("bonus_stage".equals(destination.kind())) {
            return matchesBonus(destination, observation);
        }
        if ("special_stage".equals(destination.kind())) {
            return observation.mode() == GameMode.SPECIAL_STAGE
                    && Objects.equals(destination.specialStageIndex(),
                            observation.specialStageIndex());
        }
        return false;
    }

    private boolean ownsLevel(TraceRunManifest.Segment segment, RunPlaybackObservation observation) {
        var level = observation.level();
        if (level == null) return false;
        // The recorded load tail is still in GameModeID_Level. An earlier
        // title must belong to a held production load of this exact level.
        if (observation.mode() == GameMode.TITLE_CARD) {
            return (heldTitle != null && level.equals(heldTitle.level()))
                    || pastRecordedLevelLoop(segment, observation);
        }
        if (observation.mode() != GameMode.LEVEL) return false;
        if (pastRecordedLevelLoop(segment, observation)) return true;
        if (heldTitle != null && heldTitle.awaitingLoad()) return level.equals(heldTitle.level());
        return ownsLoadedIdentity(segment, level);
    }

    private boolean ownsLoadedIdentity(TraceRunManifest.Segment segment,
                                       RunPlaybackObservation.LevelIdentity level) {
        if (level.loadGeneration() != currentLevelGeneration) return false;
        // After a seamless act change the restart can be in a different act
        // from the manifest entry. The accepted load replaces that entry.
        return inLevelAdvances.contains(level) || (loadedInSegment != null
                ? loadedInSegment.equals(level) : matchesLevel(segment, level));
    }

    /**
     * The bonus exit restarts Level from the saved bank (loc_61076,
     * sonic3k.asm:127808-127819). Its title can occupy the rest of the
     * bonus recording. Only production can name and open this return.
     */
    public void observeBonusReturn(RunPlaybackObservation source, int zone, int act) {
        if (phase != Phase.CURRENT_SEGMENT || !(observedBoundary instanceof RunBoundarySignal.StageExit)
                || !"bonus_stage".equals(currentSegment().kind())
                || currentSegmentIndex + 1 >= run.segments().size() || !"level".equals(nextSegment().kind())
                || nextSegment().zoneId() == null || nextSegment().act() == null
                || !matchesBonus(currentSegment(), source) || !pastRecordedLevelLoop(currentSegment(), source)
                || source.level() == null || source.level().loadGeneration() != currentLevelGeneration) return;
        var destination = profile.resolveRecordedLevel(nextSegment().zoneId(), nextSegment().act());
        if (destination.zone() == zone && destination.act() == act) bonusReturnSource = source.level();
    }

    private boolean ownsBonusReturnTitle(RunPlaybackObservation observation) {
        var level = observation.level();
        if (bonusReturnSource == null || level == null || observation.mode() != GameMode.TITLE_CARD
                || !pastRecordedLevelLoop(currentSegment(), observation)) return false;
        // The display clear can still show the interior before the saved
        // destination is visible. Completion must be the very next load.
        if (rememberedLevelLoad == null) {
            return level.loadGeneration() == currentLevelGeneration
                    && (level.equals(bonusReturnSource) || matchesLevel(nextSegment(), level));
        }
        var loaded = rememberedLevelLoad.identity();
        if (rememberedLevelLoad.cause() != RunLevelLoadCause.INTERIOR_RETURN
                || loaded.loadGeneration() != currentLevelGeneration + 1) return false;
        if (loaded.equals(level)) return true;
        // withProductionOwner attributes the completion row to the title
        // which began it. Only that row may still carry the old generation.
        return rememberedLevelLoad.physicalBk2Frame() == observation.sharedBk2Cursor() - 1
                && level.loadGeneration() == currentLevelGeneration
                && level.progressionZone() == loaded.progressionZone()
                && level.romZone() == loaded.romZone() && level.act() == loaded.act();
    }

    private boolean ownsCurrentSegment(RunPlaybackObservation observation) {
        TraceRunManifest.Segment segment = currentSegment();
        if (policy(currentSegmentIndex)
                == TraceRunReplayWalker.SegmentExecutionPolicy
                        .LEVEL_PRESENTATION_BRIDGE) {
            return matchesLevel(segment, observation.level())
                    && observation.sharedBk2Cursor()
                            >= segment.bk2FrameOffset()
                    && observation.sharedBk2Cursor()
                            <= Math.addExact(segment.bk2FrameOffset(),
                                    segment.traceFrameCount());
        }
        return switch (segment.kind()) {
            case "level" -> ownsLevel(segment, observation);
            case "bonus_stage" -> matchesBonus(segment, observation) || ownsBonusReturnTitle(observation);
            // A recorded special_stage segment spans the ROM's whole
            // GameModeID_SpecialStage, results screen included; the engine
            // splits that mode in two. See
            // RunPlaybackObservation.insideRecordedSpecialStageMode.
            case "special_stage" -> RunPlaybackObservation
                    .insideRecordedSpecialStageMode(observation.mode())
                    && Objects.equals(segment.specialStageIndex(),
                            observation.specialStageIndex());
            default -> false;
        };
    }

    private List<Action> failSourceOwnership(
            RunPlaybackObservation observation) {
        phase = Phase.FAILED;
        String identity = observation.level() != null
                ? ", level=" + observation.level()
                : observation.bonus() != null
                        ? ", bonus=" + observation.bonus()
                        : observation.specialStageIndex() != null
                                ? ", specialStage=" + observation.specialStageIndex()
                                : "";
        return List.of(new FailRun(
                "segment " + currentSegmentIndex
                        + " lost production ownership before source closure"
                        + " (mode=" + observation.mode() + identity
                        + ", BK2 cursor=" + observation.sharedBk2Cursor() + ")"));
    }

    private AdmitDestination admissionFor(
            int segmentIndex, RunPlaybackObservation observation) {
        requireRowsConsumed(observation.destinationRowsConsumed());
        TraceRunManifest.Segment segment = run.segments().get(segmentIndex);
        int rowsConsumed = observation.destinationRowsConsumed();
        DestinationAdmissionReceipt.InputClock clock =
                "special_stage".equals(segment.kind())
                        ? DestinationAdmissionReceipt.InputClock.SPECIAL_LOCAL
                        : DestinationAdmissionReceipt.InputClock.SHARED;
        DestinationAdmissionReceipt.DestinationIdentity identity;
        long loadGeneration = -1;
        if ("level".equals(segment.kind())) {
            RunPlaybackObservation.LevelIdentity level =
                    Objects.requireNonNull(observation.level(), "level identity");
            if (policy(segmentIndex)
                    == TraceRunReplayWalker.SegmentExecutionPolicy
                            .LEVEL_PRESENTATION_BRIDGE) {
                identity = new DestinationAdmissionReceipt.LevelPresentationIdentity(
                        level.progressionZone(), level.romZone(), level.act());
            } else {
                identity = new DestinationAdmissionReceipt.LevelIdentity(
                        level.progressionZone(), level.romZone(), level.act());
                loadGeneration = level.loadGeneration();
            }
        } else if ("bonus_stage".equals(segment.kind())) {
            RunPlaybackObservation.BonusIdentity bonus =
                    Objects.requireNonNull(observation.bonus(), "bonus identity");
            identity = new DestinationAdmissionReceipt.BonusIdentity(
                    bonus.romZone(), bonus.act(), bonus.type());
        } else {
            identity = new DestinationAdmissionReceipt.SpecialStageIdentity(
                    Objects.requireNonNull(
                            observation.specialStageIndex(), "specialStageIndex"));
        }
        return new AdmitDestination(new DestinationAdmissionReceipt(
                segmentIndex, clock,
                Math.addExact(segment.bk2FrameOffset(), rowsConsumed),
                rowsConsumed, identity, loadGeneration,
                observation.timingScheduleGeneration(),
                observation.dynamicArtGeneration(), policy(segmentIndex)));
    }

    /**
     * Whether the recording itself says the ROM has left this level segment's
     * MAIN LOOP and is loading the next level.
     *
     * <p>{@code Level:} opens with
     * {@code bset #7,(Game_mode).w} -- the disassembly's own comment reads
     * "Set bit 7 of F600 is indicate that we're loading the level"
     * (docs/skdisasm/sonic3k.asm:7536-7537). S1's {@code GM_Level} sets the
     * same bit -- {@code bset #7,(v_gamemode).w ; add $80 to screen mode (for
     * pre level sequence)} (docs/s1disasm/sonic.asm:2702-2703) -- and S2's
     * {@code Level:} names it, {@code bset #GameModeFlag_TitleCard,
     * (Game_Mode).w} (docs/s2disasm/s2.asm:4757-4758). The routine
     * rewrites {@code Current_zone_and_act} to the DESTINATION before it fades,
     * clears the display and zeroes {@code Level_frame_counter}, so every row
     * from that {@code bset} onward is the destination's load, recorded under
     * the source segment only because the recorder cuts segments on MODE and
     * the mode does not change across a level-to-level load.
     *
     * <p>{@link TraceRunReplayWalker#levelLoopRowCount} already answers where
     * that happens, from the recorded {@code zone_act_state}'s
     * {@code Game_Mode} bit 7 -- the same predicate the drive uses to decide a
     * source comparator is exhausted. Requiring the ENGINE to still own the
     * source level's identity across those rows asks it to be in a level the
     * ROM has itself already left; the engine legitimately reports the
     * destination there, exactly as the recording does.
     *
     * <p>No length appears here. A segment whose recorded level loop runs to
     * its final row -- every ordinary segment -- has
     * {@code levelLoopRows == traceFrameCount}, so this can only be true at a
     * cursor the segment is exhausted at anyway, and nothing is relaxed. It
     * widens ownership only where the recording carries load rows, and only
     * for as long as the recording says the load lasts.
     */
    private boolean pastRecordedLevelLoop(
            TraceRunManifest.Segment segment,
            RunPlaybackObservation observation) {
        int loopRows = levelLoopRows.get(currentSegmentIndex);
        return loopRows >= 0
                && observation.sharedBk2Cursor()
                        >= Math.addExact(segment.bk2FrameOffset(), loopRows);
    }

    private int destinationIndex() {
        return currentSegmentIndex + 1;
    }

    private TraceRunReplayWalker.SegmentExecutionPolicy policy(int segmentIndex) {
        return executionPolicies.get(segmentIndex);
    }

    private boolean matchesLevel(
            TraceRunManifest.Segment segment,
            RunPlaybackObservation.LevelIdentity identity) {
        if (identity == null || !"level".equals(segment.kind())
                || segment.zoneId() == null || segment.act() == null) {
            return false;
        }
        TracePlaybackProfile.LevelIdentity expected =
                profile.resolveRecordedLevel(segment.zoneId(), segment.act());
        int expectedRomZone = profile.resolveRecordedRomZone(segment.zoneId());
        return identity.progressionZone() == expected.zone()
                && identity.act() == expected.act()
                && (expectedRomZone == TracePlaybackProfile.UNSPECIFIED_ROM_ZONE
                        || identity.romZone() == expectedRomZone);
    }

    private static boolean matchesBonus(
            TraceRunManifest.Segment segment,
            RunPlaybackObservation observation) {
        RunPlaybackObservation.BonusIdentity identity = observation.bonus();
        return observation.mode() == GameMode.BONUS_STAGE
                && identity != null
                && segment.zoneId() != null
                && segment.act() != null
                && identity.romZone() == segment.zoneId()
                && identity.act() == segment.act() - 1
                && identity.type() == bonusType(segment.bonusStageType());
    }

    private static boolean matchesBoundary(
            TraceRunManifest.Transition expected,
            RunBoundarySignal signal,
            TraceRunManifest.Segment destination) {
        if (expected == null) {
            return signal instanceof RunBoundarySignal.LevelLoaded loaded
                    && isTransitionlessLevelLoad(loaded.cause());
        }
        if (!TraceRunReplayWalker.withinBoundaryWindow(
                signal.physicalBk2Frame(), expected.modeChangeBk2Frame())) {
            return false;
        }
        return switch (expected.entryKind()) {
            case "starpost_bonus" -> signal instanceof RunBoundarySignal.BonusRequest bonus
                    && bonus.type() == bonusType(destination.bonusStageType());
            case "giant_ring", "starpost_special" ->
                    signal instanceof RunBoundarySignal.SpecialStageRequest special
                            && Objects.equals(destination.specialStageIndex(),
                                    special.stageIndex());
            case "stage_exit" -> signal instanceof RunBoundarySignal.StageExit;
            case "level_advance" -> signal instanceof RunBoundarySignal.LevelLoaded loaded
                    && loaded.cause() == RunLevelLoadCause.LEVEL_ADVANCE;
            case "death_restart" -> signal instanceof RunBoundarySignal.LevelLoaded loaded
                    && loaded.cause() == RunLevelLoadCause.DEATH_RESTART;
            default -> false;
        };
    }

    private static boolean matchesLoadCause(
            TraceRunManifest.Transition expected,
            RunLevelLoadCause actual) {
        if (expected == null) {
            return isTransitionlessLevelLoad(actual);
        }
        return switch (expected.entryKind()) {
            case "stage_exit" -> actual == RunLevelLoadCause.INTERIOR_RETURN;
            case "level_advance" -> actual == RunLevelLoadCause.LEVEL_ADVANCE;
            case "death_restart" -> actual == RunLevelLoadCause.DEATH_RESTART;
            default -> false;
        };
    }

    /**
     * A manifest records a transition only where the run left the level for
     * another game mode, so an adjacent level pair with no transition entry is
     * a boundary the level's own routine owns end to end. Every load cause that
     * re-enters that routine belongs here: an ordinary load, an end-of-act
     * advance, and a death restart, which writes the same {@code f_restart} the
     * advance does (docs/s1disasm/_incObj/01 Sonic.asm:2062-2073 against
     * _incObj/3A Got Through Card.asm:200-211) and falls back into the same
     * {@code GM_Level} (docs/s1disasm/sonic.asm:3016-3018).
     */
    private static boolean isTransitionlessLevelLoad(
            RunLevelLoadCause cause) {
        return cause == RunLevelLoadCause.ORDINARY
                || cause == RunLevelLoadCause.LEVEL_ADVANCE
                || cause == RunLevelLoadCause.DEATH_RESTART;
    }

    private static BonusStageType bonusType(String token) {
        return switch (token) {
            case "gumball" -> BonusStageType.GUMBALL;
            case "pachinko" -> BonusStageType.GLOWING_SPHERE;
            case "slots" -> BonusStageType.SLOT_MACHINE;
            default -> throw new IllegalArgumentException(
                    "unknown bonus_stage_type '" + token + "'");
        };
    }

    private TraceRunManifest.Segment currentSegment() {
        return run.segments().get(currentSegmentIndex);
    }

    private TraceRunManifest.Segment nextSegment() {
        return run.segments().get(currentSegmentIndex + 1);
    }

    private static boolean sameRecordedLevel(
            TraceRunManifest.Segment first,
            TraceRunManifest.Segment second) {
        return "level".equals(first.kind()) && "level".equals(second.kind())
                && Objects.equals(first.zoneId(), second.zoneId())
                && Objects.equals(first.act(), second.act());
    }

    private static void requireRowsConsumed(int rowsConsumed) {
        if (rowsConsumed < 0 || rowsConsumed > 1) {
            throw new IllegalArgumentException("rowsConsumed must be 0 or 1");
        }
    }
}
